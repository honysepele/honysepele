package com.honysepele.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Movie
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View

/**
 * GIF animasi tanpa library. Hanya bergerak saat terlihat di layar dan bisa dimatikan
 * (menampilkan satu gambar diam) supaya ringan di baterai.
 */
@Suppress("DEPRECATION")
class GifView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    private var film: Movie? = null
    private var radius = 0f
    private var mulai = 0L
    private var jalan = false
    private val jalur = Path()
    private val kotak = RectF()

    /** False berarti hanya menampilkan gambar pertama. */
    var animasi: Boolean = true
        set(v) {
            field = v
            atur()
            invalidate()
        }

    init {
        // Movie hanya tergambar benar pada kanvas perangkat lunak di sebagian versi Android.
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    fun muat(res: Int, radiusPx: Float) {
        radius = radiusPx
        film = try {
            resources.openRawResource(res).use { Movie.decodeStream(it) }
        } catch (e: Exception) {
            null
        }
        atur()
        invalidate()
    }

    private fun atur() {
        val baru = animasi && film != null && isAttachedToWindow && isShown && windowVisibility == VISIBLE
        if (baru == jalan) return
        jalan = baru
        if (baru) {
            mulai = SystemClock.uptimeMillis()
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        atur()
    }

    override fun onDetachedFromWindow() {
        jalan = false
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        atur()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        atur()
    }

    override fun onDraw(canvas: Canvas) {
        val m = film ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f || m.width() <= 0 || m.height() <= 0) return

        val durasi = m.duration()
        val t = if (jalan && durasi > 0) ((SystemClock.uptimeMillis() - mulai) % durasi).toInt() else 0
        m.setTime(t)

        canvas.save()
        kotak.set(0f, 0f, w, h)
        jalur.reset()
        jalur.addRoundRect(kotak, radius, radius, Path.Direction.CW)
        canvas.clipPath(jalur)
        val skala = maxOf(w / m.width(), h / m.height())
        canvas.translate((w - m.width() * skala) / 2f, (h - m.height() * skala) / 2f)
        canvas.scale(skala, skala)
        m.draw(canvas, 0f, 0f)
        canvas.restore()

        if (jalan) postInvalidateDelayed(66)
    }
}
