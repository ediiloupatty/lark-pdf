package com.larkpdf.engine

/** Jenis anotasi buatan app dan pengemasan datanya ke proses mesin (cermin lark_engine.cpp). */
object Anotasi {
    const val STABILO = 0
    const val TINTA = 1
    const val CATATAN = 2

    /** Bentuk terisi tertutup (tanda tangan diketik/dari foto), jadi stempel vektor di PDF. */
    const val ISI = 3

    /** Garis lurus dan panah (jadi tinta), kotak (/Square), elips (/Circle). */
    const val GARIS = 4
    const val PANAH = 5
    const val KOTAK = 6
    const val ELIPS = 7

    /** Bendera /F Hidden. */
    const val BENDERA_TERSEMBUNYI = 2

    /** Kotak → [x0, y0, x1, y1, ...]. */
    fun rataKotak(kotak: List<Kotak>): FloatArray {
        val hasil = FloatArray(kotak.size * 4)
        kotak.forEachIndexed { i, k ->
            hasil[i * 4] = k.x0
            hasil[i * 4 + 1] = k.y0
            hasil[i * 4 + 2] = k.x1
            hasil[i * 4 + 3] = k.y1
        }
        return hasil
    }

    /** Goresan [x0, y0, x1, y1, ...] → [n, x0, y0, ..., n, ...] (n = jumlah titik). Goresan kosong dilewati. */
    fun rataTinta(garis: List<FloatArray>): FloatArray {
        val dipakai = garis.filter { it.size >= 2 }
        val hasil = FloatArray(dipakai.sumOf { 1 + (it.size / 2) * 2 })
        var i = 0
        for (g in dipakai) {
            val n = g.size / 2
            hasil[i++] = n.toFloat()
            g.copyInto(hasil, i, 0, n * 2)
            i += n * 2
        }
        return hasil
    }

    /** Bentuk tertutup [x0, y0, x1, y1, ...] → [n, x0, y0, ...]; bentuk di bawah tiga titik dilewati. */
    fun rataIsi(bentuk: List<FloatArray>): FloatArray = rataTinta(bentuk.filter { it.size >= 6 })
}

/** Anotasi yang disembunyikan penghapus: [nama] = /NM-nya, [bendera] = /F sebelum disembunyikan. */
data class Tersembunyi(val nama: String, val bendera: Int) {
    companion object {
        /** "bendera|nama"; nama boleh berisi "|". */
        fun urai(baris: String): Tersembunyi? {
            val b = baris.split('|', limit = 2)
            if (b.size < 2 || b[1].isEmpty()) return null
            val bendera = b[0].toIntOrNull() ?: return null
            return Tersembunyi(b[1], bendera)
        }
    }
}

/** Catatan (anotasi teks) di halaman: ikon di [kotak], isi [teks]. [indeks] = urutan anotasi di halaman. */
data class Catatan(val indeks: Int, val kotak: Kotak, val teks: String) {
    companion object {
        /** "indeks|x0|y0|x1|y1|isi"; isi boleh berisi "|" dan baris baru. */
        fun urai(baris: String): Catatan? {
            val b = baris.split('|', limit = 6)
            if (b.size < 6) return null
            val indeks = b[0].toIntOrNull()?.takeIf { it >= 0 } ?: return null
            val angka = b.subList(1, 5).map { it.toFloatOrNull() ?: return null }
            val kotak = Kotak(angka[0], angka[1], angka[2], angka[3])
            if (kotak.x1 < kotak.x0 || kotak.y1 < kotak.y0) return null
            return Catatan(indeks, kotak, b[5])
        }
    }
}
