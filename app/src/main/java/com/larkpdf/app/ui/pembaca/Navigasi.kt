package com.larkpdf.app.ui.pembaca

import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.larkpdf.app.R
import com.larkpdf.app.data.Penanda
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import com.larkpdf.engine.ButirIsi
import com.larkpdf.engine.InfoDokumen
import java.util.Date
import kotlin.math.roundToInt

private val bentukLembar = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

/** Daftar isi dan penanda dalam satu lembar; tab dibuka di yang berisi. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LembarNavigasi(
    isi: List<ButirIsi>,
    penanda: List<Penanda>,
    halamanKini: Int,
    onPilih: (halaman: Int, fy: Float) -> Unit,
    onHapusPenanda: (Int) -> Unit,
    onTutup: () -> Unit,
) {
    var tabPenanda by remember { mutableStateOf(isi.isEmpty() && penanda.isNotEmpty()) }
    ModalBottomSheet(onDismissRequest = onTutup, containerColor = Lark.warna.permukaan, shape = bentukLembar) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                Tab(stringResource(R.string.daftar_isi), !tabPenanda) { tabPenanda = false }
                Tab(stringResource(R.string.penanda), tabPenanda) { tabPenanda = true }
            }
            if (!tabPenanda) DaftarIsi(isi, halamanKini, onPilih) else DaftarPenanda(penanda, onPilih, onHapusPenanda)
        }
    }
}

@Composable
private fun Tab(judul: String, aktif: Boolean, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(judul, style = Huruf.judulLembar, color = if (aktif) Lark.warna.teks else Lark.warna.teks3)
        Box(
            Modifier
                .padding(top = 6.dp)
                .width(24.dp)
                .height(2.dp)
                .background(if (aktif) Lark.warna.aksen else Lark.warna.permukaan),
        )
    }
}

@Composable
private fun DaftarIsi(isi: List<ButirIsi>, halamanKini: Int, onPilih: (Int, Float) -> Unit) {
    if (isi.isEmpty()) {
        Kosong(stringResource(R.string.tanpa_daftar_isi))
        return
    }
    // Bagian yang sedang dibaca = butir terakhir yang halamannya sudah dilewati.
    val kini = remember(isi, halamanKini) { isi.indexOfLast { it.halaman in 0..halamanKini } }
    val daftar = rememberLazyListState(initialFirstVisibleItemIndex = (kini - 2).coerceAtLeast(0))
    LazyColumn(state = daftar, modifier = Modifier.heightIn(max = 520.dp)) {
        itemsIndexed(isi) { i, b ->
            val bisa = b.halaman >= 0
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(enabled = bisa) { onPilih(b.halaman, b.fy) }
                    .padding(start = (16 * b.tingkat.coerceAtMost(4)).dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    b.judul,
                    style = if (b.tingkat == 0) Huruf.barisTebal else Huruf.baris,
                    color = if (i == kini) Lark.warna.aksenTeks else Lark.warna.teks,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (bisa) Text("${b.halaman + 1}", style = Huruf.nilai, color = Lark.warna.teks2)
            }
        }
    }
}

@Composable
private fun DaftarPenanda(penanda: List<Penanda>, onPilih: (Int, Float) -> Unit, onHapus: (Int) -> Unit) {
    if (penanda.isEmpty()) {
        Kosong(stringResource(R.string.tanpa_penanda))
        return
    }
    LazyColumn(Modifier.heightIn(max = 520.dp)) {
        itemsIndexed(penanda, key = { _, p -> p.halaman }) { _, p ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { onPilih(p.halaman, -1f) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Icon(Ikon.penandaIsi, contentDescription = null, tint = Lark.warna.aksen, modifier = Modifier.size(20.dp))
                Text(p.nama, style = Huruf.baris, color = Lark.warna.teks, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text("${p.halaman + 1}", style = Huruf.nilai, color = Lark.warna.teks2)
                IconButton(onClick = { onHapus(p.halaman) }) {
                    Icon(Ikon.tutup, contentDescription = stringResource(R.string.hapus_penanda), tint = Lark.warna.teks3, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun Kosong(teks: String) {
    Text(teks, style = Huruf.baris, color = Lark.warna.teks3, modifier = Modifier.padding(vertical = 32.dp))
}

/** Ketik nomor halaman lalu lompat. */
@Composable
fun DialogLompat(jumlah: Int, onLompat: (Int) -> Unit, onBatal: () -> Unit) {
    var teks by remember { mutableStateOf("") }
    val nomor = teks.toIntOrNull()?.takeIf { it in 1..jumlah }
    val fokus = remember { FocusRequester() }
    LaunchedEffect(Unit) { fokus.requestFocus() }
    AlertDialog(
        onDismissRequest = onBatal,
        containerColor = Lark.warna.permukaan,
        title = { Text(stringResource(R.string.ke_halaman), style = Huruf.judulLembar, color = Lark.warna.teks) },
        text = {
            OutlinedTextField(
                value = teks,
                onValueChange = { baru -> teks = baru.filter(Char::isDigit).take(6) },
                label = { Text(stringResource(R.string.nomor_halaman, jumlah)) },
                singleLine = true,
                isError = teks.isNotEmpty() && nomor == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { nomor?.let { onLompat(it - 1) } }),
                modifier = Modifier.focusRequester(fokus),
            )
        },
        confirmButton = {
            TextButton(onClick = { nomor?.let { onLompat(it - 1) } }, enabled = nomor != null) {
                Text(stringResource(R.string.buka), color = Lark.warna.aksenTeks)
            }
        },
        dismissButton = { TextButton(onClick = onBatal) { Text(stringResource(R.string.batal), color = Lark.warna.teks2) } },
    )
}

/** Beri nama penanda; nama bawaan = "Halaman n" atau judul bagian di halaman itu. */
@Composable
fun DialogPenanda(namaAwal: String, onSimpan: (String) -> Unit, onBatal: () -> Unit) {
    var nama by remember { mutableStateOf(namaAwal) }
    AlertDialog(
        onDismissRequest = onBatal,
        containerColor = Lark.warna.permukaan,
        title = { Text(stringResource(R.string.tandai_halaman), style = Huruf.judulLembar, color = Lark.warna.teks) },
        text = {
            OutlinedTextField(
                value = nama,
                onValueChange = { nama = it.take(120) },
                label = { Text(stringResource(R.string.nama_penanda)) },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(onClick = { onSimpan(nama.trim().ifEmpty { namaAwal }) }) {
                Text(stringResource(R.string.simpan), color = Lark.warna.aksenTeks)
            }
        },
        dismissButton = { TextButton(onClick = onBatal) { Text(stringResource(R.string.batal), color = Lark.warna.teks2) } },
    )
}

/** Tautan luar tak pernah dibuka diam-diam: alamat lengkap ditampilkan dulu. */
@Composable
fun DialogTautan(alamat: String, onBuka: () -> Unit, onBatal: () -> Unit) {
    AlertDialog(
        onDismissRequest = onBatal,
        containerColor = Lark.warna.permukaan,
        title = { Text(stringResource(R.string.buka_tautan), style = Huruf.judulLembar, color = Lark.warna.teks) },
        text = { Text(alamat, style = Huruf.kecil, color = Lark.warna.teks2, maxLines = 8, overflow = TextOverflow.Ellipsis) },
        confirmButton = { TextButton(onClick = onBuka) { Text(stringResource(R.string.buka), color = Lark.warna.aksenTeks) } },
        dismissButton = { TextButton(onClick = onBatal) { Text(stringResource(R.string.batal), color = Lark.warna.teks2) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LembarInfo(st: PembacaState, jumlah: Int, ukuranPertama: Pair<Float, Float>?, onTutup: () -> Unit) {
    val context = LocalContext.current
    val info by produceState<InfoDokumen?>(null) { value = st.info() }
    val format = remember { DateFormat.getMediumDateFormat(context) }
    val jam = remember { DateFormat.getTimeFormat(context) }
    fun waktu(ms: Long?) = ms?.let { "${format.format(Date(it))} ${jam.format(Date(it))}" }

    val baris = buildList {
        add(R.string.info_judul to info?.judul)
        add(R.string.info_penulis to info?.penulis)
        add(R.string.info_subjek to info?.subjek)
        add(R.string.info_kata_kunci to info?.kataKunci)
        add(R.string.info_dibuat to waktu(info?.dibuat))
        add(R.string.info_diubah to waktu(info?.diubah))
        add(R.string.info_pembuat to info?.pembuat)
        add(R.string.info_produser to info?.produser)
        add(R.string.info_versi to info?.versi)
        add(R.string.info_ukuran to st.ukuranBita?.let { Formatter.formatShortFileSize(context, it) })
        add(R.string.info_ukuran_halaman to ukuranPertama?.let { (l, t) -> "${mm(l)} × ${mm(t)} mm" })
    }.filter { !it.second.isNullOrBlank() }

    ModalBottomSheet(onDismissRequest = onTutup, containerColor = Lark.warna.permukaan, shape = bentukLembar) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp).verticalScroll(rememberScrollState())) {
            Text(st.nama, style = Huruf.judulLembar, color = Lark.warna.teks, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(
                pluralStringResource(R.plurals.jumlah_halaman, jumlah, jumlah),
                style = Huruf.kecil,
                color = Lark.warna.teks2,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )
            baris.forEach { (label, nilai) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(stringResource(label), style = Huruf.kecil, color = Lark.warna.teks3, modifier = Modifier.width(112.dp))
                    Text(nilai.orEmpty(), style = Huruf.kecil, color = Lark.warna.teks, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

private fun mm(pt: Float) = (pt * 25.4f / 72f).roundToInt()
