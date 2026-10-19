package com.larkpdf.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AnotasiTest {
    @Test
    fun tintaDikemasDenganJumlahTitik() {
        val rata = Anotasi.rataTinta(listOf(floatArrayOf(0.1f, 0.2f, 0.3f, 0.4f), floatArrayOf(), floatArrayOf(0.5f, 0.6f, 0.7f)))
        // Goresan kosong dilewati; koordinat ganjil di ujung dibuang.
        assertArrayEquals(floatArrayOf(2f, 0.1f, 0.2f, 0.3f, 0.4f, 1f, 0.5f, 0.6f), rata, 0f)
    }

    @Test
    fun isiMelewatkanBentukTakTertutup() {
        val segitiga = floatArrayOf(0f, 0f, 1f, 0f, 0.5f, 1f)
        val rata = Anotasi.rataIsi(listOf(floatArrayOf(0.1f, 0.2f, 0.3f, 0.4f), segitiga))
        assertArrayEquals(floatArrayOf(3f) + segitiga, rata, 0f)
    }

    @Test
    fun kotakDiratakan() {
        val rata = Anotasi.rataKotak(listOf(Kotak(0.1f, 0.2f, 0.3f, 0.4f), Kotak(0.5f, 0.6f, 0.7f, 0.8f)))
        assertArrayEquals(floatArrayOf(0.1f, 0.2f, 0.3f, 0.4f, 0.5f, 0.6f, 0.7f, 0.8f), rata, 0f)
    }

    @Test
    fun catatanMenjagaIsiBerisiGaris() {
        val c = Catatan.urai("3|0.10000|0.20000|0.15000|0.24000|Cek lagi | bab 2\nbesok")!!
        assertEquals(3, c.indeks)
        assertEquals(0.1f, c.kotak.x0, 0.0001f)
        assertEquals("Cek lagi | bab 2\nbesok", c.teks)
        assertEquals("", Catatan.urai("0|0|0|0.1|0.1|")!!.teks)
        assertNull(Catatan.urai("x|0|0|0.1|0.1|a"))
        assertNull(Catatan.urai("1|0|0|0.1"))
    }

    @Test
    fun tersembunyiMenjagaNamaBerisiGaris() {
        assertEquals(Tersembunyi("lark-a|b", 4), Tersembunyi.urai("4|lark-a|b"))
        assertEquals(Tersembunyi("x", 0), Tersembunyi.urai("0|x"))
        assertNull(Tersembunyi.urai("4|"))
        assertNull(Tersembunyi.urai("x|nama"))
        assertNull(Tersembunyi.urai("4"))
    }
}
