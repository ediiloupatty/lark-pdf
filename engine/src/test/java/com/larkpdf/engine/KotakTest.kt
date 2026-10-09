package com.larkpdf.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KotakTest {
    @Test
    fun hasil_dua_baris_jadi_satu_kelompok() {
        // Hasil 0 terpotong ke dua baris, hasil 1 satu kotak.
        val rata = floatArrayOf(
            0f, 0.1f, 0.2f, 0.9f, 0.22f,
            0f, 0.1f, 0.23f, 0.3f, 0.25f,
            1f, 0.4f, 0.5f, 0.6f, 0.52f,
        )
        val kelompok = Kotak.kelompokkan(rata)
        assertEquals(2, kelompok.size)
        assertEquals(2, kelompok[0].size)
        assertEquals(Kotak(0.4f, 0.5f, 0.6f, 0.52f), kelompok[1][0])
    }

    @Test
    fun larik_kosong_tanpa_hasil() {
        assertTrue(Kotak.kelompokkan(FloatArray(0)).isEmpty())
        assertTrue(Kotak.dariRata(FloatArray(0)).isEmpty())
    }

    @Test
    fun rata_empat_per_kotak() {
        val k = Kotak.dariRata(floatArrayOf(0f, 0f, 1f, 1f, 0.5f, 0.5f, 0.6f, 0.6f))
        assertEquals(listOf(Kotak(0f, 0f, 1f, 1f), Kotak(0.5f, 0.5f, 0.6f, 0.6f)), k)
    }
}
