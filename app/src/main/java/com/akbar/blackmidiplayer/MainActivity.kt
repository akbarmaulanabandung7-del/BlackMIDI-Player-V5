
package com.akbar.blackmidiplayer

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ImageView
import android.net.Uri
import android.provider.MediaStore
import android.opengl.GLSurfaceView
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var root: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var glView: GLSurfaceView
    private lateinit var renderer: PianoRenderer

    private lateinit var fpsText: TextView
    private lateinit var noteText: TextView

    private var selectedMidi: Uri? = null
    private var selectedPhoto: Uri? = null
    private var midiReady = false
    private var loading = false
    private var playerScreen = false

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

    private val bg = Color.rgb(7, 10, 18)
    private val panel = Color.rgb(20, 29, 45)
    private val blue = Color.rgb(35, 100, 190)
    private val green = Color.rgb(20, 170, 90)
    private val red = Color.rgb(175, 48, 55)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE

        renderer = PianoRenderer()

        renderer.onStatsUpdate = { fps, played ->
            runOnUiThread {
                if (::fpsText.isInitialized) {
                    fpsText.text = "$fps FPS"
                    noteText.text = String.format(
                        Locale.US,
                        "%,d NOTES",
                        played
                    )
                }
            }
        }

        showSetupScreen()
    }

    private fun makeButton(
        label: String,
        color: Int,
        action: () -> Unit
    ): Button {
        return Button(this).apply {
            text = label
            textSize = 14f
            isAllCaps = false
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            backgroundTintList = ColorStateList.valueOf(color)
            minHeight = 48
            setOnClickListener { action() }
        }
    }

    private fun makeLabel(textValue: String): TextView {
        return TextView(this).apply {
            text = textValue
            textSize = 14f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        }
    }

    private fun showSetupScreen() {
        playerScreen = false

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(bg)
            setPadding(18, 12, 18, 12)
        }

        val title = TextView(this).apply {
            text = "BLACK MIDI PLAYER"
            textSize = 27f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }

        val subtitle = TextView(this).apply {
            text = "V5.8  •  MIDI VISUALIZER"
            textSize = 12f
            setTextColor(Color.rgb(100, 170, 255))
            gravity = Gravity.CENTER
        }

        val midiPanel = makePanel()
        midiPanel.addView(makeLabel("♫  MIDI FILE"))

        val midiButton = makeButton(
            if (selectedMidi == null) "+ PILIH MIDI"
            else "✓ MIDI DIPILIH",
            blue
        ) {
            openMidiPicker()
        }

        midiPanel.addView(
            midiButton,
            matchParams(48)
        )

        val photoPanel = makePanel()
        photoPanel.addView(makeLabel("▣  BACKGROUND FOTO"))

        val photoButton = makeButton(
            if (selectedPhoto == null) "+ PILIH FOTO"
            else "✓ FOTO DIPILIH",
            Color.rgb(100, 65, 155)
        ) {
            openPhotoPicker()
        }

        photoPanel.addView(
            photoButton,
            matchParams(48)
        )

        statusText = TextView(this).apply {
            text = "Pilih file MIDI untuk memulai."
            textSize = 12f
            setTextColor(Color.rgb(30, 220, 120))
            gravity = Gravity.CENTER
            setPadding(4, 10, 4, 10)
        }

        val startButton = makeButton(
            "▶  MULAI",
            green
        ) {
            if (midiReady) {
                showPlayerScreen()
            } else {
                loadSelectedMidi()
            }
        }

        root.addView(title, matchParams(48))
        root.addView(subtitle, matchParams(28))
        root.addView(midiPanel, matchParams(105))
        root.addView(photoPanel, matchParams(105))
        root.addView(statusText, matchParams(55))
        root.addView(startButton, matchParams(55))

        setContentView(root)

        statusText.text = if (midiReady) {
            "MIDI siap dimainkan!"
        } else {
            "Pilih MIDI untuk memulai."
        }
    }

    private fun makePanel(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(12, 8, 12, 8)
            background = GradientDrawable().apply {
                setColor(panel)
                cornerRadius = 18f
            }
        }
    }

    private fun matchParams(height: Int): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            height
        ).apply {
            setMargins(0, 5, 0, 5)
        }
    }

    private fun showPlayerScreen() {
        if (!midiReady) return

        playerScreen = true

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            setPadding(5, 3, 5, 3)
            keepScreenOn = true
        }

        val statsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        fpsText = TextView(this).apply {
            text = "-- FPS"
            textSize = 19f
            setTextColor(Color.rgb(50, 240, 120))
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }

        noteText = TextView(this).apply {
            text = "0 NOTES"
            textSize = 19f
            setTextColor(Color.rgb(90, 170, 255))
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }

        statsRow.addView(
            fpsText,
            LinearLayout.LayoutParams(0, 42, 1f)
        )

        statsRow.addView(
            noteText,
            LinearLayout.LayoutParams(0, 42, 1f)
        )

        glView = GLSurfaceView(this).apply {
            setEGLContextClientVersion(2)
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val play = makeButton("▶ PLAY", green) {
            renderer.play()
        }

        val pause = makeButton("Ⅱ PAUSE", blue) {
            renderer.pause()
        }

        val stop = makeButton("■ STOP", red) {
            renderer.stop()
            fpsText.text = "-- FPS"
            noteText.text = "0 NOTES"
        }

        controls.addView(play, weightedButton())
        controls.addView(pause, weightedButton())
        controls.addView(stop, weightedButton())

        val back = makeButton(
            "← KEMBALI KE SETUP",
            panel
        ) {
            renderer.pause()
            glView.onPause()
            showSetupScreen()
        }

        root.addView(statsRow)
        root.addView(
            glView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )
        root.addView(controls, matchParams(55))
        root.addView(back, matchParams(45))

        setContentView(root)

        glView.onResume()
    }

    private fun weightedButton(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            0,
            48,
            1f
        ).apply {
            setMargins(3, 2, 3, 2)
        }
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

    private fun openPhotoPicker() {
        val intent = Intent(MediaStore.ACTION_PICK_IMAGES)
        startActivityForResult(intent, REQUEST_BACKGROUND)
    }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (resultCode != RESULT_OK || data?.data == null) return

        when (requestCode) {
            REQUEST_MIDI -> {
                selectedMidi = data.data
                midiReady = false
                showSetupScreen()
            }

            REQUEST_BACKGROUND -> {
                selectedPhoto = data.data
                showSetupScreen()
            }
        }
    }

    private fun loadSelectedMidi() {
        val uri = selectedMidi ?: run {
            statusText.text = "Pilih file MIDI terlebih dahulu."
            return
        }

        if (loading) return
        loading = true

        statusText.text = "MEMBACA MIDI..."

        Thread {
            try {
                val midiFile = File(cacheDir, "selected_song.mid")

                contentResolver.openInputStream(uri).use { input ->
                    if (input == null) {
                        throw Exception("File tidak bisa dibuka")
                    }

                    FileOutputStream(midiFile).use { output ->
                        input.copyTo(output)
                    }
                }

                val result = nativeLoadMidi(
                    midiFile.absolutePath
                )

                if (!result.startsWith(
                        "FULL MIDI NOTE PARSE SUCCESS"
                    )
                ) {
                    runOnUiThread {
                        loading = false
                        statusText.text = result
                    }
                    return@Thread
                }

                val received = nativeGetNotes()
                    ?: throw Exception("Data MIDI kosong")

                if (received.size % 5 != 0) {
                    throw Exception("Data note tidak valid")
                }

                val noteCount = received.size / 5

                runOnUiThread {
                    renderer.setNotes(received)
                    midiReady = true
                    loading = false

                    statusText.text =
                        "BERHASIL: $noteCount NOTES"

                    // Jangan otomatis mulai lagu.
                    // Pengguna menekan MULAI sendiri.
                }

            } catch (e: Exception) {
                runOnUiThread {
                    loading = false
                    statusText.text =
                        "ERROR: ${e.message}"
                }
            }
        }.start()
    }

    override fun onBackPressed() {
        if (playerScreen) {
            renderer.pause()
            glView.onPause()
            showSetupScreen()
        } else {
            super.onBackPressed()
        }
    }

    override fun onResume() {
        super.onResume()

        if (playerScreen && ::glView.isInitialized) {
            glView.onResume()
        }
    }

    override fun onPause() {
        if (playerScreen && ::glView.isInitialized) {
            renderer.pause()
            glView.onPause()
        }

        super.onPause()
    }
}
