package com.larkpdf.app.data.ttd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset
import java.util.Date
import java.util.TimeZone
import javax.security.auth.x500.X500Principal

class TampilanTest {
    private val winansi = Charset.forName("windows-1252")

    @Test
    fun teksMuatDanDilolosi() {
        val isi = String(Tampilan.buat(180f, 50f, "Ditandatangani secara digital oleh", "Edi (Lark) Ñ", "10 Okt 2026 15.00", null, 0f), winansi)
        assertTrue(isi.startsWith("q 0 0 180 50 re W n"))
        assertTrue(isi.contains("(Edi \\(Lark\\) Ñ) Tj"))
        // Ukuran huruf nama dipilih supaya baris terpanjang muat di kotak.
        val ukuran = Regex("/F2 ([0-9.]+) Tf").find(isi)!!.groupValues[1].toFloat()
        assertTrue(Tampilan.lebarTeks("Edi (Lark) Ñ", ukuran, true) <= 180f)
        val ukuranLabel = Regex("/F1 ([0-9.]+) Tf").find(isi)!!.groupValues[1].toFloat()
        assertTrue(Tampilan.lebarTeks("Ditandatangani secara digital oleh", ukuranLabel, false) <= 180f - 50f * 0.08f * 2 + 0.5f)
    }

    @Test
    fun coretanDiKiri() {
        val isi = String(Tampilan.buat(200f, 60f, "a", "b", "c", listOf(floatArrayOf(0f, 0f, 1f, 1f)), 2f), winansi)
        assertTrue(isi.contains(" m\n") && isi.contains(" l\nS\n"))
        // Teks mulai di kanan coretan.
        val x = Regex("1 0 0 1 ([0-9.]+) ").find(isi)!!.groupValues[1].toFloat()
        assertTrue(x > 60f)
    }

    @Test
    fun tanggalPdf() {
        val t = Date(1_791_615_600_000L) // 2026-10-10 07:00:00 UTC
        assertEquals("D:20261010150000+08'00'", TandaTanganDigital.tanggalPdf(t, TimeZone.getTimeZone("Asia/Makassar")))
        assertEquals("D:20261010070000+00'00'", TandaTanganDigital.tanggalPdf(t, TimeZone.getTimeZone("UTC")))
        assertEquals("D:20261010023000-04'30'", TandaTanganDigital.tanggalPdf(t, TimeZone.getTimeZone("GMT-04:30")))
    }

    @Test
    fun namaUmumDanLolosDn() {
        assertEquals("Lark Uji EC", KelolaIdentitas.namaUmum(X500Principal("CN=Lark Uji EC,O=Lark PDF Uji")))
        val sulit = "Edi, S.T. +\"Lark\""
        assertEquals(sulit, KelolaIdentitas.namaUmum(X500Principal("CN=" + KelolaIdentitas.lolosDn(sulit))))
        assertEquals("O=Tanpa CN", KelolaIdentitas.namaUmum(X500Principal("O=Tanpa CN")))
    }
}
