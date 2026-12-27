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
import android.hardware.camera2.params.ColorSpaceTransform
import android.hardware.camera2.params.MeteringRectangle
import android.hardware.camera2.params.RggbChannelVector
import android.media.ImageReader
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Range
import android.util.Rational
import android.util.Size
import android.view.OrientationEventListener
import android.view.Surface
import com.oddshot.camera.data.MediaRepository
import com.oddshot.camera.model.CameraLensInfo
import com.oddshot.camera.model.ExposureMode
import com.oddshot.camera.model.FlashMode
import com.oddshot.camera.model.ManualControlsState
import com.oddshot.camera.util.CaptureOrientation
import com.oddshot.camera.util.ExifHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.*

data class CaptureResultBundle(
    val bitmap: Bitmap,
    val dngUri: Uri? = null,
    val iso: Int = 100,
    val shutterNs: Long = 8_000_000L
)

private class PendingCapture(
    val id: Long,
    val wantRaw: Boolean,
    val dngUri: Uri?,
    val jpegOrientationDeg: Int,
    val callback: (CaptureResultBundle?) -> Unit,
    var jpegBitmap: Bitmap? = null,
    var rawImage: android.media.Image? = null,
    var result: TotalCaptureResult? = null,
    var finished: Boolean = false
)

class Camera2Controller(
    private val context: Context,
    private val mediaRepository: MediaRepository
) {
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var backgroundThread: HandlerThread? = null
    private var backgroundHandler: Handler? = null

    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    @Volatile private var previewRequestBuilder: CaptureRequest.Builder? = null
    private var previewSurface: Surface? = null
    private var jpegReader: ImageReader? = null
    private var rawReader: ImageReader? = null

    private var activeCharacteristics: CameraCharacteristics? = null
    private var previewSurfaceTexture: SurfaceTexture? = null
    @Volatile private var activeLensId: String? = null
    @Volatile private var pendingLensIdToOpen: String? = null
    @Volatile private var isClosingCamera = false
    @Volatile private var isOpeningCamera = false
    @Volatile private var closeRequestedDuringOpen = false

    private var captureCounter = 0L
    private var activeCapture: PendingCapture? = null
    private var captureTimeoutRunnable: Runnable? = null
    private var precaptureTimeoutRunnable: Runnable? = null
    @Volatile private var isAwaitingPrecapture = false
    private var sensorOrientation = 90
    @Volatile private var isFrontLens = false
    private var deviceRotationDeg = 0
    private var jpegQuality = 94
    private var stabilizationEnabled = true
    @Volatile private var currentFlashMode: FlashMode = FlashMode.OFF
    private var mirrorFront = true
    private var previewSize = Size(1440, 1080)
    private var lastMeteringRegions: Array<MeteringRectangle>? = null

    private val orientationListener = object : OrientationEventListener(context) {
        override fun onOrientationChanged(orientation: Int) {
            if (orientation == ORIENTATION_UNKNOWN) return
            deviceRotationDeg = when {
                orientation in 45..134 -> 90
                orientation in 135..224 -> 180
                orientation in 225..314 -> 270
                else -> 0
            }
        }
    }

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

    private val _previewAspectRatio = MutableStateFlow(3f / 4f)
    val previewAspectRatio: StateFlow<Float> = _previewAspectRatio.asStateFlow()

    private val _isReady = MutableStateFlow(false)
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    private val _cameraError = MutableStateFlow<String?>(null)
    val cameraError: StateFlow<String?> = _cameraError.asStateFlow()

    init {
        discoverLenses()
    }

    private fun discoverLenses() {
        val frontList = mutableListOf<CameraLensInfo>()
        runCatching {
            val ids = cameraManager.cameraIdList
            val backCandidates = mutableListOf<Triple<String, Float, Float>>() // id, focal, equiv
            for (id in ids) {
                val chars = cameraManager.getCameraCharacteristics(id)
                val facing = chars.get(CameraCharacteristics.LENS_FACING) ?: continue
                val focal = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull() ?: 4.0f
                val sensorW = chars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)?.width ?: 5.6f
                // Approximate 35mm full-frame equivalent focal length
                val equivMm = (focal * (36f / sensorW.coerceAtLeast(1f))).coerceIn(12f, 200f)
                val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: intArrayOf()
                val supportsRaw = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW)
                val maxZoom = chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 4f

                if (facing == CameraCharacteristics.LENS_FACING_BACK) {
                    backCandidates.add(Triple(id, focal, equivMm))
                } else if (facing == CameraCharacteristics.LENS_FACING_FRONT && frontList.isEmpty()) {
                    frontList.add(
                        CameraLensInfo(
                            id = id,
                            label = "FRONT",
                            focalEquivMm = equivMm.roundToInt().coerceIn(20, 35),
                            isFront = true,
                            supportsRaw = supportsRaw,
                            maxZoom = maxZoom.coerceAtMost(4f)
                        )
                    )
                }
            }

            // Pick the lens closest to 26mm eq. as the true 1× main reference
            val sortedBack = backCandidates.sortedBy { it.third }
            val refEquiv = sortedBack.minByOrNull { abs(it.third - 26f) }?.third ?: 26f
            val rearInfos = sortedBack.map { (id, _, equivMm) ->
                val chars = cameraManager.getCameraCharacteristics(id)
                val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: intArrayOf()
                val supportsRaw = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW)
                val maxZoom = chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 8f
                val ratio = equivMm / refEquiv.coerceAtLeast(12f)
                val label = when {
                    ratio < 0.72f -> "0.5×"
                    ratio < 1.35f -> "1×"
                    ratio < 2.4f -> "2×"
                    else -> "${ratio.roundToInt()}×"
                }
                CameraLensInfo(
                    id = id,
                    label = label,
                    focalEquivMm = equivMm.roundToInt(),
                    isFront = false,
                    supportsRaw = supportsRaw,
                    maxZoom = maxZoom.coerceIn(1f, 10f)
                )
            }.distinctBy { it.label }

            val ordered = rearInfos + frontList
            _lenses.value = ordered
            _currentLens.value = rearInfos.firstOrNull { it.label == "1×" }
                ?: rearInfos.firstOrNull()
                ?: ordered.firstOrNull()
        }.onFailure {
            _cameraError.value = "Camera enumeration failed: ${it.message}"
        }
    }

    fun startThread() {
        if (backgroundThread == null) {
            backgroundThread = HandlerThread("OddShotCamera2").apply { start() }
            backgroundHandler = Handler(backgroundThread!!.looper)
        }
        if (orientationListener.canDetectOrientation()) {
            orientationListener.enable()
        }
    }

    fun pauseOrientationListener() {
        orientationListener.disable()
    }

    fun stopThread() {
        orientationListener.disable()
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
        } else if (cameraDevice != null) {
            createPreviewSession()
        }
    }

    fun reopenIfNeeded() {
        startThread()
        if (previewSurfaceTexture != null && cameraDevice == null) {
            openCamera(_currentLens.value?.id)
        }
    }

    fun detachPreviewTexture() {
        closeCamera()
        previewSurfaceTexture = null
    }

    fun switchLens(lens: CameraLensInfo) {
        if (lens.id == activeLensId && cameraDevice != null) return
        _currentLens.value = lens
        lastMeteringRegions = null
        if (cameraDevice != null) {
            // Serialize open after onClosed() to avoid system-wide camera leak race
            pendingLensIdToOpen = lens.id
            closeCamera(clearPending = false)
        } else {
            openCamera(lens.id)
        }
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
        if (isClosingCamera || isOpeningCamera) {
            if (targetId != activeLensId) {
                closeRequestedDuringOpen = true
            } else {
                closeRequestedDuringOpen = false
            }
            pendingLensIdToOpen = targetId
            return
        }

        isOpeningCamera = true
        closeRequestedDuringOpen = false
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
                    isOpeningCamera = false
                    val pending = pendingLensIdToOpen
                    if (isClosingCamera || closeRequestedDuringOpen || activeLensId != camera.id || (pending != null && pending != camera.id)) {
                        closeRequestedDuringOpen = false
                        isClosingCamera = true
                        camera.close()
                        return
                    }
                    cameraDevice = camera
                    _cameraError.value = null
                    createPreviewSession()
                }

                override fun onClosed(camera: CameraDevice) {
                    isOpeningCamera = false
                    isClosingCamera = false
                    closeRequestedDuringOpen = false
                    val nextId = pendingLensIdToOpen
                    pendingLensIdToOpen = null
                    if (nextId != null && previewSurfaceTexture != null) {
                        openCamera(nextId)
                    } else {
                        runCatching { jpegReader?.close() }
                        jpegReader = null
                        runCatching { rawReader?.close() }
                        rawReader = null
                    }
                }

                override fun onDisconnected(camera: CameraDevice) {
                    isOpeningCamera = false
                    closeRequestedDuringOpen = false
                    isClosingCamera = true
                    camera.close()
                    cameraDevice = null
                    _isReady.value = false
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    isOpeningCamera = false
                    closeRequestedDuringOpen = false
                    isClosingCamera = true
                    camera.close()
                    cameraDevice = null
                    _isReady.value = false
                    _cameraError.value = "Camera error ($error)"
                }
            }, handler)
        }.onFailure {
            isOpeningCamera = false
            _cameraError.value = it.message ?: "Unable to open camera"
        }
    }

    private fun updateHardwareRanges(chars: CameraCharacteristics) {
        val isoRange: Range<Int>? = chars.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
        val expRange: Range<Long>? = chars.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
        val maxFocus = chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
        val zoomRange = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
        } else null
        val minZoom = zoomRange?.lower ?: 1f
        val maxZoom = zoomRange?.upper ?: (chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 8f)

        _controls.value = _controls.value.copy(
            isoRangeMin = isoRange?.lower?.coerceAtLeast(25) ?: 50,
            isoRangeMax = isoRange?.upper?.coerceAtMost(12800) ?: 3200,
            minShutterNs = expRange?.lower?.coerceAtLeast(50_000L) ?: 250_000L,
            maxShutterNs = expRange?.upper?.coerceAtMost(4_000_000_000L) ?: 500_000_000L,
            maxFocusDiopter = maxFocus.coerceAtLeast(0f),
            isFocusManual = if (maxFocus <= 0f) false else _controls.value.isFocusManual,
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
            .filter { it.width <= 4096 && it.height <= 3072 && abs(it.width.toFloat() / it.height - 4f / 3f) < 0.15f }
            .maxByOrNull { it.width * it.height }
            ?: jpegSizes.filter { it.width <= 4096 && it.height <= 3072 }.maxByOrNull { it.width * it.height }
            ?: jpegSizes.maxByOrNull { it.width * it.height }
            ?: Size(1920, 1440)

        val previewCandidates = map.getOutputSizes(SurfaceTexture::class.java) ?: emptyArray()
        previewSize = previewCandidates
            .filter { it.width <= 1440 && it.height <= 1080 && abs(it.width.toFloat() / it.height - 4f / 3f) < 0.15f }
            .maxByOrNull { it.width * it.height }
            ?: previewCandidates.filter { it.width <= 1440 }.maxByOrNull { it.width * it.height }
            ?: Size(1280, 960)
        // Portrait width/height ratio of the camera feed
        _previewAspectRatio.value = previewSize.height.toFloat() / previewSize.width.toFloat().coerceAtLeast(1f)

        jpegReader = ImageReader.newInstance(chosenJpeg.width, chosenJpeg.height, ImageFormat.JPEG, 2).apply {
            setOnImageAvailableListener({ reader ->
                val img = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                val buffer = img.planes[0].buffer
                val bytes = ByteArray(buffer.remaining())
                buffer.get(bytes)
                img.close()
                val cap = activeCapture ?: return@setOnImageAvailableListener
                val rawBmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                val oriented = rawBmp?.let { orientCapturedBitmap(it, cap.jpegOrientationDeg) }
                var recycled = false
                synchronized(this@Camera2Controller) {
                    if (activeCapture?.id != cap.id || cap.finished) {
                        recycled = true
                    } else {
                        cap.jpegBitmap = oriented
                    }
                }
                if (recycled) {
                    oriented?.recycle()
                } else {
                    maybeFinishCapture()
                }
            }, backgroundHandler)
        }

        val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: intArrayOf()
        val hwLevel = chars.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL) ?: CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED
        if (caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW) &&
            hwLevel != CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY
        ) {
            val rawSizes = map.getOutputSizes(ImageFormat.RAW_SENSOR) ?: emptyArray()
            val chosenRaw = rawSizes.maxByOrNull { it.width * it.height }
            if (chosenRaw != null) {
                rawReader = ImageReader.newInstance(chosenRaw.width, chosenRaw.height, ImageFormat.RAW_SENSOR, 2).apply {
                    setOnImageAvailableListener({ reader ->
                        val img = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                        val cap = activeCapture
                        if (cap != null && cap.wantRaw) {
                            synchronized(this@Camera2Controller) {
                                cap.rawImage?.close()
                                cap.rawImage = img
                            }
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

    private fun computeJpegOrientationDegrees(): Int =
        CaptureOrientation.rotationDegrees(sensorOrientation, deviceRotationDeg, isFrontLens)

    private fun orientCapturedBitmap(bmp: Bitmap, degrees: Int): Bitmap {
        val oriented = if (degrees != 0) {
            val m = Matrix().apply { postRotate(degrees.toFloat()) }
            val out = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            if (out !== bmp) bmp.recycle()
            out
        } else {
            bmp
        }
        return if (isFrontLens && mirrorFront) {
            val m = Matrix().apply { postScale(-1f, 1f) }
            val flipped = Bitmap.createBitmap(oriented, 0, 0, oriented.width, oriented.height, m, true)
            if (flipped !== oriented) oriented.recycle()
            flipped
        } else oriented
    }

    @Suppress("DEPRECATION")
    private fun createPreviewSession() {
        val device = cameraDevice ?: return
        val texture = previewSurfaceTexture ?: return
        val handler = backgroundHandler ?: return

        runCatching { captureSession?.close() }
        captureSession = null
        previewSurface?.release()
        texture.setDefaultBufferSize(previewSize.width, previewSize.height)
        val surf = Surface(texture)
        previewSurface = surf

        val targets = mutableListOf(surf)
        jpegReader?.surface?.let { targets.add(it) }
        rawReader?.surface?.let { targets.add(it) }

        fun startSession(surfaceList: List<Surface>) {
            val builder = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
            builder.addTarget(surf)
            previewRequestBuilder = builder
            applyControlsToBuilder(builder, isStill = false)

            device.createCaptureSession(surfaceList, object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) {
                    if (cameraDevice == null) {
                        session.close()
                        return
                    }
                    captureSession = session
                    _isReady.value = true
                    _cameraError.value = null
                    updateRepeatingRequest()
                }

                override fun onConfigureFailed(session: CameraCaptureSession) {
                    // Fallback without RAW surface if hardware rejects preview+JPEG+RAW combo
                    if (rawReader != null && surfaceList.contains(rawReader?.surface)) {
                        rawReader?.close()
                        rawReader = null
                        runCatching { startSession(listOfNotNull(surf, jpegReader?.surface)) }
                    } else {
                        _isReady.value = false
                        _cameraError.value = "Preview session failed to configure"
                    }
                }
            }, handler)
        }

        runCatching { startSession(targets) }.onFailure {
            _cameraError.value = it.message
        }
    }

    private fun updateRepeatingRequest() {
        if (isAwaitingPrecapture) return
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

        // Exposure Modes: AUTO, SHUTTER_PRIORITY, ISO_PRIORITY, MANUAL
        when (c.exposureMode) {
            ExposureMode.MANUAL -> {
                builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
                builder.set(CaptureRequest.SENSOR_SENSITIVITY, c.iso.coerceIn(c.isoRangeMin, c.isoRangeMax))
                builder.set(CaptureRequest.SENSOR_EXPOSURE_TIME, c.shutterSpeedNs.coerceIn(c.minShutterNs, c.maxShutterNs))
            }
            ExposureMode.SHUTTER_PRIORITY -> {
                // Keep chosen shutter speed locked; dynamically balance ISO against live metered scene
                val liveEv = (_liveIso.value.toFloat() * _liveShutterNs.value.toFloat()).coerceAtLeast(1e6f)
                val targetShutter = c.shutterSpeedNs.coerceIn(c.minShutterNs, c.maxShutterNs)
                val balancedIso = (liveEv / targetShutter.toFloat()).roundToInt().coerceIn(c.isoRangeMin, c.isoRangeMax)
                builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
                builder.set(CaptureRequest.SENSOR_EXPOSURE_TIME, targetShutter)
                builder.set(CaptureRequest.SENSOR_SENSITIVITY, balancedIso)
            }
            ExposureMode.ISO_PRIORITY -> {
                // Keep chosen ISO locked; dynamically balance shutter speed against live metered scene
                val liveEv = (_liveIso.value.toFloat() * _liveShutterNs.value.toFloat()).coerceAtLeast(1e6f)
                val targetIso = c.iso.coerceIn(c.isoRangeMin, c.isoRangeMax)
                val balancedShutter = (liveEv / targetIso.toFloat()).toLong().coerceIn(c.minShutterNs, c.maxShutterNs)
                builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
                builder.set(CaptureRequest.SENSOR_SENSITIVITY, targetIso)
                builder.set(CaptureRequest.SENSOR_EXPOSURE_TIME, balancedShutter)
            }
            ExposureMode.AUTO -> {
                val aeMode = when {
                    isFrontLens -> CaptureRequest.CONTROL_AE_MODE_ON
                    currentFlashMode == FlashMode.ON -> CaptureRequest.CONTROL_AE_MODE_ON_ALWAYS_FLASH
                    currentFlashMode == FlashMode.AUTO -> CaptureRequest.CONTROL_AE_MODE_ON_AUTO_FLASH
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
        }

        // Flash / Torch (let AE drive flash firing on stills when AE_MODE_ON_*_FLASH is active)
        when (currentFlashMode) {
            FlashMode.TORCH -> builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_TORCH)
            else -> builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF)
        }

        // AE/AWB Lock
        builder.set(CaptureRequest.CONTROL_AE_LOCK, c.aeAfLocked)
        builder.set(CaptureRequest.CONTROL_AWB_LOCK, c.aeAfLocked)

        // Manual White Balance Kelvin (reset COLOR_CORRECTION_MODE cleanly when returning to AWB)
        if (!c.isWbAuto) {
            builder.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_OFF)
            builder.set(CaptureRequest.COLOR_CORRECTION_MODE, CaptureRequest.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX)
            builder.set(CaptureRequest.COLOR_CORRECTION_GAINS, kelvinToRggb(c.whiteBalanceKelvin))
            builder.set(
                CaptureRequest.COLOR_CORRECTION_TRANSFORM,
                ColorSpaceTransform(
                    arrayOf(
                        Rational(1, 1), Rational(0, 1), Rational(0, 1),
                        Rational(0, 1), Rational(1, 1), Rational(0, 1),
                        Rational(0, 1), Rational(0, 1), Rational(1, 1)
                    )
                )
            )
        } else {
            builder.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_AUTO)
            builder.set(CaptureRequest.COLOR_CORRECTION_MODE, CaptureRequest.COLOR_CORRECTION_MODE_FAST)
        }

        // Focus mode & persistent tap metering region
        if (c.isFocusManual && c.maxFocusDiopter > 0f) {
            builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
            val diopter = c.focusDistance.coerceIn(0f, 1f) * c.maxFocusDiopter
            builder.set(CaptureRequest.LENS_FOCUS_DISTANCE, diopter)
        } else {
            builder.set(
                CaptureRequest.CONTROL_AF_MODE,
                if (lastMeteringRegions != null) CaptureRequest.CONTROL_AF_MODE_AUTO
                else CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
            )
            lastMeteringRegions?.let { regions ->
                builder.set(CaptureRequest.CONTROL_AF_REGIONS, regions)
                builder.set(CaptureRequest.CONTROL_AE_REGIONS, regions)
            }
        }

        // Optical stabilization
        val availOis = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION) ?: intArrayOf()
        if (stabilizationEnabled && availOis.contains(CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON)) {
            builder.set(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON)
        } else if (availOis.contains(CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_OFF)) {
            builder.set(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_OFF)
        }
        // Zoom
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val zr = chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
            val clamped = if (zr != null) c.zoomRatio.coerceIn(zr.lower, zr.upper) else c.zoomRatio.coerceIn(1f, 8f)
            builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, clamped)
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

    private fun postRepeatingUpdate() {
        val handler = backgroundHandler
        if (handler != null && Looper.myLooper() != handler.looper) {
            handler.post { updateRepeatingRequest() }
        } else {
            updateRepeatingRequest()
        }
    }

    fun updateControls(transform: (ManualControlsState) -> ManualControlsState) {
        val wasLocked = _controls.value.aeAfLocked
        _controls.value = transform(_controls.value)
        postRepeatingUpdate()
        if (wasLocked && !_controls.value.aeAfLocked) scheduleFocusReset()
    }

    private val focusReset = Runnable {
        val handler = backgroundHandler ?: return@Runnable
        handler.post {
            val c = _controls.value
            if (lastMeteringRegions == null || c.aeAfLocked || c.isFocusManual) return@post
            lastMeteringRegions = null
            val area = activeCharacteristics?.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
                ?: return@post
            // Weight 0 clears the tapped region left on the reused request builder
            val none = arrayOf(MeteringRectangle(area, MeteringRectangle.METERING_WEIGHT_DONT_CARE))
            previewRequestBuilder?.set(CaptureRequest.CONTROL_AF_REGIONS, none)
            previewRequestBuilder?.set(CaptureRequest.CONTROL_AE_REGIONS, none)
            updateRepeatingRequest()
        }
    }

    /** Tap-to-focus is temporary: return to continuous focus after a few seconds. */
    private fun scheduleFocusReset() {
        mainHandler.removeCallbacks(focusReset)
        mainHandler.postDelayed(focusReset, 4000L)
    }

    fun setFlashMode(mode: FlashMode) {
        currentFlashMode = mode
        postRepeatingUpdate()
    }

    fun setMirrorFront(mirror: Boolean) {
        mirrorFront = mirror
    }

    fun setJpegQuality(quality: Int) {
        jpegQuality = quality.coerceIn(75, 100)
    }

    fun setStabilizationEnabled(enabled: Boolean) {
        stabilizationEnabled = enabled
        postRepeatingUpdate()
    }

    fun tapToFocusAndMeter(normalizedX: Float, normalizedY: Float) {
        val handler = backgroundHandler ?: return
        handler.post {
            val chars = activeCharacteristics ?: return@post
            val session = captureSession ?: return@post
            val builder = previewRequestBuilder ?: return@post
            val activeArray = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: return@post

            // Transform view coordinates using real sensorOrientation & mirroring
            val adjX = if (isFrontLens && mirrorFront) 1f - normalizedX else normalizedX
            val (sx, sy) = when (sensorOrientation) {
                90 -> normalizedY to (1f - adjX)
                270 -> (1f - normalizedY) to adjX
                180 -> (1f - adjX) to (1f - normalizedY)
                else -> adjX to normalizedY
            }

            // Account for digital zoom crop region so tapped point stays accurate at 2x-8x zoom
            val z = _controls.value.zoomRatio.coerceAtLeast(1f)
            val cropW = (activeArray.width() / z).toInt().coerceAtLeast(1)
            val cropH = (activeArray.height() / z).toInt().coerceAtLeast(1)
            val cropLeft = (activeArray.width() - cropW) / 2
            val cropTop = (activeArray.height() - cropH) / 2

            val cx = (cropLeft + sx * cropW).toInt().coerceIn(0, activeArray.width() - 1)
            val cy = (cropTop + sy * cropH).toInt().coerceIn(0, activeArray.height() - 1)
            val half = (min(cropW, cropH) * 0.08f).toInt().coerceAtLeast(16)
            val rect = Rect(
                (cx - half).coerceAtLeast(0),
                (cy - half).coerceAtLeast(0),
                (cx + half).coerceAtMost(activeArray.width()),
                (cy + half).coerceAtMost(activeArray.height())
            )
            val region = arrayOf(MeteringRectangle(rect, MeteringRectangle.METERING_WEIGHT_MAX - 1))
            lastMeteringRegions = region

            _controls.update { it.copy(isFocusManual = false) }
            builder.set(CaptureRequest.CONTROL_AF_REGIONS, region)
            builder.set(CaptureRequest.CONTROL_AE_REGIONS, region)
            builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_AUTO)
            builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_START)

            runCatching {
                session.capture(builder.build(), null, handler)
                builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_IDLE)
                // Keeps the live ISO/shutter callback attached
                updateRepeatingRequest()
            }
            scheduleFocusReset()
        }
    }

    fun capturePhoto(
        saveRawDng: Boolean,
        onResult: (CaptureResultBundle?) -> Unit
    ) {
        val device = cameraDevice ?: run { mainHandler.post { onResult(null) }; return }
        val session = captureSession ?: run { mainHandler.post { onResult(null) }; return }
        val jpegTarget = jpegReader?.surface ?: run { mainHandler.post { onResult(null) }; return }
        val handler = backgroundHandler ?: run { mainHandler.post { onResult(null) }; return }

        val cap: PendingCapture
        synchronized(this) {
            if (activeCapture != null) {
                mainHandler.post { onResult(null) }
                return
            }
            val wantRaw = saveRawDng && rawReader != null
            val dngUri = if (wantRaw) mediaRepository.createDngOutputUri() else null
            cap = PendingCapture(
                id = ++captureCounter,
                wantRaw = wantRaw && dngUri != null,
                dngUri = dngUri,
                jpegOrientationDeg = computeJpegOrientationDegrees(),
                callback = onResult
            )
            activeCapture = cap

            // 8-second safety watchdog so UI never locks up if HAL drops a frame
            val timeout = Runnable { abortActiveCapture(cap.id) }
            captureTimeoutRunnable = timeout
            mainHandler.postDelayed(timeout, 8000L)
        }

        val needsFlashPrecapture = !isFrontLens &&
            _controls.value.exposureMode == ExposureMode.AUTO &&
            (currentFlashMode == FlashMode.ON || currentFlashMode == FlashMode.AUTO)

        if (needsFlashPrecapture && previewRequestBuilder != null) {
            runFlashPrecaptureThenCapture(device, session, jpegTarget, handler, cap)
        } else {
            handler.post { issueStillCapture(device, session, jpegTarget, handler, cap) }
        }
    }

    private fun runFlashPrecaptureThenCapture(
        device: CameraDevice,
        session: CameraCaptureSession,
        jpegTarget: Surface,
        handler: Handler,
        cap: PendingCapture
    ) {
        handler.post {
            val builder = previewRequestBuilder ?: run {
                issueStillCapture(device, session, jpegTarget, handler, cap)
                return@post
            }
            var sawPrecapture = false
            var framesSeen = 0
            var fired = false

            fun fireOnce() {
                val stillActive: Boolean
                synchronized(this) {
                    if (fired) return
                    fired = true
                    isAwaitingPrecapture = false
                    precaptureTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
                    precaptureTimeoutRunnable = null
                    stillActive = activeCapture?.id == cap.id && !cap.finished
                }
                if (!stillActive) return
                runCatching {
                    builder.set(CaptureRequest.CONTROL_AE_PRECAPTURE_TRIGGER, CameraMetadata.CONTROL_AE_PRECAPTURE_TRIGGER_IDLE)
                }
                issueStillCapture(device, session, jpegTarget, handler, cap)
                postRepeatingUpdate()
            }

            // 1.5s fallback so quirky HALs never stall capture waiting on AE_STATE
            val preTimeout = Runnable { handler.post { fireOnce() } }
            synchronized(this) {
                if (activeCapture?.id != cap.id || cap.finished) return@post
                isAwaitingPrecapture = true
                precaptureTimeoutRunnable = preTimeout
            }
            mainHandler.postDelayed(preTimeout, 1500L)

            val precapCallback = object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureCompleted(
                    s: CameraCaptureSession,
                    request: CaptureRequest,
                    result: TotalCaptureResult
                ) {
                    if (fired || activeCapture?.id != cap.id || cap.finished) return
                    framesSeen++
                    val aeState = result.get(CaptureResult.CONTROL_AE_STATE)
                    if (aeState == CaptureResult.CONTROL_AE_STATE_PRECAPTURE) {
                        sawPrecapture = true
                    } else if (sawPrecapture && aeState != CaptureResult.CONTROL_AE_STATE_SEARCHING) {
                        fireOnce()
                    } else if (framesSeen >= 4 && (
                        aeState == CaptureResult.CONTROL_AE_STATE_CONVERGED ||
                            aeState == CaptureResult.CONTROL_AE_STATE_FLASH_REQUIRED ||
                            aeState == CaptureResult.CONTROL_AE_STATE_LOCKED
                        )
                    ) {
                        fireOnce()
                    }
                }
            }

            runCatching {
                applyControlsToBuilder(builder, isStill = false)
                builder.set(CaptureRequest.CONTROL_AE_PRECAPTURE_TRIGGER, CameraMetadata.CONTROL_AE_PRECAPTURE_TRIGGER_START)
                session.capture(builder.build(), precapCallback, handler)
                builder.set(CaptureRequest.CONTROL_AE_PRECAPTURE_TRIGGER, CameraMetadata.CONTROL_AE_PRECAPTURE_TRIGGER_IDLE)
                session.setRepeatingRequest(builder.build(), precapCallback, handler)
            }.onFailure {
                fireOnce()
            }
        }
    }

    private fun issueStillCapture(
        device: CameraDevice,
        session: CameraCaptureSession,
        jpegTarget: Surface,
        handler: Handler,
        cap: PendingCapture
    ) {
        if (activeCapture?.id != cap.id || cap.finished) return
        runCatching {
            val builder = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE)
            builder.addTarget(jpegTarget)
            if (cap.wantRaw) rawReader?.surface?.let { builder.addTarget(it) }
            builder.set(CaptureRequest.JPEG_QUALITY, jpegQuality.toByte())
            // Ask the HAL for unrotated pixels: some devices rotate and others only tag EXIF,
            // so rotating once in orientCapturedBitmap() is the only consistent option.
            builder.set(CaptureRequest.JPEG_ORIENTATION, 0)
            applyControlsToBuilder(builder, isStill = true)

            session.capture(builder.build(), object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureCompleted(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    result: TotalCaptureResult
                ) {
                    synchronized(this@Camera2Controller) {
                        if (activeCapture?.id == cap.id) cap.result = result
                    }
                    maybeFinishCapture()
                }

                override fun onCaptureFailed(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    failure: CaptureFailure
                ) {
                    abortActiveCapture(cap.id)
                }
            }, handler)
        }.onFailure {
            abortActiveCapture(cap.id)
        }
    }

    private fun abortActiveCapture(captureId: Long) {
        val cb: ((CaptureResultBundle?) -> Unit)?
        val orphanDng: Uri?
        val bmpToRecycle: Bitmap?
        synchronized(this) {
            val cap = activeCapture ?: return
            if (cap.id != captureId || cap.finished) return
            cap.finished = true
            activeCapture = null
            isAwaitingPrecapture = false
            captureTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
            captureTimeoutRunnable = null
            precaptureTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
            precaptureTimeoutRunnable = null
            cap.rawImage?.close()
            cap.rawImage = null
            bmpToRecycle = cap.jpegBitmap
            cap.jpegBitmap = null
            orphanDng = cap.dngUri
            cb = cap.callback
        }
        bmpToRecycle?.recycle()
        if (orphanDng != null) {
            val bg = backgroundHandler
            if (bg != null) {
                bg.post { mediaRepository.deleteMedia(orphanDng) }
            } else {
                Thread { mediaRepository.deleteMedia(orphanDng) }.start()
            }
        }
        cb?.let { mainHandler.post { it(null) } }
    }

    private fun maybeFinishCapture() {
        val cap: PendingCapture
        val bmp: Bitmap
        val res: TotalCaptureResult?
        val rawImg: android.media.Image?
        val chars = activeCharacteristics
        synchronized(this) {
            val cur = activeCapture ?: return
            if (cur.finished) return
            val j = cur.jpegBitmap ?: return
            if (cur.wantRaw && (cur.rawImage == null || cur.result == null)) return
            cur.finished = true
            activeCapture = null
            captureTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
            captureTimeoutRunnable = null
            cap = cur
            bmp = j
            res = cur.result
            rawImg = cur.rawImage
            cur.rawImage = null
        }

        // Write DNG outside the synchronized monitor to avoid deadlocks
        var savedDngUri: Uri? = null
        if (cap.wantRaw && rawImg != null && res != null && chars != null && cap.dngUri != null) {
            val ok = runCatching {
                context.contentResolver.openOutputStream(cap.dngUri)?.use { os ->
                    DngCreator(chars, res).use { creator ->
                        creator.setOrientation(ExifHelper.exifOrientationFromDegrees(cap.jpegOrientationDeg))
                        creator.writeImage(os, rawImg)
                    }
                } ?: error("Null DNG stream")
            }.isSuccess
            rawImg.close()
            if (ok) {
                mediaRepository.finalizeDngOutputUri(cap.dngUri)
                savedDngUri = cap.dngUri
            } else {
                mediaRepository.deleteMedia(cap.dngUri)
            }
        } else {
            rawImg?.close()
        }

        val bundle = CaptureResultBundle(
            bitmap = bmp,
            dngUri = savedDngUri,
            iso = res?.get(CaptureResult.SENSOR_SENSITIVITY) ?: _liveIso.value,
            shutterNs = res?.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: _liveShutterNs.value
        )
        mainHandler.post { cap.callback(bundle) }
    }

    fun closeCamera(clearPending: Boolean = true) {
        _isReady.value = false
        if (clearPending) pendingLensIdToOpen = null
        mainHandler.removeCallbacks(focusReset)
        synchronized(this) {
            precaptureTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
            precaptureTimeoutRunnable = null
            isAwaitingPrecapture = false
        }
        activeCapture?.let { abortActiveCapture(it.id) }
        runCatching { captureSession?.close() }
        captureSession = null
        previewSurface?.release()
        previewSurface = null
        val dev = cameraDevice
        cameraDevice = null
        if (dev != null) {
            isClosingCamera = true
            runCatching { dev.close() }.onFailure {
                isClosingCamera = false
                runCatching { jpegReader?.close() }
                jpegReader = null
                runCatching { rawReader?.close() }
                rawReader = null
            }
        } else if (isOpeningCamera) {
            closeRequestedDuringOpen = true
        } else {
            runCatching { jpegReader?.close() }
            jpegReader = null
            runCatching { rawReader?.close() }
            rawReader = null
        }
    }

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
        val rGain = (1.0 / red.coerceIn(0.35, 1.0)).toFloat().coerceIn(1f, 3.2f)
        val gGain = (1.0 / green.coerceIn(0.45, 1.0)).toFloat().coerceIn(1f, 2.2f)
        val bGain = (1.0 / blue.coerceIn(0.32, 1.0)).toFloat().coerceIn(1f, 3.4f)
        return RggbChannelVector(rGain, gGain, gGain, bGain)
    }
}
