package org.driftvane.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * bitDroid "Ripple (live)": the default Ripple wallpaper, moving. A navy cookie with a pale
 * cookie inside slowly turns while wavy rings flow outward from it and fade, on a soft navy glow.
 * Everything pulses out once when you unlock, and breathes faster while charging. Home-screen
 * swipes nudge it sideways. Draws at ~30 fps only while visible.
 */
class RippleWallpaper : WallpaperService() {
    override fun onCreateEngine(): Engine = RippleEngine()

    private inner class RippleEngine : Engine() {
        private val handler = Handler(Looper.getMainLooper())
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
        private val shadow = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()
        private val start = SystemClock.uptimeMillis()
        private var visible = false
        private var xOffset = 0.5f
        private var shownX = 0.5f
        private var unlockAt = 0L
        private var charging = false
        private var flow = 0f          // how far the rings have flowed, in 1080-wide pixels
        private var lastFrame = 0L
        private val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                when (i.action) {
                    Intent.ACTION_USER_PRESENT -> unlockAt = SystemClock.uptimeMillis()
                    Intent.ACTION_BATTERY_CHANGED -> {
                        val st = i.getIntExtra(BatteryManager.EXTRA_STATUS, 0)
                        charging = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0 &&
                            (st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL)
                    }
                }
            }
        }
        private val frame = object : Runnable {
            override fun run() { draw(); if (visible) handler.postDelayed(this, 33) }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            runCatching {
                registerReceiver(receiver, IntentFilter().apply {
                    addAction(Intent.ACTION_USER_PRESENT); addAction(Intent.ACTION_BATTERY_CHANGED)
                })
            }
        }
        override fun onDestroy() {
            handler.removeCallbacks(frame)
            runCatching { unregisterReceiver(receiver) }
            super.onDestroy()
        }
        override fun onVisibilityChanged(v: Boolean) {
            visible = v
            handler.removeCallbacks(frame)
            if (v) handler.post(frame)
        }
        override fun onSurfaceDestroyed(holder: SurfaceHolder) { visible = false; handler.removeCallbacks(frame); super.onSurfaceDestroyed(holder) }
        override fun onOffsetsChanged(xo: Float, yo: Float, xs: Float, ys: Float, xp: Int, yp: Int) { xOffset = xo }

        // navy Material You colors (the fingerprint icon and lock shortcuts follow these)
        override fun onComputeColors(): android.app.WallpaperColors = android.app.WallpaperColors(
            android.graphics.Color.valueOf(COOKIE), android.graphics.Color.valueOf(INNER), android.graphics.Color.valueOf(BASE))

        /** A cookie / wavy ring: radius r with [n] soft lobes of depth [a], turned by [rot]. */
        private fun wavy(cx: Float, cy: Float, r: Float, n: Int, a: Float, rot: Float): Path {
            path.reset()
            val steps = 240
            for (i in 0..steps) {
                val th = 2f * PI.toFloat() * i / steps
                val rr = r * (1f + a * cos(n * (th - rot)))
                val x = cx + rr * cos(th); val y = cy - rr * sin(th)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            return path
        }

        private fun draw() {
            val h = surfaceHolder
            val c: Canvas = runCatching { h.lockHardwareCanvas() }.getOrNull() ?: runCatching { h.lockCanvas() }.getOrNull() ?: return
            try {
                val w = c.width.toFloat(); val ht = c.height.toFloat()
                val k = w / 1080f // everything was designed on a 1080-wide screen
                val t = (SystemClock.uptimeMillis() - start) / 1000f
                shownX += (xOffset - shownX) * 0.08f
                val u = (SystemClock.uptimeMillis() - unlockAt) / 1000f
                val pulse = if (unlockAt > 0 && u < 1.6f) sin(min(1f, u / 0.35f) * PI.toFloat() / 2) * exp(-u * 2.2f) else 0f
                val speed = if (charging) 2.2f else 1f

                val cx = (824f - (shownX - 0.5f) * 90f) * k
                val cy = 728f * k
                c.drawColor(BASE)
                // the navy glow behind it all
                fill.shader = RadialGradient(cx, cy, 700f * k, intArrayOf(GLOW, GLOW, BASE), floatArrayOf(0f, 0.52f, 1f), Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, w, ht, fill)
                fill.shader = null

                // rings flowing outward: each is born at the cookie and fades as it grows
                line.strokeWidth = 3f * k
                val now = SystemClock.uptimeMillis()
                if (lastFrame > 0) flow += (now - lastFrame).coerceAtMost(100) / 1000f * 14f * speed
                lastFrame = now
                val gap = 122f * k
                val cycles = (flow / 122f).toInt()
                val drift = (flow - cycles * 122f) * k
                for (i in 0 until 7) {
                    val r = 250f * k + i * gap + drift + pulse * 40f * k
                    val fade = (1f - (r / k - 250f) / (7 * 122f)).coerceIn(0f, 1f)
                    val born = ((r / k - 250f) / 40f).coerceIn(0f, 1f)
                    line.color = RING
                    line.alpha = (210 * fade * fade * born).toInt()
                    c.drawPath(wavy(cx, cy, r, 10, 0.068f, (i - cycles) * 0.21f + t * 0.02f), line)
                }

                // the cookie, its shadow, and the pale cookie inside turning the other way
                val s = 1f + 0.05f * pulse + 0.012f * sin(t * (if (charging) 2.4f else 0.8f))
                shadow.color = 0xAA000000.toInt()
                shadow.maskFilter = BlurMaskFilter(24f * k, BlurMaskFilter.Blur.NORMAL)
                c.drawPath(wavy(cx, cy + 24f * k, 150f * k * s, 8, 0.1f, (PI / 2).toFloat() + t * 0.05f), shadow)
                fill.color = COOKIE
                c.drawPath(wavy(cx, cy, 150f * k * s, 8, 0.1f, (PI / 2).toFloat() + t * 0.05f), fill)
                fill.color = INNER
                c.drawPath(wavy(cx, cy, 72f * k * s, 6, 0.13f, -t * 0.08f), fill)
            } finally {
                runCatching { h.unlockCanvasAndPost(c) }
            }
        }
    }

    private companion object {
        const val BASE = 0xFF0D0E11.toInt()
        const val GLOW = 0xFF152335.toInt()
        const val RING = 0xFF42668A.toInt()
        const val COOKIE = 0xFF26405C.toInt()
        const val INNER = 0xFF809EBB.toInt()
    }
}
