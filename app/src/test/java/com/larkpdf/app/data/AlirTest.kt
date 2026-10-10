package com.larkpdf.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class AlirTest {
    private fun teks(vararg baris: String) = baris.joinToString("\r\n")

    @Test
    fun barisSejajarDisambungDanPemenggalanDibuang() {
        val p = Alir.paragraf(
            teks(
                "Lark PDF membaca dokumen dengan cepat dan",
                "tanpa iklan sama sekali, sehingga pem-",
                "baca bisa fokus pada isi dokumen yang ada.",
            ),
        )
        assertEquals(1, p.size)
        assertEquals("Lark PDF membaca dokumen dengan cepat dan tanpa iklan sama sekali, sehingga pembaca bisa fokus pada isi dokumen yang ada.", p[0].teks)
    }

    @Test
    fun barisKosongDanBarisAkhirPendekMemisahParagraf() {
        val p = Alir.paragraf(
            teks(
                "Judul Bab",
                "",
                "Paragraf pertama ini cukup panjang untuk",
                "mengisi satu baris penuh di halaman ini.",
                "Selesai di sini.",
                "Paragraf kedua juga cukup panjang untuk",
                "mengisi satu baris penuh di halaman ini.",
            ),
        )
        assertEquals(listOf("Judul Bab", "Paragraf pertama ini cukup panjang untuk mengisi satu baris penuh di halaman ini. Selesai di sini.", "Paragraf kedua juga cukup panjang untuk mengisi satu baris penuh di halaman ini."), p.map { it.teks })
    }

    @Test
    fun butirDaftarTerpisah() {
        val p = Alir.paragraf(
            teks(
                "Fitur yang tersedia di dalam aplikasi ini",
                "• Baca keras untuk semua dokumen berteks",
                "• Terjemahkan teks langsung di perangkat",
                "1. Pindai dokumen kertas jadi PDF rapi",
            ),
        )
        assertEquals(4, p.size)
        assertEquals("• Baca keras untuk semua dokumen berteks", p[1].teks)
    }

    @Test
    fun spasiBerderetJadiSatuDanPetaMenunjukHurufAsli() {
        val mentah = teks("Satu   dua  tiga empat lima enam tujuh", "delapan sembilan sepuluh sebelas dua")
        val p = Alir.paragraf(mentah).single()
        assertEquals("Satu dua tiga empat lima enam tujuh delapan sembilan sepuluh sebelas dua", p.teks)
        p.teks.forEachIndexed { i, c -> if (c != ' ') assertEquals(c, mentah[p.peta[i]]) }
        val awal = p.teks.indexOf("delapan")
        val (a, n) = p.diHalaman(awal, awal + "delapan".length)
        assertEquals("delapan", mentah.substring(a, a + n))
    }

    @Test
    fun halamanTanpaHurufKosong() {
        assertTrue(Alir.paragraf("").isEmpty())
        assertTrue(Alir.paragraf("\r\n  \r\n").isEmpty())
    }

    @Test
    fun kalimatDipecah() {
        val t = "Satu dua tiga. Empat lima? Enam!"
        val k = Alir.kalimat(t, Locale.ROOT).map { t.substring(it.awal, it.akhir) }
        assertEquals(listOf("Satu dua tiga.", "Empat lima?", "Enam!"), k)
    }

    @Test
    fun kalimatPanjangDipotong() {
        val t = (1..400).joinToString(" ") { "kata$it" } + "."
        val k = Alir.kalimat(t, Locale.ROOT)
        assertTrue(k.size > 1)
        assertTrue(k.all { it.akhir - it.awal <= 1000 })
        assertEquals(t, k.joinToString(" ") { t.substring(it.awal, it.akhir) })
    }
}
