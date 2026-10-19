package com.larkpdf.app.ui.pembaca

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class LetakTest {
    // Halaman A4 tegak: lebar/tinggi = 595/842.
    private val r = 595f / 842f

    private fun dekat(a: Offset, b: Offset, tol: Float = 1e-4f) =
        assertTrue("$a ≠ $b", hypot(a.x - b.x, a.y - b.y) <= tol)

    /** Panjang sisi dalam poin halaman A4. */
    private fun pt(a: Offset, b: Offset) = hypot((a.x - b.x) * 595f, (a.y - b.y) * 842f)

    private val tegak = Letak(Offset(0.2f, 0.3f), Offset(0.6f, 0.3f), Offset(0.2f, 0.5f))

    @Test
    fun titikDiDalamDanDiLuar() {
        assertTrue(tegak.berisi(Offset(0.4f, 0.4f), r))
        assertTrue(tegak.berisi(Offset(0.2f, 0.3f), r))
        assertFalse(tegak.berisi(Offset(0.61f, 0.4f), r))
        assertFalse(tegak.berisi(Offset(0.4f, 0.51f), r))
    }

    @Test
    fun putarEmpatKaliKembaliSemula() {
        var l = tegak
        repeat(4) { l = l.putar(r) }
        dekat(tegak.ka, l.ka)
        dekat(tegak.kn, l.kn)
        dekat(tegak.kb, l.kb)
    }

    @Test
    fun putarSearahJarumJamTanpaMemipihkan() {
        val p = tegak.putar(r)
        // Kiri-atas pindah ke kanan-atas (searah jarum jam), pusat tetap.
        dekat(tegak.pusat, p.pusat)
        assertTrue(p.ka.x > p.pusat.x && p.ka.y < p.pusat.y)
        // Lebar 238 pt jadi tinggi 238 pt, tinggi 168,4 pt jadi lebar: ukuran dalam poin terjaga.
        assertEquals(pt(tegak.ka, tegak.kn), pt(p.ka, p.kn), 0.05f)
        assertEquals(pt(tegak.ka, tegak.kb), pt(p.ka, p.kb), 0.05f)
        // Sisi atas yang tadinya mendatar kini tegak.
        assertEquals(p.ka.x, p.kn.x, 1e-5f)
    }

    @Test
    fun tarikPojokMenjagaRasioDanPojokSeberang() {
        val baru = tegak.tarikPojok(Pojok.KANAN_BAWAH, Offset(0.8f, 0.9f), r, 0.01f)
        dekat(tegak.ka, baru.ka)
        val rasioLama = pt(tegak.ka, tegak.kn) / pt(tegak.ka, tegak.kb)
        assertEquals(rasioLama, pt(baru.ka, baru.kn) / pt(baru.ka, baru.kb), 1e-3f)
        assertTrue(pt(baru.ka, baru.kn) > pt(tegak.ka, tegak.kn))
    }

    @Test
    fun tarikMelewatiPojokSeberangTakMembalik() {
        // Jari dibawa jauh ke kiri-atas kiri-atasnya: gambar menciut sampai batas, tak terbalik.
        val baru = tegak.tarikPojok(Pojok.KANAN_BAWAH, Offset(0f, 0f), r, 0.02f)
        dekat(tegak.ka, baru.ka)
        assertTrue(baru.kn.x > baru.ka.x)
        assertEquals(0.02f, baru.kb.y - baru.ka.y, 1e-4f)
    }

    @Test
    fun gambarBaruDimuatkanDiTengahLetakLama() {
        // Kotak 238 x 168,4 pt; foto tegak 3:4 → setinggi kotak, di tengahnya.
        val m = tegak.muat(300, 400, r)
        dekat(tegak.pusat, m.pusat)
        assertEquals(pt(tegak.ka, tegak.kb), pt(m.ka, m.kb), 0.05f)
        assertEquals(0.75f, pt(m.ka, m.kn) / pt(m.ka, m.kb), 1e-3f)
    }

    @Test
    fun gambarBaruTetapDiDalamHalaman() {
        val l = Letak.tegak(Offset(0.95f, 0.95f), 0.5f, 1000, 500, r)
        assertTrue(l.batas().right <= 1f + 1e-6f && l.batas().bottom <= 1f + 1e-6f)
        assertEquals(2f, pt(l.ka, l.kn) / pt(l.ka, l.kb), 1e-3f)
        // Gambar sangat tinggi dibatasi 80% tinggi halaman.
        val tinggi = Letak.tegak(Offset(0.5f, 0.5f), 0.5f, 100, 1000, r)
        assertEquals(0.8f, tinggi.kb.y - tinggi.ka.y, 1e-4f)
    }

    @Test
    fun selisihMengenaliGambarYangSama() {
        assertEquals(0f, tegak.selisih(tegak), 0f)
        assertEquals(0.05f, tegak.selisih(tegak.geser(Offset(0.05f, 0f))), 1e-6f)
        // Diputar: sudut-sudutnya pindah jauh walau pusatnya sama.
        assertTrue(tegak.selisih(tegak.putar(r)) > 0.1f)
    }

    @Test
    fun sudutBolakBalik() {
        assertEquals(tegak, Letak.dari(tegak.sudut()))
        assertEquals(Pojok.KIRI_BAWAH, Pojok.KANAN_ATAS.seberang)
        assertEquals(Pojok.KIRI_ATAS, Pojok.KANAN_BAWAH.seberang)
    }
}
