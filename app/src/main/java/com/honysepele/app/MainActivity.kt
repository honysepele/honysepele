package com.honysepele.app

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.honysepele.app.databinding.ActivityMainBinding
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var adapter: ChatAdapter
    private lateinit var agen: Agen
    private val daftar = mutableListOf<Pesan>()
    private var sibuk = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        agen = Agen(applicationContext)
        daftar.addAll(Riwayat.muatUi(this))

        adapter = ChatAdapter(daftar)
        binding.rvChat.layoutManager = LinearLayoutManager(this)
        binding.rvChat.adapter = adapter

        if (daftar.isEmpty()) {
            tambah(Pesan(AI, getString(R.string.sambutan)))
        } else {
            binding.rvChat.scrollToPosition(daftar.size - 1)
        }

        binding.toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.menu_pengaturan -> {
                    startActivity(Intent(this, SettingsActivity::class.java))
                    true
                }
                R.id.menu_chat_baru -> {
                    chatBaru()
                    true
                }
                else -> false
            }
        }
        binding.btnKirim.setOnClickListener { kirim() }
    }

    private fun tambah(p: Pesan) {
        daftar.add(p)
        adapter.notifyItemInserted(daftar.size - 1)
        binding.rvChat.scrollToPosition(daftar.size - 1)
        Riwayat.simpanUi(this, daftar)
    }

    private fun setSibuk(nilai: Boolean) {
        sibuk = nilai
        binding.progress.visibility = if (nilai) View.VISIBLE else View.GONE
        binding.btnKirim.isEnabled = !nilai
    }

    private fun kirim() {
        val teks = binding.etPesan.text?.toString().orEmpty().trim()
        if (teks.isEmpty() || sibuk) return
        binding.etPesan.text?.clear()
        tambah(Pesan(PENGGUNA, teks))
        setSibuk(true)
        lifecycleScope.launch {
            try {
                agen.tanya(
                    teks = teks,
                    onTeks = { runOnUiThread { tambah(Pesan(AI, it)) } },
                    onAlat = { runOnUiThread { tambah(Pesan(ALAT_PESAN, it)) } },
                    konfirmasi = { tanyaKonfirmasi(it) }
                )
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
                    .setPositiveButton(R.string.ya_hapus) { _, _ -> if (cont.isActive) cont.resume(true) }
                    .setOnCancelListener { if (cont.isActive) cont.resume(false) }
                    .create()
                dialog.show()
                cont.invokeOnCancellation { runOnUiThread { dialog.dismiss() } }
            }
        }
}
