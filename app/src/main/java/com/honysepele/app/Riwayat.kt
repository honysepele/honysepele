package com.honysepele.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

const val PENGGUNA = 0
const val AI = 1
const val ALAT_PESAN = 2

data class Pesan(val peran: Int, val teks: String)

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
            // abaikan: riwayat hanya pelengkap
        }
    }

    fun muatUi(c: Context): MutableList<Pesan> {
        val hasil = mutableListOf<Pesan>()
        try {
            val a = JSONArray(berkas(c, "riwayat_ui.json").readText())
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                hasil.add(Pesan(o.getInt("p"), o.getString("t")))
            }
        } catch (e: Exception) {
            // belum ada riwayat
        }
        return hasil
    }

    fun simpanUi(c: Context, daftar: List<Pesan>) {
        try {
            val a = JSONArray()
            daftar.takeLast(200).forEach { a.put(JSONObject().put("p", it.peran).put("t", it.teks)) }
            berkas(c, "riwayat_ui.json").writeText(a.toString())
        } catch (e: Exception) {
            // abaikan
        }
    }

    fun hapusUi(c: Context) {
        berkas(c, "riwayat_ui.json").delete()
    }
}
