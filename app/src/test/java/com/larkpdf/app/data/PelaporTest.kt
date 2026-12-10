package com.larkpdf.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PelaporTest {
    @Test
    fun uriDokumenDanNamaPdfTakIkutTerkirim() {
        val jejak = """
            java.io.FileNotFoundException: content://com.android.providers.downloads.documents/document/msf%3A1234 (rahasia KTP.pdf)
            	at com.larkpdf.app.data.Penyusun.buka(Penyusun.kt:88)
            Caused by: java.io.IOException: /storage/emulated/0/Download/Slip Gaji Okt.pdf: open failed: EACCES
            	at libcore.io.IoBridge.open(IoBridge.java:574)
            file:///data/user/0/com.larkpdf.app/cache/masuk/kontrak.pdf
        """.trimIndent()
        val bersih = Pelapor.bersihkan(jejak)
        assertFalse(bersih, bersih.contains("msf%3A1234"))
        assertFalse(bersih, bersih.contains("rahasia"))
        assertFalse(bersih, bersih.contains("KTP"))
        assertFalse(bersih, bersih.contains("Download"))
        assertFalse(bersih, bersih.contains("Gaji"))
        assertFalse(bersih, bersih.contains("kontrak"))
        assertTrue(bersih, bersih.contains("(….pdf)"))
        assertTrue(bersih.contains("content://…"))
        assertTrue(bersih.contains("/storage/…"))
        assertTrue(bersih.contains("file://…"))
        // Baris kode tetap utuh agar crash bisa dilacak.
        assertTrue(bersih.contains("at com.larkpdf.app.data.Penyusun.buka(Penyusun.kt:88)"))
        assertTrue(bersih.contains("at libcore.io.IoBridge.open(IoBridge.java:574)"))
    }

    @Test
    fun namaPdfTunggalDiganti() {
        assertEquals("gagal: ….pdf", Pelapor.bersihkan("gagal: Laporan Akhir 2026.PDF"))
        assertEquals("tanpa berkas", Pelapor.bersihkan("tanpa berkas"))
        assertEquals("at a.B.c(B.kt:1)", Pelapor.bersihkan("at a.B.c(B.kt:1)"))
    }
}
