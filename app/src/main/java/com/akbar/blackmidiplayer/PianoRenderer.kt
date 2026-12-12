
package com.akbar.blackmidiplayer

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.max
import kotlin.math.min

class PianoRenderer : GLSurfaceView.Renderer {

    companion object {
        private const val FLOATS_PER_VERTEX = 5
        private const val STRIDE = FLOATS_PER_VERTEX * 4
        private const val VIEW_SECONDS = 5.0
        private const val KEYBOARD_TOP = -0.66f
        private const val PITCH_COUNT = 128

        private fun isBlackPitch(pitch: Int): Boolean {
            return when (pitch % 12) {
                1, 3, 6, 8, 10 -> true
                else -> false
            }
        }

        private val WHITE_INDEX = IntArray(PITCH_COUNT).apply {
            var index = 0
            for (pitch in 0 until PITCH_COUNT) {
                this[pitch] = index
                if (!isBlackPitch(pitch)) index++
            }
        }

        private val WHITE_KEY_COUNT =
            (0 until PITCH_COUNT).count { !isBlackPitch(it) }
    }

    @Volatile
    private var notes: FloatArray? = null

    @Volatile
    private var playing = false

    @Volatile
    private var currentTime = 0.0

    @Volatile
    private var duration = 0.0

    @Volatile
    var onStatsUpdate: ((Int, Int) -> Unit)? = null

    private var sortedStarts = FloatArray(0)

    private var lastFrameTime = 0L
    private var statsStartTime = 0L
    private var statsFrameCount = 0

    private var program = 0
    private var positionHandle = 0
    private var colorHandle = 0

    private var noteBuffer: FloatBuffer? = null
    private var keyBuffer: FloatBuffer? = null

    private val activeKeys = BooleanArray(PITCH_COUNT)
    private val activeColors = FloatArray(PITCH_COUNT * 3)

    private val noteColors = arrayOf(
        floatArrayOf(1f, 0.25f, 0.25f),
        floatArrayOf(1f, 0.55f, 0.15f),
        floatArrayOf(1f, 0.85f, 0.20f),
        floatArrayOf(0.25f, 0.95f, 0.40f),
        floatArrayOf(0.15f, 0.85f, 1f),
        floatArrayOf(0.25f, 0.45f, 1f),
        floatArrayOf(0.70f, 0.35f, 1f),
        floatArrayOf(1f, 0.30f, 0.75f)
    )

    fun setNotes(data: FloatArray) {
        notes = data

        val count = data.size / 5
        var maxEnd = 0.0

        sortedStarts = FloatArray(count)

        for (i in 0 until count) {
            val offset = i * 5
            val start = data[offset]
            val end = data[offset + 1]

            sortedStarts[i] = start

            if (end > maxEnd) {
                maxEnd = end.toDouble()
            }
        }

        sortedStarts.sort()

        duration = maxEnd
        currentTime = 0.0
        playing = false

        statsFrameCount = 0
        statsStartTime = 0L
    }

    fun play() {
        if (duration <= 0.0) return

        if (currentTime >= duration) {
            currentTime = 0.0
        }

        lastFrameTime = System.nanoTime()
        playing = true
    }

    fun pause() {
        playing = false
    }

    fun stop() {
        playing = false
        currentTime = 0.0
    }

    fun getDuration(): Double {
        return duration
    }

    private fun getPlayedCount(): Int {
        val time = currentTime.toFloat()

        var low = 0
        var high = sortedStarts.size

        // Binary search: jumlah note dengan start <= waktu sekarang.
        while (low < high) {
            val mid = (low + high) ushr 1

            if (sortedStarts[mid] <= time) {
                low = mid + 1
            } else {
                high = mid
            }
        }

        return low
    }

    override fun onSurfaceCreated(
        gl: GL10?,
        config: EGLConfig?
    ) {
        GLES20.glClearColor(0.025f, 0.035f, 0.06f, 1f)

        val vertexShader = """
            attribute vec2 aPosition;
            attribute vec3 aColor;
            varying vec3 vColor;

            void main() {
                gl_Position = vec4(aPosition, 0.0, 1.0);
                vColor = aColor;
            }
        """.trimIndent()

        val fragmentShader = """
            precision mediump float;
            varying vec3 vColor;

            void main() {
                gl_FragColor = vec4(vColor, 1.0);
            }
        """.trimIndent()

        val vertex = compileShader(
            GLES20.GL_VERTEX_SHADER,
            vertexShader
        )

        val fragment = compileShader(
            GLES20.GL_FRAGMENT_SHADER,
            fragmentShader
        )

        program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vertex)
        GLES20.glAttachShader(program, fragment)
        GLES20.glLinkProgram(program)

        positionHandle =
            GLES20.glGetAttribLocation(program, "aPosition")

        colorHandle =
            GLES20.glGetAttribLocation(program, "aColor")

        GLES20.glUseProgram(program)

        val capacity = PITCH_COUNT * 6 * FLOATS_PER_VERTEX

        keyBuffer = ByteBuffer.allocateDirect(
            capacity * 4
        ).order(ByteOrder.nativeOrder()).asFloatBuffer()
    }

    override fun onSurfaceChanged(
        gl: GL10?,
        width: Int,
        height: Int
    ) {
        GLES20.glViewport(0, 0, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        updatePlayback()

        GLES20.glUseProgram(program)

        drawNotes()
        drawKeyboard()
        updateStats()
    }

    private fun updatePlayback() {
        if (!playing) return

        val now = System.nanoTime()

        if (lastFrameTime != 0L) {
            val delta =
                (now - lastFrameTime) / 1_000_000_000.0

            currentTime += delta
        }

        lastFrameTime = now

        if (currentTime >= duration) {
            currentTime = duration
            playing = false
        }
    }

    private fun updateStats() {
        val now = System.nanoTime()

        if (statsStartTime == 0L) {
            statsStartTime = now
            statsFrameCount = 0
        }

        statsFrameCount++

        val elapsed = now - statsStartTime

        if (elapsed >= 500_000_000L) {
            val fps = (
                statsFrameCount.toDouble() *
                    1_000_000_000.0 / elapsed
                ).toInt()

            val played = getPlayedCount()

            onStatsUpdate?.invoke(
                fps.coerceAtLeast(0),
                played
            )

            statsStartTime = now
            statsFrameCount = 0
        }
    }

    private fun drawNotes() {
        val data = notes ?: return
        val count = data.size / 5

        if (count == 0) return

        val required =
            count * 6 * FLOATS_PER_VERTEX

        if (noteBuffer == null ||
            noteBuffer!!.capacity() < required
        ) {
            noteBuffer = ByteBuffer.allocateDirect(
                required * 4
            ).order(ByteOrder.nativeOrder()).asFloatBuffer()
        }

        val buffer = noteBuffer ?: return
        buffer.clear()

        val pixelsPerSecond =
            1.66f / VIEW_SECONDS.toFloat()

        val windowEnd = currentTime + VIEW_SECONDS
        val whiteWidth = 2f / WHITE_KEY_COUNT

        activeKeys.fill(false)

        var vertices = 0

        for (i in 0 until count) {
            val offset = i * 5

            val start = data[offset].toDouble()
            val end = data[offset + 1].toDouble()
            val pitch = data[offset + 2].toInt()
            val channel = data[offset + 3].toInt()
            val velocity = data[offset + 4].toFloat()

            if (pitch !in 0 until PITCH_COUNT) continue
            if (end <= currentTime) continue
            if (start >= windowEnd) continue
            if (end <= start) continue

            val isBlack = isBlackPitch(pitch)
            val whiteIndex = WHITE_INDEX[pitch]

            val x1: Float
            val x2: Float

            if (isBlack) {
                val center =
                    -1f + whiteIndex * whiteWidth

                val halfWidth = whiteWidth * 0.29f

                x1 = center - halfWidth
                x2 = center + halfWidth
            } else {
                val left =
                    -1f + whiteIndex * whiteWidth

                x1 = left + whiteWidth * 0.05f
                x2 = left + whiteWidth * 0.95f
            }

            val y1 = KEYBOARD_TOP +
                ((start - currentTime) *
                    pixelsPerSecond).toFloat()

            val y2 = KEYBOARD_TOP +
                ((end - currentTime) *
                    pixelsPerSecond).toFloat()

            val color = noteColors[
                ((channel % noteColors.size) +
                    noteColors.size) % noteColors.size
            ]

            val brightness = 0.55f +
                (velocity.coerceIn(0f, 127f) / 127f) * 0.45f

            val r = color[0] * brightness
            val g = color[1] * brightness
            val b = color[2] * brightness

            if (start <= currentTime && end > currentTime) {
                activeKeys[pitch] = true

                val colorOffset = pitch * 3
                activeColors[colorOffset] = r
                activeColors[colorOffset + 1] = g
                activeColors[colorOffset + 2] = b
            }

            putRect(
                buffer,
                x1,
                max(-1f, y1),
                x2,
                min(1f, y2),
                r, g, b
            )

            vertices += 6
        }

        if (vertices > 0) {
            drawBuffer(buffer, vertices)
        }
    }

    private fun drawKeyboard() {
        val buffer = keyBuffer ?: return
        buffer.clear()

        val whiteWidth = 2f / WHITE_KEY_COUNT
        var vertices = 0

        // Tuts putih.
        for (pitch in 0 until PITCH_COUNT) {
            if (isBlackPitch(pitch)) continue

            val index = WHITE_INDEX[pitch]
            val x1 = -1f + index * whiteWidth
            val x2 = x1 + whiteWidth

            if (activeKeys[pitch]) {
                val offset = pitch * 3

                putRect(
                    buffer,
                    x1, -1f,
                    x2, KEYBOARD_TOP,
                    activeColors[offset],
                    activeColors[offset + 1],
                    activeColors[offset + 2]
                )
            } else {
                putRect(
                    buffer,
                    x1, -1f,
                    x2, KEYBOARD_TOP,
                    0.92f, 0.94f, 0.98f
                )
            }

            vertices += 6
        }

        // Tuts hitam yang lebih pendek.
        for (pitch in 0 until PITCH_COUNT) {
            if (!isBlackPitch(pitch)) continue

            val index = WHITE_INDEX[pitch]
            val center = -1f + index * whiteWidth
            val halfWidth = whiteWidth * 0.29f

            if (activeKeys[pitch]) {
                val offset = pitch * 3

                putRect(
                    buffer,
                    center - halfWidth,
                    -0.82f,
                    center + halfWidth,
                    KEYBOARD_TOP,
                    activeColors[offset],
                    activeColors[offset + 1],
                    activeColors[offset + 2]
                )
            } else {
                putRect(
                    buffer,
                    center - halfWidth,
                    -0.82f,
                    center + halfWidth,
                    KEYBOARD_TOP,
                    0.035f, 0.045f, 0.065f
                )
            }

            vertices += 6
        }

        drawBuffer(buffer, vertices)
    }

    private fun putRect(
        buffer: FloatBuffer,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        r: Float,
        g: Float,
        b: Float
    ) {
        buffer.put(x1).put(y1).put(r).put(g).put(b)
        buffer.put(x2).put(y1).put(r).put(g).put(b)
        buffer.put(x1).put(y2).put(r).put(g).put(b)

        buffer.put(x1).put(y2).put(r).put(g).put(b)
        buffer.put(x2).put(y1).put(r).put(g).put(b)
        buffer.put(x2).put(y2).put(r).put(g).put(b)
    }

    private fun drawBuffer(
        buffer: FloatBuffer,
        vertexCount: Int
    ) {
        buffer.position(0)

        GLES20.glEnableVertexAttribArray(positionHandle)
        GLES20.glEnableVertexAttribArray(colorHandle)

        GLES20.glVertexAttribPointer(
            positionHandle,
            2,
            GLES20.GL_FLOAT,
            false,
            STRIDE,
            buffer
        )

        buffer.position(2)

        GLES20.glVertexAttribPointer(
            colorHandle,
            3,
            GLES20.GL_FLOAT,
            false,
            STRIDE,
            buffer
        )

        GLES20.glDrawArrays(
            GLES20.GL_TRIANGLES,
            0,
            vertexCount
        )

        GLES20.glDisableVertexAttribArray(positionHandle)
        GLES20.glDisableVertexAttribArray(colorHandle)
    }

    private fun compileShader(
        type: Int,
        source: String
    ): Int {
        val shader = GLES20.glCreateShader(type)

        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)

        val status = IntArray(1)

        GLES20.glGetShaderiv(
            shader,
            GLES20.GL_COMPILE_STATUS,
            status,
            0
        )

        if (status[0] == 0) {
            val error = GLES20.glGetShaderInfoLog(shader)
            GLES20.glDeleteShader(shader)
            throw RuntimeException("Shader error: $error")
        }

        return shader
    }
}
