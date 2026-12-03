package com.honysepele.app

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.CheckedTextView
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.honysepele.app.databinding.ActivityPengaturanBinding
import com.honysepele.app.databinding.DialogModelBinding
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class SettingsActivity : AppCompatActivity() {

    private lateinit var b: ActivityPengaturanBinding
    private lateinit var p: Pengaturan
    private val ui = Handler(Looper.getMainLooper())
    private val klien = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()
    private var jobAi: Job? = null
    private var jobGh: Job? = null
    private var mengisi = false

    private val periksaAi = Runnable { verifikasiAi(false) }
    private val periksaGh = Runnable { verifikasiGh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityPengaturanBinding.inflate(layoutInflater)
        setContentView(b.root)
        p = Pengaturan(this)

        mengisi = true
        b.etAi.setText(p.kunciAi)
        b.etGithub.setText(p.tokenGithub)
        mengisi = false
        b.swKonfirmasi.isChecked = p.konfirmasiHapus
        tampilModel()
        if (p.kunciAi.isNotEmpty() && p.siapAi()) status(b.tvStatusAi, "✓ Terhubung ke hony-ai", R.color.hijau)
        p.profil?.let { status(b.tvStatusGh, "✓ Terhubung sebagai @${it.login}", R.color.hijau) }

        b.btnKembali.setOnClickListener { finish() }
        b.swKonfirmasi.setOnCheckedChangeListener { _, ya -> p.konfirmasiHapus = ya }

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

    private fun status(tv: android.widget.TextView, teks: String, warna: Int) {
        tv.text = teks
        tv.setTextColor(androidx.core.content.ContextCompat.getColor(this, warna))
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

    private fun verifikasiAi(paksa: Boolean) {
        val k = b.etAi.text?.toString().orEmpty().trim()
        if (k.isEmpty()) {
            p.hapusAi()
            tampilModel()
            status(b.tvStatusAi, getString(R.string.bantuan_kunci_ai), R.color.teks_samar)
            return
        }
        if (!paksa && k == p.kunciAi && p.siapAi()) return
        status(b.tvStatusAi, "Mendeteksi penyedia dan model…", R.color.teks_samar)
        jobAi?.cancel()
        jobAi = lifecycleScope.launch {
            val hasil = withContext(Dispatchers.IO) {
                try {
                    Penyedia.deteksi(Jaringan(klien), k)
                } catch (e: Exception) {
                    null
                }
            }
            if (hasil == null) {
                status(b.tvStatusAi, "✗ Kunci ditolak, atau tidak ada koneksi internet", R.color.merah)
                return@launch
            }
            val (pen, model) = hasil
            p.kunciAi = k
            p.penyedia = pen.kode
            p.daftarModel = model
            if (p.model !in model) p.model = pen.pilihUtama(model) ?: model.first()
            tampilModel()
            status(b.tvStatusAi, "✓ Terhubung ke hony-ai · ${model.size} model tersedia", R.color.hijau)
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
        status(b.tvStatusGh, "Memeriksa token…", R.color.teks_samar)
        jobGh?.cancel()
        jobGh = lifecycleScope.launch {
            val hasil = withContext(Dispatchers.IO) {
                runCatching { GitHub(k, Jaringan(klien)).periksaToken() }
            }
            hasil.onSuccess { (profil, skop) ->
                p.tokenGithub = k
                p.profil = profil
                val kurang = skop.isNotEmpty() && (!skop.contains("repo") || !skop.contains("workflow"))
                if (kurang) status(b.tvStatusGh, "✓ @${profil.login} · izin kurang: butuh repo dan workflow", R.color.hijau)
                else status(b.tvStatusGh, "✓ Terhubung sebagai @${profil.login}", R.color.hijau)
                Toast.makeText(this@SettingsActivity, "Profil @${profil.login} dimuat", Toast.LENGTH_SHORT).show()
            }.onFailure {
                status(b.tvStatusGh, "✗ ${it.message ?: "Token tidak valid"}", R.color.merah)
            }
        }
    }

    private fun pilihModel() {
        val semua = p.daftarModel
        if (semua.isEmpty()) {
            Toast.makeText(this, "Tempel kunci API dulu", Toast.LENGTH_SHORT).show()
            return
        }
        val v = DialogModelBinding.inflate(layoutInflater)
        val adapter = object : ArrayAdapter<String>(this, R.layout.item_model, ArrayList(semua)) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val t = super.getView(position, convertView, parent) as CheckedTextView
                t.isChecked = getItem(position) == p.model
                return t
            }
        }
        v.lvModel.adapter = adapter
        v.etCari.doAfterTextChanged {
            val q = it?.toString().orEmpty().trim()
            adapter.clear()
            adapter.addAll(if (q.isEmpty()) semua else semua.filter { m -> m.contains(q, ignoreCase = true) })
            adapter.notifyDataSetChanged()
        }
        val dlg = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.label_model)
            .setView(v.root)
            .setNegativeButton(R.string.batal, null)
            .create()
        v.lvModel.setOnItemClickListener { _, _, pos, _ ->
            adapter.getItem(pos)?.let {
                p.model = it
                tampilModel()
            }
            dlg.dismiss()
        }
        dlg.show()
    }
}
