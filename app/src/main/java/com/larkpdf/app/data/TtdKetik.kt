package com.larkpdf.app.data

import android.content.Context
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import androidx.annotation.FontRes
import androidx.core.content.res.ResourcesCompat
import com.larkpdf.app.R
import java.text.Normalizer
import kotlin.math.abs

/**
 * Tanda tangan yang diketik: nama ditulis dengan huruf tulisan tangan (OFL, ikut di app), lalu
 * garis tepi hurufnya diambil jadi bentuk vektor. Tiap huruf hanya ditawarkan bila semua aksara
 * nama ada di dalamnya; nama beraksara lain (Arab, Hindi, Jepang, …) memakai huruf sistem.
 */
object TtdKetik {
    class Gaya(val kunci: String, val jenis: Typeface)

    private class Huruf(val kunci: String, @param:FontRes val sumber: Int, val cakupan: IntArray)

    private val HURUF = listOf(
        Huruf("mrs_saint_delafield", R.font.ttd_mrs_saint_delafield, Cakupan.MRS_SAINT_DELAFIELD),
        Huruf("herr_von_muellerhoff", R.font.ttd_herr_von_muellerhoff, Cakupan.HERR_VON_MUELLERHOFF),
        Huruf("dancing_script", R.font.ttd_dancing_script, Cakupan.DANCING_SCRIPT),
        Huruf("marck_script", R.font.ttd_marck_script, Cakupan.MARCK_SCRIPT),
    )

    /** Nama yang dipakai: huruf gabungan (NFC) supaya "ệ" yang diketik terurai tetap dikenali. */
    fun rapikan(teks: String): String = Normalizer.normalize(teks.trim().replace(Regex("\\s+"), " "), Normalizer.Form.NFC)

    /** Gaya yang bisa menulis [teks] utuh; tanpa satu pun = dua huruf sistem. */
    fun pilihan(context: Context, teks: String): List<Gaya> {
        val t = rapikan(teks)
        val cocok = HURUF.filter { h -> t.codePoints().allMatch { dalam(h.cakupan, it) } }
            .mapNotNull { h -> runCatching { ResourcesCompat.getFont(context, h.sumber) }.getOrNull()?.let { Gaya(h.kunci, it) } }
        return cocok.ifEmpty { listOf(Gaya("serif", Typeface.SERIF), Gaya("sans", Typeface.DEFAULT)) }
    }

    /** Garis tepi [teks] dengan [gaya] (piksel, y ke bawah); kosong bila tak ada yang tergambar. */
    fun bentuk(gaya: Gaya, teks: String): List<FloatArray> {
        val t = rapikan(teks)
        if (t.isEmpty()) return emptyList()
        val cat = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = gaya.jenis
            textSize = UKURAN
        }
        val jalur = Path()
        cat.getTextPath(t, 0, t.length, 0f, 0f, jalur)
        // [pecahan, x, y] per titik; dua titik berpecahan sama = pindah ke bentuk berikutnya.
        val a = jalur.approximate(GALAT)
        val hasil = ArrayList<FloatArray>()
        val kini = FloatDaftar()
        fun selesai() {
            var n = kini.ukuran
            val isi = kini.keArray()
            // Titik penutup yang sama dengan titik awal dibuang.
            if (n >= 4 && abs(isi[0] - isi[n - 2]) < 0.01f && abs(isi[1] - isi[n - 1]) < 0.01f) n -= 2
            if (n >= 6) hasil += isi.copyOf(n)
            kini.kosongkan()
        }
        for (i in 0 until a.size / 3) {
            if (i > 0 && a[i * 3] == a[i * 3 - 3]) selesai()
            kini.tambah(a[i * 3 + 1], a[i * 3 + 2])
        }
        selesai()
        return Jejak.sederhanakanSemua(hasil)
    }

    private fun dalam(rentang: IntArray, kode: Int): Boolean {
        var i = 0
        while (i < rentang.size) {
            if (kode < rentang[i]) return false
            if (kode <= rentang[i + 1]) return true
            i += 2
        }
        return false
    }

    /** Ukuran huruf saat garis tepinya diambil (piksel): cukup halus untuk dicetak besar. */
    private const val UKURAN = 220f

    /** Galat terbesar kurva → garis lurus (piksel). */
    private const val GALAT = 0.2f

    /** Rentang kode yang ada di tiap huruf (dari tabel cmap-nya), [awal, akhir] berurutan. */
    private object Cakupan {
        val MRS_SAINT_DELAFIELD = intArrayOf(
            0x20, 0x7E, 0xA1, 0xAC, 0xAE, 0xFF, 0x131, 0x131, 0x141, 0x142, 0x152, 0x153,
            0x160, 0x161, 0x178, 0x178, 0x17D, 0x17E, 0x2C6, 0x2C7, 0x2D8, 0x2DD, 0x3C0, 0x3C0,
            0x2013, 0x2014, 0x2018, 0x201A, 0x201C, 0x201E, 0x2020, 0x2020, 0x2022, 0x2022, 0x2026, 0x2026,
            0x2030, 0x2030, 0x2039, 0x203A, 0x2044, 0x2044, 0x2074, 0x2074, 0x20AC, 0x20AC, 0x2122, 0x2122,
            0x2212, 0x2212, 0x221A, 0x221A, 0x222B, 0x222B, 0x2260, 0x2260, 0x2264, 0x2265, 0xFB01, 0xFB02,
        )
        val HERR_VON_MUELLERHOFF = intArrayOf(
            0x20, 0x5D, 0x5F, 0x7E, 0xA1, 0xAC, 0xAE, 0xFF, 0x131, 0x131, 0x141, 0x142,
            0x152, 0x153, 0x160, 0x161, 0x178, 0x178, 0x17D, 0x17E, 0x2C6, 0x2C7, 0x2D8, 0x2DD,
            0x2013, 0x2014, 0x2018, 0x201A, 0x201C, 0x201E, 0x2020, 0x2020, 0x2022, 0x2022, 0x2026, 0x2026,
            0x2030, 0x2030, 0x2039, 0x203A, 0x2044, 0x2044, 0x2074, 0x2074, 0x20AC, 0x20AC, 0x2122, 0x2122,
            0x2212, 0x2212, 0x2264, 0x2265, 0xFB01, 0xFB02,
        )
        val DANCING_SCRIPT = intArrayOf(
            0x20, 0x7E, 0xA0, 0x17E, 0x18F, 0x18F, 0x192, 0x192, 0x1A0, 0x1A1, 0x1AF, 0x1B0,
            0x1C4, 0x1CC, 0x1E6, 0x1E7, 0x1EA, 0x1EB, 0x1FA, 0x21B, 0x22A, 0x22D, 0x230, 0x233,
            0x237, 0x237, 0x259, 0x259, 0x2BC, 0x2BC, 0x2C6, 0x2C7, 0x2C9, 0x2C9, 0x2D8, 0x2DD,
            0x300, 0x304, 0x306, 0x30C, 0x30F, 0x30F, 0x311, 0x312, 0x31B, 0x31B, 0x323, 0x324,
            0x326, 0x328, 0x32E, 0x32E, 0x331, 0x331, 0x335, 0x335, 0x1E80, 0x1E85, 0x1E9E, 0x1E9E,
            0x1EA0, 0x1EF9, 0x2013, 0x2014, 0x2018, 0x201A, 0x201C, 0x201E, 0x2020, 0x2022, 0x2026, 0x2026,
            0x2030, 0x2030, 0x2039, 0x203A, 0x2044, 0x2044, 0x2074, 0x2074, 0x20A1, 0x20A1, 0x20A3, 0x20A4,
            0x20A6, 0x20A7, 0x20A9, 0x20A9, 0x20AB, 0x20AD, 0x20B1, 0x20B2, 0x20B5, 0x20B5, 0x20B9, 0x20BA,
            0x20BC, 0x20BD, 0x2116, 0x2116, 0x2122, 0x2122, 0x2205, 0x2205, 0x2212, 0x2212, 0x2215, 0x2215,
            0x2219, 0x2219, 0x2248, 0x2248, 0x2260, 0x2260, 0x2264, 0x2265, 0xFB01, 0xFB02,
        )
        val MARCK_SCRIPT = intArrayOf(
            0x20, 0x7E, 0xA1, 0xA3, 0xA5, 0xA9, 0xAB, 0xAB, 0xAE, 0xB1, 0xB4, 0xB5,
            0xB7, 0xB8, 0xBB, 0xBB, 0xBF, 0x131, 0x133, 0x149, 0x14C, 0x17E, 0x192, 0x192,
            0x1FC, 0x1FF, 0x218, 0x219, 0x2C6, 0x2C7, 0x2D8, 0x2DD, 0x401, 0x40C, 0x40E, 0x44F,
            0x451, 0x45C, 0x45E, 0x45F, 0x490, 0x491, 0x1E80, 0x1E85, 0x1EF2, 0x1EF3, 0x2013, 0x2014,
            0x2018, 0x201A, 0x201C, 0x201E, 0x2020, 0x2022, 0x2026, 0x2026, 0x2030, 0x2030, 0x2039, 0x203A,
            0x2044, 0x2044, 0x20AC, 0x20AC, 0x2116, 0x2116, 0x2248, 0x2248, 0x2264, 0x2265,
        )
    }
}
