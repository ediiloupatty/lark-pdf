package com.larkpdf.engine

/** Galat sunting teks; cermin SUNTING_* di lark_sunting.h. */
enum class GalatSunting {
    /** Tak ada teks di titik itu. */
    TAK_ADA,

    /** Teks tak bisa disunting (di dalam form XObject, tanpa Unicode, atau halaman sudah berubah). */
    TAK_BISA,

    /** Ada huruf yang tak bisa ditulis dengan font mana pun. */
    HURUF,

    /** Menulis ulang halaman akan mengubah bagian lain. */
    TAK_AMAN,
    GAGAL,

    /** Gambar baru (ganti/tambah) tak terbaca. */
    FORMAT,
    ;

    companion object {
        fun dari(kode: Int): GalatSunting? = when (kode) {
            0 -> null
            1 -> TAK_ADA
            2 -> TAK_BISA
            3 -> HURUF
            4 -> TAK_AMAN
            6 -> FORMAT
            else -> GAGAL
        }
    }
}

/**
 * Potongan teks yang bisa disunting: huruf berdekatan pada satu baris dengan gaya
 * sama. [kotak] pecahan halaman; [huruf] indeks huruf halaman; [galat] null = bisa.
 * [gambar] = lapisan OCR tak terlihat di atas gambar: teks yang tampak ada di gambarnya,
 * jadi menyunting = menutup teks lama dengan warna latar lalu menulis teks baru.
 */
class PotonganTeks(val galat: GalatSunting?, val kotak: Kotak, val huruf: IntArray, val teks: String, val gambar: Boolean = false) {
    companion object {
        /** "galat|x0,y0,x1,y1|i1,i2,...|gambar|teks"; teks boleh berisi "|". */
        fun urai(s: String): PotonganTeks? {
            val b = s.split('|', limit = 5)
            if (b.size < 5) return null
            val galat = b[0].toIntOrNull() ?: return null
            val k = b[1].split(',').map { it.toFloatOrNull() ?: return null }
            if (k.size != 4) return null
            val huruf = if (b[2].isEmpty()) IntArray(0) else b[2].split(',').map { it.toIntOrNull() ?: return null }.toIntArray()
            return PotonganTeks(GalatSunting.dari(galat), Kotak(k[0], k[1], k[2], k[3]), huruf, b[4], gambar = b[3] == "1")
        }
    }
}

/**
 * Hasil sunting/tambah teks. [id] untuk diurungkan (0 = tak ada yang berubah);
 * [huruf] = kode huruf yang tak bisa ditulis (galat HURUF); [fontAsli] = teks baru
 * memakai font aslinya (bukan font standar pengganti).
 */
data class HasilSuntingTeks(val galat: GalatSunting?, val id: Int, val huruf: Int, val fontAsli: Boolean) {
    companion object {
        val GAGAL = HasilSuntingTeks(GalatSunting.GAGAL, 0, 0, false)

        fun dari(a: IntArray): HasilSuntingTeks =
            if (a.size < 4) GAGAL else HasilSuntingTeks(GalatSunting.dari(a[0]), a[1], a[2], a[3] != 0)
    }
}
