package com.larkpdf.app.ui.cari

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.larkpdf.app.R
import com.larkpdf.app.Wadah
import com.larkpdf.app.data.Entri
import com.larkpdf.app.ui.beranda.BarisDokumen
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark

/**
 * Tahap ini mencari nama di semua PDF yang pernah dibuka. Cari ISI semua PDF
 * (potongan teks + halaman, seperti mockup) menyusul bersama indeks teks.
 */
@Composable
fun Cari(wadah: Wadah, ruangBawah: PaddingValues, onBuka: (Entri) -> Unit) {
    var kueri by rememberSaveable { mutableStateOf("") }
    val daftar by wadah.terbaru.daftar.collectAsState()
    val hasil = if (kueri.isBlank()) emptyList() else daftar.filter { it.nama.contains(kueri.trim(), ignoreCase = true) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = ruangBawah) {
        item {
            Column(Modifier.statusBarsPadding().padding(start = 24.dp, end = 24.dp, top = 16.dp)) {
                Text(stringResource(R.string.nav_cari), style = Huruf.judulLayar, color = Lark.warna.teks)
                Row(Modifier.padding(top = 16.dp).fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Ikon.cari, contentDescription = null, tint = Lark.warna.teks2, modifier = Modifier.size(20.dp))
                    BasicTextField(
                        value = kueri,
                        onValueChange = { kueri = it },
                        singleLine = true,
                        textStyle = Huruf.baris.copy(color = Lark.warna.teks),
                        cursorBrush = SolidColor(Lark.warna.aksen),
                        modifier = Modifier.weight(1f),
                        decorationBox = { isi ->
                            if (kueri.isEmpty()) Text(stringResource(R.string.cari_petunjuk), style = Huruf.baris, color = Lark.warna.teks3)
                            isi()
                        },
                    )
                    if (kueri.isNotEmpty()) {
                        IconButton(onClick = { kueri = "" }, modifier = Modifier.size(32.dp)) {
                            Icon(Ikon.tutup, contentDescription = stringResource(R.string.hapus), tint = Lark.warna.teks2, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                HorizontalDivider(thickness = 1.5.dp, color = Lark.warna.aksen)
                if (kueri.isNotBlank()) {
                    Text(pluralStringResource(R.plurals.jumlah_hasil, hasil.size, hasil.size), style = Huruf.kecil, color = Lark.warna.teks2, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                }
            }
        }
        items(hasil, key = { it.uri }) { entri ->
            BarisDokumen(wadah, entri, onBuka, Modifier.padding(horizontal = 24.dp))
        }
    }
}
