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

class Agen(context: Context, private val sesiId: String) {

    private val ctx = context.applicationContext
    private val jar = Jaringan(
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    )
    private var riwayat: JSONArray = Riwayat.muatApi(ctx, sesiId)
    private var urutan = 0

    // Disiplin perbaikan build: 0 bebas, 1 wajib baca log, 2 wajib perbaiki file sebelum memantau lagi.
    private var fase = 0
    private var gagalBuild = 0
    private val hitung = HashMap<String, Int>()

    /** Mengosongkan konteks AI (dipakai saat chat dibersihkan). */
    fun reset() {
        riwayat = JSONArray()
        fase = 0
        gagalBuild = 0
        hitung.clear()
        Riwayat.simpanApi(ctx, sesiId, riwayat)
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
            fun buat(model: String): KlienAi {
                val k = KlienAi(p.kunciAi, penyedia, model, jar)
                k.lapor = { pantau.status(it) }
                k.cepatGantiModel = p.cadangan(dicoba) != null
                return k
            }
            var ai = buat(p.model)
            hitung.clear()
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
                    var formatGalat = 0
                    while (balasan == null) {
                        try {
                            balasan = ai.kirim(SISTEM, untukKirim(agresif), Alat.daftar)
                        } catch (e: JSONException) {
                            if (++formatGalat > 2) throw e
                            pantau.status("Balasan model tidak terbaca, mengulang")
                        } catch (e: GalatAi) {
                            if (e.terlaluBesar && !agresif) {
                                agresif = true
                                pantau.status("Memangkas riwayat agar muat di batas model")
                                continue
                            }
                            val baru = if (e.kode == 401 || e.kode == 403) null else p.cadangan(dicoba)
                            if (baru == null) throw e
                            dicoba.add(baru)
                            pantau.status("Model ${ai.model} sibuk, beralih ke $baru")
                            if (e.kode == 404) p.model = baru
                            ai = buat(baru)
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
                                val ok = !hasil.startsWith("GALAT") && !hasil.startsWith("GAGAL") && !hasil.startsWith("Dibatalkan") && !hasil.startsWith("DITOLAK")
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
                Riwayat.simpanApi(ctx, sesiId, riwayat)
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
        val tolak = periksaDisiplin(nama, input)
        if (tolak != null) return tolak
        if (p.konfirmasiHapus && Alat.perluKonfirmasi(nama)) {
            pantau.detail(id, "menunggu konfirmasi Anda")
            if (!konfirmasi(Alat.pesanKonfirmasi(nama, input))) return "Dibatalkan oleh pengguna."
            pantau.detail(id, "")
        }
        return try {
            sesudah(nama, gh.jalankan(nama, input))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (jar.batal) throw CancellationException("dihentikan")
            "GALAT: ${e.message}"
        }
    }

    private val POLLING = setOf("wait_build", "tunggu")

    /** Mencegah AI mengulang panggilan yang sama atau memantau build gagal tanpa memperbaiki. */
    private fun periksaDisiplin(nama: String, input: JSONObject): String? {
        if (fase == 1 && nama in setOf("wait_build", "run_workflow", "rerun_workflow")) {
            return "DITOLAK: build sebelumnya gagal dan log-nya belum dibaca. Panggil get_build_log, cari akar masalah dari baris galat pertama, " +
                "baca file terkait dengan read_file, perbaiki dengan edit_file atau write_files, baru pantau build lagi."
        }
        if (fase == 2 && nama in setOf("wait_build", "run_workflow")) {
            return "DITOLAK: log sudah dibaca tetapi belum ada perbaikan. Ubah file penyebab galat dengan edit_file atau write_files dulu. " +
                "Memantau atau menjalankan ulang tanpa perubahan akan gagal dengan galat yang sama."
        }
        if (nama !in POLLING) {
            val kunci = nama + input.toString()
            val n = (hitung[kunci] ?: 0) + 1
            hitung[kunci] = n
            if (n >= 3) {
                return "DITOLAK: panggilan $nama yang identik sudah dilakukan $n kali dan hasilnya tidak berubah. Ubah pendekatan: " +
                    "baca bagian lain, ubah argumen, atau perbaiki file penyebabnya."
            }
        }
        return null
    }

    private fun arahan(n: Int): String = when {
        n == 1 -> "Langkah wajib berikutnya: get_build_log, temukan baris galat pertama, read_file file terkait, lalu perbaiki dengan edit_file atau write_files."
        n == 2 -> "Perbaikan pertama belum berhasil. Jangan menebak: baca log baru dan bandingkan dengan galat sebelumnya. Bila galatnya sama, perbaikanmu tidak mengenai akar masalah."
        n < 6 -> "Sudah $n kali gagal. Ubah pendekatan: sederhanakan project (kurangi dependensi dan fitur), pakai konfigurasi yang terbukti (JDK 17, Gradle 8.9, AGP 8.5.2, compileSdk 34), dan hapus kode yang menyebabkan galat."
        else -> "Sudah $n kali gagal. Hentikan percobaan, lalu jelaskan jujur kepada pengguna penyebab galatnya dan apa saja yang sudah dicoba."
    }

    /** Memperbarui disiplin perbaikan sesuai hasil tool. */
    private fun sesudah(nama: String, hasil: String): String {
        when (nama) {
            "write_files", "edit_file", "delete_file" -> if (!hasil.startsWith("GALAT") && !hasil.contains("GAGAL ")) {
                fase = 0
                hitung.clear()
            }
            "get_build_log" -> if (fase == 1 && !hasil.startsWith("GALAT")) {
                fase = if (hasil.startsWith("Tidak ada job gagal") || hasil.startsWith("Belum ada build")) 0 else 2
            }
            "run_workflow", "rerun_workflow" -> if (!hasil.startsWith("GALAT")) fase = 0
            "wait_build" -> {
                if (hasil.contains("\"conclusion\":\"failure\"") || hasil.contains("\"conclusion\":\"timed_out\"")) {
                    gagalBuild++
                    fase = 1
                    return hasil + "\n\n" + arahan(gagalBuild)
                }
                if (hasil.contains("\"conclusion\":\"success\"")) {
                    gagalBuild = 0
                    fase = 0
                }
            }
        }
        return hasil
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
                "lalu pantau build dengan wait_build (panggil lagi bila masih berjalan). " +
                "PERBAIKAN BUILD (wajib): bila build gagal, jangan mengulang pemantauan atau menjalankan ulang tanpa perubahan. Urutannya: " +
                "(1) get_build_log, (2) tentukan akar masalah dari baris galat pertama, (3) read_file file yang terkait, " +
                "(4) perbaiki dengan edit_file untuk perubahan kecil atau write_files untuk file baru, (5) pantau lagi dengan wait_build. " +
                "Perbaiki semua galat yang terlihat sekaligus. Bila galat yang sama muncul lagi, perbaikanmu salah sasaran: baca ulang log dan ubah pendekatan. " +
                "Bila ragu, sederhanakan project. Tulis satu kalimat singkat tentang penyebab dan perbaikannya sebelum mengubah file. " +
                "Workflow build wajib memuat on push dan workflow_dispatch, serta concurrency dengan cancel-in-progress true. " +
                "Untuk project Android: JDK 17, gradle/actions/setup-gradle dengan gradle-version 8.9, perintah gradle assembleDebug --no-daemon (jangan pakai gradlew kecuali wrapper ikut ditulis), " +
                "plugin com.android.application 8.5.2 dan kotlin android 1.9.24, compileSdk 34, namespace di app/build.gradle.kts, gradle.properties berisi android.useAndroidX=true, " +
                "dan semua resource yang dirujuk (ikon, tema, string, layout) harus benar-benar ada. " +
                "Setelah selesai, ringkas apa yang dibangun dan sertakan tautan hasilnya. " +
                "Jawab dalam bahasa Indonesia yang baik dan benar. Layar HP kecil, jadi hindari Markdown berat dan tabel. " +
                "Jangan pernah memakai emoji atau simbol gambar, baik di jawaban maupun di file yang kamu tulis, kecuali pengguna memintanya. " +
                "Jangan pernah menampilkan token atau kunci API. " +
                "Konfirmasi tindakan berisiko (hapus, gabung PR) ditangani aplikasi; cukup panggil tool-nya bila pengguna memintanya."
    }
}
