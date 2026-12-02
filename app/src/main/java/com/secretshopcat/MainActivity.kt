package com.secretshopcat

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

private const val REQ_CAPTURE = 42
private const val BG = 0xFF0A1328.toInt()
private const val PANEL = 0xFF111F3D.toInt()
private const val ACCENT = 0xFF3B82F6.toInt()
private const val TEXT = 0xFFDBE7FF.toInt()
private const val MUTED = 0xFF7F93B8.toInt()
private const val OK = 0xFF7EE2A8.toInt()
private const val BAD = 0xFFFF8DA1.toInt()

class MainActivity : Activity() {
    private lateinit var overlayState: TextView
    private lateinit var accState: TextView
    private lateinit var startBtn: TextView

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun box(color: Int, r: Int = 4) = GradientDrawable().apply { setColor(color); cornerRadius = dp(r).toFloat() }

    private fun text(t: String, size: Float, color: Int = TEXT, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = size; setTextColor(color); typeface = if (bold) Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) else Typeface.MONOSPACE
    }

    private fun button(t: String, color: Int, onTap: () -> Unit) = text(t, 14f, Color.WHITE, true).apply {
        gravity = Gravity.CENTER; setPadding(dp(12), dp(12), dp(12), dp(12)); background = box(color, 4)
        setOnClickListener { onTap() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = BG
        window.navigationBarColor = BG

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(28))
        }
        col.addView(ImageView(this).apply {
            setImageDrawable(android.graphics.drawable.BitmapDrawable(resources, android.graphics.BitmapFactory.decodeResource(resources, R.drawable.cat_a)).apply { isFilterBitmap = false })
        }, LinearLayout.LayoutParams(dp(80), dp(80)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        col.addView(text("itu's bot", 24f, TEXT, true).apply { gravity = Gravity.CENTER })
        col.addView(text("secret shop refresher for epic seven", 12f, MUTED).apply { gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(18)) })

        fun card(title: String, body: String, state: TextView?, btn: TextView?) {
            val c = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = box(PANEL).apply { setStroke(dp(2), 0xFF1E3A6B.toInt()) }; setPadding(dp(14), dp(12), dp(14), dp(14)) }
            c.addView(text(title, 15f, TEXT, true))
            c.addView(text(body, 12f, MUTED).apply { setPadding(0, dp(2), 0, dp(6)) })
            state?.let { c.addView(it) }
            btn?.let { c.addView(it, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }) }
            col.addView(c, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        }

        overlayState = text("", 12f, MUTED)
        accState = text("", 12f, MUTED)
        startBtn = button("start itu's bot", ACCENT) { startCapture() }

        card("1. float over the game", "lets the little cat panel sit on top of the game.", overlayState,
            button("allow", 0xFF1E3A6B.toInt()) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            })
        card("2. accessibility", "so it can tap and swipe for you. on android 13 and up you may first need app info, the three dot menu, then allow restricted settings.", accState,
            button("open accessibility settings", 0xFF1E3A6B.toInt()) { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
        card("3. start", "allow screen capture so it can see the shop. then open the secret shop and press start on the cat panel.", null, startBtn)

        fun link(label: String, shown: String, url: String) {
            col.addView(text("$label  $shown", 13f, ACCENT, true).apply {
                paintFlags = paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(10), dp(8), dp(10))
                setOnClickListener {
                    try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) {}
                }
            }, LinearLayout.LayoutParams(-1, -2))
        }
        link("discord server", "discord.gg/EpUtBnFBbg", "https://discord.gg/EpUtBnFBbg")
        link("youtube channel", "youtube.com/@baloneybalobal", "https://www.youtube.com/@baloneybalobal")

        setContentView(ScrollView(this).apply { setBackgroundColor(BG); addView(col) })

        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    override fun onResume() {
        super.onResume()
        val overlay = Settings.canDrawOverlays(this)
        overlayState.text = if (overlay) "allowed" else "not allowed yet"
        overlayState.setTextColor(if (overlay) OK else BAD)
        val acc = accessibilityOn()
        accState.text = if (acc) "on" else "off, turn on itu's bot in the list"
        accState.setTextColor(if (acc) OK else BAD)
        startBtn.alpha = if (overlay && acc) 1f else 0.5f
    }

    private fun accessibilityOn(): Boolean {
        if (BotAccessibilityService.instance != null) return true
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return enabled.contains("$packageName/")
    }

    private fun startCapture() {
        if (!Settings.canDrawOverlays(this) || !accessibilityOn()) { onResume(); return }
        if (OverlayService.running) { moveTaskToBack(true); return }
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        @Suppress("DEPRECATION")
        startActivityForResult(mpm.createScreenCaptureIntent(), REQ_CAPTURE)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_CAPTURE && resultCode == RESULT_OK && data != null) {
            val i = Intent(this, OverlayService::class.java).putExtra("code", resultCode).putExtra("data", data)
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
            moveTaskToBack(true)
        }
    }
}
