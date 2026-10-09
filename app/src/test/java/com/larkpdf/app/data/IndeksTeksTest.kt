package com.larkpdf.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IndeksTeksTest {
    @Test
    fun kueriJadiFrasaDenganAwalan() {
        assertEquals("\"distribusi norm*\"", IndeksTeks.kueriFts("  distribusi   norm "))
        assertEquals("\"ab*\"", IndeksTeks.kueriFts("ab"))
    }

    @Test
    fun operatorFtsTakLolos() {
        assertEquals("\"a OR b NEAR c*\"", IndeksTeks.kueriFts("a\" OR b) NEAR -c*"))
        assertNull(IndeksTeks.kueriFts("\"*-()"))
        assertNull(IndeksTeks.kueriFts("a"))
    }

    @Test
    fun teksDirapatkan() {
        assertEquals("Bab 1 Pendahuluan isi", IndeksTeks.bersihkan("  Bab 1\r\nPendahuluan\u0002\tisi \n"))
    }
}
