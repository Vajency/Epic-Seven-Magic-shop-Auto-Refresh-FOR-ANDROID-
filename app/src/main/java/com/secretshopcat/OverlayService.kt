package com.secretshopcat

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.widget.CheckBox
import android.util.TypedValue
import android.widget.EditText
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.opencv.android.OpenCVLoader
import org.opencv.core.MatOfByte
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val BG = 0xF00A1328.toInt()
private const val PANEL = 0xFF111F3D.toInt()
private const val ACCENT = 0xFF3B82F6.toInt()
private const val TEXT = 0xFFDBE7FF.toInt()
private const val MUTED = 0xFF7F93B8.toInt()
private const val GOLD = 0xFFFFD666.toInt()
private const val OK = 0xFF7EE2A8.toInt()
private const val BAD = 0xFFFF8DA1.toInt()

class OverlayService : Service() {
    companion object {
        @Volatile var running = false
    }

    private lateinit var wm: WindowManager
    private lateinit var settings: Settings
    private val ui = Handler(Looper.getMainLooper())

    private var projection: MediaProjection? = null
    private var capturer: Capturer? = null
    private var models: Map<Item, Mat> = emptyMap()
    private var screens: Map<String, Mat> = emptyMap()

    private var botThread: Thread? = null
    @Volatile private var stopFlag = false
    @Volatile private var activeBot: Bot? = null
    @Volatile private var working = false

    // views
    private lateinit var root: LinearLayout
    private var typing = false
    private lateinit var bubble: ImageView
    private lateinit var rootParams: WindowManager.LayoutParams
    private lateinit var bubbleParams: WindowManager.LayoutParams
    private lateinit var cat: ImageView
    private lateinit var status: TextView
    private lateinit var stats: TextView
    private lateinit var settingsBox: LinearLayout
    private lateinit var startBtn: TextView
    private lateinit var lookBtn: TextView
    private lateinit var stonesInput: EditText
    private lateinit var stonesNote: TextView
    private lateinit var goalBookInput: EditText
    private lateinit var goalMedalInput: EditText
    private var typingView: EditText? = null

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (running) return START_NOT_STICKY
        val code = intent?.getIntExtra("code", 0) ?: 0
        @Suppress("DEPRECATION")
        val data = intent?.getParcelableExtra<Intent>("data")
        if (data == null) { stopSelf(); return START_NOT_STICKY }

        if (android.os.Build.VERSION.SDK_INT >= 29) {
            startForeground(1, notification(), android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(1, notification())
        }
        if (!OpenCVLoader.initLocal()) { stopSelf(); return START_NOT_STICKY }

        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        settings = Settings(this)
        Lang.code = settings.lang ?: "en"

        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val mp = mpm.getMediaProjection(code, data)
        mp.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { ui.post { setStatus(tr("st_capture_ended"), BAD); shutdown() } }
        }, ui)
        projection = mp
        capturer = Capturer(this, mp, settings)

        try { loadModels() } catch (e: Exception) { stopSelf(); return START_NOT_STICKY }
        buildUi()
        running = true
        setStatus(tr("st_open_shop"), MUTED)
        return START_NOT_STICKY
    }

    // ---------------------------------------------------------------- setup

    private fun notification(): Notification {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("cat", "itu's bot", NotificationManager.IMPORTANCE_LOW))
        return Notification.Builder(this, "cat")
            .setContentTitle(tr("notif_title"))
            .setContentText(tr("notif_text"))
            .setSmallIcon(R.drawable.cat)
            .build()
    }

    private fun readModel(name: String): Mat {
        val bytes = assets.open("modelos/$name").use { it.readBytes() }
        val m = MatOfByte(*bytes)
        val img = Imgcodecs.imdecode(m, Imgcodecs.IMREAD_COLOR)
        m.release()
        return img
    }

    private fun loadModels() {
        models = ITEMS.associateWith { readModel(it.file) }
        val s = HashMap<String, Mat>()
        s["shop"] = readModel("loja_renovar.png")
        s["top"] = readModel("moeda_topo.png")
        s["confirm"] = readModel("dialogo_confirmar.png")
        s["buy"] = readModel("dialogo_comprar.png")
        for (item in ITEMS) if (item.priceThreshold != null) {
            s["price_${item.key}"] = readModel("preco_${if (item.key == "bookmark") "marca" else "medalha"}.png")
            s["dialog_price_${item.key}"] = readModel("janela_preco_${if (item.key == "bookmark") "marca" else "medalha"}.png")
        }
        screens = s
    }

    // ---------------------------------------------------------------- UI

    private fun pill(color: Int, radius: Int = 3): GradientDrawable =
        GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }

    private fun label(text: String, size: Float = 12f, color: Int = TEXT, bold: Boolean = false) =
        TextView(this).apply {
            this.text = text; setTextSize(TypedValue.COMPLEX_UNIT_DIP, size); setTextColor(color)
            typeface = if (bold) Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) else Typeface.MONOSPACE
        }

    private fun smallBtn(text: String, onTap: () -> Unit) = label(text, 16f, TEXT, true).apply {
        setPadding(dp(8), dp(2), dp(8), dp(2)); gravity = Gravity.CENTER
        setOnClickListener { onTap() }
    }

    private fun tabBtn(text: String, onTap: () -> Unit) = label(text, 11f, TEXT, true).apply {
        gravity = Gravity.CENTER
        setPadding(dp(2), dp(7), dp(2), dp(7))
        background = pill(PANEL)
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
        setOnClickListener { onTap() }
    }

    private fun bigBtn(text: String, color: Int, onTap: () -> Unit) = label(text, 13f, Color.WHITE, true).apply {
        gravity = Gravity.CENTER
        setPadding(dp(8), dp(9), dp(8), dp(9))
        background = pill(color)
        setOnClickListener { onTap() }
    }

    private fun check(text: String, checked: Boolean, onChange: (Boolean) -> Unit) = CheckBox(this).apply {
        this.text = text; setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f); setTextColor(TEXT)
        buttonTintList = ColorStateList.valueOf(ACCENT)
        isChecked = checked
        setOnCheckedChangeListener { _, v -> onChange(v) }
    }

    private fun layoutParams(): WindowManager.LayoutParams = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        PixelFormat.TRANSLUCENT,
    ).apply { gravity = Gravity.TOP or Gravity.START; x = dp(8); y = dp(8) }

    /** Lets a view drag the window; a short press without movement counts as a tap. */
    private fun makeDraggable(handle: View, params: WindowManager.LayoutParams, target: View, onTap: (() -> Unit)? = null, onMoved: (() -> Unit)? = null) {
        var sx = 0f; var sy = 0f; var px = 0; var py = 0; var moved = false
        handle.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; px = params.x; py = params.y; moved = false; true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - sx).toInt(); val dy = (e.rawY - sy).toInt()
                    if (Math.abs(dx) > dp(4) || Math.abs(dy) > dp(4)) moved = true
                    if (moved) { params.x = px + dx; params.y = py + dy; wm.updateViewLayout(target, params) }
                    true
                }
                MotionEvent.ACTION_UP -> { if (!moved) onTap?.invoke() else onMoved?.invoke(); true }
                else -> false
            }
        }
    }

    private fun buildUi() {
        // --- floating cat bubble (shown when minimised)
        bubble = ImageView(this).apply {
            setImageDrawable(catA)
            background = pill(BG, 3).apply { setStroke(dp(2), ACCENT) }
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        bubbleParams = layoutParams()
        makeDraggable(bubble, bubbleParams, bubble) { showPanel(true) }

        // --- panel
        root = Panel(this).apply {
            orientation = LinearLayout.VERTICAL
            background = pill(BG, 3).apply { setStroke(dp(2), ACCENT) }
            setPadding(dp(10), dp(8), dp(10), dp(10))
        }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        cat = ImageView(this).apply { setImageDrawable(catA) }
        header.addView(cat, LinearLayout.LayoutParams(dp(32), dp(32)))
        header.addView(label("  itu's bot", 14f, TEXT, true), LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(header)
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tabs.addView(tabBtn(tr("opts")) { settingsBox.visibility = if (settingsBox.visibility == View.GONE) View.VISIBLE else View.GONE },
            LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) })
        tabs.addView(tabBtn(tr("hide")) { showPanel(false) },
            LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) })
        tabs.addView(tabBtn(tr("quit")) { if (working) stopFlag = true; shutdown() }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(tabs, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        rootParams = layoutParams()
        if (settings.panelX >= 0 && settings.panelY >= 0) {
            val dm = resources.displayMetrics
            rootParams.x = settings.panelX.coerceIn(0, maxOf(0, dm.widthPixels - dp(120)))
            rootParams.y = settings.panelY.coerceIn(0, maxOf(0, dm.heightPixels - dp(120)))
        }
        makeDraggable(header, rootParams, root, null) { settings.panelX = rootParams.x; settings.panelY = rootParams.y }

        status = label("", 12f, MUTED).apply { setPadding(0, dp(6), 0, dp(2)); maxLines = 4 }
        stats = label("", 12f, GOLD)
        root.addView(status)
        root.addView(stats)

        settingsBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = pill(PANEL)
            setPadding(dp(8), dp(6), dp(8), dp(6))
            visibility = View.GONE
        }
        for (item in ITEMS) settingsBox.addView(check(item.label, settings.itemOn(item)) { settings.setItem(item, it) })
        settingsBox.addView(label(tr("skystones"), 12f), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        stonesInput = EditText(this).apply {
            setText(settings.stones.toString())
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
            setTextColor(GOLD)
            setHintTextColor(MUTED)
            hint = "300"
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            inputType = InputType.TYPE_CLASS_NUMBER
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            gravity = Gravity.CENTER
            filters = arrayOf(InputFilter.LengthFilter(6))
            background = pill(0xFF08101F.toInt()).apply { setStroke(dp(1), ACCENT) }
            setPadding(dp(8), dp(6), dp(8), dp(6))
            setSelectAllOnFocus(true)
            setOnTouchListener { _, e -> if (e.action == MotionEvent.ACTION_DOWN && !typing) enableTyping(true); false }
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_DONE) { finishTyping(); true } else false
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { showStonesNote() }
            })
        }
        settingsBox.addView(stonesInput, LinearLayout.LayoutParams(-1, -2))
        stonesNote = label("", 11f, MUTED).apply { gravity = Gravity.END }
        settingsBox.addView(stonesNote)
        settingsBox.addView(label(tr("goal_title"), 12f), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        goalBookInput = goalField(settings.goalBookmark)
        goalMedalInput = goalField(settings.goalMedal)
        val goalRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((input, name) in listOf(goalBookInput to tr("stat_bookmarks"), goalMedalInput to tr("stat_medals"))) {
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(label(name, 11f, MUTED))
            col.addView(input, LinearLayout.LayoutParams(-1, -2))
            goalRow.addView(col, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
        }
        settingsBox.addView(goalRow, LinearLayout.LayoutParams(-1, -2))
        settingsBox.addView(label(tr("goal_note"), 11f, MUTED))
        settingsBox.addView(check(tr("opt_auto"), settings.auto) { settings.auto = it })
        settingsBox.addView(check(tr("opt_stretch"), settings.stretch) { settings.stretch = it })
        settingsBox.addView(check(tr("opt_slow"), settings.slow) { settings.slow = it })
        root.addView(settingsBox, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        showStonesNote()

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        startBtn = bigBtn(tr("start"), ACCENT) { toggleRun() }
        lookBtn = bigBtn(tr("look"), 0xFF1E3A6B.toInt()) { look() }
        row.addView(startBtn, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
        row.addView(lookBtn, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        val longSide = maxOf(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels)
        rootParams.width = (longSide * 0.34).toInt().coerceIn(dp(200), dp(250)).coerceAtMost((longSide * 0.6).toInt())
        wm.addView(root, rootParams)
        startBob(false)
    }

    /** Small number box for an optional goal (empty = no goal). */
    private fun goalField(value: Int) = EditText(this).apply {
        if (value > 0) setText(value.toString())
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
        setTextColor(GOLD)
        setHintTextColor(MUTED)
        hint = "-"
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        inputType = InputType.TYPE_CLASS_NUMBER
        imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        gravity = Gravity.CENTER
        filters = arrayOf(InputFilter.LengthFilter(6))
        background = pill(0xFF08101F.toInt()).apply { setStroke(dp(1), ACCENT) }
        setPadding(dp(6), dp(5), dp(6), dp(5))
        setSelectAllOnFocus(true)
        val me = this
        setOnTouchListener { _, e -> if (e.action == MotionEvent.ACTION_DOWN && !typing) enableTyping(true, me); false }
        setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) { finishTyping(); true } else false
        }
    }

    private fun saveGoals() {
        settings.goalBookmark = goalBookInput.text.toString().toIntOrNull() ?: 0
        settings.goalMedal = goalMedalInput.text.toString().toIntOrNull() ?: 0
    }

    /** The panel normally never takes focus (so the game keeps it). While typing, it does, so the keyboard can open. */
    private fun enableTyping(on: Boolean, field: EditText? = null) {
        if (root.parent == null || typing == on) return
        typing = on
        if (on) typingView = field ?: stonesInput
        val view = typingView ?: stonesInput
        val flags = rootParams.flags
        rootParams.flags = if (on) flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        else flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        wm.updateViewLayout(root, rootParams)
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        if (on) {
            ui.postDelayed({
                if (typing) { view.requestFocus(); imm.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT) }
            }, 150)
        } else {
            view.clearFocus()
            imm.hideSoftInputFromWindow(view.windowToken, 0)
        }
    }

    /** Saves the typed number (if it is a valid one) and gives focus back to the game. */
    private fun finishTyping() {
        val typed = stonesInput.text.toString().toIntOrNull()
        if (typed != null && typed >= REFRESH_COST) settings.stones = typed
        stonesInput.setText(settings.stones.toString())
        saveGoals()
        enableTyping(false)
        showStonesNote()
    }

    private fun showStonesNote() {
        val typed = stonesInput.text.toString().toIntOrNull()
        stonesNote.text = if (typed == null || typed < REFRESH_COST) tr("need_min", "n" to REFRESH_COST) else tr("refreshes_note", "n" to (typed / REFRESH_COST))
    }

    private inner class Panel(context: Context) : LinearLayout(context) {
        override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
            super.onWindowFocusChanged(hasWindowFocus)
            if (!hasWindowFocus && typing) finishTyping()
        }

        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (typing && event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP) finishTyping()
                return true
            }
            return super.dispatchKeyEvent(event)
        }
    }

    private fun showPanel(show: Boolean) {
        if (show) {
            if (bubble.parent != null) wm.removeView(bubble)
            if (root.parent == null) wm.addView(root, rootParams)
        } else {
            if (root.parent != null) wm.removeView(root)
            if (bubble.parent == null) wm.addView(bubble, bubbleParams.apply { width = dp(44); height = dp(44) })
        }
    }

    private fun pixel(id: Int) = android.graphics.drawable.BitmapDrawable(
        resources, android.graphics.BitmapFactory.decodeResource(resources, id),
    ).apply { isFilterBitmap = false }

    private val catA by lazy { pixel(R.drawable.cat_a) }
    private val catB by lazy { pixel(R.drawable.cat_b) }
    private var fastCat = false
    private var blink = false
    private val frameTick = object : Runnable {
        override fun run() {
            blink = !blink
            cat.setImageDrawable(if (blink) catB else catA)
            ui.postDelayed(this, if (fastCat) 250L else if (blink) 180L else 1800L)
        }
    }

    private fun startBob(fast: Boolean) {
        fastCat = fast
        ui.removeCallbacks(frameTick)
        blink = false
        cat.setImageDrawable(catA)
        ui.postDelayed(frameTick, 600L)
    }

    private fun setStatus(text: String, color: Int = TEXT) { status.text = text; status.setTextColor(color) }

    private fun setRunningUi(on: Boolean) {
        startBtn.text = tr(if (on) "stop" else "start")
        startBtn.background = pill(if (on) 0xFFE0566F.toInt() else ACCENT)
        startBob(on)
        if (on) settingsBox.visibility = View.GONE
    }

    private fun refreshStats() {
        val bot = activeBot ?: return
        val books = bot.bought(ITEMS[0]) * ITEMS[0].quantity
        val medals = bot.bought(ITEMS[1]) * ITEMS[1].quantity
        stats.text = tr("stat_refreshes") + " " + bot.refreshes + "\n" + tr("stat_bookmarks") + " " + books + "   " + tr("stat_medals") + " " + medals
    }

    // ---------------------------------------------------------------- bot control

    private val rnd = java.util.Random()
    private fun jit(range: Int) = rnd.nextInt(range * 2 + 1) - range

    private fun io() = object : GameIO {
        val cap = capturer!!
        override fun capture(): Mat {
            if (stopFlag) throw UserStop()
            return cap.capture()
        }
        override fun click(x: Int, y: Int) {
            val acc = BotAccessibilityService.instance ?: throw Stop(tr("st_acc_off"))
            if (stopFlag) throw UserStop()
            val p = cap.toScreen(x + jit(6), y + jit(6))
            acc.tap(p[0], p[1])
        }
        override fun drag(x: Int, y1: Int, y2: Int, slowness: Int) {
            val acc = BotAccessibilityService.instance ?: throw Stop(tr("st_acc_off"))
            if (stopFlag) throw UserStop()
            val a = cap.toScreen(x + jit(30), y1 + jit(15)); val b = cap.toScreen(x, y2 + jit(15))
            val level = slowness + if (settings.slow) 1 else 0
            acc.drag(a[0], a[1], b[1], 140L * (1 + 2 * level))
        }
        override fun wait(seconds: Double) {
            val scaled = if (settings.slow) seconds * 1.6 else seconds
            val end = System.nanoTime() + (scaled * 1e9).toLong()
            while (true) {
                if (stopFlag) throw UserStop()
                val left = end - System.nanoTime()
                if (left <= 0) return
                Thread.sleep(minOf(left / 1_000_000, 20L).coerceAtLeast(1L))
            }
        }
    }

    private fun toggleRun() {
        if (working) { stopFlag = true; setStatus(tr("st_stopping"), MUTED); return }
        if (BotAccessibilityService.instance == null) {
            setStatus(tr("st_acc_first"), BAD); return
        }
        if (capturer?.isPortrait() == true) { setStatus(tr("st_rotate"), BAD); return }
        val items = ITEMS.filter { settings.itemOn(it) }
        if (items.isEmpty()) { setStatus(tr("st_tick_item"), BAD); return }
        val typed = stonesInput.text.toString().toIntOrNull()
        if (typed == null || typed < REFRESH_COST) {
            settingsBox.visibility = View.VISIBLE
            setStatus(tr("st_type_stones", "n" to REFRESH_COST), BAD); return
        }
        settings.stones = typed
        saveGoals()
        if (typing) finishTyping()
        startRun(items)
    }

    private fun startRun(items: List<Item>) {
        working = true; stopFlag = false
        setRunningUi(true)
        setStatus(tr("st_starting"), TEXT)
        val goals = HashMap<Item, Int>()
        if (settings.goalBookmark > 0) goals[ITEMS[0]] = settings.goalBookmark
        if (settings.goalMedal > 0) goals[ITEMS[1]] = settings.goalMedal
        val limits = Limits(stones = settings.stones, units = goals)
        val io = io()
        botThread = Thread {
            val bot = Bot(io, models, screens, items) { msg -> ui.post { setStatus(msg, TEXT) } }
            activeBot = bot
            val ticker = object : Runnable { override fun run() { refreshStats(); if (working) ui.postDelayed(this, 500) } }
            ui.post(ticker)
            var message: String
            var color = OK
            try {
                io.wait(1.0)
                fitScreen()
                bot.run(limits)
                message = tr("st_done") + "\n" + bot.summary()
            } catch (e: UserStop) {
                message = tr("st_stopped") + "\n" + bot.summary(); color = MUTED
            } catch (e: Stop) {
                saveShot("stopped")
                message = (e.message ?: tr("st_stopped")) + "\n" + bot.summary(); color = BAD
            } catch (e: Exception) {
                saveShot("error")
                message = tr("st_broke", "err" to (e.javaClass.simpleName + " " + (e.message ?: ""))) + "\n" + bot.summary(); color = BAD
            }
            try {
                settings.addLifetime(bot.refreshes, bot.bought(ITEMS[0]) * ITEMS[0].quantity,
                    bot.bought(ITEMS[1]) * ITEMS[1].quantity, bot.goldSpent())
            } catch (_: Exception) {}
            if (color != MUTED) notifyDone(message)
            working = false
            ui.post { setRunningUi(false); refreshStats(); setStatus(message, color); showPanel(true) }
        }.also { it.isDaemon = true; it.start() }
    }

    /** Dry run: checks what the bot sees, taps nothing, saves an annotated picture. */
    private fun look() {
        if (working) return
        Thread {
            try {
                fitScreen()
                val frame = capturer!!.capture()
                val bot = Bot(io(), models, screens, ITEMS.filter { settings.itemOn(it) }) {}
                val (text, marks) = bot.look(frame)
                val shot = frame.clone()
                for (m in marks) Imgproc.circle(shot, Point(m[0].toDouble(), m[1].toDouble()), 18, Scalar(0.0, 0.0, 255.0), 3)
                val path = saveMat(shot, "look")
                ui.post { setStatus(text + (path?.let { "\n" + tr("st_saved", "path" to it) } ?: ""), TEXT) }
            } catch (e: Stop) {
                ui.post { setStatus(e.message ?: tr("st_cantlook"), BAD) }
            } catch (e: Exception) {
                ui.post { setStatus(tr("st_error", "msg" to (e.message ?: "")), BAD) }
            }
        }.also { it.isDaemon = true; it.start() }
    }

    /** Auto fit: let the capturer work out how the game sits on this screen. Never blocks a run if it fails. */
    private fun fitScreen() {
        if (!settings.auto) return
        try { capturer?.autoFit(screens.getValue("shop")) } catch (_: Exception) {}
    }

    /** A notification (with the default sound) when a run ends on its own. */
    private fun notifyDone(text: String) {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(NotificationChannel("done", "itu's bot finished", NotificationManager.IMPORTANCE_DEFAULT))
            val n = Notification.Builder(this, "done")
                .setContentTitle(tr("notif_done_title"))
                .setContentText(text.lineSequence().firstOrNull() ?: "")
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setSmallIcon(R.drawable.cat)
                .setAutoCancel(true)
                .build()
            nm.notify(2, n)
        } catch (_: Exception) {}
    }

    private fun saveShot(name: String) {
        try { capturer?.let { saveMat(it.capture(), name) } } catch (_: Exception) {}
    }

    private fun saveMat(mat: Mat, name: String): String? {
        return try {
            val dir = File(getExternalFilesDir(null), "captures").apply { mkdirs() }
            val f = File(dir, "${name}_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.png")
            if (Imgcodecs.imwrite(f.absolutePath, mat)) f.absolutePath else null
        } catch (_: Exception) { null }
    }

    private fun shutdown() {
        stopFlag = true
        running = false
        ui.removeCallbacks(frameTick)
        try { if (root.parent != null) wm.removeView(root) } catch (_: Exception) {}
        try { if (bubble.parent != null) wm.removeView(bubble) } catch (_: Exception) {}
        capturer?.release()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopFlag = true
        running = false
        super.onDestroy()
    }
}
