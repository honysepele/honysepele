package com.honysepele.app

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** Permintaan konfirmasi yang menunggu jawaban pengguna. */
class Permintaan(val teks: String, val jawab: (Boolean) -> Unit)

/** Satu percakapan yang hidup di memori: pesan, agen, dan status kerjanya. Hanya diubah di thread utama. */
class SesiKerja(val id: String, ctx: Context) {
    val pesan: MutableList<Pesan> = Riwayat.muatUi(ctx, id)
    val langkah = HashMap<Int, Pesan>()
    /** Semua langkah pekerjaan yang sedang berjalan. Tidak masuk daftar chat; diringkas satu baris saat selesai. */
    val log = ArrayList<Pesan>()
    val agen = Agen(ctx, id)
    var sibuk = false
    var mulai = 0L
    var status = ""
    var job: Job? = null
    var konfirmasi: Permintaan? = null

    init {
        if (pesan.isEmpty()) pesan.add(Pesan(AI, Harian.sambutan()))
    }
}

/**
 * Pengelola semua percakapan. Tiap percakapan punya agen sendiri dan terus bekerja
 * walau pengguna pindah ke percakapan lain atau menutup layar.
 */
object Mesin {
    const val J_TAMBAH = 0
    const val J_UBAH = 1
    const val J_STATUS = 2
    const val J_SEMUA = 3
    const val MAKS_BERSAMAAN = 3

    private val ui = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val peta = HashMap<String, SesiKerja>()
    private var layananJalan = false

    /** (id percakapan, jenis kejadian, indeks pesan). Dipanggil di thread utama. */
    var pendengar: ((String, Int, Int) -> Unit)? = null

    fun sesi(c: Context, id: String): SesiKerja = peta.getOrPut(id) { SesiKerja(id, c.applicationContext) }

    fun sibuk(id: String): Boolean = peta[id]?.sibuk == true

    fun jumlahSibuk(): Int = peta.values.count { it.sibuk }

    private fun beri(id: String, jenis: Int, i: Int = -1) {
        pendengar?.invoke(id, jenis, i)
    }

    private fun simpan(c: Context, s: SesiKerja) = Riwayat.simpanUi(c, s.id, s.pesan)

    fun tambah(c: Context, s: SesiKerja, p: Pesan) {
        s.pesan.add(p)
        simpan(c, s)
        beri(s.id, J_TAMBAH, s.pesan.size - 1)
    }

    fun ubah(s: SesiKerja, p: Pesan) {
        val i = s.pesan.indexOf(p)
        if (i >= 0) beri(s.id, J_UBAH, i)
    }

    fun hapusPesan(c: Context, s: SesiKerja, p: Pesan) {
        if (!s.pesan.remove(p)) return
        if (s.pesan.isEmpty()) s.pesan.add(Pesan(AI, Harian.sambutan()))
        simpan(c, s)
        beri(s.id, J_SEMUA)
    }

    /** Membuang percakapan dari memori (setelah dihapus dari riwayat). Pekerjaannya dihentikan. */
    fun buang(c: Context, id: String) {
        peta[id]?.let { berhenti(it) }
        peta.remove(id)
        perbaruiLayanan(c)
    }

    fun buangSemua(c: Context) {
        peta.values.toList().forEach { berhenti(it) }
        peta.clear()
        perbaruiLayanan(c)
    }

    fun berhenti(s: SesiKerja) {
        s.agen.berhenti()
        s.job?.cancel()
        s.konfirmasi?.jawab?.invoke(false)
    }

    /** Menjawab permintaan konfirmasi pada percakapan ini. */
    fun jawab(s: SesiKerja, ya: Boolean) {
        val k = s.konfirmasi ?: return
        s.konfirmasi = null
        k.jawab(ya)
        beri(s.id, J_STATUS)
    }

    /** Mengirim pesan. Mengembalikan false bila ditolak (sedang bekerja atau terlalu banyak yang bekerja). */
    fun kirim(c: Context, s: SesiKerja, teks: String): Boolean {
        val app = c.applicationContext
        if (teks.isBlank() || s.sibuk || jumlahSibuk() >= MAKS_BERSAMAAN) return false
        tambah(app, s, Pesan(PENGGUNA, teks))
        s.sibuk = true
        s.log.clear()
        s.mulai = System.currentTimeMillis()
        s.status = ""
        perbaruiLayanan(app)
        beri(s.id, J_STATUS)
        s.job = scope.launch {
            try {
                s.agen.tanya(teks, pantauUntuk(app, s)) { minta(s, it) }
            } finally {
                tutup(app, s)
            }
        }
        return true
    }

    private fun tutup(c: Context, s: SesiKerja) {
        s.sibuk = false
        s.konfirmasi = null
        val sekarang = System.currentTimeMillis()
        s.langkah.values.forEach {
            it.status = S_BATAL
            it.selesai = sekarang
            it.detail = ""
        }
        s.langkah.clear()
        if (s.log.isNotEmpty()) {
            val total = s.log.size
            val gagal = s.log.count { it.status == S_GAGAL }
            val dtk = (sekarang - s.mulai) / 1000
            val sb = StringBuilder("Selesai · $total langkah")
            if (gagal > 0) sb.append(" · $gagal gagal")
            sb.append(" · ${dtk}d")
            s.log.take(30).forEach {
                val tanda = when (it.status) {
                    S_OK -> "OK"
                    S_GAGAL -> "Gagal"
                    else -> "Batal"
                }
                sb.append('\n').append(tanda).append("  ").append(it.teks)
            }
            if (total > 30) sb.append("\n... dan ${total - 30} langkah lain")
            val ringkas = Pesan(PROSES, sb.toString(), if (gagal == total) S_GAGAL else S_OK, s.mulai, sekarang)
            s.log.clear()
            tambah(c, s, ringkas)
        }
        simpan(c, s)
        perbaruiLayanan(c)
        beri(s.id, J_STATUS)
    }

    /** Mengosongkan percakapan (pesan dan konteks AI) tanpa membuat percakapan baru. */
    fun bersihkan(c: Context, s: SesiKerja) {
        if (s.sibuk) return
        s.pesan.clear()
        s.log.clear()
        s.langkah.clear()
        s.agen.reset()
        s.pesan.add(Pesan(AI, Harian.sambutan()))
        simpan(c.applicationContext, s)
        beri(s.id, J_SEMUA)
    }

    private suspend fun minta(s: SesiKerja, teks: String): Boolean =
        suspendCancellableCoroutine { cont ->
            ui.post {
                s.konfirmasi = Permintaan(teks) { ya -> if (cont.isActive) cont.resume(ya) }
                s.status = "Menunggu konfirmasi Anda"
                beri(s.id, J_STATUS)
            }
            cont.invokeOnCancellation {
                ui.post {
                    s.konfirmasi = null
                    beri(s.id, J_STATUS)
                }
            }
        }

    private fun pantauUntuk(c: Context, s: SesiKerja) = object : Pantau {
        override fun teks(t: String) {
            ui.post { tambah(c, s, Pesan(AI, t)) }
        }

        override fun status(t: String) {
            ui.post {
                s.status = t
                beri(s.id, J_STATUS)
            }
        }

        override fun mulai(id: Int, judul: String) {
            ui.post {
                val p = Pesan(PROSES, judul, S_JALAN, System.currentTimeMillis())
                s.langkah[id] = p
                s.log.add(p)
                s.status = "Langkah ${s.log.size} · $judul"
                beri(s.id, J_STATUS)
            }
        }

        override fun detail(id: Int, t: String) {
            ui.post {
                s.langkah[id]?.let {
                    it.detail = t
                    if (t.isNotEmpty()) s.status = "Langkah ${s.log.indexOf(it) + 1} · ${it.teks} · $t"
                    beri(s.id, J_STATUS)
                }
            }
        }

        override fun selesai(id: Int, ok: Boolean) {
            ui.post {
                s.langkah.remove(id)?.let {
                    it.status = if (ok) S_OK else S_GAGAL
                    it.selesai = System.currentTimeMillis()
                    it.detail = ""
                    beri(s.id, J_STATUS)
                }
            }
        }
    }

    /** Layanan latar depan menjaga proses tetap hidup selama ada percakapan yang bekerja. */
    private fun perbaruiLayanan(c: Context) {
        val app = c.applicationContext
        val perlu = jumlahSibuk() > 0
        if (perlu == layananJalan) return
        layananJalan = perlu
        try {
            val i = Intent(app, KerjaService::class.java)
            if (perlu) ContextCompat.startForegroundService(app, i) else app.stopService(i)
        } catch (e: Exception) {
            // tanpa layanan, pekerjaan tetap jalan selama proses hidup
        }
    }
}
