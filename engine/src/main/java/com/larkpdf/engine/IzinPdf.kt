package com.larkpdf.engine

/**
 * Izin dari pembuat PDF, bit /P (PDF 32000 tabel 22). Hanya cetak dan salin yang ditangani:
 * ubah, isi formulir, dan aksesibilitas (pembaca layar, baca keras) selalu diizinkan.
 * PDF tanpa enkripsi atau dibuka dengan password pemilik = semua diizinkan.
 */
data class IzinPdf(val cetak: Boolean = true, val salin: Boolean = true) {
    val terbatas: Boolean get() = !cetak || !salin

    val bit: Int get() = (if (cetak) CETAK else 0) or (if (salin) SALIN else 0)

    companion object {
        /** Bit 3: mencetak (bit 12 = mutu penuh; tanpa bit 12 tetap boleh mencetak). */
        const val CETAK = 4

        /** Bit 5: menyalin atau mengambil teks dan gambar. */
        const val SALIN = 16

        val SEMUA = IzinPdf()

        fun dari(bit: Int) = IzinPdf(cetak = bit and CETAK != 0, salin = bit and SALIN != 0)
    }
}
