package com.larkpdf.engine

/** Font di halaman. [basis] = BaseFont PDF (mis. "ABCDEF+Calibri-Bold"), [keluarga] = nama keluarga dari font. */
data class FontPdf(
    val basis: String,
    val keluarga: String,
    val tebal: Boolean,
    val miring: Boolean,
    val serif: Boolean,
    val lebarTetap: Boolean,
)

/**
 * Potongan teks sebaris bergaya sama. Koordinat dalam poin dari kiri-atas halaman (seperti tampil);
 * [dasar] = garis dasar. [samar] = teks tak terlihat (lapisan OCR), [tegak] = tidak mendatar.
 * Tanda hubung di ujung baris ditulis sebagai tanda hubung lunak (U+00AD).
 */
data class PotongTeks(
    val x0: Float,
    val y0: Float,
    val x1: Float,
    val y1: Float,
    val dasar: Float,
    val ukuran: Float,
    val font: FontPdf?,
    val warna: Int,
    val tebal: Boolean,
    val miring: Boolean,
    val samar: Boolean,
    val tegak: Boolean,
    val teks: String,
)

/** Gambar di halaman: [lebarPx] x [tinggiPx] tegak; tampil diputar [putar]° searah jarum jam setelah dibalik atas-bawah bila [cermin]. */
data class GambarPdf(
    val indeks: Int,
    val x0: Float,
    val y0: Float,
    val x1: Float,
    val y1: Float,
    val lebarPx: Int,
    val tinggiPx: Int,
    val putar: Int,
    val cermin: Boolean,
)

/** Garis lurus mendatar ([y0] == [y1]) atau tegak; [tebal] dalam poin, [warna] 0xRRGGBB. */
data class GarisPdf(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val tebal: Float, val warna: Int) {
    val datar: Boolean get() = y0 == y1
}

/** Kotak berisi warna (arsir sel tabel). */
data class ArsirPdf(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val warna: Int)

/** Kotak jalur vektor rumit (lengkung, miring): bagian rumus, grafik, atau diagram. */
data class VektorPdf(val x0: Float, val y0: Float, val x1: Float, val y1: Float)

/** Isi satu halaman untuk PDF → Word; ukuran dan koordinat dalam poin. */
data class StrukturHalaman(
    val lebar: Float,
    val tinggi: Float,
    val teks: List<PotongTeks>,
    val gambar: List<GambarPdf>,
    val garis: List<GarisPdf>,
    val arsir: List<ArsirPdf>,
    val vektor: List<VektorPdf> = emptyList(),
) {
    companion object {
        /** Mengurai catatan strukturHalaman (lark_word.h); catatan rusak dilewati. */
        fun urai(lebar: Float, tinggi: Float, catatan: Array<String>): StrukturHalaman {
            val font = HashMap<Int, FontPdf>()
            val teks = ArrayList<PotongTeks>()
            val gambar = ArrayList<GambarPdf>()
            val garis = ArrayList<GarisPdf>()
            val arsir = ArrayList<ArsirPdf>()
            val vektor = ArrayList<VektorPdf>()
            for (c in catatan) {
                when {
                    c.startsWith("F|") -> {
                        val b = c.split('|', limit = 5)
                        if (b.size < 5) continue
                        val i = b[1].toIntOrNull() ?: continue
                        val t = b[2].toIntOrNull() ?: 0
                        font[i] = FontPdf(b[3], b[4], t and 1 != 0, t and 2 != 0, t and 4 != 0, t and 8 != 0)
                    }
                    c.startsWith("T|") -> {
                        val b = c.split('|', limit = 11)
                        if (b.size < 11) continue
                        val n = (1..6).map { b[it].toFloatOrNull() ?: Float.NaN }
                        if (n.any { it.isNaN() }) continue
                        val f = b[7].toIntOrNull()?.let { font[it] }
                        val t = b[9].toIntOrNull() ?: 0
                        teks += PotongTeks(
                            x0 = n[0] * lebar, y0 = n[1] * tinggi, x1 = n[2] * lebar, y1 = n[3] * tinggi,
                            dasar = n[4] * tinggi, ukuran = n[5],
                            font = f,
                            warna = b[8].toLongOrNull()?.toInt() ?: 0,
                            tebal = t and 1 != 0 || f?.tebal == true,
                            miring = f?.miring == true,
                            samar = t and 4 != 0,
                            tegak = t and 8 != 0,
                            teks = b[10],
                        )
                    }
                    c.startsWith("G|") -> {
                        val b = c.split('|')
                        if (b.size < 10) continue
                        val k = (2..5).map { b[it].toFloatOrNull() ?: Float.NaN }
                        if (k.any { it.isNaN() }) continue
                        gambar += GambarPdf(
                            indeks = b[1].toIntOrNull() ?: continue,
                            x0 = k[0] * lebar, y0 = k[1] * tinggi, x1 = k[2] * lebar, y1 = k[3] * tinggi,
                            lebarPx = b[6].toIntOrNull() ?: continue,
                            tinggiPx = b[7].toIntOrNull() ?: continue,
                            putar = b[8].toIntOrNull() ?: 0,
                            cermin = b[9] == "1",
                        )
                    }
                    c.startsWith("L|") -> {
                        val b = c.split('|')
                        if (b.size < 7) continue
                        val k = (1..5).map { b[it].toFloatOrNull() ?: Float.NaN }
                        if (k.any { it.isNaN() }) continue
                        garis += GarisPdf(k[0] * lebar, k[1] * tinggi, k[2] * lebar, k[3] * tinggi, k[4], b[6].toIntOrNull() ?: 0)
                    }
                    c.startsWith("K|") -> {
                        val b = c.split('|')
                        if (b.size < 6) continue
                        val k = (1..4).map { b[it].toFloatOrNull() ?: Float.NaN }
                        if (k.any { it.isNaN() }) continue
                        arsir += ArsirPdf(k[0] * lebar, k[1] * tinggi, k[2] * lebar, k[3] * tinggi, b[5].toIntOrNull() ?: 0)
                    }
                    c.startsWith("V|") -> {
                        val b = c.split('|')
                        if (b.size < 5) continue
                        val k = (1..4).map { b[it].toFloatOrNull() ?: Float.NaN }
                        if (k.any { it.isNaN() }) continue
                        vektor += VektorPdf(k[0] * lebar, k[1] * tinggi, k[2] * lebar, k[3] * tinggi)
                    }
                }
            }
            return StrukturHalaman(lebar, tinggi, teks, gambar, garis, arsir, vektor)
        }
    }
}
