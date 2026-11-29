package com.secretshopcat

import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

data class Match(val score: Double, val x: Int, val y: Int)

object Vision {
    private val scaledModels = HashMap<Pair<Int, Double>, Mat>()

    /** A view into the frame, clamped to its bounds (like Python slicing). */
    fun crop(frame: Mat, r: IntArray): Mat {
        val x1 = r[0].coerceIn(0, frame.cols())
        val x2 = r[2].coerceIn(x1, frame.cols())
        val y1 = r[1].coerceIn(0, frame.rows())
        val y2 = r[3].coerceIn(y1, frame.rows())
        return frame.submat(y1, y2, x1, x2)
    }

    private fun modelInScale(model: Mat, scale: Double): Mat {
        if (scale == 1.0) return model
        return synchronized(scaledModels) {
            scaledModels.getOrPut(Pair(System.identityHashCode(model), scale)) {
                val out = Mat()
                Imgproc.resize(model, out, Size(), scale, scale, Imgproc.INTER_LINEAR)
                out
            }
        }
    }

    private fun score(result: Mat): Pair<Double, org.opencv.core.Point> {
        val mm = Core.minMaxLoc(result)
        val s = if (mm.maxVal.isNaN()) -1.0 else mm.maxVal
        return Pair(s, mm.maxLoc)
    }

    /** Best template match inside the region: score and centre point (in frame coordinates). */
    fun bestMatch(frame: Mat, region: IntArray, model: Mat, scales: DoubleArray = doubleArrayOf(1.0)): Match {
        val area = crop(frame, region)
        var best = Match(-1.0, 0, 0)
        for (scale in scales) {
            val m = modelInScale(model, scale)
            if (area.rows() < m.rows() || area.cols() < m.cols()) continue
            val res = Mat()
            Imgproc.matchTemplate(area, m, res, Imgproc.TM_CCOEFF_NORMED)
            val (s, loc) = score(res)
            res.release()
            if (s > best.score) {
                best = Match(s, region[0] + loc.x.toInt() + m.cols() / 2, region[1] + loc.y.toInt() + m.rows() / 2)
            }
            if (s >= CERTAIN_SCORE || s < DISCARD_SCORE) break
        }
        return best
    }

    fun greenFraction(frame: Mat, region: IntArray): Double {
        val area = crop(frame, region)
        if (area.total() == 0L) return 0.0
        val hsv = Mat()
        Imgproc.cvtColor(area, hsv, Imgproc.COLOR_BGR2HSV)
        val mask = Mat()
        Core.inRange(hsv, Scalar(35.0, 80.0, 70.0), Scalar(90.0, 255.0, 255.0), mask)
        val frac = Core.countNonZero(mask).toDouble() / mask.total().toDouble()
        hsv.release(); mask.release()
        return frac
    }

    fun findItem(frame: Mat, model: Mat, threshold: Double): Match? {
        val m = bestMatch(frame, COLUMN_ICONS, model, SCALES)
        return if (m.score >= threshold) m else null
    }

    /** Centre y of each price coin visible in the price column. */
    fun priceRows(frame: Mat, coin: Mat): List<Int> {
        val area = crop(frame, COINS_REGION)
        if (area.rows() < coin.rows() || area.cols() < coin.cols()) return emptyList()
        val res = Mat()
        Imgproc.matchTemplate(area, coin, res, Imgproc.TM_CCOEFF_NORMED)
        val rows = ArrayList<Int>()
        for (i in 0 until 30) {
            val (s, loc) = score(res)
            if (s < TOP_THRESHOLD) break
            val py = loc.y.toInt()
            rows.add(COINS_REGION[1] + py + coin.rows() / 2)
            val r0 = maxOf(0, py - ROW_DISTANCE)
            val r1 = minOf(res.rows(), py + ROW_DISTANCE)
            res.submat(r0, r1, 0, res.cols()).setTo(Scalar(-1.0))
        }
        res.release()
        return rows.sorted()
    }

    /** Looks for the row whose price matches; returns the y of that row's icon, or null. */
    fun findByPrice(frame: Mat, coin: Mat, model: Mat, threshold: Double): Int? {
        for (y in priceRows(frame, coin)) {
            val area = crop(frame, intArrayOf(PRICE_X1, maxOf(0, y - PRICE_ABOVE), PRICE_X2, y + PRICE_BELOW))
            if (area.rows() < model.rows() || area.cols() < model.cols()) continue
            val res = Mat()
            Imgproc.matchTemplate(area, model, res, Imgproc.TM_CCOEFF_NORMED)
            val (s, _) = score(res)
            res.release()
            if (s >= threshold) return y + DY_ICON_COIN
        }
        return null
    }

    fun listDiff(a: Mat, b: Mat): Double {
        val pa = crop(a, LIST_REGION)
        val pb = crop(b, LIST_REGION)
        val d = Mat()
        Core.absdiff(pa, pb, d)
        val m = Core.mean(d)
        d.release()
        return (m.`val`[0] + m.`val`[1] + m.`val`[2]) / 3.0
    }

    /** Score of the row that changed the most (grayscale, so dimming alone does not count as a new list). */
    fun listSimilarity(a: Mat, b: Mat): Double {
        var worst = 1.0
        for (band in ROW_BANDS) {
            val r = intArrayOf(ICON_AND_NAME_X1, band[0], ICON_AND_NAME_X2, band[1])
            val ga = Mat(); val gb = Mat()
            Imgproc.cvtColor(crop(a, r), ga, Imgproc.COLOR_BGR2GRAY)
            Imgproc.cvtColor(crop(b, r), gb, Imgproc.COLOR_BGR2GRAY)
            val res = Mat()
            Imgproc.matchTemplate(gb, ga, res, Imgproc.TM_CCOEFF_NORMED)
            var s = res.get(0, 0)[0]
            if (s.isNaN()) s = 1.0
            res.release(); ga.release(); gb.release()
            if (s < worst) worst = s
        }
        return worst
    }

    /** A single-colour image means the capture is not seeing the game (e.g. a protected/black screen). */
    fun isBlank(frame: Mat): Boolean {
        val gray = Mat()
        Imgproc.cvtColor(frame, gray, Imgproc.COLOR_BGR2GRAY)
        val mean = MatOfDouble(); val std = MatOfDouble()
        Core.meanStdDev(gray, mean, std)
        gray.release()
        return std.toArray()[0] < 2.0
    }

    @Suppress("unused")
    val typeBgr = CvType.CV_8UC3
}
