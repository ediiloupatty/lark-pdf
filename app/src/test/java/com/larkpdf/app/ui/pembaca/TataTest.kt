package com.larkpdf.app.ui.pembaca

import androidx.compose.foundation.lazy.LazyListState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class TataTest {
    private val a4 = 595f to 842f

    @Test
    fun satuHalamanPerBaris() {
        val t = Tata(List(3) { a4 }, ganda = false)
        assertEquals(3, t.jumlahBaris)
        assertEquals(2, t.baris(2))
        assertEquals(1..1, t.halaman(1))
    }

    @Test
    fun gandaSampulSendiri() {
        val t = Tata(List(4) { a4 }, ganda = true)
        assertEquals(3, t.jumlahBaris)
        assertEquals(0..0, t.halaman(0))
        assertEquals(1..2, t.halaman(1))
        assertEquals(3..3, t.halaman(2))
        assertEquals(listOf(0, 1, 1, 2), (0..3).map(t::baris))
        assertEquals(2, Tata(List(3) { a4 }, ganda = true).jumlahBaris)
        assertEquals(1, Tata(List(1) { a4 }, ganda = true).jumlahBaris)
    }

    @Test
    fun halamanSebarisSamaTinggiDanBerdampingan() {
        val t = Tata(List(3) { a4 }, ganda = true)
        val lebar = 1000f
        val celah = 20f
        val tinggi = t.tinggiBaris(1, lebar, celah)
        val lebarHal = tinggi * t.rasio(1)
        assertEquals((lebar - celah) / 2, lebarHal, 0.01f)
        assertEquals(0f, t.kiriDiBaris(1, lebar, celah), 0.01f)
        assertEquals(lebarHal + celah, t.kiriDiBaris(2, lebar, celah), 0.01f)
        // Sampul sendirian: selebar separuh baris, di tengah.
        assertEquals(tinggi, t.tinggiBaris(0, lebar, celah), 0.01f)
        assertEquals((lebar - lebarHal) / 2, t.kiriDiBaris(0, lebar, celah), 0.01f)
    }

    @Test
    fun kananKeKiriHalamanBerikutDiKiri() {
        val t = Tata(List(4) { a4 }, ganda = true, kananKeKiri = true)
        val lebar = 1000f
        val celah = 20f
        val lebarHal = t.tinggiBaris(1, lebar, celah) * t.rasio(1)
        // 2–3 tampil sebagai 3 | 2 (indeks 1 dan 2): halaman berikut di kiri.
        assertEquals(0f, t.kiriDiBaris(2, lebar, celah), 0.01f)
        assertEquals(lebarHal + celah, t.kiriDiBaris(1, lebar, celah), 0.01f)
        assertEquals(2..2, t.diKiri(1))
        assertEquals(IntRange.EMPTY, t.diKiri(2))
        // Sampul dan halaman terakhir yang sendirian tetap di tengah.
        assertEquals((lebar - lebarHal) / 2, t.kiriDiBaris(0, lebar, celah), 0.01f)
        assertEquals((lebar - lebarHal) / 2, t.kiriDiBaris(3, lebar, celah), 0.01f)
    }

    @Test
    fun kananKeKiriLebarBerbedaTetapRapat() {
        // Halaman 2 mendatar di sebelah halaman 3 tegak: kiri = 3 (tegak), kanan = 2 (mendatar).
        val ukuran = listOf(a4, 842f to 595f, a4)
        val t = Tata(ukuran, ganda = true, kananKeKiri = true)
        val tinggi = t.tinggiBaris(1, 1000f, 20f)
        assertEquals(0f, t.kiriDiBaris(2, 1000f, 20f), 0.01f)
        assertEquals(tinggi * t.rasio(2) + 20f, t.kiriDiBaris(1, 1000f, 20f), 0.01f)
        assertEquals(1000f, t.kiriDiBaris(1, 1000f, 20f) + tinggi * t.rasio(1), 0.01f)
    }

    @Test
    fun kananKeKiriTanpaDuaHalamanTakBerubah() {
        val ltr = Tata(List(3) { a4 }, ganda = false)
        val rtl = Tata(List(3) { a4 }, ganda = false, kananKeKiri = true)
        for (h in 0..2) assertEquals(ltr.kiriDiBaris(h, 1000f, 20f), rtl.kiriDiBaris(h, 1000f, 20f), 0f)
    }

    @Test
    fun kameraKananKeKiriSamaDenganTata() {
        val t = Tata(List(4) { a4 }, ganda = true, kananKeKiri = true)
        val k = kamera(List(4) { a4 }, perHalaman = false, ganda = true, kananKeKiri = true)
        for (h in 0..3) assertEquals(t.kiriDiBaris(h, 1000f, 20f), k.kiriHalamanPx(h), 0.01f)
    }

    @Test
    fun sisiHalamanBerikut() {
        val ltr = kamera(List(3) { a4 }, perHalaman = true)
        val rtl = kamera(List(3) { a4 }, perHalaman = true, kananKeKiri = true)
        assertEquals(1, ltr.sisiBerikut)
        assertEquals(-1, rtl.sisiBerikut)
        // Dari halaman 2 (indeks 1): tetangga kanan = halaman 3 biasa, halaman 1 di PDF kanan-ke-kiri.
        assertEquals(2, ltr.barisDiSisi(1, 1))
        assertEquals(0, rtl.barisDiSisi(1, 1))
        assertEquals(2, rtl.barisDiSisi(1, -1))
    }

    @Test
    fun seretDiHalamanPertamaTertahanHanyaKeArahSebelumnya() {
        // Halaman pertama: menggeser ke kanan membuka tetangga kiri = tak ada (biasa) atau halaman 2 (kanan ke kiri).
        val daftar = LazyListState(firstVisibleItemIndex = 0)
        val ltr = kamera(List(3) { a4 }, perHalaman = true)
        val rtl = kamera(List(3) { a4 }, perHalaman = true, kananKeKiri = true)
        ltr.seretHalaman(daftar, 100f)
        rtl.seretHalaman(daftar, 100f)
        assertTrue(ltr.geserHalaman < 100f)
        assertEquals(100f, rtl.geserHalaman, 0f)
        rtl.seretHalaman(daftar, -300f)
        assertTrue(rtl.geserHalaman > -200f)
    }

    @Test
    fun petaGulirPenggeser() {
        val k = kamera(List(3) { a4 }, perHalaman = false)
        val peta = k.petaBaris(30f)
        val tinggi = (1000f * 842f / 595f).roundToInt().toFloat()
        assertEquals(4, peta.size)
        assertEquals(0f, peta[0], 0f)
        assertEquals(tinggi + 30f, peta[1], 0f)
        // Panjang isi: tiga baris + dua celah (tanpa celah setelah baris terakhir).
        assertEquals(3 * tinggi + 60f, peta[3], 0f)
        assertEquals(0 to 0, k.barisDiJarak(peta, 0f))
        assertEquals(0 to 100, k.barisDiJarak(peta, 100f))
        assertEquals(1 to 0, k.barisDiJarak(peta, tinggi + 30f))
        assertEquals(2 to 5, k.barisDiJarak(peta, peta[2] + 5f))
        // Di celah antarbaris: masih baris sebelumnya, sisa melewati tingginya (daftar yang meneruskan ke baris berikut).
        assertEquals(0, k.barisDiJarak(peta, tinggi + 10f).first)
        assertEquals(2, k.barisDiJarak(peta, peta[3] + 500f).first)
    }

    private fun kamera(ukuran: List<Pair<Float, Float>>, perHalaman: Boolean, ganda: Boolean = false, kananKeKiri: Boolean = false) =
        Kamera(Tata(ukuran, ganda, kananKeKiri), perHalaman = perHalaman).apply {
            lebarViewport = 1024
            tinggiViewport = 2000
            lebarDasarPx = 1000f
            celahPx = 20f
            tepiPx = 30f
        }

    @Test
    fun gulirKontinuSamaDenganTata() {
        val t = Tata(List(3) { a4 }, ganda = true)
        val k = kamera(List(3) { a4 }, perHalaman = false, ganda = true)
        for (h in 0..2) assertEquals(t.kiriDiBaris(h, 1000f, 20f), k.kiriHalamanPx(h), 0.01f)
        assertEquals(t.tinggiBaris(1, 1000f, 20f), k.tinggiBarisPx(1), 0.01f)
        assertEquals(0f, k.atasDiBarisPx(1), 0f)
    }

    @Test
    fun perHalamanTegakSelebarLayarDiTengah() {
        // A4 selebar 1000 px = 1415 px, muat di layar 2000 px: tak diperkecil, ditaruh di tengah baris setinggi layar.
        val k = kamera(listOf(a4), perHalaman = true)
        val tinggi = 1000f * 842f / 595f
        assertEquals(2000f, k.tinggiBarisPx(0), 0.01f)
        assertEquals(tinggi, k.tinggiHalamanPx(0), 0.1f)
        assertEquals((2000f - tinggi) / 2, k.atasDiBarisPx(0), 0.1f)
        assertEquals(0f, k.kiriHalamanPx(0), 0.01f)
    }

    @Test
    fun perHalamanTinggiDiperkecilAgarMuat() {
        // Struk 1:4 selebar layar = 4000 px; diperkecil ke 2000 - 2×30 px dan ditaruh di tengah mendatar.
        val k = kamera(listOf(250f to 1000f), perHalaman = true)
        val tinggi = 2000f - 60f
        assertEquals(tinggi, k.tinggiHalamanPx(0), 0.1f)
        assertEquals(tinggi / 4, k.lebarHalamanPx(0), 0.1f)
        assertEquals((1000f - tinggi / 4) / 2, k.kiriHalamanPx(0), 0.1f)
        assertEquals(30f, k.atasDiBarisPx(0), 0.1f)
    }

    @Test
    fun perHalamanLebarRenderTetapSaatZoom() {
        val k = kamera(listOf(250f to 1000f), perHalaman = true)
        // Lebar render = lebar halaman pada zoom 1: kunci cache tak berubah oleh zoom.
        assertEquals(k.lebarHalamanPx(0).toInt(), k.lebarRender(0))
    }
}
