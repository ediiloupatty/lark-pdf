package com.larkpdf.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sign

class JejakTest {
    private fun kertas(w: Int, h: Int) = FloatArray(w * h) { 1f }

    private fun FloatArray.isi(w: Int, x0: Int, y0: Int, x1: Int, y1: Int, v: Float) {
        for (y in y0 until y1) for (x in x0 until x1) this[y * w + x] = v
    }

    @Test
    fun bintikDanTepiKertasDibuang() {
        val w = 60
        val h = 40
        val l = kertas(w, h)
        l.isi(w, 20, 15, 40, 25, 0.1f) // tinta 20 x 10
        l[5 * w + 5] = 0.1f // bintik
        l.isi(w, 0, 0, w, 2, 0.2f) // bayangan di tepi atas
        val b = Jejak.bersihkan(Jejak.Medan(l, w, h), 0.5f)!!
        // Dipotong ke tinta saja, ditambah tepi 3 px.
        assertEquals(20 + 6, b.lebar)
        assertEquals(10 + 6, b.tinggi)
        val k = Jejak.kontur(b, 0.5f)
        assertEquals(1, k.size)
        assertEquals(200f, abs(Jejak.luas(k[0])), 20f)
    }

    @Test
    fun kertasPolosTanpaTinta() {
        assertNull(Jejak.bersihkan(Jejak.Medan(kertas(30, 20), 30, 20), 0.5f))
    }

    @Test
    fun lubangBerlawananArah() {
        val w = 40
        val l = kertas(w, w)
        l.isi(w, 5, 5, 35, 35, 0.1f)
        l.isi(w, 15, 15, 25, 25, 1f)
        val k = Jejak.kontur(Jejak.Medan(l, w, w), 0.5f)
        assertEquals(2, k.size)
        // Aturan isi nonzero: tepi luar dan lubang harus berlawanan arah.
        assertNotEquals(sign(Jejak.luas(k[0])), sign(Jejak.luas(k[1])))
    }

    @Test
    fun ambangOtsuDiAntaraTintaDanKertas() {
        val l = FloatArray(1000) { if (it < 100) 0.15f else 0.9f }
        val a = Jejak.ambangOtsu(Jejak.Medan(l, 1000, 1))
        assertTrue(a in Jejak.AMBANG_MIN..Jejak.AMBANG_MAKS && a < 0.9f)
    }

    @Test
    fun titikSegarisDibuang() {
        // Persegi 10 x 10, satu titik tiap piksel.
        val t = ArrayList<Float>()
        for (i in 0 until 10) t += listOf(i.toFloat(), 0f)
        for (i in 0 until 10) t += listOf(10f, i.toFloat())
        for (i in 10 downTo 1) t += listOf(i.toFloat(), 10f)
        for (i in 10 downTo 1) t += listOf(0f, i.toFloat())
        val s = Jejak.sederhanakan(t.toFloatArray(), 0.35f)
        assertEquals(4, s.size / 2)
        assertEquals(100f, abs(Jejak.luas(s)), 1e-3f)
    }

    @Test
    fun remahDibuangSaatDisederhanakan() {
        val remah = floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f) // luas 0,5 < 2
        val kotak = floatArrayOf(0f, 0f, 10f, 0f, 10f, 10f, 0f, 10f)
        assertEquals(listOf(4), Jejak.sederhanakanSemua(listOf(remah, kotak)).map { it.size / 2 })
    }
}
