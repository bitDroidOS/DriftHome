package org.driftvane.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import java.util.Calendar

/*
 * bitDroid: a live wallpaper of Vee that changes with the time of day — the daytime (soft) art
 * from 7am, the night art from 7pm. It redraws only when day turns to night or the wallpaper
 * becomes visible, so it costs nothing to run.
 */
class VeeWallpaper : WallpaperService() {
    override fun onCreateEngine(): Engine = VeeEngine()

    private inner class VeeEngine : Engine() {
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        private var visible = false
        private var lastNight: Boolean? = null
        private val tick = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { if (isNight() != lastNight) draw() }
        }

        override fun onCreate(holder: SurfaceHolder) {
            super.onCreate(holder)
            val f = IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK); addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED); addAction(Intent.ACTION_USER_PRESENT)
            }
            runCatching { registerReceiver(tick, f) }
        }

        override fun onDestroy() { runCatching { unregisterReceiver(tick) }; super.onDestroy() }

        override fun onVisibilityChanged(v: Boolean) { visible = v; if (v) draw() }
        override fun onSurfaceRedrawNeeded(holder: SurfaceHolder) { draw() }
        override fun onSurfaceChanged(h: SurfaceHolder, f: Int, w: Int, ht: Int) { draw() }

        private fun isNight(): Boolean {
            val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            return h < 7 || h >= 19
        }

        private fun draw() {
            val holder = surfaceHolder ?: return
            val night = isNight(); lastNight = night
            val res = if (night) R.drawable.vee_night else R.drawable.vee_day
            val bmp = runCatching { BitmapFactory.decodeResource(resources, res) }.getOrNull() ?: return
            var canvas: Canvas? = null
            try {
                canvas = holder.lockCanvas() ?: return
                val cw = canvas.width; val ch = canvas.height
                // cover-crop the image to the screen
                val scale = maxOf(cw.toFloat() / bmp.width, ch.toFloat() / bmp.height)
                val dw = (bmp.width * scale).toInt(); val dh = (bmp.height * scale).toInt()
                val left = (cw - dw) / 2; val top = (ch - dh) / 2
                canvas.drawColor(if (night) 0xFF140F26.toInt() else 0xFFE9E3F7.toInt())
                canvas.drawBitmap(bmp, Rect(0, 0, bmp.width, bmp.height), Rect(left, top, left + dw, top + dh), paint)
            } finally {
                if (canvas != null) runCatching { holder.unlockCanvasAndPost(canvas) }
                bmp.recycle()
            }
        }
    }
}
