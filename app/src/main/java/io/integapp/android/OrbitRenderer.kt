package io.integapp.android

import android.opengl.GLSurfaceView
import android.opengl.GLU
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal enum class Load(@get:androidx.annotation.StringRes val label: Int, val rings: Int) {
    Light(R.string.benchmark_light, 18), Medium(R.string.benchmark_medium, 72), Heavy(R.string.benchmark_heavy, 216)
}

internal data class FrameReport(val frames: Int, val nanos: Long, val worstNanos: Long, val finished: Boolean) {
    val fps: Double get() = frames * 1e9 / nanos
    val meanMs: Double get() = nanos / 1e6 / frames
}

/** One render-thread clock per run. The first post-warmup frame starts the interval. */
internal class FrameClock {
    private var first = -1L
    private var start = -1L
    private var previous = 0L
    private var reported = 0L
    private var worst = 0L
    private var frames = 0
    private var finished = false

    fun frame(now: Long): FrameReport? {
        if (finished) return null
        if (first < 0) first = now
        if (now - first < 1_000_000_000L) return null
        if (start < 0) {
            start = now
            previous = now
            return null
        }
        worst = maxOf(worst, now - previous)
        previous = now
        frames++
        val elapsed = now - start
        finished = elapsed >= 10_000_000_000L
        if (!finished && elapsed - reported < 500_000_000L) return null
        reported = elapsed
        return FrameReport(frames, elapsed, worst, finished)
    }
}

internal class OrbitRenderer(
    private val onDevice: (String?) -> Unit,
    private val onReport: (Int, FrameReport) -> Unit
) : GLSurfaceView.Renderer {
    // Commands and the fields below are confined to the GL thread.
    private var load = Load.Light
    private var generation = 0
    private var clock: FrameClock? = null
    private var epoch = 0L
    private var angle = 18f
    private val vertices = makeTorus()

    fun configure(level: Load, token: Int, running: Boolean) {
        load = level
        generation = token
        clock = if (running) FrameClock() else null
        angle = 18f
        epoch = System.nanoTime()
    }

    override fun onSurfaceCreated(gl: GL10, config: EGLConfig) {
        gl.glClearColor(.035f, .049f, .094f, 1f)
        gl.glEnable(GL10.GL_DEPTH_TEST)
        gl.glEnableClientState(GL10.GL_VERTEX_ARRAY)
        gl.glEnableClientState(GL10.GL_COLOR_ARRAY)
        onDevice(gl.glGetString(GL10.GL_RENDERER))
    }

    override fun onSurfaceChanged(gl: GL10, width: Int, height: Int) {
        gl.glViewport(0, 0, width, height)
        gl.glMatrixMode(GL10.GL_PROJECTION)
        gl.glLoadIdentity()
        GLU.gluPerspective(gl, 40f, width.toFloat() / height.coerceAtLeast(1), .5f, 28f)
        gl.glMatrixMode(GL10.GL_MODELVIEW)
    }

    override fun onDrawFrame(gl: GL10) {
        val timer = clock
        if (timer != null) angle = 18f + (System.nanoTime() - epoch) / 1e9f * 19f
        gl.glClear(GL10.GL_COLOR_BUFFER_BIT or GL10.GL_DEPTH_BUFFER_BIT)
        gl.glLoadIdentity()
        gl.glTranslatef(0f, 0f, -10.1f)
        gl.glRotatef(25f, 1f, 0f, 0f)
        gl.glRotatef(angle, 0f, 1f, 0f)
        vertices.position(0)
        gl.glVertexPointer(3, GL10.GL_FLOAT, 28, vertices)
        vertices.position(3)
        gl.glColorPointer(4, GL10.GL_FLOAT, 28, vertices)
        for (index in 0 until load.rings) {
            val band = index % 3
            val phase = 360f * (index / 3) / (load.rings / 3) + band * 12f
            gl.glPushMatrix()
            gl.glRotatef(band * 60f, 0f, 0f, 1f)
            gl.glRotatef(phase, 0f, 1f, 0f)
            gl.glTranslatef(2.45f, 0f, 0f)
            gl.glRotatef(angle * 1.8f + phase, 1f, .3f, .7f)
            gl.glDrawArrays(GL10.GL_TRIANGLES, 0, vertices.capacity() / 7)
            gl.glPopMatrix()
        }
        if (timer != null) {
            // Include completion of submitted GPU work in the measured frame cadence.
            gl.glFinish()
            timer.frame(System.nanoTime())?.let { result ->
                if (result.finished) clock = null
                onReport(generation, result)
            }
        }
    }
}

private fun makeTorus(): FloatBuffer {
    val major = 32
    val minor = 12
    val buffer = ByteBuffer.allocateDirect(major * minor * 6 * 7 * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer()
    fun vertex(i: Int, j: Int) {
        val u = 2 * PI * i / major
        val v = 2 * PI * j / minor
        val radius = .42 + .135 * cos(v)
        val shade = (.56 + .44 * cos(v - .75)).toFloat()
        val mix = ((1 + cos(u)) / 2).toFloat()
        buffer.put((radius * cos(u)).toFloat()).put((.135 * sin(v)).toFloat()).put((radius * sin(u)).toFloat())
        buffer.put((.32f + .56f * mix) * shade).put((.9f - .34f * mix) * shade).put(shade).put(1f)
    }
    for (i in 0 until major) for (j in 0 until minor) {
        vertex(i, j); vertex(i + 1, j); vertex(i + 1, j + 1)
        vertex(i, j); vertex(i + 1, j + 1); vertex(i, j + 1)
    }
    buffer.position(0)
    return buffer
}
