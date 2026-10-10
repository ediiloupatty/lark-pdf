package com.larkpdf.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HasilRedaksiTest {
    @Test
    fun urai() {
        assertEquals(
            HasilRedaksi(rata = true, huruf = 12, dibangun = 3, gambar = 1, vektor = 0, anotasi = 2),
            HasilRedaksi.dari(intArrayOf(1, 1, 12, 3, 1, 0, 2)),
        )
    }

    @Test
    fun gagalAtauRusak() {
        assertNull(HasilRedaksi.dari(intArrayOf(0, 0, 5, 0, 0, 0, 0)))
        assertNull(HasilRedaksi.dari(intArrayOf(1, 0)))
    }
}
