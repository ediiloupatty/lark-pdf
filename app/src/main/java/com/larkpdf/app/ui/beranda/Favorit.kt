package com.larkpdf.app.ui.beranda

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.larkpdf.app.R
import com.larkpdf.app.Wadah
import com.larkpdf.app.data.Entri
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark

@Composable
fun Favorit(wadah: Wadah, ruangBawah: PaddingValues, onBuka: (Entri) -> Unit, onKembali: () -> Unit) {
    BackHandler(onBack = onKembali)
    val daftar by wadah.terbaru.daftar.collectAsState()
    val favorit = daftar.filter { it.favorit }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = ruangBawah) {
        item {
            Row(Modifier.statusBarsPadding().padding(start = 8.dp, top = 8.dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onKembali) {
                    Icon(Ikon.kembali, contentDescription = stringResource(R.string.kembali), tint = Lark.warna.teks, modifier = Modifier.size(22.dp))
                }
                Text(stringResource(R.string.favorit), style = Huruf.judulLayar, color = Lark.warna.teks)
            }
        }
        items(favorit, key = { it.uri }) { entri ->
            BarisDokumen(wadah, entri, onBuka, Modifier.padding(horizontal = 24.dp))
        }
    }
}
