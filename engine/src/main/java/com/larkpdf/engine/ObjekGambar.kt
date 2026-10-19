package com.larkpdf.engine

/** Jenis edit gambar; cermin GAMBAR_* di lark_sunting.h. */
object EditGambar {
    /** Letak baru (geser, ubah ukuran, putar); gambarnya dan urutannya di halaman tetap. */
    const val UBAH = 0

    /** Gambar lain di letak baru, di urutan gambar lama. */
    const val GANTI = 1
    const val HAPUS = 2

    /** Gambar baru di atas semua isi halaman. */
    const val TAMBAH = 3
}

/**
 * Gambar di halaman. [sudut] = pecahan halaman [kiri-atas x, y, kanan-atas x, y, kiri-bawah x, y]
 * gambarnya seperti tersimpan (piksel pertama di kiri-atas), jadi bisa diputar atau dicerminkan di
 * halaman. [indeks] = urutan objeknya di halaman; -1 = di dalam form XObject: terlihat, tetapi tak
 * bisa diubah.
 */
class ObjekGambar(val indeks: Int, val sudut: FloatArray, val lebarPx: Int, val tinggiPx: Int) {
    val bisaDiubah: Boolean get() = indeks >= 0

    companion object {
        /** "indeks|x0,y0,x1,y1,x2,y2|lebarPx,tinggiPx" */
        fun urai(s: String): ObjekGambar? {
            val b = s.split('|')
            if (b.size != 3) return null
            val indeks = b[0].toIntOrNull() ?: return null
            val sudut = b[1].split(',').map { it.toFloatOrNull()?.takeIf(Float::isFinite) ?: return null }
            val piksel = b[2].split(',').map { it.toIntOrNull() ?: return null }
            if (sudut.size != 6 || piksel.size != 2) return null
            return ObjekGambar(indeks, sudut.toFloatArray(), piksel[0], piksel[1])
        }
    }
}

/** Hasil edit gambar. [id] diurung/diulang seperti suntingan teks; 0 = tak ada yang berubah. */
data class HasilEditGambar(val galat: GalatSunting?, val id: Int) {
    companion object {
        val GAGAL = HasilEditGambar(GalatSunting.GAGAL, 0)

        fun dari(a: IntArray): HasilEditGambar = if (a.size < 2) GAGAL else HasilEditGambar(GalatSunting.dari(a[0]), a[1])
    }
}
