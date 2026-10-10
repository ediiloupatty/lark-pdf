package com.larkpdf.app.data.word

import com.larkpdf.engine.FontPdf
import com.larkpdf.engine.GarisPdf
import com.larkpdf.engine.PotongTeks
import com.larkpdf.engine.StrukturHalaman
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream
import javax.imageio.ImageIO

class TataWordTest {
    private val calibri = FontPdf("ABCDEF+Calibri", "Calibri", tebal = false, miring = false, serif = false, lebarTetap = false)

    private fun teks(x0: Float, dasar: Float, isi: String, ukuran: Float = 11f, lebarHuruf: Float = 5.5f, tebal: Boolean = false) =
        PotongTeks(x0, dasar - 0.8f * ukuran, x0 + isi.length * lebarHuruf, dasar + 0.25f * ukuran, dasar, ukuran, calibri, 0, tebal, false, false, false, isi)

    private fun halaman(teks: List<PotongTeks>, garis: List<GarisPdf> = emptyList()) =
        StrukturHalaman(595f, 842f, teks, emptyList(), garis, emptyList())

    @Test
    fun namaFontDibersihkan() {
        fun f(basis: String, keluarga: String = "") = Tata.namaFont(FontPdf(basis, keluarga, false, false, false, false))
        assertEquals("Times New Roman", f("ABCDEF+TimesNewRomanPS-BoldMT"))
        assertEquals("Arial", f("ArialMT"))
        assertEquals("Arial", f("Helvetica-Bold"))
        assertEquals("Calibri", f("ABCDEF+Calibri-Bold"))
        assertEquals("Book Antiqua", f("BookAntiqua,Bold"))
        assertEquals("Segoe UI", f("SegoeUI"))
        assertEquals("Georgia", f("F1", "Georgia"))
        assertEquals("Calibri", Tata.namaFont(FontPdf("SymbolMT", "Symbol", false, false, false, false), "•"))
    }

    @Test
    fun barisPenuhDisambungJadiSatuParagrafRataKananKiri() {
        // Lebar baris penuh 70..525 (margin), baris akhir pendek.
        val b = listOf(
            teks(70f, 100f, "a".repeat(82) + "x", lebarHuruf = 455f / 83),
            teks(70f, 114f, "b".repeat(82) + "y", lebarHuruf = 455f / 83),
            teks(70f, 128f, "akhir paragraf."),
            teks(70f, 152f, "Paragraf baru."),
        )
        val blok = Tata.susun(listOf(halaman(b))).single().blok
        val p = blok.filterIsInstance<Paragraf>()
        assertEquals(2, p.size)
        assertEquals(Rata.PENUH, p[0].rata)
        assertEquals(4, (p[0].isi.single() as Lari).teks.split(' ').size)
        assertTrue(p[1].sebelum > 5f)
    }

    @Test
    fun barisBerjarakJadiTab() {
        val b = listOf(teks(100f, 100f, "Nama"), teks(220f, 100f, ":"), teks(235f, 100f, "Budi Santoso"), teks(70f, 200f, "x".repeat(83), lebarHuruf = 455f / 83))
        val p = Tata.susun(listOf(halaman(b))).single().blok.filterIsInstance<Paragraf>().first()
        assertEquals("Nama\t:\tBudi Santoso", p.isi.joinToString("") { (it as Lari).teks })
        assertEquals(listOf(150f, 165f), p.tab.map { it.posisi })
        assertEquals(30f, p.kiri)
    }

    @Test
    fun garisBersilangJadiTabel() {
        val g = ArrayList<GarisPdf>()
        for (y in listOf(100f, 120f, 140f)) g += GarisPdf(70f, y, 370f, y, 0.5f, 0)
        for (x in listOf(70f, 170f, 370f)) g += GarisPdf(x, 100f, x, 140f, 0.5f, 0)
        val b = listOf(teks(75f, 115f, "No"), teks(175f, 115f, "Uraian"), teks(75f, 135f, "1"), teks(175f, 135f, "Switch"))
        val t = Tata.susun(listOf(halaman(b, g))).single().blok.filterIsInstance<Tabel>().single()
        assertEquals(listOf(100f, 200f), t.kolom)
        assertEquals(2, t.baris.size)
        assertEquals("Switch", (t.baris[1].sel[1].isi.single().isi.single() as Lari).teks)
        assertTrue(t.baris[0].sel.all { it.atas != null && it.kiri != null })
    }

    @Test
    fun docxBerisiBagianWajib() {
        val keluar = ByteArrayOutputStream()
        PenulisDocx(keluar).use { it.selesai(Tata.susun(listOf(halaman(listOf(teks(70f, 100f, "Halo <dunia> & \u0001"))))), "Uji") }
        val nama = ArrayList<String>()
        var dok = ""
        ZipInputStream(keluar.toByteArray().inputStream()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                nama += e.name
                if (e.name == "word/document.xml") dok = z.readBytes().toString(Charsets.UTF_8)
            }
        }
        assertTrue(nama.containsAll(listOf("[Content_Types].xml", "_rels/.rels", "word/document.xml", "word/styles.xml", "word/_rels/document.xml.rels")))
        assertTrue(dok.contains("Halo &lt;dunia&gt; &amp; "))
    }

    /**
     * Uji komputer: LARK_UJI_WORD=folder berisi *.txt keluaran engine/uji-komputer/word.sh
     * (gambar <nama>_<hal>_<i>.ppm opsional) → <nama>.docx di folder yang sama.
     */
    @Test
    fun ujiKomputer() {
        val folder = System.getenv("LARK_UJI_WORD")?.let(::File) ?: return
        for (txt in folder.listFiles { f -> f.extension == "txt" }.orEmpty()) {
            val halaman = ArrayList<StrukturHalaman>()
            var ukuran: Pair<Float, Float>? = null
            val catatan = ArrayList<String>()
            fun tutup() {
                ukuran?.let { (l, t) -> halaman += StrukturHalaman.urai(l, t, catatan.toTypedArray()) }
                catatan.clear()
            }
            txt.readLines(Charsets.UTF_8).forEach { baris ->
                if (baris.startsWith("P|")) {
                    tutup()
                    val b = baris.split('|')
                    ukuran = b[2].toFloat() to b[3].toFloat()
                } else if (baris.isNotEmpty()) {
                    catatan += baris
                }
            }
            tutup()
            val bagian = Tata.susun(halaman)
            // Wilayah vektor dirender skrip (PyMuPDF) dari daftar ini lalu dipakai di putaran berikutnya.
            File(folder, txt.nameWithoutExtension + ".wilayah").writeText(
                bagian.flatMap { it.gambar.entries }.filter { it.key.indeks >= VEKTOR }.joinToString("\n") { (k, g) ->
                    "${k.halaman}|${k.indeks}|${g.x0}|${g.y0}|${g.x1}|${g.y1}|${g.lebarPx}|${g.tinggiPx}"
                },
            )
            File(folder, txt.nameWithoutExtension + ".docx").outputStream().use { out ->
                PenulisDocx(out).use { w ->
                    for (k in bagian.flatMap { it.gambar.keys }) {
                        val ppm = File(folder, "${txt.nameWithoutExtension}_${k.halaman}_${k.indeks}.ppm")
                        if (ppm.exists()) w.gambar(k, png(ppm), true)
                    }
                    w.selesai(bagian, txt.nameWithoutExtension)
                }
            }
        }
    }

    private fun png(ppm: File): ByteArray {
        val b = ppm.readBytes()
        var pos = 0
        fun token(): String {
            while (b[pos].toInt().toChar().isWhitespace()) pos++
            val awal = pos
            while (!b[pos].toInt().toChar().isWhitespace()) pos++
            return String(b, awal, pos - awal)
        }
        token()
        val w = token().toInt()
        val h = token().toInt()
        token()
        pos++
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until h) for (x in 0 until w) {
            val i = pos + (y * w + x) * 3
            img.setRGB(x, y, ((b[i].toInt() and 0xFF) shl 16) or ((b[i + 1].toInt() and 0xFF) shl 8) or (b[i + 2].toInt() and 0xFF))
        }
        return ByteArrayOutputStream().also { ImageIO.write(img, "png", it) }.toByteArray()
    }
}
