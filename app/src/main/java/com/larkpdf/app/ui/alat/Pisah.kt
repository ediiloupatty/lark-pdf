package com.larkpdf.app.ui.alat

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.larkpdf.app.R
import com.larkpdf.app.Wadah
import com.larkpdf.app.data.InfoBerkas
import com.larkpdf.app.data.Rentang
import com.larkpdf.app.ui.GarisTipis
import com.larkpdf.app.ui.TombolAksen
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Cara pisah. Nilainya disimpan (rememberSaveable), jadi urutan tampil boleh beda dari angkanya.
private const val TIAP = 0
private const val RENTANG = 1
private const val PER_N = 2
private const val PER_BAB = 3

/** Pisah satu PDF: tiap halaman, tiap N halaman, per bab (daftar isi), atau per rentang ketikan. */
@Composable
fun Pisah(wadah: Wadah, ruangBawah: PaddingValues, uri: String, onBuka: (Uri) -> Unit, onKembali: () -> Unit) {
    val context = LocalContext.current
    val sumberDaya = LocalResources.current
    val lingkup = rememberCoroutineScope()
    var nama by remember { mutableStateOf("") }
    var jumlah by remember { mutableStateOf<Int?>(null) }
    var bab by remember { mutableStateOf<List<Pair<IntRange, String>>>(emptyList()) }
    var galat by remember { mutableStateOf<Int?>(null) }
    var mode by rememberSaveable { mutableIntStateOf(TIAP) }
    var teks by rememberSaveable { mutableStateOf("") }
    var teksN by rememberSaveable { mutableStateOf("2") }
    var sibuk by remember { mutableStateOf(false) }
    var hasil by remember { mutableStateOf<List<Pair<String, Uri>>?>(null) }
    BackHandler(enabled = !sibuk, onBack = onKembali)

    LaunchedEffect(uri) {
        nama = withContext(Dispatchers.IO) { InfoBerkas.dari(context, Uri.parse(uri)).nama }
        try {
            val d = wadah.penyusun.buka(uri)
            try {
                bab = Rentang.perBab(d.daftarIsi(), d.jumlahHalaman)
                if (bab.isEmpty() && mode == PER_BAB) mode = TIAP
                jumlah = d.jumlahHalaman
            } finally {
                withContext(NonCancellable) { d.tutup() }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            galat = pesanGalat(e)
        }
    }
    val total = jumlah ?: 0
    // Lebih dari separuh dokumen per PDF tetap boleh; sebanyak seluruh dokumen = tak ada yang dipisah.
    val n = teksN.trim().toIntOrNull()?.takeIf { it in 1 until total }
    val rentang = when (mode) {
        TIAP -> List(total) { it..it }
        PER_N -> n?.let { Rentang.perN(total, it) }
        PER_BAB -> bab.map { it.first }.ifEmpty { null }
        else -> Rentang.urai(teks, total)
    }
    fun namaHasil(i: Int, r: IntRange): String {
        val judul = if (mode == PER_BAB) bab.getOrNull(i)?.second.orEmpty().take(80) else ""
        return if (judul.isNotEmpty()) "$nama - $judul" else sumberDaya.getString(R.string.nama_hlm, nama, Rentang.teks(r))
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(bottom = ruangBawah.calculateBottomPadding() + 72.dp)) {
            item { KepalaAlat(stringResource(R.string.alat_pisah), onKembali) }
            item {
                val ket = galat?.let { stringResource(it) } ?: jumlah?.let { pluralStringResource(R.plurals.jumlah_halaman, it, it) }
                BarisBerkas(wadah, uri, nama, ket, galat = galat != null)
            }
            val selesai = hasil
            if (selesai == null) {
                if (jumlah != null) {
                    item {
                        Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                            PilihanMode(stringResource(R.string.pisah_tiap), mode == TIAP) { mode = TIAP }
                            PilihanMode(stringResource(R.string.pisah_per_n), mode == PER_N) { mode = PER_N }
                            if (mode == PER_N) {
                                val salah = teksN.isNotBlank() && rentang == null
                                OutlinedTextField(
                                    value = teksN,
                                    onValueChange = { v -> teksN = v.filter(Char::isDigit).take(6) },
                                    label = { Text(stringResource(R.string.halaman_per_pdf)) },
                                    singleLine = true,
                                    isError = salah,
                                    supportingText = {
                                        when {
                                            salah -> Text(stringResource(R.string.rentang_salah))
                                            rentang != null -> Text(pluralStringResource(R.plurals.jumlah_pdf, rentang.size, rentang.size))
                                        }
                                    },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Lark.warna.aksen, focusedLabelColor = Lark.warna.aksenTeks, cursorColor = Lark.warna.aksen),
                                    modifier = Modifier.fillMaxWidth().padding(start = 48.dp, top = 4.dp),
                                )
                            }
                            // Hanya bila daftar isinya punya dua bab atau lebih.
                            if (bab.isNotEmpty()) {
                                PilihanMode(stringResource(R.string.pisah_per_bab), mode == PER_BAB) { mode = PER_BAB }
                                if (mode == PER_BAB) {
                                    bab.forEach { (r, judul) ->
                                        Row(
                                            Modifier.fillMaxWidth().padding(start = 48.dp).heightIn(min = 32.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            Text(judul, style = Huruf.baris, color = Lark.warna.teks, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                            Text(Rentang.teks(r), style = Huruf.kecil, color = Lark.warna.teks2)
                                        }
                                    }
                                }
                            }
                            PilihanMode(stringResource(R.string.pisah_rentang), mode == RENTANG) { mode = RENTANG }
                            if (mode == RENTANG) {
                                OutlinedTextField(
                                    value = teks,
                                    onValueChange = { teks = it },
                                    placeholder = { Text(stringResource(R.string.rentang_petunjuk)) },
                                    singleLine = true,
                                    isError = teks.isNotBlank() && rentang == null,
                                    supportingText = if (teks.isNotBlank() && rentang == null) ({ Text(stringResource(R.string.rentang_salah)) }) else null,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Lark.warna.aksen, cursorColor = Lark.warna.aksen),
                                    modifier = Modifier.fillMaxWidth().padding(start = 48.dp, top = 4.dp),
                                )
                            }
                        }
                    }
                }
            } else {
                item {
                    Text(
                        pluralStringResource(R.plurals.pdf_disimpan, selesai.size, selesai.size),
                        style = Huruf.kecil,
                        color = Lark.warna.teks2,
                        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 4.dp),
                    )
                    Box(Modifier.padding(horizontal = 24.dp)) { GarisTipis() }
                }
                items(selesai, key = { it.second.toString() }) { (n, u) ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { onBuka(u) }.padding(horizontal = 24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Icon(Ikon.berkas, contentDescription = null, tint = Lark.warna.teks2, modifier = Modifier.size(20.dp))
                        Text(n, style = Huruf.baris, color = Lark.warna.teks, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        if (hasil == null && !rentang.isNullOrEmpty()) {
            TombolAksen(
                stringResource(R.string.alat_pisah),
                ikon = Ikon.pisah,
                onClick = {
                    lingkup.launch {
                        sibuk = true
                        try {
                            val namaSemua = rentang.mapIndexed(::namaHasil)
                            hasil = namaSemua.zip(wadah.penyusun.pisah(uri, rentang, namaSemua))
                            wadah.semuaPdf.muat()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Toast.makeText(context, pesanGalat(e), Toast.LENGTH_LONG).show()
                        } finally {
                            sibuk = false
                        }
                    }
                },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = ruangBawah.calculateBottomPadding() + 8.dp),
            )
        }
        if (sibuk) LapisanSibuk()
    }
}
