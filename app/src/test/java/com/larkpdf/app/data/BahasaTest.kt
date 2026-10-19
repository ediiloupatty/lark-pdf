package com.larkpdf.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/**
 * 18 bahasa tetap utuh: tiap tag di [Bahasa.TAG] punya values-* sendiri, locales_config (Setelan ›
 * Bahasa aplikasi Android 13+) memuat tag yang sama, dan tiap terjemahan lengkap dengan placeholder
 * yang sama dengan bahasa Inggris. Uji unit berjalan di folder modul app.
 */
class BahasaTest {
    private val res = File("src/main/res")

    private fun folder(tag: String) = when (tag) {
        "en" -> "values"
        "id" -> "values-in"
        "zh-Hans" -> "values-b+zh+Hans"
        "zh-Hant" -> "values-b+zh+Hant"
        "pt-BR" -> "values-pt-rBR"
        else -> "values-$tag"
    }

    private class Teks(val teks: Map<String, String>, val jamak: Map<String, Map<String, String>>, val tetap: Set<String>)

    private fun baca(f: File): Teks {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(f)
        val teks = LinkedHashMap<String, String>()
        val tetap = HashSet<String>()
        val s = doc.getElementsByTagName("string")
        for (i in 0 until s.length) {
            val e = s.item(i) as Element
            teks[e.getAttribute("name")] = e.textContent
            if (e.getAttribute("translatable") == "false") tetap += e.getAttribute("name")
        }
        val jamak = LinkedHashMap<String, Map<String, String>>()
        val p = doc.getElementsByTagName("plurals")
        for (i in 0 until p.length) {
            val e = p.item(i) as Element
            val item = e.getElementsByTagName("item")
            jamak[e.getAttribute("name")] = (0 until item.length).associate { j ->
                val q = item.item(j) as Element
                q.getAttribute("quantity") to q.textContent
            }
        }
        return Teks(teks, jamak, tetap)
    }

    /** "%1$d", "%s", "%%" diurutkan: placeholder tanpa nomor dianggap "%1$". */
    private fun placeholder(t: String): List<String> =
        Regex("%(\\d+\\$)?[sd]|%%").findAll(t).map { m -> m.value.replace(Regex("^%([sd])$"), "%1\\$$1") }.sorted().toList()

    @Test
    fun tiapBahasaPunyaTerjemahanDanNamaSendiri() {
        assertEquals(18, Bahasa.TAG.size)
        assertEquals(Bahasa.TAG.toSet(), Bahasa.NAMA.keys)
        for (tag in Bahasa.TAG) assertTrue("tak ada ${folder(tag)}", File(res, folder(tag) + "/strings.xml").exists())
    }

    @Test
    fun localeConfigSamaDenganDaftarBahasa() {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(res, "xml/locales_config.xml"))
        val l = doc.getElementsByTagName("locale")
        // Pengurai tanpa namespace: atributnya tetap bernama "android:name".
        val tag = (0 until l.length).map { (l.item(it) as Element).getAttribute("android:name") }
            .map { if (it == "in") "id" else it }
        assertEquals(Bahasa.TAG.toSet(), tag.toSet())
        assertEquals(Bahasa.TAG.size, tag.size)
    }

    @Test
    fun terjemahanLengkapDenganPlaceholderSama() {
        val dasar = baca(File(res, "values/strings.xml"))
        for (tag in Bahasa.TAG - "en") {
            val t = baca(File(res, folder(tag) + "/strings.xml"))
            for ((k, v) in dasar.teks) {
                if (k in dasar.tetap) continue
                val tv = t.teks[k]
                assertTrue("$tag: $k hilang", tv != null)
                assertEquals("$tag: placeholder $k", placeholder(v), placeholder(tv!!))
            }
            for (k in t.teks.keys) assertTrue("$tag: $k berlebih", k in dasar.teks && k !in dasar.tetap)
            for ((k, isi) in dasar.jamak) {
                val ti = t.jamak[k]
                assertTrue("$tag: jamak $k hilang", ti != null)
                assertTrue("$tag: jamak $k tanpa other", ti!!.containsKey("other"))
                assertEquals("$tag: placeholder $k.other", placeholder(isi.getValue("other")), placeholder(ti.getValue("other")))
            }
        }
    }

    @Test
    fun localeSistemDicocokkanKeBahasaApp() {
        assertEquals("zh-Hant", Bahasa.cocokkan(Locale.forLanguageTag("zh-TW")))
        assertEquals("zh-Hant", Bahasa.cocokkan(Locale.forLanguageTag("zh-Hant-HK")))
        assertEquals("zh-Hans", Bahasa.cocokkan(Locale.forLanguageTag("zh-CN")))
        assertEquals("zh-Hans", Bahasa.cocokkan(Locale.forLanguageTag("zh")))
        assertEquals("pt-BR", Bahasa.cocokkan(Locale.forLanguageTag("pt-PT")))
        assertEquals("id", Bahasa.cocokkan(Locale("in", "ID")))
        assertEquals("id", Bahasa.cocokkan(Locale.forLanguageTag("id-ID")))
        assertEquals("ar", Bahasa.cocokkan(Locale.forLanguageTag("ar-EG")))
        assertNull(Bahasa.cocokkan(Locale.forLanguageTag("sw")))
    }
}
