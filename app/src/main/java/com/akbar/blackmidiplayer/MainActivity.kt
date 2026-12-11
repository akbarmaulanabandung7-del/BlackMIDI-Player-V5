
package com.akbar.blackmidiplayer

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.provider.MediaStore
import android.graphics.Color
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ImageView
import android.net.Uri
import java.io.File

class MainActivity : Activity() {

    private lateinit var preview: ImageView
    private lateinit var status: TextView

    private external fun nativeStatus(): String
    private external fun nativeLoadMidi(path: String): String

    companion object {
        init {
            System.loadLibrary("blackmidi")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this)
        layout.orientation = LinearLayout.VERTICAL
        layout.gravity = Gravity.CENTER
        layout.setPadding(24, 24, 24, 24)
        layout.setBackgroundColor(Color.rgb(12, 14, 22))

        val title = TextView(this)
        title.text = "BLACK MIDI PLAYER"
        title.textSize = 28f
        title.setTextColor(Color.WHITE)
        title.gravity = Gravity.CENTER

        val subtitle = TextView(this)
        subtitle.text = "VERSION 5.0"
        subtitle.setTextColor(Color.LTGRAY)
        subtitle.textSize = 16f

        status = TextView(this)
        status.text = nativeStatus()
        status.setTextColor(Color.GREEN)
        status.textSize = 14f
        status.gravity = Gravity.CENTER

        val midiButton = Button(this)
        midiButton.text = "PILIH FILE MIDI"

        val backgroundButton = Button(this)
        backgroundButton.text = "PILIH BACKGROUND"

        preview = ImageView(this)
        preview.adjustViewBounds = true
        preview.scaleType = ImageView.ScaleType.FIT_CENTER

        midiButton.setOnClickListener {
            openMidiPicker()
        }

        backgroundButton.setOnClickListener {
            openGallery()
        }

        layout.addView(title)
        layout.addView(subtitle)
        layout.addView(status)
        layout.addView(midiButton)
        layout.addView(backgroundButton)

        layout.addView(
            preview,
            LinearLayout.LayoutParams(600, 350)
        )

        setContentView(layout)
    }

    private fun openMidiPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(
                Intent.EXTRA_MIME_TYPES,
                arrayOf("audio/midi", "audio/x-midi", "application/octet-stream")
            )
        }

        startActivityForResult(intent, 200)
    }

    private fun openGallery() {
        val intent = Intent(MediaStore.ACTION_PICK_IMAGES)
        startActivityForResult(intent, 100)
    }

    private fun loadMidi(uri: Uri) {
        try {
            val input = contentResolver.openInputStream(uri)
                ?: throw Exception("Tidak bisa membuka file")

            val file = File(cacheDir, "selected_song.mid")

            input.use { source ->
                file.outputStream().use { target ->
                    source.copyTo(target)
                }
            }

            status.text = nativeLoadMidi(file.absolutePath)
            status.setTextColor(Color.GREEN)

        } catch (e: Exception) {
            status.text = "Gagal membuka MIDI: ${e.message}"
            status.setTextColor(Color.RED)
        }
    }

    @Deprecated("Legacy activity result")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (resultCode != RESULT_OK || data?.data == null) return

        when (requestCode) {
            100 -> {
                preview.setImageURI(data.data)
            }

            200 -> {
                loadMidi(data.data!!)
            }
        }
    }
}
