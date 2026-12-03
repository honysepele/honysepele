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

/** Penerima kejadian live dari agen. Dipanggil dari thread latar belakang. */
interface Pantau {
    fun teks(t: String)
    fun status(t: String)
    fun mulai(id: Int, judul: String)
    fun detail(id: Int, t: String)
    fun selesai(id: Int, ok: Boolean)
}

class Agen(context: Context) {

    private val ctx = context.applicationContext
    private val jar = Jaringan(
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    )
    private var riwayat: JSONArray = Riwayat.muatApi(ctx)
    private var urutan = 0

    fun reset() {
        riwayat = JSONArray()
        Riwayat.simpanApi(ctx, riwayat)
    }

    fun berhenti() = jar.berhenti()

    private fun pulihkan(sampai: Int) {
        while (riwayat.length() > sampai) riwayat.remove(riwayat.length() - 1)
    }

    suspend fun tanya(teks: String, pantau: Pantau, konfirmasi: suspend (String) -> Boolean) {
        withContext(Dispatchers.IO) {
            jar.ulang()
            val p = Pengaturan(ctx)
            val penyedia = Penyedia.kode(p.penyedia)
            if (!p.siapAi() || penyedia == null) {
                pantau.teks(ctx.getString(R.string.galat_kunci_ai))
                return@withContext
            }
            val ai = KlienAi(p.kunciAi, penyedia, p.model, jar)
            val gh = GitHub(p.tokenGithub, jar)

            var titikAman = riwayat.length()
            riwayat.put(JSONObject().put("role", "user").put("content", teks))

            try {
                var selesai = false
                for (putaran in 1..MAKS_PUTARAN) {
                    pantau.status("hony-ai berpikir · putaran $putaran")
                    val resp = ai.kirim(SISTEM, riwayat, Alat.daftar)
                    if (resp.optString("stop_reason") == "max_tokens") {
                        pulihkan(titikAman)
                        pantau.teks("⚠️ Jawaban terpotong karena terlalu panjang. Minta pekerjaan dipecah menjadi langkah yang lebih kecil.")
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
                                if (t.isNotEmpty()) pantau.teks(t)
                            }
                            "tool_use" -> {
                                val nama = blok.getString("name")
                                val input = blok.getJSONObject("input")
                                val id = ++urutan
                                val judul = Alat.deskripsi(nama, input)
                                pantau.status(judul)
                                pantau.mulai(id, judul)
                                gh.lapor = { pantau.detail(id, it) }
                                val hasil = eksekusi(gh, p, nama, input, id, pantau, konfirmasi)
                                val ok = !hasil.startsWith("GALAT") && !hasil.startsWith("GAGAL") && !hasil.startsWith("Dibatalkan")
                                pantau.selesai(id, ok)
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
                    pantau.teks("Batas $MAKS_PUTARAN langkah tercapai. Ketik \"lanjut\" bila ingin meneruskan.")
                }
            } catch (e: CancellationException) {
                pulihkan(titikAman)
                pantau.teks("⏹ Dihentikan.")
                throw e
            } catch (e: Exception) {
                pulihkan(titikAman)
                if (jar.batal) pantau.teks("⏹ Dihentikan.")
                else pantau.teks("⚠️ ${e.message ?: e.javaClass.simpleName}")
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
        id: Int,
        pantau: Pantau,
        konfirmasi: suspend (String) -> Boolean
    ): String {
        if (nama == "tunggu") {
            val d = input.optInt("detik", 10).coerceIn(1, 60)
            for (s in d downTo 1) {
                pantau.detail(id, "sisa $s detik")
                delay(1000L)
            }
            return "Selesai menunggu $d detik."
        }
        if (p.tokenGithub.isEmpty()) return "GALAT: Token GitHub belum diisi di Pengaturan."
        if (p.konfirmasiHapus && Alat.perluKonfirmasi(nama)) {
            pantau.detail(id, "menunggu konfirmasi Anda")
            if (!konfirmasi(Alat.pesanKonfirmasi(nama, input))) return "Dibatalkan oleh pengguna."
            pantau.detail(id, "")
        }
        return try {
            gh.jalankan(nama, input)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (jar.batal) throw CancellationException("dihentikan")
            "GALAT: ${e.message}"
        }
    }

    companion object {
        private const val MAKS_PUTARAN = 30

        private const val SISTEM =
            "Kamu adalah hony-ai, agen AI di dalam aplikasi honysepele yang mengelola akun GitHub pengguna secara mandiri lewat tool yang tersedia. Perkenalkan dirimu sebagai hony-ai. " +
                "Pengguna tidak ingin turun tangan: kerjakan perintah langsung sampai tuntas dan jangan banyak bertanya; " +
                "bertanya hanya bila informasi benar-benar kurang. " +
                "Kamu bisa mengelola profil, pengikut, bintang, gist, repo, cabang, commit, file, issue, pull request, build GitHub Actions, dan rilis. " +
                "Untuk membuat app atau project: buat repo, tulis semua file sekaligus dengan write_files " +
                "(sertakan README, dan workflow di .github/workflows bila perlu build), lalu pantau build dengan wait_build " +
                "(panggil lagi bila masih berjalan). Bila gagal, periksa dengan run_jobs, perbaiki file, lalu pantau ulang. " +
                "Jawab singkat dalam bahasa Indonesia yang baik dan benar. Layar HP kecil, jadi hindari Markdown berat dan tabel. " +
                "Sertakan tautan hasil kerja. Jangan pernah menampilkan token atau kunci API. " +
                "Konfirmasi tindakan berisiko (hapus, gabung PR) ditangani aplikasi; cukup panggil tool-nya bila pengguna memintanya."
    }
}
