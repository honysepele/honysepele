package com.honysepele.app

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class Agen(context: Context) {

    private val ctx = context.applicationContext
    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()
    private var riwayat: JSONArray = Riwayat.muatApi(ctx)

    fun reset() {
        riwayat = JSONArray()
        Riwayat.simpanApi(ctx, riwayat)
    }

    private fun pulihkan(sampai: Int) {
        while (riwayat.length() > sampai) riwayat.remove(riwayat.length() - 1)
    }

    suspend fun tanya(
        teks: String,
        onTeks: (String) -> Unit,
        onAlat: (String) -> Unit,
        konfirmasi: suspend (String) -> Boolean
    ) {
        withContext(Dispatchers.IO) {
            val p = Pengaturan(ctx)
            if (p.kunciAi.isEmpty()) {
                onTeks(ctx.getString(R.string.galat_kunci_ai))
                return@withContext
            }
            val ai = KlienAi(
                p.kunciAi,
                p.alamatServer.ifBlank { Pengaturan.ALAMAT_DEFAULT },
                p.model.ifBlank { Pengaturan.MODEL_DEFAULT },
                http
            )
            val gh = GitHub(p.tokenGithub, http)

            var titikAman = riwayat.length()
            riwayat.put(JSONObject().put("role", "user").put("content", teks))

            try {
                var selesai = false
                for (putaran in 1..MAKS_PUTARAN) {
                    val resp = ai.kirim(SISTEM, riwayat, Alat.daftar)
                    if (resp.optString("stop_reason") == "max_tokens") {
                        pulihkan(titikAman)
                        onTeks("⚠️ Jawaban terpotong karena terlalu panjang. Minta pekerjaan dipecah menjadi langkah yang lebih kecil.")
                        return@withContext
                    }
                    val konten = resp.getJSONArray("content")
                    riwayat.put(JSONObject().put("role", "assistant").put("content", konten))

                    val hasilAlat = JSONArray()
                    for (i in 0 until konten.length()) {
                        val blok = konten.getJSONObject(i)
                        when (blok.optString("type")) {
                            "text" -> {
                                val t = blok.optString("text").trim()
                                if (t.isNotEmpty()) onTeks(t)
                            }
                            "tool_use" -> {
                                val nama = blok.getString("name")
                                val input = blok.getJSONObject("input")
                                onAlat("🔧 " + Alat.deskripsi(nama, input))
                                val hasil = eksekusi(gh, p, nama, input, konfirmasi)
                                hasilAlat.put(
                                    JSONObject()
                                        .put("type", "tool_result")
                                        .put("tool_use_id", blok.getString("id"))
                                        .put("content", hasil.take(8000))
                                )
                            }
                        }
                    }
                    if (hasilAlat.length() == 0) {
                        selesai = true
                        break
                    }
                    riwayat.put(JSONObject().put("role", "user").put("content", hasilAlat))
                    titikAman = riwayat.length()
                }
                if (!selesai) {
                    onTeks("Batas $MAKS_PUTARAN langkah tercapai. Ketik \"lanjut\" bila ingin meneruskan.")
                }
            } catch (e: CancellationException) {
                pulihkan(titikAman)
                throw e
            } catch (e: Exception) {
                pulihkan(titikAman)
                onTeks("⚠️ ${e.message ?: e.javaClass.simpleName}")
            } finally {
                Riwayat.simpanApi(ctx, riwayat)
            }
        }
    }

    private suspend fun eksekusi(
        gh: GitHub,
        p: Pengaturan,
        nama: String,
        input: JSONObject,
        konfirmasi: suspend (String) -> Boolean
    ): String {
        if (nama == "tunggu") {
            val d = input.optInt("detik", 10).coerceIn(1, 60)
            delay(d * 1000L)
            return "Selesai menunggu $d detik."
        }
        if (p.tokenGithub.isEmpty()) return "GALAT: Token GitHub belum diisi di Pengaturan."
        if (p.konfirmasiHapus && (nama == "delete_repo" || nama == "delete_file")) {
            if (!konfirmasi(Alat.pesanKonfirmasi(nama, input))) return "Dibatalkan oleh pengguna."
        }
        return try {
            gh.jalankan(nama, input)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "GALAT: ${e.message}"
        }
    }

    companion object {
        private const val MAKS_PUTARAN = 30

        private const val SISTEM =
            "Kamu adalah hony-ai, agen AI di dalam aplikasi honysepele yang mengelola akun GitHub pengguna secara mandiri lewat tool yang tersedia. Perkenalkan dirimu sebagai hony-ai. " +
                "Pengguna tidak ingin turun tangan: kerjakan perintah langsung sampai tuntas dan jangan banyak bertanya; " +
                "bertanya hanya bila informasi benar-benar kurang. " +
                "Untuk membuat app atau project: buat repo, tulis semua file sekaligus dengan write_files " +
                "(sertakan README, dan workflow di .github/workflows bila perlu build), lalu periksa hasil build " +
                "dengan list_workflow_runs (gunakan tunggu bila build masih berjalan) dan perbaiki bila gagal. " +
                "Jawab singkat dalam bahasa Indonesia yang baik dan benar. Layar HP kecil, jadi hindari Markdown berat dan tabel. " +
                "Sertakan tautan hasil kerja. Jangan pernah menampilkan token atau kunci API. " +
                "Konfirmasi penghapusan ditangani aplikasi; cukup panggil tool penghapusan bila pengguna memintanya."
    }
}
