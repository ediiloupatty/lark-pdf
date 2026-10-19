package com.larkpdf.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class GantiNamaTest {
    @Test
    fun ekstensiAsliDipertahankan() {
        assertEquals(".pdf", GantiNama.ekstensi("Laporan.pdf"))
        assertEquals(".PDF", GantiNama.ekstensi("SCAN.PDF"))
        assertEquals(".Pdf", GantiNama.ekstensi("a.b.Pdf"))
        // Tanpa ekstensi (penyedia yang menamai tanpa akhiran) = .pdf.
        assertEquals(".pdf", GantiNama.ekstensi("Laporan"))
        assertEquals(".pdf", GantiNama.ekstensi(null))
        assertEquals(".pdf", GantiNama.ekstensi("catatan.pdf.txt"))
    }

    @Test
    fun tanpaEkstensi() {
        assertEquals("Laporan", GantiNama.tanpaEkstensi("Laporan.pdf"))
        assertEquals("SCAN", GantiNama.tanpaEkstensi("SCAN.PDF"))
        assertEquals("a.pdf.b", GantiNama.tanpaEkstensi("a.pdf.b"))
    }

    @Test
    fun namaUnikDiFolder() {
        val ada = setOf("TA.pdf", "TA (1).pdf")
        assertEquals("Baru.pdf", GantiNama.unik("Baru", ".pdf") { it in ada })
        assertEquals("TA (2).pdf", GantiNama.unik("TA", ".pdf") { it in ada })
        assertEquals("TA (2).PDF", GantiNama.unik("TA", ".PDF") { it.equals("TA.PDF", true) || it.equals("TA (1).PDF", true) })
    }
}
