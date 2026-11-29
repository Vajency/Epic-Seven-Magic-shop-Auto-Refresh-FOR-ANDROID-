package com.secretshopcat

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Only used to send taps and swipes. It never reads what is on screen. */
class BotAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile var instance: BotAccessibilityService? = null
    }

    override fun onServiceConnected() { instance = this }
    override fun onUnbind(intent: Intent?): Boolean { instance = null; return super.onUnbind(intent) }
    override fun onDestroy() { instance = null; super.onDestroy() }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    private fun dispatchAndWait(stroke: GestureDescription.StrokeDescription, timeoutMs: Long): Boolean {
        val latch = CountDownLatch(1)
        var ok = false
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        val sent = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(g: GestureDescription?) { ok = true; latch.countDown() }
            override fun onCancelled(g: GestureDescription?) { latch.countDown() }
        }, null)
        if (!sent) return false
        latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        return ok
    }

    fun tap(x: Int, y: Int): Boolean {
        val p = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        return dispatchAndWait(GestureDescription.StrokeDescription(p, 0, 55), 2000)
    }

    /** Vertical drag that holds still at the end, so the list stops where it was dragged instead of flinging. */
    fun drag(x: Int, y1: Int, y2: Int, durationMs: Long): Boolean {
        val move = Path().apply { moveTo(x.toFloat(), y1.toFloat()); lineTo(x.toFloat(), y2.toFloat()) }
        val first = GestureDescription.StrokeDescription(move, 0, durationMs, true)
        val latch = CountDownLatch(1)
        var ok = false
        val sent = dispatchGesture(GestureDescription.Builder().addStroke(first).build(), object : GestureResultCallback() {
            override fun onCompleted(g: GestureDescription?) {
                val hold = Path().apply { moveTo(x.toFloat(), y2.toFloat()) }
                val rest = first.continueStroke(hold, 0, 90, false)
                val sent2 = dispatchGesture(GestureDescription.Builder().addStroke(rest).build(), object : GestureResultCallback() {
                    override fun onCompleted(g: GestureDescription?) { ok = true; latch.countDown() }
                    override fun onCancelled(g: GestureDescription?) { latch.countDown() }
                }, null)
                if (!sent2) latch.countDown()
            }
            override fun onCancelled(g: GestureDescription?) { latch.countDown() }
        }, null)
        if (!sent) return false
        latch.await(durationMs + 3000, TimeUnit.MILLISECONDS)
        return ok
    }
}
