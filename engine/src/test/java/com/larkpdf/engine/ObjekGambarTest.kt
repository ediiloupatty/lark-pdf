package com.larkpdf.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ObjekGambarTest {
    @Test
    fun diuraiDariMesin() {
        val g = ObjekGambar.urai("196|0.309765,0.598765,0.690765,0.598765,0.309765,0.757765|629,367")!!
        assertEquals(196, g.indeks)
        assertTrue(g.bisaDiubah)
        assertArrayEquals(floatArrayOf(0.309765f, 0.598765f, 0.690765f, 0.598765f, 0.309765f, 0.757765f), g.sudut, 1e-6f)
        assertEquals(629, g.lebarPx)
        assertEquals(367, g.tinggiPx)
    }

    @Test
    fun gambarDiDalamFormTakBisaDiubah() {
        val g = ObjekGambar.urai("-1|0,0,1,0,0,1|10,10")!!
        assertFalse(g.bisaDiubah)
        // Boleh keluar tepi halaman (gambar yang digeser sebagian ke luar).
        assertEquals(-0.25f, ObjekGambar.urai("3|-0.25,0,0.5,0,-0.25,0.5|1,1")!!.sudut[0], 0f)
    }

    @Test
    fun catatanRusakDitolak() {
        assertNull(ObjekGambar.urai(""))
        assertNull(ObjekGambar.urai("1|0,0,1,0,0|10,10"))
        assertNull(ObjekGambar.urai("1|0,0,1,0,0,1|10"))
        assertNull(ObjekGambar.urai("x|0,0,1,0,0,1|10,10"))
        assertNull(ObjekGambar.urai("1|0,0,1,0,NaN,1|10,10"))
    }

    @Test
    fun hasilDariMesin() {
        assertEquals(HasilEditGambar(null, 42), HasilEditGambar.dari(intArrayOf(0, 42, 0, 0)))
        assertEquals(GalatSunting.TAK_AMAN, HasilEditGambar.dari(intArrayOf(4, 0, 0, 0)).galat)
        assertEquals(GalatSunting.FORMAT, HasilEditGambar.dari(intArrayOf(6, 0, 0, 0)).galat)
        assertEquals(HasilEditGambar.GAGAL, HasilEditGambar.dari(intArrayOf(0)))
    }

    @Test
    fun jenisCerminMesin() {
        // lark_sunting.h: GAMBAR_UBAH 0, GANTI 1, HAPUS 2, TAMBAH 3.
        assertEquals(listOf(0, 1, 2, 3), listOf(EditGambar.UBAH, EditGambar.GANTI, EditGambar.HAPUS, EditGambar.TAMBAH))
    }
}
