package com.larkpdf.app.data.word

import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.roundToInt

/**
 * Menulis DOCX (Office Open XML) tanpa pustaka luar. Gambar ditulis langsung ke ZIP begitu
 * siap ([gambar]) supaya tak menumpuk di memori; dokumennya ditulis di [selesai].
 */
class PenulisDocx(keluar: OutputStream) : Closeable {
    private val zip = ZipOutputStream(BufferedOutputStream(keluar, 1 shl 16))
    private val media = ArrayList<String>()
    private val rId = HashMap<KunciGambar, String>()
    private val tepian = ArrayList<Pair<String, String>>()  // nama bagian (header1.xml), jenis (header/footer)
    private var idGambar = 0

    /** Gambar untuk [kunci]: PNG (bila [png]) atau JPEG. */
    fun gambar(kunci: KunciGambar, data: ByteArray, png: Boolean) {
        if (kunci in rId) return
        val nama = "gambar${media.size + 1}." + if (png) "png" else "jpeg"
        zip.putNextEntry(ZipEntry("word/media/$nama"))
        zip.write(data)
        zip.closeEntry()
        media += nama
        rId[kunci] = "rIdG${media.size}"
    }

    fun selesai(bagian: List<Bagian>, judul: String) {
        val doc = StringBuilder(1 shl 16)
        doc.append(XML).append("<w:document ").append(NS).append("><w:body>")
        // Bagian Word berakhir di paragraf kosong setipis mungkin yang membawa sectPr-nya; sectPr
        // menjelaskan bagian yang berakhir (kolomnya dan cara mulainya).
        val tipis = Paragraf(emptyList(), jarakBaris = 1f, jarakPas = true, ukuranTanda = 1f)
        bagian.forEachIndexed { i, b ->
            val rujukan = StringBuilder()
            b.kepala?.let { rujukan.append(tulisTepian(it, kepala = true)) }
            b.kaki?.let { rujukan.append(tulisTepian(it, kepala = false)) }
            var pertama = true
            fun sectPr(b: Bagian, kolom: PisahKolom, sambung: Boolean): String =
                sectPr(b, kolom, sambung, if (pertama) rujukan.toString() else "", pertama).also { pertama = false }
            var kolom = PisahKolom(emptyList(), emptyList())
            var sambung = false
            var lalu: Blok? = null
            for (x in b.blok) {
                if (x is PisahKolom) {
                    if (x == kolom) continue
                    if (lalu != null) paragraf(doc, tipis, sectPr(b, kolom, sambung))
                    kolom = x
                    sambung = lalu != null
                    continue
                }
                blok(doc, x)
                lalu = x
            }
            if (i < bagian.size - 1) {
                paragraf(doc, tipis, sectPr(b, kolom, sambung))
            } else {
                if (lalu is Tabel) paragraf(doc, tipis)
                doc.append(sectPr(b, kolom, sambung))
            }
        }
        if (bagian.isEmpty()) doc.append("<w:p/>")
        doc.append("</w:body></w:document>")

        tulis("word/document.xml", doc.toString())
        tulis("word/styles.xml", GAYA)
        tulis("word/settings.xml", SETELAN)
        tulis("word/_rels/document.xml.rels", buildString {
            append(XML).append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">")
            append("<Relationship Id=\"rIdGaya\" Type=\"$REL/styles\" Target=\"styles.xml\"/>")
            append("<Relationship Id=\"rIdSetelan\" Type=\"$REL/settings\" Target=\"settings.xml\"/>")
            media.forEachIndexed { i, n -> append("<Relationship Id=\"rIdG${i + 1}\" Type=\"$REL/image\" Target=\"media/$n\"/>") }
            tepian.forEachIndexed { i, (n, jenis) -> append("<Relationship Id=\"rIdT${i + 1}\" Type=\"$REL/$jenis\" Target=\"$n\"/>") }
            append("</Relationships>")
        })
        tulis("_rels/.rels", AKAR_RELS)
        tulis("[Content_Types].xml", JENIS.replace("</Types>", tepian.joinToString("") { (n, jenis) ->
            "<Override PartName=\"/word/$n\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.$jenis+xml\"/>"
        } + "</Types>"))
        val waktu = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date())
        tulis(
            "docProps/core.xml",
            XML + "<cp:coreProperties xmlns:cp=\"http://schemas.openxmlformats.org/package/2006/metadata/core-properties\" " +
                "xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:dcterms=\"http://purl.org/dc/terms/\" " +
                "xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\"><dc:title>${esc(judul)}</dc:title>" +
                "<dcterms:created xsi:type=\"dcterms:W3CDTF\">$waktu</dcterms:created>" +
                "<dcterms:modified xsi:type=\"dcterms:W3CDTF\">$waktu</dcterms:modified></cp:coreProperties>",
        )
        tulis(
            "docProps/app.xml",
            XML + "<Properties xmlns=\"http://schemas.openxmlformats.org/officeDocument/2006/extended-properties\">" +
                "<Application>Lark PDF Reader</Application></Properties>",
        )
        zip.finish()
    }

    override fun close() = zip.close()

    private fun tulis(nama: String, isi: String) {
        zip.putNextEntry(ZipEntry(nama))
        zip.write(isi.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    /** Menulis header/footer sebagai bagian sendiri; hasilnya rujukan untuk sectPr. */
    private fun tulisTepian(t: Tepian, kepala: Boolean): String {
        val jenis = if (kepala) "header" else "footer"
        val nama = jenis + (tepian.count { it.second == jenis } + 1) + ".xml"
        tepian += nama to jenis
        val akar = if (kepala) "w:hdr" else "w:ftr"
        val sb = StringBuilder()
        sb.append(XML).append('<').append(akar).append(' ').append(NS).append('>')
        t.paragraf.forEach { paragraf(sb, it) }
        sb.append("</").append(akar).append('>')
        tulis("word/$nama", sb.toString())
        return "<w:" + jenis + "Reference w:type=\"default\" r:id=\"rIdT${tepian.size}\"/>"
    }

    private fun sectPr(b: Bagian, kolom: PisahKolom, sambung: Boolean, rujukan: String, awalBagian: Boolean): String {
        val mendatar = b.lebar > b.tinggi
        val cols = if (kolom.lebar.size < 2) {
            "<w:cols w:space=\"720\"/>"
        } else {
            buildString {
                append("<w:cols w:num=\"").append(kolom.lebar.size).append("\" w:equalWidth=\"0\">")
                kolom.lebar.forEachIndexed { i, l ->
                    append("<w:col w:w=\"").append(tw(l)).append('"')
                    kolom.jarak.getOrNull(i)?.let { append(" w:space=\"").append(tw(it)).append('"') }
                    append("/>")
                }
                append("</w:cols>")
            }
        }
        val nomor = b.nomor?.takeIf { awalBagian }?.let { "<w:pgNumType w:fmt=\"${it.format}\" w:start=\"${it.awal}\"/>" }.orEmpty()
        return "<w:sectPr>" + rujukan + (if (sambung) "<w:type w:val=\"continuous\"/>" else "") + "<w:pgSz w:w=\"${tw(b.lebar)}\" w:h=\"${tw(b.tinggi)}\"" + (if (mendatar) " w:orient=\"landscape\"" else "") + "/>" +
            "<w:pgMar w:top=\"${tw(b.margin.atas)}\" w:right=\"${tw(b.margin.kanan)}\" w:bottom=\"${tw(b.margin.bawah)}\" " +
            "w:left=\"${tw(b.margin.kiri)}\" w:header=\"${tw(b.kepala?.jarak ?: 0f)}\" w:footer=\"${tw(b.kaki?.jarak ?: 0f)}\" w:gutter=\"0\"/>" +
            nomor + cols + "</w:sectPr>"
    }

    private fun blok(sb: StringBuilder, b: Blok) {
        when (b) {
            is Paragraf -> paragraf(sb, b)
            is Tabel -> tabel(sb, b)
            is PisahKolom -> Unit
        }
    }

    private fun paragraf(sb: StringBuilder, p: Paragraf, sectPr: String? = null) {
        sb.append("<w:p><w:pPr>")
        if (p.pisahHalaman) sb.append("<w:pageBreakBefore/>")
        p.garis?.let { g ->
            val sz = ((if (g.ganda) g.tebal / 2 else g.tebal) * 8).roundToInt().coerceIn(2, 96)
            sb.append("<w:pBdr><w:bottom w:val=\"").append(if (g.ganda) "double" else "single").append("\" w:sz=\"").append(sz)
                .append("\" w:space=\"1\" w:color=\"").append(warna(g.warna)).append("\"/></w:pBdr>")
        }
        if (p.tab.isNotEmpty()) {
            sb.append("<w:tabs>")
            p.tab.sortedBy { it.posisi }.distinctBy { tw(it.posisi) }.forEach {
                sb.append("<w:tab w:val=\"").append(if (it.kanan) "right" else "left").append("\" w:pos=\"").append(tw(it.posisi)).append("\"/>")
            }
            sb.append("</w:tabs>")
        }
        sb.append("<w:spacing w:before=\"").append(tw(p.sebelum)).append("\" w:after=\"0\"")
        p.jarakBaris?.let { sb.append(" w:line=\"").append(tw(it).coerceAtLeast(20)).append("\" w:lineRule=\"").append(if (p.jarakPas) "exact" else "atLeast").append('"') }
        sb.append("/>")
        if (p.kiri > 0f || p.barisPertama != 0f || p.kanan != 0f) {
            sb.append("<w:ind w:left=\"").append(tw(p.kiri)).append('"')
            if (p.kanan != 0f) sb.append(" w:right=\"").append(tw(p.kanan)).append('"')
            if (p.barisPertama < 0f) sb.append(" w:hanging=\"").append(tw(-p.barisPertama)).append('"')
            else if (p.barisPertama > 0f) sb.append(" w:firstLine=\"").append(tw(p.barisPertama)).append('"')
            sb.append("/>")
        }
        sb.append("<w:jc w:val=\"").append(
            when (p.rata) {
                Rata.KIRI -> "left"
                Rata.TENGAH -> "center"
                Rata.KANAN -> "right"
                Rata.PENUH -> "both"
            },
        ).append("\"/>")
        p.ukuranTanda?.let { sb.append("<w:rPr><w:sz w:val=\"").append(hp(it)).append("\"/><w:szCs w:val=\"").append(hp(it)).append("\"/></w:rPr>") }
        sectPr?.let { sb.append(it) }
        sb.append("</w:pPr>")
        if (p.kolomBaru) sb.append("<w:r><w:br w:type=\"column\"/></w:r>")
        for (isi in p.isi) {
            when (isi) {
                is Lari -> lari(sb, isi)
                is GambarSebaris -> rId[isi.kunci]?.let { gambarSebaris(sb, it, isi) }
                is GambarApung -> rId[isi.kunci]?.let { gambarApung(sb, it, isi) }
                is NomorHalaman -> {
                    sb.append("<w:fldSimple w:instr=\" PAGE \">")
                    lari(sb, isi.gaya.copy(teks = "1"))
                    sb.append("</w:fldSimple>")
                }
            }
        }
        sb.append("</w:p>")
    }

    private fun lari(sb: StringBuilder, l: Lari) {
        sb.append("<w:r><w:rPr>")
        val f = esc(l.font)
        sb.append("<w:rFonts w:ascii=\"").append(f).append("\" w:hAnsi=\"").append(f).append("\" w:eastAsia=\"").append(f).append("\" w:cs=\"").append(f).append("\"/>")
        if (l.tebal) sb.append("<w:b/><w:bCs/>")
        if (l.miring) sb.append("<w:i/><w:iCs/>")
        if (l.warna != 0) sb.append("<w:color w:val=\"").append(warna(l.warna)).append("\"/>")
        sb.append("<w:sz w:val=\"").append(hp(l.ukuran)).append("\"/><w:szCs w:val=\"").append(hp(l.ukuran)).append("\"/>")
        if (l.garisBawah) sb.append("<w:u w:val=\"single\"/>")
        if (l.posisi != 0) sb.append("<w:vertAlign w:val=\"").append(if (l.posisi > 0) "superscript" else "subscript").append("\"/>")
        sb.append("</w:rPr>")
        l.teks.split('\t').forEachIndexed { i, bagian ->
            if (i > 0) sb.append("<w:tab/>")
            if (bagian.isNotEmpty()) sb.append("<w:t xml:space=\"preserve\">").append(esc(bagian)).append("</w:t>")
        }
        sb.append("</w:r>")
    }

    private fun grafik(sb: StringBuilder, id: Int, rel: String, cx: Long, cy: Long) {
        sb.append("<wp:docPr id=\"").append(id).append("\" name=\"Gambar ").append(id).append("\"/>")
        sb.append("<wp:cNvGraphicFramePr><a:graphicFrameLocks noChangeAspect=\"1\"/></wp:cNvGraphicFramePr>")
        sb.append("<a:graphic><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\"><pic:pic>")
        sb.append("<pic:nvPicPr><pic:cNvPr id=\"").append(id).append("\" name=\"Gambar ").append(id).append("\"/><pic:cNvPicPr/></pic:nvPicPr>")
        sb.append("<pic:blipFill><a:blip r:embed=\"").append(rel).append("\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>")
        sb.append("<pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"").append(cx).append("\" cy=\"").append(cy).append("\"/></a:xfrm>")
        sb.append("<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr></pic:pic></a:graphicData></a:graphic>")
    }

    private fun gambarSebaris(sb: StringBuilder, rel: String, g: GambarSebaris) {
        val id = ++idGambar
        val cx = emu(g.lebar)
        val cy = emu(g.tinggi)
        sb.append("<w:r><w:drawing><wp:inline distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\"><wp:extent cx=\"").append(cx).append("\" cy=\"").append(cy).append("\"/>")
        grafik(sb, id, rel, cx, cy)
        sb.append("</wp:inline></w:drawing></w:r>")
    }

    private fun gambarApung(sb: StringBuilder, rel: String, g: GambarApung) {
        val id = ++idGambar
        val cx = emu(g.lebar)
        val cy = emu(g.tinggi)
        sb.append("<w:r><w:drawing><wp:anchor distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\" simplePos=\"0\" relativeHeight=\"").append(id + 1000)
            .append("\" behindDoc=\"").append(if (g.belakang) 1 else 0).append("\" locked=\"0\" layoutInCell=\"1\" allowOverlap=\"1\">")
        sb.append("<wp:simplePos x=\"0\" y=\"0\"/>")
        sb.append("<wp:positionH relativeFrom=\"page\"><wp:posOffset>").append(emu(g.x)).append("</wp:posOffset></wp:positionH>")
        sb.append("<wp:positionV relativeFrom=\"page\"><wp:posOffset>").append(emu(g.y)).append("</wp:posOffset></wp:positionV>")
        sb.append("<wp:extent cx=\"").append(cx).append("\" cy=\"").append(cy).append("\"/><wp:effectExtent l=\"0\" t=\"0\" r=\"0\" b=\"0\"/><wp:wrapNone/>")
        grafik(sb, id, rel, cx, cy)
        sb.append("</wp:anchor></w:drawing></w:r>")
    }

    private fun tabel(sb: StringBuilder, t: Tabel) {
        sb.append("<w:tbl><w:tblPr><w:tblW w:w=\"").append(tw(t.kolom.sum())).append("\" w:type=\"dxa\"/>")
        sb.append("<w:tblInd w:w=\"").append(tw(t.kiri)).append("\" w:type=\"dxa\"/><w:tblLayout w:type=\"fixed\"/></w:tblPr><w:tblGrid>")
        t.kolom.forEach { sb.append("<w:gridCol w:w=\"").append(tw(it)).append("\"/>") }
        sb.append("</w:tblGrid>")
        for (b in t.baris) {
            sb.append("<w:tr><w:trPr><w:trHeight w:val=\"").append(tw(b.tinggi)).append("\" w:hRule=\"atLeast\"/></w:trPr>")
            for (s in b.sel) {
                sb.append("<w:tc><w:tcPr><w:tcW w:w=\"").append(tw(s.lebar)).append("\" w:type=\"dxa\"/>")
                if (s.rentang > 1) sb.append("<w:gridSpan w:val=\"").append(s.rentang).append("\"/>")
                when (s.gabung) {
                    Gabung.AWAL -> sb.append("<w:vMerge w:val=\"restart\"/>")
                    Gabung.LANJUT -> sb.append("<w:vMerge/>")
                    Gabung.TIDAK -> Unit
                }
                sb.append("<w:tcBorders>")
                tepi(sb, "top", s.atas)
                tepi(sb, "left", s.kiri)
                tepi(sb, "bottom", s.bawah)
                tepi(sb, "right", s.kanan)
                sb.append("</w:tcBorders>")
                s.arsir?.let { sb.append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"").append(warna(it)).append("\"/>") }
                sb.append("</w:tcPr>")
                s.isi.ifEmpty { listOf(Paragraf(emptyList())) }.forEach { paragraf(sb, it) }
                sb.append("</w:tc>")
            }
            sb.append("</w:tr>")
        }
        sb.append("</w:tbl>")
    }

    private fun tepi(sb: StringBuilder, sisi: String, t: Tepi?) {
        sb.append("<w:").append(sisi)
        if (t == null) {
            sb.append(" w:val=\"nil\"/>")
        } else {
            sb.append(" w:val=\"single\" w:sz=\"").append((t.tebal * 8).roundToInt().coerceIn(2, 96)).append("\" w:space=\"0\" w:color=\"").append(warna(t.warna)).append("\"/>")
        }
    }

    companion object {
        const val MIME = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"

        private fun tw(pt: Float): Int = (pt * 20).roundToInt()
        private fun hp(pt: Float): Int = (pt * 2).roundToInt().coerceAtLeast(2)
        private fun emu(pt: Float): Long = (pt * 12700.0).toLong().coerceAtLeast(1)
        private fun warna(w: Int): String = String.format(Locale.ROOT, "%06X", w and 0xFFFFFF)

        /** Teks aman XML: karakter kendali dan surrogat yatim dibuang. */
        internal fun esc(s: String): String {
            val b = StringBuilder(s.length + 16)
            var i = 0
            while (i < s.length) {
                val c = s[i]
                when {
                    c == '&' -> b.append("&amp;")
                    c == '<' -> b.append("&lt;")
                    c == '>' -> b.append("&gt;")
                    c == '"' -> b.append("&quot;")
                    Character.isHighSurrogate(c) && i + 1 < s.length && Character.isLowSurrogate(s[i + 1]) -> {
                        b.append(c).append(s[i + 1])
                        i++
                    }
                    Character.isSurrogate(c) -> Unit
                    c < ' ' && c != '\t' && c != '\n' && c != '\r' -> Unit
                    c == '￾' || c == '￿' -> Unit
                    else -> b.append(c)
                }
                i++
            }
            return b.toString()
        }

        private const val XML = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
        private const val REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
        private const val NS = "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\" " +
            "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" " +
            "xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\" " +
            "xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" " +
            "xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\""

        private const val GAYA = XML + "<w:styles xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">" +
            "<w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii=\"Calibri\" w:hAnsi=\"Calibri\" w:eastAsia=\"Calibri\" w:cs=\"Calibri\"/>" +
            "<w:sz w:val=\"22\"/><w:szCs w:val=\"22\"/></w:rPr></w:rPrDefault>" +
            "<w:pPrDefault><w:pPr><w:spacing w:after=\"0\" w:line=\"240\" w:lineRule=\"auto\"/></w:pPr></w:pPrDefault></w:docDefaults>" +
            "<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/><w:qFormat/></w:style>" +
            "<w:style w:type=\"character\" w:default=\"1\" w:styleId=\"DefaultParagraphFont\"><w:name w:val=\"Default Paragraph Font\"/>" +
            "<w:uiPriority w:val=\"1\"/><w:semiHidden/><w:unhideWhenUsed/></w:style>" +
            "<w:style w:type=\"table\" w:default=\"1\" w:styleId=\"TableNormal\"><w:name w:val=\"Normal Table\"/><w:uiPriority w:val=\"99\"/>" +
            "<w:semiHidden/><w:unhideWhenUsed/><w:tblPr><w:tblInd w:w=\"0\" w:type=\"dxa\"/><w:tblCellMar><w:top w:w=\"0\" w:type=\"dxa\"/>" +
            "<w:left w:w=\"108\" w:type=\"dxa\"/><w:bottom w:w=\"0\" w:type=\"dxa\"/><w:right w:w=\"108\" w:type=\"dxa\"/></w:tblCellMar></w:tblPr></w:style>" +
            "<w:style w:type=\"numbering\" w:default=\"1\" w:styleId=\"NoList\"><w:name w:val=\"No List\"/><w:uiPriority w:val=\"99\"/>" +
            "<w:semiHidden/><w:unhideWhenUsed/></w:style></w:styles>"

        private const val SETELAN = XML + "<w:settings xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">" +
            "<w:defaultTabStop w:val=\"720\"/><w:characterSpacingControl w:val=\"doNotCompress\"/>" +
            "<w:compat><w:compatSetting w:name=\"compatibilityMode\" w:uri=\"http://schemas.microsoft.com/office/word\" w:val=\"15\"/></w:compat>" +
            "</w:settings>"

        private const val AKAR_RELS = XML + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
            "<Relationship Id=\"rId1\" Type=\"$REL/officeDocument\" Target=\"word/document.xml\"/>" +
            "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties\" Target=\"docProps/core.xml\"/>" +
            "<Relationship Id=\"rId3\" Type=\"$REL/extended-properties\" Target=\"docProps/app.xml\"/></Relationships>"

        private const val JENIS = XML + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
            "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
            "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
            "<Default Extension=\"png\" ContentType=\"image/png\"/><Default Extension=\"jpeg\" ContentType=\"image/jpeg\"/>" +
            "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>" +
            "<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/>" +
            "<Override PartName=\"/word/settings.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.settings+xml\"/>" +
            "<Override PartName=\"/docProps/core.xml\" ContentType=\"application/vnd.openxmlformats-package.core-properties+xml\"/>" +
            "<Override PartName=\"/docProps/app.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.extended-properties+xml\"/></Types>"
    }
}
