package com.honysepele.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.view.View
import kotlin.math.sin
import kotlin.random.Random

/** Lapisan salju turun. Tidak menangkap sentuhan dan berhenti menggambar saat layar tidak tampil. */
class EfekSalju(context: Context) : View(context) {

    private class Keping(var x: Float, var y: Float, val r: Float, val v: Float, val fase: Float, val alfa: Int)

    private val cat = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val keping = ArrayList<Keping>()
    private val d = context.resources.displayMetrics.density
    private var terakhir = 0L

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun baru(w: Int, h: Int, acakY: Boolean): Keping {
        val besar = Random.nextFloat()
        return Keping(
            x = Random.nextFloat() * w,
            y = if (acakY) Random.nextFloat() * h else -Random.nextFloat() * 40f * d,
            r = (1.2f + besar * 2.6f) * d,
            v = (28f + besar * 55f) * d,
            fase = Random.nextFloat() * 6.28f,
            alfa = 140 + (besar * 100).toInt()
        )
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        keping.clear()
        if (w <= 0 || h <= 0) return
        val jumlah = (w / d / 6f).toInt().coerceIn(40, 80)
        repeat(jumlah) { keping.add(baru(w, h, true)) }
    }

    override fun onDraw(canvas: Canvas) {
        val sekarang = SystemClock.uptimeMillis()
        val dt = if (terakhir == 0L) 16L else (sekarang - terakhir).coerceIn(1L, 50L)
        terakhir = sekarang
        val detik = dt / 1000f
        for (i in keping.indices) {
            val k = keping[i]
            k.y += k.v * detik
            k.x += sin(k.fase + sekarang / 1400f) * 14f * d * detik
            if (k.y - k.r > height) {
                keping[i] = baru(width, height, false)
            } else {
                if (k.x < -k.r) k.x = width + k.r else if (k.x > width + k.r) k.x = -k.r
                cat.alpha = k.alfa
                canvas.drawCircle(k.x, k.y, k.r, cat)
            }
        }
        postInvalidateOnAnimation()
    }

    override fun onDetachedFromWindow() {
        terakhir = 0L
        super.onDetachedFromWindow()
    }
}
