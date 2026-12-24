package com.secretshopcat

import android.Manifest
import android.app.Activity
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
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
import android.text.Editable
import android.text.TextWatcher
import android.text.InputType
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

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
private const val WEBSITE_URL = "https://vajency.github.io"
private const val TWITCH_URL = "https://www.twitch.tv/vajenc"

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

    /** cute tappable box for a link: tinted fill, colored border, little color chip, small label + the address. */
    private fun linkBox(label: String, shown: String, url: String, fill: Int, line: Int, hi: Int) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = box(fill, 10).apply { setStroke(dp(2), line) }
        setPadding(dp(14), dp(12), dp(14), dp(12))
        addView(android.view.View(context).apply { background = box(line, 3) }, LinearLayout.LayoutParams(dp(10), dp(36)).apply { rightMargin = dp(12) })
        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        col.addView(text(label, 11f, MUTED))
        col.addView(text(shown, 14f, hi, true))
        addView(col, LinearLayout.LayoutParams(0, -2, 1f))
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

        // totals over every run
        val life = tr("stat_refreshes") + " " + prefs.lifeRefreshes + "   " + tr("stat_bookmarks") + " " + prefs.lifeBookmarks +
            "   " + tr("stat_medals") + " " + prefs.lifeMedals + "\n" + tr("sum_gold", "n" to "%,d".format(prefs.lifeGold))
        card(tr("life_title"), life, null, button(tr("life_reset"), EDGE) { prefs.resetLifetime(); buildUi() })

        col.addView(linkBox(tr("link_discord"), "discord.gg/EpUtBnFBbg", DISCORD_URL, 0xFF1B2250.toInt(), 0xFF5865F2.toInt(), 0xFFB4BCFF.toInt()),
            LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        col.addView(linkBox(tr("link_youtube"), "youtube.com/@baloneybalobal", YOUTUBE_URL, 0xFF3A1420.toInt(), 0xFFFF4D5E.toInt(), 0xFFFFB3BC.toInt()),
            LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        col.addView(linkBox("website", "vajency.github.io", WEBSITE_URL, 0xFF12323A.toInt(), 0xFF2FB8A8.toInt(), 0xFF9FF3E8.toInt()),
            LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        col.addView(linkBox("twitch", "twitch.tv/vajenc", TWITCH_URL, 0xFF2A1A4A.toInt(), 0xFF9146FF.toInt(), 0xFFD9C2FF.toInt()),
            LinearLayout.LayoutParams(-1, -2))
        col.addView(text(tr("discord_note"), 12f, GOLD, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(12), dp(4), dp(16))
        }, LinearLayout.LayoutParams(-1, -2))

        col.addView(button(tr("lang_label") + ": " + Lang.nameOf(Lang.code), EDGE) { showLanguageDialog(first = false) },
            LinearLayout.LayoutParams(-1, -2))
        col.addView(button(tr("dbg_btn"), EDGE) { copyDebugInfo() },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })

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
            body.addView(text(tr("lang_title"), 16f, GOLD, true).apply { gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(10)) })

            val search = EditText(this).apply {
                hint = tr("lang_search"); setHintTextColor(MUTED); setTextColor(TEXT)
                typeface = Typeface.MONOSPACE; textSize = 14f
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                setSingleLine(true)
                background = box(PANEL, 4).apply { setStroke(dp(2), EDGE) }
                setPadding(dp(12), dp(10), dp(12), dp(10))
            }
            body.addView(search, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })

            val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val scroll = ScrollView(this).apply { addView(list) }
            // fixed height so the popup never grows into a long page, the list scrolls inside it
            body.addView(scroll, LinearLayout.LayoutParams(-1, (resources.displayMetrics.heightPixels * 0.42).toInt()))

            fun fill(query: String) {
                list.removeAllViews()
                val q = query.trim().lowercase()
                val shown = Lang.options.filter { (code, name) ->
                    q.isEmpty() || name.lowercase().contains(q) || code.contains(q) || (Lang.tags[code] ?: "").contains(q)
                }
                if (shown.isEmpty()) list.addView(text(tr("lang_none"), 13f, MUTED).apply { gravity = Gravity.CENTER; setPadding(0, dp(16), 0, dp(16)) })
                for ((code, name) in shown) {
                    list.addView(button(name, if (code == Lang.code) ACCENT else EDGE) {
                        prefs.lang = code
                        Lang.code = code
                        d.dismiss()
                        buildUi()
                        if (first) showDiscordPopup()
                    }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
                }
            }
            fill("")
            search.addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(e: Editable?) { fill(e?.toString() ?: "") }
                override fun beforeTextChanged(t: CharSequence?, st: Int, c: Int, a: Int) {}
                override fun onTextChanged(t: CharSequence?, st: Int, b: Int, c: Int) {}
            })
        }.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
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

    /** Puts a short summary of the phone and the settings on the clipboard, for support. */
    private fun copyDebugInfo() {
        val version = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (_: Exception) { "?" }
        val dm = resources.displayMetrics
        val info = "itu's bot $version\n" +
            "android ${Build.VERSION.RELEASE} (api ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}\n" +
            "screen ${dm.widthPixels}x${dm.heightPixels}, density ${dm.densityDpi}\n" +
            "language ${Lang.code}, auto fit ${prefs.auto}, fills screen ${prefs.stretch}, slow ${prefs.slow}\n" +
            "overlay ${Settings.canDrawOverlays(this)}, accessibility ${accessibilityOn()}"
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("itu's bot", info))
        Toast.makeText(this, tr("dbg_copied"), Toast.LENGTH_SHORT).show()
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
