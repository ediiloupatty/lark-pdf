package com.larkpdf.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SuntingTest {
    @Test
    fun uraiPotongan() {
        val p = PotonganTeks.urai("0|0.100000,0.200000,0.300000,0.250000|4,5,6,8|Nama: A|B")!!
        assertNull(p.galat)
        assertEquals(Kotak(0.1f, 0.2f, 0.3f, 0.25f), p.kotak)
        assertArrayEquals(intArrayOf(4, 5, 6, 8), p.huruf)
        assertEquals("Nama: A|B", p.teks)

        val kosong = PotonganTeks.urai("1|0.000000,0.000000,0.000000,0.000000||")!!
        assertEquals(GalatSunting.TAK_ADA, kosong.galat)
        assertEquals(0, kosong.huruf.size)
        assertEquals("", kosong.teks)

        assertNull(PotonganTeks.urai("0|1,2,3|4|x"))
        assertNull(PotonganTeks.urai("0|1,2,3,4|a|x"))
    }

    @Test
    fun hasil() {
        val ok = HasilSuntingTeks.dari(intArrayOf(0, 12345, 0, 1))
        assertNull(ok.galat)
        assertEquals(12345, ok.id)
        assertTrue(ok.fontAsli)

        val huruf = HasilSuntingTeks.dari(intArrayOf(3, 0, 0x4E2D, 0))
        assertEquals(GalatSunting.HURUF, huruf.galat)
        assertEquals(0x4E2D, huruf.huruf)
        assertFalse(huruf.fontAsli)

        assertEquals(GalatSunting.TAK_AMAN, HasilSuntingTeks.dari(intArrayOf(4, 0, 0, 0)).galat)
        assertEquals(HasilSuntingTeks.GAGAL, HasilSuntingTeks.dari(intArrayOf(1)))
    }
}
