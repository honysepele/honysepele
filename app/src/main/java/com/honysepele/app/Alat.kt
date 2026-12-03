package com.honysepele.app

import org.json.JSONArray
import org.json.JSONObject

object Alat {

    private fun teks(d: String) = JSONObject().put("type", "string").put("description", d)
    private fun bool(d: String) = JSONObject().put("type", "boolean").put("description", d)
    private fun bil(d: String) = JSONObject().put("type", "integer").put("description", d)

    private fun alat(
        nama: String,
        d: String,
        props: JSONObject = JSONObject(),
        wajib: List<String> = emptyList()
    ): JSONObject = JSONObject()
        .put("name", nama)
        .put("description", d)
        .put(
            "input_schema",
            JSONObject()
                .put("type", "object")
                .put("properties", props)
                .put("required", JSONArray(wajib))
        )

    private val repo = teks("Nama repo, atau 'pemilik/repo'. Jika hanya nama, dipakai akun pengguna.")

    val daftar: JSONArray = JSONArray().apply {
        put(alat("get_account", "Lihat info akun GitHub pengguna."))
        put(alat("list_repos", "Daftar repo milik pengguna (terbaru dulu)."))
        put(
            alat(
                "create_repo", "Buat repo baru.",
                JSONObject()
                    .put("name", teks("Nama repo"))
                    .put("description", teks("Deskripsi singkat"))
                    .put("private", bool("true bila privat"))
                    .put("auto_init", bool("Buat commit awal dengan README (default true)")),
                listOf("name")
            )
        )
        put(
            alat(
                "update_repo", "Ubah nama, deskripsi, atau visibilitas repo.",
                JSONObject()
                    .put("repo", repo)
                    .put("new_name", teks("Nama baru"))
                    .put("description", teks("Deskripsi baru"))
                    .put("private", bool("true bila ingin privat")),
                listOf("repo")
            )
        )
        put(
            alat(
                "delete_repo", "Hapus repo secara permanen. Aplikasi akan meminta konfirmasi pengguna.",
                JSONObject().put("repo", repo), listOf("repo")
            )
        )
        put(
            alat(
                "list_files", "Lihat isi folder (atau info file) di repo. path kosong berarti akar repo.",
                JSONObject()
                    .put("repo", repo)
                    .put("path", teks("Jalur folder, kosong untuk akar"))
                    .put("ref", teks("Cabang atau commit (opsional)")),
                listOf("repo")
            )
        )
        put(
            alat(
                "read_file", "Baca isi file teks di repo.",
                JSONObject()
                    .put("repo", repo)
                    .put("path", teks("Jalur file"))
                    .put("ref", teks("Cabang atau commit (opsional)")),
                listOf("repo", "path")
            )
        )
        put(
            alat(
                "write_files",
                "Buat atau perbarui satu atau banyak file lewat commit. Gunakan ini untuk mengisi project sekaligus.",
                JSONObject()
                    .put("repo", repo)
                    .put("message", teks("Pesan commit"))
                    .put("branch", teks("Cabang (opsional, default cabang utama)"))
                    .put(
                        "files",
                        JSONObject()
                            .put("type", "array")
                            .put("description", "Daftar file yang ditulis")
                            .put(
                                "items",
                                JSONObject()
                                    .put("type", "object")
                                    .put(
                                        "properties",
                                        JSONObject()
                                            .put("path", teks("Jalur file di repo"))
                                            .put("content", teks("Isi file lengkap"))
                                    )
                                    .put("required", JSONArray(listOf("path", "content")))
                            )
                    ),
                listOf("repo", "files")
            )
        )
        put(
            alat(
                "delete_file", "Hapus satu file dari repo. Aplikasi akan meminta konfirmasi pengguna.",
                JSONObject()
                    .put("repo", repo)
                    .put("path", teks("Jalur file"))
                    .put("message", teks("Pesan commit"))
                    .put("branch", teks("Cabang (opsional)")),
                listOf("repo", "path")
            )
        )
        put(
            alat(
                "list_workflow_runs", "Lihat 5 hasil build GitHub Actions terakhir di repo.",
                JSONObject().put("repo", repo), listOf("repo")
            )
        )
        put(
            alat(
                "run_workflow", "Jalankan workflow GitHub Actions secara manual (butuh workflow_dispatch).",
                JSONObject()
                    .put("repo", repo)
                    .put("workflow", teks("Nama file workflow, misalnya build.yml"))
                    .put("ref", teks("Cabang, default main")),
                listOf("repo", "workflow")
            )
        )
        put(
            alat(
                "latest_release", "Ambil rilis terbaru repo beserta tautan unduhan (misalnya APK).",
                JSONObject().put("repo", repo), listOf("repo")
            )
        )
        put(
            alat(
                "tunggu", "Tunggu beberapa detik (maksimal 60), misalnya sebelum memeriksa ulang build.",
                JSONObject().put("detik", bil("Jumlah detik, 1 sampai 60")), listOf("detik")
            )
        )
    }

    fun deskripsi(nama: String, i: JSONObject): String {
        val repo = i.optString("repo")
        val path = i.optString("path")
        return when (nama) {
            "get_account" -> "Memeriksa akun GitHub"
            "list_repos" -> "Mengambil daftar repo"
            "create_repo" -> "Membuat repo ${i.optString("name")}"
            "update_repo" -> "Mengubah repo $repo"
            "delete_repo" -> "Menghapus repo $repo"
            "list_files" -> "Melihat file $repo/$path"
            "read_file" -> "Membaca $repo/$path"
            "write_files" -> "Menulis ${i.optJSONArray("files")?.length() ?: 0} file ke $repo"
            "delete_file" -> "Menghapus file $path di $repo"
            "list_workflow_runs" -> "Memeriksa hasil build $repo"
            "run_workflow" -> "Menjalankan build $repo"
            "latest_release" -> "Mengambil rilis terbaru $repo"
            "tunggu" -> "Menunggu ${i.optInt("detik")} detik"
            else -> "Menjalankan $nama"
        }
    }

    fun pesanKonfirmasi(nama: String, i: JSONObject): String {
        val repo = i.optString("repo")
        return if (nama == "delete_repo") {
            "Hapus repo $repo secara permanen? Tindakan ini tidak bisa dibatalkan."
        } else {
            "Hapus file ${i.optString("path")} dari repo $repo?"
        }
    }
}
