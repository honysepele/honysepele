package com.honysepele.app

import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.util.concurrent.CancellationException

/** Pembungkus OkHttp yang bisa dihentikan di tengah jalan (tombol Stop). */
class Jaringan(val klien: OkHttpClient) {
    @Volatile private var aktif: Call? = null
    @Volatile var batal = false

    fun eksekusi(req: Request): Response {
        cek()
        val c = klien.newCall(req)
        aktif = c
        return c.execute()
    }

    fun cek() {
        if (batal) throw CancellationException("dihentikan")
    }

    fun berhenti() {
        batal = true
        aktif?.cancel()
    }

    fun ulang() {
        batal = false
    }
}
