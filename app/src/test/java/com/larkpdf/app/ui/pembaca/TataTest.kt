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
}
