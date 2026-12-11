
package com.akbar.blackmidiplayer

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.graphics.Color
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ImageView
import android.net.Uri
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var statusText: TextView
    private lateinit var preview: ImageView

    private var noteData: FloatArray? = null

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

        createInterface()
        statusText.text = nativeStatus()
    }

    private fun createInterface() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(22, 12, 22, 12)
            setBackgroundColor(Color.rgb(10, 13, 22))
        }

        val title = TextView(this).apply {
            text = "BLACK MIDI PLAYER"
            textSize = 28f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }

        val version = TextView(this).apply {
            text = "VERSION 5.3"
            textSize = 17f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
        }

        statusText = TextView(this).apply {
            textSize = 17f
            setTextColor(Color.rgb(0, 230, 70))
            gravity = Gravity.CENTER
            setPadding(4, 12, 4, 12)
        }

        val midiButton = Button(this).apply {
            text = "PILIH FILE MIDI"
            setOnClickListener {
                openMidiPicker()
            }
        }

        val backgroundButton = Button(this).apply {
            text = "PILIH BACKGROUND"
            setOnClickListener {
                openBackgroundPicker()
            }
        }

        preview = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = true
        }

        root.addView(
            title,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        root.addView(
            version,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        root.addView(
            statusText,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        root.addView(
            midiButton,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                58
            )
        )

        root.addView(
            backgroundButton,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                58
            )
        )

        root.addView(
            preview,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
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

        val uri = data.data!!

        when (requestCode) {
            REQUEST_MIDI -> loadMidi(uri)

            REQUEST_BACKGROUND -> {
                preview.setImageURI(uri)
            }
        }
    }

    private fun loadMidi(uri: Uri) {
        statusText.text = "MEMBACA FILE MIDI..."

        try {
            val midiFile = File(cacheDir, "selected_song.mid")

            contentResolver.openInputStream(uri).use { input ->

                if (input == null) {
                    statusText.text = "ERROR: Cannot open MIDI"
                    return
                }

                FileOutputStream(midiFile).use { output ->
                    input.copyTo(output)
                }
            }

            // Parse MIDI menggunakan C++.
            val result = nativeLoadMidi(midiFile.absolutePath)

            if (!result.startsWith("FULL MIDI NOTE PARSE SUCCESS")) {
                statusText.text = result
                noteData = null
                return
            }

            statusText.text =
                "$result\n\nMENGAMBIL DATA NOT..."

            // Ambil seluruh data not dari C++.
            val received = nativeGetNotes()

            if (received == null || received.size % 5 != 0) {
                statusText.text =
                    "$result\n\nERROR: Invalid note data"
                noteData = null
                return
            }

            noteData = received

            val noteCount = received.size / 5

            var minPitch = 127
            var maxPitch = 0

            for (i in 0 until noteCount) {
                val pitch = received[i * 5 + 2].toInt()

                if (pitch < minPitch) minPitch = pitch
                if (pitch > maxPitch) maxPitch = pitch
            }

            val dataSizeKB =
                received.size * 4.0 / 1024.0

            val formattedSize = String.format(
                Locale.US,
                "%.2f",
                dataSizeKB
            )

            statusText.text =
                "$result\n\n" +
                "ANDROID NOTE DATA BRIDGE SUCCESS\n" +
                "Received notes: $noteCount\n" +
                "Float values: ${received.size}\n" +
                "Pitch range: $minPitch - $maxPitch\n" +
                "Data size: $formattedSize KB\n\n" +
                "ANDROID NOTE DATA READY"

        } catch (e: Exception) {
            noteData = null

            statusText.text =
                "ERROR: ${e.javaClass.simpleName}\n${e.message}"
        }
    }
}
