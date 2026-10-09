package com.larkpdf.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UkuranTest {
    @Test
    fun a4_selebar_1080_piksel() {
        // A4 = 595 x 842 poin.
        assertEquals(1528, Ukuran.tinggiUntukLebar(595f, 842f, 1080))
    }

    @Test
    fun halaman_lanskap_lebih_pendek_dari_lebarnya() {
        assertEquals(763, Ukuran.tinggiUntukLebar(842f, 595f, 1080))
    }

    @Test
    fun ukuran_yang_muat_tidak_diubah() {
        assertEquals(1080 to 1528, Ukuran.batasi(1080, 1528))
    }

    @Test
    fun sisi_terlalu_panjang_dikecilkan_proporsional() {
        // Struk panjang 1000 x 20000 → sisi tinggi dibatasi 8192.
        val (l, t) = Ukuran.batasi(1000, 20000)
        assertTrue(t <= Ukuran.SISI_MAKS)
        assertEquals(1000.0 / 20000.0, l.toDouble() / t, 0.001)
    }

    @Test
    fun total_piksel_dibatasi() {
        val (l, t) = Ukuran.batasi(8000, 8000)
        assertTrue(l.toLong() * t <= Ukuran.PIKSEL_MAKS)
        assertEquals(l, t)
    }

    @Test(expected = IllegalArgumentException::class)
    fun ukuran_halaman_nol_ditolak() {
        Ukuran.tinggiUntukLebar(0f, 842f, 1080)
    }
}
