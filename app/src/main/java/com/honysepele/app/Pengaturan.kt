package com.honysepele.app

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

class Pengaturan(context: Context) {

    private val c = context.applicationContext
    private val sp: SharedPreferences = c.getSharedPreferences("honysepele_pengaturan_v2", Context.MODE_PRIVATE)

    private fun rahasia(k: String) = Brankas.buka(c, sp.getString(k, "").orEmpty())
    private fun simpanRahasia(k: String, v: String) = sp.edit().putString(k, Brankas.tutup(c, v.trim())).apply()

    var kunciAi: String
        get() = rahasia("kunci_ai")
        set(v) = simpanRahasia("kunci_ai", v)

    var tokenGithub: String
        get() = rahasia("token_github")
        set(v) = simpanRahasia("token_github", v)

    /** Kode penyedia hasil deteksi otomatis dari kunci. */
    var penyedia: String
        get() = sp.getString("penyedia", "").orEmpty()
        set(v) { sp.edit().putString("penyedia", v).apply() }

    var model: String
        get() = sp.getString("model", "").orEmpty()
        set(v) { sp.edit().putString("model", v.trim()).apply() }

    var daftarModel: List<String>
        get() = try {
            val a = JSONArray(sp.getString("daftar_model", "[]"))
            List(a.length()) { a.getString(it) }
        } catch (e: Exception) {
            emptyList()
        }
        set(v) { sp.edit().putString("daftar_model", JSONArray(v).toString()).apply() }

    /** Hasil uji tiap model: "ok", "ragu" (kuota/server sibuk), atau "gagal". Model yang belum diuji tidak ada di sini. */
    var statusModel: Map<String, String>
        get() = try {
            val o = JSONObject(sp.getString("status_model", "{}"))
            val hasil = HashMap<String, String>()
            val it = o.keys()
            while (it.hasNext()) {
                val k = it.next()
                hasil[k] = o.optString(k)
            }
            hasil
        } catch (e: Exception) {
            emptyMap()
        }
        set(v) { sp.edit().putString("status_model", JSONObject(v).toString()).apply() }

    /** Animasi latar dan efek salju. Matikan untuk menghemat baterai. */
    var animasi: Boolean
        get() = sp.getBoolean("animasi", true)
        set(v) { sp.edit().putBoolean("animasi", v).apply() }

    var konfirmasiHapus: Boolean
        get() = sp.getBoolean("konfirmasi_hapus", true)
        set(v) { sp.edit().putBoolean("konfirmasi_hapus", v).apply() }

    var profil: ProfilGh?
        get() = ProfilGh.dari(sp.getString("profil", "").orEmpty())
        set(v) { sp.edit().putString("profil", v?.json()?.toString().orEmpty()).apply() }

    /** Model lain yang sudah lulus uji dan belum dicoba, dengan urutan pilihan penyedia. */
    fun cadangan(sudah: Set<String>): String? {
        val pen = Penyedia.kode(penyedia) ?: return null
        val ada = daftarModel.toSet()
        val layak = statusModel.filter { it.value == "ok" && it.key !in sudah && it.key in ada }.keys.toList()
        return pen.urutkan(layak).firstOrNull()
    }

    fun siapAi() = kunciAi.isNotEmpty() && model.isNotEmpty() && Penyedia.kode(penyedia) != null

    fun hapusAi() {
        sp.edit().remove("kunci_ai").remove("penyedia").remove("model").remove("daftar_model").remove("status_model").apply()
    }

    fun hapusGithub() {
        sp.edit().remove("token_github").remove("profil").apply()
    }
}

data class ProfilGh(
    val login: String,
    val nama: String,
    val avatar: String,
    val bio: String,
    val repo: Int,
    val pengikut: Int,
    val mengikuti: Int,
    val html: String,
    val lokasi: String,
    val perusahaan: String,
    val dibuat: String
) {
    fun json(): JSONObject = JSONObject()
        .put("login", login).put("nama", nama).put("avatar", avatar).put("bio", bio)
        .put("repo", repo).put("pengikut", pengikut).put("mengikuti", mengikuti)
        .put("html", html).put("lokasi", lokasi).put("perusahaan", perusahaan).put("dibuat", dibuat)

    val namaTampil: String get() = nama.ifBlank { login }

    companion object {
        fun dari(s: String): ProfilGh? = try {
            if (s.isBlank()) null else dari(JSONObject(s), true)
        } catch (e: Exception) {
            null
        }

        /** Dari JSON tersimpan (lokal = true) atau dari respons GitHub /user (lokal = false). */
        fun dari(j: JSONObject, lokal: Boolean): ProfilGh =
            if (lokal) ProfilGh(
                j.optString("login"), j.optString("nama"), j.optString("avatar"), j.optString("bio"),
                j.optInt("repo"), j.optInt("pengikut"), j.optInt("mengikuti"),
                j.optString("html"), j.optString("lokasi"), j.optString("perusahaan"), j.optString("dibuat")
            ) else ProfilGh(
                j.optString("login"),
                j.optString("name").takeIf { it != "null" }.orEmpty(),
                j.optString("avatar_url"),
                j.optString("bio").takeIf { it != "null" }.orEmpty(),
                j.optInt("public_repos") + j.optInt("total_private_repos"),
                j.optInt("followers"), j.optInt("following"),
                j.optString("html_url"),
                j.optString("location").takeIf { it != "null" }.orEmpty(),
                j.optString("company").takeIf { it != "null" }.orEmpty(),
                j.optString("created_at").take(10)
            )
    }
}
