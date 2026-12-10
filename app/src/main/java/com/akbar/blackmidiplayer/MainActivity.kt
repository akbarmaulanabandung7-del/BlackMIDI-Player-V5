
package com.akbar.blackmidiplayer

import android.app.Activity
import android.os.Bundle
import android.os.Build
import android.content.Intent
import android.provider.MediaStore
import android.graphics.Color
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ImageView

class MainActivity : Activity() {

    private lateinit var preview: ImageView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this)
        layout.orientation = LinearLayout.VERTICAL
        layout.gravity = Gravity.CENTER
        layout.setPadding(32, 32, 32, 32)
        layout.setBackgroundColor(Color.rgb(12, 14, 22))

        val title = TextView(this)
        title.text = "BLACK MIDI PLAYER"
        title.textSize = 28f
        title.setTextColor(Color.WHITE)
        title.gravity = Gravity.CENTER

        val subtitle = TextView(this)
        subtitle.text = "Version 5.0"
        subtitle.textSize = 16f
        subtitle.setTextColor(Color.LTGRAY)
        subtitle.gravity = Gravity.CENTER

        val button = Button(this)
        button.text = "PILIH BACKGROUND"

        preview = ImageView(this)
        preview.adjustViewBounds = true
        preview.scaleType = ImageView.ScaleType.FIT_CENTER

        button.setOnClickListener {
            openGallery()
        }

        layout.addView(title)
        layout.addView(subtitle)
        layout.addView(button)
        layout.addView(
            preview,
            LinearLayout.LayoutParams(
                600, 400
            )
        )

        setContentView(layout)
    }

    private fun openGallery() {
        try {
            val intent = if (Build.VERSION.SDK_INT >= 33) {
                Intent(MediaStore.ACTION_PICK_IMAGES)
            } else {
                Intent(Intent.ACTION_GET_CONTENT).apply {
                    type = "image/*"
                }
            }

            startActivityForResult(intent, 100)
        } catch (e: Exception) {
            val fallback = Intent(Intent.ACTION_GET_CONTENT)
            fallback.type = "image/*"
            startActivityForResult(fallback, 100)
        }
    }

    @Deprecated("Legacy activity result")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(
            requestCode, resultCode, data
        )

        if (requestCode == 100 &&
            resultCode == RESULT_OK &&
            data?.data != null
        ) {
            preview.setImageURI(data.data)
        }
    }
}
