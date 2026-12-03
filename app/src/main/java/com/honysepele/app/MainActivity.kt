package com.honysepele.app

import android.content.Intent
import android.graphics.PorterDuff
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.SimpleItemAnimator
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.honysepele.app.databinding.ActivityMainBinding
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import kotlin.coroutines.resume

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var adapter: ChatAdapter
    private lateinit var agen: Agen
    private val daftar = mutableListOf<Pesan>()
    private val langkah = HashMap<Int, Pesan>()
    private val ui = Handler(Looper.getMainLooper())
    private var sibuk = false
    private var mulaiKerja = 0L
    private var job: Job? = null

    private val ticker = object : Runnable {
        override fun run() {
            if (!sibuk) return
            val d = (System.currentTimeMillis() - mulaiKerja) / 1000
            binding.tvBannerJudul.text = String.format(Locale.US, "hony-ai bekerja · %02d:%02d", d / 60, d % 60)
            langkah.values.forEach { ubah(it) }
            ui.postDelayed(this, 1000)
        }
    }

    private val pantau = object : Pantau {
        override fun teks(t: String) { ui.post { tambah(Pesan(AI, t)) } }
        override fun status(t: String) { ui.post { binding.tvBannerStatus.text = t } }
        override fun mulai(id: Int, judul: String) {
            ui.post {
                val p = Pesan(PROSES, judul, S_JALAN, System.currentTimeMillis())
                langkah[id] = p
                tambah(p)
            }
        }
        override fun detail(id: Int, t: String) {
            ui.post {
                langkah[id]?.let {
                    it.detail = t
                    ubah(it)
                    if (t.isNotEmpty()) binding.tvBannerStatus.text = it.teks + " · " + t
                }
            }
        }
        override fun selesai(id: Int, ok: Boolean) {
            ui.post {
                langkah.remove(id)?.let {
                    it.status = if (ok) S_OK else S_GAGAL
                    it.selesai = System.currentTimeMillis()
                    it.detail = ""
                    ubah(it)
                    Riwayat.simpanUi(this@MainActivity, daftar)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        agen = Agen(applicationContext)
        daftar.addAll(Riwayat.muatUi(this))

        adapter = ChatAdapter(daftar)
        binding.rvChat.layoutManager = LinearLayoutManager(this)
        binding.rvChat.adapter = adapter
        (binding.rvChat.itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations = false

        if (daftar.isEmpty()) tambah(Pesan(AI, getString(R.string.sambutan)))
        else binding.rvChat.scrollToPosition(daftar.size - 1)

        isiChip()
        binding.btnPengaturan.setOnClickListener { startActivity(Intent(this, SettingsActivity::class.java)) }
        binding.ivAvatar.setOnClickListener {
            val tujuan = if (Pengaturan(this).profil != null) ProfilActivity::class.java else SettingsActivity::class.java
            startActivity(Intent(this, tujuan))
        }
        binding.btnBaru.setOnClickListener { chatBaru() }
        binding.btnKirim.setOnClickListener {
            val t = binding.etPesan.text?.toString().orEmpty().trim()
            if (t.isNotEmpty() && !sibuk) {
                binding.etPesan.text?.clear()
                kirimTeks(t)
            }
        }
        binding.btnStop.setOnClickListener {
            agen.berhenti()
            job?.cancel()
        }
        tangani(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        tangani(intent)
    }

    override fun onResume() {
        super.onResume()
        perbaruiHeader()
    }

    private fun tangani(i: Intent?) {
        if (i == null) return
        val perintah = i.getStringExtra("perintah") ?: return
        i.removeExtra("perintah")
        ui.post { kirimTeks(perintah) }
    }

    private fun perbaruiHeader() {
        val p = Pengaturan(this)
        val profil = p.profil
        val siap = p.siapAi() && p.tokenGithub.isNotEmpty()
        binding.tvNama.text = profil?.namaTampil ?: getString(R.string.app_name)
        binding.tvSub.text = when {
            !p.siapAi() -> getString(R.string.menyiapkan_ai)
            profil == null -> "hony-ai · ${p.model}"
            else -> "@${profil.login} · ${p.model}"
        }
        val warna = if (siap) 0xFF30D158.toInt() else 0xFFFF9F0A.toInt()
        binding.titikStatus.background.mutate().setColorFilter(warna, PorterDuff.Mode.SRC_ATOP)
        if (profil != null) Gambar.avatar(this, profil.avatar, binding.ivAvatar)
    }

    private fun isiChip() {
        val d = resources.displayMetrics.density
        val usul = listOf(
            "Tampilkan semua repo saya",
            "Cek build terakhir di repo saya",
            "Tampilkan issue yang masih terbuka",
            "Buat repo baru lengkap dengan README",
            "Ringkas aktivitas akun saya"
        )
        for (u in usul) {
            val tv = TextView(this)
            tv.text = u
            tv.setTextColor(0xFFFFFFFF.toInt())
            tv.textSize = 13f
            tv.setBackgroundResource(R.drawable.kaca_chip)
            tv.setPadding((14 * d).toInt(), (9 * d).toInt(), (14 * d).toInt(), (9 * d).toInt())
            val lp = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.marginEnd = (8 * d).toInt()
            tv.layoutParams = lp
            tv.setOnClickListener { kirimTeks(u) }
            binding.wadahChip.addView(tv)
        }
        aturChip()
    }

    private fun aturChip() {
        binding.barisChip.visibility = if (daftar.size <= 1 && !sibuk) View.VISIBLE else View.GONE
    }

    private fun tambah(p: Pesan) {
        daftar.add(p)
        adapter.notifyItemInserted(daftar.size - 1)
        binding.rvChat.scrollToPosition(daftar.size - 1)
        Riwayat.simpanUi(this, daftar)
        aturChip()
    }

    private fun ubah(p: Pesan) {
        val i = daftar.indexOf(p)
        if (i >= 0) adapter.notifyItemChanged(i)
    }

    private fun setSibuk(nilai: Boolean) {
        sibuk = nilai
        binding.banner.visibility = if (nilai) View.VISIBLE else View.GONE
        binding.btnKirim.isEnabled = !nilai
        binding.btnKirim.alpha = if (nilai) 0.4f else 1f
        if (nilai) {
            mulaiKerja = System.currentTimeMillis()
            binding.tvBannerStatus.text = ""
            ui.post(ticker)
        } else {
            ui.removeCallbacks(ticker)
            val sisa = langkah.values.toList()
            langkah.clear()
            sisa.forEach {
                it.status = S_BATAL
                it.selesai = System.currentTimeMillis()
                it.detail = ""
                ubah(it)
            }
            Riwayat.simpanUi(this, daftar)
        }
        aturChip()
    }

    private fun kirimTeks(teks: String) {
        if (teks.isBlank() || sibuk) return
        tambah(Pesan(PENGGUNA, teks))
        setSibuk(true)
        job = lifecycleScope.launch {
            try {
                agen.tanya(teks, pantau) { tanyaKonfirmasi(it) }
            } finally {
                setSibuk(false)
            }
        }
    }

    private fun chatBaru() {
        if (sibuk) return
        val jumlah = daftar.size
        daftar.clear()
        adapter.notifyItemRangeRemoved(0, jumlah)
        agen.reset()
        Riwayat.hapusUi(this)
        tambah(Pesan(AI, getString(R.string.sambutan)))
    }

    private suspend fun tanyaKonfirmasi(pesan: String): Boolean =
        suspendCancellableCoroutine { cont ->
            runOnUiThread {
                val dialog = MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.konfirmasi_judul)
                    .setMessage(pesan)
                    .setNegativeButton(R.string.batal) { _, _ -> if (cont.isActive) cont.resume(false) }
                    .setPositiveButton(R.string.ya_lanjut) { _, _ -> if (cont.isActive) cont.resume(true) }
                    .setOnCancelListener { if (cont.isActive) cont.resume(false) }
                    .create()
                dialog.show()
                cont.invokeOnCancellation { runOnUiThread { dialog.dismiss() } }
            }
        }
}
