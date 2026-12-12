
package com.akbar.blackmidiplayer

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ImageView
import android.net.Uri
import android.provider.MediaStore
import android.opengl.GLSurfaceView
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var statusText: TextView
    private lateinit var glView: GLSurfaceView
    private lateinit var renderer: PianoRenderer

    private external fun nativeStatus(): String
    private external fun nativeLoadMidi(path: String): String
    private external fun nativeGetNotes(): FloatArray?

    companion object {
        private const val REQUEST_MIDI = 200
        private const val REQUEST_BACKGROUND = 100

        init {
            System.loadLibrary("blackmidi")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION

        renderer = PianoRenderer()
        createInterface()

        statusText.text = nativeStatus()
    }

    private fun createInterface() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(7, 10, 18))
            setPadding(8, 5, 8, 5)
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val midiButton = Button(this).apply {
            text = "PILIH MIDI"
            textSize = 12f
            setOnClickListener { openMidiPicker() }
        }

        val backgroundButton = Button(this).apply {
            text = "PILIH FOTO"
            textSize = 12f
            setOnClickListener { openBackgroundPicker() }
        }

        topRow.addView(
            midiButton,
            LinearLayout.LayoutParams(0, 48, 1f)
        )

        topRow.addView(
            backgroundButton,
            LinearLayout.LayoutParams(0, 48, 1f)
        )

        statusText = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.rgb(0, 230, 90))
            gravity = Gravity.CENTER
            maxLines = 3
            setPadding(4, 3, 4, 3)
        }

        glView = GLSurfaceView(this).apply {
            setEGLContextClientVersion(2)
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }

        val controlRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val playButton = Button(this).apply {
            text = "PLAY"
            setOnClickListener { renderer.play() }
        }

        val pauseButton = Button(this).apply {
            text = "PAUSE"
            setOnClickListener { renderer.pause() }
        }

        val stopButton = Button(this).apply {
            text = "STOP"
            setOnClickListener { renderer.stop() }
        }

        controlRow.addView(
            playButton,
            LinearLayout.LayoutParams(0, 48, 1f)
        )

        controlRow.addView(
            pauseButton,
            LinearLayout.LayoutParams(0, 48, 1f)
        )

        controlRow.addView(
            stopButton,
            LinearLayout.LayoutParams(0, 48, 1f)
        )

        root.addView(topRow)

        root.addView(
            statusText,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        root.addView(
            glView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        root.addView(controlRow)

        setContentView(root)
    }

    private fun openMidiPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"

            putExtra(
                Intent.EXTRA_MIME_TYPES,
                arrayOf(
                    "audio/midi",
                    "audio/x-midi",
                    "application/octet-stream"
                )
            )

            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        startActivityForResult(intent, REQUEST_MIDI)
    }

    private fun openBackgroundPicker() {
        val intent = Intent(MediaStore.ACTION_PICK_IMAGES)
        startActivityForResult(intent, REQUEST_BACKGROUND)
    }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (resultCode != RESULT_OK || data?.data == null) {
            return
        }

        when (requestCode) {
            REQUEST_MIDI -> loadMidi(data.data!!)

            REQUEST_BACKGROUND -> {
                statusText.text =
                    "Foto dipilih. Integrasi background menyusul."
            }
        }
    }

    private fun loadMidi(uri: Uri) {
        statusText.text = "MEMBACA MIDI..."

        Thread {
            try {
                val midiFile = File(cacheDir, "selected_song.mid")

                contentResolver.openInputStream(uri).use { input ->
                    if (input == null) {
                        runOnUiThread {
                            statusText.text = "ERROR: File tidak bisa dibuka"
                        }
                        return@Thread
                    }

                    FileOutputStream(midiFile).use { output ->
                        input.copyTo(output)
                    }
                }

                val result = nativeLoadMidi(midiFile.absolutePath)

                if (!result.startsWith("FULL MIDI NOTE PARSE SUCCESS")) {
                    runOnUiThread {
                        statusText.text = result
                    }
                    return@Thread
                }

                val received = nativeGetNotes()

                if (received == null || received.size % 5 != 0) {
                    runOnUiThread {
                        statusText.text = "ERROR: Data not tidak valid"
                    }
                    return@Thread
                }

                val noteCount = received.size / 5

                var minPitch = 127
                var maxPitch = 0

                for (i in 0 until noteCount) {
                    val pitch = received[i * 5 + 2].toInt()
                    minPitch = minOf(minPitch, pitch)
                    maxPitch = maxOf(maxPitch, pitch)
                }

                runOnUiThread {
                    renderer.setNotes(received)

                    val pitchRange = "$minPitch-$maxPitch"

                    statusText.text =
                        "VISUALIZER READY | Notes: $noteCount | Pitch: $pitchRange"

                    glView.requestRender()
                }

            } catch (e: Exception) {
                runOnUiThread {
                    statusText.text =
                        "ERROR: ${e.javaClass.simpleName}: ${e.message}"
                }
            }
        }.start()
    }

    override fun onResume() {
        super.onResume()

        if (::glView.isInitialized) {
            glView.onResume()
        }
    }

    override fun onPause() {
        if (::glView.isInitialized) {
            renderer.pause()
            glView.onPause()
        }

        super.onPause()
    }
}
