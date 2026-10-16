package com.larkpdf.engine

/**
 * Satu token teks untuk Bandingkan: kata, satu tanda baca, atau satu aksara bahasa tanpa spasi.
 * [kotak] satu per baris (kata yang dipenggal di ujung baris = dua kotak, tanpa tanda hubungnya).
 * [pisah]: 0 menempel ke token sebelumnya, 1 spasi, 2 baris baru. [ukuran] dalam poin, [warna]
 * 0xRRGGBB. [samar] = teks tak terlihat (lapisan OCR), [tegak] = tidak mendatar.
 */
data class TokenPdf(
    val teks: String,
    val kotak: List<Kotak>,
    val pisah: Int,
    val ukuran: Float,
    val font: FontPdf?,
    val warna: Int,
    val tebal: Boolean,
    val miring: Boolean,
    val samar: Boolean,
    val tegak: Boolean,
)

/** Gambar untuk Bandingkan: [sidik] = dHash 64 bit gambar 9x8 abu-abu, [rata] = warna rata-rata 0xRRGGBB. */
data class GambarSidik(val kotak: Kotak, val sidik: Long, val rata: Int)

/** Isi satu halaman untuk Bandingkan (lark_banding.h). */
data class IsiBanding(val token: List<TokenPdf>, val gambar: List<GambarSidik>) {
    companion object {
        /**
         * Mengurai satu panggilan isiBanding; catatan rusak dilewati. Hasil kedua = indeks token
         * berikutnya bila masih ada (catatan M), atau -1.
         */
        fun urai(catatan: Array<String>): Pair<IsiBanding, Int> {
            val font = HashMap<Int, FontPdf>()
            val token = ArrayList<TokenPdf>()
            val gambar = ArrayList<GambarSidik>()
            var berikut = -1
            for (c in catatan) {
                when {
                    c.startsWith("W|") -> uraiToken(c, font)?.let(token::add)
                    c.startsWith("F|") -> {
                        val b = c.split('|', limit = 5)
                        if (b.size < 5) continue
                        val i = b[1].toIntOrNull() ?: continue
                        val t = b[2].toIntOrNull() ?: 0
                        font[i] = FontPdf(b[3], b[4], t and 1 != 0, t and 2 != 0, t and 4 != 0, t and 8 != 0)
                    }
                    c.startsWith("G|") -> {
                        val b = c.split('|')
                        if (b.size < 7) continue
                        val k = (1..4).map { b[it].toFloatOrNull() ?: Float.NaN }
                        if (k.any { it.isNaN() }) continue
                        val sidik = runCatching { java.lang.Long.parseUnsignedLong(b[5], 16) }.getOrNull() ?: continue
                        gambar += GambarSidik(Kotak(k[0], k[1], k[2], k[3]), sidik, b[6].toIntOrNull() ?: 0)
                    }
                    c.startsWith("M|") -> berikut = c.substring(2).toIntOrNull() ?: -1
                }
            }
            return IsiBanding(token, gambar) to berikut
        }

        private fun uraiToken(c: String, font: Map<Int, FontPdf>): TokenPdf? {
            val b = c.split('|', limit = 8)
            if (b.size < 8 || b[7].isEmpty()) return null
            val kotak = b[6].split(';').mapNotNull { k ->
                val n = k.split(',').map { it.toFloatOrNull() ?: return@mapNotNull null }
                if (n.size == 4 && n[2] >= n[0] && n[3] >= n[1]) Kotak(n[0], n[1], n[2], n[3]) else null
            }
            if (kotak.isEmpty()) return null
            val f = b[3].toIntOrNull()?.let { font[it] }
            val t = b[5].toIntOrNull() ?: 0
            return TokenPdf(
                teks = b[7],
                kotak = kotak,
                pisah = b[1].toIntOrNull()?.coerceIn(0, 2) ?: 1,
                ukuran = b[2].toFloatOrNull() ?: 0f,
                font = f,
                warna = b[4].toLongOrNull()?.toInt() ?: 0,
                tebal = t and 1 != 0 || f?.tebal == true,
                miring = f?.miring == true,
                samar = t and 4 != 0,
                tegak = t and 8 != 0,
            )
        }
    }
}
