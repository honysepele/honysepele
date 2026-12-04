package com.honysepele.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.widget.ImageView
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import kotlin.concurrent.thread

/**
 * Pemuat gambar sederhana (tanpa library). Pembulatan dilakukan langsung pada bitmap,
 * bukan lewat clipToOutline atau RoundedBitmapDrawable, supaya sama di semua versi Android
 * (Android 5 sampai 7 sering menampilkan gambar bulat sebagai kotak atau menghilang).
 */
object Gambar {
    private val ui = Handler(Looper.getMainLooper())
    private val http = OkHttpClient()

    /** Memotong [src] memenuhi w x h (center crop), lalu membulatkan: lingkaran atau sudut [radius]. */
    private fun potong(src: Bitmap, w: Int, h: Int, radius: Float, lingkaran: Boolean): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val skala = maxOf(w.toFloat() / src.width, h.toFloat() / src.height)
        val m = Matrix()
        m.setScale(skala, skala)
        m.postTranslate((w - src.width * skala) / 2f, (h - src.height * skala) / 2f)
        val shader = BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        shader.setLocalMatrix(m)
        val cat = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        cat.shader = shader
        val kanvas = Canvas(out)
        if (lingkaran) {
            kanvas.drawCircle(w / 2f, h / 2f, minOf(w, h) / 2f, cat)
        } else {
            kanvas.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), radius, radius, cat)
        }
        return out
    }

    private fun sisi(v: ImageView): Int {
        val w = if (v.width > 0) v.width else v.layoutParams?.width ?: 0
        val h = if (v.height > 0) v.height else v.layoutParams?.height ?: 0
        val s = minOf(if (w > 0) w else 160, if (h > 0) h else 160)
        return s.coerceIn(48, 512)
    }

    private fun pasangBulat(tujuan: ImageView, bmp: Bitmap) {
        val s = sisi(tujuan)
        tujuan.clearColorFilter()
        tujuan.setPadding(0, 0, 0, 0)
        tujuan.scaleType = ImageView.ScaleType.FIT_XY
        tujuan.setImageBitmap(potong(bmp, s, s, 0f, true))
    }

    /** Avatar bawaan bila avatar GitHub belum ada. */
    fun bawaan(c: Context, tujuan: ImageView) {
        val bmp = BitmapFactory.decodeResource(c.resources, R.drawable.foto_avatar_hony) ?: return
        pasangBulat(tujuan, bmp)
    }

    fun avatar(c: Context, url: String, tujuan: ImageView) {
        if (url.isBlank()) return
        val app = c.applicationContext
        val berkas = File(app.cacheDir, "avatar_" + url.hashCode() + ".png")
        thread {
            var bmp: Bitmap? = null
            try {
                if (berkas.exists()) bmp = BitmapFactory.decodeFile(berkas.path)
                if (bmp == null) {
                    val sep = if (url.contains("?")) "&" else "?"
                    val req = Request.Builder().url("$url${sep}s=240").build()
                    http.newCall(req).execute().use { r ->
                        val b = r.body?.bytes()
                        if (r.isSuccessful && b != null) {
                            berkas.writeBytes(b)
                            bmp = BitmapFactory.decodeByteArray(b, 0, b.size)
                        }
                    }
                }
            } catch (e: Exception) {
                // gagal memuat avatar: biarkan ikon bawaan
            }
            val hasil = bmp ?: return@thread
            ui.post { pasangBulat(tujuan, hasil) }
        }
    }

    /** Banner bersudut membulat. Dipanggil sekali setelah tata letak selesai. */
    fun banner(c: Context, res: Int, tujuan: ImageView, radiusDp: Float = 22f) {
        tujuan.post {
            val w = tujuan.width
            val h = tujuan.height
            if (w <= 0 || h <= 0) return@post
            val src = BitmapFactory.decodeResource(c.resources, res) ?: return@post
            val r = radiusDp * c.resources.displayMetrics.density
            tujuan.background = null
            tujuan.scaleType = ImageView.ScaleType.FIT_XY
            tujuan.setImageBitmap(potong(src, w, h, r, false))
        }
    }
}
