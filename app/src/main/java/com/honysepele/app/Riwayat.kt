package com.honysepele.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

const val PENGGUNA = 0
const val AI = 1
const val PROSES = 2

const val S_JALAN = 0
const val S_OK = 1
const val S_GAGAL = 2
const val S_BATAL = 3

/** Satu baris di chat. Untuk PROSES, status/mulai/selesai dipakai oleh tampilan live. */
class Pesan(
    val peran: Int,
    var teks: String,
    var status: Int = S_OK,
    var mulai: Long = 0L,
    var selesai: Long = 0L,
    var detail: String = ""
) {
    fun durasiDetik(): Long {
        val akhir = if (status == S_JALAN) System.currentTimeMillis() else selesai
        return ((akhir - mulai).coerceAtLeast(0)) / 1000
    }
}

/** Satu percakapan di daftar riwayat. */
class InfoSesi(val id: String, var judul: String, var waktu: Long)

/**
 * Penyimpanan riwayat. Setiap percakapan punya dua berkas: tampilan (ui_ID.json)
 * dan konteks AI (api_ID.json). Daftar percakapan ada di sesi.json.
 * Fungsi muat/simpan selalu bekerja pada percakapan yang sedang aktif.
 */
object Riwayat {

    private const val INDEKS = "sesi.json"
    private const val MAKS_SESI = 50

    private class Indeks(var aktif: String, val daftar: MutableList<InfoSesi>)

    private fun berkas(c: Context, nama: String) = File(c.filesDir, nama)

    private fun idBaru(daftar: List<InfoSesi>): String {
        var id = "s" + System.currentTimeMillis()
        while (daftar.any { it.id == id }) id += "x"
        return id
    }

    private fun judulDari(teks: String): String {
        val satu = teks.replace('\n', ' ').replace(Regex("\\s+"), " ").trim()
        return if (satu.length > 48) satu.take(48).trimEnd() + "..." else satu
    }

    private fun bacaUi(f: File): MutableList<Pesan> {
        val hasil = mutableListOf<Pesan>()
        try {
            val a = JSONArray(f.readText())
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                var s = o.optInt("s", S_OK)
                if (s == S_JALAN) s = S_BATAL
                val d = o.optLong("d", 0L)
                hasil.add(Pesan(o.getInt("p"), o.getString("t"), s, 0L, d))
            }
        } catch (e: Exception) {
            // belum ada riwayat
        }
        return hasil
    }

    private fun tulisIndeks(c: Context, x: Indeks) {
        try {
            val a = JSONArray()
            x.daftar.forEach {
                a.put(JSONObject().put("id", it.id).put("judul", it.judul).put("waktu", it.waktu))
            }
            berkas(c, INDEKS).writeText(JSONObject().put("aktif", x.aktif).put("daftar", a).toString())
        } catch (e: Exception) {
            // abaikan
        }
    }

    @Synchronized
    private fun baca(c: Context): Indeks {
        val f = berkas(c, INDEKS)
        if (f.exists()) {
            try {
                val o = JSONObject(f.readText())
                val a = o.getJSONArray("daftar")
                val daftar = mutableListOf<InfoSesi>()
                for (i in 0 until a.length()) {
                    val s = a.getJSONObject(i)
                    daftar.add(InfoSesi(s.getString("id"), s.optString("judul"), s.optLong("waktu")))
                }
                var aktif = o.optString("aktif")
                if (daftar.none { it.id == aktif }) {
                    aktif = idBaru(daftar)
                    daftar.add(InfoSesi(aktif, "", System.currentTimeMillis()))
                }
                return Indeks(aktif, daftar)
            } catch (e: Exception) {
                // indeks rusak: dibuat ulang di bawah
            }
        }
        // Pertama kali: pindahkan riwayat lama (satu percakapan) menjadi percakapan pertama.
        val daftar = mutableListOf<InfoSesi>()
        val id = idBaru(daftar)
        var judul = ""
        val lamaUi = berkas(c, "riwayat_ui.json")
        if (lamaUi.exists()) {
            val pesan = bacaUi(lamaUi)
            judul = pesan.firstOrNull { it.peran == PENGGUNA }?.let { judulDari(it.teks) }.orEmpty()
            lamaUi.renameTo(berkas(c, "ui_$id.json"))
            berkas(c, "riwayat_api.json").let { if (it.exists()) it.renameTo(berkas(c, "api_$id.json")) }
        }
        daftar.add(InfoSesi(id, judul, if (lamaUi.exists()) lamaUi.lastModified() else System.currentTimeMillis()))
        val x = Indeks(id, daftar)
        tulisIndeks(c, x)
        return x
    }

    private fun hapusBerkas(c: Context, id: String) {
        berkas(c, "ui_$id.json").delete()
        berkas(c, "api_$id.json").delete()
    }

    // ---------- Daftar percakapan ----------

    @Synchronized
    fun aktif(c: Context): String = baca(c).aktif

    /** Percakapan yang sudah berisi pesan pengguna, terbaru dulu. */
    @Synchronized
    fun daftarSesi(c: Context): List<InfoSesi> =
        baca(c).daftar.filter { it.judul.isNotEmpty() }.sortedByDescending { it.waktu }

    /** Mulai percakapan baru. Percakapan aktif yang masih kosong dipakai ulang. */
    @Synchronized
    fun baru(c: Context) {
        val x = baca(c)
        val sekarang = x.daftar.firstOrNull { it.id == x.aktif }
        if (sekarang != null && sekarang.judul.isEmpty()) {
            hapusBerkas(c, sekarang.id)
            return
        }
        val id = idBaru(x.daftar)
        x.daftar.add(InfoSesi(id, "", System.currentTimeMillis()))
        x.aktif = id
        // batasi jumlah percakapan tersimpan
        val berisi = x.daftar.filter { it.judul.isNotEmpty() }.sortedBy { it.waktu }
        var lebih = berisi.size - MAKS_SESI
        for (s in berisi) {
            if (lebih <= 0) break
            hapusBerkas(c, s.id)
            x.daftar.remove(s)
            lebih--
        }
        tulisIndeks(c, x)
    }

    @Synchronized
    fun pilih(c: Context, id: String) {
        val x = baca(c)
        if (x.daftar.none { it.id == id }) return
        // percakapan kosong yang ditinggalkan dibuang
        val lama = x.daftar.firstOrNull { it.id == x.aktif }
        if (lama != null && lama.id != id && lama.judul.isEmpty()) {
            hapusBerkas(c, lama.id)
            x.daftar.remove(lama)
        }
        x.aktif = id
        tulisIndeks(c, x)
    }

    /** Menghapus satu percakapan. Mengembalikan true bila itu percakapan yang sedang aktif. */
    @Synchronized
    fun hapusSesi(c: Context, id: String): Boolean {
        val x = baca(c)
        val aktif = x.aktif == id
        hapusBerkas(c, id)
        x.daftar.removeAll { it.id == id }
        if (aktif) {
            val baru = idBaru(x.daftar)
            x.daftar.add(InfoSesi(baru, "", System.currentTimeMillis()))
            x.aktif = baru
        }
        tulisIndeks(c, x)
        return aktif
    }

    /** Menghapus seluruh riwayat percakapan. */
    @Synchronized
    fun hapusSemua(c: Context) {
        val x = baca(c)
        x.daftar.forEach { hapusBerkas(c, it.id) }
        x.daftar.clear()
        val baru = idBaru(x.daftar)
        x.daftar.add(InfoSesi(baru, "", System.currentTimeMillis()))
        x.aktif = baru
        tulisIndeks(c, x)
    }

    @Synchronized
    private fun ada(c: Context, id: String) = baca(c).daftar.any { it.id == id }

    // ---------- Konteks AI ----------

    fun muatApi(c: Context): JSONArray = muatApi(c, aktif(c))

    fun muatApi(c: Context, id: String): JSONArray = try {
        JSONArray(berkas(c, "api_$id.json").readText())
    } catch (e: Exception) {
        JSONArray()
    }

    fun simpanApi(c: Context, a: JSONArray) = simpanApi(c, aktif(c), a)

    /** Percakapan yang sudah dihapus tidak ditulis ulang. */
    @Synchronized
    fun simpanApi(c: Context, id: String, a: JSONArray) {
        try {
            if (!ada(c, id)) return
            berkas(c, "api_$id.json").writeText(a.toString())
        } catch (e: Exception) {
            // riwayat hanya pelengkap
        }
    }

    // ---------- Tampilan ----------

    fun muatUi(c: Context): MutableList<Pesan> = muatUi(c, aktif(c))

    fun muatUi(c: Context, id: String): MutableList<Pesan> = bacaUi(berkas(c, "ui_$id.json"))

    fun simpanUi(c: Context, daftar: List<Pesan>) = simpanUi(c, aktif(c), daftar)

    @Synchronized
    fun simpanUi(c: Context, id: String, daftar: List<Pesan>) {
        try {
            val x = baca(c)
            val info = x.daftar.firstOrNull { it.id == id } ?: return
            val a = JSONArray()
            daftar.toList().takeLast(300).forEach {
                val d = if (it.status == S_JALAN) 0L else (it.selesai - it.mulai).coerceAtLeast(0)
                a.put(JSONObject().put("p", it.peran).put("t", it.teks).put("s", it.status).put("d", d))
            }
            berkas(c, "ui_$id.json").writeText(a.toString())
            val pertama = daftar.firstOrNull { it.peran == PENGGUNA }
            info.judul = if (pertama != null) judulDari(pertama.teks) else ""
            if (info.judul.isNotEmpty()) info.waktu = System.currentTimeMillis()
            tulisIndeks(c, x)
        } catch (e: Exception) {
            // abaikan
        }
    }
}
