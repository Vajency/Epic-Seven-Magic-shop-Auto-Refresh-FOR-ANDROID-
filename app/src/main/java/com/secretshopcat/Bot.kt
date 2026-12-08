package com.secretshopcat

import org.opencv.core.Mat

/** What the bot needs from the phone. All points are in game-frame (1769x995) coordinates. */
interface GameIO {
    fun capture(): Mat
    fun click(x: Int, y: Int)
    fun drag(x: Int, y1: Int, y2: Int, slowness: Int = 0)
    fun wait(seconds: Double)
}

private fun now() = System.nanoTime() / 1e9

class Bot(
    private val io: GameIO,
    private val models: Map<Item, Mat>,
    private val screens: Map<String, Mat>,
    private val items: List<Item>,
    private val log: (String) -> Unit,
) {
    var limits = Limits()
    @Volatile var refreshes = 0
    val purchases = HashMap<Item, Int>()
    var end: Any? = null           // "stones", "gold" or the Item whose goal was reached
    private var freeGreen = 0.0
    private var newList = false
    private var started = false
    private var unseen: MutableList<Item> = ArrayList()
    private val listsWithoutSeeing = HashMap<Item, Int>()

    fun bought(item: Item): Int = purchases[item] ?: 0

    fun goldSpent(): Int = items.sumOf { it.price * bought(it) }

    // ---------- what is on screen ----------

    private fun findItem(frame: Mat, item: Item): Int? {
        Vision.findItem(frame, models.getValue(item), item.threshold)?.let { return it.y }
        val pt = item.priceThreshold ?: return null
        return Vision.findByPrice(frame, screens.getValue("top"), screens.getValue("price_${item.key}"), pt)
    }

    private fun dialogShows(frame: Mat, item: Item): Boolean {
        if (Vision.bestMatch(frame, DIALOG_ICON_REGION, models.getValue(item), SCALES).score >= item.threshold) return true
        if (item.priceThreshold == null) return false
        return Vision.bestMatch(frame, DIALOG_PRICE_REGION, screens.getValue("dialog_price_${item.key}")).score >= DIALOG_PRICE_THRESHOLD
    }

    private fun inShop(frame: Mat): Boolean {
        val m = Vision.bestMatch(frame, SHOP_REGION, screens.getValue("shop"))
        return m.score >= SHOP_THRESHOLD && Vision.greenFraction(frame, REFRESH_STRIP) >= REFRESH_ACTIVE_THRESHOLD
    }

    private fun isFree(frame: Mat): Boolean =
        inShop(frame) && Vision.greenFraction(frame, REFRESH_STRIP) >= CLEAR_SCREEN_FRACTION * freeGreen

    private fun hasCoin(frame: Mat, region: IntArray) =
        Vision.bestMatch(frame, region, screens.getValue("top"), SCALES).score >= TOP_THRESHOLD

    private fun atTop(frame: Mat) = hasCoin(frame, COIN_TOP_REGION)
    private fun atEnd(frame: Mat) = hasCoin(frame, COIN_END_REGION)
    private fun newListReady(frame: Mat) = atTop(frame) && hasCoin(frame, COIN_ROW4_REGION)

    private fun buyButtonActive(frame: Mat, yIcon: Int): Boolean {
        val y = yIcon + DY_BUY
        return Vision.greenFraction(frame, intArrayOf(1475, y - 30, 1720, y + 30)) >= BUTTON_ACTIVE_THRESHOLD
    }

    /** Waits for the list to stop moving. Returns the frame and whether it reached what it should. */
    private fun stableFrame(ready: ((Mat) -> Boolean)? = null, tries: Int = 60): Pair<Mat, Boolean> {
        val pairs = if (ready != null) 1 else 2
        var previous = io.capture()
        var same = 0
        for (i in 0 until tries) {
            io.wait(0.02)
            val current = io.capture()
            same = if (Vision.listDiff(previous, current) < LIST_STILL_THRESHOLD) same + 1 else 0
            if (same >= pairs && (ready == null || ready(current))) return Pair(current, true)
            previous = current
        }
        return Pair(previous, false)
    }

    private fun firmFrame(): Mat {
        var frame = io.capture()
        val start = now()
        var stillSince = start
        while (true) {
            io.wait(0.02)
            val fresh = io.capture()
            val t = now()
            if (Vision.listDiff(frame, fresh) >= LIST_STILL_THRESHOLD) stillSince = t
            frame = fresh
            if (t - stillSince >= SECONDS_FIRM || t - start >= SECONDS_UNTIL_STOPPED) return frame
        }
    }

    /** Checks we are in the shop. Mid-run it waits (up to PAUSE_SECONDS) for the shop to come back instead of stopping. */
    private fun requireShop(frame: Mat): Mat {
        var f = frame
        if (Vision.isBlank(f)) throw Stop(tr("b_black"))
        if (!inShop(f)) {
            if (!started) throw Stop(tr("b_notopen"))
            log(tr("b_paused"))
            val begin = now()
            while (now() - begin < PAUSE_SECONDS) {
                io.wait(0.5)
                f = io.capture()
                if (!Vision.isBlank(f) && inShop(f)) break
            }
            if (!inShop(f)) throw Stop(tr("b_notopen"))
        }
        freeGreen = Vision.greenFraction(f, REFRESH_STRIP)
        return f
    }

    // ---------- limits ----------

    private fun goalReached(): Item? {
        for ((item, units) in limits.units) if (bought(item) * item.quantity >= units) return item
        return null
    }

    private fun limitReached(): Any? {
        goalReached()?.let { return it }
        val gold = limits.gold
        if (gold != null && gold - goldSpent() < items.minOf { it.price }) return "gold"
        val stones = limits.stones
        if (stones != null && (refreshes + 1) * REFRESH_COST > stones) return "stones"
        return null
    }

    // ---------- confirmation windows ----------

    private fun openDialog(point: IntArray, model: Mat, dx: Int, action: String): Pair<IntArray, Mat> {
        for (attempt in 0 until 3) {
            if (attempt > 0) log(tr("b_ignored", "action" to action))
            io.click(point[0], point[1])
            for (i in 0 until 30) {
                io.wait(0.01)
                if (Vision.bestMatch(io.capture(), DIALOG_REGION, model, SCALES).score >= OPEN_BUTTON_THRESHOLD) {
                    io.wait(BUTTON_WAIT)
                    val frame = io.capture()
                    val m = Vision.bestMatch(frame, DIALOG_REGION, model, SCALES)
                    if (m.score >= DIALOG_BUTTON_THRESHOLD) return Pair(intArrayOf(m.x + dx, m.y), frame)
                }
            }
        }
        throw Stop(tr("b_nopopup", "action" to action))
    }

    private fun confirm(button: IntArray, model: Mat, action: String) {
        io.click(button[0], button[1])
        var clicks = 1
        var neutral = 0
        val start = now()
        var last = start
        var stuck = false
        while (now() - start < SERVER_SECONDS) {
            io.wait(0.01)
            val frame = io.capture()
            if (isFree(frame)) return
            if (now() - last < SECONDS_PER_CLICK) continue
            if (Vision.bestMatch(frame, DIALOG_REGION, model, SCALES).score >= DIALOG_BUTTON_THRESHOLD) {
                if (clicks == 3) { stuck = true; break }
                clicks++
                log(tr("b_ignored", "action" to action))
                io.click(button[0], button[1])
            } else if (neutral < 2) {
                neutral++
                io.click(NEUTRAL_POINT[0], NEUTRAL_POINT[1])
            }
            last = now()
        }
        if (!stuck) throw Stop(tr("b_noresp"))
        throw Stop(tr("b_noclose", "action" to action))
    }

    private fun buy(item: Item, yIcon: Int) {
        val action = tr("act_buying", "item" to item.label)
        val (button, frame) = openDialog(intArrayOf(BUY_X, yIcon + DY_BUY), screens.getValue("buy"), DX_BUY, action)
        if (!dialogShows(frame, item)) throw Stop(tr("b_wrongitem", "item" to item.label))
        confirm(button, screens.getValue("buy"), action)
        val start = now()
        var attempt = 0
        while (now() - start < SERVER_SECONDS) {
            attempt++
            io.wait(0.02)
            val f = io.capture()
            if (isFree(f)) {
                if (!buyButtonActive(f, yIcon)) {
                    purchases[item] = bought(item) + 1
                    log(tr("b_bought", "item" to item.label, "n" to bought(item)))
                    return
                }
            } else if (attempt == 40 || attempt == 80) {
                io.click(NEUTRAL_POINT[0], NEUTRAL_POINT[1])
            }
        }
        throw Stop(tr("b_noconfirm", "item" to item.label))
    }

    // ---------- list ----------

    private fun goToTop(first: Mat): Mat {
        var frame = first
        for (i in 0 until 3) {
            if (atTop(frame)) break
            io.drag(DRAG_X, DRAG_HIGH, DRAG_LOW)
            frame = stableFrame({ atTop(it) }, LIST_TRIES).first
        }
        return frame
    }

    private fun scrollDown(): Mat {
        var after: Mat = io.capture()
        for (attempt in 0 until 3) {
            if (attempt > 0) log(tr("b_listend"))
            io.drag(DRAG_X, DRAG_LOW, DRAG_HIGH, attempt)
            val (f, arrived) = stableFrame({ atEnd(it) }, LIST_TRIES)
            after = f
            if (arrived) return f
        }
        return after
    }

    private fun sweepList(first: Mat): Mat {
        var frame = first
        val missing = ArrayList(items)
        unseen = missing
        for ((view, seconds) in listOf(SECONDS_LOOKING_TOP, SECONDS_LOOKING_END).withIndex()) {
            frame = requireShop(frame)
            frame = buyWhatShowsUp(frame, missing, seconds)
            if (end != null || missing.isEmpty() || view == 1) return frame
            frame = scrollDown()
        }
        return frame
    }

    private fun buyWhatShowsUp(first: Mat, missing: MutableList<Item>, seconds: Double): Mat {
        var frame = first
        val start = now()
        var deadline = start + seconds
        while (true) {
            for (item in ArrayList(missing)) {
                var y = findItem(frame, item)
                if (y == null || y + DY_BUY > BUTTON_Y_LIMIT) continue
                frame = firmFrame()
                y = findItem(frame, item) ?: y
                missing.remove(item)
                if (!newList && !buyButtonActive(frame, y)) continue
                val gold = limits.gold
                if (gold != null && goldSpent() + item.price > gold) { end = "gold"; return frame }
                buy(item, y)
                end = goalReached()
                if (end != null) return frame
                frame = firmFrame()
            }
            val t = now()
            if (missing.isEmpty() || t >= deadline || t - start >= SECONDS_UNTIL_STOPPED) return frame
            io.wait(0.02)
            val fresh = io.capture()
            if (Vision.listDiff(frame, fresh) >= LIST_STILL_THRESHOLD) deadline = now() + seconds
            frame = fresh
        }
    }

    private fun checkSeenItems() {
        for (item in items) {
            val n = if (item in unseen) (listsWithoutSeeing[item] ?: 0) + 1 else 0
            listsWithoutSeeing[item] = n
            val max = item.maxUnseen
            if (max != null && n >= max) throw Stop(tr("b_unseen", "n" to n, "item" to item.label))
        }
    }

    private fun refresh(first: Mat): Mat {
        val before = requireShop(first)
        val action = tr("act_refreshing")
        val (button, _) = openDialog(REFRESH_BUTTON, screens.getValue("confirm"), DX_CONFIRM, action)
        confirm(button, screens.getValue("confirm"), action)
        val start = now()
        while (now() - start < SERVER_SECONDS) {
            io.wait(0.01)
            val frame = io.capture()
            if (isFree(frame) && Vision.listSimilarity(before, frame) < LIST_OTHER_THRESHOLD) {
                refreshes++
                newList = true
                return stableFrame({ newListReady(it) }, NEW_LIST_TRIES).first
            }
        }
        throw Stop(tr("b_listsame"))
    }

    fun run(limits: Limits) {
        this.limits = limits
        var frame = stableFrame().first
        frame = requireShop(frame)
        started = true
        frame = sweepList(goToTop(frame))
        while (end == null) {
            end = limitReached()
            if (end != null) break
            checkSeenItems()
            frame = refresh(frame)
            val total = limits.refreshes
            log(if (total == null) tr("b_refresh", "n" to refreshes) else tr("b_refresh_of", "n" to refreshes, "total" to total))
            frame = sweepList(frame)
        }
    }

    fun summary(): String {
        val sb = StringBuilder(tr("sum_refreshes", "n" to refreshes, "stones" to refreshes * REFRESH_COST))
        for (item in items) sb.append("\n" + item.label + ": " + bought(item))
        sb.append("\n" + tr("sum_gold", "n" to "%,d".format(goldSpent())))
        return sb.toString()
    }

    // ---------- dry run ----------

    /** Look only: describes what the bot sees, without tapping anything. */
    fun look(frame: Mat): Pair<String, List<IntArray>> {
        val sb = StringBuilder(tr("look_shop", "v" to tr(if (inShop(frame)) "yes" else "no")))
        val marks = ArrayList<IntArray>()
        for ((item, model) in models) {
            val m = Vision.bestMatch(frame, COLUMN_ICONS, model, SCALES)
            val score = "%.2f".format(m.score)
            if (m.score < item.threshold) {
                sb.append("\n" + tr("look_notvisible", "item" to item.label, "score" to score))
                continue
            }
            val state = tr(if (buyButtonActive(frame, m.y)) "active" else "inactive")
            sb.append("\n" + tr("look_found", "item" to item.label, "y" to m.y, "score" to score, "state" to state))
            marks.add(intArrayOf(BUY_X, m.y + DY_BUY))
        }
        return Pair(sb.toString(), marks)
    }
}
