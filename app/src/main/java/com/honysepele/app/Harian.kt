package com.honysepele.app

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Teks dari hony-ai yang berganti setiap hari. */
object Harian {

    private val SAPAAN = listOf(
        "Selamat datang kembali. Saya siap mengerjakan apa pun di akun GitHub Anda.",
        "Halo! Hari ini kita rapikan repo atau mulai proyek baru?",
        "Saya hony-ai. Beri satu perintah, saya kerjakan sampai tuntas.",
        "Pagi, siang, atau malam, saya siap. Mau mulai dari mana?",
        "Ada ide baru? Ceritakan singkat saja, sisanya urusan saya.",
        "Saya sudah siap bekerja. Repo mana yang perlu perhatian hari ini?",
        "Halo lagi! Saya bisa membangun, memperbaiki, dan memantau build untuk Anda."
    )

    private val TIPS = listOf(
        "Coba: \"Buat app catatan lengkap dengan README dan workflow build\".",
        "Coba: \"Cek build terakhir di semua repo saya dan perbaiki yang gagal\".",
        "Coba: \"Rapikan README di repo saya dan tambahkan lisensi\".",
        "Coba: \"Tampilkan issue terbuka lalu ringkas mana yang paling mendesak\".",
        "Coba: \"Buat repo baru untuk landing page, lengkap dengan GitHub Pages\".",
        "Coba: \"Ringkas aktivitas akun saya minggu ini\".",
        "Anda bisa membuka beberapa chat sekaligus. Chat lama tetap bekerja saat Anda pindah."
    )

    private val PETUNJUK = listOf(
        "Hari ini mau bikin apa?",
        "Tulis perintah untuk hony-ai",
        "Apa yang perlu dikerjakan?",
        "Mulai dengan satu kalimat",
        "Repo mana yang mau diurus?",
        "Ceritakan idenya",
        "Ketik perintah di sini"
    )

    private const val SISTEM =
        "Kamu adalah hony-ai, asisten untuk pengembang. Jawab hanya dengan satu kalimat pendek " +
            "berbahasa Indonesia yang baik dan benar."

    private val klien = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .build()

    private fun hariKe(): Int {
        val c = Calendar.getInstance()
        return c.get(Calendar.YEAR) * 366 + c.get(Calendar.DAY_OF_YEAR)
    }

    private fun pilih(daftar: List<String>, geser: Int = 0) = daftar[(hariKe() + geser) % daftar.size]

    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("honysepele_harian", Context.MODE_PRIVATE)

    private fun kunciTanggal(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun tanggal(): String = SimpleDateFormat("EEEE, d MMMM yyyy", Locale("id", "ID")).format(Date())

    fun sambutan(): String = "${tanggal()}\n\n${pilih(SAPAAN)}\n\n${pilih(TIPS, 3)}"

    fun petunjuk(): String = pilih(PETUNJUK, 2)

    /** Teks hari ini: hasil hony-ai bila sudah dibuat hari ini, selain itu teks bawaan yang juga berganti tiap hari. */
    fun teksHariIni(c: Context): String {
        val s = sp(c)
        val teks = s.getString("teks", "").orEmpty()
        return if (s.getString("tgl", "") == kunciTanggal() && teks.isNotBlank()) teks else pilih(SAPAAN)
    }

    private fun perintah(): String =
        "Hari ini ${tanggal()}. Tulis satu kalimat sapaan atau penyemangat untuk pengembang yang akan " +
            "mengelola akun GitHub-nya. Maksimal 18 kata. Tanpa tanda kutip, tanpa emoji, tanpa awalan."

    private fun ambilTeks(r: JSONObject): String {
        val konten = r.optJSONArray("content") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until konten.length()) {
            val b = konten.optJSONObject(i) ?: continue
            if (b.optString("type") == "text") sb.append(b.optString("text"))
        }
        return sb.toString().trim()
            .lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
            .trim().trim('"', '\'', '“', '”').trim()
            .take(160)
    }

    /**
     * Meminta hony-ai menulis teks hari ini. Hanya sekali per hari dan paling cepat tiap 30 menit
     * bila gagal. Mengembalikan teks baru, atau null bila tidak ada yang perlu diganti.
     */
    suspend fun segarkan(c: Context): String? = withContext(Dispatchers.IO) {
        val app = c.applicationContext
        val s = sp(app)
        val hariIni = kunciTanggal()
        if (s.getString("tgl", "") == hariIni && s.getString("teks", "").orEmpty().isNotBlank()) {
            return@withContext null
        }
        val sekarang = System.currentTimeMillis()
        if (sekarang - s.getLong("coba", 0L) < 30 * 60 * 1000L) return@withContext null
        val p = Pengaturan(app)
        if (!p.siapAi()) return@withContext null
        val pen = Penyedia.kode(p.penyedia) ?: return@withContext null
        s.edit().putLong("coba", sekarang).apply()

        val jar = Jaringan(klien)
        val tugas = this.coroutineContext[Job]
        val pengait = tugas?.invokeOnCompletion { if (it != null) jar.berhenti() }
        try {
            val ai = KlienAi(p.kunciAi, pen, p.model, jar, 400)
            val pesan = JSONArray().put(JSONObject().put("role", "user").put("content", perintah()))
            val teks = ambilTeks(ai.kirim(SISTEM, pesan, JSONArray()))
            if (teks.isBlank()) {
                null
            } else {
                s.edit().putString("tgl", hariIni).putString("teks", teks).apply()
                teks
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } finally {
            pengait?.dispose()
        }
    }
}
