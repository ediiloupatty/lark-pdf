package com.larkpdf.app.ui.beranda

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.larkpdf.app.R
import com.larkpdf.app.Wadah
import com.larkpdf.app.data.BerkasPdf
import com.larkpdf.app.data.Entri
import com.larkpdf.app.data.SemuaPdf
import com.larkpdf.app.ui.BarisIkon
import com.larkpdf.app.ui.GarisTipis
import com.larkpdf.app.ui.Jarak
import com.larkpdf.app.ui.SampulHalaman
import com.larkpdf.app.ui.TombolAksen
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import com.larkpdf.app.ui.waktuSingkat
import kotlinx.coroutines.launch

/** Semua PDF di HP, atau isi satu folder bila [jalurFolder] diisi. */
@Composable
fun SemuaPdfLayar(
    wadah: Wadah,
    ruangBawah: PaddingValues,
    judul: String,
    jalurFolder: String?,
    onBuka: (BerkasPdf) -> Unit,
    onKembali: () -> Unit,
) {
    BackHandler(onBack = onKembali)
    val semua by wadah.semuaPdf.daftar.collectAsState()
    MuatUlangSaatKembali(wadah.semuaPdf)
    val daftar = remember(semua, jalurFolder) { semua?.let { s -> if (jalurFolder == null) s else s.filter { it.jalurFolder == jalurFolder } } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = ruangBawah) {
        item { KepalaDaftar(judul, daftar?.size, onKembali) }
        if (daftar == null) {
            item { IzinSemuaFile(wadah.semuaPdf) }
        } else {
            items(daftar, key = { it.uri }) { berkas -> BarisBerkas(wadah, berkas, onBuka) }
        }
    }
}

/** Folder yang berisi PDF, urut dari yang paling banyak. */
@Composable
fun FolderLayar(wadah: Wadah, ruangBawah: PaddingValues, onFolder: (jalur: String, nama: String) -> Unit, onKembali: () -> Unit) {
    BackHandler(onBack = onKembali)
    val semua by wadah.semuaPdf.daftar.collectAsState()
    MuatUlangSaatKembali(wadah.semuaPdf)
    val folder = remember(semua) {
        semua?.groupBy { it.jalurFolder }
            ?.map { (jalur, isi) -> Triple(jalur, isi.first().namaFolder, isi.size) }
            ?.sortedWith(compareByDescending<Triple<String, String, Int>> { it.third }.thenBy { it.second.lowercase() })
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = ruangBawah) {
        item { KepalaDaftar(stringResource(R.string.folder), folder?.size, onKembali) }
        if (folder == null) {
            item { IzinSemuaFile(wadah.semuaPdf) }
        } else {
            items(folder, key = { it.first }) { (jalur, nama, jumlah) ->
                Column(Modifier.padding(horizontal = 24.dp)) {
                    BarisIkon(Ikon.folder, nama, onClick = { onFolder(jalur, nama) }, nilai = jumlah.toString())
                    GarisTipis()
                }
            }
        }
    }
}

/** Izin bisa dinyalakan di setelan sistem lalu kembali ke sini: muat ulang tiap kali layar tampil lagi. */
@Composable
private fun MuatUlangSaatKembali(semuaPdf: SemuaPdf) {
    val lingkup = rememberCoroutineScope()
    LifecycleResumeEffect(semuaPdf) {
        lingkup.launch { semuaPdf.muat() }
        onPauseOrDispose { }
    }
}

@Composable
private fun KepalaDaftar(judul: String, jumlah: Int?, onKembali: () -> Unit) {
    Row(Modifier.statusBarsPadding().padding(start = 8.dp, end = 24.dp, top = 8.dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onKembali) {
            Icon(Ikon.kembali, contentDescription = stringResource(R.string.kembali), tint = Lark.warna.teks, modifier = Modifier.size(22.dp))
        }
        Text(judul, style = Huruf.judulLayar, color = Lark.warna.teks, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (jumlah != null) Text(jumlah.toString(), style = Huruf.nilai, color = Lark.warna.teks2)
    }
}

@Composable
private fun BarisBerkas(wadah: Wadah, berkas: BerkasPdf, onBuka: (BerkasPdf) -> Unit) {
    val context = LocalContext.current
    val entri = remember(berkas) { Entri(berkas.uri, berkas.nama, berkas.namaFolder, berkas.diubah) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 68.dp).clickable { onBuka(berkas) }.padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SampulHalaman(wadah, entri, 38.dp, 50.dp)
        Column(Modifier.weight(1f)) {
            Text(berkas.nama, style = Huruf.barisTebal, color = Lark.warna.teks, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                berkas.namaFolder + " · " + waktuSingkat(context, berkas.diubah),
                style = Huruf.kecil,
                color = Lark.warna.teks2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
    }
}

/** Satu baris ajakan + tombol. Tanpa izin ini app tetap penuh lewat Terbaru dan Buka berkas. */
@Composable
fun IzinSemuaFile(semuaPdf: SemuaPdf) {
    val context = LocalContext.current
    val lingkup = rememberCoroutineScope()
    val minta = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        lingkup.launch { semuaPdf.muat() }
    }
    LaunchedEffect(Unit) { semuaPdf.muat() }
    Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp)) {
        Text(stringResource(R.string.izin_semua_teks), style = Huruf.baris, color = Lark.warna.teks2)
        Jarak(16.dp)
        TombolAksen(stringResource(R.string.izinkan), onClick = { mintaIzinSemuaFile(context, minta::launch) })
    }
}

/** Android 11+: buka setelan "Akses semua file"; Android 9–10: izin baca penyimpanan biasa. */
fun mintaIzinSemuaFile(context: android.content.Context, mintaBaca: (String) -> Unit) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        try {
            context.startActivity(com.larkpdf.app.data.AksesSemuaFile.intentSetelan(context))
        } catch (_: ActivityNotFoundException) {
            runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
        }
    } else {
        mintaBaca(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
}
