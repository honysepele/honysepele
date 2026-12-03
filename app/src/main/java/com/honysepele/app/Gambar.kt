package com.honysepele.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.widget.ImageView
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import kotlin.concurrent.thread

/** Pemuat avatar sederhana (tanpa library): unduh, simpan di cache, bulatkan. */
object Gambar {
    private val ui = Handler(Looper.getMainLooper())
    private val http = OkHttpClient()

    /** Avatar bawaan (gambar 1 yang dipotong bulat) bila avatar GitHub belum ada. */
    fun bawaan(c: Context, tujuan: ImageView) {
        val bmp = BitmapFactory.decodeResource(c.resources, R.drawable.avatar_hony) ?: return
        val d = RoundedBitmapDrawableFactory.create(c.resources, bmp)
        d.isCircular = true
        d.setAntiAlias(true)
        tujuan.imageTintList = null
        tujuan.setPadding(0, 0, 0, 0)
        tujuan.setImageDrawable(d)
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
            ui.post {
                val d = RoundedBitmapDrawableFactory.create(app.resources, hasil)
                d.isCircular = true
                d.setAntiAlias(true)
                tujuan.imageTintList = null
                tujuan.setPadding(0, 0, 0, 0)
                tujuan.setImageDrawable(d)
            }
        }
    }
}
