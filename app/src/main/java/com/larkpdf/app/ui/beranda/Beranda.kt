package com.larkpdf.app.ui.beranda

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.larkpdf.app.R
import com.larkpdf.app.Wadah
import com.larkpdf.app.data.Entri
import com.larkpdf.app.ui.BarisIkon
import com.larkpdf.app.ui.GarisTipis
import com.larkpdf.app.ui.SampulHalaman
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import java.text.NumberFormat

/**
 * Beranda: kolom cari (ketuk = tab Cari, ikon kanan = pindai), dokumen terakhir untuk dilanjutkan,
 * empat aksi cepat, pintu ke Terbaru/Favorit/Semua PDF di tab File, lalu rak folder.
 */
@Composable
fun Beranda(
    wadah: Wadah,
    ruangBawah: PaddingValues,
    onBuka: (Entri) -> Unit,
    onBukaBerkas: () -> Unit,
    onBukaTautan: () -> Unit,
    onPindai: () -> Unit,
    onCari: () -> Unit,
    onBerkas: (Segmen) -> Unit,
    onFolder: () -> Unit,
    onIsiFolder: (jalur: String) -> Unit,
) {
    val w = Lark.warna
    val daftar by wadah.terbaru.daftar.collectAsState()
    val semua by wadah.semuaPdf.daftar.collectAsState()
    // Favorit dari tab File yang belum pernah dibuka tak dihitung sebagai "dibaca".
    val dibuka = remember(daftar) { daftar.filter { it.dibuka > 0 } }
    val lanjutkan = dibuka.firstOrNull()
    val jumlahFavorit = daftar.count { it.favorit }
    val folder = remember(semua) {
        semua?.groupBy { it.jalurFolder }
            ?.map { (jalur, isi) -> Triple(jalur, isi.first().namaFolder, isi.size) }
            ?.sortedWith(compareByDescending<Triple<String, String, Int>> { it.third }.thenBy { it.second.lowercase() })
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = ruangBawah) {
        item {
            Text(
                stringResource(R.string.merek),
                style = Huruf.merek,
                color = w.teks,
                modifier = Modifier.statusBarsPadding().padding(start = 24.dp, end = 24.dp, top = 16.dp),
            )
        }
        item { KolomCari(onCari, onPindai, Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp)) }
        if (lanjutkan != null) {
            item { Lanjutkan(wadah, lanjutkan, onBuka, Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp)) }
        }
        item {
            Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AksiCepat(Ikon.pindai, stringResource(R.string.pindai), onPindai, utama = true, modifier = Modifier.weight(1f))
                AksiCepat(Ikon.bukaBerkas, stringResource(R.string.buka_berkas), onBukaBerkas, modifier = Modifier.weight(1f))
                AksiCepat(Ikon.tautan, stringResource(R.string.buka_dari_tautan), onBukaTautan, modifier = Modifier.weight(1f))
                AksiCepat(Ikon.folder, stringResource(R.string.folder), onFolder, modifier = Modifier.weight(1f))
            }
        }
        item {
            Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 14.dp)) {
                if (lanjutkan == null && semua?.isEmpty() != false) {
                    Text(stringResource(R.string.belum_ada_pdf), style = Huruf.baris, color = w.teks2, modifier = Modifier.padding(vertical = 8.dp))
                }
                BarisIkon(Ikon.jam, stringResource(R.string.terbaru), { onBerkas(Segmen.TERBARU) }, nilai = dibuka.size.toString(), aktif = dibuka.isNotEmpty(), panah = true)
                GarisTipis()
                BarisIkon(Ikon.bintang, stringResource(R.string.favorit), { onBerkas(Segmen.FAVORIT) }, nilai = jumlahFavorit.toString(), aktif = jumlahFavorit > 0, panah = true)
                GarisTipis()
                BarisIkon(Ikon.berkas, stringResource(R.string.semua_pdf), { onBerkas(Segmen.SEMUA) }, nilai = semua?.size?.toString(), panah = true)
            }
        }
        if (!folder.isNullOrEmpty()) {
            item {
                Row(
                    Modifier
                        .padding(top = 20.dp)
                        .fillMaxWidth()
                        .clickable(onClick = onFolder)
                        .padding(start = 24.dp, end = 24.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.folder), style = Huruf.judulLembar, color = w.teks, modifier = Modifier.weight(1f))
                    Icon(Ikon.lanjut, contentDescription = null, tint = w.teks3, modifier = Modifier.size(16.dp))
                }
            }
            item {
                LazyRow(
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(folder.take(MAKS_RAK_FOLDER), key = { it.first }) { (jalur, nama, jumlah) ->
                        KartuFolder(nama, jumlah, onClick = { onIsiFolder(jalur) })
                    }
                }
            }
        }
    }
}

@Composable
private fun KolomCari(onCari: () -> Unit, onPindai: () -> Unit, modifier: Modifier = Modifier) {
    val w = Lark.warna
    Row(
        modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(w.permukaan)
            .clickable(onClick = onCari)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Ikon.cari, contentDescription = null, tint = w.teks2, modifier = Modifier.size(20.dp))
        Text(stringResource(R.string.cari_petunjuk), style = Huruf.nilai, color = w.teks3, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        IconButton(onClick = onPindai) {
            Icon(Ikon.pindai, contentDescription = stringResource(R.string.pindai), tint = w.aksenTeks, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun Lanjutkan(wadah: Wadah, entri: Entri, onBuka: (Entri) -> Unit, modifier: Modifier = Modifier) {
    val w = Lark.warna
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(w.permukaan)
            .clickable(onClick = { onBuka(entri) })
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SampulHalaman(wadah, entri, 66.dp, 88.dp, bayangan = 6.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                stringResource(R.string.lanjutkan),
                style = Huruf.kecil.copy(fontWeight = FontWeight.Bold, fontSize = 12.sp),
                color = w.aksenTeks,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(w.pilAktif).padding(horizontal = 8.dp, vertical = 2.dp),
            )
            Text(entri.nama, style = Huruf.judulLembar, color = w.teks, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (entri.jumlahHalaman > 0) {
                val pecahan = ((entri.halaman + 1f) / entri.jumlahHalaman).coerceIn(0f, 1f)
                Text(
                    stringResource(R.string.halaman_dari, entri.halaman + 1, entri.jumlahHalaman) + " · " + NumberFormat.getPercentInstance().format(pecahan),
                    style = Huruf.kecil,
                    color = w.teks2,
                )
                Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(w.garis)) {
                    Box(Modifier.fillMaxWidth(pecahan).height(4.dp).clip(RoundedCornerShape(2.dp)).background(w.aksen))
                }
            }
        }
        Box(Modifier.size(40.dp).clip(CircleShape).background(w.aksen), contentAlignment = Alignment.Center) {
            Icon(Ikon.mainkan, contentDescription = null, tint = w.diatasAksen, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun AksiCepat(ikon: ImageVector, judul: String, onClick: () -> Unit, modifier: Modifier = Modifier, utama: Boolean = false) {
    val w = Lark.warna
    val warna = if (utama) w.diatasAksen else w.teks
    Column(
        modifier
            .heightIn(min = 86.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (utama) w.aksen else w.permukaan)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        Icon(ikon, contentDescription = null, tint = if (utama) w.diatasAksen else w.aksenTeks, modifier = Modifier.size(24.dp))
        Text(
            judul,
            style = Huruf.kecil.copy(fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 15.sp),
            color = warna,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun KartuFolder(nama: String, jumlah: Int, onClick: () -> Unit) {
    val w = Lark.warna
    Row(
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(w.permukaan)
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Ikon.folder, contentDescription = null, tint = WARNA_FOLDER, modifier = Modifier.size(28.dp))
        Column {
            Text(nama, style = Huruf.barisTebal.copy(fontSize = 14.sp), color = w.teks, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 120.dp))
            Text(pluralStringResource(R.plurals.jumlah_pdf, jumlah, jumlah), style = Huruf.kecil.copy(fontSize = 12.sp), color = w.teks2)
        }
    }
}

/** Kuning map, sama di tema terang dan gelap. */
private val WARNA_FOLDER = Color(0xFFF5B83D)

private const val MAKS_RAK_FOLDER = 10
