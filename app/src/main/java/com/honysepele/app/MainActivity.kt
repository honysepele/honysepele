package com.honysepele.app

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.content.ActivityNotFoundException
import android.speech.RecognizerIntent
import android.text.InputType
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.widget.doAfterTextChanged
import android.os.Handler
import android.os.Looper
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageButton
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.SimpleItemAnimator
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.honysepele.app.databinding.ActivityMainBinding
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var adapter: ChatAdapter
    private lateinit var sesi: SesiKerja
    private val ui = Handler(Looper.getMainLooper())
    private var dialogKonf: AlertDialog? = null
    private var sudahMintaIzin = false

    private val izinNotif = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private val suara = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == RESULT_OK) {
            val hasil = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            if (hasil.isNotBlank()) {
                val et = binding.etPesan
                val lama = et.text?.toString().orEmpty().trim()
                et.setText(if (lama.isEmpty()) hasil else "$lama $hasil")
                et.setSelection(et.text?.length ?: 0)
            }
        }
    }

    private val ticker = object : Runnable {
        override fun run() {
            if (!::sesi.isInitialized || !sesi.sibuk) return
            isiBanner()
            sesi.langkah.values.toList().forEach { p ->
                val i = sesi.pesan.indexOf(p)
                if (i >= 0) adapter.notifyItemChanged(i)
            }
            ui.postDelayed(this, 1000)
        }
    }

    /** Kejadian dari mesin. Hanya percakapan yang sedang tampil yang menyentuh layar. */
    private val pendengar: (String, Int, Int) -> Unit = { id, jenis, i ->
        if (::sesi.isInitialized && id == sesi.id) {
            when (jenis) {
                Mesin.J_TAMBAH -> {
                    adapter.notifyItemInserted(i)
                    binding.rvChat.scrollToPosition(i)
                }
                Mesin.J_UBAH -> adapter.notifyItemChanged(i)
                Mesin.J_SEMUA -> adapter.notifyDataSetChanged()
            }
            segarkanStatus()
        } else if (jenis == Mesin.J_STATUS) {
            isiBanner()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val tema = Tema.aktif(this)
        temaDipakai = tema.kode
        Tema.terapkan(this)
        if (tema.kode != "malam") {
            binding.ivLatar.visibility = View.GONE
            binding.scrimLatar.visibility = View.GONE
        }
        binding.btnKirim.background = Tema.tombolBulat(tema)
        binding.etPesan.hint = Harian.petunjuk()
        siapkanHero()
        isiPerintah()

        binding.rvChat.layoutManager = LinearLayoutManager(this)
        (binding.rvChat.itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations = false
        tampilkan()

        binding.ivAvatar.setOnClickListener {
            val tujuan = if (Pengaturan(this).profil != null) ProfilActivity::class.java else SettingsActivity::class.java
            startActivity(Intent(this, tujuan))
        }
        binding.btnSuara.setOnClickListener { mulaiSuara() }
        binding.btnMenu.setOnClickListener { bukaMenu() }
        binding.btnKirim.setOnClickListener {
            val t = binding.etPesan.text?.toString().orEmpty().trim()
            if (t.isNotEmpty() && kirimTeks(t)) binding.etPesan.text?.clear()
        }
        binding.btnStop.setOnClickListener { Mesin.berhenti(sesi) }
        tangani(intent)
    }

    // ---------- Kartu animasi dan teks harian ----------

    private fun siapkanHero() {
        binding.gifHero.muat(R.raw.gif_latar_hony, 22 * resources.displayMetrics.density)
        binding.gifHero.animasi = Pengaturan(this).animasi

        binding.tvTanggalHero.text = "hony-ai · ${Harian.tanggal()}"
        binding.tvHariIni.text = Harian.teksHariIni(this)

        // Teks baru dari hony-ai dibuat sekali per hari. Selama menunggu, teks bawaan tetap tampil.
        lifecycleScope.launch {
            val baru = Harian.segarkan(applicationContext) ?: return@launch
            binding.tvHariIni.animate().alpha(0f).setDuration(250).withEndAction {
                binding.tvHariIni.text = baru
                binding.tvHariIni.animate().alpha(1f).setDuration(250).start()
            }.start()
        }

        // Kartu disembunyikan saat papan ketik terbuka atau layar mendatar, supaya daftar chat tetap luas.
        binding.root.viewTreeObserver.addOnGlobalLayoutListener {
            val r = Rect()
            binding.root.getWindowVisibleDisplayFrame(r)
            val tinggi = binding.root.rootView.height
            val papanTerbuka = tinggi - r.bottom > tinggi * 0.15f
            val mendatar = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            val tampil = if (papanTerbuka || mendatar) View.GONE else View.VISIBLE
            if (binding.heroChat.visibility != tampil) binding.heroChat.visibility = tampil
        }
    }

    override fun onStart() {
        super.onStart()
        Mesin.pendengar = pendengar
        adapter.notifyDataSetChanged()
        segarkanStatus()
    }

    override fun onStop() {
        if (Mesin.pendengar === pendengar) Mesin.pendengar = null
        ui.removeCallbacks(ticker)
        super.onStop()
    }

    override fun onDestroy() {
        dialogKonf?.dismiss()
        dialogKonf = null
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        tangani(intent)
    }

    private var temaDipakai = ""

    override fun onResume() {
        super.onResume()
        if (Tema.aktif(this).kode != temaDipakai) {
            recreate()
            return
        }
        perbaruiHeader()
        binding.gifHero.animasi = Pengaturan(this).animasi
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
        if (profil != null && profil.avatar.isNotBlank()) Gambar.avatar(this, profil.avatar, binding.ivAvatar)
        else Gambar.bawaan(this, binding.ivAvatar)
        if (profil != null) {
            binding.tvStatHero.text = "@${profil.login} · ${profil.repo} repo · ${profil.pengikut} pengikut"
            binding.tvStatHero.visibility = View.VISIBLE
        } else {
            binding.tvStatHero.visibility = View.GONE
        }
    }

    // ---------- Percakapan yang tampil ----------

    /** Menampilkan percakapan yang sedang aktif di penyimpanan. Percakapan lain tetap bekerja di latar. */
    private fun tampilkan() {
        dialogKonf?.dismiss()
        dialogKonf = null
        sesi = Mesin.sesi(this, Riwayat.aktif(this))
        adapter = ChatAdapter(sesi.pesan) { menuPesan(it) }
        binding.rvChat.adapter = adapter
        if (sesi.pesan.isNotEmpty()) binding.rvChat.scrollToPosition(sesi.pesan.size - 1)
        segarkanStatus()
    }

    private fun isiBanner() {
        val lain = Mesin.jumlahSibuk() - if (sesi.sibuk) 1 else 0
        val tambahan = if (lain > 0) " · $lain chat lain bekerja" else ""
        if (sesi.sibuk) {
            val d = (System.currentTimeMillis() - sesi.mulai) / 1000
            binding.tvBannerJudul.text = String.format(Locale.US, "hony-ai bekerja · %02d:%02d", d / 60, d % 60) + tambahan
        } else if (lain > 0) {
            binding.banner.visibility = View.VISIBLE
            binding.tvBannerJudul.text = "$lain chat lain sedang bekerja"
            binding.tvBannerStatus.text = "Buka Riwayat untuk berpindah"
        }
    }

    private fun segarkanStatus() {
        val lain = Mesin.jumlahSibuk() - if (sesi.sibuk) 1 else 0
        binding.banner.visibility = if (sesi.sibuk || lain > 0) View.VISIBLE else View.GONE
        binding.btnStop.visibility = if (sesi.sibuk) View.VISIBLE else View.GONE
        binding.btnKirim.isEnabled = !sesi.sibuk
        binding.btnKirim.alpha = if (sesi.sibuk) 0.4f else 1f
        ui.removeCallbacks(ticker)
        if (sesi.sibuk) {
            binding.tvBannerStatus.text = sesi.status
            isiBanner()
            ui.postDelayed(ticker, 1000)
        } else {
            isiBanner()
        }
        periksaKonfirmasi()
    }

    private fun periksaKonfirmasi() {
        val k = sesi.konfirmasi
        if (k == null) {
            dialogKonf?.dismiss()
            dialogKonf = null
            return
        }
        if (dialogKonf != null) return
        dialogKonf = Tema.dialog(this)
            .setTitle(R.string.konfirmasi_judul)
            .setMessage(k.teks)
            .setCancelable(false)
            .setNegativeButton(R.string.batal) { _, _ ->
                dialogKonf = null
                Mesin.jawab(sesi, false)
            }
            .setPositiveButton(R.string.ya_lanjut) { _, _ ->
                dialogKonf = null
                Mesin.jawab(sesi, true)
            }
            .show()
    }

    private fun mintaIzinNotifikasi() {
        if (Build.VERSION.SDK_INT < 33 || sudahMintaIzin) return
        sudahMintaIzin = true
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            izinNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun kirimTeks(teks: String): Boolean {
        if (teks.isBlank() || sesi.sibuk) return false
        if (Mesin.jumlahSibuk() >= Mesin.MAKS_BERSAMAAN) {
            Toast.makeText(this, "Paling banyak ${Mesin.MAKS_BERSAMAAN} chat bekerja bersamaan", Toast.LENGTH_SHORT).show()
            return false
        }
        mintaIzinNotifikasi()
        return Mesin.kirim(this, sesi, teks)
    }

    private fun chatBaru() {
        Riwayat.baru(this)
        tampilkan()
    }

    // ---------- Menu chat ----------

    private fun bukaMenu() {
        val sheet = com.google.android.material.bottomsheet.BottomSheetDialog(this)
        val v = com.honysepele.app.databinding.SheetMenuBinding.inflate(layoutInflater)
        v.root.background = Tema.latarSheet(this)
        sheet.setContentView(v.root)
        fun aksi(tampil: () -> Unit): View.OnClickListener = View.OnClickListener {
            sheet.dismiss()
            tampil()
        }
        v.tileRiwayat.setOnClickListener(aksi { bukaRiwayat() })
        v.tileBaru.setOnClickListener(aksi { chatBaru() })
        v.tilePengaturan.setOnClickListener(aksi { startActivity(Intent(this, SettingsActivity::class.java)) })
        v.aksiBersihkan.setOnClickListener(aksi { bersihkanChat() })
        v.aksiSalin.setOnClickListener(aksi { salin(teksChat()) })
        v.aksiBagikan.setOnClickListener(aksi { bagikanChat() })
        v.aksiPerbaiki.setOnClickListener(aksi {
            kirimTeks(
                "Cek build terakhir di repo saya yang paling baru. Jika gagal: baca log dengan get_build_log, " +
                    "temukan akar masalahnya, baca file terkait, perbaiki, lalu pantau build baru sampai berhasil. " +
                    "Jangan mengulang pemantauan tanpa mengubah apa pun."
            )
        })
        v.aksiLanjut.setOnClickListener(aksi { kirimTeks("lanjut") })
        sheet.show()
        (v.root.parent as? View)?.setBackgroundColor(android.graphics.Color.TRANSPARENT)
    }

    private fun bersihkanChat() {
        if (sesi.sibuk) {
            Toast.makeText(this, R.string.hentikan_dulu, Toast.LENGTH_SHORT).show()
            return
        }
        Tema.dialog(this)
            .setTitle(R.string.bersihkan_chat)
            .setMessage(R.string.bersihkan_isi)
            .setNegativeButton(R.string.batal, null)
            .setPositiveButton(R.string.hapus) { _, _ ->
                Mesin.bersihkan(applicationContext, sesi)
                Toast.makeText(this, R.string.chat_bersih, Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun teksChat(): String {
        val sb = StringBuilder("honysepele · ${Harian.tanggal()}\n\n")
        for (p in sesi.pesan) {
            when (p.peran) {
                PENGGUNA -> sb.append("Anda:\n").append(p.teks).append("\n\n")
                AI -> sb.append("hony-ai:\n").append(p.teks).append("\n\n")
                else -> sb.append(p.teks).append("\n\n")
            }
        }
        return sb.toString().trim()
    }

    // ---------- Hapus dan salin pesan ----------

    private fun menuPesan(i: Int) {
        if (i < 0 || i >= sesi.pesan.size) return
        val p = sesi.pesan[i]
        if (p.status == S_JALAN) {
            Toast.makeText(this, "Langkah ini masih berjalan", Toast.LENGTH_SHORT).show()
            return
        }
        val label = ArrayList<String>()
        val kode = ArrayList<String>()
        label.add(getString(R.string.salin)); kode.add("salin")
        if (p.peran == PENGGUNA) {
            label.add(getString(R.string.kirim_ulang)); kode.add("ulang")
        }
        label.add(getString(R.string.bagikan_chat)); kode.add("bagikan")
        label.add(getString(R.string.hapus)); kode.add("hapus")
        Tema.dialog(this)
            .setItems(label.toTypedArray()) { _, which ->
                when (kode[which]) {
                    "salin" -> salin(p.teks)
                    "ulang" -> kirimTeks(p.teks)
                    "bagikan" -> bagikanChat()
                    else -> Mesin.hapusPesan(applicationContext, sesi, p)
                }
            }
            .show()
    }

    private fun salin(teks: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("pesan", teks))
        Toast.makeText(this, R.string.tersalin, Toast.LENGTH_SHORT).show()
    }

    // ---------- Perintah cepat ----------

    private fun chip(teks: String): TextView {
        val d = resources.displayMetrics.density
        return TextView(this).apply {
            text = teks
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.putih))
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            isSingleLine = true
            background = ContextCompat.getDrawable(this@MainActivity, R.drawable.kaca_chip)
            setPadding((14 * d).toInt(), (8 * d).toInt(), (14 * d).toInt(), (8 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = (8 * d).toInt() }
        }
    }

    private fun isiPerintah() {
        val baris = binding.barisPerintah
        baris.removeAllViews()
        PerintahCepat.daftar(this).forEachIndexed { i, item ->
            val v = chip(item.label)
            v.setOnClickListener { pakaiPerintah(item) }
            v.setOnLongClickListener {
                tanyaHapusPerintah(i)
                true
            }
            baris.addView(v)
        }
        val tambah = chip(getString(R.string.tambah_perintah))
        tambah.setOnClickListener { dialogTambahPerintah() }
        baris.addView(tambah)
    }

    private fun pakaiPerintah(item: ItemPerintah) {
        if (item.teks.endsWith(" ")) {
            val et = binding.etPesan
            et.setText(item.teks)
            et.setSelection(et.text?.length ?: 0)
            et.requestFocus()
            (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                .showSoftInput(et, InputMethodManager.SHOW_IMPLICIT)
        } else if (sesi.sibuk) {
            Toast.makeText(this, R.string.masih_bekerja, Toast.LENGTH_SHORT).show()
        } else {
            kirimTeks(item.teks)
        }
    }

    private fun dialogTambahPerintah() {
        val d = resources.displayMetrics.density
        val et = EditText(this).apply {
            hint = getString(R.string.hint_perintah)
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.putih))
            setHintTextColor(ContextCompat.getColor(this@MainActivity, R.color.teks_redup))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE
            maxLines = 4
        }
        val wadah = FrameLayout(this).apply {
            setPadding((20 * d).toInt(), (8 * d).toInt(), (20 * d).toInt(), 0)
            addView(et)
        }
        Tema.dialog(this)
            .setTitle(R.string.perintah_baru)
            .setView(wadah)
            .setNegativeButton(R.string.batal, null)
            .setPositiveButton(R.string.simpan_perintah) { _, _ ->
                val t = et.text?.toString().orEmpty().trim()
                if (t.isNotEmpty()) {
                    PerintahCepat.tambah(this, t)
                    isiPerintah()
                }
            }
            .show()
    }

    private fun tanyaHapusPerintah(indeks: Int) {
        Tema.dialog(this)
            .setTitle(R.string.hapus_perintah_judul)
            .setNegativeButton(R.string.batal, null)
            .setNeutralButton(R.string.kembalikan_bawaan) { _, _ ->
                PerintahCepat.reset(this)
                isiPerintah()
            }
            .setPositiveButton(R.string.hapus) { _, _ ->
                PerintahCepat.hapus(this, indeks)
                isiPerintah()
            }
            .show()
    }

    // ---------- Suara dan berbagi ----------

    private fun mulaiSuara() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, getString(R.string.bicara_sekarang))
        try {
            suara.launch(i)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, R.string.suara_tidak_ada, Toast.LENGTH_LONG).show()
        }
    }

    private fun bagikanChat() {
        val sb = StringBuilder("honysepele · ${Harian.tanggal()}\n\n")
        for (p in sesi.pesan) {
            when (p.peran) {
                PENGGUNA -> sb.append("Anda:\n").append(p.teks).append("\n\n")
                AI -> sb.append("hony-ai:\n").append(p.teks).append("\n\n")
                else -> sb.append("• ").append(p.teks).append("\n")
            }
        }
        val kirim = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "Chat honysepele")
            .putExtra(Intent.EXTRA_TEXT, sb.toString().trim())
        startActivity(Intent.createChooser(kirim, getString(R.string.bagikan_chat)))
    }

    // ---------- Riwayat percakapan ----------

    private fun bukaRiwayat() {
        val isi = LayoutInflater.from(this).inflate(R.layout.dialog_riwayat, null)
        val lv = isi.findViewById<ListView>(R.id.lvRiwayat)
        val kosong = isi.findViewById<TextView>(R.id.tvKosongRiwayat)
        val semua = Riwayat.daftarSesi(this).toMutableList()
        val data = semua.toMutableList()
        val etCari = isi.findViewById<EditText>(R.id.etCariRiwayat)
        var dialog: AlertDialog? = null

        fun segarkan(a: BaseAdapter) {
            val q = etCari.text?.toString().orEmpty().trim()
            data.clear()
            data.addAll(semua.filter { q.isEmpty() || it.judul.contains(q, ignoreCase = true) })
            a.notifyDataSetChanged()
            kosong.visibility = if (data.isEmpty()) View.VISIBLE else View.GONE
            lv.visibility = if (data.isEmpty()) View.GONE else View.VISIBLE
        }

        val pengisi = object : BaseAdapter() {
            override fun getCount() = data.size
            override fun getItem(position: Int) = data[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = convertView ?: LayoutInflater.from(parent.context).inflate(R.layout.item_sesi, parent, false)
                val info = data[position]
                val judul = v.findViewById<TextView>(R.id.tvJudulSesi)
                judul.text = info.judul
                judul.setTypeface(null, if (info.id == sesi.id) Typeface.BOLD else Typeface.NORMAL)
                v.findViewById<TextView>(R.id.tvWaktuSesi).text =
                    if (Mesin.sibuk(info.id)) getString(R.string.sedang_bekerja)
                    else DateUtils.getRelativeTimeSpanString(info.waktu, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
                v.findViewById<ImageButton>(R.id.btnHapusSesi).setOnClickListener {
                    Tema.dialog(this@MainActivity)
                        .setTitle(R.string.hapus_chat_judul)
                        .setMessage(R.string.hapus_chat_isi)
                        .setNegativeButton(R.string.batal, null)
                        .setPositiveButton(R.string.hapus) { _, _ ->
                            Mesin.buang(applicationContext, info.id)
                            val aktif = Riwayat.hapusSesi(this@MainActivity, info.id)
                            semua.remove(info)
                            segarkan(this)
                            if (aktif) tampilkan()
                        }
                        .show()
                }
                return v
            }
        }
        lv.adapter = pengisi
        etCari.doAfterTextChanged { segarkan(pengisi) }
        lv.setOnItemClickListener { _, _, position, _ ->
            val info = data[position]
            if (info.id != sesi.id) {
                Riwayat.pilih(this, info.id)
                tampilkan()
            }
            dialog?.dismiss()
        }
        segarkan(pengisi)

        val dlg = Tema.dialog(this)
            .setTitle(R.string.riwayat)
            .setView(isi)
            .setNegativeButton(R.string.hapus_semua) { _, _ ->
                Tema.dialog(this)
                    .setTitle(R.string.hapus_semua)
                    .setMessage(R.string.hapus_semua_isi)
                    .setNegativeButton(R.string.batal, null)
                    .setPositiveButton(R.string.hapus) { _, _ ->
                        Mesin.buangSemua(applicationContext)
                        Riwayat.hapusSemua(this)
                        tampilkan()
                    }
                    .show()
            }
            .setPositiveButton(R.string.tutup, null)
            .create()
        dialog = dlg
        dlg.show()
    }
}
