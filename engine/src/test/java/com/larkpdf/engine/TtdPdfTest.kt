package com.larkpdf.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TtdPdfTest {
    @Test
    fun urai() {
        assertEquals(
            TtdPdf(listOf(0L, 100L, 300L, 50L), "ETSI.CAdES.detached", "D:20261010150000+08'00'", 0, "Setuju | final"),
            TtdPdf.urai("0,100,300,50|ETSI.CAdES.detached|D:20261010150000+08'00'|0|Setuju | final"),
        )
        assertEquals(TtdPdf(emptyList(), "", null, 2, null), TtdPdf.urai("|||2|"))
    }

    @Test
    fun rusak() {
        assertNull(TtdPdf.urai("0,x|a|b|0|"))
        assertNull(TtdPdf.urai("0,1|a"))
    }
}
