package com.larkpdf.app.ui.beranda

import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.larkpdf.app.R
import com.larkpdf.app.Wadah
import com.larkpdf.app.data.Entri
import com.larkpdf.app.ui.BarisIkon
import com.larkpdf.app.ui.GarisTipis
import com.larkpdf.app.ui.Jarak
import com.larkpdf.app.ui.LabelBagian
import com.larkpdf.app.ui.SampulHalaman
import com.larkpdf.app.ui.kapital
import com.larkpdf.app.ui.pembaca.klikKanan
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import com.larkpdf.app.ui.waktuSingkat
import kotlinx.coroutines.launch

@Composable
fun Beranda(
    wadah: Wadah,
    ruangBawah: PaddingValues,
    onBuka: (Entri) -> Unit,
    onBukaBerkas: () -> Unit,
    onBukaTautan: () -> Unit,
    onPindai: () -> Unit,
    onFavorit: () -> Unit,
    onSemua: () -> Unit,
    onFolder: () -> Unit,
) {
    val daftar by wadah.terbaru.daftar.collectAsState()
    val semua by wadah.semuaPdf.daftar.collectAsState()
    val jumlahFolder = remember(semua) { semua?.map { it.jalurFolder }?.distinct()?.size }
    val lanjutkan = daftar.firstOrNull()
    val sisanya = daftar.drop(1)
    val jumlahFavorit = daftar.count { it.favorit }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = ruangBawah) {
        item {
            Row(
                Modifier.statusBarsPadding().padding(start = 24.dp, end = 24.dp, top = 16.dp).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.merek), style = Huruf.merek, color = Lark.warna.teks, modifier = Modifier.weight(1f))
                TombolPindai(onPindai)
            }
        }
        if (lanjutkan != null) {
            item { Lanjutkan(wadah, lanjutkan, onBuka) }
        }
        item {
            Column(Modifier.padding(start = 24.dp, end = 24.dp, top = if (lanjutkan != null) 30.dp else 24.dp)) {
                if (lanjutkan == null) {
                    Text(stringResource(R.string.belum_ada_pdf), style = Huruf.baris, color = Lark.warna.teks2)
                    Jarak(12.dp)
                }
                BarisIkon(Ikon.berkas, stringResource(R.string.semua_pdf), onSemua, nilai = semua?.size?.toString())
                GarisTipis()
                BarisIkon(Ikon.bintang, stringResource(R.string.favorit), onFavorit, nilai = jumlahFavorit.toString(), aktif = jumlahFavorit > 0)
                GarisTipis()
                BarisIkon(Ikon.folder, stringResource(R.string.folder), onFolder, nilai = jumlahFolder?.toString())
                GarisTipis()
                BarisIkon(Ikon.bukaBerkas, stringResource(R.string.buka_berkas), onBukaBerkas)
                GarisTipis()
                BarisIkon(Ikon.tautan, stringResource(R.string.buka_dari_tautan), onBukaTautan)
            }
        }
        if (sisanya.isNotEmpty()) {
            item { LabelBagian(stringResource(R.string.terbaru), Modifier.padding(start = 24.dp, top = 26.dp, bottom = 6.dp)) }
            items(sisanya, key = { it.uri }) { entri ->
                BarisDokumen(wadah, entri, onBuka, Modifier.padding(horizontal = 24.dp))
            }
        }
    }
}

@Composable
private fun TombolPindai(onPindai: () -> Unit) {
    Row(
        Modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Lark.warna.aksen)
            .clickable(onClick = onPindai)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Ikon.pindai, contentDescription = null, tint = Lark.warna.diatasAksen, modifier = Modifier.size(20.dp))
        Text(stringResource(R.string.pindai), style = Huruf.tombol, color = Lark.warna.diatasAksen)
    }
}

@Composable
private fun Lanjutkan(wadah: Wadah, entri: Entri, onBuka: (Entri) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = { onBuka(entri) })
            .padding(start = 24.dp, end = 24.dp, top = 28.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        SampulHalaman(wadah, entri, 112.dp, 152.dp, bayangan = 18.dp)
        Column(Modifier.padding(bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.lanjutkan).kapital(), style = Huruf.label, color = Lark.warna.aksenTeks)
            Text(entri.nama, style = Huruf.judulDokumen, color = Lark.warna.teks, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (entri.jumlahHalaman > 0) {
                Text(stringResource(R.string.halaman_dari, entri.halaman + 1, entri.jumlahHalaman), style = Huruf.kecil, color = Lark.warna.teks2)
                Box(Modifier.padding(top = 4.dp).width(170.dp).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Lark.warna.garis)) {
                    Box(
                        Modifier
                            .fillMaxWidth((entri.halaman + 1f) / entri.jumlahHalaman)
                            .height(3.dp)
                            .background(Lark.warna.kemajuan),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BarisDokumen(wadah: Wadah, entri: Entri, onBuka: (Entri) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lingkup = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 68.dp)
                // Tetikus: klik kanan = menu yang sama dengan tekan lama.
                .klikKanan { menu = true }
                .combinedClickable(onClick = { onBuka(entri) }, onLongClick = { menu = true }),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SampulHalaman(wadah, entri, 38.dp, 50.dp)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(entri.nama, style = Huruf.barisTebal, color = Lark.warna.teks, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (entri.bersandi) {
                        Icon(Ikon.gembok, contentDescription = stringResource(R.string.bersandi), tint = Lark.warna.teks2, modifier = Modifier.size(14.dp))
                    }
                }
                Text(entri.sumber + " · " + waktuSingkat(context, entri.dibuka), style = Huruf.kecil, color = Lark.warna.teks2, modifier = Modifier.padding(top = 3.dp))
            }
            if (entri.favorit) {
                Icon(Ikon.bintangIsi, contentDescription = stringResource(R.string.favorit), tint = Lark.warna.kemajuan, modifier = Modifier.size(18.dp))
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(if (entri.favorit) R.string.hapus_favorit else R.string.tambah_favorit)) },
                onClick = {
                    menu = false
                    lingkup.launch { wadah.terbaru.aturFavorit(entri.uri, !entri.favorit) }
                },
            )
            if (entri.tetap && wadah.pintasan.bisaSematkan()) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.tambah_ke_layar_utama)) },
                    onClick = {
                        menu = false
                        lingkup.launch {
                            if (!wadah.sematkanKeLayarUtama(entri.uri)) Toast.makeText(context, R.string.pintasan_tak_didukung, Toast.LENGTH_SHORT).show()
                        }
                    },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.hapus_dari_terbaru)) },
                onClick = {
                    menu = false
                    lingkup.launch { wadah.hapusDariTerbaru(entri.uri) }
                },
            )
        }
    }
}
