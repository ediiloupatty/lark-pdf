package com.larkpdf.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BandingTest {
    @Test
    fun uraiTokenFontGambarDanLanjutan() {
        val (isi, berikut) = IsiBanding.urai(
            arrayOf(
                "F|0|1|ABCDEF+Calibri-Bold|Calibri",
                "G|0.1000|0.2000|0.3000|0.4000|ff00000000000001|16777215",
                "W|2|11.0000|0|255|0|0.1,0.2,0.3,0.25|Judul",
                // Kata dipenggal: dua kotak; teks boleh berisi '|'.
                "W|1|11.0000|-1|0|12|0.7,0.3,0.9,0.32;0.1,0.33,0.2,0.35|a|b",
                "W|1|11.0000|0|0|0|rusak|x",
                "M|42",
            ),
        )
        assertEquals(42, berikut)
        assertEquals(2, isi.token.size)
        val judul = isi.token[0]
        assertEquals("Judul", judul.teks)
        assertEquals(2, judul.pisah)
        assertEquals(255, judul.warna)
        assertTrue(judul.tebal)
        assertEquals("Calibri", judul.font?.keluarga)
        val dua = isi.token[1]
        assertEquals("a|b", dua.teks)
        assertEquals(listOf(Kotak(0.7f, 0.3f, 0.9f, 0.32f), Kotak(0.1f, 0.33f, 0.2f, 0.35f)), dua.kotak)
        assertTrue(dua.samar)
        assertTrue(dua.tegak)
        assertFalse(dua.tebal)
        val g = isi.gambar.single()
        assertEquals(Kotak(0.1f, 0.2f, 0.3f, 0.4f), g.kotak)
        assertEquals(-0x00FFFFFFFFFFFFFFL, g.sidik)
        assertEquals(0xFFFFFF, g.rata)
    }

    @Test
    fun tanpaLanjutan() {
        assertEquals(-1, IsiBanding.urai(arrayOf("W|0|9|0|0|0|0,0,1,1|x")).second)
    }
}
