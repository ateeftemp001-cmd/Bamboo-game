package com.ateef.omnibot

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var statusText: TextView
    private lateinit var actionBtn: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#0D1117"))
            setPadding(56, 56, 56, 56)
        }

        val title = TextView(this).apply {
            text = "BAMBOO 45° LASER AIM"
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#00FFAA"))
            gravity = Gravity.CENTER
        }

        val guide = TextView(this).apply {
            text = "1. START dabao aur Bamboo game kholo.\n" +
                   "2. Drag grip (✥) se ⊕ crosshair ko left pillar ke top-right kone (bamboo ki jad) par set karo.\n" +
                   "3. 🔒 LOCK dabao.\n" +
                   "4. Agle pillar ke center ke upar jahan 45° line mile, uski horizontal line par bamboo pahunchte hi chhod do!"
            textSize = 14f
            setTextColor(Color.parseColor("#C9D1D9"))
            setPadding(0, 36, 0, 48)
            setLineSpacing(8f, 1.1f)
        }

        statusText = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.parseColor("#FFD166"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 24)
        }

        actionBtn = Button(this).apply {
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setPadding(48, 32, 48, 32)
        }

        val stopBtn = Button(this).apply {
            text = "STOP OVERLAY"
            textSize = 14f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#B91C1C"))
            setPadding(40, 24, 40, 24)
            setOnClickListener {
                stopService(Intent(this@MainActivity, AimOverlayService::class.java))
                Toast.makeText(this@MainActivity, "Overlay Stopped", Toast.LENGTH_SHORT).show()
            }
        }

        val spacer = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = 28 }

        root.addView(title)
        root.addView(guide)
        root.addView(statusText)
        root.addView(actionBtn, spacer)
        root.addView(stopBtn, spacer)
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        refreshUi()
    }

    private fun canDraw(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this)
    }

    private fun refreshUi() {
        if (!canDraw()) {
            statusText.text = "Permission Required: Display Over Other Apps"
            actionBtn.text = "GRANT OVERLAY PERMISSION"
            actionBtn.setBackgroundColor(Color.parseColor("#D97706"))
            actionBtn.setTextColor(Color.WHITE)
            actionBtn.setOnClickListener {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            }
        } else {
            statusText.text = "Ready! No Accessibility or Screen Capture needed."
            actionBtn.text = "START 45° LASER AIM"
            actionBtn.setBackgroundColor(Color.parseColor("#00C853"))
            actionBtn.setTextColor(Color.BLACK)
            actionBtn.setOnClickListener {
                val svc = Intent(this, AimOverlayService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(svc)
                } else {
                    startService(svc)
                }
                moveTaskToBack(true)
            }
        }
    }
}
