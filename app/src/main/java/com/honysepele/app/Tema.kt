package com.honysepele.app

import android.app.Activity
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.ViewGroup
import android.widget.FrameLayout

class DataTema(
    val kode: String,
    val nama: String,
    val ket: String,
    val atas: Int,
    val tengah: Int,
    val bawah: Int,
    val aksen1: Int,
    val aksen2: Int,
    val salju: Boolean
)

/** Tema aplikasi: warna latar, warna aksen, dan efek salju turun. */
object Tema {

    val SEMUA = listOf(
        DataTema("malam", "Malam", "Bawaan, ungu dan biru gelap", 0xFF0A0E27.toInt(), 0xFF1A1145.toInt(), 0xFF0B2B4A.toInt(), 0xFF0A84FF.toInt(), 0xFF5E5CE6.toInt(), false),
        DataTema("salju", "Salju turun", "Malam musim dingin dengan salju", 0xFF071A33.toInt(), 0xFF123A63.toInt(), 0xFF2C5C8A.toInt(), 0xFF64B5F6.toInt(), 0xFF3F7FD8.toInt(), true),
        DataTema("samudra", "Samudra", "Biru laut dalam", 0xFF021B2B.toInt(), 0xFF053B57.toInt(), 0xFF0B6A83.toInt(), 0xFF22B8CF.toInt(), 0xFF1971C2.toInt(), false),
        DataTema("senja", "Senja", "Ungu kemerahan", 0xFF1B0F2E.toInt(), 0xFF4A1942.toInt(), 0xFF8A3B4E.toInt(), 0xFFFF7A59.toInt(), 0xFFC2417C.toInt(), false),
        DataTema("hutan", "Hutan", "Hijau malam", 0xFF06150F.toInt(), 0xFF0E3B2A.toInt(), 0xFF1B5E45.toInt(), 0xFF38C172.toInt(), 0xFF1E9E8C.toInt(), false)
    )

    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("honysepele_tema", Context.MODE_PRIVATE)

    fun aktif(c: Context): DataTema {
        val k = sp(c).getString("kode", "malam")
        return SEMUA.firstOrNull { it.kode == k } ?: SEMUA[0]
    }

    fun simpan(c: Context, kode: String) {
        sp(c).edit().putString("kode", kode).apply()
    }

    fun gelembungPengguna(t: DataTema, d: Float): GradientDrawable {
        val g = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(t.aksen1, t.aksen2))
        val besar = 20f * d
        val kecil = 6f * d
        g.cornerRadii = floatArrayOf(besar, besar, besar, besar, kecil, kecil, besar, besar)
        return g
    }

    fun tombolBulat(t: DataTema): GradientDrawable {
        val g = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(t.aksen1, t.aksen2))
        g.shape = GradientDrawable.OVAL
        return g
    }

    /** Memasang latar dan efek tema pada layar. Panggil setelah setContentView. */
    fun terapkan(a: Activity) {
        val t = aktif(a)
        if (t.kode != "malam") {
            a.window.setBackgroundDrawable(
                GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(t.atas, t.tengah, t.bawah))
            )
        }
        if (t.salju && Pengaturan(a).animasi) {
            val isi = a.findViewById<ViewGroup>(android.R.id.content)
            isi.addView(
                EfekSalju(a),
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            )
        }
    }
}
