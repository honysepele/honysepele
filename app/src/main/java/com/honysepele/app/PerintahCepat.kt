package com.honysepele.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class ItemPerintah(val label: String, val teks: String)

/**
 * Tombol pintas yang bisa diubah pengguna. Perintah yang berakhir dengan spasi hanya diisikan
 * ke kolom ketik (untuk dilengkapi), sedangkan yang lain langsung dikirim ke hony-ai.
 */
object PerintahCepat {

    private val BAWAAN = listOf(
        ItemPerintah("Repo saya", "Tampilkan semua repo saya, urut dari yang terbaru, dengan ringkasan singkat."),
        ItemPerintah("Cek build", "Cek build terakhir di repo saya yang paling baru. Jika gagal, baca log-nya dengan get_build_log, temukan akar masalah, perbaiki filenya, lalu pantau build baru sampai berhasil."),
        ItemPerintah("Issue terbuka", "Tampilkan issue terbuka di repo-repo saya dan ringkas mana yang paling mendesak."),
        ItemPerintah("Aktivitas", "Ringkas aktivitas akun GitHub saya minggu ini: commit, issue, dan build."),
        ItemPerintah("Rapikan README", "Periksa README di repo saya yang paling baru. Jika kurang lengkap, perbaiki lalu commit."),
        ItemPerintah("Buat repo", "Buat repo baru bernama ")
    )

    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("honysepele_cepat", Context.MODE_PRIVATE)

    fun daftar(c: Context): List<ItemPerintah> {
        val s = sp(c).getString("daftar", null) ?: return BAWAAN
        return try {
            val a = JSONArray(s)
            List(a.length()) {
                val o = a.getJSONObject(it)
                ItemPerintah(o.getString("l"), o.getString("t"))
            }
        } catch (e: Exception) {
            BAWAAN
        }
    }

    private fun simpan(c: Context, d: List<ItemPerintah>) {
        val a = JSONArray()
        for (x in d) a.put(JSONObject().put("l", x.label).put("t", x.teks))
        sp(c).edit().putString("daftar", a.toString()).apply()
    }

    fun tambah(c: Context, teks: String) {
        val rapi = teks.replace('\n', ' ').trim()
        val label = if (rapi.length > 22) rapi.take(21).trimEnd() + "…" else rapi
        simpan(c, daftar(c) + ItemPerintah(label, teks.trim()))
    }

    fun hapus(c: Context, indeks: Int) {
        val d = daftar(c).toMutableList()
        if (indeks in d.indices) {
            d.removeAt(indeks)
            simpan(c, d)
        }
    }

    fun reset(c: Context) {
        sp(c).edit().remove("daftar").apply()
    }
}
