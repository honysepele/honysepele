package com.honysepele.app

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.CheckedTextView
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.honysepele.app.databinding.ActivityPengaturanBinding
import com.honysepele.app.databinding.DialogModelBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class SettingsActivity : AppCompatActivity() {

    private lateinit var b: ActivityPengaturanBinding
    private lateinit var p: Pengaturan
    private val ui = Handler(Looper.getMainLooper())

    /** Untuk membaca daftar model dan akun GitHub. */
    private val klien = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    /** Untuk uji model: sebagian model berpikir lama, jadi waktu bacanya lebih panjang. */
    private val klienUji = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    private var jobAi: Job? = null
    private var jobGh: Job? = null
    private var jobUji: Job? = null
    private var mengisi = false

    private val periksaAi = Runnable { verifikasiAi(false) }
    private val periksaGh = Runnable { verifikasiGh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityPengaturanBinding.inflate(layoutInflater)
        setContentView(b.root)
        Tema.terapkan(this)
        Gambar.banner(this, R.drawable.foto_banner_rumput, b.ivBanner)
        b.barisTema.text = Tema.aktif(this).nama
        b.barisTema.setOnClickListener { pilihTema() }
        p = Pengaturan(this)

        mengisi = true
        b.etAi.setText(p.kunciAi)
        b.etGithub.setText(p.tokenGithub)
        mengisi = false
        b.swKonfirmasi.isChecked = p.konfirmasiHapus
        b.swAnimasi.isChecked = p.animasi
        tampilModel()
        tampilRingkasan()
        if (p.kunciAi.isNotEmpty() && p.siapAi()) {
            status(b.tvStatusAi, getString(R.string.status_ai_siap, p.model), R.color.hijau)
            segarkanKatalog()
        }
        p.profil?.let { status(b.tvStatusGh, "Terhubung sebagai @${it.login}", R.color.hijau) }

        b.btnKembali.setOnClickListener { finish() }
        b.swKonfirmasi.setOnCheckedChangeListener { _, ya -> p.konfirmasiHapus = ya }
        b.swAnimasi.setOnCheckedChangeListener { _, ya -> p.animasi = ya }

        b.etAi.doAfterTextChanged {
            if (mengisi) return@doAfterTextChanged
            ui.removeCallbacks(periksaAi)
            ui.postDelayed(periksaAi, 800)
        }
        b.etGithub.doAfterTextChanged {
            if (mengisi) return@doAfterTextChanged
            ui.removeCallbacks(periksaGh)
            ui.postDelayed(periksaGh, 800)
        }
        b.btnTempelAi.setOnClickListener { tempel(b.etAi) }
        b.btnTempelGh.setOnClickListener { tempel(b.etGithub) }
        b.btnUjiAi.setOnClickListener { verifikasiAi(true) }
        b.btnMuatModel.setOnClickListener { verifikasiAi(true) }
        b.barisModel.setOnClickListener { pilihModel() }
        b.btnBuatToken.setOnClickListener {
            val u = "https://github.com/settings/tokens/new?scopes=repo,workflow,delete_repo,gist,user&description=honysepele"
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)))
        }
    }

    override fun onDestroy() {
        ui.removeCallbacks(periksaAi)
        ui.removeCallbacks(periksaGh)
        super.onDestroy()
    }

    private fun status(tv: TextView, teks: String, warna: Int) {
        tv.text = teks
        tv.setTextColor(ContextCompat.getColor(this, warna))
    }

    private fun tempel(et: EditText) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val t = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        if (t.isNotBlank()) et.setText(t.trim())
    }

    private fun tampilModel() {
        b.tvModel.text = p.model.ifEmpty { getString(R.string.model_kosong) }
        val n = p.daftarModel.size
        b.tvJumlahModel.text = if (n > 0) "$n model" else ""
    }

    private fun tampilRingkasan() {
        val s = p.statusModel
        if (s.isEmpty()) {
            b.tvHasilUji.text = getString(R.string.uji_belum)
            return
        }
        val ok = s.values.count { it == "ok" }
        val gagal = s.values.count { it == "gagal" }
        val ragu = s.values.count { it == "ragu" }
        b.tvHasilUji.text = "Hasil uji: $ok lulus, $gagal gagal, $ragu belum pasti"
    }

    /** Membaca ulang daftar model dari penyedia setiap Pengaturan dibuka, tanpa menguji. */
    private fun segarkanKatalog() {
        val pen = Penyedia.kode(p.penyedia) ?: return
        val k = p.kunciAi
        lifecycleScope.launch {
            val m = withContext(Dispatchers.IO) {
                try {
                    pen.katalog(Jaringan(klien), k).model
                } catch (e: Exception) {
                    null
                }
            }
            if (!m.isNullOrEmpty()) {
                p.daftarModel = m
                tampilModel()
            }
        }
    }

    private fun pilihTema() {
        val semua = Tema.SEMUA
        val sekarang = Tema.aktif(this).kode
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.pilih_tema)
            .setSingleChoiceItems(
                Array(semua.size) { semua[it].nama + "  -  " + semua[it].ket },
                semua.indexOfFirst { it.kode == sekarang }
            ) { d, which ->
                Tema.simpan(this, semua[which].kode)
                d.dismiss()
                recreate()
            }
            .show()
    }

    private fun lebihDulu(pertama: String?, daftar: List<String>): List<String> =
        if (pertama == null) daftar else listOf(pertama) + daftar.filter { it != pertama }

    private fun ringkasGagal(hasil: List<HasilUji>): String {
        val h = hasil.firstOrNull { it.http == 401 || it.http == 403 } ?: hasil.firstOrNull()
            ?: return "Tidak ada model yang bisa diuji."
        val tambahan = if (hasil.size > 1) " (${hasil.size} model dicoba)" else ""
        return "${h.model}: ${h.pesan}$tambahan"
    }

    /**
     * Kunci diterapkan hanya bila lulus uji sungguhan: penyedia dikenali, daftar model terbaca,
     * lalu satu model benar-benar memanggil tool dan menerima hasilnya kembali.
     * Bila gagal, kunci lama tetap dipakai dan tidak ada yang tertimpa.
     */
    private fun verifikasiAi(paksa: Boolean) {
        val k = b.etAi.text?.toString().orEmpty().trim()
        if (k.isEmpty()) {
            p.hapusAi()
            tampilModel()
            tampilRingkasan()
            status(b.tvStatusAi, getString(R.string.bantuan_kunci_ai), R.color.teks_samar)
            return
        }
        if (!paksa && k == p.kunciAi && p.siapAi()) return
        status(b.tvStatusAi, getString(R.string.mendeteksi), R.color.teks_samar)
        jobAi?.cancel()
        jobAi = lifecycleScope.launch {
            val d = withContext(Dispatchers.IO) {
                try {
                    Penyedia.deteksi(Jaringan(klien), k)
                } catch (e: Exception) {
                    HasilDeteksi(null, emptyList(), "Gagal mendeteksi penyedia: ${e.message ?: e.javaClass.simpleName}")
                }
            }
            val pen = d.penyedia
            if (pen == null) {
                status(b.tvStatusAi, "Kunci belum diterapkan. ${d.alasan}", R.color.merah)
                return@launch
            }
            val daftar = d.model
            val urut = lebihDulu(p.model.takeIf { paksa && it in daftar }, pen.urutkan(daftar))
            val (lulus, hasil) = UjiAi.pertamaLulus(klienUji, k, pen, urut, 6) { i, n, m ->
                status(b.tvStatusAi, "Menguji AI ($i dari $n): $m", R.color.teks_samar)
            }
            if (lulus == null) {
                // Kunci sah tetapi ujinya terhenti karena kuota, server sibuk, atau jaringan: terapkan saja.
                val belumPasti = hasil.isNotEmpty() && hasil.all { it.tidakPasti }
                if (belumPasti) {
                    val lamaPen = if (pen.kode == p.penyedia) p.statusModel else emptyMap()
                    p.kunciAi = k
                    p.penyedia = pen.kode
                    p.daftarModel = daftar
                    p.statusModel = lamaPen + hasil.associate { it.model to it.label() }
                    p.model = hasil.first().model
                    tampilModel()
                    tampilRingkasan()
                    status(
                        b.tvStatusAi,
                        "Kunci ${pen.kode} diterapkan dengan model ${p.model}, tetapi ujinya belum pasti: ${ringkasGagal(hasil)}",
                        R.color.teks_samar
                    )
                    return@launch
                }
                val aktif = if (p.siapAi()) " Yang masih aktif: ${p.model}." else ""
                status(b.tvStatusAi, "Kunci belum diterapkan. Uji AI gagal. ${ringkasGagal(hasil)}$aktif", R.color.merah)
                return@launch
            }
            val lama = if (pen.kode == p.penyedia) p.statusModel else emptyMap()
            p.kunciAi = k
            p.penyedia = pen.kode
            p.daftarModel = daftar
            p.statusModel = lama + hasil.associate { it.model to it.label() }
            if (p.model !in daftar || p.statusModel[p.model] != "ok") p.model = lulus.model
            tampilModel()
            tampilRingkasan()
            status(b.tvStatusAi, getString(R.string.status_ai_lulus, p.model, daftar.size), R.color.hijau)
        }
    }

    private fun verifikasiGh() {
        val k = b.etGithub.text?.toString().orEmpty().trim()
        if (k.isEmpty()) {
            p.hapusGithub()
            status(b.tvStatusGh, getString(R.string.bantuan_token_github), R.color.teks_samar)
            return
        }
        if (k == p.tokenGithub && p.profil != null) return
        status(b.tvStatusGh, "Memeriksa token...", R.color.teks_samar)
        jobGh?.cancel()
        jobGh = lifecycleScope.launch {
            val hasil = withContext(Dispatchers.IO) {
                runCatching { GitHub(k, Jaringan(klien)).periksaToken() }
            }
            hasil.onSuccess { (profil, skop) ->
                p.tokenGithub = k
                p.profil = profil
                val kurang = skop.isNotEmpty() && (!skop.contains("repo") || !skop.contains("workflow"))
                if (kurang) status(b.tvStatusGh, "@${profil.login} terhubung, tetapi izin kurang: butuh repo dan workflow", R.color.hijau)
                else status(b.tvStatusGh, "Terhubung sebagai @${profil.login}", R.color.hijau)
                Toast.makeText(this@SettingsActivity, "Profil @${profil.login} dimuat", Toast.LENGTH_SHORT).show()
            }.onFailure {
                status(b.tvStatusGh, it.message ?: "Token tidak valid", R.color.merah)
            }
        }
    }

    private fun peringkat(st: String?): Int = when (st) {
        "ok" -> 0
        null -> 1
        "ragu" -> 2
        else -> 3
    }

    private fun baris(m: String, st: String?): CharSequence {
        val ket = when (st) {
            "ok" -> "Lulus uji"
            "gagal" -> "Gagal uji"
            "ragu" -> "Belum pasti (kuota atau server sibuk)"
            else -> "Belum diuji"
        }
        val warna = when (st) {
            "ok" -> R.color.hijau
            "gagal" -> R.color.merah
            else -> R.color.teks_samar
        }
        val sb = SpannableStringBuilder(m)
        val awal = sb.length
        sb.append("\n").append(ket)
        sb.setSpan(RelativeSizeSpan(0.82f), awal, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sb.setSpan(ForegroundColorSpan(ContextCompat.getColor(this, warna)), awal, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return sb
    }

    private fun pilihModel() {
        val semua = p.daftarModel
        if (semua.isEmpty()) {
            Toast.makeText(this, "Tempel kunci API dulu", Toast.LENGTH_SHORT).show()
            return
        }
        val pen = Penyedia.kode(p.penyedia)
        val dasar = pen?.urutkan(semua) ?: semua
        val v = DialogModelBinding.inflate(layoutInflater)
        var hasilUji: Map<String, String> = p.statusModel
        val tampil = ArrayList<String>()

        val adapter = object : ArrayAdapter<String>(this, R.layout.item_model, tampil) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val t = super.getView(position, convertView, parent) as CheckedTextView
                val m = getItem(position).orEmpty()
                t.isChecked = m == p.model
                t.text = baris(m, hasilUji[m])
                return t
            }
        }

        fun muatUlang() {
            val q = v.etCari.text?.toString().orEmpty().trim()
            val urut = dasar
                .filter { q.isEmpty() || it.contains(q, ignoreCase = true) }
                .sortedBy { peringkat(hasilUji[it]) }
            tampil.clear()
            tampil.addAll(urut)
            adapter.notifyDataSetChanged()
        }

        v.lvModel.adapter = adapter
        muatUlang()
        v.etCari.doAfterTextChanged { muatUlang() }

        val dlg = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.label_model)
            .setView(v.root)
            .setNegativeButton(R.string.batal, null)
            .create()

        v.lvModel.setOnItemClickListener { _, _, pos, _ ->
            adapter.getItem(pos)?.let {
                p.model = it
                tampilModel()
                if (hasilUji[it] == "gagal") {
                    Toast.makeText(this, "Model ini gagal uji, AI bisa error. Pilih yang lulus uji.", Toast.LENGTH_LONG).show()
                }
            }
            dlg.dismiss()
        }

        v.btnUjiSemua.setOnClickListener {
            val pen2 = pen ?: return@setOnClickListener
            if (jobUji?.isActive == true) return@setOnClickListener
            val target = dasar.take(24)
            v.tvProgres.text = "Menguji 0 dari ${target.size}"
            jobUji = lifecycleScope.launch {
                UjiAi.ujiBanyak(klienUji, p.kunciAi, pen2, target) { n, total, h ->
                    hasilUji = hasilUji + (h.model to h.label())
                    p.statusModel = p.statusModel + (h.model to h.label())
                    v.tvProgres.text = "Menguji $n dari $total"
                    muatUlang()
                }
                v.tvProgres.text = "Selesai. Model lulus uji ada di urutan atas."
                tampilRingkasan()
            }
        }
        dlg.show()
    }
}
