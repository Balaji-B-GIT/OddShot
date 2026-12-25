package com.oddshot.camera.engine

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.hardware.camera2.*
import android.hardware.camera2.params.MeteringRectangle
import android.hardware.camera2.params.RggbChannelVector
import android.media.ImageReader
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Range
import android.util.Size
import android.view.Surface
import com.oddshot.camera.data.MediaRepository
import com.oddshot.camera.model.CameraLensInfo
import com.oddshot.camera.model.FlashMode
import com.oddshot.camera.model.ManualControlsState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import kotlin.math.*

data class CaptureResultBundle(
    val bitmap: Bitmap,
    val dngUri: Uri? = null,
    val iso: Int = 100,
    val shutterNs: Long = 8_000_000L
)

class Camera2Controller(
    private val context: Context,
    private val mediaRepository: MediaRepository
) {
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private var backgroundThread: HandlerThread? = null
    private var backgroundHandler: Handler? = null

    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var previewRequestBuilder: CaptureRequest.Builder? = null
    private var previewSurface: Surface? = null
    private var jpegReader: ImageReader? = null
    private var rawReader: ImageReader? = null
    private var mediaRecorder: MediaRecorder? = null
    private var currentVideoFile: File? = null

    private var activeCharacteristics: CameraCharacteristics? = null
    private var previewSurfaceTexture: SurfaceTexture? = null
    private var activeLensId: String? = null
    private var pendingCaptureCallback: ((CaptureResultBundle?) -> Unit)? = null
    private var pendingDngOutputUri: Uri? = null
    private var pendingCaptureResult: TotalCaptureResult? = null
    private var pendingRawImage: android.media.Image? = null
    private var pendingJpegBitmap: Bitmap? = null
    private var wantRawForCurrentCapture = false
    private var sensorOrientation = 90
    private var isFrontLens = false

    private val _lenses = MutableStateFlow<List<CameraLensInfo>>(emptyList())
    val lenses: StateFlow<List<CameraLensInfo>> = _lenses.asStateFlow()

    private val _currentLens = MutableStateFlow<CameraLensInfo?>(null)
    val currentLens: StateFlow<CameraLensInfo?> = _currentLens.asStateFlow()

    private val _controls = MutableStateFlow(ManualControlsState())
    val controls: StateFlow<ManualControlsState> = _controls.asStateFlow()

    private val _liveIso = MutableStateFlow(100)
    val liveIso: StateFlow<Int> = _liveIso.asStateFlow()

    private val _liveShutterNs = MutableStateFlow(8_000_000L)
    val liveShutterNs: StateFlow<Long> = _liveShutterNs.asStateFlow()

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _isReady = MutableStateFlow(false)
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    private val _cameraError = MutableStateFlow<String?>(null)
    val cameraError: StateFlow<String?> = _cameraError.asStateFlow()

    private var currentFlashMode: FlashMode = FlashMode.OFF
    private var mirrorFront = true
    private var videoExposureLock = false
    private var previewSize = Size(1440, 1080)

    init {
        discoverLenses()
    }

    private fun discoverLenses() {
        val list = mutableListOf<CameraLensInfo>()
        runCatching {
            val ids = cameraManager.cameraIdList
            val backCandidates = mutableListOf<Pair<String, Float>>()
            for (id in ids) {
                val chars = cameraManager.getCameraCharacteristics(id)
                val facing = chars.get(CameraCharacteristics.LENS_FACING) ?: continue
                val focal = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull() ?: 4.0f
                val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: intArrayOf()
                val supportsRaw = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW)
                val maxZoom = chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 4f

                if (facing == CameraCharacteristics.LENS_FACING_BACK) {
                    backCandidates.add(id to focal)
                } else if (facing == CameraCharacteristics.LENS_FACING_FRONT &&
                    list.none { it.isFront }
                ) {
                    list.add(
                        CameraLensInfo(
                            id = id,
                            label = "FRONT",
                            focalEquivMm = 26,
                            isFront = true,
                            supportsRaw = supportsRaw,
                            maxZoom = maxZoom.coerceAtMost(4f)
                        )
                    )
                }
            }

            // Order rear lenses by focal length to label 0.5x / 1x / 2x / 3x
            val sortedBack = backCandidates.sortedBy { it.second }.distinctBy { "%.1f".format(it.second) }
            val refFocal = sortedBack.getOrNull(if (sortedBack.size > 1) 1 else 0)?.second ?: 4.5f
            val rearInfos = sortedBack.map { (id, focal) ->
                val chars = cameraManager.getCameraCharacteristics(id)
                val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: intArrayOf()
                val supportsRaw = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW)
                val maxZoom = chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 8f
                val ratio = focal / refFocal.coerceAtLeast(0.5f)
                val label = when {
                    ratio < 0.72f -> "0.5×"
                    ratio < 1.35f -> "1×"
                    ratio < 2.4f -> "2×"
                    else -> "${ratio.roundToInt()}×"
                }
                CameraLensInfo(
                    id = id,
                    label = label,
                    focalEquivMm = (26f * ratio).roundToInt().coerceIn(13, 150),
                    isFront = false,
                    supportsRaw = supportsRaw,
                    maxZoom = maxZoom.coerceIn(1f, 10f)
                )
            }
            val ordered = rearInfos + list.filter { it.isFront }
            _lenses.value = ordered
            _currentLens.value = rearInfos.firstOrNull { it.label == "1×" }
                ?: rearInfos.firstOrNull()
                ?: ordered.firstOrNull()
        }.onFailure {
            _cameraError.value = "Camera enumeration failed: ${it.message}"
        }
    }

    fun startThread() {
        if (backgroundThread != null) return
        backgroundThread = HandlerThread("OddShotCamera2").apply { start() }
        backgroundHandler = Handler(backgroundThread!!.looper)
    }

    fun stopThread() {
        closeCamera()
        backgroundThread?.quitSafely()
        runCatching { backgroundThread?.join(800) }
        backgroundThread = null
        backgroundHandler = null
    }

    fun attachPreviewTexture(texture: SurfaceTexture) {
        previewSurfaceTexture = texture
        if (cameraDevice == null) {
            openCamera(_currentLens.value?.id)
        } else {
            createPreviewSession()
        }
    }

    fun detachPreviewTexture() {
        closeCamera()
        previewSurfaceTexture = null
    }

    fun switchLens(lens: CameraLensInfo) {
        if (lens.id == activeLensId && cameraDevice != null) return
        _currentLens.value = lens
        closeCamera()
        openCamera(lens.id)
    }

    fun flipFrontBack() {
        val list = _lenses.value
        val cur = _currentLens.value ?: return
        val next = if (cur.isFront) {
            list.firstOrNull { !it.isFront && it.label == "1×" } ?: list.firstOrNull { !it.isFront }
        } else {
            list.firstOrNull { it.isFront }
        }
        if (next != null) switchLens(next)
    }

    @SuppressLint("MissingPermission")
    fun openCamera(cameraId: String? = _currentLens.value?.id) {
        val targetId = cameraId ?: return
        val handler = backgroundHandler ?: run {
            startThread()
            backgroundHandler
        } ?: return

        if (previewSurfaceTexture == null) return

        runCatching {
            val chars = cameraManager.getCameraCharacteristics(targetId)
            activeCharacteristics = chars
            activeLensId = targetId
            sensorOrientation = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
            isFrontLens = chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT

            updateHardwareRanges(chars)
            setupImageReaders(chars)

            cameraManager.openCamera(targetId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    cameraDevice = camera
                    _cameraError.value = null
                    createPreviewSession()
                }

                override fun onDisconnected(camera: CameraDevice) {
                    camera.close()
                    cameraDevice = null
                    _isReady.value = false
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close()
                    cameraDevice = null
                    _isReady.value = false
                    _cameraError.value = "Camera error ($error)"
                }
            }, handler)
        }.onFailure {
            _cameraError.value = it.message ?: "Unable to open camera"
        }
    }

    private fun updateHardwareRanges(chars: CameraCharacteristics) {
        val isoRange: Range<Int>? = chars.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
        val expRange: Range<Long>? = chars.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
        val maxFocus = chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 10f
        val maxZoom = chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 8f
        val minZoom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.lower ?: 1f
        } else 1f

        _controls.value = _controls.value.copy(
            isoRangeMin = isoRange?.lower?.coerceAtLeast(25) ?: 50,
            isoRangeMax = isoRange?.upper?.coerceAtMost(12800) ?: 3200,
            minShutterNs = expRange?.lower?.coerceAtLeast(50_000L) ?: 250_000L,
            maxShutterNs = expRange?.upper?.coerceAtMost(4_000_000_000L) ?: 500_000_000L,
            maxFocusDiopter = maxFocus.coerceAtLeast(0.5f),
            minZoom = minZoom.coerceIn(0.5f, 1f),
            maxZoom = maxZoom.coerceIn(1f, 12f),
            zoomRatio = 1.0f
        )
    }

    private fun setupImageReaders(chars: CameraCharacteristics) {
        jpegReader?.close()
        rawReader?.close()

        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return
        val jpegSizes = map.getOutputSizes(ImageFormat.JPEG) ?: emptyArray()
        val chosenJpeg = jpegSizes
            .filter { it.width <= 4096 && it.height <= 3072 }
            .maxByOrNull { it.width * it.height }
            ?: jpegSizes.maxByOrNull { it.width * it.height }
            ?: Size(1920, 1440)

        previewSize = (map.getOutputSizes(SurfaceTexture::class.java) ?: emptyArray())
            .filter { it.width <= 1920 && it.height <= 1440 && abs(it.width.toFloat() / it.height - 4f / 3f) < 0.15f }
            .maxByOrNull { it.width * it.height }
            ?: Size(1440, 1080)

        jpegReader = ImageReader.newInstance(chosenJpeg.width, chosenJpeg.height, ImageFormat.JPEG, 2).apply {
            setOnImageAvailableListener({ reader ->
                val img = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                val buffer = img.planes[0].buffer
                val bytes = ByteArray(buffer.remaining())
                buffer.get(bytes)
                img.close()
                val rawBmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                val oriented = if (rawBmp != null) orientBitmap(rawBmp) else null
                pendingJpegBitmap = oriented
                maybeFinishCapture()
            }, backgroundHandler)
        }

        val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: intArrayOf()
        if (caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW)) {
            val rawSizes = map.getOutputSizes(ImageFormat.RAW_SENSOR) ?: emptyArray()
            val chosenRaw = rawSizes.maxByOrNull { it.width * it.height }
            if (chosenRaw != null) {
                rawReader = ImageReader.newInstance(chosenRaw.width, chosenRaw.height, ImageFormat.RAW_SENSOR, 2).apply {
                    setOnImageAvailableListener({ reader ->
                        val img = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                        if (wantRawForCurrentCapture) {
                            pendingRawImage?.close()
                            pendingRawImage = img
                            maybeFinishCapture()
                        } else {
                            img.close()
                        }
                    }, backgroundHandler)
                }
            }
        } else {
            rawReader = null
        }
    }

    private fun orientBitmap(bmp: Bitmap): Bitmap {
        val m = Matrix()
        val rot = when {
            isFrontLens -> (sensorOrientation).toFloat()
            else -> sensorOrientation.toFloat()
        }
        m.postRotate(rot)
        if (isFrontLens && mirrorFront) {
            m.postScale(-1f, 1f)
        }
        val out = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        if (out !== bmp) bmp.recycle()
        return out
    }

    @Suppress("DEPRECATION")
    private fun createPreviewSession() {
        val device = cameraDevice ?: return
        val texture = previewSurfaceTexture ?: return
        val handler = backgroundHandler ?: return

        texture.setDefaultBufferSize(previewSize.width, previewSize.height)
        previewSurface = Surface(texture)

        val targets = mutableListOf<Surface>()
        previewSurface?.let { targets.add(it) }
        jpegReader?.surface?.let { targets.add(it) }
        rawReader?.surface?.let { targets.add(it) }

        runCatching {
            val builder = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
            previewSurface?.let { builder.addTarget(it) }
            previewRequestBuilder = builder
            applyControlsToBuilder(builder, isStill = false)

            device.createCaptureSession(targets, object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) {
                    if (cameraDevice == null) return
                    captureSession = session
                    _isReady.value = true
                    updateRepeatingRequest()
                }

                override fun onConfigureFailed(session: CameraCaptureSession) {
                    _isReady.value = false
                    _cameraError.value = "Preview session failed to configure"
                }
            }, handler)
        }.onFailure {
            _cameraError.value = it.message
        }
    }

    private fun updateRepeatingRequest() {
        val session = captureSession ?: return
        val builder = previewRequestBuilder ?: return
        val handler = backgroundHandler ?: return
        applyControlsToBuilder(builder, isStill = false)
        runCatching {
            session.setRepeatingRequest(builder.build(), object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureCompleted(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    result: TotalCaptureResult
                ) {
                    result.get(CaptureResult.SENSOR_SENSITIVITY)?.let { _liveIso.value = it }
                    result.get(CaptureResult.SENSOR_EXPOSURE_TIME)?.let { _liveShutterNs.value = it }
                }
            }, handler)
        }
    }

    private fun applyControlsToBuilder(builder: CaptureRequest.Builder, isStill: Boolean) {
        val chars = activeCharacteristics ?: return
        val c = _controls.value

        // Exposure / Manual ISO + Shutter
        val useManualAe = c.isManualMode && (!c.isIsoAuto || !c.isShutterAuto)
        if (useManualAe) {
            builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
            builder.set(
                CaptureRequest.SENSOR_SENSITIVITY,
                c.iso.coerceIn(c.isoRangeMin, c.isoRangeMax)
            )
            builder.set(
                CaptureRequest.SENSOR_EXPOSURE_TIME,
                c.shutterSpeedNs.coerceIn(c.minShutterNs, c.maxShutterNs)
            )
        } else {
            val aeMode = when (currentFlashMode) {
                FlashMode.ON -> if (isStill) CaptureRequest.CONTROL_AE_MODE_ON_ALWAYS_FLASH else CaptureRequest.CONTROL_AE_MODE_ON
                FlashMode.AUTO -> CaptureRequest.CONTROL_AE_MODE_ON_AUTO_FLASH
                else -> CaptureRequest.CONTROL_AE_MODE_ON
            }
            builder.set(CaptureRequest.CONTROL_AE_MODE, aeMode)
            val compRange = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
            val compStep = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)?.toFloat() ?: 0.333f
            if (compRange != null && compStep > 0f) {
                val steps = (c.evCompensation / compStep).roundToInt().coerceIn(compRange.lower, compRange.upper)
                builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, steps)
            }
        }

        // Flash / Torch
        when (currentFlashMode) {
            FlashMode.TORCH -> builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_TORCH)
            FlashMode.ON -> if (isStill) builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_SINGLE) else builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF)
            else -> builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF)
        }

        // AE/AWB Lock (or video exposure lock while recording)
        val lockAe = c.aeAfLocked || (_isRecording.value && videoExposureLock)
        builder.set(CaptureRequest.CONTROL_AE_LOCK, lockAe)
        builder.set(CaptureRequest.CONTROL_AWB_LOCK, c.aeAfLocked)

        // White Balance Kelvin manual vs Auto
        if (c.isManualMode && !c.isWbAuto) {
            builder.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_OFF)
            builder.set(CaptureRequest.COLOR_CORRECTION_MODE, CaptureRequest.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX)
            builder.set(CaptureRequest.COLOR_CORRECTION_GAINS, kelvinToRggb(c.whiteBalanceKelvin))
        } else {
            builder.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_AUTO)
        }

        // Manual focus vs Continuous AF
        if (c.isFocusManual) {
            builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
            val diopter = (c.focusDistance.coerceIn(0f, 1f)) * c.maxFocusDiopter
            builder.set(CaptureRequest.LENS_FOCUS_DISTANCE, diopter)
        } else {
            builder.set(
                CaptureRequest.CONTROL_AF_MODE,
                if (_isRecording.value) CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
                else CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
            )
        }

        // Zoom
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, c.zoomRatio.coerceIn(c.minZoom, c.maxZoom))
        } else {
            val activeArray = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
            if (activeArray != null && c.zoomRatio > 1.01f) {
                val z = c.zoomRatio.coerceIn(1f, c.maxZoom)
                val cropW = (activeArray.width() / z).toInt()
                val cropH = (activeArray.height() / z).toInt()
                val dx = (activeArray.width() - cropW) / 2
                val dy = (activeArray.height() - cropH) / 2
                builder.set(CaptureRequest.SCALER_CROP_REGION, Rect(dx, dy, dx + cropW, dy + cropH))
            } else {
                builder.set(CaptureRequest.SCALER_CROP_REGION, activeArray)
            }
        }
    }

    fun updateControls(transform: (ManualControlsState) -> ManualControlsState) {
        _controls.value = transform(_controls.value)
        updateRepeatingRequest()
    }

    fun setFlashMode(mode: FlashMode) {
        currentFlashMode = mode
        updateRepeatingRequest()
    }

    fun setMirrorFront(mirror: Boolean) {
        mirrorFront = mirror
    }

    fun setVideoExposureLock(lock: Boolean) {
        videoExposureLock = lock
        updateRepeatingRequest()
    }

    fun tapToFocusAndMeter(normalizedX: Float, normalizedY: Float) {
        val chars = activeCharacteristics ?: return
        val session = captureSession ?: return
        val builder = previewRequestBuilder ?: return
        val activeArray = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: return
        val handler = backgroundHandler ?: return

        val x = (normalizedY * activeArray.width()).toInt().coerceIn(0, activeArray.width() - 1)
        val y = ((1f - normalizedX) * activeArray.height()).toInt().coerceIn(0, activeArray.height() - 1)
        val half = (min(activeArray.width(), activeArray.height()) * 0.08f).toInt()
        val rect = Rect(
            (x - half).coerceAtLeast(0),
            (y - half).coerceAtLeast(0),
            (x + half).coerceAtMost(activeArray.width()),
            (y + half).coerceAtMost(activeArray.height())
        )
        val region = arrayOf(MeteringRectangle(rect, MeteringRectangle.METERING_WEIGHT_MAX - 1))

        _controls.value = _controls.value.copy(isFocusManual = false)
        builder.set(CaptureRequest.CONTROL_AF_REGIONS, region)
        builder.set(CaptureRequest.CONTROL_AE_REGIONS, region)
        builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_AUTO)
        builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_START)

        runCatching {
            session.capture(builder.build(), null, handler)
            builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_IDLE)
            updateRepeatingRequest()
        }
    }

    fun capturePhoto(
        saveRawDng: Boolean,
        onResult: (CaptureResultBundle?) -> Unit
    ) {
        val device = cameraDevice ?: run { onResult(null); return }
        val session = captureSession ?: run { onResult(null); return }
        val jpegTarget = jpegReader?.surface ?: run { onResult(null); return }
        val handler = backgroundHandler ?: run { onResult(null); return }

        pendingCaptureCallback = onResult
        pendingJpegBitmap = null
        pendingRawImage?.close()
        pendingRawImage = null
        pendingCaptureResult = null
        wantRawForCurrentCapture = saveRawDng && rawReader != null
        pendingDngOutputUri = if (wantRawForCurrentCapture) mediaRepository.createDngOutputUri() else null

        runCatching {
            val builder = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE)
            builder.addTarget(jpegTarget)
            if (wantRawForCurrentCapture) {
                rawReader?.surface?.let { builder.addTarget(it) }
            }
            applyControlsToBuilder(builder, isStill = true)

            session.capture(builder.build(), object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureCompleted(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    result: TotalCaptureResult
                ) {
                    pendingCaptureResult = result
                    maybeFinishCapture()
                }

                override fun onCaptureFailed(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    failure: CaptureFailure
                ) {
                    val cb = pendingCaptureCallback
                    pendingCaptureCallback = null
                    cb?.invoke(null)
                }
            }, handler)
        }.onFailure {
            val cb = pendingCaptureCallback
            pendingCaptureCallback = null
            cb?.invoke(null)
        }
    }

    @Synchronized
    private fun maybeFinishCapture() {
        val cb = pendingCaptureCallback ?: return
        val bmp = pendingJpegBitmap ?: return
        if (wantRawForCurrentCapture) {
            val rawImg = pendingRawImage ?: return
            val res = pendingCaptureResult ?: return
            val chars = activeCharacteristics
            val outUri = pendingDngOutputUri
            if (chars != null && outUri != null) {
                runCatching {
                    context.contentResolver.openOutputStream(outUri)?.use { os ->
                        DngCreator(chars, res).use { creator ->
                            creator.writeImage(os, rawImg)
                        }
                    }
                }
            }
            rawImg.close()
            pendingRawImage = null
            pendingCaptureCallback = null
            pendingJpegBitmap = null
            cb(
                CaptureResultBundle(
                    bitmap = bmp,
                    dngUri = outUri,
                    iso = res.get(CaptureResult.SENSOR_SENSITIVITY) ?: _liveIso.value,
                    shutterNs = res.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: _liveShutterNs.value
                )
            )
        } else {
            val res = pendingCaptureResult
            pendingCaptureCallback = null
            pendingJpegBitmap = null
            cb(
                CaptureResultBundle(
                    bitmap = bmp,
                    dngUri = null,
                    iso = res?.get(CaptureResult.SENSOR_SENSITIVITY) ?: _liveIso.value,
                    shutterNs = res?.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: _liveShutterNs.value
                )
            )
        }
    }

    @Suppress("DEPRECATION")
    fun startVideoRecording(fps: Int = 24, onStarted: (Boolean) -> Unit) {
        val device = cameraDevice ?: run { onStarted(false); return }
        val texture = previewSurfaceTexture ?: run { onStarted(false); return }
        val handler = backgroundHandler ?: run { onStarted(false); return }
        if (_isRecording.value) { onStarted(false); return }

        runCatching {
            val outFile = mediaRepository.createVideoFile()
            currentVideoFile = outFile
            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                MediaRecorder()
            }
            recorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setVideoSource(MediaRecorder.VideoSource.SURFACE)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setOutputFile(outFile.absolutePath)
                setVideoEncodingBitRate(10_000_000)
                setVideoFrameRate(fps.coerceIn(15, 30))
                setVideoSize(1280, 720)
                setVideoEncoder(MediaRecorder.VideoEncoder.H264)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(128_000)
                setAudioSamplingRate(44100)
                setOrientationHint(if (isFrontLens) 270 else sensorOrientation)
                prepare()
            }
            mediaRecorder = recorder

            texture.setDefaultBufferSize(previewSize.width, previewSize.height)
            val prevSurf = Surface(texture)
            val recSurf = recorder.surface
            previewSurface = prevSurf

            val builder = device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD)
            builder.addTarget(prevSurf)
            builder.addTarget(recSurf)
            previewRequestBuilder = builder

            captureSession?.close()
            device.createCaptureSession(listOf(prevSurf, recSurf), object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) {
                    captureSession = session
                    _isRecording.value = true
                    applyControlsToBuilder(builder, isStill = false)
                    runCatching {
                        session.setRepeatingRequest(builder.build(), null, handler)
                        recorder.start()
                        onStarted(true)
                    }.onFailure {
                        _isRecording.value = false
                        onStarted(false)
                    }
                }

                override fun onConfigureFailed(session: CameraCaptureSession) {
                    _isRecording.value = false
                    onStarted(false)
                }
            }, handler)
        }.onFailure {
            _cameraError.value = "Video start failed: ${it.message}"
            _isRecording.value = false
            onStarted(false)
        }
    }

    fun stopVideoRecording(cameraLabel: String, onSaved: (Uri?) -> Unit) {
        if (!_isRecording.value) { onSaved(null); return }
        _isRecording.value = false
        val file = currentVideoFile
        currentVideoFile = null
        runCatching {
            mediaRecorder?.stop()
        }
        runCatching {
            mediaRecorder?.reset()
            mediaRecorder?.release()
        }
        mediaRecorder = null
        createPreviewSession()
        val uri = if (file != null) mediaRepository.publishVideoToGallery(file, cameraLabel) else null
        onSaved(uri)
    }

    fun closeCamera() {
        _isReady.value = false
        runCatching { captureSession?.close() }
        captureSession = null
        runCatching { cameraDevice?.close() }
        cameraDevice = null
        runCatching { jpegReader?.close() }
        jpegReader = null
        runCatching { rawReader?.close() }
        rawReader = null
        runCatching { mediaRecorder?.release() }
        mediaRecorder = null
        _isRecording.value = false
    }

    /**
     * Converts color temperature in Kelvin (2500K–8500K) into approximate RGGB sensor gains.
     */
    private fun kelvinToRggb(kelvin: Int): RggbChannelVector {
        val t = kelvin.coerceIn(2500, 8500) / 100.0
        val red = if (t <= 66.0) 1.0 else (329.698727446 * (t - 60.0).pow(-0.1332047592) / 255.0)
        val green = if (t <= 66.0) {
            (99.4708025861 * ln(t) - 161.1195681661) / 255.0
        } else {
            (288.1221695283 * (t - 60.0).pow(-0.0755148492) / 255.0)
        }
        val blue = when {
            t >= 66.0 -> 1.0
            t <= 19.0 -> 0.0
            else -> (138.5177312231 * ln(t - 10.0) - 305.0447927307) / 255.0
        }
        // Invert tint for WB neutralization gain
        val rGain = (1.0 / red.coerceIn(0.35, 1.0)).toFloat().coerceIn(1f, 3.2f)
        val gGain = (1.0 / green.coerceIn(0.45, 1.0)).toFloat().coerceIn(1f, 2.2f)
        val bGain = (1.0 / blue.coerceIn(0.32, 1.0)).toFloat().coerceIn(1f, 3.4f)
        return RggbChannelVector(rGain, gGain, gGain, bGain)
    }
}
