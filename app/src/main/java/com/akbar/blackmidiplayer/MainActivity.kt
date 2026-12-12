
package com.akbar.blackmidiplayer

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.opengl.GLSurfaceView
import android.net.Uri
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var renderer: PianoRenderer
    private lateinit var glView: GLSurfaceView

    private lateinit var statusText: TextView
    private lateinit var npsText: TextView
    private lateinit var totalText: TextView

    private var selectedMidi: Uri? = null
    private var selectedPhoto: Uri? = null

    private var midiReady = false
    private var loading = false
    private var playerScreen = false

    private var totalNotes = 0
    private var lastPlayed = 0
    private var lastStatsTime = 0L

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
            val now = System.nanoTime()

            val elapsed = if (lastStatsTime == 0L) {
                0.5
            } else {
                (now - lastStatsTime) / 1_000_000_000.0
            }

            val difference = if (played >= lastPlayed) {
                played - lastPlayed
            } else {
                0
            }

            val nps = if (elapsed > 0) {
                (difference / elapsed).toInt()
            } else {
                0
            }

            lastPlayed = played
            lastStatsTime = now

            runOnUiThread {
                if (::npsText.isInitialized) {
                    npsText.text = "NPS: $nps"
                    totalText.text = String.format(
                        Locale.US,
                        "TOTAL: %,d",
                        totalNotes
                    )
                }
            }
        }

        showSetupScreen()
    }

    // =========================
    // UI HELPERS
    // =========================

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
            minHeight = 46
            setOnClickListener { action() }
        }
    }

    private fun makePanel(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(12, 10, 12, 10)

            background = GradientDrawable().apply {
                setColor(panel)
                cornerRadius = 16f
            }
        }
    }

    private fun makeLabel(value: String): TextView {
        return TextView(this).apply {
            text = value
            textSize = 14f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
    }

    // =========================
    // SETUP SCREEN
    // =========================

    private fun showSetupScreen() {

        playerScreen = false

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(bg)
            setPadding(24, 12, 24, 12)
        }

        val title = TextView(this).apply {
            text = "BLACK MIDI PLAYER"
            textSize = 27f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }

        val subtitle = TextView(this).apply {
            text = "V5.8.2  •  MIDI VISUALIZER"
            textSize = 12f
            setTextColor(Color.rgb(100, 170, 255))
            gravity = Gravity.CENTER
        }

        val selectionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val midiPanel = makePanel()
        midiPanel.addView(makeLabel("♫  MIDI FILE"))

        midiPanel.addView(
            makeButton(
                if (selectedMidi == null) "PILIH MIDI"
                else "GANTI MIDI",
                blue
            ) {
                openMidiPicker()
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                48
            )
        )

        val photoPanel = makePanel()
        photoPanel.addView(makeLabel("▣  FOTO BACKGROUND"))

        photoPanel.addView(
            makeButton(
                if (selectedPhoto == null) "PILIH FOTO"
                else "GANTI FOTO",
                Color.rgb(100, 65, 155)
            ) {
                openPhotoPicker()
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                48
            )
        )

        selectionRow.addView(
            midiPanel,
            LinearLayout.LayoutParams(0, 110, 1f).apply {
                setMargins(5, 5, 5, 5)
            }
        )

        selectionRow.addView(
            photoPanel,
            LinearLayout.LayoutParams(0, 110, 1f).apply {
                setMargins(5, 5, 5, 5)
            }
        )

        statusText = TextView(this).apply {
            text = "Pilih file MIDI untuk memulai."
            textSize = 13f
            setTextColor(Color.rgb(30, 220, 120))
            gravity = Gravity.CENTER
            maxLines = 2
            setPadding(5, 5, 5, 5)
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

        root.addView(
            title,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                45
            )
        )

        root.addView(
            subtitle,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                25
            )
        )

        root.addView(
            selectionRow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                120
            )
        )

        root.addView(
            statusText,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                45
            )
        )

        root.addView(
            startButton,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                52
            )
        )

        setContentView(root)

        statusText.text = when {
            loading -> "MEMBACA MIDI..."
            midiReady -> "MIDI SIAP • $totalNotes NOTES"
            selectedMidi != null -> "MIDI DIPILIH • TEKAN MULAI"
            else -> "Pilih file MIDI untuk memulai."
        }
    }

    // =========================
    // PLAYER SCREEN
    // =========================

    private fun showPlayerScreen() {

        if (!midiReady) return

        playerScreen = true

        lastPlayed = 0
        lastStatsTime = 0L

        // Satu kolom: stats, piano, lalu kontrol.
        // GLView tidak lagi memenuhi seluruh layar.
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            keepScreenOn = true
            setPadding(5, 4, 5, 5)
        }

        // TOP RIGHT STATS
        val statsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            setPadding(12, 3, 14, 3)

            background = GradientDrawable().apply {
                setColor(Color.rgb(12, 19, 32))
                cornerRadius = 12f
            }
        }

        npsText = TextView(this).apply {
            text = "NPS: 0"
            textSize = 16f
            setTextColor(Color.rgb(50, 240, 120))
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.END
            includeFontPadding = false
        }

        totalText = TextView(this).apply {
            text = String.format(
                Locale.US,
                "TOTAL: %,d",
                totalNotes
            )
            textSize = 14f
            setTextColor(Color.rgb(90, 170, 255))
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.END
            includeFontPadding = false
        }

        statsContainer.addView(npsText)
        statsContainer.addView(totalText)

        root.addView(
            statsContainer,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                55
            ).apply {
                setMargins(3, 2, 3, 5)
            }
        )

        // PIANO AREA
        glView = GLSurfaceView(this).apply {
            setEGLContextClientVersion(2)
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }

        root.addView(
            glView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        // BOTTOM CONTROLS
        val bottomPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(5, 5, 5, 5)

            background = GradientDrawable().apply {
                setColor(Color.rgb(12, 19, 32))
                cornerRadius = 14f
            }
        }

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        controls.addView(
            makeButton("▶ PLAY", green) {
                renderer.play()
            },
            weightedButton()
        )

        controls.addView(
            makeButton("Ⅱ PAUSE", blue) {
                renderer.pause()
            },
            weightedButton()
        )

        controls.addView(
            makeButton("■ STOP", red) {
                renderer.stop()
                lastPlayed = 0
                npsText.text = "NPS: 0"
            },
            weightedButton()
        )

        val back = makeButton(
            "← KEMBALI KE SETUP",
            panel
        ) {
            renderer.pause()
            glView.onPause()
            showSetupScreen()
        }

        bottomPanel.addView(
            controls,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                52
            )
        )

        bottomPanel.addView(
            back,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                42
            ).apply {
                setMargins(3, 4, 3, 0)
            }
        )

        root.addView(
            bottomPanel,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                105
            ).apply {
                setMargins(3, 5, 3, 2)
            }
        )

        setContentView(root)
        glView.onResume()
    }

    private fun weightedButton(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            0,
            48,
            1f
        ).apply {
            setMargins(4, 2, 4, 2)
        }
    }

    // =========================
    // FILE PICKERS
    // =========================

    private fun openMidiPicker() {

        val intent = Intent(
            Intent.ACTION_OPEN_DOCUMENT
        ).apply {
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

            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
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

        if (resultCode != RESULT_OK) return

        val uri = data?.data ?: return

        when (requestCode) {
            REQUEST_MIDI -> {
                selectedMidi = uri
                midiReady = false
                showSetupScreen()
            }

            REQUEST_BACKGROUND -> {
                selectedPhoto = uri
                showSetupScreen()
            }
        }
    }

    // =========================
    // MIDI LOADER
    // =========================

    private fun loadSelectedMidi() {

        val uri = selectedMidi

        if (uri == null) {
            statusText.text = "PILIH MIDI TERLEBIH DAHULU."
            return
        }

        if (loading) return

        loading = true
        statusText.text = "MEMBACA MIDI..."

        Thread {

            try {

                val midiFile = File(
                    cacheDir,
                    "selected_song.mid"
                )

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

                val count = received.size / 5

                runOnUiThread {

                    renderer.setNotes(received)

                    totalNotes = count
                    midiReady = true
                    loading = false

                    statusText.text =
                        "MIDI SIAP • $totalNotes NOTES"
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

    // =========================
    // BACK AND LIFECYCLE
    // =========================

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
