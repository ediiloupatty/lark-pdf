package com.larkpdf.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream

class GambarMasukTest {
    private fun jpeg(vararg segmen: IntArray): ByteArrayInputStream {
        val b = ArrayList<Int>()
        b += listOf(0xFF, 0xD8)
        segmen.forEach { b += it.toList() }
        return ByteArrayInputStream(ByteArray(b.size) { b[it].toByte() })
    }

    /** Segmen [penanda] dengan isi [isi]; panjangnya dihitung (termasuk dua bita panjang itu sendiri). */
    private fun seg(penanda: Int, vararg isi: Int): IntArray {
        val n = isi.size + 2
        return intArrayOf(0xFF, penanda, n shr 8, n and 0xFF, *isi)
    }

    private fun sof(penanda: Int, lebar: Int, tinggi: Int, komponen: Int) =
        seg(penanda, 8, tinggi shr 8, tinggi and 0xFF, lebar shr 8, lebar and 0xFF, komponen, *IntArray(komponen * 3))

    @Test
    fun sofSesudahExifDanTabel() {
        // APP0 JFIF, APP1 EXIF panjang, DQT, DHT (C4 bukan SOF), lalu SOF0 4032 x 3024 RGB.
        val info = GambarMasuk.infoJpeg(
            jpeg(seg(0xE0, *IntArray(14)), seg(0xE1, *IntArray(3000)), seg(0xDB, *IntArray(65)), seg(0xC4, *IntArray(30)), sof(0xC0, 4032, 3024, 3)),
        )
        assertEquals(InfoJpeg(0xC0, 3, 4032, 3024), info)
    }

    @Test
    fun progresifDanAbuAbu() {
        assertEquals(InfoJpeg(0xC2, 1, 800, 600), GambarMasuk.infoJpeg(jpeg(sof(0xC2, 800, 600, 1))))
    }

    @Test
    fun isianFfDiAntaraSegmenDilewati() {
        val isian = intArrayOf(0xFF, 0xFF)
        assertEquals(InfoJpeg(0xC1, 4, 10, 20), GambarMasuk.infoJpeg(jpeg(isian, sof(0xC1, 10, 20, 4))))
    }

    @Test
    fun bukanJpegAtauTerpotong() {
        assertNull(GambarMasuk.infoJpeg(ByteArrayInputStream(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47))))
        // Berhenti di tengah segmen.
        assertNull(GambarMasuk.infoJpeg(ByteArrayInputStream(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x40))))
        // Data gambar (SOS) sebelum SOF = rusak.
        assertNull(GambarMasuk.infoJpeg(jpeg(seg(0xDA, 1, 2, 3))))
    }
}
