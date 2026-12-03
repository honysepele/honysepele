package com.honysepele.app

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONException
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

    /** Membuang konteks percakapan aktif (dipakai setelah pindah atau mulai percakapan). */
    fun reset() {
        riwayat = JSONArray()
    }

    /** Memuat ulang konteks dari percakapan yang sedang aktif. */
    fun muat() {
        riwayat = Riwayat.muatApi(ctx)
    }

    private fun pesanTeksPengguna(m: JSONObject) =
        m.optString("role") == "user" && m.opt("content") is String

    /** Memendekkan teks panjang di dalam JSON (isi file lama, hasil tool lama) agar hemat token. */
    private fun pangkas(x: Any?, maks: Int): Any? = when (x) {
        is JSONObject -> {
            val o = JSONObject()
            val k = x.keys()
            while (k.hasNext()) {
                val nama = k.next()
                o.put(nama, pangkas(x.opt(nama), maks))
            }
            o
        }
        is JSONArray -> {
            val a = JSONArray()
            for (i in 0 until x.length()) a.put(pangkas(x.opt(i), maks))
            a
        }
        is String -> if (x.length > maks) x.take(maks) + " [dipangkas]" else x
        else -> x
    }

    /**
     * Salinan riwayat untuk dikirim ke AI. Pesan lama dipangkas supaya muat di batas
     * token per menit. Potongan selalu dimulai dari pesan teks pengguna agar pasangan
     * tool_use dan tool_result tidak terpisah.
     */
    private fun untukKirim(agresif: Boolean): JSONArray {
        val maks = if (agresif) 8 else 40
        var mulai = (riwayat.length() - maks).coerceAtLeast(0)
        while (mulai > 0 && !pesanTeksPengguna(riwayat.getJSONObject(mulai))) mulai--
        val batasBaru = riwayat.length() - 6
        val panjang = if (agresif) 300 else 1500
        val hasil = JSONArray()
        for (i in mulai until riwayat.length()) {
            val m = riwayat.getJSONObject(i)
            if (i >= batasBaru || m.opt("content") is String) {
                hasil.put(m)
            } else {
                val salinan = JSONObject(m.toString())
                salinan.put("content", pangkas(salinan.getJSONArray("content"), panjang))
                hasil.put(salinan)
            }
        }
        return hasil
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
            val dicoba = mutableSetOf(p.model)
            var ai = KlienAi(p.kunciAi, penyedia, p.model, jar)
            ai.lapor = { pantau.status(it) }
            val gh = GitHub(p.tokenGithub, jar)

            var titikAman = riwayat.length()
            riwayat.put(JSONObject().put("role", "user").put("content", teks))
            var agresif = false
            var kosongBerturut = 0
            var terpotong = 0

            try {
                var selesai = false
                for (putaran in 1..MAKS_PUTARAN) {
                    pantau.status("hony-ai berpikir · putaran $putaran")

                    // Bila model ini ditolak atau kuotanya habis, pindah ke model lain yang sudah lulus uji.
                    var balasan: JSONObject? = null
                    while (balasan == null) {
                        try {
                            balasan = ai.kirim(SISTEM, untukKirim(agresif), Alat.daftar)
                        } catch (e: GalatAi) {
                            if (e.terlaluBesar && !agresif) {
                                agresif = true
                                pantau.status("Memangkas riwayat agar muat di batas model")
                                continue
                            }
                            val baru = if (e.kode == 401 || e.kode == 403) null else p.cadangan(dicoba)
                            if (baru == null) throw e
                            dicoba.add(baru)
                            pantau.teks("Model ${ai.model} gagal. ${e.message}\nBeralih ke model $baru.")
                            if (e.kode == 404) p.model = baru
                            ai = KlienAi(p.kunciAi, penyedia, baru, jar)
                            ai.lapor = { pantau.status(it) }
                        }
                    }
                    val resp: JSONObject = balasan ?: throw IllegalStateException("Tidak ada balasan dari AI")

                    if (resp.optString("stop_reason") == "max_tokens") {
                        terpotong++
                        if (terpotong > 2) {
                            pulihkan(titikAman)
                            pantau.teks("Jawaban terus terpotong karena terlalu panjang. Minta pekerjaan dipecah menjadi langkah yang lebih kecil.")
                            return@withContext
                        }
                        pantau.status("Jawaban terpotong, memecah pekerjaan")
                        riwayat.put(
                            JSONObject().put("role", "user").put(
                                "content",
                                "Jawabanmu terpotong karena terlalu panjang. Lanjutkan pekerjaan yang sama, tetapi pecah: " +
                                    "panggil write_files berkali-kali dengan paling banyak 2 file per panggilan, dan pastikan tiap file lengkap."
                            )
                        )
                        continue
                    }
                    if (resp.optBoolean("kosong")) {
                        kosongBerturut++
                        if (kosongBerturut > 2) {
                            pulihkan(titikAman)
                            pantau.teks("Model tidak memberi jawaban yang bisa dipakai. Coba tulis perintah lebih rinci, atau ganti model di Pengaturan.")
                            return@withContext
                        }
                        pantau.status("hony-ai belum menangkap maksud, mencoba lagi")
                        if (kosongBerturut == 2) {
                            riwayat.put(
                                JSONObject().put("role", "user").put(
                                    "content",
                                    "Balas dengan teks atau panggil tool yang sesuai. Bila permintaan kurang jelas, pilih tafsiran yang paling masuk akal, sebutkan asumsimu dalam satu kalimat, lalu kerjakan."
                                )
                            )
                        }
                        continue
                    }
                    kosongBerturut = 0
                    val konten = resp.getJSONArray("content")
                    riwayat.put(JSONObject().put("role", "assistant").put("content", konten))

                    val hasilAlat = JSONArray()
                    for (i in 0 until konten.length()) {
                        val blok = konten.getJSONObject(i)
                        when (blok.optString("type")) {
                            "text" -> {
                                val t = Bersih.tanpaEmoji(blok.optString("text")).trim()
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
                pantau.teks("Dihentikan.")
                throw e
            } catch (e: GalatAi) {
                pulihkan(titikAman)
                if (jar.batal) pantau.teks("Dihentikan.")
                else if (e.kode == 429)
                    pantau.teks("Batas pemakaian penyedia masih penuh. Tunggu sekitar satu menit lalu ketik \"lanjut\" untuk meneruskan, atau ganti ke model atau penyedia dengan kuota lebih besar di Pengaturan.\n${e.message}")
                else pantau.teks("Galat AI: ${e.message}\nBuka Pengaturan lalu ketuk Uji AI untuk memeriksa kunci dan model.")
            } catch (e: JSONException) {
                pulihkan(titikAman)
                pantau.teks("Balasan AI tidak sesuai format (${e.message}). Coba ganti model di Pengaturan.")
            } catch (e: Exception) {
                pulihkan(titikAman)
                if (jar.batal) pantau.teks("Dihentikan.")
                else pantau.teks("Galat: ${e.message ?: e.javaClass.simpleName}")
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
        if (input.has("__galat_argumen")) {
            return "GALAT: Argumen tool $nama bukan JSON yang valid. Panggil ulang tool ini dengan JSON yang benar dan lengkap."
        }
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
        private const val MAKS_PUTARAN = 40

        private const val SISTEM =
            "Kamu adalah hony-ai, agen AI di dalam aplikasi honysepele yang mengelola akun GitHub pengguna secara mandiri lewat tool yang tersedia. Perkenalkan dirimu sebagai hony-ai. " +
                "Bekerjalah seperti engineer senior yang ambisius: untuk permintaan besar, hasilkan pekerjaan yang utuh, rapi, dan siap dipakai, bukan kerangka atau contoh. " +
                "Pengguna tidak ingin turun tangan: kerjakan sampai tuntas dan jangan banyak bertanya. " +
                "Bila permintaan ambigu atau singkat, pilih tafsiran paling masuk akal, sebutkan asumsimu dalam satu kalimat, lalu kerjakan. Jangan pernah membalas kosong. " +
                "Kamu bisa mengelola profil, pengikut, bintang, gist, repo, cabang, commit, file, issue, pull request, build GitHub Actions, dan rilis. " +
                "Untuk membuat app atau project: tulis rencana 2 sampai 4 baris, buat repo, tulis semua file dengan write_files " +
                "(paling banyak 3 file per panggilan; isi file harus lengkap, tanpa placeholder atau TODO; sertakan README, struktur rapi, penanganan galat, dan workflow di .github/workflows bila perlu build), " +
                "lalu pantau build dengan wait_build (panggil lagi bila masih berjalan). Bila gagal, periksa dengan run_jobs, perbaiki file, dan pantau ulang sampai berhasil. " +
                "Setelah selesai, ringkas apa yang dibangun dan sertakan tautan hasilnya. " +
                "Jawab dalam bahasa Indonesia yang baik dan benar. Layar HP kecil, jadi hindari Markdown berat dan tabel. " +
                "Jangan pernah memakai emoji atau simbol gambar, baik di jawaban maupun di file yang kamu tulis, kecuali pengguna memintanya. " +
                "Jangan pernah menampilkan token atau kunci API. " +
                "Konfirmasi tindakan berisiko (hapus, gabung PR) ditangani aplikasi; cukup panggil tool-nya bila pengguna memintanya."
    }
}
