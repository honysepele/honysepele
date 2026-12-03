package com.honysepele.app

import android.net.Uri
import android.util.Base64
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

class GitHub(private val token: String, private val jar: Jaringan) {

    private val tipe = "application/json; charset=utf-8".toMediaType()
    private var login: String? = null

    /** Dipanggil saat tool berjalan lama, supaya tampilan live bisa memperbarui teks langkah. */
    var lapor: (String) -> Unit = {}

    private class Respons(val kode: Int, val isi: String, val skop: String) {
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
        jar.eksekusi(b.build()).use { r ->
            return Respons(r.code, r.body?.string().orEmpty(), r.header("X-OAuth-Scopes").orEmpty())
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

    private fun ambil(o: JSONObject, jalur: String): Any? {
        var cur: Any? = o
        for (k in jalur.split(".")) {
            cur = (cur as? JSONObject)?.opt(k) ?: return null
            if (cur === JSONObject.NULL) return null
        }
        return cur
    }

    private fun proyeksi(a: JSONArray, vararg f: String, saring: (JSONObject) -> Boolean = { true }): JSONArray {
        val out = JSONArray()
        for (n in 0 until a.length()) {
            val o = a.getJSONObject(n)
            if (!saring(o)) continue
            val h = JSONObject()
            for (k in f) ambil(o, k)?.let { h.put(k.replace('.', '_'), it) }
            out.put(h)
        }
        return out
    }

    private fun daftar(jalur: String, vararg f: String, saring: (JSONObject) -> Boolean = { true }): String {
        val r = panggil("GET", jalur)
        if (!r.ok) return galat(r)
        val a = JSONArray(r.isi)
        val out = proyeksi(a, *f, saring = saring)
        return if (out.length() == 0) "Tidak ada data." else out.toString()
    }

    private fun cabangUtama(fn: String): String {
        val r = panggil("GET", "/repos/$fn")
        return if (r.ok) JSONObject(r.isi).optString("default_branch", "main") else "main"
    }

    /** Dipakai layar Pengaturan dan Profil: memeriksa token dan mengambil profil + izin token. */
    fun periksaToken(): Pair<ProfilGh, String> {
        val r = panggil("GET", "/user")
        if (r.kode == 401 || r.kode == 403) throw IOException("Token GitHub ditolak (${r.kode})")
        if (!r.ok) throw IOException(galat(r))
        return ProfilGh.dari(JSONObject(r.isi), false) to r.skop
    }

    fun repoTerbaru(jumlah: Int): List<Triple<String, String, Boolean>> {
        val r = panggil("GET", "/user/repos?per_page=$jumlah&sort=updated&affiliation=owner")
        if (!r.ok) return emptyList()
        val a = JSONArray(r.isi)
        return List(a.length()) {
            val o = a.getJSONObject(it)
            Triple(o.optString("name"), o.optString("html_url"), o.optBoolean("private"))
        }
    }

    fun jalankan(nama: String, i: JSONObject): String = when (nama) {
        "get_profile" -> profil()
        "update_profile" -> ubahProfil(i)
        "list_follow" -> daftarIkut(i)
        "follow_user" -> ikut(i, true)
        "unfollow_user" -> ikut(i, false)
        "list_starred" -> daftar("/user/starred?per_page=30", "full_name", "description", "stargazers_count", "html_url")
        "star_repo" -> bintang(i, true)
        "unstar_repo" -> bintang(i, false)
        "search_repos" -> cari(i)
        "list_gists" -> daftar("/gists?per_page=20", "id", "description", "public", "html_url")
        "create_gist" -> buatGist(i)
        "list_repos" -> daftarRepo()
        "create_repo" -> buatRepo(i)
        "update_repo" -> ubahRepo(i)
        "delete_repo" -> hapusRepo(i)
        "repo_info" -> infoRepo(i)
        "fork_repo" -> garpu(i)
        "set_topics" -> topik(i)
        "list_branches" -> daftar("/repos/${namaLengkap(i.getString("repo"))}/branches?per_page=50", "name", "protected")
        "create_branch" -> buatCabang(i)
        "delete_branch" -> hapusCabang(i)
        "list_commits" -> daftarCommit(i)
        "list_files" -> daftarFile(i)
        "read_file" -> bacaFile(i)
        "write_files" -> tulisBanyak(i)
        "delete_file" -> hapusFile(i)
        "list_issues" -> daftarIssue(i)
        "create_issue" -> buatIssue(i)
        "comment_issue" -> komentar(i)
        "set_issue_state" -> statusIssue(i)
        "list_pulls" -> daftarPull(i)
        "create_pull" -> buatPull(i)
        "merge_pull" -> gabungPull(i)
        "list_workflow_runs" -> daftarBuild(i)
        "run_workflow" -> jalankanBuild(i)
        "rerun_workflow" -> aksiRun(i, "rerun")
        "cancel_run" -> aksiRun(i, "cancel")
        "run_jobs" -> pekerjaanBuild(i)
        "wait_build" -> tungguBuild(i)
        "latest_release" -> rilisTerbaru(i)
        "list_releases" -> daftar("/repos/${namaLengkap(i.getString("repo"))}/releases?per_page=10", "tag_name", "name", "prerelease", "html_url")
        "create_release" -> buatRilis(i)
        else -> "Tool tidak dikenal: $nama"
    }

    // ---------- Akun ----------
    private fun profil(): String {
        val r = panggil("GET", "/user")
        if (!r.ok) return galat(r)
        val j = JSONObject(r.isi)
        val h = JSONObject()
        for (k in listOf("login", "name", "bio", "company", "location", "blog", "email", "followers", "following",
            "public_repos", "total_private_repos", "created_at", "html_url")) {
            ambil(j, k)?.let { h.put(k, it) }
        }
        if (r.skop.isNotEmpty()) h.put("izin_token", r.skop)
        return h.toString()
    }

    private fun ubahProfil(i: JSONObject): String {
        val b = JSONObject()
        for (k in listOf("name", "bio", "company", "location", "blog")) if (i.has(k)) b.put(k, i.getString(k))
        if (b.length() == 0) return "GALAT: tidak ada kolom yang diubah."
        val r = panggil("PATCH", "/user", b)
        return if (r.ok) "Profil diperbarui." else galat(r)
    }

    private fun daftarIkut(i: JSONObject): String {
        val jenis = if (i.optString("kind") == "following") "following" else "followers"
        val user = i.optString("user")
        val jalur = if (user.isEmpty()) "/user/$jenis" else "/users/${Uri.encode(user)}/$jenis"
        return daftar("$jalur?per_page=50", "login", "html_url")
    }

    private fun ikut(i: JSONObject, ikut: Boolean): String {
        val u = Uri.encode(i.getString("user"))
        val r = panggil(if (ikut) "PUT" else "DELETE", "/user/following/$u")
        return if (r.ok) (if (ikut) "Sekarang mengikuti $u." else "Berhenti mengikuti $u.") else galat(r)
    }

    private fun bintang(i: JSONObject, beri: Boolean): String {
        val fn = namaLengkap(i.getString("repo"))
        val r = panggil(if (beri) "PUT" else "DELETE", "/user/starred/$fn")
        return if (r.ok) (if (beri) "Diberi bintang: $fn" else "Bintang dicabut: $fn") else galat(r)
    }

    private fun cari(i: JSONObject): String {
        val r = panggil("GET", "/search/repositories?per_page=10&q=${Uri.encode(i.getString("query"))}")
        if (!r.ok) return galat(r)
        val a = JSONObject(r.isi).optJSONArray("items") ?: JSONArray()
        return proyeksi(a, "full_name", "description", "stargazers_count", "language", "html_url").toString()
    }

    private fun buatGist(i: JSONObject): String {
        val berkas = JSONObject().put(i.getString("filename"), JSONObject().put("content", i.getString("content")))
        val b = JSONObject()
            .put("description", i.optString("description"))
            .put("public", i.optBoolean("public", false))
            .put("files", berkas)
        val r = panggil("POST", "/gists", b)
        return if (r.ok) "Gist dibuat: ${JSONObject(r.isi).optString("html_url")}" else galat(r)
    }

    // ---------- Repo ----------
    private fun infoRepo(i: JSONObject): String {
        val fn = namaLengkap(i.getString("repo"))
        val r = panggil("GET", "/repos/$fn")
        if (!r.ok) return galat(r)
        val j = JSONObject(r.isi)
        val h = JSONObject()
        for (k in listOf("full_name", "description", "private", "fork", "stargazers_count", "forks_count",
            "open_issues_count", "default_branch", "language", "topics", "license.spdx_id", "pushed_at", "html_url")) {
            ambil(j, k)?.let { h.put(k.replace('.', '_'), it) }
        }
        val bhs = panggil("GET", "/repos/$fn/languages")
        if (bhs.ok) h.put("languages", JSONObject(bhs.isi).keys().asSequence().toList().joinToString(", "))
        return h.toString()
    }

    private fun garpu(i: JSONObject): String {
        val fn = namaLengkap(i.getString("repo"))
        val r = panggil("POST", "/repos/$fn/forks")
        return if (r.ok) "Fork dibuat: ${JSONObject(r.isi).optString("html_url")}" else galat(r)
    }

    private fun topik(i: JSONObject): String {
        val fn = namaLengkap(i.getString("repo"))
        val r = panggil("PUT", "/repos/$fn/topics", JSONObject().put("names", i.getJSONArray("topics")))
        return if (r.ok) "Topik repo diperbarui." else galat(r)
    }

    private fun buatCabang(i: JSONObject): String {
        val fn = namaLengkap(i.getString("repo"))
        val dari = i.optString("from").ifEmpty { cabangUtama(fn) }
        val ref = panggil("GET", "/repos/$fn/git/ref/heads/${Uri.encode(dari, "/")}")
        if (!ref.ok) return galat(ref)
        val sha = JSONObject(ref.isi).getJSONObject("object").getString("sha")
        val b = JSONObject().put("ref", "refs/heads/" + i.getString("name")).put("sha", sha)
        val r = panggil("POST", "/repos/$fn/git/refs", b)
        return if (r.ok) "Cabang ${i.getString("name")} dibuat dari $dari." else galat(r)
    }

    private fun hapusCabang(i: JSONObject): String {
        val fn = namaLengkap(i.getString("repo"))
        val r = panggil("DELETE", "/repos/$fn/git/refs/heads/${Uri.encode(i.getString("name"), "/")}")
        return if (r.ok) "Cabang ${i.getString("name")} dihapus." else galat(r)
    }

    private fun daftarCommit(i: JSONObject): String {
        val fn = namaLengkap(i.getString("repo"))
        var jalur = "/repos/$fn/commits?per_page=10"
        val c = i.optString("branch")
        if (c.isNotEmpty()) jalur += "&sha=${Uri.encode(c)}"
        val r = panggil("GET", jalur)
        if (!r.ok) return galat(r)
        val a = JSONArray(r.isi)
        val out = JSONArray()
        for (n in 0 until a.length()) {
            val o = a.getJSONObject(n)
            val k = o.optJSONObject("commit")
            out.put(
                JSONObject()
                    .put("sha", o.optString("sha").take(7))
                    .put("pesan", k?.optString("message").orEmpty().lines().firstOrNull().orEmpty())
                    .put("penulis", k?.optJSONObject("author")?.optString("name").orEmpty())
                    .put("tanggal", k?.optJSONObject("author")?.optString("date").orEmpty())
            )
        }
        return out.toString()
    }

    // ---------- Issue dan Pull Request ----------
    private fun daftarIssue(i: JSONObject): String {
        val fn = namaLengkap(i.getString("repo"))
        val st = i.optString("state").ifEmpty { "open" }
        return daftar(
            "/repos/$fn/issues?state=$st&per_page=30",
            "number", "title", "state", "user.login", "html_url",
            saring = { !it.has("pull_request") }
        )
    }

    private fun buatIssue(i: JSONObject): String {
        val fn = namaLengkap(i.getString("repo"))
        val b = JSONObject().put("title", i.getString("title"))
        if (i.has("body")) b.put("body", i.getString("body"))
        i.optJSONArray("labels")?.let { b.put("labels", it) }
        val r = panggil("POST", "/repos/$fn/issues", b)
        return if (r.ok) "Issue dibuat: ${JSONObject(r.isi).optString("html_url")}" else galat(r)
    }

    private fun komentar(i: JSONObject): String {
        val fn = namaLengkap(i.getString("repo"))
        val r = panggil("POST", "/repos/$fn/issues/${i.getInt("number")}/comments", JSONObject().put("body", i.getString("body")))
        return if (r.ok) "Komentar terkirim." else galat(r)
    }

    private fun statusIssue(i: JSONObject): String {
        val fn = namaLengkap(i.getString("repo"))
        val st = if (i.optString("state") == "closed") "closed" else "open"
        val r = panggil("PATCH", "/repos/$fn/issues/${i.getInt("number")}", JSONObject().put("state", st))
        return if (r.ok) "Issue #${i.getInt("number")} sekarang $st." else galat(r)
    }

    private fun daftarPull(i: JSONObject): String {
        val fn = namaLengkap(i.getString("repo"))
        val st = i.optString("state").ifEmpty { "open" }
        return daftar("/repos/$fn/pulls?state=$st&per_page=30", "number", "title", "state", "user.login", "head.ref", "base.ref", "html_url")
    }

    private fun buatPull(i: JSONObject): String {
        val fn = namaLengkap(i.getString("repo"))
        val b = JSONObject()
            .put("title", i.getString("title"))
            .put("head", i.getString("head"))
            .put("base", i.optString("base").ifEmpty { cabangUtama(fn) })
        if (i.has("body")) b.put("body", i.getString("body"))
        val r = panggil("POST", "/repos/$fn/pulls", b)
        return if (r.ok) "Pull request dibuat: ${JSONObject(r.isi).optString("html_url")}" else galat(r)
    }

    private fun gabungPull(i: JSONObject): String {
        val fn = namaLengkap(i.getString("repo"))
        val m = when (i.optString("method")) { "squash" -> "squash"; "rebase" -> "rebase"; else -> "merge" }
        val r = panggil("PUT", "/repos/$fn/pulls/${i.getInt("number")}/merge", JSONObject().put("merge_method", m))
        return if (r.ok) "Pull request #${i.getInt("number")} digabung." else galat(r)
    }

    // ---------- Actions ----------
    private fun aksiRun(i: JSONObject, aksi: String): String {
        val fn = namaLengkap(i.getString("repo"))
        val r = panggil("POST", "/repos/$fn/actions/runs/${i.getLong("run_id")}/$aksi")
        return if (r.ok) "Perintah $aksi dikirim untuk run ${i.getLong("run_id")}." else galat(r)
    }

    private fun pekerjaanBuild(i: JSONObject): String {
        val fn = namaLengkap(i.getString("repo"))
        val r = panggil("GET", "/repos/$fn/actions/runs/${i.getLong("run_id")}/jobs")
        if (!r.ok) return galat(r)
        val jobs = JSONObject(r.isi).optJSONArray("jobs") ?: JSONArray()
        val out = JSONArray()
        for (n in 0 until jobs.length()) {
            val j = jobs.getJSONObject(n)
            val langkah = JSONArray()
            val st = j.optJSONArray("steps") ?: JSONArray()
            for (k in 0 until st.length()) {
                val s = st.getJSONObject(k)
                langkah.put("${s.optInt("number")}. ${s.optString("name")} -> ${s.optString("conclusion").ifEmpty { s.optString("status") }}")
            }
            out.put(
                JSONObject().put("job", j.optString("name")).put("status", j.optString("status"))
                    .put("conclusion", j.optString("conclusion")).put("langkah", langkah)
            )
        }
        return out.toString()
    }

    private fun tungguBuild(i: JSONObject): String {
        val fn = namaLengkap(i.getString("repo"))
        var id = i.optLong("run_id", 0L)
        val maks = i.optInt("max_seconds", 55).coerceIn(5, 110)
        val t0 = System.currentTimeMillis()
        while (true) {
            jar.cek()
            val detik = (System.currentTimeMillis() - t0) / 1000
            if (id == 0L) {
                val l = panggil("GET", "/repos/$fn/actions/runs?per_page=1")
                if (!l.ok) return galat(l)
                val a = JSONObject(l.isi).optJSONArray("workflow_runs") ?: JSONArray()
                if (a.length() > 0) id = a.getJSONObject(0).optLong("id") else lapor("Menunggu build dimulai · ${detik}d")
            }
            if (id != 0L) {
                val r = panggil("GET", "/repos/$fn/actions/runs/$id")
                if (!r.ok) return galat(r)
                val j = JSONObject(r.isi)
                val status = j.optString("status")
                var total = 0
                var selesai = 0
                var sedang = ""
                val gagal = JSONArray()
                val jr = panggil("GET", "/repos/$fn/actions/runs/$id/jobs")
                if (jr.ok) {
                    val jobs = JSONObject(jr.isi).optJSONArray("jobs") ?: JSONArray()
                    for (n in 0 until jobs.length()) {
                        val st = jobs.getJSONObject(n).optJSONArray("steps") ?: continue
                        for (k in 0 until st.length()) {
                            val s = st.getJSONObject(k)
                            total++
                            if (s.optString("status") == "completed") selesai++
                            if (s.optString("status") == "in_progress") sedang = s.optString("name")
                            if (s.optString("conclusion") == "failure") gagal.put(s.optString("name"))
                        }
                    }
                }
                lapor("Build #$id: $status · langkah $selesai/$total" + (if (sedang.isNotEmpty()) " · $sedang" else "") + " · ${detik}d")
                if (status == "completed") {
                    return JSONObject().put("run_id", id).put("status", status)
                        .put("conclusion", j.optString("conclusion")).put("url", j.optString("html_url"))
                        .put("langkah_gagal", gagal).toString()
                }
                if (detik >= maks) {
                    return JSONObject().put("run_id", id).put("status", status)
                        .put("catatan", "Masih berjalan. Panggil wait_build lagi dengan run_id ini.").toString()
                }
            } else if (detik >= maks) {
                return "Build belum muncul. Coba wait_build lagi sebentar lagi."
            }
            repeat(4) { jar.cek(); Thread.sleep(500) }
        }
    }

    private fun buatRilis(i: JSONObject): String {
        val fn = namaLengkap(i.getString("repo"))
        val b = JSONObject().put("tag_name", i.getString("tag"))
            .put("name", i.optString("name").ifEmpty { i.getString("tag") })
            .put("prerelease", i.optBoolean("prerelease", false))
        if (i.has("body")) b.put("body", i.getString("body"))
        val r = panggil("POST", "/repos/$fn/releases", b)
        return if (r.ok) "Rilis dibuat: ${JSONObject(r.isi).optString("html_url")}" else galat(r)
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
