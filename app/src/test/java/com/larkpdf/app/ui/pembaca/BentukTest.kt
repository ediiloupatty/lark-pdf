package com.larkpdf.app.ui.pembaca

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class BentukTest {
    @Test
    fun garisHampirMendatarDiluruskan() {
        // Halaman 1000 x 1000 px: (0,1; 0,5) ke (0,6; 0,52) = 2,3° → mendatar, panjangnya tetap.
        val b = luruskan(0.1f, 0.5f, 0.6f, 0.52f, 1000f, 1000f)
        assertEquals(0.5f, b[1], 1e-5f)
        assertEquals(0.1f + hypot(500f, 20f) / 1000f, b[0], 1e-4f)
    }

    @Test
    fun garisMiringDibiarkan() {
        assertArrayEquals(floatArrayOf(0.5f, 0.2f), luruskan(0f, 0f, 0.5f, 0.2f, 1000f, 1000f), 0f)
    }

    @Test
    fun sudutDihitungDiRuangHalaman() {
        // Halaman setinggi dua kali lebarnya: pecahan dx = dy = 0,2 berarti 63°, tak diluruskan.
        assertArrayEquals(floatArrayOf(0.3f, 0.3f), luruskan(0.1f, 0.1f, 0.3f, 0.3f, 1000f, 2000f), 0f)
        // 200 x 205 px = 45,7° → diagonal sungguhan di layar.
        val d = luruskan(0.1f, 0.1f, 0.3f, 0.1f + 205f / 2000f, 1000f, 2000f)
        assertEquals((d[0] - 0.1f) * 1000f, (d[1] - 0.1f) * 2000f, 0.05f)
    }

    @Test
    fun ujungTetapDiHalaman() {
        // 2,9° → mendatar; panjangnya melewati tepi kanan, jadi dipotong di tepi.
        val b = luruskan(0.9f, 0.5f, 1f, 0.505f, 1000f, 1000f)
        assertTrue(b[0] <= 1f && b[1] == 0.5f)
    }

    @Test
    fun sayapPanahSimetris() {
        val s = sayapPanah(0f, 0f, 100f, 0f, 2f, 8f)!!
        // Sayap = max(3,5 x 2, 8) = 8, 28° dari batang.
        val sudut = Math.toRadians(28.0)
        assertEquals(100f - 8f * cos(sudut).toFloat(), s[0], 1e-3f)
        assertEquals(8f * sin(sudut).toFloat(), abs(s[1]), 1e-3f)
        assertEquals(s[0], s[2], 1e-4f)
        assertEquals(-s[1], s[3], 1e-4f)
    }

    @Test
    fun sayapPanahDibatasiBatangPendek() {
        val s = sayapPanah(0f, 0f, 10f, 0f, 2f, 8f)!!
        // 45% dari batang 10 = 4,5.
        assertEquals(4.5f, hypot(s[0] - 10f, s[1]), 1e-4f)
    }

    @Test
    fun batangNolTanpaSayap() {
        assertNull(sayapPanah(5f, 5f, 5f, 5f, 2f, 8f))
    }
}
