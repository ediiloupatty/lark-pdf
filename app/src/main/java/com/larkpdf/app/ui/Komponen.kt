package com.larkpdf.app.ui

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.larkpdf.app.R
import com.larkpdf.app.Wadah
import com.larkpdf.app.data.Entri
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Huruf kapital menurut bahasa app (Turki: i → İ, bukan I). */
@Composable
fun String.kapital(): String = uppercase(LocalConfiguration.current.locales[0] ?: Locale.ROOT)

/**
 * Isi yang tata letaknya berupa geometri halaman PDF (posisi ubin, zoom, sentuhan):
 * tetap kiri-ke-kanan walau app berbahasa Arab, sementara tombol dan teks di sekitarnya ikut dicerminkan.
 */
@Composable
fun KiriKeKanan(isi: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = isi)
}

/** Susunan halaman PDF menurut arah baca dokumennya ([kananKeKiri] = /Direction /R2L), apa pun bahasa app. */
@Composable
fun ArahHalaman(kananKeKiri: Boolean, isi: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides if (kananKeKiri) LayoutDirection.Rtl else LayoutDirection.Ltr, content = isi)
}

@Composable
fun LabelBagian(teks: String, modifier: Modifier = Modifier) {
    Text(teks.kapital(), style = Huruf.label, color = Lark.warna.teks3, modifier = modifier)
}

@Composable
fun GarisTipis() {
    HorizontalDivider(thickness = 1.dp, color = Lark.warna.garis)
}

/** Baris "ikon + judul + nilai". Baris nonaktif = fitur yang belum dibuat: tampil redup, tak bisa diketuk. */
@Composable
fun BarisIkon(
    ikon: ImageVector,
    judul: String,
    onClick: () -> Unit,
    nilai: String? = null,
    aktif: Boolean = true,
    warnaIkon: Color = Lark.warna.teks2,
    tinggi: Dp = 52.dp,
    panah: Boolean = false,
    /** Bukan null = baris sakelar: nilai teks diganti sakelar geser. */
    sakelar: Boolean? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = tinggi)
            .alpha(if (aktif) 1f else 0.38f)
            .ketuk(sakelar, aktif, onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(ikon, contentDescription = null, tint = warnaIkon, modifier = Modifier.size(22.dp))
        Text(judul, style = Huruf.baris, color = Lark.warna.teks, modifier = Modifier.weight(1f))
        if (sakelar != null) {
            Sakelar(sakelar)
        } else {
            if (nilai != null) Text(nilai, style = Huruf.nilai, color = Lark.warna.teks2)
            if (panah) Icon(Ikon.lanjut, contentDescription = null, tint = Lark.warna.teks3, modifier = Modifier.size(LEBAR_PANAH))
        }
    }
}

/**
 * Baris setelan "judul — nilai ›", atau "judul — sakelar" bila [sakelar] bukan null. Nilai tanpa panah tetap
 * menyisakan tempat panah supaya semua nilai rata kanan di satu garis.
 */
@Composable
fun BarisNilai(
    judul: String,
    onClick: () -> Unit,
    nilai: String? = null,
    warnaJudul: Color = Lark.warna.teks,
    panah: Boolean = true,
    sakelar: Boolean? = null,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 46.dp).ketuk(sakelar, true, onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(judul, style = Huruf.baris, color = warnaJudul, modifier = Modifier.weight(1f))
        if (sakelar != null) {
            Sakelar(sakelar)
            return@Row
        }
        if (nilai != null) Text(nilai, style = Huruf.nilai, color = Lark.warna.teks2)
        if (panah) {
            Icon(Ikon.lanjut, contentDescription = null, tint = Lark.warna.teks3, modifier = Modifier.size(LEBAR_PANAH))
        } else if (nilai != null) {
            Spacer(Modifier.width(LEBAR_PANAH))
        }
    }
}

private val LEBAR_PANAH = 16.dp

/** Seluruh baris yang diketuk; baris sakelar dibacakan pembaca layar sebagai sakelar beserta keadaannya. */
private fun Modifier.ketuk(sakelar: Boolean?, aktif: Boolean, onClick: () -> Unit): Modifier =
    if (sakelar != null) {
        toggleable(value = sakelar, enabled = aktif, role = Role.Switch, onValueChange = { onClick() })
    } else {
        clickable(enabled = aktif, onClick = onClick)
    }

/** Sakelar geser Lark: hanya gambar, ketukannya ditangani barisnya. */
@Composable
fun Sakelar(nyala: Boolean, modifier: Modifier = Modifier) {
    val w = Lark.warna
    val geser by animateDpAsState(if (nyala) 20.dp else 0.dp, label = "sakelar-geser")
    val jalur by animateColorAsState(if (nyala) w.aksen else w.teks.copy(alpha = if (w.gelap) 0.22f else 0.16f), label = "sakelar-jalur")
    Box(
        modifier
            .size(width = 46.dp, height = 26.dp)
            .clip(CircleShape)
            .background(jalur)
            .padding(3.dp),
    ) {
        Box(
            Modifier
                .padding(start = geser)
                .size(20.dp)
                .shadow(1.dp, CircleShape)
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}

/** Sampul halaman pertama. Selagi dirender (atau bila gagal) tampil kertas kosong bergaris. */
@Composable
fun SampulHalaman(wadah: Wadah, entri: Entri, lebar: Dp, tinggi: Dp, bayangan: Dp = 0.dp) {
    val lebarPx = with(LocalDensity.current) { lebar.roundToPx() }
    val gambar by produceState<ImageBitmap?>(null, entri.uri, lebarPx) {
        if (!entri.bersandi || wadah.brankas.ada(entri.uri)) value = wadah.sampul.ambil(entri.uri, lebarPx)?.asImageBitmap()
    }
    val bentuk = RoundedCornerShape(if (lebar > 60.dp) 4.dp else 3.dp)
    Box(
        Modifier
            .size(lebar, tinggi)
            .shadow(bayangan, bentuk)
            .clip(bentuk)
            .background(Color(0xFFFAFBFD)),
    ) {
        val isi = gambar
        if (isi != null) {
            Image(isi, contentDescription = null, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize())
        } else {
            Column(Modifier.padding(lebar / 8), verticalArrangement = Arrangement.spacedBy(lebar / 14)) {
                Box(Modifier.width(lebar / 2).height(lebar / 12).background(Color(0xFF0F1D36)))
                repeat(3) { Box(Modifier.fillMaxWidth().height(lebar / 22).background(Color(0xFFDAE2ED))) }
            }
            if (entri.bersandi) {
                Icon(Ikon.gembok, contentDescription = null, tint = Color(0xFF8591A6), modifier = Modifier.align(Alignment.Center).size(lebar / 2.5f))
            }
        }
    }
}

/** "10.42" untuk hari ini, "Kemarin", lalu "7 Okt". */
fun waktuSingkat(context: Context, millis: Long): String {
    val sekarang = Calendar.getInstance()
    val waktu = Calendar.getInstance().apply { timeInMillis = millis }
    val hariSama = sekarang.get(Calendar.YEAR) == waktu.get(Calendar.YEAR) &&
        sekarang.get(Calendar.DAY_OF_YEAR) == waktu.get(Calendar.DAY_OF_YEAR)
    if (hariSama) return DateFormat.getTimeFormat(context).format(Date(millis))
    val kemarin = (sekarang.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
    if (kemarin.get(Calendar.YEAR) == waktu.get(Calendar.YEAR) && kemarin.get(Calendar.DAY_OF_YEAR) == waktu.get(Calendar.DAY_OF_YEAR)) {
        return context.getString(R.string.kemarin)
    }
    val locale = context.resources.configuration.locales[0] ?: Locale.getDefault()
    val pola = DateFormat.getBestDateTimePattern(locale, if (sekarang.get(Calendar.YEAR) == waktu.get(Calendar.YEAR)) "dMMM" else "dMMMyyyy")
    return SimpleDateFormat(pola, locale).format(Date(millis))
}

@Composable
fun Jarak(tinggi: Dp) = Spacer(Modifier.height(tinggi))

/** Tombol utama amber (Pindai, Izinkan, Dukung). */
@Composable
fun TombolAksen(teks: String, onClick: () -> Unit, modifier: Modifier = Modifier, ikon: ImageVector? = null) {
    Row(
        modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Lark.warna.aksen)
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (ikon != null) Icon(ikon, contentDescription = null, tint = Lark.warna.diatasAksen, modifier = Modifier.size(20.dp))
        Text(teks, style = Huruf.tombol, color = Lark.warna.diatasAksen)
    }
}
