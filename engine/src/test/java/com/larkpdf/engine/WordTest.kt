package com.larkpdf.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WordTest {
    @Test
    fun uraiStruktur() {
        val s = StrukturHalaman.urai(
            600f, 800f,
            arrayOf(
                "F|0|3|ABCDEF+Calibri-BoldItalic|Calibri",
                "T|0.10000|0.10000|0.50000|0.12000|0.11500|11.52000|0|12597547|4|Nama | Budi",
                "G|0|0.20000|0.30000|0.40000|0.50000|300|200|90|1",
                "L|0.10000|0.20000|0.90000|0.20000|0.50000|0",
                "K|0.10000|0.20000|0.30000|0.25000|14279411",
                "V|0.10000|0.60000|0.20000|0.62000",
                "T|rusak",
            ),
        )
        val t = s.teks.single()
        assertEquals("Nama | Budi", t.teks)
        assertEquals(60f, t.x0, 1e-3f)
        assertEquals(92f, t.dasar, 1e-3f)
        assertEquals(11.52f, t.ukuran, 1e-4f)
        assertEquals(0xC0392B, t.warna)
        assertTrue(t.tebal && t.miring && t.samar)
        assertFalse(t.tegak)
        assertEquals("Calibri", t.font?.keluarga)

        val g = s.gambar.single()
        assertEquals(300, g.lebarPx)
        assertEquals(90, g.putar)
        assertTrue(g.cermin)
        assertEquals(240f, g.y0, 1e-3f)

        assertTrue(s.garis.single().datar)
        assertEquals(0xD9E2F3, s.arsir.single().warna)
        assertEquals(480f, s.vektor.single().y0, 1e-3f)
    }
}
