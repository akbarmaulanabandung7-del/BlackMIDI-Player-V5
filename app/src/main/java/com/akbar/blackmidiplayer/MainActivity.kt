
package com.akbar.blackmidiplayer

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.net.Uri
import android.provider.MediaStore
import android.opengl.GLSurfaceView
import android.content.res.ColorStateList
import java.io.File
import java.io.FileOutputStream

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

    private val bgColor = Color.rgb(7, 10, 18)
    private val panelColor = Color.rgb(20, 29, 45)
    private val greenColor = Color.rgb(20, 170, 90)
    private val blueColor = Color.rgb(35, 100, 190)
    private val redColor = Color.rgb(175, 48, 55)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE

        renderer = PianoRenderer()
        createInterface()

        statusText.text = nativeStatus()
    }

    private fun createButton(
        label: String,
        color: Int,
        action: () -> Unit
    ): Button {
        return Button(this).apply {
            text = label
            textSize = 13f
            isAllCaps = false
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            backgroundTintList = ColorStateList.valueOf(color)
            setPadding(4, 0, 4, 0)
            minHeight = 46
            minimumHeight = 46
            setOnClickListener { action() }
        }
    }

    private fun createInterface() {

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(bgColor)
            setPadding(8, 4, 8, 4)
            keepScreenOn = true
        }

        // TOP BUTTONS

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val midiButton = createButton(
            "♫  PILIH MIDI",
            blueColor
        ) {
            openMidiPicker()
        }

        val photoButton = createButton(
            "▣  PILIH FOTO",
            panelColor
        ) {
            openBackgroundPicker()
        }

        topRow.addView(
            midiButton,
            LinearLayout.LayoutParams(0, 46, 1f).apply {
                setMargins(3, 2, 3, 2)
            }
        )

        topRow.addView(
            photoButton,
            LinearLayout.LayoutParams(0, 46, 1f).apply {
                setMargins(3, 2, 3, 2)
            }
        )

        // STATUS

        statusText = TextView(this).apply {
            text = "BLACK MIDI PLAYER V5.6"
            textSize = 12f
            setTextColor(Color.rgb(30, 230, 110))
            gravity = Gravity.CENTER
            maxLines = 2
            setPadding(4, 5, 4, 5)
            typeface = Typeface.MONOSPACE
        }

        // OPENGL VISUALIZER

        glView = GLSurfaceView(this).apply {
            setEGLContextClientVersion(2)
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY

            setBackgroundColor(Color.TRANSPARENT)
        }

        // BOTTOM CONTROLS

        val controlRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val playButton = createButton(
            "▶  PLAY",
            greenColor
        ) {
            renderer.play()
            statusText.text = "PLAYING"
        }

        val pauseButton = createButton(
            "Ⅱ  PAUSE",
            blueColor
        ) {
            renderer.pause()
            statusText.text = "PAUSED"
        }

        val stopButton = createButton(
            "■  STOP",
            redColor
        ) {
            renderer.stop()
            statusText.text = "STOPPED"
        }

        controlRow.addView(
            playButton,
            LinearLayout.LayoutParams(0, 48, 1f).apply {
                setMargins(3, 3, 3, 3)
            }
        )

        controlRow.addView(
            pauseButton,
            LinearLayout.LayoutParams(0, 48, 1f).apply {
                setMargins(3, 3, 3, 3)
            }
        )

        controlRow.addView(
            stopButton,
            LinearLayout.LayoutParams(0, 48, 1f).apply {
                setMargins(3, 3, 3, 3)
            }
        )

        // BUILD LAYOUT

        root.addView(
            topRow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        root.addView(
            statusText,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                34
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

        root.addView(
            controlRow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                54
            )
        )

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
                    "FOTO DIPILIH - integrasi background menyusul"
            }
        }
    }

    private fun loadMidi(uri: Uri) {
        statusText.text = "MEMBACA MIDI..."

        Thread {
            try {
                val midiFile =
                    File(cacheDir, "selected_song.mid")

                contentResolver.openInputStream(uri).use { input ->

                    if (input == null) {
                        runOnUiThread {
                            statusText.text =
                                "ERROR: File tidak bisa dibuka"
                        }
                        return@Thread
                    }

                    FileOutputStream(midiFile).use { output ->
                        input.copyTo(output)
                    }
                }

                val result =
                    nativeLoadMidi(midiFile.absolutePath)

                if (!result.startsWith(
                        "FULL MIDI NOTE PARSE SUCCESS"
                    )
                ) {
                    runOnUiThread {
                        statusText.text = result
                    }
                    return@Thread
                }

                val received = nativeGetNotes()

                if (received == null ||
                    received.size % 5 != 0
                ) {
                    runOnUiThread {
                        statusText.text =
                            "ERROR: Data note tidak valid"
                    }
                    return@Thread
                }

                val noteCount = received.size / 5

                var minPitch = 127
                var maxPitch = 0

                for (i in 0 until noteCount) {
                    val pitch =
                        received[i * 5 + 2].toInt()

                    minPitch = minOf(minPitch, pitch)
                    maxPitch = maxOf(maxPitch, pitch)
                }

                runOnUiThread {
                    renderer.setNotes(received)

                    statusText.text =
                        "READY | Notes: $noteCount | Pitch: $minPitch-$maxPitch"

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
