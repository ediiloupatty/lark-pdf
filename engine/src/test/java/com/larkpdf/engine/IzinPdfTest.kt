package com.larkpdf.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IzinPdfTest {
    @Test
    fun semuaBitBerartiSemuaDiizinkan() {
        // PDFium memberi 0xFFFFFFFF untuk PDF tanpa enkripsi atau dibuka dengan password pemilik.
        assertEquals(IzinPdf.SEMUA, IzinPdf.dari(-1))
        assertFalse(IzinPdf.dari(-1).terbatas)
    }

    @Test
    fun bitPDibaca() {
        // /P -3904 khas Acrobat "tanpa cetak, tanpa salin": bit 3 dan 5 kosong.
        val i = IzinPdf.dari(-3904)
        assertFalse(i.cetak)
        assertFalse(i.salin)
        // Cetak mutu rendah (bit 3 tanpa bit 12) tetap boleh mencetak.
        assertTrue(IzinPdf.dari(-3904 or IzinPdf.CETAK).cetak)
        assertTrue(IzinPdf.dari(IzinPdf.SALIN).let { it.salin && !it.cetak && it.terbatas })
    }

    @Test
    fun bitBolakBalik() {
        listOf(IzinPdf(true, true), IzinPdf(true, false), IzinPdf(false, true), IzinPdf(false, false)).forEach {
            assertEquals(it, IzinPdf.dari(it.bit))
        }
    }

    @Test
    fun halamanKosongDiputarBertukarSisi() {
        val a = HalamanSusun.kosong(595f, 842f, putar = 1)
        assertEquals(HalamanSusun.KOSONG, a.sumber)
        assertEquals(842f, a.lebarPt, 0f)
        assertEquals(595f, a.tinggiPt, 0f)
        assertEquals(595f, HalamanSusun.kosong(595f, 842f, putar = 2).lebarPt, 0f)
    }
}
