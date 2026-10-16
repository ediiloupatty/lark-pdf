package com.larkpdf.app.ui.banding

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import com.larkpdf.app.R
import com.larkpdf.app.data.banding.Aspek
import com.larkpdf.app.data.banding.HasilBanding
import com.larkpdf.app.data.banding.Jenis
import com.larkpdf.app.data.banding.JenisGambar
import com.larkpdf.app.data.banding.Perubahan
import com.larkpdf.app.ui.alat.ringkasNomor
import com.larkpdf.app.ui.tema.Lark
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Warna jenis perubahan. Titik/teks mengikuti tema; sorotan digambar di kertas PDF yang selalu terang. */
object WarnaBanding {
    fun titik(jenis: Jenis, gelap: Boolean): Color = when (jenis) {
        Jenis.TAMBAH -> if (gelap) Color(0xFF4CD38A) else Color(0xFF1E8E4E)
        Jenis.HAPUS -> if (gelap) Color(0xFFF0475A) else Color(0xFFC62F42)
        Jenis.UBAH -> if (gelap) Color(0xFFFF9F55) else Color(0xFFC25700)
        Jenis.FORMAT -> if (gelap) Color(0xFF6AA8FF) else Color(0xFF2563C9)
        Jenis.GAMBAR -> if (gelap) Color(0xFFB794FF) else Color(0xFF7448D0)
    }

    fun sorot(jenis: Jenis): Color = when (jenis) {
        Jenis.TAMBAH -> Color(0xFF2FB36A)
        Jenis.HAPUS -> Color(0xFFE5484D)
        Jenis.UBAH -> Color(0xFFFF8C42)
        Jenis.FORMAT -> Color(0xFF3B82F6)
        Jenis.GAMBAR -> Color(0xFF8B5CF6)
    }

    /** Tumpuk: tinta yang hanya ada di lama / hanya di baru. */
    val LAMA_SAJA = Color(0xFFE5484D)
    val BARU_SAJA = Color(0xFF1F9D55)
}

fun namaJenis(jenis: Jenis): Int = when (jenis) {
    Jenis.TAMBAH -> R.string.banding_ditambah
    Jenis.HAPUS -> R.string.banding_dihapus
    Jenis.UBAH -> R.string.banding_diubah
    Jenis.FORMAT -> R.string.banding_format
    Jenis.GAMBAR -> R.string.banding_gambar
}

fun namaGambar(j: JenisGambar): Int = when (j) {
    JenisGambar.TAMBAH -> R.string.banding_gambar_ditambah
    JenisGambar.HAPUS -> R.string.banding_gambar_dihapus
    JenisGambar.GANTI -> R.string.banding_gambar_diganti
}

/** Judul perubahan: "Diubah", "Gambar diganti", "Halaman 4–5 ditambah". */
fun judulPerubahan(p: Perubahan, r: Resources): String = when {
    p.jenis == Jenis.TAMBAH && p.halamanUtuhBaru.isNotEmpty() ->
        r.getQuantityString(R.plurals.banding_halaman_ditambah, p.halamanUtuhBaru.size, ringkasNomor(p.halamanUtuhBaru.map { it + 1 }))
    p.jenis == Jenis.HAPUS && p.halamanUtuhLama.isNotEmpty() ->
        r.getQuantityString(R.plurals.banding_halaman_dihapus, p.halamanUtuhLama.size, ringkasNomor(p.halamanUtuhLama.map { it + 1 }))
    p.jenis == Jenis.GAMBAR -> r.getString(namaGambar(p.gambar ?: JenisGambar.GANTI))
    else -> r.getString(namaJenis(p.jenis))
}

/** "hlm 3" atau "hlm 3 → 4" (nomor halaman lama → baru). */
fun halamanPerubahan(p: Perubahan, r: Resources): String {
    val a = p.lama?.halaman?.plus(1)
    val b = p.baru?.halaman?.plus(1)
    return when {
        a != null && b != null && a != b -> r.getString(R.string.banding_hlm_ke, a, b)
        else -> r.getString(R.string.banding_hlm, b ?: a ?: 1)
    }
}

/** Uraian perubahan format: "Tebal · Ukuran 11 → 12 pt". */
fun uraianFormat(p: Perubahan, r: Resources): String {
    val lama = p.gayaLama ?: return ""
    val baru = p.gayaBaru ?: return ""
    return p.aspek.sortedBy { it.ordinal }.joinToString(" · ") { a ->
        when (a) {
            Aspek.TEBAL -> r.getString(if (baru.tebal) R.string.banding_tebal else R.string.banding_tak_tebal)
            Aspek.MIRING -> r.getString(if (baru.miring) R.string.banding_miring else R.string.banding_tak_miring)
            Aspek.UKURAN -> r.getString(R.string.banding_ukuran, angkaPt(lama.ukuran), angkaPt(baru.ukuran))
            Aspek.FONT -> r.getString(R.string.banding_font, lama.font, baru.font)
            Aspek.WARNA -> r.getString(R.string.banding_warna)
        }
    }
}

fun namaAspek(a: Aspek): Int = when (a) {
    Aspek.FONT -> R.string.banding_aspek_font
    Aspek.UKURAN -> R.string.banding_aspek_ukuran
    Aspek.TEBAL -> R.string.banding_aspek_tebal
    Aspek.MIRING -> R.string.banding_aspek_miring
    Aspek.WARNA -> R.string.banding_aspek_warna
}

private fun angkaPt(v: Float): String =
    if (abs(v - v.roundToInt()) < 0.05f) v.roundToInt().toString() else String.format(Locale.getDefault(), "%.1f", v)

/**
 * Isi perubahan sebaris dengan konteksnya: teks lama dicoret merah, teks baru bersorot hijau,
 * beberapa kata sekitarnya redup. Format: teks yang berubah gaya; gambar: kosong.
 */
@Composable
fun teksPerubahan(h: HasilBanding, p: Perubahan, maks: Int = MAKS_TEKS): AnnotatedString {
    val w = Lark.warna
    val merah = WarnaBanding.titik(Jenis.HAPUS, w.gelap)
    val hijau = WarnaBanding.titik(Jenis.TAMBAH, w.gelap)
    val konteks = SpanStyle(color = w.teks2)
    val gayaLama = SpanStyle(color = merah, textDecoration = TextDecoration.LineThrough, background = merah.copy(alpha = 0.12f))
    val gayaBaru = SpanStyle(color = w.teks, background = hijau.copy(alpha = 0.22f))
    if (p.jenis == Jenis.GAMBAR) return AnnotatedString("")
    if (p.jenis == Jenis.FORMAT) return buildAnnotatedString { withStyle(SpanStyle(color = w.teks)) { append(h.teksBaru(p, maks)) } }
    val baru = h.baru.daftar(p.diKepala)
    // Konteks dari dokumen baru (yang sekarang): beberapa token sebelum dan sesudah.
    val awal = p.b.first
    val akhir = if (p.b.isEmpty()) p.b.first else p.b.last + 1
    val sebelum = (awal - KONTEKS).coerceAtLeast(0) until awal
    val sesudah = akhir until (akhir + KONTEKS).coerceAtMost(baru.size)
    return buildAnnotatedString {
        if (!sebelum.isEmpty()) {
            if (sebelum.first > 0) withStyle(konteks) { append("… ") }
            withStyle(konteks) { append(h.baru.teks(sebelum, diKepala = p.diKepala)) }
            append(' ')
        }
        if (!p.a.isEmpty()) withStyle(gayaLama) { append(h.teksLama(p, maks)) }
        if (!p.a.isEmpty() && !p.b.isEmpty()) append(' ')
        if (!p.b.isEmpty()) withStyle(gayaBaru) { append(h.teksBaru(p, maks)) }
        if (!sesudah.isEmpty()) {
            if (baru[sesudah.first].pisah > 0) append(' ')
            withStyle(konteks) { append(h.baru.teks(sesudah, diKepala = p.diKepala)) }
            if (sesudah.last < baru.lastIndex) withStyle(konteks) { append(" …") }
        }
    }
}

private const val KONTEKS = 4
private const val MAKS_TEKS = 220
