package com.honysepele.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicInteger

/** Hasil uji satu model. [http] adalah kode HTTP galat (0 = koneksi, 200 = tersambung tetapi perilaku salah). */
class HasilUji(val model: String, val lulus: Boolean, val pesan: String, val http: Int = 0) {
    /** Gagal karena kuota, server sibuk, atau jaringan: belum tentu modelnya yang salah. */
    val tidakPasti: Boolean get() = !lulus && (http == 429 || http == 408 || http >= 500 || http == 0)

    /** "ok", "ragu", atau "gagal": bentuk yang disimpan di Pengaturan. */
    fun label(): String = if (lulus) "ok" else if (tidakPasti) "ragu" else "gagal"
}

/**
 * Menguji model dengan panggilan sungguhan lewat KlienAi yang sama dengan agen:
 * putaran 1 meminta model memanggil tool, putaran 2 mengirim hasil tool kembali.
 * Model hanya dianggap lulus bila kedua putaran berhasil. Ini yang membedakan
 * "model ada di daftar" dengan "model benar-benar bisa dipakai agen".
 */
object UjiAi {

    private const val SISTEM = "Kamu sedang diuji. Patuhi perintah pengguna dengan memanggil tool yang diminta."

    private val alatUji: JSONArray = JSONArray().put(
        JSONObject()
            .put("name", "cek_koneksi")
            .put("description", "Dipanggil untuk menguji koneksi. Isi parameter kata dengan teks yang diminta.")
            .put(
                "input_schema",
                JSONObject()
                    .put("type", "object")
                    .put("properties", JSONObject().put("kata", JSONObject().put("type", "string")))
                    .put("required", JSONArray().put("kata"))
            )
    )

    fun coba(jar: Jaringan, kunci: String, pen: Penyedia, model: String): HasilUji {
        try {
            val ai = KlienAi(kunci, pen, model, jar, 400)
            val pesan = JSONArray().put(
                JSONObject().put("role", "user").put("content", "Panggil tool cek_koneksi dengan kata \"siap\".")
            )
            val r1 = ai.kirim(SISTEM, pesan, alatUji)
            val konten = r1.getJSONArray("content")
            var idPanggilan = ""
            for (i in 0 until konten.length()) {
                val b = konten.getJSONObject(i)
                if (b.optString("type") == "tool_use") {
                    idPanggilan = b.getString("id")
                    break
                }
            }
            if (idPanggilan.isEmpty()) {
                return HasilUji(model, false, "Model menjawab dengan teks saja dan tidak memanggil tool. Agen butuh model yang bisa memanggil tool.", 200)
            }
            pesan.put(JSONObject().put("role", "assistant").put("content", konten))
            pesan.put(
                JSONObject().put("role", "user").put(
                    "content",
                    JSONArray().put(
                        JSONObject()
                            .put("type", "tool_result")
                            .put("tool_use_id", idPanggilan)
                            .put("content", "Tool berhasil: koneksi baik.")
                    )
                )
            )
            ai.kirim(SISTEM, pesan, alatUji)
            return HasilUji(model, true, "Lulus uji tool dua putaran", 200)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val g = e as? GalatAi
            return HasilUji(model, false, e.message ?: e.javaClass.simpleName, g?.kode ?: -1)
        }
    }

    /**
     * Menguji berurutan sampai ada model yang lulus. Berhenti lebih awal bila kunci ditolak
     * (401/403), sebab model lain pasti ikut ditolak. Mengembalikan pasangan (yang lulus, semua hasil).
     */
    suspend fun pertamaLulus(
        klien: OkHttpClient,
        kunci: String,
        pen: Penyedia,
        urut: List<String>,
        maks: Int,
        kabar: (Int, Int, String) -> Unit
    ): Pair<HasilUji?, List<HasilUji>> {
        val semua = mutableListOf<HasilUji>()
        val kandidat = urut.take(maks)
        for ((i, m) in kandidat.withIndex()) {
            kabar(i + 1, kandidat.size, m)
            val h = withContext(Dispatchers.IO) { coba(Jaringan(klien), kunci, pen, m) }
            semua.add(h)
            if (h.lulus) return Pair(h, semua)
            if (h.http == 401 || h.http == 403) return Pair(null, semua)
        }
        return Pair(null, semua)
    }

    /** Menguji banyak model sekaligus (3 paralel). [kabar] dipanggil di thread utama tiap satu selesai. */
    suspend fun ujiBanyak(
        klien: OkHttpClient,
        kunci: String,
        pen: Penyedia,
        daftar: List<String>,
        kabar: (Int, Int, HasilUji) -> Unit
    ): List<HasilUji> = coroutineScope {
        val gerbang = Semaphore(3)
        val hitung = AtomicInteger(0)
        val tugas = daftar.map { m ->
            async(Dispatchers.IO) {
                val h = gerbang.withPermit { coba(Jaringan(klien), kunci, pen, m) }
                val n = hitung.incrementAndGet()
                withContext(Dispatchers.Main) { kabar(n, daftar.size, h) }
                h
            }
        }
        tugas.awaitAll()
    }
}
