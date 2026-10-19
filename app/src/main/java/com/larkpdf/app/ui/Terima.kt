package com.larkpdf.app.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.larkpdf.app.R
import com.larkpdf.app.data.Pengunduh
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark

/** Satu PDF dari Bagikan banyak berkas: [uri] = salinan (atau aslinya bila tak tersalin). */
data class Diterima(val uri: Uri, val nama: String, val sumber: String)

/** PDF dari tautan sedang diunduh, atau gagal. */
sealed interface KeadaanUnduh {
    val alamat: Uri

    data class Berjalan(override val alamat: Uri, val diterima: Long = 0, val total: Long? = null) : KeadaanUnduh

    data class Gagal(override val alamat: Uri, val galat: Pengunduh.Galat, val kode: Int) : KeadaanUnduh
}

/** Lapisan unduhan: nama situs, kemajuan, Batal; bila gagal, sebabnya dan jalan keluarnya. */
@Composable
fun LapisanUnduh(keadaan: KeadaanUnduh, onBatal: () -> Unit, onCobaLagi: () -> Unit, onBrowser: () -> Unit) {
    val context = LocalContext.current
    Box(
        Modifier
            .fillMaxSize()
            .background(Lark.warna.latar.copy(alpha = 0.94f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(Ikon.unduh, contentDescription = null, tint = Lark.warna.aksen, modifier = Modifier.size(36.dp))
            Text(
                keadaan.alamat.host.orEmpty().removePrefix("www."),
                style = Huruf.judulLembar,
                color = Lark.warna.teks,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            when (keadaan) {
                is KeadaanUnduh.Berjalan -> {
                    val total = keadaan.total
                    if (total != null && total > 0) {
                        LinearProgressIndicator(
                            progress = { (keadaan.diterima.toFloat() / total).coerceIn(0f, 1f) },
                            color = Lark.warna.aksen,
                            trackColor = Lark.warna.garis,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        LinearProgressIndicator(color = Lark.warna.aksen, trackColor = Lark.warna.garis, modifier = Modifier.fillMaxWidth())
                    }
                    val ukuran = Formatter.formatShortFileSize(context, keadaan.diterima) +
                        (if (total != null) " / " + Formatter.formatShortFileSize(context, total) else "")
                    Text(if (keadaan.diterima > 0) ukuran else " ", style = Huruf.kecil, color = Lark.warna.teks2)
                    TextButton(onClick = onBatal) { Text(stringResource(R.string.batal), style = Huruf.tombol, color = Lark.warna.teks2) }
                }
                is KeadaanUnduh.Gagal -> {
                    Text(pesanUnduh(context, keadaan), style = Huruf.baris, color = Lark.warna.teks2, textAlign = TextAlign.Center)
                    when (keadaan.galat) {
                        Pengunduh.Galat.JARINGAN -> TombolAksen(stringResource(R.string.coba_lagi), onClick = onCobaLagi)
                        Pengunduh.Galat.TAK_AMAN, Pengunduh.Galat.BUKAN_PDF, Pengunduh.Galat.SERVER ->
                            TombolAksen(stringResource(R.string.buka_di_browser), onClick = onBrowser)
                        else -> Unit
                    }
                    TextButton(onClick = onBatal) { Text(stringResource(R.string.selesai), style = Huruf.tombol, color = Lark.warna.teks2) }
                }
            }
        }
    }
}

private fun pesanUnduh(context: Context, g: KeadaanUnduh.Gagal): String = when (g.galat) {
    Pengunduh.Galat.TAK_AMAN -> context.getString(R.string.unduh_tak_aman)
    Pengunduh.Galat.BUKAN_PDF -> context.getString(R.string.unduh_bukan_pdf)
    Pengunduh.Galat.TERLALU_BESAR -> context.getString(R.string.unduh_terlalu_besar)
    Pengunduh.Galat.JARINGAN -> context.getString(R.string.unduh_jaringan)
    Pengunduh.Galat.SERVER -> context.getString(R.string.unduh_server, g.kode)
    Pengunduh.Galat.PENUH -> context.getString(R.string.unduh_penuh)
}

/** Selagi PDF dari app lain disalin (hanya tampil bila lebih dari sekejap). */
@Composable
fun LapisanSalin() {
    Box(
        Modifier
            .fillMaxSize()
            .background(Lark.warna.latar.copy(alpha = 0.82f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(color = Lark.warna.aksen)
    }
}

/** Beberapa PDF dari Bagikan: ketuk satu untuk dibuka, atau gabungkan semuanya. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LembarDiterima(daftar: List<Diterima>, onBuka: (Diterima) -> Unit, onGabung: () -> Unit, onTutup: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onTutup, containerColor = Lark.warna.permukaan, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
        Text(
            pluralStringResource(R.plurals.jumlah_dokumen, daftar.size, daftar.size),
            style = Huruf.judulLembar,
            color = Lark.warna.teks,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
        )
        LazyColumn(Modifier.weight(1f, fill = false), contentPadding = PaddingValues(horizontal = 24.dp)) {
            itemsIndexed(daftar, key = { i, d -> "$i:${d.uri}" }) { i, d ->
                if (i > 0) GarisTipis()
                BarisIkon(Ikon.berkas, d.nama, onClick = { onBuka(d) }, nilai = d.sumber)
            }
        }
        Box(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 24.dp), contentAlignment = Alignment.CenterEnd) {
            TombolAksen(stringResource(R.string.alat_gabung), onClick = onGabung, ikon = Ikon.gabung)
        }
    }
}

/** Tempel atau ketik tautan PDF. */
@Composable
fun DialogTautan(onBuka: (Uri) -> Unit, onBatal: () -> Unit) {
    var teks by rememberSaveable { mutableStateOf("") }
    val alamat = Pengunduh.rapikanAlamat(teks)
    val fokus = remember { FocusRequester() }
    LaunchedEffect(Unit) { fokus.requestFocus() }
    AlertDialog(
        onDismissRequest = onBatal,
        containerColor = Lark.warna.permukaan,
        title = { Text(stringResource(R.string.buka_dari_tautan), style = Huruf.judulLembar, color = Lark.warna.teks) },
        text = {
            OutlinedTextField(
                value = teks,
                onValueChange = { teks = it.take(4096) },
                singleLine = true,
                placeholder = { Text("https://", color = Lark.warna.teks3) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { alamat?.let { onBuka(Uri.parse(it)) } }),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Lark.warna.aksen, cursorColor = Lark.warna.aksen),
                modifier = Modifier.fillMaxWidth().focusRequester(fokus),
            )
        },
        confirmButton = {
            TextButton(onClick = { alamat?.let { onBuka(Uri.parse(it)) } }, enabled = alamat != null) {
                Text(stringResource(R.string.buka), color = if (alamat != null) Lark.warna.aksenTeks else Lark.warna.teks3)
            }
        },
        dismissButton = {
            TextButton(onClick = onBatal) { Text(stringResource(R.string.batal), color = Lark.warna.teks2) }
        },
    )
}

/** Tautan dibuka di browser bawaan (bukan Lark lagi); tanpa browser bawaan = pemilih sistem. */
fun bukaDiBrowser(context: Context, alamat: Uri) {
    val lihat = Intent(Intent.ACTION_VIEW, alamat).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(Intent(lihat).apply { selector = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_BROWSER) })
    } catch (_: ActivityNotFoundException) {
        runCatching { context.startActivity(Intent.createChooser(lihat, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
