package com.larkpdf.app.ui.pembaca

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.larkpdf.app.R
import com.larkpdf.app.data.Jejak
import com.larkpdf.app.data.TandaTangan
import com.larkpdf.app.data.TtdFoto
import com.larkpdf.app.data.TtdKetik
import com.larkpdf.app.ui.TombolAksen
import com.larkpdf.app.ui.rememberPemindaiGambar
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.min

private enum class Cara(val nama: Int) { GAMBAR(R.string.ttd_gambar), KETIK(R.string.ttd_ketik), FOTO(R.string.ttd_foto) }

private val WARNA_TINTA = listOf(TandaTangan.WARNA_BIRU to R.string.warna_biru, TandaTangan.WARNA_HITAM to R.string.warna_hitam)

/**
 * Lembar tanda tangan: yang tersimpan (ketuk = pakai) di atas, lalu buat yang baru dengan
 * digambar, diketik, atau difoto dari kertas. Simpan = dipakai sekarang dan diingat (terenkripsi).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LembarTandaTangan(
    tersimpan: List<TandaTangan>,
    onPilih: (TandaTangan) -> Unit,
    onSimpan: (TandaTangan) -> Unit,
    onHapus: (TandaTangan) -> Unit,
    onTutup: () -> Unit,
) {
    val context = LocalContext.current
    val lingkup = rememberCoroutineScope()
    var cara by rememberSaveable { mutableStateOf(Cara.GAMBAR) }
    var warna by rememberSaveable { mutableIntStateOf(TandaTangan.WARNA_BIRU) }
    val tinta = Color(warna)

    // Gambar
    val garis = remember { mutableStateListOf<SnapshotStateList<Offset>>() }
    val tebal = with(LocalDensity.current) { 3.dp.toPx() }

    // Ketik
    var nama by rememberSaveable { mutableStateOf("") }
    var kunciGaya by rememberSaveable { mutableStateOf<String?>(null) }
    val pilihanGaya = remember(nama.isBlank(), TtdKetik.rapikan(nama)) { TtdKetik.pilihan(context, nama.ifBlank { CONTOH_NAMA }) }
    val gaya = pilihanGaya.firstOrNull { it.kunci == kunciGaya } ?: pilihanGaya.first()
    val ketikan = remember(nama, gaya) { if (nama.isBlank()) null else TandaTangan.dariIsi(TtdKetik.bentuk(gaya, nama), warna) }

    // Foto
    var medan by remember { mutableStateOf<Jejak.Medan?>(null) }
    var ambang by remember { mutableFloatStateOf(0.6f) }
    var hasilFoto by remember { mutableStateOf<TandaTangan?>(null) }
    var mengolah by remember { mutableStateOf(false) }
    var fotoKosong by remember { mutableStateOf(false) }
    fun olahFoto(uri: Uri) {
        lingkup.launch {
            mengolah = true
            fotoKosong = false
            hasilFoto = null
            val m = TtdFoto.baca(context, uri)
            medan = m
            if (m != null) ambang = Jejak.ambangOtsu(m) else fotoKosong = true
            mengolah = false
        }
    }
    val pindaiKertas = rememberPemindaiGambar(::olahFoto)
    val pilihFoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) olahFoto(uri) }
    LaunchedEffect(medan, ambang) {
        val m = medan ?: return@LaunchedEffect
        delay(70)
        hasilFoto = TtdFoto.tandaTangan(m, ambang, warna)
        fotoKosong = hasilFoto == null
    }

    val siap: TandaTangan? = when (cara) {
        Cara.GAMBAR -> null
        Cara.KETIK -> ketikan
        Cara.FOTO -> hasilFoto
    }
    val bisaSimpan = when (cara) {
        Cara.GAMBAR -> garis.isNotEmpty()
        else -> siap != null
    }

    ModalBottomSheet(
        onDismissRequest = onTutup,
        sheetGesturesEnabled = false,
        containerColor = Lark.warna.permukaan,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
            Text(stringResource(R.string.tanda_tangan), style = Huruf.judulLembar, color = Lark.warna.teks)
            if (tersimpan.isNotEmpty()) {
                Row(
                    Modifier.padding(top = 14.dp).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    tersimpan.forEach { t -> UbinTtd(t, onPilih = { onPilih(t) }, onHapus = { onHapus(t) }) }
                }
            }
            PilihCara(cara, onCara = { cara = it }, modifier = Modifier.padding(top = 18.dp))
            if (cara == Cara.KETIK) {
                OutlinedTextField(
                    value = nama,
                    onValueChange = { nama = it.take(MAKS_NAMA) },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.ttd_ketik_nama), color = Lark.warna.teks3) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Lark.warna.aksen, cursorColor = Lark.warna.aksen),
                    modifier = Modifier.padding(top = 14.dp).fillMaxWidth(),
                )
            }
            Box(
                Modifier
                    .padding(top = 14.dp)
                    .fillMaxWidth()
                    .height(180.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White)
                    .then(if (cara == Cara.GAMBAR) Modifier.papanGambar(garis) else Modifier)
                    .drawBehind {
                        if (cara == Cara.GAMBAR) {
                            val y = size.height * 0.74f
                            drawLine(Color(0xFFDAE2ED), Offset(24.dp.toPx(), y), Offset(size.width - 24.dp.toPx(), y), strokeWidth = 1.dp.toPx())
                            garis.forEach { g -> lukisGoresan(g.map { Offset(it.x / size.width, it.y / size.height) }, tinta, tebal) }
                        } else {
                            siap?.let { lukisTtd(it, tinta, 16.dp.toPx()) }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (cara == Cara.FOTO && siap == null) {
                    when {
                        mengolah || (medan != null && !fotoKosong) -> CircularProgressIndicator(color = Lark.warna.aksen, modifier = Modifier.size(28.dp))
                        else -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (fotoKosong) Text(stringResource(R.string.ttd_foto_kosong), style = Huruf.kecil, color = Color(0xFF56627A), textAlign = TextAlign.Center)
                            TombolAksen(stringResource(R.string.ttd_pindai_kertas), onClick = pindaiKertas, ikon = Ikon.pindai)
                            TextButton(onClick = { pilihFoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                                Text(stringResource(R.string.ttd_pilih_foto), style = Huruf.tombol, color = Color(0xFF56627A))
                            }
                        }
                    }
                }
            }
            if (cara == Cara.KETIK) {
                Row(
                    Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    pilihanGaya.forEach { g ->
                        val aktif = g.kunci == gaya.kunci
                        val bentuk = RoundedCornerShape(14.dp)
                        Box(
                            Modifier
                                .heightIn(min = 52.dp)
                                .clip(bentuk)
                                .background(Color.White)
                                .then(if (aktif) Modifier.border(2.dp, Lark.warna.aksen, bentuk) else Modifier)
                                .selectable(selected = aktif, role = Role.RadioButton, onClick = { kunciGaya = g.kunci })
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                nama.ifBlank { CONTOH_NAMA }.trim(),
                                style = TextStyle(fontFamily = FontFamily(g.jenis), fontSize = 24.sp),
                                color = tinta,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(vertical = 4.dp),
                            )
                        }
                    }
                }
            }
            if (cara == Cara.FOTO && medan != null) {
                Row(Modifier.padding(top = 6.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.ttd_ketebalan), style = Huruf.kecil, color = Lark.warna.teks2)
                    Slider(
                        value = ambang,
                        onValueChange = { ambang = it },
                        valueRange = Jejak.AMBANG_MIN..Jejak.AMBANG_MAKS,
                        colors = SliderDefaults.colors(thumbColor = Lark.warna.aksen, activeTrackColor = Lark.warna.aksen, inactiveTrackColor = Lark.warna.garis),
                        modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                    )
                    IconButton(onClick = pindaiKertas) {
                        Icon(Ikon.pindai, contentDescription = stringResource(R.string.ttd_pindai_kertas), tint = Lark.warna.teks2, modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = { pilihFoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                        Icon(Ikon.gambar, contentDescription = stringResource(R.string.ttd_pilih_foto), tint = Lark.warna.teks2, modifier = Modifier.size(20.dp))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                WARNA_TINTA.forEach { (w, n) ->
                    val aktif = w == warna
                    val label = stringResource(n)
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .selectable(selected = aktif, role = Role.RadioButton, onClick = { warna = w })
                            .semantics { contentDescription = label },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier
                                .size(if (aktif) 26.dp else 22.dp)
                                .then(if (aktif) Modifier.border(2.dp, Lark.warna.teks, CircleShape).padding(4.dp) else Modifier)
                                .clip(CircleShape)
                                .background(Color(w)),
                        )
                    }
                }
                if (cara == Cara.GAMBAR && garis.isNotEmpty()) {
                    IconButton(onClick = { garis.removeAt(garis.lastIndex) }) {
                        Icon(Ikon.urung, contentDescription = stringResource(R.string.urungkan), tint = Lark.warna.teks2, modifier = Modifier.size(20.dp))
                    }
                    TextButton(onClick = { garis.clear() }) { Text(stringResource(R.string.bersihkan), color = Lark.warna.teks2) }
                }
                Spacer(Modifier.weight(1f))
                if (bisaSimpan) {
                    TombolAksen(stringResource(R.string.simpan), onClick = {
                        val baru = when (cara) {
                            Cara.GAMBAR -> TandaTangan.dari(garis.map { g -> FloatArray(g.size * 2) { i -> if (i % 2 == 0) g[i / 2].x else g[i / 2].y } }, warna)
                            else -> siap?.let { TandaTangan(it.rasio, it.garis, it.isi, warna) }
                        }
                        baru?.let(onSimpan)
                    })
                }
            }
        }
    }
}

/** Gambar dengan jari; tiap goresan disimpan dalam piksel papan. */
private fun Modifier.papanGambar(garis: SnapshotStateList<SnapshotStateList<Offset>>) = pointerInput(Unit) {
    awaitEachGesture {
        val turun = awaitFirstDown()
        turun.consume()
        val g = mutableStateListOf(turun.position)
        garis += g
        while (true) {
            val e = awaitPointerEvent()
            val c = e.changes.firstOrNull { it.id == turun.id } ?: break
            if (c.positionChanged()) {
                c.consume()
                g += c.position
            }
            if (!c.pressed) break
        }
    }
}

@Composable
private fun PilihCara(cara: Cara, onCara: (Cara) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Cara.entries.forEach { c ->
            val aktif = c == cara
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 42.dp)
                    .clip(RoundedCornerShape(21.dp))
                    .background(if (aktif) Lark.warna.pilAktif else Lark.warna.garis)
                    .selectable(selected = aktif, role = Role.Tab, onClick = { onCara(c) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(c.nama), style = Huruf.tombol, color = if (aktif) Lark.warna.aksenTeks else Lark.warna.teks)
            }
        }
    }
}

/** Tanda tangan tersimpan: ketuk = pakai; × = hapus. */
@Composable
private fun UbinTtd(ttd: TandaTangan, onPilih: () -> Unit, onHapus: () -> Unit) {
    Box(
        Modifier
            .size(124.dp, 64.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White)
            .clickable(onClick = onPilih),
    ) {
        Canvas(Modifier.fillMaxSize()) { lukisTtd(ttd, Color(ttd.warna), 10.dp.toPx()) }
        IconButton(onClick = onHapus, modifier = Modifier.align(Alignment.TopEnd).size(30.dp)) {
            Icon(Ikon.tutup, contentDescription = stringResource(R.string.ttd_hapus), tint = Color(0xFF8591A6), modifier = Modifier.size(12.dp))
        }
    }
}

/** [ttd] di tengah kotak gambar, sebesar mungkin tanpa gepeng, dengan [tepi] di sekelilingnya. */
fun DrawScope.lukisTtd(ttd: TandaTangan, warna: Color, tepi: Float) {
    val lebarMaks = size.width - 2 * tepi
    val tinggiMaks = size.height - 2 * tepi
    if (lebarMaks <= 0f || tinggiMaks <= 0f) return
    val lebar = min(lebarMaks, tinggiMaks * ttd.rasio)
    val tinggi = lebar / ttd.rasio
    val ukuran = Size(lebar, tinggi)
    translate((size.width - lebar) / 2, (size.height - tinggi) / 2) {
        if (ttd.isi.isNotEmpty()) lukisIsi(jalurSatuan(ttd.isi), warna, ukuran)
        val tebalTinta = (TEBAL_TTD_RELATIF * lebar).coerceAtLeast(1f)
        ttd.garis.forEach { g -> lukisGoresan(List(g.size / 2) { Offset(g[it * 2], g[it * 2 + 1]) }, warna, tebalTinta, ukuran) }
    }
}

/** Contoh tulisan gaya huruf selagi nama belum diketik. */
private const val CONTOH_NAMA = "Lark"
private const val MAKS_NAMA = 60
