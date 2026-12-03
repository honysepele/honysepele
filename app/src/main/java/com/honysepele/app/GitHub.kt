package com.honysepele.app

import android.net.Uri
import android.util.Base64
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

class GitHub(private val token: String, private val http: OkHttpClient) {

    private val tipe = "application/json; charset=utf-8".toMediaType()
    private var login: String? = null

    private class Respons(val kode: Int, val isi: String) {
        val ok: Boolean get() = kode in 200..299
    }

    private fun panggil(metode: String, jalur: String, badan: JSONObject? = null): Respons {
        val rb = badan?.toString()?.toRequestBody(tipe)
        val b = Request.Builder()
            .url("https://api.github.com$jalur")
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
        when (metode) {
            "GET" -> b.get()
            "DELETE" -> if (rb != null) b.delete(rb) else b.delete()
            else -> b.method(metode, rb ?: "".toRequestBody(tipe))
        }
        http.newCall(b.build()).execute().use { r ->
            return Respons(r.code, r.body?.string().orEmpty())
        }
    }

    private fun galat(r: Respons) = "GALAT HTTP ${r.kode}: ${r.isi.take(400)}"

    private fun pemilik(): String {
        login?.let { return it }
        val r = panggil("GET", "/user")
        if (!r.ok) throw IOException(galat(r))
        val nama = JSONObject(r.isi).getString("login")
        login = nama
        return nama
    }

    private fun namaLengkap(repo: String): String =
        if (repo.contains("/")) repo else "${pemilik()}/$repo"

    private fun jalurIsi(fn: String, path: String, ref: String): String {
        var jalur = "/repos/$fn/contents/${Uri.encode(path, "/")}"
        if (ref.isNotEmpty()) jalur += "?ref=${Uri.encode(ref)}"
        return jalur
    }

    fun jalankan(nama: String, i: JSONObject): String = when (nama) {
        "get_account" -> akun()
        "list_repos" -> daftarRepo()
        "create_repo" -> buatRepo(i)
        "update_repo" -> ubahRepo(i)
        "delete_repo" -> hapusRepo(i)
        "list_files" -> daftarFile(i)
        "read_file" -> bacaFile(i)
        "write_files" -> tulisBanyak(i)
        "delete_file" -> hapusFile(i)
        "list_workflow_runs" -> daftarBuild(i)
        "run_workflow" -> jalankanBuild(i)
        "latest_release" -> rilisTerbaru(i)
        else -> "Tool tidak dikenal: $nama"
    }

    private fun akun(): String {
        val r = panggil("GET", "/user")
        if (!r.ok) return galat(r)
        val j = JSONObject(r.isi)
        return JSONObject()
            .put("login", j.optString("login"))
            .put("name", j.optString("name"))
            .put("public_repos", j.optInt("public_repos"))
            .toString()
    }

    private fun daftarRepo(): String {
        val r = panggil("GET", "/user/repos?per_page=100&sort=updated&affiliation=owner")
        if (!r.ok) return galat(r)
        val a = JSONArray(r.isi)
        val out = JSONArray()
        for (n in 0 until a.length()) {
            val o = a.getJSONObject(n)
            out.put(
                JSONObject()
                    .put("full_name", o.optString("full_name"))
                    .put("private", o.optBoolean("private"))
                    .put("description", o.optString("description"))
                    .put("updated_at", o.optString("updated_at"))
                    .put("default_branch", o.optString("default_branch"))
            )
        }
        return out.toString()
    }

    private fun buatRepo(i: JSONObject): String {
        val b = JSONObject()
            .put("name", i.getString("name"))
            .put("private", i.optBoolean("private", false))
            .put("auto_init", i.optBoolean("auto_init", true))
        if (i.has("description")) b.put("description", i.getString("description"))
        val r = panggil("POST", "/user/repos", b)
        if (!r.ok) return galat(r)
        return "Repo dibuat: ${JSONObject(r.isi).optString("html_url")}"
    }

    private fun ubahRepo(i: JSONObject): String {
        val fn = namaLengkap(i.getString("repo"))
        val b = JSONObject()
        val baru = i.optString("new_name")
        if (baru.isNotEmpty()) b.put("name", baru)
        if (i.has("description")) b.put("description", i.getString("description"))
        if (i.has("private")) b.put("private", i.getBoolean("private"))
        val r = panggil("PATCH", "/repos/$fn", b)
        if (!r.ok) return galat(r)
        return "Repo diperbarui: ${JSONObject(r.isi).optString("html_url")}"
    }

    private fun hapusRepo(i: JSONObject): String {
        val fn = namaLengkap(i.getString("repo"))
        val r = panggil("DELETE", "/repos/$fn")
        return if (r.ok) "Repo $fn dihapus." else galat(r)
    }

    private fun daftarFile(i: JSONObject): String {
        val fn = namaLengkap(i.getString("repo"))
        val r = panggil("GET", jalurIsi(fn, i.optString("path"), i.optString("ref")))
        if (!r.ok) return galat(r)
        if (!r.isi.trimStart().startsWith("[")) {
            val o = JSONObject(r.isi)
            return "File: ${o.optString("path")} (${o.optInt("size")} byte)"
        }
        val a = JSONArray(r.isi)
        val out = JSONArray()
        for (n in 0 until a.length()) {
            val o = a.getJSONObject(n)
            out.put(
                JSONObject()
                    .put("path", o.optString("path"))
                    .put("type", o.optString("type"))
                    .put("size", o.optInt("size"))
            )
        }
        return out.toString()
    }

    private fun bacaFile(i: JSONObject): String {
        val fn = namaLengkap(i.getString("repo"))
        val r = panggil("GET", jalurIsi(fn, i.getString("path"), i.optString("ref")))
        if (!r.ok) return galat(r)
        if (r.isi.trimStart().startsWith("[")) return "Itu adalah folder, bukan file."
        val j = JSONObject(r.isi)
        val teks = String(Base64.decode(j.getString("content"), Base64.DEFAULT), Charsets.UTF_8)
        return if (teks.length > 12000) teks.take(12000) + "\n...[dipotong]" else teks
    }

    private fun shaFile(fn: String, path: String, cabang: String): String? {
        return try {
            val r = panggil("GET", jalurIsi(fn, path, cabang))
            if (r.ok) JSONObject(r.isi).optString("sha").ifEmpty { null } else null
        } catch (e: Exception) {
            null
        }
    }

    private fun tulisBanyak(i: JSONObject): String {
        val fn = namaLengkap(i.getString("repo"))
        val pesan = i.optString("message").ifEmpty { "Perbarui file lewat honysepele" }
        val cabang = i.optString("branch")
        val files = i.getJSONArray("files")
        val hasil = StringBuilder()
        for (n in 0 until files.length()) {
            val f = files.getJSONObject(n)
            val path = f.getString("path")
            val b = JSONObject()
                .put("message", pesan)
                .put(
                    "content",
                    Base64.encodeToString(f.getString("content").toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                )
            if (cabang.isNotEmpty()) b.put("branch", cabang)
            shaFile(fn, path, cabang)?.let { b.put("sha", it) }
            val r = panggil("PUT", "/repos/$fn/contents/${Uri.encode(path, "/")}", b)
            hasil.appendLine(if (r.ok) "OK $path" else "GAGAL $path -> ${galat(r)}")
        }
        return hasil.toString()
    }

    private fun hapusFile(i: JSONObject): String {
        val fn = namaLengkap(i.getString("repo"))
        val path = i.getString("path")
        val cabang = i.optString("branch")
        val sha = shaFile(fn, path, cabang) ?: return "GALAT: file $path tidak ditemukan."
        val b = JSONObject()
            .put("message", i.optString("message").ifEmpty { "Hapus $path lewat honysepele" })
            .put("sha", sha)
        if (cabang.isNotEmpty()) b.put("branch", cabang)
        val r = panggil("DELETE", "/repos/$fn/contents/${Uri.encode(path, "/")}", b)
        return if (r.ok) "File $path dihapus." else galat(r)
    }

    private fun daftarBuild(i: JSONObject): String {
        val fn = namaLengkap(i.getString("repo"))
        val r = panggil("GET", "/repos/$fn/actions/runs?per_page=5")
        if (!r.ok) return galat(r)
        val a = JSONObject(r.isi).optJSONArray("workflow_runs") ?: JSONArray()
        val out = JSONArray()
        for (n in 0 until a.length()) {
            val o = a.getJSONObject(n)
            out.put(
                JSONObject()
                    .put("id", o.optLong("id"))
                    .put("name", o.optString("name"))
                    .put("status", o.optString("status"))
                    .put("conclusion", o.optString("conclusion"))
                    .put("branch", o.optString("head_branch"))
                    .put("created_at", o.optString("created_at"))
                    .put("url", o.optString("html_url"))
            )
        }
        return if (out.length() == 0) "Belum ada build." else out.toString()
    }

    private fun jalankanBuild(i: JSONObject): String {
        val fn = namaLengkap(i.getString("repo"))
        val wf = Uri.encode(i.getString("workflow"))
        val ref = i.optString("ref").ifEmpty { "main" }
        val r = panggil("POST", "/repos/$fn/actions/workflows/$wf/dispatches", JSONObject().put("ref", ref))
        return if (r.ok) "Build dijalankan di cabang $ref." else galat(r)
    }

    private fun rilisTerbaru(i: JSONObject): String {
        val fn = namaLengkap(i.getString("repo"))
        val r = panggil("GET", "/repos/$fn/releases/latest")
        if (!r.ok) return galat(r)
        val j = JSONObject(r.isi)
        val aset = JSONArray()
        val a = j.optJSONArray("assets") ?: JSONArray()
        for (n in 0 until a.length()) {
            val o = a.getJSONObject(n)
            aset.put(
                JSONObject()
                    .put("name", o.optString("name"))
                    .put("download", o.optString("browser_download_url"))
            )
        }
        return JSONObject()
            .put("tag", j.optString("tag_name"))
            .put("url", j.optString("html_url"))
            .put("assets", aset)
            .toString()
    }
}
