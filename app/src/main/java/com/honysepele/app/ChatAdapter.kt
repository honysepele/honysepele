package com.honysepele.app

import android.view.Gravity
import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.View
import android.widget.FrameLayout
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.honysepele.app.databinding.ItemPesanBinding
import com.honysepele.app.databinding.ItemProsesBinding

class ChatAdapter(
    private val data: List<Pesan>,
    private val tekanLama: (Int) -> Unit = {}
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val terbuka = HashSet<Pesan>()

    class VT(val b: ItemPesanBinding) : RecyclerView.ViewHolder(b.root)
    class VP(val b: ItemProsesBinding) : RecyclerView.ViewHolder(b.root)

    override fun getItemViewType(position: Int): Int = if (data[position].peran == PROSES) 1 else 0

    override fun getItemCount(): Int = data.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inf = LayoutInflater.from(parent.context)
        return if (viewType == 1) VP(ItemProsesBinding.inflate(inf, parent, false))
        else VT(ItemPesanBinding.inflate(inf, parent, false))
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val p = data[position]
        if (holder is VP) bindProses(holder.b, p) else if (holder is VT) bindTeks(holder.b, p)
        // Tahan pesan untuk membuka menu salin atau hapus.
        holder.itemView.setOnLongClickListener {
            val i = holder.bindingAdapterPosition
            if (i != RecyclerView.NO_POSITION) tekanLama(i)
            true
        }
    }

    private fun bindTeks(b: ItemPesanBinding, p: Pesan) {
        val tv = b.tvPesan
        val ctx = tv.context
        val d = ctx.resources.displayMetrics.density
        val lp = tv.layoutParams as FrameLayout.LayoutParams
        tv.text = p.teks
        if (p.peran == PENGGUNA) {
            tv.maxWidth = (ctx.resources.displayMetrics.widthPixels * 0.82f).toInt()
            lp.gravity = Gravity.END
            tv.background = Tema.gelembungPengguna(Tema.aktif(ctx), d)
            val pad = (13 * d).toInt()
            tv.setPadding(pad, pad, pad, pad)
        } else {
            // Jawaban AI langsung di atas latar, tanpa gelembung, supaya layar bersih.
            tv.maxWidth = (ctx.resources.displayMetrics.widthPixels * 0.94f).toInt()
            lp.gravity = Gravity.START
            tv.background = null
            val h = (6 * d).toInt()
            val v = (8 * d).toInt()
            tv.setPadding(h, v, h, v)
        }
        tv.layoutParams = lp
    }

    private fun bindProses(b: ItemProsesBinding, p: Pesan) {
        val ctx = b.root.context
        val d = ctx.resources.displayMetrics.density
        val baris = p.teks.split('\n')
        val ringkasan = baris.size > 1 && p.teks.startsWith("Selesai")
        if (ringkasan) {
            // Ringkasan satu baris untuk seluruh pekerjaan. Ketuk untuk melihat rincian langkah.
            val buka = p in terbuka
            b.kartuProses.background = null
            b.tvJudul.textSize = 12f
            b.tvJudul.alpha = 0.7f
            b.tvJudul.text = baris[0] + if (buka) "  -" else "  +"
            b.tvDurasi.text = ""
            b.tvDetail.visibility = if (buka) View.VISIBLE else View.GONE
            b.tvDetail.text = baris.drop(1).joinToString("\n")
            b.pbProses.visibility = View.GONE
            b.ivHasil.visibility = View.VISIBLE
            val sisi = (14 * d).toInt()
            b.ivHasil.layoutParams = b.ivHasil.layoutParams.also { it.width = sisi; it.height = sisi }
            val gagal = p.status == S_GAGAL
            b.ivHasil.setImageResource(if (gagal) R.drawable.ic_close else R.drawable.ic_check)
            b.ivHasil.setColorFilter(ContextCompat.getColor(ctx, if (gagal) R.color.merah else R.color.hijau))
            b.kartuProses.setOnLongClickListener { b.root.performLongClick() }
            b.kartuProses.setOnClickListener {
                if (!terbuka.remove(p)) terbuka.add(p)
                val i = data.indexOf(p)
                if (i >= 0) notifyItemChanged(i)
            }
            return
        }
        b.kartuProses.setOnClickListener(null)
        b.kartuProses.setOnLongClickListener(null)
        b.kartuProses.isClickable = false
        b.tvJudul.text = p.teks
        if (p.detail.isNotEmpty()) {
            b.tvDetail.visibility = View.VISIBLE
            b.tvDetail.text = p.detail
        } else {
            b.tvDetail.visibility = View.GONE
        }
        val dt = p.durasiDetik()
        val ringkas = p.status == S_OK
        if (ringkas) {
            b.kartuProses.background = null
            b.tvJudul.textSize = 12f
            b.tvJudul.alpha = 0.7f
            b.tvDurasi.text = if (dt >= 3) "${dt}d" else ""
        } else {
            b.kartuProses.setBackgroundResource(R.drawable.kaca_pil)
            b.tvJudul.textSize = 13f
            b.tvJudul.alpha = 1f
            b.tvDurasi.text = if (p.status == S_JALAN || dt > 0) "${dt}d" else ""
        }
        val sisi = ((if (ringkas) 14 else 18) * d).toInt()
        b.ivHasil.layoutParams = b.ivHasil.layoutParams.also { it.width = sisi; it.height = sisi }
        when (p.status) {
            S_JALAN -> {
                b.pbProses.visibility = View.VISIBLE
                b.ivHasil.visibility = View.GONE
            }
            else -> {
                b.pbProses.visibility = View.GONE
                b.ivHasil.visibility = View.VISIBLE
                val (ikon, warna) = when (p.status) {
                    S_OK -> R.drawable.ic_check to R.color.hijau
                    S_GAGAL -> R.drawable.ic_close to R.color.merah
                    else -> R.drawable.ic_close to R.color.teks_redup
                }
                b.ivHasil.setImageResource(ikon)
                b.ivHasil.setColorFilter(ContextCompat.getColor(ctx, warna))
            }
        }
    }
}
