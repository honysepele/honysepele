package com.honysepele.app

import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.honysepele.app.databinding.ItemPesanBinding

class ChatAdapter(private val data: List<Pesan>) : RecyclerView.Adapter<ChatAdapter.VH>() {

    class VH(val b: ItemPesanBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(ItemPesanBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun getItemCount(): Int = data.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val p = data[position]
        val tv = holder.b.tvPesan
        val ctx = tv.context
        val d = ctx.resources.displayMetrics.density
        val jauh = (48 * d).toInt()
        val pad = (12 * d).toInt()
        val lp = tv.layoutParams as FrameLayout.LayoutParams

        tv.text = p.teks
        when (p.peran) {
            PENGGUNA -> {
                lp.gravity = Gravity.END
                lp.marginStart = jauh
                lp.marginEnd = 0
                tv.setTextColor(ContextCompat.getColor(ctx, R.color.bubble_user_text))
                tv.background = gelembung(ctx, R.color.bubble_user, d)
                tv.setTypeface(null, Typeface.NORMAL)
                tv.textSize = 15f
                tv.setPadding(pad, pad, pad, pad)
            }
            AI -> {
                lp.gravity = Gravity.START
                lp.marginStart = 0
                lp.marginEnd = jauh
                tv.setTextColor(ContextCompat.getColor(ctx, R.color.bubble_ai_text))
                tv.background = gelembung(ctx, R.color.bubble_ai, d)
                tv.setTypeface(null, Typeface.NORMAL)
                tv.textSize = 15f
                tv.setPadding(pad, pad, pad, pad)
            }
            else -> {
                lp.gravity = Gravity.START
                lp.marginStart = 0
                lp.marginEnd = jauh / 2
                tv.setTextColor(ContextCompat.getColor(ctx, R.color.tool_text))
                tv.background = null
                tv.setTypeface(null, Typeface.ITALIC)
                tv.textSize = 12f
                tv.setPadding(pad, (2 * d).toInt(), pad, (2 * d).toInt())
            }
        }
        tv.layoutParams = lp
    }

    private fun gelembung(ctx: android.content.Context, warna: Int, d: Float) =
        GradientDrawable().apply {
            cornerRadius = 16 * d
            setColor(ContextCompat.getColor(ctx, warna))
        }
}
