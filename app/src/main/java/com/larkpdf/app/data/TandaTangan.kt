package com.larkpdf.app.data

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.util.UUID
import kotlin.math.max
import kotlin.math.min

/**
 * Tanda tangan, dinormalkan ke kotak batasnya (0–1 di kedua sumbu, y ke bawah);
 * [rasio] = lebar / tinggi kotak itu, supaya bentuknya tak gepeng saat ditempel.
 * [garis] = goresan yang digambar (jadi tinta di PDF); [isi] = bentuk tertutup dari tanda
 * tangan yang diketik atau difoto (jadi stempel vektor, diisi aturan nonzero). [warna] ARGB.
 */
class TandaTangan(
    val rasio: Float,
    val garis: List<FloatArray>,
    val isi: List<FloatArray> = emptyList(),
    val warna: Int = WARNA_BIRU,
    val id: String = UUID.randomUUID().toString(),
) {
    /** Biner kecil, untuk disimpan terenkripsi (lihat SimpananTtd). */
    fun tulis(keluar: DataOutputStream) {
        keluar.writeInt(VERSI)
        keluar.writeUTF(id)
        keluar.writeFloat(rasio)
        keluar.writeInt(warna)
        for (daftar in listOf(garis, isi)) {
            keluar.writeInt(daftar.size)
            for (g in daftar) {
                keluar.writeInt(g.size)
                g.forEach(keluar::writeFloat)
            }
        }
    }

    companion object {
        /** Goresan mentah ([x0, y0, x1, y1, ...] piksel) → dinormalkan; null bila kosong. */
        fun dari(garis: List<FloatArray>, warna: Int = WARNA_BIRU): TandaTangan? =
            normalkan(garis.filter { it.size >= 2 }, emptyList(), warna)

        /** Bentuk tertutup mentah (piksel, y ke bawah) → dinormalkan; null bila kosong. */
        fun dariIsi(bentuk: List<FloatArray>, warna: Int): TandaTangan? =
            normalkan(emptyList(), bentuk.filter { it.size >= 6 }, warna)

        private fun normalkan(garis: List<FloatArray>, isi: List<FloatArray>, warna: Int): TandaTangan? {
            if (garis.isEmpty() && isi.isEmpty()) return null
            var x0 = Float.MAX_VALUE
            var y0 = Float.MAX_VALUE
            var x1 = -Float.MAX_VALUE
            var y1 = -Float.MAX_VALUE
            for (g in garis + isi) {
                for (i in 0 until g.size / 2) {
                    x0 = min(x0, g[i * 2])
                    x1 = max(x1, g[i * 2])
                    y0 = min(y0, g[i * 2 + 1])
                    y1 = max(y1, g[i * 2 + 1])
                }
            }
            // Garis lurus mendatar/tegak tetap punya kotak yang masuk akal.
            var lebar = max(x1 - x0, 1f)
            var tinggi = max(y1 - y0, 1f)
            if (lebar / tinggi > RASIO_MAKS) tinggi = lebar / RASIO_MAKS
            if (tinggi / lebar > RASIO_MAKS) lebar = tinggi / RASIO_MAKS
            fun normal(g: FloatArray) = FloatArray((g.size / 2) * 2) { i ->
                if (i % 2 == 0) (g[i] - x0) / lebar else (g[i] - y0) / tinggi
            }
            return TandaTangan(lebar / tinggi, garis.map(::normal), isi.map(::normal), warna)
        }

        fun baca(masuk: DataInputStream): TandaTangan {
            if (masuk.readInt() != VERSI) throw IOException("versi tanda tangan tak dikenal")
            val id = masuk.readUTF()
            val rasio = masuk.readFloat()
            val warna = masuk.readInt()
            var sisa = MAKS_ANGKA
            val daftar = List(2) {
                val n = masuk.readInt()
                if (n !in 0..MAKS_BENTUK) throw IOException("jumlah bentuk rusak")
                List(n) {
                    val k = masuk.readInt()
                    sisa -= k
                    if (k < 0 || sisa < 0) throw IOException("jumlah titik rusak")
                    FloatArray(k) { masuk.readFloat() }
                }
            }
            if (!(rasio > 0f) || daftar.all { it.isEmpty() }) throw IOException("tanda tangan kosong")
            return TandaTangan(rasio, daftar[0], daftar[1], warna, id)
        }

        const val RASIO_MAKS = 12f

        /** Tinta: biru tua seperti pulpen, atau hitam. */
        const val WARNA_BIRU = 0xFF1C2A5C.toInt()
        const val WARNA_HITAM = 0xFF1F1D1B.toInt()

        private const val VERSI = 1
        private const val MAKS_BENTUK = 20_000
        private const val MAKS_ANGKA = 400_000
    }
}
