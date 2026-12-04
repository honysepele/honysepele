package com.honysepele.app

import org.json.JSONArray
import org.json.JSONObject

/**
 * Daftar tool untuk hony-ai. Skema ditulis ringkas:
 * "repo*,number:i*,labels:a,private:b" -> * wajib; tipe s (teks), i (angka), b (ya/tidak), a (daftar teks).
 */
object Alat {

    private fun skema(spec: String): JSONObject {
        val props = JSONObject()
        val wajib = JSONArray()
        for (t in spec.split(",").map { it.trim() }.filter { it.isNotEmpty() }) {
            val w = t.endsWith("*")
            val bersih = t.removeSuffix("*")
            val bagian = bersih.split(":")
            val nama = bagian[0]
            val p = when (bagian.getOrNull(1)) {
                "i" -> JSONObject().put("type", "integer")
                "b" -> JSONObject().put("type", "boolean")
                "a" -> JSONObject().put("type", "array").put("items", JSONObject().put("type", "string"))
                else -> JSONObject().put("type", "string")
            }
            if (nama == "repo") p.put("description", "Nama repo, atau 'pemilik/repo'. Jika hanya nama, dipakai akun pengguna.")
            props.put(nama, p)
            if (w) wajib.put(nama)
        }
        return JSONObject().put("type", "object").put("properties", props).put("required", wajib)
    }

    private fun alat(nama: String, d: String, spec: String = ""): JSONObject =
        JSONObject().put("name", nama).put("description", d).put("input_schema", skema(spec))

    val daftar: JSONArray = JSONArray().apply {
        // Akun
        put(alat("get_profile", "Lihat profil lengkap akun GitHub pengguna beserta izin token."))
        put(alat("update_profile", "Ubah profil GitHub pengguna.", "name,bio,company,location,blog"))
        put(alat("list_follow", "Daftar pengikut (followers) atau yang diikuti (following).", "kind,user"))
        put(alat("follow_user", "Ikuti pengguna GitHub.", "user*"))
        put(alat("unfollow_user", "Berhenti mengikuti pengguna GitHub.", "user*"))
        put(alat("list_starred", "Daftar repo yang diberi bintang pengguna."))
        put(alat("star_repo", "Beri bintang pada repo (gunakan 'pemilik/repo').", "repo*"))
        put(alat("unstar_repo", "Cabut bintang dari repo.", "repo*"))
        put(alat("search_repos", "Cari repo di seluruh GitHub.", "query*"))
        put(alat("list_gists", "Daftar gist milik pengguna."))
        put(alat("create_gist", "Buat gist baru.", "filename*,content*,description,public:b"))
        // Repo
        put(alat("list_repos", "Daftar repo milik pengguna (terbaru dulu)."))
        put(alat("create_repo", "Buat repo baru. auto_init default true.", "name*,description,private:b,auto_init:b"))
        put(alat("update_repo", "Ubah nama, deskripsi, atau visibilitas repo.", "repo*,new_name,description,private:b"))
        put(alat("delete_repo", "Hapus repo secara permanen. Aplikasi akan meminta konfirmasi pengguna.", "repo*"))
        put(alat("repo_info", "Info repo: bintang, fork, issue terbuka, bahasa, topik, lisensi.", "repo*"))
        put(alat("fork_repo", "Fork repo milik orang lain ke akun pengguna.", "repo*"))
        put(alat("set_topics", "Ganti daftar topik repo.", "repo*,topics:a*"))
        put(alat("list_branches", "Daftar cabang repo.", "repo*"))
        put(alat("create_branch", "Buat cabang baru dari cabang lain (default cabang utama).", "repo*,name*,from"))
        put(alat("delete_branch", "Hapus cabang. Aplikasi akan meminta konfirmasi.", "repo*,name*"))
        put(alat("list_commits", "10 commit terakhir di repo atau cabang.", "repo*,branch"))
        // File
        put(alat("list_files", "Lihat isi folder (atau info file) di repo. path kosong berarti akar repo.", "repo*,path,ref"))
        put(alat("read_file", "Baca isi file teks di repo.", "repo*,path*,ref"))
        put(
            JSONObject().put("name", "write_files")
                .put("description", "Buat atau perbarui banyak file sekaligus lewat commit. Gunakan ini untuk mengisi project.")
                .put(
                    "input_schema",
                    JSONObject().put("type", "object").put(
                        "properties",
                        JSONObject()
                            .put("repo", JSONObject().put("type", "string"))
                            .put("message", JSONObject().put("type", "string"))
                            .put("branch", JSONObject().put("type", "string"))
                            .put(
                                "files",
                                JSONObject().put("type", "array").put(
                                    "items",
                                    JSONObject().put("type", "object")
                                        .put(
                                            "properties",
                                            JSONObject()
                                                .put("path", JSONObject().put("type", "string"))
                                                .put("content", JSONObject().put("type", "string"))
                                        )
                                        .put("required", JSONArray(listOf("path", "content")))
                                )
                            )
                    ).put("required", JSONArray(listOf("repo", "files")))
                )
        )
        put(alat("delete_file", "Hapus satu file. Aplikasi akan meminta konfirmasi pengguna.", "repo*,path*,message,branch"))
        // Issue dan PR
        put(alat("list_issues", "Daftar issue (state: open, closed, all).", "repo*,state"))
        put(alat("create_issue", "Buat issue baru.", "repo*,title*,body,labels:a"))
        put(alat("comment_issue", "Beri komentar pada issue atau PR.", "repo*,number:i*,body*"))
        put(alat("set_issue_state", "Tutup atau buka kembali issue (state: open atau closed).", "repo*,number:i*,state*"))
        put(alat("list_pulls", "Daftar pull request (state: open, closed, all).", "repo*,state"))
        put(alat("create_pull", "Buat pull request. base default cabang utama.", "repo*,title*,head*,base,body"))
        put(alat("merge_pull", "Gabungkan pull request (method: merge, squash, rebase). Aplikasi meminta konfirmasi.", "repo*,number:i*,method"))
        // Actions
        put(alat("list_workflow_runs", "Lihat 5 hasil build GitHub Actions terakhir.", "repo*"))
        put(alat("run_workflow", "Jalankan workflow manual (butuh workflow_dispatch).", "repo*,workflow*,ref"))
        put(alat("rerun_workflow", "Ulangi build yang sudah selesai.", "repo*,run_id:i*"))
        put(alat("cancel_run", "Batalkan build yang sedang berjalan.", "repo*,run_id:i*"))
        put(alat("run_jobs", "Lihat job dan langkah sebuah build, berguna untuk mencari penyebab gagal.", "repo*,run_id:i*"))
        put(alat("wait_build", "Pantau build secara live sampai selesai (maksimal sekitar 55 detik per panggilan). run_id kosong berarti build terbaru.", "repo*,run_id:i,max_seconds:i"))
        // Rilis
        put(alat("latest_release", "Ambil rilis terbaru beserta tautan unduhan (misalnya APK).", "repo*"))
        put(alat("list_releases", "Daftar 10 rilis terakhir.", "repo*"))
        put(alat("create_release", "Buat rilis baru dari tag.", "repo*,tag*,name,body,prerelease:b"))
        put(alat("get_build_log", "Ambil log build yang gagal: baris galat dan ekor log. Wajib dibaca sebelum memperbaiki build. run_id kosong berarti build terbaru.", "repo*,run_id:i"))
        put(alat("edit_file", "Ubah sebagian isi file: ganti teks find dengan replace. Lebih aman daripada menulis ulang seluruh file. find harus persis sama dengan isi file.", "repo*,path*,find*,replace,all:b,message,branch"))
        put(alat("tunggu", "Tunggu beberapa detik (1 sampai 60).", "detik:i*"))
    }

    private val LABEL = mapOf(
        "get_profile" to "Membaca profil GitHub",
        "update_profile" to "Memperbarui profil GitHub",
        "list_follow" to "Mengambil daftar pengikut",
        "follow_user" to "Mengikuti {user}",
        "unfollow_user" to "Berhenti mengikuti {user}",
        "list_starred" to "Mengambil repo berbintang",
        "star_repo" to "Memberi bintang {repo}",
        "unstar_repo" to "Mencabut bintang {repo}",
        "search_repos" to "Mencari repo: {query}",
        "list_gists" to "Mengambil daftar gist",
        "create_gist" to "Membuat gist {filename}",
        "list_repos" to "Mengambil daftar repo",
        "create_repo" to "Membuat repo {name}",
        "update_repo" to "Mengubah repo {repo}",
        "delete_repo" to "Menghapus repo {repo}",
        "repo_info" to "Memeriksa repo {repo}",
        "fork_repo" to "Membuat fork {repo}",
        "set_topics" to "Mengatur topik {repo}",
        "list_branches" to "Melihat cabang {repo}",
        "create_branch" to "Membuat cabang {name} di {repo}",
        "delete_branch" to "Menghapus cabang {name} di {repo}",
        "list_commits" to "Melihat commit {repo}",
        "list_files" to "Melihat file {repo}/{path}",
        "read_file" to "Membaca {repo}/{path}",
        "delete_file" to "Menghapus file {path} di {repo}",
        "list_issues" to "Melihat issue {repo}",
        "create_issue" to "Membuat issue di {repo}",
        "comment_issue" to "Berkomentar di #{number} {repo}",
        "set_issue_state" to "Mengubah status issue #{number}",
        "list_pulls" to "Melihat pull request {repo}",
        "create_pull" to "Membuat pull request di {repo}",
        "merge_pull" to "Menggabungkan PR #{number} di {repo}",
        "list_workflow_runs" to "Memeriksa hasil build {repo}",
        "run_workflow" to "Menjalankan build {repo}",
        "rerun_workflow" to "Mengulang build {repo}",
        "cancel_run" to "Membatalkan build {repo}",
        "run_jobs" to "Memeriksa langkah build {repo}",
        "wait_build" to "Memantau build {repo}",
        "latest_release" to "Mengambil rilis terbaru {repo}",
        "list_releases" to "Melihat rilis {repo}",
        "create_release" to "Membuat rilis {tag} di {repo}",
        "get_build_log" to "Membaca log build {repo}",
        "edit_file" to "Memperbaiki {path} di {repo}",
        "tunggu" to "Menunggu {detik} detik"
    )

    private val KONFIRMASI = mapOf(
        "delete_repo" to "Hapus repo {repo} secara permanen? Tindakan ini tidak bisa dibatalkan.",
        "delete_file" to "Hapus file {path} dari repo {repo}?",
        "delete_branch" to "Hapus cabang {name} dari repo {repo}?",
        "merge_pull" to "Gabungkan pull request #{number} di repo {repo}?"
    )

    private fun isi(templat: String, i: JSONObject) =
        Regex("\\{(\\w+)\\}").replace(templat) { i.optString(it.groupValues[1]).ifEmpty { "…" } }

    fun deskripsi(nama: String, i: JSONObject): String {
        if (nama == "write_files") return "Menulis ${i.optJSONArray("files")?.length() ?: 0} file ke ${i.optString("repo")}"
        return LABEL[nama]?.let { isi(it, i) } ?: "Menjalankan $nama"
    }

    fun perluKonfirmasi(nama: String) = KONFIRMASI.containsKey(nama)

    fun pesanKonfirmasi(nama: String, i: JSONObject): String = isi(KONFIRMASI[nama].orEmpty(), i)
}
