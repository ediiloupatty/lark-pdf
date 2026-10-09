package com.larkpdf.app.ui.setelan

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.larkpdf.app.R
import com.larkpdf.app.ui.LabelBagian
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Teks lisensi pihak ketiga dari assets/lisensi (PDFium, Plus Jakarta Sans, …). */
@Composable
fun Lisensi(ruangBawah: PaddingValues, onKembali: () -> Unit) {
    BackHandler(onBack = onKembali)
    val context = LocalContext.current
    val isi by produceState(emptyList<Pair<String, String>>()) {
        value = withContext(Dispatchers.IO) {
            val aset = context.assets
            (aset.list("lisensi") ?: emptyArray()).sorted().map { nama ->
                nama.removeSuffix(".txt") to aset.open("lisensi/$nama").bufferedReader().use { it.readText() }
            }
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = ruangBawah) {
        item {
            Row(Modifier.statusBarsPadding().padding(start = 8.dp, top = 8.dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onKembali) {
                    Icon(Ikon.kembali, contentDescription = stringResource(R.string.kembali), tint = Lark.warna.teks, modifier = Modifier.size(22.dp))
                }
                Text(stringResource(R.string.lisensi), style = Huruf.judulLembar, color = Lark.warna.teks)
            }
        }
        items(isi, key = { it.first }) { (nama, teks) ->
            LabelBagian(nama, Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp))
            Text(teks, style = Huruf.kecil.copy(fontSize = 11.sp, lineHeight = 15.sp), color = Lark.warna.teks2, modifier = Modifier.padding(horizontal = 24.dp))
        }
    }
}
