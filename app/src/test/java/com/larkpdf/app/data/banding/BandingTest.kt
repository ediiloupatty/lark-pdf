package com.larkpdf.app.data.banding

import com.larkpdf.engine.FontPdf
import com.larkpdf.engine.GambarSidik
import com.larkpdf.engine.IsiBanding
import com.larkpdf.engine.Kotak
import com.larkpdf.engine.TokenPdf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BandingTest {
    private val arial = FontPdf("ArialMT", "Arial", tebal = false, miring = false, serif = false, lebarTetap = false)
    private val times = FontPdf("TimesNewRomanPSMT", "Times New Roman", tebal = false, miring = false, serif = true, lebarTetap = false)

    /**
     * Satu halaman: kata dipisah spasi, 12 kata per baris mulai y = 0.1, tiap baris 0.02.
     * Penanda "¶" = kata berikutnya mulai baris baru (pisah 2).
     */
    private fun halaman(teks: String, tebal: Set<String> = emptySet(), font: FontPdf = arial, gambar: List<GambarSidik> = emptyList(), mulaiY: Float = 0.1f): IsiBanding {
        val kata = teks.split(' ').filter { it.isNotEmpty() }
        val token = ArrayList<TokenPdf>()
        var barisBaru = true
        for (k in kata) {
            if (k == "¶") {
                barisBaru = true
                continue
            }
            val i = token.size
            val x = 0.1f + (i % 12) * 0.065f
            val y = mulaiY + (i / 12) * 0.02f
            token += TokenPdf(k, listOf(Kotak(x, y, x + 0.06f, y + 0.015f)), if (barisBaru) 2 else 1, 11f, font, 0, k in tebal, false, false, false)
            barisBaru = false
        }
        return IsiBanding(token, gambar)
    }

    private fun dokumen(vararg h: IsiBanding) = IsiDokumen.dari(h.toList(), h.map { 595f to 842f })

    private fun kalimat(n: Int, awalan: String) = (1..n).joinToString(" ") { "$awalan$it" }

    @Test
    fun samaPersisTanpaPerubahan() {
        val d = dokumen(halaman("Perjanjian ini berlaku selama dua belas bulan ."))
        val h = Banding.hitung(d, dokumen(halaman("Perjanjian ini berlaku selama dua belas bulan .")))
        assertTrue(h.perubahan.isEmpty())
        assertEquals(8, h.sama)
    }

    @Test
    fun gantiSisipHapus() {
        val h = Banding.hitung(
            dokumen(halaman("a b c d e f g h i j")),
            dokumen(halaman("a B c d e X f g i j")),
        )
        val p = h.perubahan
        assertEquals(listOf(Jenis.UBAH, Jenis.TAMBAH, Jenis.HAPUS), p.map { it.jenis })
        assertEquals("b", h.lama.teks(p[0].a))
        assertEquals("B", h.baru.teks(p[0].b))
        assertEquals("X", h.baru.teks(p[1].b))
        assertTrue(p[1].lama!!.sisip)
        assertEquals("h", h.lama.teks(p[2].a))
        assertTrue(p[2].baru!!.sisip)
    }

    @Test
    fun bedaBerdekatanDigabung() {
        // "c" (1 huruf) di antara dua penggantian sepanjang 4 huruf: satu perubahan.
        val h = Banding.hitung(dokumen(halaman("awal bbbb c dddd akhir")), dokumen(halaman("awal xxxx c yyyy akhir")))
        val p = h.perubahan.single()
        assertEquals(Jenis.UBAH, p.jenis)
        assertEquals("bbbb c dddd", h.lama.teks(p.a))
        assertEquals("xxxx c yyyy", h.baru.teks(p.b))
    }

    @Test
    fun duaPenggantianSebarisDigabung() {
        val h = Banding.hitung(
            dokumen(halaman("awal 12 ( dua belas ) bulan")),
            dokumen(halaman("awal 24 ( dua puluh empat ) bulan")),
        )
        val p = h.perubahan.single()
        assertEquals("12 ( dua belas", h.teksLama(p))
        assertEquals("24 ( dua puluh empat", h.teksBaru(p))
    }

    @Test
    fun bedaBerjauhanTetapTerpisah() {
        val h = Banding.hitung(
            dokumen(halaman("awal 12 bulan lalu dan tahun ini belas hari")),
            dokumen(halaman("awal 24 bulan lalu dan tahun ini puluh hari")),
        )
        assertEquals(2, h.perubahan.size)
    }

    @Test
    fun sisipanDiTeksBerulangDigeserKeAwalKalimat() {
        val ulang = "Kata panjang dipenggal bila perlu ."
        val lama = dokumen(halaman("Ketentuan tujuh berlaku . $ulang ¶ Demikian perjanjian ini ."))
        val baru = dokumen(halaman("Ketentuan tujuh berlaku . $ulang ¶ Pasal delapan kahar . $ulang ¶ Demikian perjanjian ini ."))
        val h = Banding.hitung(lama, baru)
        val p = h.perubahan.single()
        assertEquals(Jenis.TAMBAH, p.jenis)
        assertEquals("Pasal delapan kahar . $ulang", h.teksBaru(p))
    }

    @Test
    fun kunciMenyamakanLigaturKutipDanTandaPisah() {
        assertEquals("fi", IsiDokumen.kunci("ﬁ"))
        assertEquals("'a'", IsiDokumen.kunci("‘a’"))
        assertEquals("-", IsiDokumen.kunci("–"))
        assertEquals("ab", IsiDokumen.kunci("a­b"))
        val h = Banding.hitung(dokumen(halaman("“kata” ﬁle")), dokumen(halaman("\"kata\" file")))
        // Token "“kata”" vs "\"kata\"": kunci sama.
        assertTrue(h.perubahan.isEmpty())
    }

    @Test
    fun teksMengalirKeHalamanBerikutTetapSejajar() {
        val p1 = kalimat(40, "a")
        val p2 = kalimat(40, "b")
        val p3 = kalimat(40, "c")
        val lama = dokumen(halaman(p1), halaman(p2), halaman(p3))
        // Baru: kalimat sisipan di halaman 1 mendorong 10 kata halaman 1 ke halaman 2, dst.
        val sisipan = kalimat(10, "sisip")
        val semua = "$sisipan $p1 $p2 $p3".split(' ')
        val baru = dokumen(*semua.chunked(40).map { halaman(it.joinToString(" ")) }.toTypedArray())
        val h = Banding.hitung(lama, baru)
        val p = h.perubahan.single()
        assertEquals(Jenis.TAMBAH, p.jenis)
        assertEquals(sisipan, h.baru.teks(p.b))
        assertEquals(listOf<Pair<Int?, Int?>>(0 to 0, 1 to 1, 2 to 2, null to 3), h.pasanganHalaman)
    }

    @Test
    fun halamanUtuhDitambahDanDihapus() {
        val lama = dokumen(halaman(kalimat(30, "a")), halaman(kalimat(30, "hapus")), halaman(kalimat(30, "c")))
        val baru = dokumen(halaman(kalimat(30, "a")), halaman(kalimat(30, "c")), halaman(kalimat(30, "baru")))
        val h = Banding.hitung(lama, baru)
        assertEquals(listOf(1), h.perubahan.first { it.jenis == Jenis.HAPUS }.halamanUtuhLama)
        assertEquals(listOf(2), h.perubahan.first { it.jenis == Jenis.TAMBAH }.halamanUtuhBaru)
        assertEquals(listOf<Pair<Int?, Int?>>(0 to 0, 1 to null, 2 to 1, null to 2), h.pasanganHalaman)
    }

    @Test
    fun formatTebalDitemukanDanDigabung() {
        val teks = "Masing-masing pihak wajib menjaga kerahasiaan seluruh informasi yang diperoleh selama pelaksanaan perjanjian ini dan sesudahnya ."
        val h = Banding.hitung(dokumen(halaman(teks)), dokumen(halaman(teks, tebal = setOf("wajib", "menjaga", "kerahasiaan"))))
        val p = h.perubahan.single()
        assertEquals(Jenis.FORMAT, p.jenis)
        assertEquals(setOf(Aspek.TEBAL), p.aspek)
        assertEquals("wajib menjaga kerahasiaan", h.baru.teks(p.b))
        assertFalse(p.gayaLama!!.tebal)
        assertTrue(p.gayaBaru!!.tebal)
    }

    @Test
    fun fontBergantiDiSeluruhDokumenBukanPerubahanPerTempat() {
        val teks = kalimat(60, "kata")
        val h = Banding.hitung(dokumen(halaman(teks)), dokumen(halaman(teks, font = times)))
        assertTrue(h.perubahan.isEmpty())
        assertEquals(setOf(Aspek.FONT), h.seluruhDokumen)
    }

    @Test
    fun kepalaKakiBerulangTakMenggangguTeksYangMengalir() {
        fun hal(isi: List<String>, n: Int, dari: Int): IsiBanding {
            val kepala = halaman("PERJANJIAN No. 17", mulaiY = 0.04f).token
            val badan = halaman(isi.joinToString(" ")).token
            val kaki = halaman("Halaman $n dari $dari", mulaiY = 0.95f).token
            // Seperti PDF nyata: kepala/kaki ditulis sesudah badan di aliran isi halaman.
            return IsiBanding(badan + kepala + kaki, emptyList())
        }
        val isi = (kalimat(40, "a") + " " + kalimat(40, "b")).split(' ')
        val lama = dokumen(*isi.chunked(40).mapIndexed { i, k -> hal(k, i + 1, 2) }.toTypedArray())
        val semua = kalimat(10, "sisip").split(' ') + isi
        val baru = dokumen(*semua.chunked(40).mapIndexed { i, k -> hal(k, i + 1, 3) }.toTypedArray())
        // Kepala 3 token + kaki 4 token per halaman, berulang di dua halaman.
        assertEquals(14, lama.kepala.size)
        val h = Banding.hitung(lama, baru)
        val utama = h.perubahan.filter { !it.tepi }
        val p = utama.single()
        assertEquals(Jenis.TAMBAH, p.jenis)
        assertEquals(kalimat(10, "sisip"), h.teksBaru(p))
        // "dari 2" → "dari 3" di tiap kaki halaman: hanya perubahan tepi.
        assertTrue(h.perubahan.filter { it.tepi }.all { it.diKepala })
        assertTrue(h.perubahan.any { it.tepi })
    }

    @Test
    fun nomorHalamanDiKakiDitandaiTepi() {
        val isi = kalimat(20, "isi")
        val lama = dokumen(halaman(isi), halaman("Halaman 3 dari 3", mulaiY = 0.95f))
        val baru = dokumen(halaman(isi), halaman("Halaman 3 dari 4", mulaiY = 0.95f))
        val p = Banding.hitung(lama, baru).perubahan.single()
        assertEquals(Jenis.UBAH, p.jenis)
        assertTrue(p.tepi)
    }

    @Test
    fun angkaDiBadanTeksBukanTepi() {
        val p = Banding.hitung(dokumen(halaman("Nilai 100 rupiah")), dokumen(halaman("Nilai 200 rupiah"))).perubahan.single()
        assertFalse(p.tepi)
    }

    @Test
    fun gambarSamaDigantiDitambahDihapus() {
        val logo = GambarSidik(Kotak(0.7f, 0.05f, 0.85f, 0.12f), 0x0F0F0F0F0F0F0F0FL, 0xCC2020)
        val foto = GambarSidik(Kotak(0.1f, 0.5f, 0.5f, 0.8f), 0x123456789ABCDEFL, 0x808080)
        val fotoLain = foto.copy(sidik = 0x7EDCBA9876543210L)
        val cap = GambarSidik(Kotak(0.6f, 0.85f, 0.75f, 0.95f), 0x5555AAAA5555AAAAL, 0x2040C0)
        val teks = kalimat(20, "isi")
        val tanpaBeda = Banding.hitung(dokumen(halaman(teks, gambar = listOf(logo))), dokumen(halaman(teks, gambar = listOf(logo))))
        assertTrue(tanpaBeda.perubahan.isEmpty())
        val h = Banding.hitung(
            dokumen(halaman(teks, gambar = listOf(logo, foto)), halaman(kalimat(20, "dua"), gambar = listOf(cap))),
            dokumen(halaman(teks, gambar = listOf(logo, fotoLain, cap)), halaman(kalimat(20, "dua"))),
        )
        val g = h.perubahan.filter { it.jenis == Jenis.GAMBAR }
        assertEquals(listOf(JenisGambar.GANTI, JenisGambar.TAMBAH, JenisGambar.HAPUS), g.map { it.gambar })
        assertEquals(1, g[2].lama!!.halaman)
        assertTrue(g[2].baru!!.sisip)
    }

    @Test
    fun petaSelarasMengikutiTeksYangBergeser() {
        val lama = dokumen(halaman(kalimat(40, "a")), halaman(kalimat(40, "b")))
        val semua = (kalimat(12, "sisip") + " " + kalimat(40, "a") + " " + kalimat(40, "b")).split(' ')
        val baru = dokumen(*semua.chunked(40).map { halaman(it.joinToString(" ")) }.toTypedArray())
        val h = Banding.hitung(lama, baru)
        // Baris pertama halaman lama 0 (a1..a12) ada di baris kedua halaman baru 0.
        val (hal, fy) = h.peta.keBaru(0, 0.1075f)
        assertEquals(0, hal)
        assertEquals(0.1275f, fy, 0.001f)
        // Baris terakhir halaman lama 0 (a37..a40) sudah mengalir ke halaman baru 1.
        assertEquals(1, h.peta.keBaru(0, 0.1675f).first)
        assertEquals(0, h.peta.keLama(1, 0.1075f).first)
    }

    @Test
    fun halamanPindaianTanpaTeksDikenali() {
        val pindai = IsiBanding(emptyList(), listOf(GambarSidik(Kotak(0f, 0f, 1f, 1f), 1L, 0xFFFFFF)))
        val d = dokumen(halaman(kalimat(30, "a")), pindai)
        assertEquals(listOf(1), d.halamanTanpaTeks)
        assertNull(d.halamanTanpaTeks.firstOrNull { it == 0 })
    }

    /**
     * Uji komputer: LARK_UJI_BANDING=folder berisi pasangan <nama>_lama.txt + <nama>_baru.txt
     * (keluaran engine/uji-komputer/banding.sh) → <nama>.hasil.txt berisi daftar perubahan.
     */
    @Test
    fun ujiKomputer() {
        val folder = System.getenv("LARK_UJI_BANDING")?.let(::File) ?: return
        for (lamaTxt in folder.listFiles { f -> f.name.endsWith("_lama.txt") }.orEmpty()) {
            val nama = lamaTxt.name.removeSuffix("_lama.txt")
            val baruTxt = File(folder, "${nama}_baru.txt").takeIf { it.exists() } ?: continue
            val mulai = System.nanoTime()
            val h = Banding.hitung(baca(lamaTxt), baca(baruTxt))
            val ms = (System.nanoTime() - mulai) / 1_000_000
            val b = StringBuilder()
            b.append("token lama ${h.lama.token.size}, baru ${h.baru.token.size}, sama ${h.sama}, ${h.perubahan.size} perubahan, $ms ms\n")
            b.append("halaman ${h.pasanganHalaman}\nseluruh dokumen ${h.seluruhDokumen}\n\n")
            for (p in h.perubahan) {
                val hal = "hlm ${p.lama?.halaman?.plus(1)}→${p.baru?.halaman?.plus(1)}"
                val ket = when (p.jenis) {
                    Jenis.FORMAT -> "${p.aspek} «${h.teksBaru(p, 80)}» ${p.gayaLama} → ${p.gayaBaru}"
                    Jenis.GAMBAR -> "${p.gambar}"
                    else -> "«${h.teksLama(p, 100)}» → «${h.teksBaru(p, 100)}»"
                }
                val utuh = if (p.halamanUtuhLama.isNotEmpty() || p.halamanUtuhBaru.isNotEmpty()) " utuh ${p.halamanUtuhLama}/${p.halamanUtuhBaru}" else ""
                b.append("${p.jenis}${if (p.tepi) " (tepi)" else ""} $hal$utuh: $ket\n")
            }
            File(folder, "$nama.hasil.txt").writeText(b.toString())
            assertNotNull(h)
        }
    }

    private fun baca(txt: File): IsiDokumen {
        val halaman = ArrayList<IsiBanding?>()
        val ukuran = ArrayList<Pair<Float, Float>>()
        val catatan = ArrayList<String>()
        fun tutup() {
            if (ukuran.size > halaman.size) halaman += IsiBanding.urai(catatan.toTypedArray()).first
            catatan.clear()
        }
        txt.readLines(Charsets.UTF_8).forEach { baris ->
            if (baris.startsWith("P|")) {
                tutup()
                val b = baris.split('|')
                ukuran += b[2].toFloat() to b[3].toFloat()
            } else if (baris.isNotEmpty()) {
                catatan += baris
            }
        }
        tutup()
        return IsiDokumen.dari(halaman, ukuran)
    }
}
