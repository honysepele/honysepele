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

object Riwayat {

    private fun berkas(c: Context, nama: String) = File(c.filesDir, nama)

    fun muatApi(c: Context): JSONArray = try {
        JSONArray(berkas(c, "riwayat_api.json").readText())
    } catch (e: Exception) {
        JSONArray()
    }

    fun simpanApi(c: Context, a: JSONArray) {
        try {
            berkas(c, "riwayat_api.json").writeText(a.toString())
        } catch (e: Exception) {
            // riwayat hanya pelengkap
        }
    }

    fun muatUi(c: Context): MutableList<Pesan> {
        val hasil = mutableListOf<Pesan>()
        try {
            val a = JSONArray(berkas(c, "riwayat_ui.json").readText())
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

    fun simpanUi(c: Context, daftar: List<Pesan>) {
        try {
            val a = JSONArray()
            daftar.takeLast(200).forEach {
                val d = if (it.status == S_JALAN) 0L else (it.selesai - it.mulai).coerceAtLeast(0)
                a.put(JSONObject().put("p", it.peran).put("t", it.teks).put("s", it.status).put("d", d))
            }
            berkas(c, "riwayat_ui.json").writeText(a.toString())
        } catch (e: Exception) {
            // abaikan
        }
    }

    fun hapusUi(c: Context) {
        berkas(c, "riwayat_ui.json").delete()
    }
}
