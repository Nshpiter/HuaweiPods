package moe.chenxy.huaweipods.ui.components

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.Matrix
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface
import android.view.TextureView
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import moe.chenxy.huaweipods.smartaudio.PodAnimationPlaylist

/** 用 TextureView 合成华为左右分屏透明视频，可随 Compose 卡片一起裁剪与淡出。 */
internal class PodAnimationView(
    context: Context,
    private val playlist: PodAnimationPlaylist,
    private val onReady: () -> Unit,
    private val onFailure: () -> Unit,
) : TextureView(context), TextureView.SurfaceTextureListener {
    private var renderer: AnimationRenderer? = null
    private var generation = 0
    private var playing = false

    init {
        isOpaque = false
        surfaceTextureListener = this
    }

    fun setPlaying(value: Boolean) {
        playing = value
        renderer?.setPlaying(value)
    }

    fun release() {
        generation++
        renderer?.release()
        renderer = null
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        release()
        val currentGeneration = generation
        renderer = AnimationRenderer(texture, width, height, playlist,
            onReady = { post { if (generation == currentGeneration) onReady() } },
            onFailure = { post { if (generation == currentGeneration) onFailure() } },
        ).also { it.setPlaying(playing) }
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {
        renderer?.resize(width, height)
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        release()
        // 渲染线程在 EGL 退出后释放 SurfaceTexture，避免窗口销毁与绘制竞争。
        return false
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
}

private class AnimationRenderer(
    private val outputTexture: SurfaceTexture,
    private var width: Int,
    private var height: Int,
    private val playlist: PodAnimationPlaylist,
    private val onReady: () -> Unit,
    private val onFailure: () -> Unit,
) {
    private val thread = HandlerThread("HuaweiPods-animation").apply { start() }
    private val handler = Handler(thread.looper)
    private var display = EGL14.EGL_NO_DISPLAY
    private var eglContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface = EGL14.EGL_NO_SURFACE
    private var window: Surface? = null
    private var decoderTexture: SurfaceTexture? = null
    private var decoderSurface: Surface? = null
    private var textureId = 0
    private var program = 0
    private var player: MediaPlayer? = null
    private var prepared = false
    private var playing = false
    private var released = false
    private var firstFrame = true
    private var hasFrame = false
    private var videoAspect = 1f
    private var opening = false
    private var durationMs = 0
    private val transform = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    private val vertices = ByteBuffer.allocateDirect(16 * 4).order(ByteOrder.nativeOrder())
        .asFloatBuffer().apply {
            put(floatArrayOf(-1f, -1f, 0f, 0f, 1f, -1f, 1f, 0f, -1f, 1f, 0f, 1f, 1f, 1f, 1f, 1f))
            position(0)
        }

    init {
        dispatch {
            initializeGl()
            open(playlist.opening, looping = playlist.loop == null)
        }
    }

    fun setPlaying(value: Boolean) = dispatch {
        playing = value
        player?.takeIf { prepared }?.let { if (value) it.start() else it.pause() }
    }

    fun resize(newWidth: Int, newHeight: Int) = dispatch {
        width = newWidth
        height = newHeight
        if (hasFrame) drawFrame()
    }

    fun release() {
        handler.post { dispose() }
    }

    private fun dispatch(action: () -> Unit) {
        handler.post { guarded(action) }
    }

    private fun guarded(action: () -> Unit) {
        if (released) return
        runCatching(action).onFailure {
            Log.w("HuaweiPods-animation", "Official animation unavailable; using static image", it)
            onFailure()
            dispose()
        }
    }

    private fun initializeGl() {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        check(display != EGL14.EGL_NO_DISPLAY)
        check(EGL14.eglInitialize(display, IntArray(2), 0, IntArray(2), 0))
        val attributes = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT, EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        check(EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0) && count[0] > 0)
        eglContext = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        check(eglContext != EGL14.EGL_NO_CONTEXT)
        window = Surface(outputTexture)
        eglSurface = EGL14.eglCreateWindowSurface(display, configs[0], window,
            intArrayOf(EGL14.EGL_NONE), 0)
        check(eglSurface != EGL14.EGL_NO_SURFACE)
        check(EGL14.eglMakeCurrent(display, eglSurface, eglSurface, eglContext))
        program = createProgram()
        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        textureId = textures[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        decoderTexture = SurfaceTexture(textureId).also { texture ->
            texture.setOnFrameAvailableListener({ guarded {
                texture.updateTexImage()
                texture.getTransformMatrix(transform)
                hasFrame = true
                drawFrame()
            } }, handler)
        }
        decoderSurface = Surface(decoderTexture)
    }

    private fun open(file: File, looping: Boolean) {
        prepared = false
        opening = playlist.loop != null && file == playlist.opening
        durationMs = 0
        player?.release()
        player = MediaPlayer().also { media ->
            media.setDataSource(file.absolutePath)
            media.setSurface(decoderSurface)
            media.setVolume(0f, 0f)
            media.isLooping = looping
            media.setOnPreparedListener { guarded {
                prepared = true
                durationMs = media.duration
                if (playing) media.start()
            } }
            media.setOnVideoSizeChangedListener { _, videoWidth, videoHeight ->
                if (videoWidth > 0 && videoHeight > 0) {
                    videoAspect = videoWidth.toFloat() / (if (playlist.transparent) 2f else 1f) / videoHeight
                }
            }
            media.setOnCompletionListener { guarded {
                playlist.loop?.let { open(it, looping = true) }
            } }
            media.setOnErrorListener { _, what, extra ->
                guarded { error("MediaPlayer error $what/$extra") }
                true
            }
            media.prepareAsync()
        }
    }

    private fun drawFrame() {
        GLES20.glViewport(0, 0, width, height)
        GLES20.glClearColor(0f, 0f, 0f, 0f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        // 入场保留完整运动范围，再平滑收拢到循环画面，避免切换素材时大小突变。
        val progress = if (opening && prepared && durationMs > 0)
            (player!!.currentPosition.toFloat() / durationMs).coerceIn(0f, 1f) else 1f
        val zoom = progress * progress * (3f - 2f * progress)
        val crop = playlist.contentBounds
        val cropLeft = crop.left * zoom
        val cropBottom = (1f - crop.bottom) * zoom
        val cropWidth = 1f + (crop.width() - 1f) * zoom
        val cropHeight = 1f + (crop.height() - 1f) * zoom
        val aspect = videoAspect * cropWidth / cropHeight
        val fitWidth = minOf(width.toFloat(), height * aspect).toInt().coerceAtLeast(1)
        val fitHeight = minOf(height.toFloat(), width / aspect).toInt().coerceAtLeast(1)
        GLES20.glViewport((width - fitWidth) / 2, (height - fitHeight) / 2, fitWidth, fitHeight)
        GLES20.glUseProgram(program)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "uTexture"), 0)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uSplitAlpha"), if (playlist.transparent) 1f else 0f)
        GLES20.glUniform4f(GLES20.glGetUniformLocation(program, "uContentBounds"),
            cropLeft, cropBottom, cropWidth, cropHeight)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(program, "uTransform"), 1, false, transform, 0)
        val position = GLES20.glGetAttribLocation(program, "aPosition")
        val coordinates = GLES20.glGetAttribLocation(program, "aTexCoord")
        vertices.position(0)
        GLES20.glVertexAttribPointer(position, 2, GLES20.GL_FLOAT, false, 16, vertices)
        GLES20.glEnableVertexAttribArray(position)
        vertices.position(2)
        GLES20.glVertexAttribPointer(coordinates, 2, GLES20.GL_FLOAT, false, 16, vertices)
        GLES20.glEnableVertexAttribArray(coordinates)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        check(EGL14.eglSwapBuffers(display, eglSurface))
        if (firstFrame) {
            firstFrame = false
            onReady()
        }
    }

    private fun createProgram(): Int {
        fun shader(type: Int, code: String): Int {
            val shader = GLES20.glCreateShader(type)
            GLES20.glShaderSource(shader, code)
            GLES20.glCompileShader(shader)
            val status = IntArray(1)
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
            if (status[0] == 0) {
                val message = GLES20.glGetShaderInfoLog(shader)
                GLES20.glDeleteShader(shader)
                error(message)
            }
            return shader
        }
        val vertex = shader(GLES20.GL_VERTEX_SHADER, """
            attribute vec2 aPosition;
            attribute vec2 aTexCoord;
            varying vec2 vTexCoord;
            void main() { gl_Position = vec4(aPosition, 0.0, 1.0); vTexCoord = aTexCoord; }
        """.trimIndent())
        var fragment = 0
        val result = GLES20.glCreateProgram()
        try {
            fragment = shader(GLES20.GL_FRAGMENT_SHADER, """
                #extension GL_OES_EGL_image_external : require
                precision mediump float;
                varying vec2 vTexCoord;
                uniform samplerExternalOES uTexture;
                uniform mat4 uTransform;
                uniform float uSplitAlpha;
                uniform vec4 uContentBounds;
                void main() {
                    vec2 uv = uContentBounds.xy + vTexCoord * uContentBounds.zw;
                    float colorX = mix(uv.x, uv.x * 0.5, uSplitAlpha);
                    vec2 colorUv = (uTransform * vec4(colorX, uv.y, 0.0, 1.0)).xy;
                    vec2 alphaUv = (uTransform * vec4(uv.x * 0.5 + 0.5, uv.y, 0.0, 1.0)).xy;
                    vec3 color = texture2D(uTexture, colorUv).rgb;
                    float alpha = mix(1.0, texture2D(uTexture, alphaUv).r, uSplitAlpha);
                    gl_FragColor = vec4(color * alpha, alpha);
                }
            """.trimIndent())
            GLES20.glAttachShader(result, vertex)
            GLES20.glAttachShader(result, fragment)
            GLES20.glLinkProgram(result)
            val status = IntArray(1)
            GLES20.glGetProgramiv(result, GLES20.GL_LINK_STATUS, status, 0)
            check(status[0] != 0) { GLES20.glGetProgramInfoLog(result) }
            return result
        } catch (failure: Throwable) {
            GLES20.glDeleteProgram(result)
            throw failure
        } finally {
            GLES20.glDeleteShader(vertex)
            if (fragment != 0) GLES20.glDeleteShader(fragment)
        }
    }

    private fun dispose() {
        if (released) return
        released = true
        handler.removeCallbacksAndMessages(null)
        runCatching { player?.release() }
        player = null
        runCatching { decoderSurface?.release() }
        runCatching { decoderTexture?.release() }
        if (display != EGL14.EGL_NO_DISPLAY) {
            runCatching {
                if (program != 0) GLES20.glDeleteProgram(program)
                if (textureId != 0) GLES20.glDeleteTextures(1, intArrayOf(textureId), 0)
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, eglSurface)
                if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, eglContext)
                EGL14.eglTerminate(display)
                EGL14.eglReleaseThread()
            }
        }
        runCatching { window?.release() }
        runCatching { outputTexture.release() }
        thread.quitSafely()
    }
}
