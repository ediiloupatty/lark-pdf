package com.larkpdf.app.data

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
}
