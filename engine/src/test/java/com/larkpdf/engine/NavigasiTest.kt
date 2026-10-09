package com.larkpdf.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class NavigasiTest {
    @Test
    fun butirIsiMenjagaJudulBerisiGaris() {
        val b = ButirIsi.urai("2|14|0.25000|Bab 3 | Hasil\n  dan   Diskusi")!!
        assertEquals(2, b.tingkat)
        assertEquals(14, b.halaman)
        assertEquals(0.25f, b.fy, 0.0001f)
        assertEquals("Bab 3 | Hasil dan Diskusi", b.judul)
        assertNull(ButirIsi.urai("x|1|0|a"))
    }

    @Test
    fun tautanDalamDanLuar() {
        val dalam = Tautan.urai("0.1|0.2|0.3|0.25|7|0.50000|")!!
        assertEquals(7, dalam.halaman)
        assertNull(dalam.alamat)
        val luar = Tautan.urai("0.1|0.2|0.3|0.25|-1|-1|https://contoh.id/a|b")!!
        assertEquals("https://contoh.id/a|b", luar.alamat)
        assertNotNull(Tautan.urai("0.1|0.2|0.3|0.25|-1|-1|mailto:a@b.id"))
    }

    @Test
    fun tautanBerbahayaDitolak() {
        assertNull(Tautan.urai("0.1|0.2|0.3|0.25|-1|-1|javascript:alert(1)"))
        assertNull(Tautan.urai("0.1|0.2|0.3|0.25|-1|-1|file:///data/data/x"))
        assertNull(Tautan.urai("0.1|0.2|0.3|0.25|-1|-1|intent://x#Intent;end"))
        assertNull(Tautan.urai("0.1|0.2|0.3|0.25|-1|-1|https://a.id/\u0000x"))
        // Kotak kosong
        assertNull(Tautan.urai("0.3|0.2|0.1|0.25|3|0|"))
    }

    @Test
    fun tanggalPdf() {
        assertEquals(1696483800000L, InfoDokumen.tanggal("D:20231005123000+07'00'"))
        assertEquals(1696509000000L, InfoDokumen.tanggal("D:20231005123000Z"))
        assertEquals(1696464000000L, InfoDokumen.tanggal("D:20231005"))
        assertNull(InfoDokumen.tanggal("kemarin"))
        assertNull(InfoDokumen.tanggal("D:20231345"))
    }

    @Test
    fun versiPdf() {
        val info = InfoDokumen.urai(arrayOf("Judul", "", "", "", "", "", "", "", "17"))!!
        assertEquals("1.7", info.versi)
        assertEquals("Judul", info.judul)
        assertNull(InfoDokumen.urai(arrayOf("a")))
    }
}
