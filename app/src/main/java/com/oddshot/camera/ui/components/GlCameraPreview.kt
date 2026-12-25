package com.oddshot.camera.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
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
    accentColor: Color,
    onSurfaceTextureReady: (SurfaceTexture) -> Unit,
    onSurfaceTextureDestroyed: () -> Unit,
    onTapFocus: (Float, Float) -> Unit,
    onPinchZoom: (Float) -> Unit,
    onDoubleTapFlip: () -> Unit,
    onHistogramUpdate: (HistogramData) -> Unit,
    modifier: Modifier = Modifier
) {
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

    val rendererHolder = remember { mutableStateOf<OddShotGlRenderer?>(null) }

    Box(
        modifier = modifier
            .background(Color(0xFF0A0A0D))
            .pointerInput(Unit) {
                detectTransformGestures { _, _, zoom, _ ->
                    if (kotlin.math.abs(zoom - 1f) > 0.01f) {
                        onPinchZoom(zoom)
                    }
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { onDoubleTapFlip() },
                    onTap = { offset ->
                        val nx = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        val ny = (offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        focusRingPoint = offset
                        focusRingTrigger++
                        onTapFocus(nx, ny)
                    }
                )
            }
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx: Context ->
                GLSurfaceView(ctx).apply {
                    setEGLContextClientVersion(2)
                    preserveEGLContextOnPause = true
                    val renderer = OddShotGlRenderer(
                        onSurfaceTextureReady = onSurfaceTextureReady,
                        onSurfaceTextureDestroyed = onSurfaceTextureDestroyed,
                        onHistogramSampled = onHistogramUpdate
                    )
                    rendererHolder.value = renderer
                    setRenderer(renderer)
                    renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                }
            },
            update = { _ ->
                rendererHolder.value?.let { r ->
                    r.uniforms = uniforms
                    r.setLutBitmap(lutBitmap)
                    r.setDoubleExposureBitmap(doubleExposureBitmap)
                    r.sampleHistogram = sampleHistogram
                }
            }
        )

        // Tactile animated focus reticle bracket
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
                // Corner brackets
                drawLine(col, Offset(l, t), Offset(l + len, t), stroke)
                drawLine(col, Offset(l, t), Offset(l, t + len), stroke)
                drawLine(col, Offset(r, t), Offset(r - len, t), stroke)
                drawLine(col, Offset(r, t), Offset(r, t + len), stroke)
                drawLine(col, Offset(l, b), Offset(l + len, b), stroke)
                drawLine(col, Offset(l, b), Offset(l, b - len), stroke)
                drawLine(col, Offset(r, b), Offset(r - len, b), stroke)
                drawLine(col, Offset(r, b), Offset(r, b - len), stroke)
                // Center precision dot
                drawRect(
                    color = col.copy(alpha = focusAlpha * 0.3f),
                    topLeft = Offset(pt.x - 4f * density, pt.y - 4f * density),
                    size = Size(8f * density, 8f * density),
                    style = Stroke(width = 1.2f * density)
                )
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            onSurfaceTextureDestroyed()
        }
    }
}

private class OddShotGlRenderer(
    private val onSurfaceTextureReady: (SurfaceTexture) -> Unit,
    private val onSurfaceTextureDestroyed: () -> Unit,
    private val onHistogramSampled: (HistogramData) -> Unit
) : GLSurfaceView.Renderer {

    @Volatile var uniforms: FilmShaderUniforms = FilmShaderUniforms()
    @Volatile var sampleHistogram: Boolean = false

    private var program = 0
    private var oesTexId = 0
    private var lutTexId = 0
    private var doubleExpTexId = 0
    private var surfaceTexture: SurfaceTexture? = null
    private val texMatrix = FloatArray(16)
    private var viewWidth = 1
    private var viewHeight = 1
    private var startTimeMs = System.currentTimeMillis()
    private var frameCounter = 0

    @Volatile private var pendingLutBitmap: Bitmap? = null
    private var lutNeedsUpload = false
    private var lastLutRef: Bitmap? = null

    @Volatile private var pendingDoubleExpBitmap: Bitmap? = null
    private var doubleExpNeedsUpload = false
    private var lastDoubleExpRef: Bitmap? = null

    private var readBuffer: ByteBuffer? = null

    private val quadCoords = floatArrayOf(
        -1f, -1f,
         1f, -1f,
        -1f,  1f,
         1f,  1f
    )
    private val texCoords = floatArrayOf(
        0f, 0f,
        1f, 0f,
        0f, 1f,
        1f, 1f
    )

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

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.03f, 0.03f, 0.04f, 1f)
        program = createProgram(FilmShaderEngine.VERTEX_SHADER, FilmShaderEngine.FRAGMENT_SHADER_OES)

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

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewWidth = width.coerceAtLeast(1)
        viewHeight = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewWidth, viewHeight)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        val st = surfaceTexture ?: return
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

        GLES20.glUseProgram(program)

        val aPos = GLES20.glGetAttribLocation(program, "aPosition")
        val aTex = GLES20.glGetAttribLocation(program, "aTexCoord")
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 0, vertexBuf)
        GLES20.glEnableVertexAttribArray(aTex)
        GLES20.glVertexAttribPointer(aTex, 2, GLES20.GL_FLOAT, false, 0, texBuf)

        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(program, "uTexMatrix"), 1, false, texMatrix, 0)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(program, "uScale"), 1f, 1f)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(program, "uTexelSize"), 1f / viewWidth, 1f / viewHeight)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uTime"), timeSec)

        // Textures
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "uTexture"), 0)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, lutTexId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "uLutTexture"), 1)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE2)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, doubleExpTexId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "uDoubleExpTex"), 2)

        // Grading uniforms
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uExposure"), u.exposure)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uContrast"), u.contrast)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uSaturation"), u.saturation)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uTemperature"), u.temperature)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uTint"), u.tint)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uFade"), u.fade)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(program, "uShadowTint"), u.shadowR, u.shadowG, u.shadowB)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(program, "uHighlightTint"), u.highlightR, u.highlightG, u.highlightB)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(program, "uChannelScale"), u.redScale, u.greenScale, u.blueScale)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uGrain"), u.grain)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uHalation"), u.halation)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uBloom"), u.bloom)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uVignette"), u.vignette)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uChromaticAberration"), u.chromaticAberration)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uLightLeak"), u.lightLeak)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uLightLeakHue"), u.lightLeakHue)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uScanlines"), u.scanlines)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uGateWeave"), u.gateWeave)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uFilmIntensity"), u.filmIntensity)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uLutSize"), u.lutSize)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uLutIntensity"), u.lutIntensity)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "uLensMode"), u.lensMode)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "uShowZebras"), if (u.showZebras) 1 else 0)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uZebraThreshold"), u.zebraThreshold)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "uShowPeaking"), if (u.showPeaking) 1 else 0)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(program, "uPeakingColor"), u.peakingR, u.peakingG, u.peakingB)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uDoubleExpAlpha"), u.doubleExpAlpha)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uHdrAmount"), u.hdrAmount)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glDisableVertexAttribArray(aPos)
        GLES20.glDisableVertexAttribArray(aTex)

        // Throttled live histogram readback (128x128 crop center, every ~12 frames)
        frameCounter++
        if (sampleHistogram && frameCounter % 12 == 0 && viewWidth >= 64 && viewHeight >= 64) {
            val s = 64
            val buf = readBuffer ?: ByteBuffer.allocateDirect(s * s * 4).order(ByteOrder.nativeOrder()).also {
                readBuffer = it
            }
            buf.rewind()
            GLES20.glReadPixels(
                (viewWidth - s) / 2,
                (viewHeight - s) / 2,
                s, s,
                GLES20.GL_RGBA,
                GLES20.GL_UNSIGNED_BYTE,
                buf
            )
            val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            buf.rewind()
            bmp.copyPixelsFromBuffer(buf)
            val hist = HistogramAnalyzer.analyze(bmp)
            bmp.recycle()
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
        return GLES20.glCreateProgram().also { prog ->
            GLES20.glAttachShader(prog, vs)
            GLES20.glAttachShader(prog, fs)
            GLES20.glLinkProgram(prog)
        }
    }

    private fun compileShader(type: Int, src: String): Int {
        return GLES20.glCreateShader(type).also { shader ->
            GLES20.glShaderSource(shader, src)
            GLES20.glCompileShader(shader)
        }
    }
}
