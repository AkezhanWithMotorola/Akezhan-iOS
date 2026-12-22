package com.lormusic.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLExt
import android.opengl.GLES30.*
import android.opengl.GLUtils
import android.opengl.Matrix
import android.view.TextureView
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Where the phone is in one frame. Angles in degrees. */
data class PhonePose(val turn: Float, val tilt: Float, val roll: Float, val scale: Float, val screen: Float)

/**
 * Transparent view with a 3D phone, drawn on its own thread. [pose] and [paint] are called on that thread with the
 * seconds since [start]; [paint] draws what the phone shows into the given bitmap.
 */
internal class PhoneView(
    context: Context,
    private val clock: () -> Float,
    private val pose: (Float) -> PhonePose,
    private val paint: (Float, Bitmap) -> Unit,
    private val onFailure: () -> Unit,
) : TextureView(context), TextureView.SurfaceTextureListener {
    private var thread: Render? = null

    init {
        isOpaque = false
        surfaceTextureListener = this
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        thread = Render(surface, width, height).also { it.start() }
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        thread?.let { it.width = width; it.height = height }
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        // The thread releases the surface itself, after its last frame.
        val running = thread ?: return true
        thread = null
        running.running = false
        return !running.isAlive
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    private inner class Render(private val surface: SurfaceTexture, @Volatile var width: Int, @Volatile var height: Int) : Thread("phone-showcase") {
        @Volatile var running = true

        override fun run() {
            val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            var context = EGL14.EGL_NO_CONTEXT
            var window = EGL14.EGL_NO_SURFACE
            try {
                val version = IntArray(2)
                check(EGL14.eglInitialize(display, version, 0, version, 1)) { "eglInitialize" }
                val config = config(display, 4) ?: config(display, 0) ?: error("no EGL config")
                context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT,
                    intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
                check(context != EGL14.EGL_NO_CONTEXT) { "OpenGL ES 3 is not available" }
                window = EGL14.eglCreateWindowSurface(display, config, surface, intArrayOf(EGL14.EGL_NONE), 0)
                check(EGL14.eglMakeCurrent(display, window, window, context)) { "eglMakeCurrent" }
                val phone = PhoneRenderer(this@PhoneView.context.assets.open(PHONE_MESH).use { it.readBytes() })
                val picture = Bitmap.createBitmap(PHONE_SCREEN_WIDTH, PHONE_SCREEN_HEIGHT, Bitmap.Config.ARGB_8888)
                while (running) {
                    val time = clock()
                    paint(time, picture)
                    phone.draw(width, height, pose(time), picture)
                    if (!EGL14.eglSwapBuffers(display, window)) break
                }
            } catch (error: Exception) {
                android.util.Log.w("PhoneView", "3D phone is not available", error)
                if (running) post(onFailure)
            } finally {
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (window != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, window)
                if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
                EGL14.eglReleaseThread()
                if (!running) surface.release()
            }
        }

        private fun config(display: android.opengl.EGLDisplay, samples: Int): EGLConfig? {
            val found = arrayOfNulls<EGLConfig>(1)
            val count = IntArray(1)
            EGL14.eglChooseConfig(display, intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_DEPTH_SIZE, 16, EGL14.EGL_SAMPLE_BUFFERS, if (samples > 0) 1 else 0, EGL14.EGL_SAMPLES, samples,
                EGL14.EGL_NONE), 0, found, 0, 1, count, 0)
            return found[0].takeIf { count[0] > 0 }
        }
    }
}

internal const val PHONE_SCREEN_WIDTH = 432
internal const val PHONE_SCREEN_HEIGHT = 932
private const val PHONE_MESH = "showcase/phone.mesh"

/** The mesh file: "LPH1", vertex, opaque index and blended index counts, 16-byte vertices, 16-bit indices. */
private class PhoneRenderer(file: ByteArray) {
    private val program = link(PHONE_VERTEX, PHONE_FRAGMENT)
    private val opaque: Int
    private val blended: Int
    private val texture: Int
    private var filled = false
    private val projection = FloatArray(16)
    private val model = FloatArray(16)
    private val both = FloatArray(16)

    init {
        val data = ByteBuffer.allocateDirect(file.size).order(ByteOrder.nativeOrder()).put(file)
        fun int(at: Int) = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN).getInt(at)
        check(String(file, 0, 4) == "LPH1") { "unknown mesh" }
        val vertices = int(4) * 16
        opaque = int(8)
        blended = int(12)
        val ids = IntArray(4)
        glGenVertexArrays(1, ids, 0)
        glBindVertexArray(ids[0])
        glGenBuffers(2, ids, 1)
        glBindBuffer(GL_ARRAY_BUFFER, ids[1])
        data.position(16)
        glBufferData(GL_ARRAY_BUFFER, vertices, data, GL_STATIC_DRAW)
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, ids[2])
        data.position(16 + vertices)
        glBufferData(GL_ELEMENT_ARRAY_BUFFER, (opaque + blended) * 2, data, GL_STATIC_DRAW)
        glVertexAttribPointer(0, 3, GL_SHORT, false, 16, 0)
        glVertexAttribPointer(1, 2, GL_UNSIGNED_BYTE, true, 16, 6)
        glVertexAttribPointer(2, 3, GL_BYTE, true, 16, 8)
        glVertexAttribPointer(3, 1, GL_UNSIGNED_BYTE, false, 16, 11)
        glVertexAttribPointer(4, 4, GL_UNSIGNED_BYTE, true, 16, 12)
        for (i in 0..4) glEnableVertexAttribArray(i)
        glGenTextures(1, ids, 3)
        texture = ids[3]
        glBindTexture(GL_TEXTURE_2D, texture)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
    }

    fun draw(width: Int, height: Int, pose: PhonePose, picture: Bitmap) {
        glViewport(0, 0, width, height)
        glClearColor(0f, 0f, 0f, 0f)
        glDepthMask(true)
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        if (pose.scale <= .001f || width == 0 || height == 0) return
        if (filled) GLUtils.texSubImage2D(GL_TEXTURE_2D, 0, 0, 0, picture) else GLUtils.texImage2D(GL_TEXTURE_2D, 0, picture, 0)
        filled = true
        phoneMatrices(width, height, pose, projection, model, both)
        glUseProgram(program)
        glUniformMatrix4fv(glGetUniformLocation(program, "uBoth"), 1, false, both, 0)
        glUniformMatrix4fv(glGetUniformLocation(program, "uModel"), 1, false, model, 0)
        glUniform1f(glGetUniformLocation(program, "uScreen"), pose.screen)
        glEnable(GL_DEPTH_TEST)
        glDepthFunc(GL_LEQUAL)
        glDisable(GL_BLEND)
        glDrawElements(GL_TRIANGLES, opaque, GL_UNSIGNED_SHORT, 0)
        glEnable(GL_BLEND)
        glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
        glDepthMask(false)
        glDrawElements(GL_TRIANGLES, blended, GL_UNSIGNED_SHORT, opaque * 2)
    }

    private fun link(vertex: String, fragment: String): Int {
        fun compile(type: Int, source: String) = glCreateShader(type).also {
            glShaderSource(it, source)
            glCompileShader(it)
            val ok = IntArray(1)
            glGetShaderiv(it, GL_COMPILE_STATUS, ok, 0)
            check(ok[0] != 0) { glGetShaderInfoLog(it) }
        }
        val id = glCreateProgram()
        glAttachShader(id, compile(GL_VERTEX_SHADER, vertex))
        glAttachShader(id, compile(GL_FRAGMENT_SHADER, fragment))
        glLinkProgram(id)
        val ok = IntArray(1)
        glGetProgramiv(id, GL_LINK_STATUS, ok, 0)
        check(ok[0] != 0) { glGetProgramInfoLog(id) }
        return id
    }
}

/** The phone is 14.7 units tall; at scale 1 it takes 92% of the view, whichever side is the tight one. */
private fun phoneMatrices(width: Int, height: Int, pose: PhonePose, projection: FloatArray, model: FloatArray, both: FloatArray) {
    val aspect = width.toFloat() / height
    Matrix.perspectiveM(projection, 0, 24f, aspect, 10f, 120f)
    val fit = maxOf(14.74f / .92f, 7.6f / .92f / aspect)
    val distance = fit / 2f / kotlin.math.tan(Math.toRadians(12.0)).toFloat()
    Matrix.setIdentityM(model, 0)
    Matrix.translateM(model, 0, 0f, 0f, -distance)
    Matrix.rotateM(model, 0, pose.roll, 0f, 0f, 1f)
    Matrix.rotateM(model, 0, pose.tilt, 1f, 0f, 0f)
    Matrix.rotateM(model, 0, pose.turn, 0f, 1f, 0f)
    Matrix.scaleM(model, 0, pose.scale, pose.scale, pose.scale)
    Matrix.multiplyMM(both, 0, projection, 0, model, 0)
}

private const val PHONE_VERTEX = """#version 300 es
layout(location=0) in vec3 aPlace;
layout(location=1) in vec2 aSurface;
layout(location=2) in vec3 aNormal;
layout(location=3) in float aShows;
layout(location=4) in vec4 aColor;
uniform mat4 uBoth;
uniform mat4 uModel;
out vec3 vNormal;
out vec3 vEye;
out vec2 vSurface;
out vec2 vUv;
out float vShows;
out vec4 vColor;
void main() {
    vec3 at = aPlace / 4000.0;
    vec4 world = uModel * vec4(at, 1.0);
    vEye = -world.xyz;
    vNormal = mat3(uModel) * aNormal;
    vSurface = aSurface;
    vShows = aShows;
    vColor = vec4(aColor.rgb * aColor.rgb, aColor.a);
    vUv = vec2(at.x / 6.526 + 0.5, 0.5 - at.y / 14.084);
    gl_Position = uBoth * vec4(at, 1.0);
}
"""

/** Studio light computed in place of an environment picture: a bright ceiling, two tall soft boxes and a dark floor. */
private const val PHONE_FRAGMENT = """#version 300 es
precision highp float;
in vec3 vNormal;
in vec3 vEye;
in vec2 vSurface;
in vec2 vUv;
in float vShows;
in vec4 vColor;
uniform sampler2D uPicture;
uniform float uScreen;
out vec4 color;
float box(vec3 ray, vec3 from, vec2 size, float soft) {
    vec3 side = normalize(cross(vec3(0.0, 1.0, 0.0), from));
    vec3 up = cross(from, side);
    vec2 p = abs(vec2(dot(ray, side), dot(ray, up))) - size;
    float edge = max(p.x, p.y);
    return dot(ray, from) > 0.0 ? 1.0 - smoothstep(-soft, soft, edge) : 0.0;
}
vec3 studio(vec3 ray, float rough) {
    float soft = 0.04 + rough * 0.7;
    float spread = 1.0 - 0.72 * rough;
    vec3 light = mix(vec3(0.05, 0.055, 0.07), vec3(0.55, 0.58, 0.64), smoothstep(-0.7, 1.0, ray.y));
    light += vec3(2.6) * spread * box(ray, normalize(vec3(-0.85, 0.25, 0.5)), vec2(0.16, 0.8), soft);
    light += vec3(1.7, 1.75, 1.9) * spread * box(ray, normalize(vec3(0.9, 0.1, 0.35)), vec2(0.1, 0.85), soft);
    light += vec3(1.2) * spread * box(ray, normalize(vec3(0.1, 0.95, 0.35)), vec2(0.7, 0.2), soft);
    return light;
}
void main() {
    vec3 n = normalize(vNormal);
    vec3 eye = normalize(vEye);
    if (dot(n, eye) < 0.0) n = -n;
    float rough = clamp(vSurface.x, 0.06, 1.0);
    float metal = vSurface.y;
    vec3 ray = reflect(-eye, n);
    float grazing = pow(1.0 - max(dot(n, eye), 0.0), 5.0);
    vec3 mirror = mix(vec3(0.04), vColor.rgb, metal);
    mirror += (max(vec3(1.0 - rough), mirror) - mirror) * grazing;
    vec3 light = vColor.rgb * (1.0 - metal) * studio(n, 1.0) + studio(ray, rough) * mirror;
    float alpha = vColor.a;
    if (vShows > 0.5) {
        vec3 shown = texture(uPicture, vUv).rgb;
        light = shown * shown * uScreen + studio(ray, 0.08) * (0.02 + grazing * 0.5);
        alpha = 1.0;
    }
    light = light * 1.05;
    // Only what is brighter than white gets compressed, so the picture on the screen keeps its colours.
    light = mix(light, 1.0 - exp(-light) * 0.6, smoothstep(0.8, 2.5, max(light.r, max(light.g, light.b))));
    color = vec4(sqrt(clamp(light, 0.0, 1.0)) * alpha, alpha);
}
"""
