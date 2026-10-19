package com.larkpdf.app.ui.pembaca

import org.junit.Assert.assertEquals
import org.junit.Test

class TataTest {
    private val a4 = 595f to 842f

    @Test
    fun satuHalamanPerBaris() {
        val t = Tata(List(3) { a4 }, ganda = false)
        assertEquals(3, t.jumlahBaris)
        assertEquals(2, t.baris(2))
        assertEquals(1..1, t.halaman(1))
    }

    @Test
    fun gandaSampulSendiri() {
        val t = Tata(List(4) { a4 }, ganda = true)
        assertEquals(3, t.jumlahBaris)
        assertEquals(0..0, t.halaman(0))
        assertEquals(1..2, t.halaman(1))
        assertEquals(3..3, t.halaman(2))
        assertEquals(listOf(0, 1, 1, 2), (0..3).map(t::baris))
        assertEquals(2, Tata(List(3) { a4 }, ganda = true).jumlahBaris)
        assertEquals(1, Tata(List(1) { a4 }, ganda = true).jumlahBaris)
    }

    @Test
    fun halamanSebarisSamaTinggiDanBerdampingan() {
        val t = Tata(List(3) { a4 }, ganda = true)
        val lebar = 1000f
        val celah = 20f
        val tinggi = t.tinggiBaris(1, lebar, celah)
        val lebarHal = tinggi * t.rasio(1)
        assertEquals((lebar - celah) / 2, lebarHal, 0.01f)
        assertEquals(0f, t.kiriDiBaris(1, lebar, celah), 0.01f)
        assertEquals(lebarHal + celah, t.kiriDiBaris(2, lebar, celah), 0.01f)
        // Sampul sendirian: selebar separuh baris, di tengah.
        assertEquals(tinggi, t.tinggiBaris(0, lebar, celah), 0.01f)
        assertEquals((lebar - lebarHal) / 2, t.kiriDiBaris(0, lebar, celah), 0.01f)
    }

    private fun kamera(ukuran: List<Pair<Float, Float>>, perHalaman: Boolean, ganda: Boolean = false) =
        Kamera(Tata(ukuran, ganda), perHalaman = perHalaman).apply {
            lebarViewport = 1024
            tinggiViewport = 2000
            lebarDasarPx = 1000f
            celahPx = 20f
            tepiPx = 30f
        }

    @Test
    fun gulirKontinuSamaDenganTata() {
        val t = Tata(List(3) { a4 }, ganda = true)
        val k = kamera(List(3) { a4 }, perHalaman = false, ganda = true)
        for (h in 0..2) assertEquals(t.kiriDiBaris(h, 1000f, 20f), k.kiriHalamanPx(h), 0.01f)
        assertEquals(t.tinggiBaris(1, 1000f, 20f), k.tinggiBarisPx(1), 0.01f)
        assertEquals(0f, k.atasDiBarisPx(1), 0f)
    }

    @Test
    fun perHalamanTegakSelebarLayarDiTengah() {
        // A4 selebar 1000 px = 1415 px, muat di layar 2000 px: tak diperkecil, ditaruh di tengah baris setinggi layar.
        val k = kamera(listOf(a4), perHalaman = true)
        val tinggi = 1000f * 842f / 595f
        assertEquals(2000f, k.tinggiBarisPx(0), 0.01f)
        assertEquals(tinggi, k.tinggiHalamanPx(0), 0.1f)
        assertEquals((2000f - tinggi) / 2, k.atasDiBarisPx(0), 0.1f)
        assertEquals(0f, k.kiriHalamanPx(0), 0.01f)
    }

    @Test
    fun perHalamanTinggiDiperkecilAgarMuat() {
        // Struk 1:4 selebar layar = 4000 px; diperkecil ke 2000 - 2×30 px dan ditaruh di tengah mendatar.
        val k = kamera(listOf(250f to 1000f), perHalaman = true)
        val tinggi = 2000f - 60f
        assertEquals(tinggi, k.tinggiHalamanPx(0), 0.1f)
        assertEquals(tinggi / 4, k.lebarHalamanPx(0), 0.1f)
        assertEquals((1000f - tinggi / 4) / 2, k.kiriHalamanPx(0), 0.1f)
        assertEquals(30f, k.atasDiBarisPx(0), 0.1f)
    }

    @Test
    fun perHalamanLebarRenderTetapSaatZoom() {
        val k = kamera(listOf(250f to 1000f), perHalaman = true)
        // Lebar render = lebar halaman pada zoom 1: kunci cache tak berubah oleh zoom.
        assertEquals(k.lebarHalamanPx(0).toInt(), k.lebarRender(0))
    }
}
