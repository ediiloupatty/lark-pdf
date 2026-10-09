package com.larkpdf.app.ui.alat

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.larkpdf.app.R
import com.larkpdf.app.Wadah
import com.larkpdf.app.data.Entri
import com.larkpdf.app.data.InfoBerkas
import com.larkpdf.app.ui.BarisIkon
import com.larkpdf.app.ui.SampulHalaman
import com.larkpdf.app.ui.TombolAksen
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Satu PDF yang akan digabung. [jumlah] null = tak bisa dibuka (berpassword tanpa sandi diingat, rusak). */
private data class BerkasGabung(val uri: String, val nama: String, val jumlah: Int?)

/** Gabung beberapa PDF: urutkan dengan menyeret pegangan ≡, tambah/hapus, lalu Gabung. */
@Composable
fun Gabung(wadah: Wadah, ruangBawah: PaddingValues, awal: List<String>, onHasil: (Uri) -> Unit, onKembali: () -> Unit) {
    val context = LocalContext.current
    val sumberDaya = LocalResources.current
    val lingkup = rememberCoroutineScope()
    val daftar = remember { mutableStateListOf<BerkasGabung>() }
    var sibuk by remember { mutableStateOf(false) }
    val state = rememberLazyListState()
    var diseret by remember { mutableStateOf<String?>(null) }
    var geser by remember { mutableFloatStateOf(0f) }
    BackHandler(enabled = !sibuk, onBack = onKembali)

    suspend fun tambahkan(uri: List<String>) {
        uri.filter { u -> daftar.none { it.uri == u } }.forEach { u ->
            val info = withContext(Dispatchers.IO) { InfoBerkas.dari(context, Uri.parse(u)) }
            val jumlah = runCatching { wadah.penyusun.buka(u).let { d -> d.jumlahHalaman.also { d.tutup() } } }.getOrNull()
            daftar += BerkasGabung(u, info.nama, jumlah)
        }
    }
    LaunchedEffect(Unit) { tambahkan(awal) }
    val pilih = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { hasil ->
        lingkup.launch { tambahkan(hasil.map { it.toString() }) }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = state, contentPadding = PaddingValues(bottom = ruangBawah.calculateBottomPadding() + 72.dp)) {
            item { KepalaAlat(stringResource(R.string.alat_gabung), onKembali) }
            items(daftar, key = { it.uri }) { b ->
                val seret = diseret == b.uri
                Row(
                    Modifier
                        .zIndex(if (seret) 1f else 0f)
                        .graphicsLayer { translationY = if (seret) geser else 0f }
                        .background(if (seret) Lark.warna.permukaan else Lark.warna.latar)
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .padding(start = 24.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    SampulHalaman(wadah, remember(b.uri) { Entri(b.uri, b.nama, "", 0L) }, 28.dp, 37.dp)
                    Column(Modifier.weight(1f)) {
                        Text(b.nama, style = Huruf.barisTebal, color = Lark.warna.teks, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            b.jumlah?.let { pluralStringResource(R.plurals.jumlah_halaman, it, it) } ?: stringResource(R.string.bersandi_buka_dulu),
                            style = Huruf.kecil,
                            color = if (b.jumlah != null) Lark.warna.teks2 else Lark.warna.merah,
                            maxLines = 2,
                        )
                    }
                    IconButton(onClick = { daftar.remove(b) }) {
                        Icon(Ikon.tutup, contentDescription = stringResource(R.string.hapus), tint = Lark.warna.teks2, modifier = Modifier.size(18.dp))
                    }
                    // Pegangan seret: urutan = urutan halaman di PDF gabungan.
                    Icon(
                        Ikon.seret,
                        contentDescription = null,
                        tint = Lark.warna.teks2,
                        modifier = Modifier
                            .size(48.dp)
                            .pointerInput(b.uri) {
                                detectDragGestures(
                                    onDragStart = {
                                        diseret = b.uri
                                        geser = 0f
                                    },
                                    onDragEnd = { diseret = null },
                                    onDragCancel = { diseret = null },
                                ) { perubahan, d ->
                                    perubahan.consume()
                                    geser += d.y
                                    val i = daftar.indexOfFirst { it.uri == b.uri }
                                    val tinggi = state.layoutInfo.visibleItemsInfo.firstOrNull { it.key == b.uri }?.size?.toFloat() ?: return@detectDragGestures
                                    if (geser > tinggi / 2 && i < daftar.lastIndex) {
                                        daftar.add(i + 1, daftar.removeAt(i))
                                        geser -= tinggi
                                    } else if (geser < -tinggi / 2 && i > 0) {
                                        daftar.add(i - 1, daftar.removeAt(i))
                                        geser += tinggi
                                    }
                                }
                            }
                            .padding(12.dp),
                    )
                }
            }
            item {
                Box(Modifier.padding(horizontal = 24.dp)) {
                    BarisIkon(Ikon.tambah, stringResource(R.string.tambah_pdf), onClick = { pilih.launch(arrayOf("application/pdf")) }, warnaIkon = Lark.warna.aksen)
                }
            }
        }
        val siap = daftar.size >= 2 && daftar.all { it.jumlah != null }
        if (siap) {
            TombolAksen(
                stringResource(R.string.alat_gabung),
                ikon = Ikon.gabung,
                onClick = {
                    lingkup.launch {
                        sibuk = true
                        try {
                            onHasil(wadah.penyusun.gabung(daftar.map { it.uri }, sumberDaya.getString(R.string.nama_gabungan, capWaktu())))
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
