package com.peterish8.luvlyrics.ui

import android.content.Context
import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.GLES20 as GL
import com.peterish8.luvlyrics.R
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher

/**
 * Draws res/raw/liked.frag on the graphics chip, off screen, into a bitmap. A bitmap clips, rounds and travels between
 * pages like any picture, which a live surface of its own would not. One thread and one context serve every window.
 */
internal object LightShader {
    /** Everything here is touched on this thread only. */
    val thread = Executors.newSingleThreadExecutor { r -> Thread(r, "liked-light") }.asCoroutineDispatcher()

    private var program = 0; private var target = 0; private var texture = 0; private var broken = false
    private var held = 0 to 0; private var pixels: ByteBuffer? = null

    class Look(val time: Float, val foot: Float, val a: FloatArray, val b: FloatArray)

    /** False when this phone can't draw it; the caller then keeps its plain colour. */
    fun paint(context: Context, into: Bitmap, look: Look): Boolean {
        if (broken) return false
        return try { if (program == 0) begin(context); draw(into, look); true } catch (e: Throwable) { android.util.Log.w("LuvLight", "no shader: ${e.message}"); broken = true; false }
    }

    private fun begin(context: Context) {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY); val v = IntArray(2)
        check(display != null && display != EGL14.EGL_NO_DISPLAY && EGL14.eglInitialize(display, v, 0, v, 1)) { "no display" }
        val configs = arrayOfNulls<android.opengl.EGLConfig>(1); val n = IntArray(1)
        check(EGL14.eglChooseConfig(display, intArrayOf(EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_NONE), 0, configs, 0, 1, n, 0) && n[0] > 0) { "no config" }
        val gl = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        val surface = EGL14.eglCreatePbufferSurface(display, configs[0], intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        check(gl != null && surface != null && EGL14.eglMakeCurrent(display, surface, surface, gl)) { "no context" }
        fun shader(kind: Int, source: String) = GL.glCreateShader(kind).also { s -> GL.glShaderSource(s, source); GL.glCompileShader(s)
            val ok = IntArray(1); GL.glGetShaderiv(s, GL.GL_COMPILE_STATUS, ok, 0); check(ok[0] != 0) { "compile: ${GL.glGetShaderInfoLog(s)}" } }
        val p = GL.glCreateProgram()
        GL.glAttachShader(p, shader(GL.GL_VERTEX_SHADER, "attribute vec2 p; void main() { gl_Position = vec4(p, 0.0, 1.0); }"))
        GL.glAttachShader(p, shader(GL.GL_FRAGMENT_SHADER, context.resources.openRawResource(R.raw.liked).bufferedReader().use { it.readText() }))
        GL.glBindAttribLocation(p, 0, "p"); GL.glLinkProgram(p)
        val ok = IntArray(1); GL.glGetProgramiv(p, GL.GL_LINK_STATUS, ok, 0); check(ok[0] != 0) { "link: ${GL.glGetProgramInfoLog(p)}" }
        GL.glUseProgram(p)
        // One triangle that covers the picture.
        val corners = ByteBuffer.allocateDirect(24).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(floatArrayOf(-1f, -1f, 3f, -1f, -1f, 3f)); position(0) }
        val buffer = IntArray(1); GL.glGenBuffers(1, buffer, 0); GL.glBindBuffer(GL.GL_ARRAY_BUFFER, buffer[0]); GL.glBufferData(GL.GL_ARRAY_BUFFER, 24, corners, GL.GL_STATIC_DRAW)
        GL.glEnableVertexAttribArray(0); GL.glVertexAttribPointer(0, 2, GL.GL_FLOAT, false, 0, 0)
        val ids = IntArray(1); GL.glGenTextures(1, ids, 0); texture = ids[0]; GL.glGenFramebuffers(1, ids, 0); target = ids[0]
        program = p
    }

    private fun draw(into: Bitmap, look: Look) {
        val w = into.width; val h = into.height
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, target)
        if (held != w to h) {
            GL.glBindTexture(GL.GL_TEXTURE_2D, texture); GL.glTexImage2D(GL.GL_TEXTURE_2D, 0, GL.GL_RGBA, w, h, 0, GL.GL_RGBA, GL.GL_UNSIGNED_BYTE, null)
            GL.glFramebufferTexture2D(GL.GL_FRAMEBUFFER, GL.GL_COLOR_ATTACHMENT0, GL.GL_TEXTURE_2D, texture, 0)
            check(GL.glCheckFramebufferStatus(GL.GL_FRAMEBUFFER) == GL.GL_FRAMEBUFFER_COMPLETE) { "no target" }
            held = w to h; pixels = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
        }
        fun at(name: String) = GL.glGetUniformLocation(program, name)
        GL.glViewport(0, 0, w, h); GL.glUniform2f(at("uSize"), w.toFloat(), h.toFloat())
        GL.glUniform1f(at("uTime"), look.time); GL.glUniform1f(at("uFoot"), look.foot)
        GL.glUniform3fv(at("uA"), 1, look.a, 0); GL.glUniform3fv(at("uB"), 1, look.b, 0)
        GL.glDrawArrays(GL.GL_TRIANGLES, 0, 3)
        val out = pixels!!; out.position(0); GL.glReadPixels(0, 0, w, h, GL.GL_RGBA, GL.GL_UNSIGNED_BYTE, out); out.position(0)
        into.copyPixelsFromBuffer(out)
    }
}
