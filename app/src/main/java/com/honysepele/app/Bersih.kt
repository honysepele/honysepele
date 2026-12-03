package com.honysepele.app

/** Pembersih teks: aplikasi ini tidak menampilkan emoji sama sekali. */
object Bersih {

    private fun emoji(cp: Int): Boolean =
        cp in 0x1F000..0x1FAFF ||      // emoji, piktograf, bendera, simbol tambahan
            cp in 0x2600..0x27BF ||    // simbol dan dingbat (termasuk centang, silang, peringatan)
            cp in 0x231A..0x23FF ||    // jam, tombol media (termasuk stop)
            cp in 0x2B00..0x2BFF ||    // bintang, kotak, panah besar
            cp == 0x200D || cp == 0xFE0F || cp == 0x20E3 ||   // penyambung, selektor emoji, keycap
            cp in 0xE0020..0xE007F

    /** Membuang emoji. Huruf, angka, tanda baca, dan kode tetap utuh. */
    fun tanpaEmoji(s: String): String {
        if (s.isEmpty()) return s
        val hasil = StringBuilder(s.length)
        for (baris in s.split("\n")) {
            val b = StringBuilder(baris.length)
            var i = 0
            var dibuang = false
            while (i < baris.length) {
                val cp = baris.codePointAt(i)
                i += Character.charCount(cp)
                if (emoji(cp)) dibuang = true else b.appendCodePoint(cp)
            }
            if (hasil.isNotEmpty()) hasil.append('\n')
            hasil.append(if (dibuang) b.toString().trim() else b.toString())
        }
        return hasil.toString()
    }
}
