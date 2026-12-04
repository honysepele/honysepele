package com.honysepele.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.honysepele.app.databinding.ActivityProfilBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class ProfilActivity : AppCompatActivity() {

    private lateinit var b: ActivityProfilBinding
    private lateinit var p: Pengaturan
    private val klien = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityProfilBinding.inflate(layoutInflater)
        setContentView(b.root)
        Tema.terapkan(this)
        Gambar.banner(this, R.drawable.foto_banner_hujan, b.ivBannerProfil)
        p = Pengaturan(this)

        b.btnKembali.setOnClickListener { finish() }
        b.btnSegarkan.setOnClickListener { muat() }
        b.btnBuka.setOnClickListener {
            p.profil?.let { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it.html))) }
        }
        b.btnKeluar.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.keluar)
                .setMessage("Token GitHub akan dihapus dari HP ini.")
                .setNegativeButton(R.string.batal, null)
                .setPositiveButton(R.string.keluar) { _, _ ->
                    p.hapusGithub()
                    finish()
                }
                .show()
        }
        isiAksi()
        p.profil?.let { tampil(it) } ?: tampilKosong()
        muat()
    }

    private fun isiAksi() {
        val usul = listOf(
            "Tampilkan semua repo saya",
            "Cek build terakhir di repo saya",
            "Tampilkan issue yang masih terbuka",
            "Buat repo baru lengkap dengan README",
            "Ringkas aktivitas akun saya",
            "Tampilkan siapa yang mengikuti saya"
        )
        for (u in usul) b.wadahAksi.addView(baris(u) {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra("perintah", u)
            )
        })
    }

    private fun baris(teks: String, aksi: () -> Unit): TextView {
        val tv = TextView(this)
        tv.text = teks
        tv.setTextColor(0xFFFFFFFF.toInt())
        tv.textSize = 14f
        tv.setBackgroundResource(R.drawable.kaca_chip)
        tv.setPadding(dp(14), dp(11), dp(14), dp(11))
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(8)
        tv.layoutParams = lp
        tv.setOnClickListener { aksi() }
        return tv
    }

    private fun tampilKosong() {
        b.tvNamaProfil.text = getString(R.string.belum_terhubung)
        b.tvLogin.text = ""
        b.tvBio.text = "Buka Pengaturan lalu tempel token GitHub. Profil Anda akan muncul di sini."
        b.btnBuka.visibility = View.GONE
        b.btnKeluar.visibility = View.GONE
        Gambar.bawaan(this, b.ivAvatarBesar)
    }

    private fun tampil(f: ProfilGh) {
        b.tvNamaProfil.text = f.namaTampil
        b.tvLogin.text = "@${f.login}"
        b.tvBio.text = f.bio
        b.tvBio.visibility = if (f.bio.isBlank()) View.GONE else View.VISIBLE
        b.tvRepo.text = f.repo.toString()
        b.tvPengikut.text = f.pengikut.toString()
        b.tvMengikuti.text = f.mengikuti.toString()
        b.tvMeta.text = listOf(f.lokasi, f.perusahaan, if (f.dibuat.isNotEmpty()) "Bergabung ${f.dibuat}" else "")
            .filter { it.isNotBlank() }.joinToString(" · ")
        b.btnBuka.visibility = View.VISIBLE
        b.btnKeluar.visibility = View.VISIBLE
        Gambar.avatar(this, f.avatar, b.ivAvatarBesar)
    }

    private fun muat() {
        val token = p.tokenGithub
        if (token.isEmpty()) return
        lifecycleScope.launch {
            val hasil = withContext(Dispatchers.IO) {
                runCatching {
                    val gh = GitHub(token, Jaringan(klien))
                    Triple(gh.periksaToken(), gh.repoTerbaru(8), 0)
                }
            }
            hasil.onSuccess { (cek, repo, _) ->
                val (profil, skop) = cek
                p.profil = profil
                tampil(profil)
                b.tvIzin.text = if (skop.isNotEmpty()) skop else "Token fine-grained: izin diatur langsung di GitHub."
                b.wadahRepo.removeAllViews()
                if (repo.isEmpty()) b.wadahRepo.addView(baris("Belum ada repo") {})
                for ((nama, url, privat) in repo) {
                    b.wadahRepo.addView(baris(if (privat) "$nama · privat" else nama) {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    })
                }
            }.onFailure {
                b.tvIzin.text = "Gagal memuat: ${it.message}"
            }
        }
    }
}
