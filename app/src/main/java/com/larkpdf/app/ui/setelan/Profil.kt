package com.larkpdf.app.ui.setelan

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.larkpdf.app.R
import com.larkpdf.app.ui.GarisTipis
import com.larkpdf.app.ui.LabelBagian
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import java.util.Locale

/**
 * Pembuat app: ringkasan ala CV untuk orang yang ingin bekerja sama. Hanya data yang memang publik
 * (situs, email kerja, LinkedIn, GitHub); nomor HP, alamat, dan nilai sengaja tidak ditaruh di sini.
 */
private object Pembuat {
    const val NAMA = "Edi"
    const val STUDIO = "Larkon Technologies"
    const val SITUS = "https://yuhuhu.com"
    const val EMAIL = "ediloupatty@gmail.com"
    const val LINKEDIN = "https://www.linkedin.com/in/edi-loupatty"
    const val GITHUB = "https://github.com/ediiloupatty"
    const val KAMPUS = "Politeknik Negeri Manado"
    const val TAHUN_KULIAH = "2022 – 2026"
    val KEAHLIAN = listOf(
        "Kotlin", "Jetpack Compose", "C++ (NDK/JNI)", "Flutter", "TypeScript", "Next.js",
        "Node.js", "Cloudflare Workers", "Python", "SQL", "Git",
    )
}

private class AppLain(val ikon: Int, val nama: String, val ket: Int, val paket: String)

private val APP_LAIN = listOf(
    AppLain(R.drawable.app_lark_audio, "Lark Audio", R.string.profil_app_audio, "com.larkaudio.app"),
    AppLain(R.drawable.app_lark_laundry, "LarkLaundry", R.string.profil_app_laundry, "com.larklaundry.mobile"),
    AppLain(R.drawable.app_muara, "MUARA", R.string.profil_app_muara, "com.larkon.muara"),
)

/** Baris di puncak Setelan: foto, nama, peran. */
@Composable
fun BarisProfil(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val w = Lark.warna
    Row(
        modifier.fillMaxWidth().heightIn(min = 72.dp).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        FotoPembuat(Modifier.size(48.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.profil_pembuat), style = Huruf.kecil.copy(fontSize = 12.sp), color = w.teks3)
            Text(Pembuat.NAMA, style = Huruf.barisTebal.copy(fontSize = 17.sp), color = w.teks)
            Text(stringResource(R.string.profil_peran), style = Huruf.kecil, color = w.teks2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Ikon.lanjut, contentDescription = null, tint = w.teks3, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun FotoPembuat(modifier: Modifier = Modifier) {
    Image(
        painterResource(R.drawable.profil_edi),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.clip(CircleShape),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfilLayar(ruangBawah: PaddingValues, onKembali: () -> Unit) {
    BackHandler(onBack = onKembali)
    val context = LocalContext.current
    val w = Lark.warna
    val negara = remember { Locale("", "ID").displayCountry }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = ruangBawah) {
        item {
            Row(Modifier.statusBarsPadding().padding(start = 8.dp, top = 8.dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onKembali) {
                    Icon(Ikon.kembali, contentDescription = stringResource(R.string.kembali), tint = w.teks, modifier = Modifier.size(22.dp))
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                FotoPembuat(Modifier.size(112.dp))
                Text(Pembuat.NAMA, style = Huruf.judulLayar, color = w.teks, modifier = Modifier.padding(top = 14.dp))
                Text(stringResource(R.string.profil_peran), style = Huruf.nilai, color = w.teks2, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 2.dp))
                Text("${Pembuat.STUDIO} · $negara", style = Huruf.kecil, color = w.teks3, modifier = Modifier.padding(top = 2.dp))
                Row(
                    Modifier.padding(top = 12.dp).clip(RoundedCornerShape(50)).background(w.pilAktif).padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(WARNA_TERBUKA))
                    Text(stringResource(R.string.profil_terbuka), style = Huruf.kecil.copy(fontWeight = FontWeight.SemiBold), color = w.aksenTeks)
                }
            }
        }
        item {
            Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TombolKontak(Ikon.situs, stringResource(R.string.profil_situs), Modifier.weight(1f)) { buka(context, Uri.parse(Pembuat.SITUS)) }
                TombolKontak(Ikon.surat, stringResource(R.string.profil_email), Modifier.weight(1f)) { buka(context, Uri.parse("mailto:${Pembuat.EMAIL}")) }
                TombolKontak(Ikon.linkedin, "LinkedIn", Modifier.weight(1f)) { buka(context, Uri.parse(Pembuat.LINKEDIN)) }
                TombolKontak(Ikon.kode, "GitHub", Modifier.weight(1f)) { buka(context, Uri.parse(Pembuat.GITHUB)) }
            }
        }
        item {
            Text(
                stringResource(R.string.profil_bio),
                style = Huruf.nilai.copy(lineHeight = 21.sp),
                color = w.teks2,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 22.dp),
            )
        }
        item { LabelBagian(stringResource(R.string.profil_aplikasi), Modifier.padding(start = 24.dp, top = 26.dp, bottom = 4.dp)) }
        APP_LAIN.forEachIndexed { i, app ->
            item(key = app.paket) {
                Column(Modifier.padding(horizontal = 24.dp)) {
                    if (i > 0) GarisTipis()
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 64.dp)
                            .clickable { buka(context, Uri.parse("https://play.google.com/store/apps/details?id=${app.paket}")) },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Image(painterResource(app.ikon), contentDescription = null, modifier = Modifier.size(44.dp).clip(RoundedCornerShape(11.dp)))
                        Column(Modifier.weight(1f)) {
                            Text(app.nama, style = Huruf.barisTebal, color = w.teks)
                            Text(stringResource(app.ket), style = Huruf.kecil, color = w.teks2)
                        }
                        Icon(Ikon.lanjut, contentDescription = null, tint = w.teks3, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
        item { LabelBagian(stringResource(R.string.profil_keahlian), Modifier.padding(start = 24.dp, top = 26.dp, bottom = 10.dp)) }
        item {
            FlowRow(
                Modifier.padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Pembuat.KEAHLIAN.forEach { k ->
                    Text(
                        k,
                        style = Huruf.kecil.copy(fontWeight = FontWeight.Medium),
                        color = w.teks,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(w.permukaan).padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
        }
        item { LabelBagian(stringResource(R.string.profil_pendidikan), Modifier.padding(start = 24.dp, top = 26.dp, bottom = 8.dp)) }
        item {
            Column(Modifier.padding(horizontal = 24.dp)) {
                Text(Pembuat.KAMPUS, style = Huruf.barisTebal, color = w.teks)
                Text(stringResource(R.string.profil_gelar), style = Huruf.kecil, color = w.teks2, modifier = Modifier.padding(top = 2.dp))
                Text(Pembuat.TAHUN_KULIAH, style = Huruf.kecil, color = w.teks3, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

@Composable
private fun TombolKontak(ikon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val w = Lark.warna
    Column(
        modifier
            .heightIn(min = 76.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(w.permukaan)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterVertically),
    ) {
        Icon(ikon, contentDescription = null, tint = w.aksenTeks, modifier = Modifier.size(22.dp))
        Text(label, style = Huruf.kecil.copy(fontWeight = FontWeight.SemiBold, fontSize = 12.sp), color = w.teks, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun buka(context: Context, uri: Uri) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: android.content.ActivityNotFoundException) {
    }
}

/** Titik hijau "terbuka untuk kerja", sama di tema terang dan gelap. */
private val WARNA_TERBUKA = androidx.compose.ui.graphics.Color(0xFF2FBF71)
