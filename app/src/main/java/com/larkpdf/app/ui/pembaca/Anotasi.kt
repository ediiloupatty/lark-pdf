package com.larkpdf.app.ui.pembaca

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.larkpdf.app.R
import com.larkpdf.app.data.TandaTangan
import com.larkpdf.app.ui.TombolAksen
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import com.larkpdf.engine.Kotak
import kotlin.math.roundToInt

/** Alat anotasi di kapsul bawah pembaca (mockup: Stabilo · Pena · Catatan · Tanda tangan · ⋯). */
enum class Alat { STABILO, PENA, CATATAN, TTD }

/** Kerja satu jari di halaman. Selain BACA, daftar hanya digeser dengan dua jari. KOTAK = redaksi. */
enum class ModeSentuh { BACA, STABILO, PENA, HAPUS, KOTAK }

class WarnaAlat(val warna: Color, @param:StringRes val nama: Int)

val PALET_STABILO = listOf(
    WarnaAlat(Color(0xFFFFE066), R.string.warna_kuning),
    WarnaAlat(Color(0xFFA5EEA0), R.string.warna_hijau),
    WarnaAlat(Color(0xFF9DD5FF), R.string.warna_biru),
    WarnaAlat(Color(0xFFFFB0CF), R.string.warna_merah_muda),
)

val PALET_PENA = listOf(
    WarnaAlat(Color(0xFF1F1D1B), R.string.warna_hitam),
    WarnaAlat(Color(0xFF2453D5), R.string.warna_biru),
    WarnaAlat(Color(0xFFE03131), R.string.warna_merah),
    WarnaAlat(Color(0xFF2B8A3E), R.string.warna_hijau),
)

/** Tebal pena dalam poin PDF (ikut membesar saat halaman diperbesar, seperti tinta di kertas). */
const val TEBAL_PENA_PT = 2.2f

/** Tinta tanda tangan: biru tua seperti pulpen. */
val WARNA_TTD = Color(0xFF1C2A5C)

/**
 * Anotasi yang sudah dikirim ke mesin, tetapi gambar halamannya belum dirender
 * ulang: dilukis sementara di atas halaman supaya tak berkedip.
 */
sealed interface Tertunda {
    val halaman: Int

    /** Versi halaman yang sudah memuat anotasi ini; MAX selagi mesin bekerja. */
    var versi: Int
}

/** Goresan pena; titik dalam pecahan halaman. */
@Stable
class Goresan(override val halaman: Int, val warna: Color, val tebalPt: Float) : Tertunda {
    val titik = mutableStateListOf<Offset>()
    override var versi by mutableIntStateOf(Int.MAX_VALUE)
}

@Stable
class SorotTertunda(override val halaman: Int, val kotak: List<Kotak>, val warna: Color) : Tertunda {
    override var versi by mutableIntStateOf(Int.MAX_VALUE)
}

/** Tempat tanda tangan: kiri-atas ([x], [y]) dan [lebar], pecahan halaman [halaman]. */
data class TempatTtd(val halaman: Int, val x: Float, val y: Float, val lebar: Float)

/**
 * Chaikin: sudut patah dari sampel jari dibulatkan sebelum dikirim ke mesin
 * (PDFium menyambung titik tinta dengan garis lurus). Ujung goresan tetap.
 * [xy] = [x0, y0, x1, y1, ...].
 */
fun haluskan(xy: FloatArray, putaran: Int = 2): FloatArray {
    var a = xy
    repeat(putaran) {
        val n = a.size / 2
        if (n < 3 || n > 2000) return a
        val b = FloatArray(n * 4)
        var k = 0
        b[k++] = a[0]
        b[k++] = a[1]
        for (i in 0 until n - 1) {
            val x0 = a[i * 2]
            val y0 = a[i * 2 + 1]
            val x1 = a[i * 2 + 2]
            val y1 = a[i * 2 + 3]
            b[k++] = 0.75f * x0 + 0.25f * x1
            b[k++] = 0.75f * y0 + 0.25f * y1
            b[k++] = 0.25f * x0 + 0.75f * x1
            b[k++] = 0.25f * y0 + 0.75f * y1
        }
        b[k++] = a[(n - 1) * 2]
        b[k] = a[(n - 1) * 2 + 1]
        a = b
    }
    return a
}

/** Goresan [titik] (pecahan kotak gambar) dilukis halus, ujung dan sambungan bulat. */
fun DrawScope.lukisGoresan(titik: List<Offset>, warna: Color, lebarPx: Float, ukuran: Size = size) {
    if (titik.isEmpty()) return
    fun px(o: Offset) = Offset(o.x * ukuran.width, o.y * ukuran.height)
    if (titik.size == 1) {
        drawCircle(warna, lebarPx / 2, px(titik[0]))
        return
    }
    val jalur = Path()
    var lalu = px(titik[0])
    jalur.moveTo(lalu.x, lalu.y)
    for (i in 1 until titik.size) {
        val kini = px(titik[i])
        // Titik sampel jadi titik kendali, titik tengah jadi ujung kurva: garis jari tampak halus.
        jalur.quadraticTo(lalu.x, lalu.y, (lalu.x + kini.x) / 2, (lalu.y + kini.y) / 2)
        lalu = kini
    }
    jalur.lineTo(lalu.x, lalu.y)
    drawPath(jalur, warna, style = Stroke(width = lebarPx, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** Kapsul alat di bawah halaman, sesuai mockup pembaca. */
@Composable
fun KapsulAlat(alat: Alat?, onAlat: (Alat) -> Unit, onMenu: () -> Unit, modifier: Modifier = Modifier) {
    val bentuk = RoundedCornerShape(30.dp)
    Row(
        modifier
            .shadow(18.dp, bentuk)
            .clip(bentuk)
            .background(Lark.warna.kapsul)
            .border(1.dp, Lark.warna.garis, bentuk)
            .height(60.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        TombolAlat(Ikon.stabilo, R.string.stabilo, alat == Alat.STABILO) { onAlat(Alat.STABILO) }
        TombolAlat(Ikon.pena, R.string.pena, alat == Alat.PENA) { onAlat(Alat.PENA) }
        TombolAlat(Ikon.catatan, R.string.catatan, alat == Alat.CATATAN) { onAlat(Alat.CATATAN) }
        TombolAlat(Ikon.tandaTangan, R.string.tanda_tangan, alat == Alat.TTD) { onAlat(Alat.TTD) }
        Box(Modifier.padding(horizontal = 4.dp).size(1.dp, 26.dp).background(Lark.warna.garis))
        IconButton(onClick = onMenu) {
            Icon(Ikon.lainnya, contentDescription = stringResource(R.string.menu_dokumen), tint = Lark.warna.teks, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun TombolAlat(ikon: ImageVector, @StringRes nama: Int, aktif: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(if (aktif) Lark.warna.aksen.copy(alpha = 0.18f) else Color.Transparent)
            .selectable(selected = aktif, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(ikon, contentDescription = stringResource(nama), tint = if (aktif) Lark.warna.aksenTeks else Lark.warna.teks, modifier = Modifier.size(22.dp))
    }
}

/** Kapsul kecil di atas kapsul alat: warna, penghapus, urung (stabilo/pena), atau petunjuk singkat (catatan). */
@Composable
fun PaletAlat(
    palet: List<WarnaAlat>?,
    dipilih: Int,
    onWarna: (Int) -> Unit,
    menghapus: Boolean,
    onPenghapus: (() -> Unit)?,
    petunjuk: String?,
    bisaUrung: Boolean,
    onUrung: () -> Unit,
    modifier: Modifier = Modifier,
) {
    KapsulKecil(modifier) {
        palet?.forEachIndexed { i, w ->
            val aktif = i == dipilih && !menghapus
            val nama = stringResource(w.nama)
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .selectable(selected = aktif, role = Role.RadioButton, onClick = { onWarna(i) })
                    .semantics { contentDescription = nama },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(if (aktif) 26.dp else 22.dp)
                        .then(if (aktif) Modifier.border(2.dp, Lark.warna.teks, CircleShape).padding(4.dp) else Modifier)
                        .clip(CircleShape)
                        .background(w.warna),
                )
            }
        }
        if (petunjuk != null) Text(petunjuk, style = Huruf.kecil, color = Lark.warna.teks2, modifier = Modifier.padding(horizontal = 12.dp))
        if (onPenghapus != null) {
            Garis()
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(if (menghapus) Lark.warna.aksen.copy(alpha = 0.18f) else Color.Transparent)
                    .selectable(selected = menghapus, role = Role.Button, onClick = onPenghapus),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Ikon.penghapus,
                    contentDescription = stringResource(R.string.penghapus),
                    tint = if (menghapus) Lark.warna.aksenTeks else Lark.warna.teks,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        if (bisaUrung) {
            if (onPenghapus == null) Garis()
            IconButton(onClick = onUrung) {
                Icon(Ikon.urung, contentDescription = stringResource(R.string.urungkan), tint = Lark.warna.teks, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** Kendali saat menempel tanda tangan: batal, gambar ulang, tempel. */
@Composable
fun PaletTtd(onBatal: () -> Unit, onGambarUlang: () -> Unit, onTempel: () -> Unit, modifier: Modifier = Modifier) {
    KapsulKecil(modifier) {
        IconButton(onClick = onBatal) {
            Icon(Ikon.tutup, contentDescription = stringResource(R.string.batal), tint = Lark.warna.teks2, modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onGambarUlang) {
            Icon(Ikon.pena, contentDescription = stringResource(R.string.gambar_ulang), tint = Lark.warna.teks, modifier = Modifier.size(20.dp))
        }
        Garis()
        Row(
            Modifier
                .heightIn(min = 44.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Lark.warna.aksen)
                .selectable(selected = false, role = Role.Button, onClick = onTempel)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(Ikon.centang, contentDescription = null, tint = Lark.warna.diatasAksen, modifier = Modifier.size(18.dp))
            Text(stringResource(R.string.tempel), style = Huruf.tombol, color = Lark.warna.diatasAksen)
        }
    }
}

@Composable
private fun KapsulKecil(modifier: Modifier, isi: @Composable () -> Unit) {
    val bentuk = RoundedCornerShape(26.dp)
    Row(
        modifier
            .shadow(14.dp, bentuk)
            .clip(bentuk)
            .background(Lark.warna.kapsul)
            .border(1.dp, Lark.warna.garis, bentuk)
            .heightIn(min = 52.dp)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { isi() }
}

@Composable
private fun Garis() {
    Box(Modifier.padding(horizontal = 4.dp).size(1.dp, 22.dp).background(Lark.warna.garis))
}

/** Tulis atau ubah catatan. [bisaHapus] untuk catatan yang sudah ada. */
@Composable
fun DialogCatatan(teksAwal: String, bisaHapus: Boolean, onSimpan: (String) -> Unit, onHapus: () -> Unit, onBatal: () -> Unit) {
    var teks by rememberSaveable { mutableStateOf(teksAwal) }
    val fokus = remember { FocusRequester() }
    LaunchedEffect(Unit) { fokus.requestFocus() }
    AlertDialog(
        onDismissRequest = onBatal,
        containerColor = Lark.warna.permukaan,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.catatan), style = Huruf.judulLembar, color = Lark.warna.teks, modifier = Modifier.weight(1f))
                if (bisaHapus) {
                    IconButton(onClick = onHapus) {
                        Icon(Ikon.hapus, contentDescription = stringResource(R.string.hapus_catatan), tint = Lark.warna.merah, modifier = Modifier.size(20.dp))
                    }
                }
            }
        },
        text = {
            OutlinedTextField(
                value = teks,
                onValueChange = { teks = it.take(MAKS_CATATAN) },
                minLines = 3,
                maxLines = 8,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Lark.warna.aksen, cursorColor = Lark.warna.aksen),
                modifier = Modifier.fillMaxWidth().focusRequester(fokus),
            )
        },
        confirmButton = {
            TextButton(onClick = { onSimpan(teks.trim()) }, enabled = teks.isNotBlank()) {
                Text(stringResource(R.string.simpan), color = Lark.warna.aksenTeks)
            }
        },
        dismissButton = {
            TextButton(onClick = onBatal) { Text(stringResource(R.string.batal), color = Lark.warna.teks2) }
        },
    )
}

/** Anotasi belum disimpan saat meninggalkan dokumen. */
@Composable
fun DialogSimpanPerubahan(onSimpan: () -> Unit, onBuang: () -> Unit, onBatal: () -> Unit) {
    AlertDialog(
        onDismissRequest = onBatal,
        containerColor = Lark.warna.permukaan,
        title = { Text(stringResource(R.string.simpan_perubahan), style = Huruf.judulLembar, color = Lark.warna.teks) },
        confirmButton = {
            TextButton(onClick = onSimpan) { Text(stringResource(R.string.simpan), color = Lark.warna.aksenTeks) }
        },
        dismissButton = {
            TextButton(onClick = onBuang) { Text(stringResource(R.string.buang), color = Lark.warna.merah) }
        },
    )
}

/** Papan tanda tangan: gambar dengan jari, lalu Simpan (dipakai lagi lain kali). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LembarTandaTangan(onSimpan: (TandaTangan) -> Unit, onTutup: () -> Unit) {
    val garis = remember { mutableStateListOf<SnapshotStateList<Offset>>() }
    val tebal = with(LocalDensity.current) { 3.dp.toPx() }
    ModalBottomSheet(
        onDismissRequest = onTutup,
        sheetGesturesEnabled = false,
        containerColor = Lark.warna.permukaan,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
            Text(stringResource(R.string.tanda_tangan), style = Huruf.judulLembar, color = Lark.warna.teks)
            Box(
                Modifier
                    .padding(top = 14.dp)
                    .fillMaxWidth()
                    .height(200.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White)
                    .pointerInput(Unit) {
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
                    .drawBehind {
                        val y = size.height * 0.74f
                        drawLine(Color(0xFFD9D4CE), Offset(24.dp.toPx(), y), Offset(size.width - 24.dp.toPx(), y), strokeWidth = 1.dp.toPx())
                        garis.forEach { g ->
                            lukisGoresan(g.map { Offset(it.x / size.width, it.y / size.height) }, WARNA_TTD, tebal)
                        }
                    },
            )
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { garis.clear() }, enabled = garis.isNotEmpty()) {
                    Text(stringResource(R.string.bersihkan), color = if (garis.isNotEmpty()) Lark.warna.teks2 else Lark.warna.teks3)
                }
                Spacer(Modifier.weight(1f))
                if (garis.isNotEmpty()) {
                    TombolAksen(stringResource(R.string.simpan), onClick = {
                        val mentah = garis.map { g -> FloatArray(g.size * 2) { i -> if (i % 2 == 0) g[i / 2].x else g[i / 2].y } }
                        TandaTangan.dari(mentah)?.let(onSimpan)
                    })
                }
            }
        }
    }
}

/**
 * Tanda tangan yang sedang ditempatkan: digeser dengan jari, diubah ukurannya
 * lewat pegangan di pojok kanan-bawah. [kotak] = halaman di layar (piksel).
 */
@Composable
fun HantuTtd(ttd: TandaTangan, tempat: TempatTtd, kotak: Rect, rasioHalaman: Float, onUbah: (TempatTtd) -> Unit) {
    val kepadatan = LocalDensity.current
    val t by rememberUpdatedState(tempat)
    val k by rememberUpdatedState(kotak)
    val ubah by rememberUpdatedState(onUbah)
    val tinggiF = tempat.lebar * rasioHalaman / ttd.rasio
    val kiri = kotak.left + tempat.x * kotak.width
    val atas = kotak.top + tempat.y * kotak.height
    val lebarPx = tempat.lebar * kotak.width
    val tinggiPx = tinggiF * kotak.height
    val aksen = Lark.warna.aksen
    Box(
        Modifier
            .offset { IntOffset(kiri.roundToInt(), atas.roundToInt()) }
            .size(with(kepadatan) { lebarPx.toDp() }, with(kepadatan) { tinggiPx.toDp() })
            .pointerInput(Unit) {
                detectDragGestures { c, d ->
                    c.consume()
                    val s = t
                    val tf = s.lebar * rasioHalaman / ttd.rasio
                    ubah(
                        s.copy(
                            x = (s.x + d.x / k.width).coerceIn(0f, (1f - s.lebar).coerceAtLeast(0f)),
                            y = (s.y + d.y / k.height).coerceIn(0f, (1f - tf).coerceAtLeast(0f)),
                        ),
                    )
                }
            }
            .drawBehind {
                drawRect(
                    aksen,
                    style = Stroke(width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))),
                )
                val lebarTinta = (TEBAL_TTD_RELATIF * size.width).coerceAtLeast(1f)
                ttd.garis.forEach { g -> lukisGoresan(List(g.size / 2) { Offset(g[it * 2], g[it * 2 + 1]) }, WARNA_TTD, lebarTinta) }
            },
    ) {
        // Pegangan ubah ukuran: 40 dp supaya mudah diraih, titik amber di tengahnya.
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .offset(20.dp, 20.dp)
                .size(40.dp)
                .pointerInput(Unit) {
                    detectDragGestures { c, d ->
                        c.consume()
                        val s = t
                        val baru = (s.lebar + d.x / k.width).coerceIn(LEBAR_TTD_MIN, (1f - s.x).coerceAtLeast(LEBAR_TTD_MIN))
                        ubah(s.copy(lebar = baru))
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(14.dp).clip(CircleShape).background(aksen).border(2.dp, Color.White, CircleShape))
        }
    }
}

/** Tebal tinta tanda tangan relatif terhadap lebarnya. */
const val TEBAL_TTD_RELATIF = 0.012f
const val LEBAR_TTD_MIN = 0.08f
private const val MAKS_CATATAN = 4000
