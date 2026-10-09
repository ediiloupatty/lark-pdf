package com.larkpdf.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class GalatTest {
    @Test
    fun kode_negatif_dari_mesin_dipetakan() {
        assertEquals(Galat.SANDI, Galat.dari(-4))
        assertEquals(Galat.TAK_BISA_DICARI, Galat.dari(-100))
    }

    @Test
    fun kode_positif_juga_dipetakan() {
        assertEquals(Galat.FORMAT, Galat.dari(3))
    }

    @Test
    fun kode_asing_jadi_tak_dikenal() {
        assertEquals(Galat.TAK_DIKENAL, Galat.dari(-999))
    }
}
