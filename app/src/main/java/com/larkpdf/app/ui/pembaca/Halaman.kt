package com.larkpdf.app.ui.pembaca

import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.larkpdf.app.R
import com.larkpdf.app.data.WarnaHalaman
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Lark
import com.larkpdf.engine.Kotak
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

const val ZOOM_MAKS = 5f

data class TitikHalaman(val halaman: Int, val fx: Float, val fy: Float)

data class HasilCari(val halaman: Int, val kotak: List<Kotak>)

/** Satu karakter di dokumen, urut halaman lalu indeks. */
data class PosTeks(val halaman: Int, val indeks: Int) : Comparable<PosTeks> {
    override fun compareTo(other: PosTeks) = compareValuesBy(this, other, { it.halaman }, { it.indeks })
}

/**
 * Teks terpilih [awal]..[akhir] (inklusif), boleh lintas halaman. [jangkarAwal]..[jangkarAkhir] =
 * kata pertama yang ditekan lama; [kotak] = sorotan per halaman.
 */
data class Pilihan(val awal: PosTeks, val akhir: PosTeks, val jangkarAwal: PosTeks, val jangkarAkhir: PosTeks, val kotak: Map<Int, List<Kotak>>)

private class Ubin(val gambar: ImageBitmap, val zoom: Float, val x: Int, val y: Int, val w: Int, val h: Int, val versi: Int)

/**
 * Susunan halaman ke baris daftar: satu halaman per baris, atau [ganda] = dua
 * berdampingan (tablet/HP lipat terbuka) dengan sampul sendiri, lalu 2–3, 4–5, …
 * seperti buku. Halaman sebaris disamakan tingginya.
 */
@Stable
class Tata(private val ukuran: List<Pair<Float, Float>>, val ganda: Boolean) {
    val jumlah = ukuran.size
    val jumlahBaris = if (!ganda || jumlah == 0) jumlah else 1 + jumlah / 2

    fun baris(halaman: Int): Int = if (ganda) (halaman + 1) / 2 else halaman

    fun halaman(baris: Int): IntRange = when {
        !ganda -> baris..baris
        baris == 0 -> 0..0
        else -> (2 * baris - 1)..min(2 * baris, jumlah - 1)
    }

    /** Lebar/tinggi halaman (pecahan); halaman rusak dianggap A4 Letter. */
    fun rasio(h: Int): Float = ukuran.getOrElse(h) { 612f to 792f }.let { (l, t) -> (l / t).coerceIn(0.1f, 10f) }

    /** Tinggi baris untuk lebar baris [lebar] px dan [celah] px antarhalaman. */
    fun tinggiBaris(baris: Int, lebar: Float, celah: Float): Float {
        val r = halaman(baris)
        if (!ganda) return lebar / rasio(r.first)
        val jumlahRasio = r.sumOf { rasio(it).toDouble() }.toFloat()
        // Sampul/halaman terakhir yang sendirian tetap selebar separuh baris, di tengah.
        return if (r.first == r.last) (lebar - celah) / (2 * jumlahRasio) else (lebar - celah) / jumlahRasio
    }

    /** Kiri halaman [h] di dalam barisnya, px. */
    fun kiriDiBaris(h: Int, lebar: Float, celah: Float): Float {
        val b = baris(h)
        val tinggi = tinggiBaris(b, lebar, celah)
        val r = halaman(b)
        val lebarIsi = r.sumOf { (tinggi * rasio(it)).toDouble() }.toFloat() + celah * (r.count() - 1)
        var x = (lebar - lebarIsi) / 2
        for (k in r.first until h) x += tinggi * rasio(k) + celah
        return x
    }
}

/**
 * Zoom = lebar baris di tata letak (bukan sekadar gambar diperbesar): halaman
 * benar-benar diukur ulang, digulir dua arah, dan bagian yang terlihat dirender
 * ulang tajam. Selama jari mencubit, gambar diskalakan sementara ([cubit]) lalu
 * diterapkan ke tata letak saat jari diangkat, dengan titik di bawah jari tetap.
 */
@Stable
class Kamera(val tata: Tata, zoomAwal: Float = 1f) {
    var zoom by mutableFloatStateOf(zoomAwal.coerceIn(1f, ZOOM_MAKS))
        private set
    var cubit by mutableFloatStateOf(1f)
    var pusat by mutableStateOf(Offset.Zero)
    val geserX = ScrollState(0)

    // Diisi DaftarHalaman saat diukur.
    var lebarViewport = 0
    var tinggiViewport = 0
    var atasPx = 0
    var kiriPx = 0
    var celahPx = 0f
    var lebarDasarPx = 0f

    /** Lebar baris (satu atau dua halaman) pada zoom sekarang. */
    fun lebarBarisPx() = lebarDasarPx * zoom

    fun tinggiBarisPx(baris: Int): Float = tata.tinggiBaris(baris, lebarBarisPx(), celahPx * zoom)

    fun lebarHalamanPx(h: Int): Float = tinggiBarisPx(tata.baris(h)) * tata.rasio(h)

    fun kiriHalamanPx(h: Int): Float = tata.kiriDiBaris(h, lebarBarisPx(), celahPx * zoom)

    /** Terapkan [cubit] ke tata letak; titik [pusat] tetap di bawah jari. */
    suspend fun terapkan(daftar: LazyListState) {
        val c = pusat
        val baru = (zoom * cubit).coerceIn(1f, ZOOM_MAKS)
        val faktor = baru / zoom
        if (abs(faktor - 1f) < 0.01f) {
            animate(cubit, 1f, animationSpec = tween(160)) { v, _ -> cubit = v }
            return
        }
        val item = daftar.layoutInfo.visibleItemsInfo.firstOrNull { c.y >= it.offset + atasPx && c.y < it.offset + atasPx + it.size }
            ?: daftar.layoutInfo.visibleItemsInfo.firstOrNull()
        val xKonten = geserX.value + c.x
        zoom = baru
        cubit = 1f
        if (item != null) {
            val phi = ((c.y - (item.offset + atasPx)) / item.size.coerceAtLeast(1)).coerceIn(0f, 1f)
            val atasLayar = c.y - phi * tinggiBarisPx(item.index)
            gulirKe(daftar, item.index, (atasPx - atasLayar).roundToInt())
        }
        withFrameNanos { } // tunggu lebar konten baru terukur
        geserX.scrollTo((((xKonten - kiriPx) * faktor) + kiriPx - c.x).roundToInt().coerceIn(0, geserX.maxValue))
    }

    /** Ketuk dua kali: perbesar 2,5× di titik ketuk, atau kembali ke lebar layar. */
    suspend fun ketukGanda(daftar: LazyListState, posisi: Offset) {
        val sasaran = if (zoom > 1.01f) 1f else 2.5f
        pusat = posisi
        animate(1f, sasaran / zoom, animationSpec = tween(180)) { v, _ -> cubit = v }
        terapkan(daftar)
    }

    /** Gulir agar [kotak] di [halaman] tampil di sepertiga atas layar. */
    suspend fun tunjukkan(daftar: LazyListState, halaman: Int, kotak: Kotak) {
        val sasaran = tinggiViewport * 0.3f
        val b = tata.baris(halaman)
        gulirKe(daftar, b, (atasPx + kotak.y0 * tinggiBarisPx(b) - sasaran).roundToInt())
        if (zoom > 1.01f) {
            val x = (kiriPx + kiriHalamanPx(halaman) + kotak.x0 * lebarHalamanPx(halaman) - lebarViewport * 0.15f).roundToInt()
            withFrameNanos { }
            geserX.scrollTo(x.coerceIn(0, geserX.maxValue))
        }
    }

    /** Baca keras: gulir hanya bila [kotak] keluar dari bagian tengah layar (tak tertutup kepala/kapsul). */
    suspend fun ikuti(daftar: LazyListState, halaman: Int, kotak: Kotak) {
        val r = kotakHalaman(daftar, halaman)
        if (r != null) {
            val y0 = r.top + kotak.y0 * r.height
            val y1 = r.top + kotak.y1 * r.height
            if (y0 >= atasPx && y1 <= tinggiViewport * 0.75f) return
        }
        tunjukkan(daftar, halaman, kotak)
    }

    /** Lompat ke [halaman]; [fy] = posisi vertikal tujuan (pecahan), -1 = awal halaman. */
    suspend fun lompat(daftar: LazyListState, halaman: Int, fy: Float = -1f) {
        val b = tata.baris(halaman.coerceIn(0, maxOf(0, tata.jumlah - 1)))
        gulirKe(daftar, b, if (fy <= 0f) 0 else (fy * tinggiBarisPx(b)).roundToInt())
    }

    /** Halaman pertama di baris teratas layar. */
    fun halamanAtas(daftar: LazyListState): Int = tata.halaman(daftar.firstVisibleItemIndex).first

    /** Posisi baca sekarang: halaman teratas + pecahan tingginya yang sudah lewat. */
    fun posisi(daftar: LazyListState): Pair<Int, Float> {
        val b = daftar.firstVisibleItemIndex
        val h = tata.halaman(b).first
        val tinggi = daftar.layoutInfo.visibleItemsInfo.firstOrNull { it.index == b }?.size ?: return h to 0f
        return h to (daftar.firstVisibleItemScrollOffset.toFloat() / tinggi.coerceAtLeast(1)).coerceIn(0f, 1f)
    }

    /** Titik layar → halaman + pecahan; null bila di luar halaman. */
    fun titik(daftar: LazyListState, posisi: Offset): TitikHalaman? {
        val item = daftar.layoutInfo.visibleItemsInfo
            .firstOrNull { posisi.y >= it.offset + atasPx && posisi.y < it.offset + atasPx + it.size } ?: return null
        val xBaris = posisi.x - (kiriPx - geserX.value)
        val fy = ((posisi.y - item.offset - atasPx) / item.size).coerceIn(0f, 1f)
        for (h in tata.halaman(item.index)) {
            val fx = (xBaris - kiriHalamanPx(h)) / lebarHalamanPx(h)
            if (fx in 0f..1f) return TitikHalaman(h, fx, fy)
        }
        return null
    }

    /** Halaman [h] di layar (piksel, tanpa skala cubit); null bila tak terlihat. */
    fun kotakHalaman(daftar: LazyListState, h: Int): Rect? {
        val item = daftar.layoutInfo.visibleItemsInfo.firstOrNull { it.index == tata.baris(h) } ?: return null
        val kiri = kiriPx - geserX.value + kiriHalamanPx(h)
        val atas = (item.offset + atasPx).toFloat()
        return Rect(kiri, atas, kiri + lebarHalamanPx(h), atas + item.size)
    }

    /** Titik layar → pecahan halaman [h] (boleh di luar 0–1, mis. goresan yang keluar tepi). */
    fun pecahanDi(daftar: LazyListState, posisi: Offset, h: Int): Offset? = kotakHalaman(daftar, h)?.let { r ->
        Offset((posisi.x - r.left) / r.width.coerceAtLeast(1f), (posisi.y - r.top) / r.height.coerceAtLeast(1f))
    }

    private suspend fun gulirKe(daftar: LazyListState, indeks: Int, geser: Int) {
        if (geser >= 0) {
            daftar.scrollToItem(indeks, geser)
        } else {
            daftar.scrollToItem(indeks, 0)
            daftar.scrollBy(geser.toFloat())
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DaftarHalaman(
    st: PembacaState,
    siap: Keadaan.Siap,
    daftar: LazyListState,
    kamera: Kamera,
    warna: WarnaHalaman,
    sorotanCari: Map<Int, List<Pair<Kotak, Boolean>>>,
    pilihan: Pilihan?,
    onKetuk: (TitikHalaman?) -> Unit,
    onPilihMulai: (TitikHalaman) -> Unit,
    onPilihSeret: (TitikHalaman) -> Unit,
    mode: ModeSentuh = ModeSentuh.BACA,
    /** Warna pilihan teks; saat menyetabilo = warna stabilo. */
    warnaPilih: Color = WARNA_PILIHAN,
    tertunda: List<Tertunda> = emptyList(),
    warnaGores: Color = Color.Black,
    tebalGoresPt: Float = TEBAL_PENA_PT,
    onGores: (Goresan) -> Unit = {},
    onHapusDi: (TitikHalaman, Float) -> Unit = { _, _ -> },
    onStabiloSelesai: () -> Unit = {},
    onStabiloBatal: () -> Unit = {},
    onTergambar: (halaman: Int, versi: Int) -> Unit = { _, _ -> },
    /** Kolom formulir yang sedang diisi: dibingkai amber. */
    fokus: Pair<Int, Kotak>? = null,
    /** Tanda redaksi per halaman (kotak hitam bergaris merah). */
    tandaRedaksi: Map<Int, List<Kotak>> = emptyMap(),
    /** Mode KOTAK: kotak baru selesai digambar di halaman. */
    onKotak: (Int, Kotak) -> Unit = { _, _ -> },
    /** Kotak yang sedang digambar = tempat tanda tangan digital (amber), bukan redaksi. */
    gayaKotakTtd: Boolean = false,
) {
    val kepadatan = LocalDensity.current
    val lingkup = rememberCoroutineScope()
    val ketuk by rememberUpdatedState(onKetuk)
    val pilihMulai by rememberUpdatedState(onPilihMulai)
    val pilihSeret by rememberUpdatedState(onPilihSeret)
    val gores by rememberUpdatedState(onGores)
    val kotakBaru by rememberUpdatedState(onKotak)
    val hapusDi by rememberUpdatedState(onHapusDi)
    val stabiloSelesai by rememberUpdatedState(onStabiloSelesai)
    val stabiloBatal by rememberUpdatedState(onStabiloBatal)
    val warnaGoresKini by rememberUpdatedState(warnaGores)
    val tebalGoresKini by rememberUpdatedState(tebalGoresPt)
    val atas = with(kepadatan) { WindowInsets.statusBarsIgnoringVisibility.getTop(this).toDp() } + 64.dp
    // Ruang di bawah halaman terakhir supaya tak tertutup kapsul alat.
    val bawah = with(kepadatan) { WindowInsets.navigationBarsIgnoringVisibility.getBottom(this).toDp() } + 104.dp
    val kertas = when (warna) {
        WarnaHalaman.ASLI -> Color.White
        WarnaHalaman.MALAM -> Color(0xFF1F1E1D)
        WarnaHalaman.SEPIA -> Color(0xFFFFF2D6)
    }
    val saring = remember(warna) { saringWarna(warna) }
    val ubin = remember { mutableStateMapOf<Int, Ubin>() }
    // Goresan yang sedang ditarik jari (belum dikirim ke mesin).
    var goresAktif by remember { mutableStateOf<Goresan?>(null) }
    var kotakAktif by remember { mutableStateOf<Pair<Int, Kotak>?>(null) }
    val menggambar = mode != ModeSentuh.BACA
    val bisaGulir = pilihan == null && !menggambar

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            // Dua jari dicegat di lintasan awal: cubit = zoom, geser = gulir (juga saat jari satu dipakai menggambar).
            .pointerInput(kamera) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var mencubit = false
                    do {
                        val peristiwa = awaitPointerEvent(PointerEventPass.Initial)
                        if (peristiwa.changes.count { it.pressed } >= 2) {
                            if (!mencubit) {
                                mencubit = true
                                kamera.pusat = peristiwa.calculateCentroid(useCurrent = false)
                                kamera.cubit = 1f
                            }
                            val cubitLama = kamera.cubit
                            kamera.cubit = (kamera.cubit * peristiwa.calculateZoom())
                                .coerceIn(0.8f / kamera.zoom, ZOOM_MAKS * 1.1f / kamera.zoom)
                            // Titik di bawah pusat jari ikut berpindah bersama jari.
                            val lama = peristiwa.calculateCentroid(useCurrent = false)
                            val kini = peristiwa.calculateCentroid(useCurrent = true)
                            if (lama.isSpecified && kini.isSpecified) {
                                val p = kamera.pusat
                                val dx = (lama.x - p.x) / cubitLama - (kini.x - p.x) / kamera.cubit
                                val dy = (lama.y - p.y) / cubitLama - (kini.y - p.y) / kamera.cubit
                                if (dy != 0f) daftar.dispatchRawDelta(dy)
                                if (dx != 0f) kamera.geserX.dispatchRawDelta(dx)
                            }
                            peristiwa.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (peristiwa.changes.any { it.pressed })
                    if (mencubit) lingkup.launch { kamera.terapkan(daftar) }
                }
            }
            .pointerInput(kamera) {
                detectTapGestures(
                    onTap = { posisi -> ketuk(kamera.titik(daftar, posisi)) },
                    onDoubleTap = { posisi -> lingkup.launch { kamera.ketukGanda(daftar, posisi) } },
                )
            }
            .pointerInput(kamera, mode) {
                when (mode) {
                    ModeSentuh.BACA -> seretPilihan(kamera, daftar, lingkup, langsung = false, { pilihMulai(it) }, { pilihSeret(it) }, {}, {})
                    // Stabilo: langsung seret di atas teks, tanpa tekan lama.
                    ModeSentuh.STABILO -> seretPilihan(kamera, daftar, lingkup, langsung = true, { pilihMulai(it) }, { pilihSeret(it) }, { stabiloSelesai() }, { stabiloBatal() })
                    // Redaksi: seret menggambar kotak di satu halaman.
                    ModeSentuh.KOTAK -> {
                        val sisiMin = 6.dp.toPx()
                        awaitEachGesture {
                            val turun = awaitFirstDown(requireUnconsumed = false)
                            val awal = kamera.titik(daftar, turun.position) ?: return@awaitEachGesture
                            val h = awal.halaman
                            var batal = false
                            while (true) {
                                val e = awaitPointerEvent()
                                if (e.changes.count { it.pressed } >= 2) {
                                    batal = true
                                    break
                                }
                                val c = e.changes.firstOrNull { it.id == turun.id }
                                if (c == null || !c.pressed) break
                                if (!c.positionChanged()) continue
                                c.consume()
                                kamera.pecahanDi(daftar, c.position, h)?.let { f ->
                                    val x = f.x.coerceIn(0f, 1f)
                                    val y = f.y.coerceIn(0f, 1f)
                                    kotakAktif = h to Kotak(min(awal.fx, x), min(awal.fy, y), max(awal.fx, x), max(awal.fy, y))
                                }
                            }
                            val k = kotakAktif?.second
                            kotakAktif = null
                            val lebarPx = kamera.lebarHalamanPx(h)
                            val tinggiPx = lebarPx / kamera.tata.rasio(h)
                            if (!batal && k != null && (k.x1 - k.x0) * lebarPx >= sisiMin && (k.y1 - k.y0) * tinggiPx >= sisiMin) kotakBaru(h, k)
                            if (batal) {
                                do {
                                    val e = awaitPointerEvent()
                                } while (e.changes.any { it.pressed })
                            }
                        }
                    }
                    ModeSentuh.PENA, ModeSentuh.HAPUS -> {
                        val jarakMin = 1.5.dp.toPx()
                        val radiusHapus = 12.dp.toPx()
                        awaitEachGesture {
                            val turun = awaitFirstDown(requireUnconsumed = false)
                            val awal = kamera.titik(daftar, turun.position) ?: return@awaitEachGesture
                            val h = awal.halaman
                            fun hapus(t: TitikHalaman) = hapusDi(t, radiusHapus / kamera.lebarHalamanPx(t.halaman).coerceAtLeast(1f))
                            val g = if (mode == ModeSentuh.PENA) {
                                Goresan(h, warnaGoresKini, tebalGoresKini).also {
                                    it.titik += Offset(awal.fx, awal.fy)
                                    goresAktif = it
                                }
                            } else {
                                hapus(awal)
                                null
                            }
                            var terakhir = turun.position
                            var batal = false
                            while (true) {
                                val e = awaitPointerEvent()
                                if (e.changes.count { it.pressed } >= 2) {
                                    batal = true
                                    break
                                }
                                val c = e.changes.firstOrNull { it.id == turun.id }
                                if (c == null || !c.pressed) break
                                if (!c.positionChanged()) continue
                                c.consume()
                                if (g != null) {
                                    if ((c.position - terakhir).getDistance() < jarakMin) continue
                                    terakhir = c.position
                                    kamera.pecahanDi(daftar, c.position, h)?.let { f ->
                                        g.titik += Offset(f.x.coerceIn(0f, 1f), f.y.coerceIn(0f, 1f))
                                    }
                                } else {
                                    kamera.titik(daftar, c.position)?.let(::hapus)
                                }
                            }
                            goresAktif = null
                            if (g != null && !batal) gores(g)
                            // Jari kedua datang: goresan dibuang; cubit/geser dua jari ditangani di atas.
                            if (batal) {
                                do {
                                    val e = awaitPointerEvent()
                                } while (e.changes.any { it.pressed })
                            }
                        }
                    }
                }
            },
    ) {
        val tata = kamera.tata
        val lebarDasarPx = with(kepadatan) { (maxWidth - 24.dp).toPx() }
        kamera.lebarViewport = constraints.maxWidth
        kamera.tinggiViewport = constraints.maxHeight
        kamera.atasPx = with(kepadatan) { atas.roundToPx() }
        kamera.kiriPx = with(kepadatan) { 12.dp.roundToPx() }
        kamera.celahPx = with(kepadatan) { CELAH_HALAMAN.toPx() }
        kamera.lebarDasarPx = lebarDasarPx
        val lebarBaris = with(kepadatan) { (lebarDasarPx * kamera.zoom).toDp() }
        val pembacaLayar = pembacaLayarAktif()

        // Ubin tajam untuk halaman yang terlihat, setelah zoom/gulir diam sebentar.
        LaunchedEffect(kamera, siap) {
            snapshotFlow {
                Pandangan(kamera.zoom, kamera.geserX.value, daftar.layoutInfo.visibleItemsInfo.map { Triple(it.index, it.offset, it.size) }, st.versi.toMap())
            }.collectLatest { (zoom, geser, terlihat, versi) ->
                if (zoom <= 1.05f) {
                    ubin.clear()
                    return@collectLatest
                }
                delay(140)
                val indeksTerlihat = HashSet<Int>()
                for ((b, offset, tinggiBaris) in terlihat) {
                    for (i in tata.halaman(b)) {
                        indeksTerlihat += i
                        val v = versi[i] ?: 0
                        val lebarHal = kamera.lebarHalamanPx(i).roundToInt()
                        val kiri = (kamera.kiriPx - geser + kamera.kiriHalamanPx(i)).roundToInt()
                        val atasHal = offset + kamera.atasPx
                        val x0 = max(0, -kiri)
                        val x1 = min(lebarHal, kamera.lebarViewport - kiri)
                        val y0 = max(0, -atasHal)
                        val y1 = min(tinggiBaris, kamera.tinggiViewport - atasHal)
                        if (x1 <= x0 || y1 <= y0) continue
                        val lama = ubin[i]
                        if (lama != null && lama.zoom == zoom && lama.versi == v && lama.x <= x0 && lama.y <= y0 && lama.x + lama.w >= x1 && lama.y + lama.h >= y1) continue
                        val gambar = st.renderUbin(i, lebarHal, tinggiBaris, x0, y0, x1 - x0, y1 - y0) ?: continue
                        ubin[i] = Ubin(gambar.asImageBitmap(), zoom, x0, y0, x1 - x0, y1 - y0, v)
                    }
                }
                ubin.keys.filter { it !in indeksTerlihat }.forEach { ubin.remove(it) }
            }
        }

        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = kamera.cubit
                    scaleY = kamera.cubit
                    transformOrigin = if (size.width > 0f && size.height > 0f) {
                        TransformOrigin(kamera.pusat.x / size.width, kamera.pusat.y / size.height)
                    } else {
                        TransformOrigin.Center
                    }
                },
        ) {
            LazyColumn(
                state = daftar,
                userScrollEnabled = bisaGulir,
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = atas, bottom = bawah),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxHeight()
                    .horizontalScroll(kamera.geserX, enabled = bisaGulir)
                    .width(lebarBaris + 24.dp),
            ) {
                items(tata.jumlahBaris, key = { it }) { b ->
                    val tinggiBaris = with(kepadatan) { kamera.tinggiBarisPx(b).toDp() }
                    Box(Modifier.width(lebarBaris).height(tinggiBaris)) {
                        for (i in tata.halaman(b)) {
                            val kiri = with(kepadatan) { kamera.kiriHalamanPx(i).toDp() }
                            val v = st.versi[i] ?: 0
                            Box(Modifier.offset(x = kiri).width(with(kepadatan) { kamera.lebarHalamanPx(i).toDp() }).fillMaxHeight()) {
                                SatuHalaman(
                                    st, i, tata.jumlah, pembacaLayar,
                                    lebarRender = (lebarDasarPx * kamera.lebarHalamanPx(i) / kamera.lebarBarisPx()).roundToInt(),
                                    versi = v,
                                    lebarPt = siap.ukuran.getOrNull(i)?.first ?: 612f,
                                    kertas = kertas,
                                    saring = saring,
                                    sorotan = sorotanCari[i],
                                    pilih = pilihan?.kotak?.get(i),
                                    warnaPilih = warnaPilih,
                                    tertunda = tertunda.filter { it.halaman == i },
                                    goresAktif = goresAktif?.takeIf { it.halaman == i },
                                    redaksi = tandaRedaksi[i],
                                    kotakAktif = kotakAktif?.takeIf { it.first == i }?.second,
                                    gayaKotakTtd = gayaKotakTtd,
                                    kotakFokus = fokus?.takeIf { it.first == i }?.second,
                                    ubin = ubin[i]?.takeIf { it.zoom == kamera.zoom && it.versi == v },
                                    onTergambar = onTergambar,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Keadaan yang menentukan ubin tajam mana yang perlu dirender. */
private data class Pandangan(val zoom: Float, val geser: Int, val terlihat: List<Triple<Int, Int, Int>>, val versi: Map<Int, Int>)

/**
 * Seret untuk memilih teks, boleh lintas halaman: jari di dekat tepi atas/bawah
 * membuat daftar bergulir sendiri. [langsung] = mulai begitu jari bergeser
 * (stabilo); bukan langsung = setelah tekan lama (memilih untuk disalin).
 */
private suspend fun PointerInputScope.seretPilihan(
    kamera: Kamera,
    daftar: LazyListState,
    lingkup: CoroutineScope,
    langsung: Boolean,
    onMulai: (TitikHalaman) -> Unit,
    onSeret: (TitikHalaman) -> Unit,
    onSelesai: () -> Unit,
    onBatal: () -> Unit,
) {
    var jari: Offset? = null
    var gulir: Job? = null
    val tepi = 88.dp.toPx()
    val lajuMaks = 22.dp.toPx()
    fun berhenti() {
        jari = null
        gulir?.cancel()
    }
    val mulai: (Offset) -> Unit = { posisi ->
        kamera.titik(daftar, posisi)?.let(onMulai)
        jari = posisi
        gulir?.cancel()
        gulir = lingkup.launch {
            while (true) {
                withFrameNanos { }
                val j = jari ?: break
                val atasZona = kamera.atasPx.toFloat()
                val bawahZona = kamera.tinggiViewport - tepi
                val laju = when {
                    j.y < atasZona -> -lajuMaks * ((atasZona - j.y) / atasZona).coerceIn(0.2f, 1f)
                    j.y > bawahZona -> lajuMaks * ((j.y - bawahZona) / tepi).coerceIn(0.2f, 1f)
                    else -> 0f
                }
                if (laju != 0f && daftar.scrollBy(laju) != 0f) kamera.titik(daftar, j)?.let(onSeret)
            }
        }
    }
    val seret: (PointerInputChange, Offset) -> Unit = { perubahan, _ ->
        perubahan.consume()
        jari = perubahan.position
        kamera.titik(daftar, perubahan.position)?.let(onSeret)
    }
    if (langsung) {
        detectDragGestures(
            onDragStart = mulai,
            onDragEnd = {
                berhenti()
                onSelesai()
            },
            onDragCancel = {
                berhenti()
                onBatal()
            },
            onDrag = seret,
        )
    } else {
        detectDragGesturesAfterLongPress(onDragStart = mulai, onDragEnd = { berhenti() }, onDragCancel = { berhenti() }, onDrag = seret)
    }
}

@Composable
private fun SatuHalaman(
    st: PembacaState,
    i: Int,
    jumlah: Int,
    pembacaLayar: Boolean,
    lebarRender: Int,
    versi: Int,
    lebarPt: Float,
    kertas: Color,
    saring: ColorFilter?,
    sorotan: List<Pair<Kotak, Boolean>>?,
    pilih: List<Kotak>?,
    warnaPilih: Color,
    tertunda: List<Tertunda>,
    goresAktif: Goresan?,
    kotakFokus: Kotak?,
    redaksi: List<Kotak>?,
    kotakAktif: Kotak?,
    gayaKotakTtd: Boolean,
    ubin: Ubin?,
    onTergambar: (Int, Int) -> Unit,
) {
    val kepadatan = LocalDensity.current
    val warnaCari = Lark.warna.aksen.copy(alpha = 0.35f)
    // Gambar lama tetap tampil sampai versi baru (mis. setelah anotasi) selesai dirender.
    val gambar by produceState<Pair<ImageBitmap, Int>?>(null, i, lebarRender, versi) {
        st.render(i, lebarRender)?.let { value = it.asImageBitmap() to versi }
    }
    val versiTergambar = gambar?.second ?: -1
    LaunchedEffect(versiTergambar) { if (versiTergambar >= 0) onTergambar(i, versiTergambar) }
    // Stabilo dipratinjau dengan campuran Multiply seperti hasil akhirnya; pilihan biasa transparan.
    val campurPilih = if (warnaPilih.alpha >= 0.99f) BlendMode.Multiply else BlendMode.SrcOver
    // TalkBack: halaman dibacakan sebagai "Halaman n dari m" lalu teksnya (hanya diambil bila TalkBack aktif).
    val label = stringResource(R.string.halaman_dari, i + 1, jumlah)
    val teks by produceState<String?>(null, i, pembacaLayar) {
        if (pembacaLayar) value = st.teksHalaman(i).trim().ifEmpty { null }
    }
    Box(
        Modifier
            .fillMaxSize()
            .semantics { contentDescription = listOfNotNull(label, teks).joinToString("\n") }
            .shadow(10.dp, RoundedCornerShape(2.dp))
            .background(kertas)
            .drawWithContent {
                drawContent()
                sorotan?.forEach { (k, aktif) -> gambarKotak(k, if (aktif) WARNA_CARI_AKTIF else warnaCari) }
                pilih?.forEach { gambarKotak(it, warnaPilih, campurPilih) }
                val skala = size.width / lebarPt.coerceAtLeast(1f)
                for (t in tertunda) {
                    if (t.versi <= versiTergambar) continue
                    when (t) {
                        is Goresan -> lukisGoresan(t.titik, t.warna, t.tebalPt * skala)
                        is SorotTertunda -> t.kotak.forEach { gambarKotak(it, t.warna, BlendMode.Multiply) }
                    }
                }
                goresAktif?.let { lukisGoresan(it.titik, it.warna, it.tebalPt * skala) }
                redaksi?.forEach { gambarTanda(it) }
                kotakAktif?.let { if (gayaKotakTtd) gambarTempatTtd(it) else gambarTanda(it) }
                kotakFokus?.let { k ->
                    val tebal = 2.dp.toPx()
                    drawRect(
                        WARNA_FOKUS,
                        topLeft = Offset(k.x0 * size.width - tebal, k.y0 * size.height - tebal),
                        size = Size((k.x1 - k.x0) * size.width + tebal * 2, (k.y1 - k.y0) * size.height + tebal * 2),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = tebal),
                    )
                }
            },
    ) {
        gambar?.let { (g, _) -> Image(g, contentDescription = null, contentScale = ContentScale.FillBounds, colorFilter = saring, modifier = Modifier.fillMaxSize()) }
        ubin?.let { u ->
            Image(
                u.gambar,
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                colorFilter = saring,
                modifier = Modifier
                    .offset { IntOffset(u.x, u.y) }
                    .size(with(kepadatan) { u.w.toDp() }, with(kepadatan) { u.h.toDp() }),
            )
        }
    }
}

/** TalkBack (atau pembaca layar lain) sedang menjelajah dengan sentuhan. */
@Composable
private fun pembacaLayarAktif(): Boolean {
    val context = LocalContext.current
    val am = remember(context) { context.getSystemService(AccessibilityManager::class.java) }
    var aktif by remember { mutableStateOf(am?.isTouchExplorationEnabled == true) }
    DisposableEffect(am) {
        val pantau = AccessibilityManager.TouchExplorationStateChangeListener { aktif = it }
        am?.addTouchExplorationStateChangeListener(pantau)
        onDispose { am?.removeTouchExplorationStateChangeListener(pantau) }
    }
    return aktif
}

private val CELAH_HALAMAN = 12.dp
private val WARNA_CARI_AKTIF = Color(0xFFFF8A00).copy(alpha = 0.55f)
val WARNA_PILIHAN = Color(0xFF3D7BFF).copy(alpha = 0.32f)
private val WARNA_FOKUS = Color(0xFFFFB020)

/** Tanda redaksi: hitam tembus pandang (teks di bawahnya masih terbaca sebelum diterapkan) bergaris merah. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.gambarTanda(k: Kotak) {
    val kiriAtas = Offset(k.x0 * size.width, k.y0 * size.height)
    val ukuran = Size((k.x1 - k.x0) * size.width, (k.y1 - k.y0) * size.height)
    drawRect(WARNA_TANDA, topLeft = kiriAtas, size = ukuran)
    drawRect(WARNA_TANDA_GARIS, topLeft = kiriAtas, size = ukuran, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx()))
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.gambarTempatTtd(k: Kotak) {
    val kiriAtas = Offset(k.x0 * size.width, k.y0 * size.height)
    val ukuran = Size((k.x1 - k.x0) * size.width, (k.y1 - k.y0) * size.height)
    drawRect(WARNA_FOKUS.copy(alpha = 0.18f), topLeft = kiriAtas, size = ukuran)
    drawRect(WARNA_FOKUS, topLeft = kiriAtas, size = ukuran, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx()))
}

private val WARNA_TANDA = Color.Black.copy(alpha = 0.55f)
private val WARNA_TANDA_GARIS = Color(0xFFF0475A)

private fun androidx.compose.ui.graphics.drawscope.DrawScope.gambarKotak(k: Kotak, warna: Color, campur: BlendMode = BlendMode.SrcOver) {
    drawRect(
        warna,
        topLeft = Offset(k.x0 * size.width, k.y0 * size.height),
        size = Size((k.x1 - k.x0) * size.width, (k.y1 - k.y0) * size.height),
        blendMode = campur,
    )
}

/** Malam: balik terang-gelap lalu putar rona 180° agar warna tetap dikenali; sepia: kertas hangat. */
fun saringWarna(warna: WarnaHalaman): ColorFilter? = when (warna) {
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
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Penggeser(daftar: LazyListState, tata: Tata) {
    val jumlah = tata.jumlahBaris
    val lingkup = rememberCoroutineScope()
    var seret by remember { mutableStateOf<Float?>(null) }
    val indeks by remember { derivedStateOf { daftar.firstVisibleItemIndex } }
    val kepadatan = LocalDensity.current
    val atas = with(kepadatan) { WindowInsets.statusBarsIgnoringVisibility.getTop(this).toDp() } + 96.dp
    val bawah = with(kepadatan) { WindowInsets.navigationBarsIgnoringVisibility.getBottom(this).toDp() } + 64.dp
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
        val labelPenggeser = stringResource(R.string.penggeser_halaman)
        val posisiPenggeser = stringResource(R.string.halaman_dari, tata.halaman(indeks).first + 1, tata.jumlah)
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .width(44.dp)
                .fillMaxHeight()
                .semantics {
                    contentDescription = labelPenggeser
                    stateDescription = posisiPenggeser
                    progressBarRangeInfo = ProgressBarRangeInfo(indeks.toFloat(), 0f..maxOf(1, jumlah - 1).toFloat())
                    setProgress { nilai ->
                        lingkup.launch { daftar.scrollToItem(nilai.roundToInt().coerceIn(0, maxOf(0, jumlah - 1))) }
                        true
                    }
                }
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
                Text("${tata.halaman(indeks).first + 1}", style = Huruf.tombol, color = Lark.warna.teks)
            }
        }
    }
}
