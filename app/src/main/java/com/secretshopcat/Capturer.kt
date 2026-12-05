package com.secretshopcat

import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.graphics.PixelFormat
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.util.DisplayMetrics
import android.view.Display
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Rect
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/** Grabs the screen through MediaProjection and hands the bot the game area as a 1769x995 BGR frame. */
class Capturer(private val context: Context, private val projection: MediaProjection, private val settings: Settings) {
    private var width = 0
    private var height = 0
    private var dpi = 0
    private var reader: ImageReader? = null
    private var display: VirtualDisplay? = null
    @Volatile private var last: Mat? = null
    @Volatile private var lastSize = 0

    // game area on screen, in screen pixels (x, y, w, h)
    @Volatile var gameRect = intArrayOf(0, 0, 1, 1)
        private set

    private fun realSize(): IntArray {
        val dm = DisplayMetrics()
        val d = (context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager).getDisplay(Display.DEFAULT_DISPLAY)
        @Suppress("DEPRECATION")
        d.getRealMetrics(dm)
        return intArrayOf(dm.widthPixels, dm.heightPixels, dm.densityDpi)
    }

    private fun ensureSize() {
        val (w, h, d) = realSize().let { Triple(it[0], it[1], it[2]) }
        if (w == width && h == height && reader != null) return
        width = w; height = h; dpi = d
        val newReader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        val vd = display
        if (vd == null) {
            display = projection.createVirtualDisplay(
                "SecretShopCat", w, h, d, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                newReader.surface, null, null,
            )
        } else {
            vd.resize(w, h, d)
            vd.surface = newReader.surface
        }
        reader?.close()
        reader = newReader
        last = null
    }

    private fun computeGameRect() {
        if (settings.stretch) {
            gameRect = intArrayOf(0, 0, width, height)
            return
        }
        val target = BASE_W.toDouble() / BASE_H
        if (width.toDouble() / height > target) {
            val gw = (height * target).toInt()
            gameRect = intArrayOf((width - gw) / 2, 0, gw, height)
        } else {
            val gh = (width / target).toInt()
            gameRect = intArrayOf(0, (height - gh) / 2, width, gh)
        }
    }

    /** Newest frame of the game area. Waits up to ~3 s for the first one. */
    @Synchronized
    fun capture(): Mat {
        ensureSize()
        computeGameRect()
        val deadline = System.currentTimeMillis() + 3000
        while (true) {
            val image = reader?.acquireLatestImage()
            if (image != null) {
                try {
                    val plane = image.planes[0]
                    val full = Mat(image.height, image.width, CvType.CV_8UC4, plane.buffer, plane.rowStride.toLong())
                    val g = gameRect
                    val cropped = Mat(full, Rect(g[0], g[1], minOf(g[2], full.cols() - g[0]), minOf(g[3], full.rows() - g[1])))
                    val bgr = Mat()
                    Imgproc.cvtColor(cropped, bgr, Imgproc.COLOR_RGBA2BGR)
                    val out = Mat()
                    val interp = if (bgr.cols() > BASE_W) Imgproc.INTER_AREA else Imgproc.INTER_LINEAR
                    Imgproc.resize(bgr, out, Size(BASE_W.toDouble(), BASE_H.toDouble()), 0.0, 0.0, interp)
                    bgr.release()
                    last = out
                } finally {
                    image.close()
                }
                return last!!
            }
            last?.let { return it }
            if (System.currentTimeMillis() > deadline) throw Stop("Screen capture gave no image. Reopen the app and allow screen capture again.")
            Thread.sleep(20)
        }
    }

    /** Game-frame point -> screen pixel. */
    fun toScreen(x: Int, y: Int): IntArray {
        val g = gameRect
        return intArrayOf(g[0] + Math.round(x.toDouble() * g[2] / BASE_W).toInt(), g[1] + Math.round(y.toDouble() * g[3] / BASE_H).toInt())
    }

    fun isPortrait() = realSize().let { it[1] > it[0] }

    fun release() {
        try { display?.release() } catch (_: Exception) {}
        try { reader?.close() } catch (_: Exception) {}
        try { projection.stop() } catch (_: Exception) {}
        display = null; reader = null
    }
}
