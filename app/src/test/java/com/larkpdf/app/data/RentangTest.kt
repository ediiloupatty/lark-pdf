package com.larkpdf.app.data

import com.larkpdf.engine.ButirIsi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RentangTest {
    @Test
    fun uraiRentangCampur() {
        assertEquals(listOf(0..2, 4..4, 7..9), Rentang.urai("1-3, 5, 8-", 10))
        assertEquals(listOf(1..3, 5..5), Rentang.urai(" 2 – 4 ;6", 10))
    }

    @Test
    fun tolakYangTakSah() {
        assertNull(Rentang.urai("", 10))
        assertNull(Rentang.urai("0-2", 10))
        assertNull(Rentang.urai("5-3", 10))
        assertNull(Rentang.urai("3-11", 10))
        assertNull(Rentang.urai("a-b", 10))
    }

    @Test
    fun teksRentang() {
        assertEquals("1-3", Rentang.teks(0..2))
        assertEquals("5", Rentang.teks(4..4))
    }

    @Test
    fun tiapNHalaman() {
        assertEquals(listOf(0..2, 3..5, 6..6), Rentang.perN(7, 3))
        assertEquals(listOf(0..3), Rentang.perN(4, 10))
        assertEquals(List(3) { it..it }, Rentang.perN(3, 1))
        assertEquals(emptyList<IntRange>(), Rentang.perN(5, 0))
    }

    @Test
    fun perBabDariButirTeratas() {
        val isi = listOf(
            ButirIsi(0, 2, 0f, " Bab 1 "),
            ButirIsi(1, 3, 0f, "1.1"),
            ButirIsi(0, 6, 0f, "Bab 2"),
            ButirIsi(0, 6, 0f, "Bab 2 (lagi)"),
            ButirIsi(0, 9, 0f, "Lampiran"),
            ButirIsi(0, -1, 0f, "Tanpa tujuan"),
        )
        // Sampul dan pengantar (hlm 1–2) ikut bab pertama.
        assertEquals(listOf((0..5) to "Bab 1", (6..8) to "Bab 2", (9..11) to "Lampiran"), Rentang.perBab(isi, 12))
    }

    @Test
    fun perBabButuhDuaBab() {
        assertEquals(emptyList<Pair<IntRange, String>>(), Rentang.perBab(listOf(ButirIsi(0, 0, 0f, "Isi")), 5))
        assertEquals(emptyList<Pair<IntRange, String>>(), Rentang.perBab(emptyList(), 5))
        // Butir di luar dokumen diabaikan.
        assertEquals(emptyList<Pair<IntRange, String>>(), Rentang.perBab(listOf(ButirIsi(0, 0, 0f, "A"), ButirIsi(0, 7, 0f, "B")), 5))
    }
}
