package com.larkpdf.app.ui.pembaca

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.larkpdf.app.BuildConfig
import com.larkpdf.app.R
import com.larkpdf.app.Wadah
import com.larkpdf.app.data.WarnaHalaman
import com.larkpdf.app.ui.BarisIkon
import com.larkpdf.app.ui.halamanBersama
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import com.larkpdf.engine.Galat
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun Pembaca(wadah: Wadah, uri: String, sumberPaksa: String?, onTutup: () -> Unit) {
    val context = LocalContext.current
    val lingkup = rememberCoroutineScope()
    val st = remember(uri) { PembacaState(wadah, context.applicationContext, uri, sumberPaksa, lingkup).also { it.buka(null) } }
    DisposableEffect(st) { onDispose { st.tutup() } }
    BackHandler(onBack = onTutup)

    val warnaHalaman by wadah.setelan.warnaHalaman.collectAsState(WarnaHalaman.ASLI)
    var chrome by remember { mutableStateOf(true) }
    var menu by remember { mutableStateOf(false) }
    val keadaan = st.keadaan
    val siap = keadaan as? Keadaan.Siap

    Box(Modifier.fillMaxSize().background(Lark.warna.latar)) {
        if (siap != null) {
            val daftar = remember(st) { LazyListState(firstVisibleItemIndex = st.halamanAwal.coerceIn(0, maxOf(0, siap.jumlah - 1))) }
            LaunchedEffect(daftar) {
                snapshotFlow { daftar.firstVisibleItemIndex }.distinctUntilChanged().collectLatest {
                    delay(600)
                    st.simpanPosisi(it)
                }
            }
            DaftarHalaman(st, siap, daftar, warnaHalaman, onKetuk = { chrome = !chrome })
            AnimatedVisibility(chrome && siap.jumlah > 3, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.CenterEnd)) {
                Penggeser(daftar, siap.jumlah)
            }
            AnimatedVisibility(chrome, enter = fadeIn(), exit = fadeOut()) {
                val kini by remember { derivedStateOf { daftar.firstVisibleItemIndex + 1 } }
                Kepala(st.nama, "$kini / ${siap.jumlah}", onTutup, onMenu = { menu = true })
            }
        } else {
            Kepala(st.nama, null, onTutup, onMenu = null)
        }

        when (keadaan) {
            is Keadaan.PerluSandi -> DialogSandi(keadaan.salah, onBuka = { st.buka(it) }, onBatal = onTutup)
            is Keadaan.Gagal -> Gagal(keadaan.galat, onCobaLagi = { st.buka(null) }, modifier = Modifier.align(Alignment.Center))
            else -> Unit
        }
    }

    if (menu && siap != null) {
        LembarDokumen(wadah, st, siap.jumlah, warnaHalaman, onTutup = { menu = false })
    }
}

@Composable
private fun Kepala(nama: String, posisi: String?, onKembali: () -> Unit, onMenu: (() -> Unit)?) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Lark.warna.latar.copy(alpha = 0.94f))
            .statusBarsPadding()
            .height(56.dp)
            .padding(start = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onKembali) {
            Icon(Ikon.kembali, contentDescription = stringResource(R.string.kembali), tint = Lark.warna.teks, modifier = Modifier.size(22.dp))
        }
        Text(nama, style = Huruf.barisTebal, color = Lark.warna.teks, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (posisi != null) Text(posisi, style = Huruf.kecil, color = Lark.warna.teks2, modifier = Modifier.padding(horizontal = 8.dp))
        if (onMenu != null) {
            IconButton(onClick = onMenu) {
                Icon(Ikon.lainnya, contentDescription = stringResource(R.string.menu_dokumen), tint = Lark.warna.teks, modifier = Modifier.size(22.dp))
            }
        }
    }
}

@Composable
private fun DaftarHalaman(st: PembacaState, siap: Keadaan.Siap, daftar: LazyListState, warna: WarnaHalaman, onKetuk: () -> Unit) {
    val kepadatan = LocalDensity.current
    val atas = with(kepadatan) { WindowInsets.statusBars.getTop(this).toDp() } + 64.dp
    val bawah = with(kepadatan) { WindowInsets.navigationBars.getBottom(this).toDp() } + 32.dp
    val kertas = when (warna) {
        WarnaHalaman.ASLI -> Color.White
        WarnaHalaman.MALAM -> Color(0xFF1F1E1D)
        WarnaHalaman.SEPIA -> Color(0xFFFFF2D6)
    }
    val saring = remember(warna) { saringWarna(warna) }
    val ketukan = remember { MutableInteractionSource() }
    val kini by remember { derivedStateOf { daftar.firstVisibleItemIndex } }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val lebarPx = with(kepadatan) { (maxWidth - 24.dp).roundToPx() }
        LazyColumn(
            state = daftar,
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = atas, bottom = bawah),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(siap.jumlah, key = { it }) { i ->
                val (l, t) = siap.ukuran.getOrElse(i) { 612f to 792f }
                val gambar by produceState<ImageBitmap?>(null, i, lebarPx) {
                    value = st.render(i, lebarPx)?.asImageBitmap()
                }
                Box(
                    Modifier
                        .then(if (i == kini) Modifier.halamanBersama(st.uri) else Modifier)
                        .fillMaxWidth()
                        .aspectRatio((l / t).coerceIn(0.1f, 10f))
                        .shadow(10.dp, RoundedCornerShape(2.dp))
                        .background(kertas)
                        .clickable(interactionSource = ketukan, indication = null, onClick = onKetuk),
                ) {
                    gambar?.let { Image(it, contentDescription = null, colorFilter = saring, modifier = Modifier.fillMaxSize()) }
                }
            }
        }
    }
}

/** Malam: balik terang-gelap lalu putar rona 180° agar warna tetap dikenali; sepia: kertas hangat. */
private fun saringWarna(warna: WarnaHalaman): ColorFilter? = when (warna) {
    WarnaHalaman.ASLI -> null
    WarnaHalaman.MALAM -> ColorFilter.colorMatrix(
        ColorMatrix(
            floatArrayOf(
                0.488f, -1.216f, -0.122f, 0f, 241.75f,
                -0.362f, -0.366f, -0.122f, 0f, 241.75f,
                -0.362f, -1.216f, 0.728f, 0f, 241.75f,
                0f, 0f, 0f, 1f, 0f,
            ),
        ),
    )
    WarnaHalaman.SEPIA -> ColorFilter.colorMatrix(
        ColorMatrix(
            floatArrayOf(
                1f, 0f, 0f, 0f, 0f,
                0f, 0.95f, 0f, 0f, 0f,
                0f, 0f, 0.84f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f,
            ),
        ),
    )
}

/** Penggeser halaman di tepi kanan; saat diseret, nomor halaman tampil di sebelahnya. */
@Composable
private fun Penggeser(daftar: LazyListState, jumlah: Int) {
    val lingkup = rememberCoroutineScope()
    var seret by remember { mutableStateOf<Float?>(null) }
    val indeks by remember { derivedStateOf { daftar.firstVisibleItemIndex } }
    val kepadatan = LocalDensity.current
    val atas = with(kepadatan) { WindowInsets.statusBars.getTop(this).toDp() } + 96.dp
    val bawah = with(kepadatan) { WindowInsets.navigationBars.getBottom(this).toDp() } + 64.dp
    BoxWithConstraints(Modifier.fillMaxHeight().width(120.dp).padding(top = atas, bottom = bawah)) {
        val tinggiJalur = with(kepadatan) { (maxHeight - 36.dp).toPx() }
        val pecahan = seret ?: (indeks.toFloat() / maxOf(1, jumlah - 1))
        val y = (tinggiJalur * pecahan.coerceIn(0f, 1f)).roundToInt()
        val setengahJempol = with(kepadatan) { 18.dp.toPx() }
        Box(Modifier.align(Alignment.TopEnd).padding(end = 6.dp).width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(Lark.warna.garis))
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset { IntOffset(0, y) }
                .padding(end = 2.dp)
                .size(11.dp, 36.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Lark.warna.aksen),
        )
        // Pegangan = seluruh jalur selebar 44 dp: lebih mudah diraih jempol.
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .width(44.dp)
                .fillMaxHeight()
                .pointerInput(jumlah, tinggiJalur) {
                    fun ke(posisiY: Float) {
                        val f = ((posisiY - setengahJempol) / tinggiJalur).coerceIn(0f, 1f)
                        seret = f
                        lingkup.launch { daftar.scrollToItem((f * (jumlah - 1)).roundToInt()) }
                    }
                    detectVerticalDragGestures(
                        onDragStart = { ke(it.y) },
                        onDragEnd = { seret = null },
                        onDragCancel = { seret = null },
                    ) { perubahan, _ -> ke(perubahan.position.y) }
                },
        )
        if (seret != null) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(-with(kepadatan) { 52.dp.roundToPx() }, y + 4) }
                    .clip(RoundedCornerShape(14.dp))
                    .background(Lark.warna.kapsul)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text("${indeks + 1}", style = Huruf.tombol, color = Lark.warna.teks)
            }
        }
    }
}

@Composable
private fun DialogSandi(salah: Boolean, onBuka: (String) -> Unit, onBatal: () -> Unit) {
    var sandi by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onBatal,
        containerColor = Lark.warna.permukaan,
        title = { Text(stringResource(R.string.sandi_judul), style = Huruf.judulLembar, color = Lark.warna.teks) },
        text = {
            OutlinedTextField(
                value = sandi,
                onValueChange = { sandi = it },
                label = { Text(stringResource(R.string.sandi_label)) },
                singleLine = true,
                isError = salah,
                supportingText = if (salah) ({ Text(stringResource(R.string.sandi_salah)) }) else null,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            )
        },
        confirmButton = {
            TextButton(onClick = { onBuka(sandi) }, enabled = sandi.isNotEmpty()) {
                Text(stringResource(R.string.buka), color = Lark.warna.aksenTeks)
            }
        },
        dismissButton = {
            TextButton(onClick = onBatal) { Text(stringResource(R.string.batal), color = Lark.warna.teks2) }
        },
    )
}

@Composable
private fun Gagal(galat: Galat, onCobaLagi: () -> Unit, modifier: Modifier) {
    val alasan = when (galat) {
        Galat.FORMAT -> R.string.gagal_rusak
        Galat.BERKAS, Galat.TAK_BISA_DICARI -> R.string.gagal_izin
        Galat.MESIN_MATI -> R.string.gagal_mesin
        else -> null
    }
    Column(modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.gagal_buka), style = Huruf.judulLembar, color = Lark.warna.teks)
        if (alasan != null) Text(stringResource(alasan), style = Huruf.kecil, color = Lark.warna.teks2)
        if (BuildConfig.DEBUG) Text(galat.name, style = Huruf.kecil, color = Lark.warna.teks3)
        TextButton(onClick = onCobaLagi) { Text(stringResource(R.string.coba_lagi), color = Lark.warna.aksenTeks) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LembarDokumen(wadah: Wadah, st: PembacaState, jumlah: Int, warna: WarnaHalaman, onTutup: () -> Unit) {
    val context = LocalContext.current
    val lingkup = rememberCoroutineScope()
    val daftar by wadah.terbaru.daftar.collectAsState()
    val favorit = daftar.firstOrNull { it.uri == st.uri }?.favorit == true
    var pilihWarna by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onTutup, containerColor = Lark.warna.permukaan, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
            if (!pilihWarna) {
                Text(st.nama, style = Huruf.judulLembar, color = Lark.warna.teks, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val ukuran = st.ukuranBita?.let { " · " + Formatter.formatShortFileSize(context, it) } ?: ""
                Text(pluralStringResource(R.plurals.jumlah_halaman, jumlah, jumlah) + ukuran, style = Huruf.kecil, color = Lark.warna.teks2, modifier = Modifier.padding(top = 4.dp, bottom = 14.dp))
                BarisIkon(
                    if (favorit) Ikon.bintangIsi else Ikon.bintang,
                    stringResource(if (favorit) R.string.hapus_favorit else R.string.tambah_favorit),
                    onClick = { lingkup.launch { wadah.terbaru.aturFavorit(st.uri, !favorit) } },
                    warnaIkon = if (favorit) Lark.warna.kemajuan else Lark.warna.teks2,
                )
                BarisIkon(Ikon.warnaHalaman, stringResource(R.string.warna_halaman), onClick = { pilihWarna = true }, nilai = stringResource(namaWarna(warna)))
                BarisIkon(Ikon.bagikan, stringResource(R.string.bagikan), onClick = {
                    lingkup.launch { AksiDokumen.bagikan(context, st.uri, st.nama) }
                    onTutup()
                })
                BarisIkon(Ikon.cetak, stringResource(R.string.cetak), onClick = {
                    AksiDokumen.cetak(context, st.uri, st.nama, jumlah)
                    onTutup()
                })
            } else {
                Text(stringResource(R.string.warna_halaman), style = Huruf.judulLembar, color = Lark.warna.teks, modifier = Modifier.padding(bottom = 12.dp))
                WarnaHalaman.entries.forEach { pilihan ->
                    Row(
                        Modifier.fillMaxWidth().height(52.dp).clickable {
                            lingkup.launch { wadah.setelan.aturWarnaHalaman(pilihan) }
                            pilihWarna = false
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(namaWarna(pilihan)), style = Huruf.baris, color = Lark.warna.teks, modifier = Modifier.weight(1f))
                        if (pilihan == warna) Icon(Ikon.centang, contentDescription = null, tint = Lark.warna.aksenTeks, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

fun namaWarna(warna: WarnaHalaman) = when (warna) {
    WarnaHalaman.ASLI -> R.string.warna_asli
    WarnaHalaman.MALAM -> R.string.warna_malam
    WarnaHalaman.SEPIA -> R.string.warna_sepia
}
