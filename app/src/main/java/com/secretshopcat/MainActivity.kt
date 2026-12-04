package com.secretshopcat

import android.Manifest
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.view.Window
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

private const val REQ_CAPTURE = 42
private const val BG = 0xFF0A1328.toInt()
private const val PANEL = 0xFF111F3D.toInt()
private const val EDGE = 0xFF1E3A6B.toInt()
private const val ACCENT = 0xFF3B82F6.toInt()
private const val TEXT = 0xFFDBE7FF.toInt()
private const val MUTED = 0xFF7F93B8.toInt()
private const val GOLD = 0xFFFFD666.toInt()
private const val OK = 0xFF7EE2A8.toInt()
private const val BAD = 0xFFFF8DA1.toInt()

private const val DISCORD_URL = "https://discord.gg/EpUtBnFBbg"
private const val YOUTUBE_URL = "https://www.youtube.com/@baloneybalobal"

/** false: the discord popup shows once, right after the first language pick. true: on every app open. */
private const val DISCORD_POPUP_EVERY_LAUNCH = false

class MainActivity : Activity() {
    private lateinit var overlayState: TextView
    private lateinit var accState: TextView
    private lateinit var startBtn: TextView
    // the project's own Settings class (android.provider.Settings is imported above under the same name)
    private val prefs by lazy { com.secretshopcat.Settings(this) }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun box(color: Int, r: Int = 4) = GradientDrawable().apply { setColor(color); cornerRadius = dp(r).toFloat() }

    private fun text(t: String, size: Float, color: Int = TEXT, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = size; setTextColor(color)
        typeface = if (bold) Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) else Typeface.MONOSPACE
    }

    private fun button(t: String, color: Int, onTap: () -> Unit) = text(t, 14f, Color.WHITE, true).apply {
        gravity = Gravity.CENTER; setPadding(dp(12), dp(12), dp(12), dp(12)); background = box(color, 4)
        setOnClickListener { onTap() }
    }

    private fun openLink(url: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) {}
    }

    private fun linkText(label: String, shown: String, url: String) = text("$label  $shown", 13f, ACCENT, true).apply {
        paintFlags = paintFlags or Paint.UNDERLINE_TEXT_FLAG
        gravity = Gravity.CENTER
        setPadding(dp(8), dp(10), dp(8), dp(10))
        setOnClickListener { openLink(url) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = BG
        window.navigationBarColor = BG
        Lang.code = prefs.lang ?: "en"
        buildUi()
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)

        if (prefs.lang == null) showLanguageDialog(first = true)
        else if (DISCORD_POPUP_EVERY_LAUNCH) showDiscordPopup()
    }

    private fun buildUi() {
        // narrow phones get smaller side padding so nothing gets squeezed
        val side = if (resources.configuration.screenWidthDp < 360) dp(14) else dp(20)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(side, dp(28), side, dp(28))
        }
        col.addView(ImageView(this).apply {
            setImageDrawable(android.graphics.drawable.BitmapDrawable(resources, android.graphics.BitmapFactory.decodeResource(resources, R.drawable.cat_a)).apply { isFilterBitmap = false })
        }, LinearLayout.LayoutParams(dp(80), dp(80)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        col.addView(text("itu's bot", 24f, TEXT, true).apply { gravity = Gravity.CENTER })
        col.addView(text(tr("app_sub"), 12f, MUTED).apply { gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(18)) })

        fun card(title: String, body: String, state: TextView?, btn: TextView?) {
            val c = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = box(PANEL).apply { setStroke(dp(2), EDGE) }
                setPadding(dp(14), dp(12), dp(14), dp(14))
            }
            c.addView(text(title, 15f, TEXT, true))
            c.addView(text(body, 12f, MUTED).apply { setPadding(0, dp(2), 0, dp(6)) })
            state?.let { c.addView(it) }
            btn?.let { c.addView(it, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }) }
            col.addView(c, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        }

        overlayState = text("", 12f, MUTED)
        accState = text("", 12f, MUTED)
        startBtn = button(tr("c3_btn"), ACCENT) { startCapture() }

        card(tr("c1_title"), tr("c1_body"), overlayState,
            button(tr("c1_btn"), EDGE) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            })
        card(tr("c2_title"), tr("c2_body"), accState,
            button(tr("c2_btn"), EDGE) { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
        card(tr("c3_title"), tr("c3_body"), null, startBtn)

        col.addView(linkText(tr("link_discord"), "discord.gg/EpUtBnFBbg", DISCORD_URL), LinearLayout.LayoutParams(-1, -2))
        col.addView(linkText(tr("link_youtube"), "youtube.com/@baloneybalobal", YOUTUBE_URL), LinearLayout.LayoutParams(-1, -2))
        col.addView(text(tr("discord_note"), 12f, GOLD, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(6), dp(4), dp(14))
        }, LinearLayout.LayoutParams(-1, -2))

        col.addView(button(tr("lang_label") + ": " + Lang.nameOf(Lang.code), EDGE) { showLanguageDialog(first = false) },
            LinearLayout.LayoutParams(-1, -2))

        setContentView(ScrollView(this).apply { setBackgroundColor(BG); addView(col) })
        refreshStates()
    }

    // ---------------------------------------------------------------- popups

    private fun popup(cancelable: Boolean, build: (LinearLayout, Dialog) -> Unit): Dialog {
        val d = Dialog(this)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        d.setCancelable(cancelable)
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = box(BG).apply { setStroke(dp(2), ACCENT) }
            setPadding(dp(18), dp(18), dp(18), dp(18))
        }
        build(body, d)
        d.setContentView(body)
        d.window?.setBackgroundDrawableResource(android.R.color.transparent)
        d.show()
        d.window?.setLayout((resources.displayMetrics.widthPixels * 0.88).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
        return d
    }

    private fun showLanguageDialog(first: Boolean) {
        popup(cancelable = !first) { body, d ->
            body.addView(text(tr("lang_title"), 16f, GOLD, true).apply { gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(12)) })
            for ((code, name) in Lang.options) {
                body.addView(button(name, if (code == Lang.code) ACCENT else EDGE) {
                    prefs.lang = code
                    Lang.code = code
                    d.dismiss()
                    buildUi()
                    if (first) showDiscordPopup()
                }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
            }
        }
    }

    private fun showDiscordPopup() {
        popup(cancelable = true) { body, d ->
            body.addView(text(tr("pop_title"), 18f, GOLD, true).apply { gravity = Gravity.CENTER })
            body.addView(text(DISCORD_URL, 14f, ACCENT, true).apply {
                paintFlags = paintFlags or Paint.UNDERLINE_TEXT_FLAG
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(14), dp(8), dp(14))
                setOnClickListener { openLink(DISCORD_URL) }
            }, LinearLayout.LayoutParams(-1, -2))
            body.addView(button(tr("pop_later"), EDGE) { d.dismiss() }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        }
    }

    // ---------------------------------------------------------------- state + capture

    override fun onResume() {
        super.onResume()
        refreshStates()
    }

    private fun refreshStates() {
        if (!::overlayState.isInitialized) return
        val overlay = Settings.canDrawOverlays(this)
        overlayState.text = tr(if (overlay) "allowed" else "not_allowed")
        overlayState.setTextColor(if (overlay) OK else BAD)
        val acc = accessibilityOn()
        accState.text = tr(if (acc) "acc_on" else "acc_off")
        accState.setTextColor(if (acc) OK else BAD)
        startBtn.alpha = if (overlay && acc) 1f else 0.5f
    }

    private fun accessibilityOn(): Boolean {
        if (BotAccessibilityService.instance != null) return true
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return enabled.contains("$packageName/")
    }

    private fun startCapture() {
        if (!Settings.canDrawOverlays(this) || !accessibilityOn()) { refreshStates(); return }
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
