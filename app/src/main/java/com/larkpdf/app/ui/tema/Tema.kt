package com.larkpdf.app.ui.tema

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.larkpdf.app.R
import java.util.Locale

/**
 * Palet situs larkpdf.com (web/src/site.css): kertas putih kebiruan, tinta biru malam, aksen biru Lark
 * dari lembar belakang ikon, merah ikon. Amber petir tinggal untuk favorit, kemajuan baca, dan sorotan.
 * Gelap = hitam pekat (piksel OLED padam), lembar dan kapsul abu sangat gelap supaya tetap terpisah dari latar;
 * aksennya biru yang lebih terang supaya tetap terbaca.
 */
@Immutable
data class WarnaLark(
    val gelap: Boolean,
    val latar: Color,
    val permukaan: Color,
    val kapsul: Color,
    val teks: Color,
    val teks2: Color,
    val teks3: Color,
    val garis: Color,
    val aksen: Color,
    val diatasAksen: Color,
    val aksenTeks: Color,
    val pilAktif: Color,
    val merah: Color,
    val kemajuan: Color,
)

val WarnaGelap = WarnaLark(
    gelap = true,
    latar = Color(0xFF000000),
    permukaan = Color(0xFF111111),
    kapsul = Color(0xEB1A1A1A),
    teks = Color(0xFFF2F2F2),
    teks2 = Color(0xFFA6A6A6),
    teks3 = Color(0xFF8A8A8A),
    garis = Color(0x1FFFFFFF),
    aksen = Color(0xFF5AA2FF),
    diatasAksen = Color(0xFF06142B),
    aksenTeks = Color(0xFF5AA2FF),
    pilAktif = Color(0x2E5AA2FF),
    merah = Color(0xFFF5505E),
    kemajuan = Color(0xFFFFC44D),
)

val WarnaTerang = WarnaLark(
    gelap = false,
    latar = Color(0xFFF4F7FB),
    permukaan = Color(0xFFFFFFFF),
    kapsul = Color(0xEBFFFFFF),
    teks = Color(0xFF0F1D36),
    teks2 = Color(0xFF56627A),
    teks3 = Color(0xFF626E85),
    garis = Color(0x1A0F1D36),
    aksen = Color(0xFF0A57C2),
    diatasAksen = Color(0xFFFFFFFF),
    aksenTeks = Color(0xFF0A57C2),
    pilAktif = Color(0x290A57C2),
    merah = Color(0xFFD42A3C),
    kemajuan = Color(0xFFE0A21B),
)

private fun jakarta(berat: Int) = Font(
    R.font.plus_jakarta_sans,
    FontWeight(berat),
    variationSettings = FontVariation.Settings(FontVariation.weight(berat)),
)

val Jakarta = FontFamily(jakarta(400), jakarta(500), jakarta(600), jakarta(700), jakarta(800))

/**
 * Bahasa yang aksaranya tak dimiliki Plus Jakarta Sans (Kiril, CJK, Thai, Dewanagari, Arab):
 * seluruh UI memakai huruf sistem, bukan dua huruf bercampur dalam satu kalimat. Jarak huruf
 * dinolkan (Arab bersambung, Thai/Dewanagari bertumpuk), tinggi baris dibiarkan alami.
 */
private val BAHASA_HURUF_SISTEM = setOf("ru", "ja", "ko", "zh", "th", "hi", "ar")

/** Gaya teks yang dipakai mockup. Hurufnya mengikuti bahasa app ([pasang], dipanggil [LarkTema]). */
object Huruf {
    private class Gaya(val keluarga: FontFamily, private val latin: Boolean) {
        private fun jarak(v: Float) = if (latin) v.sp else 0.sp
        val judulLayar = TextStyle(fontFamily = keluarga, fontWeight = FontWeight.ExtraBold, fontSize = 28.sp, letterSpacing = jarak(-0.5f))
        val merek = TextStyle(fontFamily = keluarga, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, letterSpacing = jarak(-0.4f))
        val judulDokumen = TextStyle(fontFamily = keluarga, fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = if (latin) 24.sp else TextUnit.Unspecified)
        val judulLembar = TextStyle(fontFamily = keluarga, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        val baris = TextStyle(fontFamily = keluarga, fontWeight = FontWeight.Medium, fontSize = 16.sp)
        val barisTebal = TextStyle(fontFamily = keluarga, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        val nilai = TextStyle(fontFamily = keluarga, fontWeight = FontWeight.Normal, fontSize = 14.sp)
        val kecil = TextStyle(fontFamily = keluarga, fontWeight = FontWeight.Normal, fontSize = 13.sp)
        val label = TextStyle(fontFamily = keluarga, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = jarak(1.5f))
        val tombol = TextStyle(fontFamily = keluarga, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }

    private val latin = Gaya(Jakarta, latin = true)
    private val sistem = Gaya(FontFamily.Default, latin = false)

    @Volatile
    private var aktif = latin

    /** Ganti bahasa = Activity dibuat ulang, jadi cukup dipasang sekali tiap tema dibangun. */
    fun pasang(locale: Locale) {
        aktif = if (locale.language in BAHASA_HURUF_SISTEM) sistem else latin
    }

    val keluarga: FontFamily get() = aktif.keluarga
    val judulLayar: TextStyle get() = aktif.judulLayar
    val merek: TextStyle get() = aktif.merek
    val judulDokumen: TextStyle get() = aktif.judulDokumen
    val judulLembar: TextStyle get() = aktif.judulLembar
    val baris: TextStyle get() = aktif.baris
    val barisTebal: TextStyle get() = aktif.barisTebal
    val nilai: TextStyle get() = aktif.nilai
    val kecil: TextStyle get() = aktif.kecil
    val label: TextStyle get() = aktif.label
    val tombol: TextStyle get() = aktif.tombol
}

private val LocalWarna = staticCompositionLocalOf { WarnaGelap }

object Lark {
    val warna: WarnaLark
        @Composable get() = LocalWarna.current
}

@Composable
fun LarkTema(gelap: Boolean, isi: @Composable () -> Unit) {
    LocalConfiguration.current.locales[0]?.let(Huruf::pasang)
    val w = if (gelap) WarnaGelap else WarnaTerang
    val skema = if (gelap) {
        darkColorScheme(
            primary = w.aksen, onPrimary = w.diatasAksen, background = w.latar, onBackground = w.teks,
            surface = w.permukaan, onSurface = w.teks, onSurfaceVariant = w.teks2,
            surfaceContainerLow = w.permukaan, surfaceContainer = w.permukaan, surfaceContainerHigh = w.permukaan,
            surfaceContainerHighest = w.permukaan, outline = w.teks3, error = w.merah,
        )
    } else {
        lightColorScheme(
            primary = w.aksen, onPrimary = w.diatasAksen, background = w.latar, onBackground = w.teks,
            surface = w.permukaan, onSurface = w.teks, onSurfaceVariant = w.teks2,
            surfaceContainerLow = w.permukaan, surfaceContainer = w.permukaan, surfaceContainerHigh = w.permukaan,
            surfaceContainerHighest = w.permukaan, outline = w.teks3, error = w.merah,
        )
    }
    CompositionLocalProvider(LocalWarna provides w) {
        MaterialTheme(colorScheme = skema, typography = Typography().pakai(Huruf.keluarga), content = isi)
    }
}

private fun Typography.pakai(huruf: FontFamily) = Typography(
    displayLarge = displayLarge.copy(fontFamily = huruf), displayMedium = displayMedium.copy(fontFamily = huruf),
    displaySmall = displaySmall.copy(fontFamily = huruf), headlineLarge = headlineLarge.copy(fontFamily = huruf),
    headlineMedium = headlineMedium.copy(fontFamily = huruf), headlineSmall = headlineSmall.copy(fontFamily = huruf),
    titleLarge = titleLarge.copy(fontFamily = huruf), titleMedium = titleMedium.copy(fontFamily = huruf),
    titleSmall = titleSmall.copy(fontFamily = huruf), bodyLarge = bodyLarge.copy(fontFamily = huruf),
    bodyMedium = bodyMedium.copy(fontFamily = huruf), bodySmall = bodySmall.copy(fontFamily = huruf),
    labelLarge = labelLarge.copy(fontFamily = huruf), labelMedium = labelMedium.copy(fontFamily = huruf),
    labelSmall = labelSmall.copy(fontFamily = huruf),
)
