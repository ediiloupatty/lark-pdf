package com.larkpdf.app.ui.alat

import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import android.util.LruCache
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toOffset
import androidx.compose.ui.zIndex
import com.larkpdf.app.R
import com.larkpdf.app.Wadah
import com.larkpdf.app.data.InfoBerkas
import com.larkpdf.app.ui.TombolAksen
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import com.larkpdf.engine.Dokumen
import com.larkpdf.engine.HalamanSusun
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Halaman di susunan baru: halaman ke-[asal] dokumen asli, diputar [putar] × 90°. [asal] juga kunci uniknya. */
private data class HalamanAtur(val asal: Int, val putar: Int = 0)

/**
 * Atur halaman satu PDF: ketuk = pilih, tekan lama lalu seret = pindahkan.
 * Halaman terpilih bisa diputar, dihapus, atau diekstrak jadi PDF sendiri.
 * Simpan = PDF baru; berkas asli tak diubah.
 */
@Composable
fun AturHalaman(wadah: Wadah, ruangBawah: PaddingValues, uri: String, onHasil: (Uri) -> Unit, onKembali: () -> Unit) {
    val context = LocalContext.current
    val sumberDaya = LocalResources.current
    val lingkup = rememberCoroutineScope()
    var dok by remember { mutableStateOf<Dokumen?>(null) }
    var rasio by remember { mutableStateOf<List<Float>>(emptyList()) }
    var nama by remember { mutableStateOf("") }
    var galat by remember { mutableStateOf<Int?>(null) }
    val halaman = remember { mutableStateListOf<HalamanAtur>() }
    val dipilih = remember { mutableStateListOf<Int>() }
    var sibuk by remember { mutableStateOf(false) }
    var tanyaBuang by remember { mutableStateOf(false) }
    val cache = remember { object : LruCache<Int, Bitmap>(24 * 1024 * 1024) { override fun sizeOf(key: Int, value: Bitmap) = value.byteCount } }

    DisposableEffect(uri) {
        val kerja = lingkup.launch {
            nama = withContext(Dispatchers.IO) { InfoBerkas.dari(context, Uri.parse(uri)).nama }
            try {
                val d = wadah.penyusun.buka(uri)
                rasio = d.ukuranSemua().map { (l, t) -> (l / t).coerceIn(0.2f, 5f) }
                halaman.addAll(List(d.jumlahHalaman) { HalamanAtur(it) })
                dok = d
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                galat = pesanGalat(e)
            }
        }
        onDispose {
            kerja.cancel()
            cache.evictAll()
            dok?.let { d -> wadah.lingkup.launch { d.tutup() } }
        }
    }

    val berubah = halaman.size != rasio.size || halaman.withIndex().any { (i, h) -> h.asal != i || h.putar % 4 != 0 }
    BackHandler(enabled = !sibuk) {
        when {
            dipilih.isNotEmpty() -> dipilih.clear()
            berubah -> tanyaBuang = true
            else -> onKembali()
        }
    }

    fun buatPdf(isi: List<HalamanAtur>, namaBaru: String) {
        val d = dok ?: return
        lingkup.launch {
            sibuk = true
            try {
                onHasil(wadah.penyusun.simpan(listOf(d), isi.map { HalamanSusun(0, it.asal, it.putar) }, namaBaru))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, pesanGalat(e), Toast.LENGTH_LONG).show()
            } finally {
                sibuk = false
            }
        }
    }

    // Seret untuk memindahkan halaman: [geser] = jarak dari slotnya sekarang.
    val grid = rememberLazyGridState()
    var diseret by remember { mutableStateOf<Int?>(null) }
    var geser by remember { mutableStateOf(Offset.Zero) }
    var jari by remember { mutableStateOf<Offset?>(null) }

    fun pindahBilaPerlu() {
        val kunci = diseret ?: return
        val info = grid.layoutInfo.visibleItemsInfo
        val saya = info.firstOrNull { it.key == kunci } ?: return
        val pusat = saya.offset.toOffset() + geser + Offset(saya.size.width / 2f, saya.size.height / 2f)
        val sasaran = info.firstOrNull {
            it.key is Int && it.key != kunci &&
                pusat.x >= it.offset.x && pusat.x < it.offset.x + it.size.width &&
                pusat.y >= it.offset.y && pusat.y < it.offset.y + it.size.height
        } ?: return
        val dari = halaman.indexOfFirst { it.asal == kunci }
        val ke = halaman.indexOfFirst { it.asal == sasaran.key }
        if (dari < 0 || ke < 0) return
        halaman.add(ke, halaman.removeAt(dari))
        geser += (saya.offset - sasaran.offset).toOffset()
    }

    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(100.dp),
            state = grid,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = ruangBawah.calculateBottomPadding() + 96.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "kepala", span = { GridItemSpan(maxLineSpan) }) {
                KepalaAlat(stringResource(R.string.alat_atur_halaman), onKembali = { if (berubah) tanyaBuang = true else onKembali() }, sub = galat?.let { stringResource(it) } ?: nama) {
                    if (dok != null) {
                        TextButton(onClick = { buatPdf(halaman.toList(), sumberDaya.getString(R.string.nama_diatur, nama)) }, enabled = halaman.isNotEmpty()) {
                            Text(stringResource(R.string.simpan), style = Huruf.tombol, color = Lark.warna.aksenTeks)
                        }
                    }
                }
            }
            val d = dok
            if (d != null) {
                items(halaman, key = { it.asal }) { h ->
                    val nomor = halaman.indexOf(h) + 1
                    val seret = diseret == h.asal
                    SelHalaman(
                        dok = d,
                        cache = cache,
                        h = h,
                        nomor = nomor,
                        rasio = rasio.getOrElse(h.asal) { 0.75f },
                        terpilih = h.asal in dipilih,
                        modifier = Modifier
                            .zIndex(if (seret) 1f else 0f)
                            .graphicsLayer {
                                if (seret) {
                                    translationX = geser.x
                                    translationY = geser.y
                                    scaleX = 1.06f
                                    scaleY = 1.06f
                                }
                            }
                            .clickable { if (h.asal in dipilih) dipilih.remove(h.asal) else dipilih += h.asal }
                            .pointerInput(h.asal) {
                                val tepi = 72.dp.toPx()
                                val laju = 14.dp.toPx()
                                var gulir: Job? = null
                                fun selesai() {
                                    diseret = null
                                    geser = Offset.Zero
                                    jari = null
                                    gulir?.cancel()
                                }
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { titik ->
                                        diseret = h.asal
                                        geser = Offset.Zero
                                        gulir = lingkup.launch {
                                            // Jari di tepi atas/bawah: kisi bergulir sendiri, halaman ikut terbawa.
                                            while (true) {
                                                withFrameNanos { }
                                                val j = jari ?: continue
                                                val tinggi = grid.layoutInfo.viewportSize.height
                                                val dy = when {
                                                    j.y < tepi -> -laju
                                                    j.y > tinggi - tepi -> laju
                                                    else -> 0f
                                                }
                                                if (dy != 0f) {
                                                    val tergulir = grid.scrollBy(dy)
                                                    geser += Offset(0f, tergulir)
                                                    pindahBilaPerlu()
                                                }
                                            }
                                        }
                                        grid.layoutInfo.visibleItemsInfo.firstOrNull { it.key == h.asal }?.let { jari = it.offset.toOffset() + titik }
                                    },
                                    onDragEnd = { selesai() },
                                    onDragCancel = { selesai() },
                                ) { perubahan, d ->
                                    perubahan.consume()
                                    geser += d
                                    grid.layoutInfo.visibleItemsInfo.firstOrNull { it.key == h.asal }?.let {
                                        jari = it.offset.toOffset() + geser + perubahan.position
                                    }
                                    pindahBilaPerlu()
                                }
                            },
                    )
                }
            }
        }

        if (dipilih.isNotEmpty()) {
            BilahPilihanHalaman(
                jumlah = dipilih.size,
                bolehHapus = dipilih.size < halaman.size,
                onPutar = {
                    for (i in halaman.indices) {
                        val h = halaman[i]
                        if (h.asal in dipilih) halaman[i] = h.copy(putar = (h.putar + 1) % 4)
                    }
                },
                onHapus = {
                    halaman.removeAll { it.asal in dipilih }
                    dipilih.clear()
                },
                onEkstrak = {
                    val isi = halaman.filter { it.asal in dipilih }
                    buatPdf(isi, sumberDaya.getString(R.string.nama_hlm, nama, ringkasNomor(isi.map { it.asal + 1 })))
                },
                onBatal = { dipilih.clear() },
                modifier = Modifier.align(Alignment.BottomCenter).padding(start = 16.dp, end = 16.dp, bottom = ruangBawah.calculateBottomPadding() + 8.dp),
            )
        } else if (dok != null && berubah) {
            TombolAksen(
                stringResource(R.string.simpan),
                onClick = { buatPdf(halaman.toList(), sumberDaya.getString(R.string.nama_diatur, nama)) },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = ruangBawah.calculateBottomPadding() + 8.dp),
            )
        }
        if (sibuk) LapisanSibuk()
    }

    if (tanyaBuang) {
        AlertDialog(
            onDismissRequest = { tanyaBuang = false },
            containerColor = Lark.warna.permukaan,
            title = { Text(stringResource(R.string.buang_perubahan), style = Huruf.judulLembar, color = Lark.warna.teks) },
            confirmButton = {
                TextButton(onClick = {
                    tanyaBuang = false
                    onKembali()
                }) { Text(stringResource(R.string.buang), color = Lark.warna.merah) }
            },
            dismissButton = {
                TextButton(onClick = { tanyaBuang = false }) { Text(stringResource(R.string.batal), color = Lark.warna.teks2) }
            },
        )
    }
}

@Composable
private fun SelHalaman(dok: Dokumen, cache: LruCache<Int, Bitmap>, h: HalamanAtur, nomor: Int, rasio: Float, terpilih: Boolean, modifier: Modifier) {
    val gambar by produceState<ImageBitmap?>(null, h.asal, h.putar) {
        val dasar = cache.get(h.asal) ?: runCatching { dok.render(h.asal, LEBAR_MINI) }.getOrNull()?.also { cache.put(h.asal, it) }
        value = dasar?.let { b ->
            if (h.putar % 4 == 0) {
                b.asImageBitmap()
            } else {
                withContext(Dispatchers.Default) {
                    Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(90f * h.putar) }, true).asImageBitmap()
                }
            }
        }
    }
    val r = if (h.putar % 2 == 1) 1f / rasio else rasio
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.75f), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .aspectRatio(r, matchHeightConstraintsFirst = r < 0.75f)
                    .shadow(6.dp, RoundedCornerShape(2.dp))
                    .background(Color.White)
                    .then(if (terpilih) Modifier.border(3.dp, Lark.warna.aksen, RoundedCornerShape(2.dp)) else Modifier),
            ) {
                gambar?.let { Image(it, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize()) }
            }
            if (terpilih) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp).clip(CircleShape).background(Lark.warna.aksen),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Ikon.centang, contentDescription = null, tint = Lark.warna.diatasAksen, modifier = Modifier.size(14.dp))
                }
            }
        }
        Text("$nomor", style = Huruf.kecil, color = if (terpilih) Lark.warna.aksenTeks else Lark.warna.teks2, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun BilahPilihanHalaman(
    jumlah: Int,
    bolehHapus: Boolean,
    onPutar: () -> Unit,
    onHapus: () -> Unit,
    onEkstrak: () -> Unit,
    onBatal: () -> Unit,
    modifier: Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .shadow(16.dp, RoundedCornerShape(32.dp))
            .clip(RoundedCornerShape(32.dp))
            .background(Lark.warna.kapsul)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBatal) {
            Icon(Ikon.tutup, contentDescription = stringResource(R.string.batal), tint = Lark.warna.teks2, modifier = Modifier.size(18.dp))
        }
        Text(pluralStringResource(R.plurals.n_dipilih, jumlah, jumlah), style = Huruf.tombol, color = Lark.warna.teks, modifier = Modifier.weight(1f))
        AksiPilihan(Ikon.putar, stringResource(R.string.putar), onPutar)
        if (bolehHapus) AksiPilihan(Ikon.hapus, stringResource(R.string.hapus_halaman), onHapus)
        AksiPilihan(Ikon.ekstrak, stringResource(R.string.ekstrak), onEkstrak)
    }
}

@Composable
private fun AksiPilihan(ikon: ImageVector, label: String, onClick: () -> Unit) {
    Column(
        Modifier.widthIn(min = 60.dp).clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(vertical = 6.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(ikon, contentDescription = null, tint = Lark.warna.teks, modifier = Modifier.size(22.dp))
        Text(label, style = Huruf.kecil, color = Lark.warna.teks2, maxLines = 1)
    }
}

private const val LEBAR_MINI = 240
