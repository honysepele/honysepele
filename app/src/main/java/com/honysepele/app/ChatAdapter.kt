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
        tv.maxWidth = (ctx.resources.displayMetrics.widthPixels * 0.84f).toInt()
        tv.text = p.teks
        if (p.peran == PENGGUNA) {
            lp.gravity = Gravity.END
            tv.setBackgroundResource(R.drawable.gelembung_user)
        } else {
            lp.gravity = Gravity.START
            tv.setBackgroundResource(R.drawable.kaca_ai)
        }
        val pad = (13 * d).toInt()
        tv.setPadding(pad, pad, pad, pad)
        tv.layoutParams = lp
    }

    private fun bindProses(b: ItemProsesBinding, p: Pesan) {
        val ctx = b.root.context
        b.tvJudul.text = p.teks
        if (p.detail.isNotEmpty()) {
            b.tvDetail.visibility = View.VISIBLE
            b.tvDetail.text = p.detail
        } else {
            b.tvDetail.visibility = View.GONE
        }
        val dt = p.durasiDetik()
        b.tvDurasi.text = if (p.status == S_JALAN || dt > 0) "${dt}d" else ""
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
