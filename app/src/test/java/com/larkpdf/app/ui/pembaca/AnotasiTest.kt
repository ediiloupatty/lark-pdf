package com.larkpdf.app.ui.pembaca

import com.larkpdf.app.data.TandaTangan
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnotasiTest {
    @Test
    fun haluskanMenjagaUjungDanMenambahTitik() {
        val xy = floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f)
        val h = haluskan(xy, putaran = 1)
        assertEquals(4 * 3, h.size)
        assertArrayEquals(floatArrayOf(0f, 0f), h.copyOfRange(0, 2), 0f)
        assertArrayEquals(floatArrayOf(1f, 1f), h.copyOfRange(h.size - 2, h.size), 0f)
        // Sudut (1, 0) dipotong: titik di sekitarnya jadi 0,75 dan 0,25.
        assertArrayEquals(floatArrayOf(0.75f, 0f, 1f, 0.25f), h.copyOfRange(4, 8), 1e-6f)
    }

    @Test
    fun haluskanMelewatiGoresanPendek() {
        val xy = floatArrayOf(0.1f, 0.2f, 0.3f, 0.4f)
        assertArrayEquals(xy, haluskan(xy), 0f)
    }

    @Test
    fun tandaTanganDinormalkanKeKotaknya() {
        val t = TandaTangan.dari(listOf(floatArrayOf(10f, 20f, 110f, 70f), floatArrayOf(60f, 45f)))!!
        assertEquals(2f, t.rasio, 1e-6f)
        assertArrayEquals(floatArrayOf(0f, 0f, 1f, 1f), t.garis[0], 1e-6f)
        assertArrayEquals(floatArrayOf(0.5f, 0.5f), t.garis[1], 1e-6f)
    }

    @Test
    fun tandaTanganGarisLurusTetapPunyaTinggi() {
        val t = TandaTangan.dari(listOf(floatArrayOf(0f, 50f, 240f, 50f)))!!
        assertEquals(TandaTangan.RASIO_MAKS, t.rasio, 1e-4f)
        assertTrue(t.garis[0].all { it in 0f..1f })
        assertNull(TandaTangan.dari(listOf(floatArrayOf())))
    }
}
