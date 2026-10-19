package com.larkpdf.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.URL

class PengunduhTest {
    @Test
    fun alamatTanpaSkemaJadiHttps() {
        assertEquals("https://contoh.id/a.pdf", Pengunduh.rapikanAlamat("  contoh.id/a.pdf "))
        assertEquals("http://contoh.id/a.pdf", Pengunduh.rapikanAlamat("http://contoh.id/a.pdf"))
    }

    @Test
    fun bukanTautanDitolak() {
        assertNull(Pengunduh.rapikanAlamat(""))
        assertNull(Pengunduh.rapikanAlamat("dua kata.pdf"))
        assertNull(Pengunduh.rapikanAlamat("ftp://contoh.id/a.pdf"))
        assertNull(Pengunduh.rapikanAlamat("localhost/a.pdf"))
        assertNull(Pengunduh.rapikanAlamat("file:///sdcard/a.pdf"))
    }

    @Test
    fun namaDariFilenameBintang() {
        val d = "attachment; filename=\"x.pdf\"; filename*=UTF-8''Laporan%20Q3%20%E2%80%93%20final.pdf"
        assertEquals("Laporan Q3 – final", Pengunduh.namaBerkas(d, URL("https://a.id/unduh?id=3")))
    }

    @Test
    fun namaDariFilenameBiasa() {
        assertEquals("Surat Tugas", Pengunduh.namaBerkas("attachment; filename=\"Surat Tugas.pdf\"", URL("https://a.id/x")))
    }

    @Test
    fun namaDariAlamat() {
        assertEquals("Rencana Kerja", Pengunduh.namaBerkas(null, URL("https://a.id/dok/Rencana%20Kerja.PDF")))
        // "+" di jalur bukan spasi.
        assertEquals("a+b", Pengunduh.namaBerkas(null, URL("https://a.id/a+b.pdf")))
    }

    @Test
    fun tanpaNamaPakaiSitus() {
        assertEquals("www.a.id", Pengunduh.namaBerkas(null, URL("https://www.a.id/")))
    }

    @Test
    fun jalurDiNamaDibuang() {
        assertEquals("passwd", Pengunduh.namaBerkas("attachment; filename=\"../../etc/passwd.pdf\"", URL("https://a.id/")))
        assertEquals("b", Pengunduh.namaBerkas("attachment; filename=\"a\\\\b.pdf\"", URL("https://a.id/")))
    }
}
