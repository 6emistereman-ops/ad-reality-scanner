package com.auditor.adreality

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("AdAuditorPrefs", Context.MODE_PRIVATE)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
        }

        val title = TextView(this).apply {
            text = "Ad Reality Scanner"
            textSize = 22f
            setPadding(0, 0, 0, 32)
        }

        val geminiInput = EditText(this).apply {
            hint = "Paste Gemini API Key"
            setText(prefs.getString("GEMINI_API_KEY", ""))
        }

        val webhookInput = EditText(this).apply {
            hint = "Paste Google Sheet Web App URL"
            setText(prefs.getString("WEBHOOK_URL", ""))
        }

        val saveBtn = Button(this).apply {
            text = "Save Keys"
            setOnClickListener {
                prefs.edit()
                    .putString("GEMINI_API_KEY", geminiInput.text.toString().trim())
                    .putString("WEBHOOK_URL", webhookInput.text.toString().trim())
                    .apply()
                Toast.makeText(this@MainActivity, "Saved!", Toast.LENGTH_SHORT).show()
            }
        }

        val accessBtn = Button(this).apply {
            text = "Enable Background Ad Scanner"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }

        layout.addView(title)
        layout.addView(geminiInput)
        layout.addView(webhookInput)
        layout.addView(saveBtn)
        layout.addView(accessBtn)
        setContentView(layout)
    }
}
