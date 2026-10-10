package com.larkpdf.engine

/** Ringkasan redaksi satu halaman. [rata] = halaman diratakan jadi gambar (cara cadangan). */
data class HasilRedaksi(
    val rata: Boolean,
    val huruf: Int,
    val dibangun: Int,
    val gambar: Int,
    val vektor: Int,
    val anotasi: Int,
) {
    companion object {
        /** Dari [ok, rata, huruf, dibangun, gambar, vektor, anotasi]; null bila gagal. */
        fun dari(a: IntArray): HasilRedaksi? =
            if (a.size < 7 || a[0] == 0) null else HasilRedaksi(a[1] != 0, a[2], a[3], a[4], a[5], a[6])
    }
}
