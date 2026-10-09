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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.larkpdf.app.R

/** Palet mockup v2. Aksen amber + merah berasal dari logo Kilat. */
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
    latar = Color(0xFF0F0E11),
    permukaan = Color(0xFF1A181D),
    kapsul = Color(0xEB221F25),
    teks = Color(0xFFF4F0EB),
    teks2 = Color(0xFFA8A19B),
    teks3 = Color(0xFF8E8780),
    garis = Color(0x12FFFFFF),
    aksen = Color(0xFFFFC44D),
    diatasAksen = Color(0xFF1A1407),
    aksenTeks = Color(0xFFFFC44D),
    pilAktif = Color(0x24FFC44D),
    merah = Color(0xFFF0475A),
    kemajuan = Color(0xFFFFC44D),
)

val WarnaTerang = WarnaLark(
    gelap = false,
    latar = Color(0xFFF6F4F1),
    permukaan = Color(0xFFFFFFFF),
    kapsul = Color(0xEBFFFFFF),
    teks = Color(0xFF1C1A18),
    teks2 = Color(0xFF6B645E),
    teks3 = Color(0xFF6B645E),
    garis = Color(0x12000000),
    aksen = Color(0xFFFFC44D),
    diatasAksen = Color(0xFF1A1407),
    aksenTeks = Color(0xFF7A4E00),
    pilAktif = Color(0x47FFC44D),
    merah = Color(0xFFC62F42),
    kemajuan = Color(0xFFE0A21B),
)

private fun jakarta(berat: Int) = Font(
    R.font.plus_jakarta_sans,
    FontWeight(berat),
    variationSettings = FontVariation.Settings(FontVariation.weight(berat)),
)

val Jakarta = FontFamily(jakarta(400), jakarta(500), jakarta(600), jakarta(700), jakarta(800))

/** Gaya teks yang dipakai mockup. */
object Huruf {
    val judulLayar = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.ExtraBold, fontSize = 28.sp, letterSpacing = (-0.5).sp)
    val merek = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, letterSpacing = (-0.4).sp)
    val judulDokumen = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 24.sp)
    val judulLembar = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.Bold, fontSize = 17.sp)
    val baris = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.Medium, fontSize = 16.sp)
    val barisTebal = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
    val nilai = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.Normal, fontSize = 14.sp)
    val kecil = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.Normal, fontSize = 13.sp)
    val label = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.5.sp)
    val tombol = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.Bold, fontSize = 14.sp)
}

private val LocalWarna = staticCompositionLocalOf { WarnaGelap }

object Lark {
    val warna: WarnaLark
        @Composable get() = LocalWarna.current
}

@Composable
fun LarkTema(gelap: Boolean, isi: @Composable () -> Unit) {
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
        MaterialTheme(colorScheme = skema, typography = Typography().pakai(Jakarta), content = isi)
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
