package com.oddshot.camera.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.oddshot.camera.engine.FilmShaderEngine
import com.oddshot.camera.engine.FilmShaderUniforms
import com.oddshot.camera.engine.HistogramAnalyzer
import com.oddshot.camera.model.HistogramData
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

@Composable
fun GlCameraPreview(
    uniforms: FilmShaderUniforms,
    lutBitmap: Bitmap?,
    doubleExposureBitmap: Bitmap?,
    sampleHistogram: Boolean,
    feedAspectRatio: Float,
    accentColor: Color,
    onSurfaceTextureReady: (SurfaceTexture) -> Unit,
    onSurfaceTextureDestroyed: () -> Unit,
    onResumeCamera: () -> Unit,
    onTapFocus: (Float, Float) -> Unit,
    onPinchZoom: (Float) -> Unit,
    onDoubleTapFlip: () -> Unit,
    onHistogramUpdate: (HistogramData) -> Unit,
    modifier: Modifier = Modifier
) {
    // Always read fresh lambdas inside pointerInput(Unit) to avoid stale closures
    val curTapFocus by rememberUpdatedState(onTapFocus)
    val curPinchZoom by rememberUpdatedState(onPinchZoom)
    val curDoubleTapFlip by rememberUpdatedState(onDoubleTapFlip)
    val curResume by rememberUpdatedState(onResumeCamera)
    val curDestroyed by rememberUpdatedState(onSurfaceTextureDestroyed)
    val curReady by rememberUpdatedState(onSurfaceTextureReady)
    val curHistogram by rememberUpdatedState(onHistogramUpdate)
    val curFeedAspect by rememberUpdatedState(feedAspectRatio)

    var focusRingPoint by remember { mutableStateOf<Offset?>(null) }
    var focusRingTrigger by remember { mutableIntStateOf(0) }
    val focusAlpha by animateFloatAsState(
        targetValue = if (focusRingPoint != null) 1f else 0f,
        animationSpec = spring(stiffness = 450f),
        label = "focusAlpha"
    )
    val focusScale by animateFloatAsState(
        targetValue = if (focusRingPoint != null) 1f else 1.45f,
        animationSpec = spring(dampingRatio = 0.58f, stiffness = 420f),
        label = "focusScale"
    )

    LaunchedEffect(focusRingTrigger) {
        if (focusRingPoint != null) {
            kotlinx.coroutines.delay(950)
            focusRingPoint = null
        }
    }

    val glViewRef = remember { mutableStateOf<GLSurfaceView?>(null) }
    val rendererHolder = remember { mutableStateOf<OddShotGlRenderer?>(null) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val lifecycleOwner = LocalLifecycleOwner.current

    // Properly pause/resume GLSurfaceView AND re-open Camera2 on ON_RESUME!
    DisposableEffect(lifecycleOwner) {
        var glPaused = false
        val obs = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    glPaused = false
                    glViewRef.value?.onResume()
                    curResume()
                }
                Lifecycle.Event.ON_PAUSE -> {
                    glPaused = true
                    glViewRef.value?.onPause()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(obs)
            mainHandler.removeCallbacksAndMessages(null)
            val glView = glViewRef.value
            val renderer = rendererHolder.value
            if (glView != null && renderer != null && !glPaused) {
                val latch = java.util.concurrent.CountDownLatch(1)
                glView.queueEvent {
                    try {
                        renderer.release()
                    } finally {
                        latch.countDown()
                    }
                }
                runCatching { latch.await(150L, java.util.concurrent.TimeUnit.MILLISECONDS) }
                renderer.releaseNonGl()
                glView.onPause()
            } else {
                renderer?.releaseNonGl()
                glView?.onPause()
            }
            curDestroyed()
        }
    }

    Box(
        modifier = modifier
            .background(Color(0xFF0A0A0D))
            .pointerInput(Unit) {
                detectTransformGestures { _, _, zoom, _ ->
                    if (kotlin.math.abs(zoom - 1f) > 0.01f) {
                        curPinchZoom(zoom)
                    }
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { curDoubleTapFlip() },
                    onTap = { offset ->
                        val rawX = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        val rawY = (offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        val (nx, ny) = com.oddshot.camera.util.PreviewCrop.mapTap(
                            nx = rawX,
                            ny = rawY,
                            viewWidth = size.width,
                            viewHeight = size.height,
                            feedAspectRatio = curFeedAspect
                        )
                        focusRingPoint = offset
                        focusRingTrigger++
                        curTapFocus(nx, ny)
                    }
                )
            }
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx: Context ->
                GLSurfaceView(ctx).apply {
                    setEGLContextClientVersion(2)
                    setEGLConfigChooser(8, 8, 8, 8, 0, 0)
                    preserveEGLContextOnPause = true
                    val renderer = OddShotGlRenderer(
                        onSurfaceTextureReady = { st -> mainHandler.post { curReady(st) } },
                        onHistogramSampled = { hist -> mainHandler.post { curHistogram(hist) } }
                    )
                    rendererHolder.value = renderer
                    setRenderer(renderer)
                    renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                    glViewRef.value = this
                }
            },
            update = { _ ->
                rendererHolder.value?.let { r ->
                    r.uniforms = uniforms
                    r.feedAspectRatio = feedAspectRatio
                    r.setLutBitmap(lutBitmap)
                    r.setDoubleExposureBitmap(doubleExposureBitmap)
                    r.sampleHistogram = sampleHistogram
                }
            }
        )

        val pt = focusRingPoint
        if (pt != null && focusAlpha > 0.02f) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val half = 34f * density * focusScale
                val len = half * 0.42f
                val stroke = 2.2f * density
                val col = accentColor.copy(alpha = focusAlpha)
                val l = pt.x - half
                val t = pt.y - half
                val r = pt.x + half
                val b = pt.y + half
                drawLine(col, Offset(l, t), Offset(l + len, t), stroke)
                drawLine(col, Offset(l, t), Offset(l, t + len), stroke)
                drawLine(col, Offset(r, t), Offset(r - len, t), stroke)
                drawLine(col, Offset(r, t), Offset(r, t + len), stroke)
                drawLine(col, Offset(l, b), Offset(l + len, b), stroke)
                drawLine(col, Offset(l, b), Offset(l, b - len), stroke)
                drawLine(col, Offset(r, b), Offset(r - len, b), stroke)
                drawLine(col, Offset(r, b), Offset(r, b - len), stroke)
                drawRect(
                    color = col.copy(alpha = focusAlpha * 0.3f),
                    topLeft = Offset(pt.x - 4f * density, pt.y - 4f * density),
                    size = Size(8f * density, 8f * density),
                    style = Stroke(width = 1.2f * density)
                )
            }
        }
    }
}

private class OddShotGlRenderer(
    private val onSurfaceTextureReady: (SurfaceTexture) -> Unit,
    private val onHistogramSampled: (HistogramData) -> Unit
) : GLSurfaceView.Renderer {

    @Volatile var uniforms: FilmShaderUniforms = FilmShaderUniforms()
    @Volatile var sampleHistogram: Boolean = false
    @Volatile var feedAspectRatio: Float = 0.75f

    private var program = 0
    private var oesTexId = 0
    private var lutTexId = 0
    private var doubleExpTexId = 0
    @Volatile private var surfaceTexture: SurfaceTexture? = null
    private val texMatrix = FloatArray(16)
    private var viewWidth = 1
    private var viewHeight = 1
    private var startTimeMs = System.currentTimeMillis()
    private var frameCounter = 0

    // Cached GL uniform/attribute locations (eliminates 32 lookups per frame!)
    private var locPos = -1
    private var locTex = -1
    private var locTexMatrix = -1
    private var locScale = -1
    private var locTexelSize = -1
    private var locTime = -1
    private var locTexture = -1
    private var locLutTex = -1
    private var locDoubleExpTex = -1
    private var locExposure = -1
    private var locContrast = -1
    private var locSaturation = -1
    private var locTemp = -1
    private var locTint = -1
    private var locFade = -1
    private var locShadowTint = -1
    private var locHighlightTint = -1
    private var locChannelScale = -1
    private var locGrain = -1
    private var locHalation = -1
    private var locBloom = -1
    private var locVignette = -1
    private var locCA = -1
    private var locLightLeak = -1
    private var locLightLeakHue = -1
    private var locLeakSeed = -1
    private var locDust = -1
    private var locScanlines = -1
    private var locGateWeave = -1
    private var locFilmIntensity = -1
    private var locLutSize = -1
    private var locLutIntensity = -1
    private var locLensMode = -1
    private var locShowZebras = -1
    private var locZebraThreshold = -1
    private var locShowPeaking = -1
    private var locPeakingColor = -1
    private var locDoubleExpAlpha = -1
    private var locDoubleExpAspect = -1
    private var locFlashGel = -1
    private var locFlashGelStrength = -1
    private var locHdrAmount = -1
    private var locAspect = -1

    @Volatile private var pendingLutBitmap: Bitmap? = null
    @Volatile private var lutNeedsUpload = false
    private var lastLutRef: Bitmap? = null

    @Volatile private var pendingDoubleExpBitmap: Bitmap? = null
    @Volatile private var doubleExpNeedsUpload = false
    private var lastDoubleExpRef: Bitmap? = null

    private var readBuffer: ByteBuffer? = null
    private var histPixels: IntArray? = null
    @Volatile private var histBitmap: Bitmap? = null

    private val quadCoords = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
    private val texCoords = floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f)
    private val vertexBuf: FloatBuffer = ByteBuffer.allocateDirect(quadCoords.size * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(quadCoords); position(0) }
    private val texBuf: FloatBuffer = ByteBuffer.allocateDirect(texCoords.size * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(texCoords); position(0) }

    fun setLutBitmap(bmp: Bitmap?) {
        if (bmp !== lastLutRef) {
            lastLutRef = bmp
            pendingLutBitmap = bmp
            lutNeedsUpload = true
        }
    }

    fun setDoubleExposureBitmap(bmp: Bitmap?) {
        if (bmp !== lastDoubleExpRef) {
            lastDoubleExpRef = bmp
            pendingDoubleExpBitmap = bmp
            doubleExpNeedsUpload = true
        }
    }

    @Synchronized
    fun releaseNonGl() {
        runCatching { surfaceTexture?.release() }
        surfaceTexture = null
        histPixels = null
        readBuffer = null
    }

    fun release() {
        releaseNonGl()
        histBitmap?.let { if (!it.isRecycled) it.recycle() }
        histBitmap = null
        if (program != 0) {
            runCatching { GLES20.glDeleteProgram(program) }
            program = 0
        }
        val toDelete = intArrayOf(oesTexId, lutTexId, doubleExpTexId).filter { it != 0 }.toIntArray()
        if (toDelete.isNotEmpty()) {
            runCatching { GLES20.glDeleteTextures(toDelete.size, toDelete, 0) }
        }
        oesTexId = 0
        lutTexId = 0
        doubleExpTexId = 0
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.03f, 0.03f, 0.04f, 1f)
        program = createProgram(FilmShaderEngine.VERTEX_SHADER, FilmShaderEngine.FRAGMENT_SHADER_OES)
        cacheLocations(program)

        val texIds = IntArray(3)
        GLES20.glGenTextures(3, texIds, 0)
        oesTexId = texIds[0]
        lutTexId = texIds[1]
        doubleExpTexId = texIds[2]

        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        init2dTexture(lutTexId)
        init2dTexture(doubleExpTexId)

        val st = SurfaceTexture(oesTexId)
        surfaceTexture = st
        android.opengl.Matrix.setIdentityM(texMatrix, 0)
        onSurfaceTextureReady(st)
    }

    private fun cacheLocations(p: Int) {
        locPos = GLES20.glGetAttribLocation(p, "aPosition")
        locTex = GLES20.glGetAttribLocation(p, "aTexCoord")
        locTexMatrix = GLES20.glGetUniformLocation(p, "uTexMatrix")
        locScale = GLES20.glGetUniformLocation(p, "uScale")
        locTexelSize = GLES20.glGetUniformLocation(p, "uTexelSize")
        locTime = GLES20.glGetUniformLocation(p, "uTime")
        locTexture = GLES20.glGetUniformLocation(p, "uTexture")
        locLutTex = GLES20.glGetUniformLocation(p, "uLutTexture")
        locDoubleExpTex = GLES20.glGetUniformLocation(p, "uDoubleExpTex")
        locExposure = GLES20.glGetUniformLocation(p, "uExposure")
        locContrast = GLES20.glGetUniformLocation(p, "uContrast")
        locSaturation = GLES20.glGetUniformLocation(p, "uSaturation")
        locTemp = GLES20.glGetUniformLocation(p, "uTemperature")
        locTint = GLES20.glGetUniformLocation(p, "uTint")
        locFade = GLES20.glGetUniformLocation(p, "uFade")
        locShadowTint = GLES20.glGetUniformLocation(p, "uShadowTint")
        locHighlightTint = GLES20.glGetUniformLocation(p, "uHighlightTint")
        locChannelScale = GLES20.glGetUniformLocation(p, "uChannelScale")
        locGrain = GLES20.glGetUniformLocation(p, "uGrain")
        locHalation = GLES20.glGetUniformLocation(p, "uHalation")
        locBloom = GLES20.glGetUniformLocation(p, "uBloom")
        locVignette = GLES20.glGetUniformLocation(p, "uVignette")
        locCA = GLES20.glGetUniformLocation(p, "uChromaticAberration")
        locLightLeak = GLES20.glGetUniformLocation(p, "uLightLeak")
        locLightLeakHue = GLES20.glGetUniformLocation(p, "uLightLeakHue")
        locLeakSeed = GLES20.glGetUniformLocation(p, "uLeakSeed")
        locDust = GLES20.glGetUniformLocation(p, "uDust")
        locScanlines = GLES20.glGetUniformLocation(p, "uScanlines")
        locGateWeave = GLES20.glGetUniformLocation(p, "uGateWeave")
        locFilmIntensity = GLES20.glGetUniformLocation(p, "uFilmIntensity")
        locLutSize = GLES20.glGetUniformLocation(p, "uLutSize")
        locLutIntensity = GLES20.glGetUniformLocation(p, "uLutIntensity")
        locLensMode = GLES20.glGetUniformLocation(p, "uLensMode")
        locShowZebras = GLES20.glGetUniformLocation(p, "uShowZebras")
        locZebraThreshold = GLES20.glGetUniformLocation(p, "uZebraThreshold")
        locShowPeaking = GLES20.glGetUniformLocation(p, "uShowPeaking")
        locPeakingColor = GLES20.glGetUniformLocation(p, "uPeakingColor")
        locDoubleExpAlpha = GLES20.glGetUniformLocation(p, "uDoubleExpAlpha")
        locDoubleExpAspect = GLES20.glGetUniformLocation(p, "uDoubleExpAspect")
        locFlashGel = GLES20.glGetUniformLocation(p, "uFlashGel")
        locFlashGelStrength = GLES20.glGetUniformLocation(p, "uFlashGelStrength")
        locHdrAmount = GLES20.glGetUniformLocation(p, "uHdrAmount")
        locAspect = GLES20.glGetUniformLocation(p, "uAspect")
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewWidth = width.coerceAtLeast(1)
        viewHeight = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewWidth, viewHeight)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        val st = surfaceTexture ?: return
        if (program == 0) return
        runCatching {
            st.updateTexImage()
            st.getTransformMatrix(texMatrix)
        }

        if (lutNeedsUpload) {
            lutNeedsUpload = false
            uploadBitmapToTexture(lutTexId, pendingLutBitmap)
        }
        if (doubleExpNeedsUpload) {
            doubleExpNeedsUpload = false
            uploadBitmapToTexture(doubleExpTexId, pendingDoubleExpBitmap)
        }

        val u = uniforms
        val timeSec = ((System.currentTimeMillis() - startTimeMs) % 120000L) / 1000f

        // Compute true center-crop UV scale so camera feed NEVER stretches on 1:1 / 16:9 / XPAN
        val viewAspect = viewWidth.toFloat() / viewHeight.toFloat().coerceAtLeast(1f)
        val feedAspect = feedAspectRatio.coerceIn(0.3f, 3.0f)
        val scaleX = if (viewAspect < feedAspect) viewAspect / feedAspect else 1f
        val scaleY = if (viewAspect > feedAspect) feedAspect / viewAspect else 1f

        GLES20.glUseProgram(program)
        GLES20.glEnableVertexAttribArray(locPos)
        GLES20.glVertexAttribPointer(locPos, 2, GLES20.GL_FLOAT, false, 0, vertexBuf)
        GLES20.glEnableVertexAttribArray(locTex)
        GLES20.glVertexAttribPointer(locTex, 2, GLES20.GL_FLOAT, false, 0, texBuf)

        GLES20.glUniformMatrix4fv(locTexMatrix, 1, false, texMatrix, 0)
        GLES20.glUniform2f(locScale, scaleX, scaleY)
        GLES20.glUniform2f(locTexelSize, 1f / viewWidth, 1f / viewHeight)
        GLES20.glUniform1f(locTime, timeSec)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId)
        GLES20.glUniform1i(locTexture, 0)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, lutTexId)
        GLES20.glUniform1i(locLutTex, 1)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE2)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, doubleExpTexId)
        GLES20.glUniform1i(locDoubleExpTex, 2)

        GLES20.glUniform1f(locExposure, u.exposure)
        GLES20.glUniform1f(locContrast, u.contrast)
        GLES20.glUniform1f(locSaturation, u.saturation)
        GLES20.glUniform1f(locTemp, u.temperature)
        GLES20.glUniform1f(locTint, u.tint)
        GLES20.glUniform1f(locFade, u.fade)
        GLES20.glUniform3f(locShadowTint, u.shadowR, u.shadowG, u.shadowB)
        GLES20.glUniform3f(locHighlightTint, u.highlightR, u.highlightG, u.highlightB)
        GLES20.glUniform3f(locChannelScale, u.redScale, u.greenScale, u.blueScale)
        GLES20.glUniform1f(locGrain, u.grain)
        GLES20.glUniform1f(locHalation, u.halation)
        GLES20.glUniform1f(locBloom, u.bloom)
        GLES20.glUniform1f(locVignette, u.vignette)
        GLES20.glUniform1f(locCA, u.chromaticAberration)
        GLES20.glUniform1f(locLightLeak, u.lightLeak)
        GLES20.glUniform1f(locLightLeakHue, u.lightLeakHue)
        GLES20.glUniform1f(locLeakSeed, u.leakSeed)
        GLES20.glUniform1f(locDust, u.dust)
        GLES20.glUniform1f(locScanlines, u.scanlines)
        GLES20.glUniform1f(locGateWeave, u.gateWeave)
        GLES20.glUniform1f(locFilmIntensity, u.filmIntensity)
        GLES20.glUniform1f(locLutSize, u.lutSize)
        GLES20.glUniform1f(locLutIntensity, u.lutIntensity)
        GLES20.glUniform1i(locLensMode, u.lensMode)
        GLES20.glUniform1i(locShowZebras, if (u.showZebras) 1 else 0)
        GLES20.glUniform1f(locZebraThreshold, u.zebraThreshold)
        GLES20.glUniform1i(locShowPeaking, if (u.showPeaking) 1 else 0)
        GLES20.glUniform3f(locPeakingColor, u.peakingR, u.peakingG, u.peakingB)
        GLES20.glUniform1f(locDoubleExpAlpha, u.doubleExpAlpha)
        GLES20.glUniform1f(locDoubleExpAspect, u.doubleExpAspect)
        GLES20.glUniform3f(locFlashGel, u.flashGelR, u.flashGelG, u.flashGelB)
        GLES20.glUniform1f(locFlashGelStrength, u.flashGelStrength)
        GLES20.glUniform1f(locHdrAmount, u.hdrAmount)
        GLES20.glUniform1f(locAspect, viewAspect)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glDisableVertexAttribArray(locPos)
        GLES20.glDisableVertexAttribArray(locTex)

        // Throttled full-frame 3x3 grid histogram readback reusing a single 48x48 Bitmap (zero GC churn)
        frameCounter++
        if (sampleHistogram && frameCounter % 15 == 0 && viewWidth >= 64 && viewHeight >= 64) {
            val patch = 16
            val grid = 3
            val total = patch * grid // 48x48
            val buf = readBuffer ?: ByteBuffer.allocateDirect(patch * patch * 4).order(ByteOrder.nativeOrder()).also {
                readBuffer = it
            }
            val pixels = histPixels ?: IntArray(total * total).also { histPixels = it }
            for (gy in 0 until grid) {
                val py = (((gy + 0.5f) / grid) * viewHeight - patch * 0.5f)
                    .toInt().coerceIn(0, (viewHeight - patch).coerceAtLeast(0))
                for (gx in 0 until grid) {
                    val px = (((gx + 0.5f) / grid) * viewWidth - patch * 0.5f)
                        .toInt().coerceIn(0, (viewWidth - patch).coerceAtLeast(0))
                    buf.rewind()
                    GLES20.glReadPixels(
                        px, py, patch, patch,
                        GLES20.GL_RGBA,
                        GLES20.GL_UNSIGNED_BYTE,
                        buf
                    )
                    buf.rewind()
                    for (row in 0 until patch) {
                        val dstRow = (gy * patch + row) * total + gx * patch
                        for (col in 0 until patch) {
                            val r = buf.get().toInt() and 0xFF
                            val g = buf.get().toInt() and 0xFF
                            val b = buf.get().toInt() and 0xFF
                            buf.get() // alpha
                            pixels[dstRow + col] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                        }
                    }
                }
            }
            val bmp = histBitmap?.takeIf { !it.isRecycled && it.width == total && it.height == total }
                ?: Bitmap.createBitmap(total, total, Bitmap.Config.ARGB_8888).also { histBitmap = it }
            bmp.setPixels(pixels, 0, total, 0, 0, total, total)
            val hist = HistogramAnalyzer.analyze(bmp)
            onHistogramSampled(hist)
        }
    }

    private fun init2dTexture(texId: Int) {
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        val tiny = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, tiny, 0)
        tiny.recycle()
    }

    private fun uploadBitmapToTexture(texId: Int, bmp: Bitmap?) {
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        if (bmp != null && !bmp.isRecycled) {
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
        } else {
            val tiny = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, tiny, 0)
            tiny.recycle()
        }
    }

    private fun createProgram(vertexSrc: String, fragSrc: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertexSrc)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragSrc)
        if (vs == 0 || fs == 0) return 0
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, linkStatus, 0)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        return if (linkStatus[0] == GLES20.GL_TRUE) prog else {
            GLES20.glDeleteProgram(prog)
            0
        }
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        return if (status[0] == GLES20.GL_TRUE) shader else {
            GLES20.glDeleteShader(shader)
            0
        }
    }
}
