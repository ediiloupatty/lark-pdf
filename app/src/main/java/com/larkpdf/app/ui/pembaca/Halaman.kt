package com.larkpdf.app.ui.pembaca

import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.stopScroll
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
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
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
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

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
 * seperti buku. Halaman sebaris disamakan tingginya. [kananKeKiri] = buku Arab/Ibrani/manga:
 * halaman berikut di sebelah kiri, jadi 2–3 tampil sebagai 3 | 2.
 */
@Stable
class Tata(private val ukuran: List<Pair<Float, Float>>, val ganda: Boolean, val kananKeKiri: Boolean = false) {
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

    /** Halaman sebaris yang tampil di sebelah kiri [h]. */
    fun diKiri(h: Int): IntRange {
        val r = halaman(baris(h))
        return if (kananKeKiri) (h + 1)..r.last else r.first until h
    }

    /** Kiri halaman [h] di dalam barisnya, px. */
    fun kiriDiBaris(h: Int, lebar: Float, celah: Float): Float {
        val b = baris(h)
        val tinggi = tinggiBaris(b, lebar, celah)
        val r = halaman(b)
        val lebarIsi = r.sumOf { (tinggi * rasio(it)).toDouble() }.toFloat() + celah * (r.count() - 1)
        var x = (lebar - lebarIsi) / 2
        for (k in diKiri(h)) x += tinggi * rasio(k) + celah
        return x
    }
}

/**
 * Zoom = lebar baris di tata letak (bukan sekadar gambar diperbesar): halaman
 * benar-benar diukur ulang, digulir dua arah, dan bagian yang terlihat dirender
 * ulang tajam. Selama jari mencubit, gambar diskalakan sementara ([cubit]) lalu
 * diterapkan ke tata letak saat jari diangkat, dengan titik di bawah jari tetap.
 *
 * [perHalaman]: tiap baris setinggi layar dan halamannya muat utuh di tengah; tanpa zoom,
 * gulir diganti geser mendatar satu halaman ([geserHalaman]). Diperbesar = digulir bebas
 * seperti biasa, lalu kembali pas satu halaman begitu zoom kembali 1×.
 */
@Stable
class Kamera(val tata: Tata, zoomAwal: Float = 1f, val perHalaman: Boolean = false) {
    var zoom by mutableFloatStateOf(zoomAwal.coerceIn(1f, ZOOM_MAKS))
        private set
    var cubit by mutableFloatStateOf(1f)
    var pusat by mutableStateOf(Offset.Zero)
    val geserX = ScrollState(0)

    /**
     * Geser jari selagi mencubit yang tak bisa digulir (mis. mendatar pada 1×, atau melewati tepi dokumen), px tata letak:
     * ditampilkan sebagai translasi lapisan, lalu ikut dihitung saat zoom diterapkan.
     */
    var sisaCubit by mutableStateOf(Offset.Zero)
        private set

    /**
     * Geser mendatar yang dituju zoom baru selagi batas gulirnya belum terukur (px); isi digeser
     * lewat lapisan sampai [geserX] bisa mencapainya. null = tak ada.
     */
    var geserTertunda by mutableStateOf<Float?>(null)
        private set

    /** Per halaman: jarak geser jari mendatar (px) selagi berpindah; halaman tetangga tampil di sisi itu. */
    var geserHalaman by mutableFloatStateOf(0f)
        private set

    // Diisi DaftarHalaman saat diukur.
    var lebarViewport = 0
    var tinggiViewport = 0
    var atasPx = 0
    var kiriPx = 0
    var celahPx = 0f
    var lebarDasarPx = 0f

    /** Per halaman: jarak halaman ke tepi atas/bawah layar. */
    var tepiPx = 0f

    /** Per halaman tanpa zoom: satu baris per layar, pindah dengan geser mendatar. */
    val berhalaman: Boolean get() = perHalaman && zoom <= 1.01f

    /** Sisi layar halaman berikutnya saat dibalik mendatar: +1 kanan, −1 kiri (PDF kanan-ke-kiri). */
    val sisiBerikut: Int get() = if (tata.kananKeKiri) -1 else 1

    /** Lebar baris (satu atau dua halaman) pada zoom sekarang. */
    fun lebarBarisPx() = lebarDasarPx * zoom

    /** Per halaman: pengecil agar baris [b] muat setinggi layar pada zoom 1 (≤ 1); gulir kontinu = 1. */
    private fun skalaMuat(b: Int): Float {
        if (!perHalaman) return 1f
        val tinggi = tata.tinggiBaris(b, lebarDasarPx, celahPx)
        val ruang = tinggiViewport - 2 * tepiPx
        return if (tinggi <= 0f || ruang <= 0f) 1f else min(1f, ruang / tinggi)
    }

    private fun celahBarisPx(b: Int) = celahPx * zoom * skalaMuat(b)

    /** Tinggi halaman di baris [b]. */
    fun tinggiHalamanPx(b: Int): Float = tata.tinggiBaris(b, lebarBarisPx() * skalaMuat(b), celahBarisPx(b))

    /** Tinggi baris di daftar: setinggi halamannya; per halaman paling tidak setinggi layar. */
    fun tinggiBarisPx(baris: Int): Float {
        val h = tinggiHalamanPx(baris)
        return if (perHalaman) max(tinggiViewport.toFloat(), h + 2 * tepiPx * zoom) else h
    }

    /** Atas halaman di dalam barisnya: per halaman di tengah, gulir kontinu = 0. */
    fun atasDiBarisPx(b: Int): Float = if (perHalaman) (tinggiBarisPx(b) - tinggiHalamanPx(b)) / 2 else 0f

    fun lebarHalamanPx(h: Int): Float = tinggiHalamanPx(tata.baris(h)) * tata.rasio(h)

    /** Kiri halaman [h] di barisnya; isi baris di tengah. */
    fun kiriHalamanPx(h: Int): Float {
        val b = tata.baris(h)
        val tinggi = tinggiHalamanPx(b)
        val celah = celahBarisPx(b)
        val r = tata.halaman(b)
        val lebarIsi = r.sumOf { (tinggi * tata.rasio(it)).toDouble() }.toFloat() + celah * (r.count() - 1)
        var x = (lebarBarisPx() - lebarIsi) / 2
        for (k in tata.diKiri(h)) x += tinggi * tata.rasio(k) + celah
        return x
    }

    /** Lebar render halaman [h] pada zoom 1 (kunci cache gambarnya). */
    fun lebarRender(h: Int): Int = (lebarDasarPx * lebarHalamanPx(h) / lebarBarisPx().coerceAtLeast(1f)).roundToInt()

    /** Cubit mulai: skala dari [titik], tanpa sisa geser. */
    fun mulaiCubit(titik: Offset) {
        pusat = titik
        cubit = 1f
        sisaCubit = Offset.Zero
    }

    /** Jari bergeser [delta] px tata letak selagi mencubit: digulir sejauh bisa, sisanya ditampilkan sebagai translasi. */
    fun geserCubit(daftar: LazyListState, delta: Offset) {
        val dy = if (delta.y != 0f) delta.y - daftar.dispatchRawDelta(delta.y) else 0f
        val dx = if (delta.x != 0f) delta.x - geserX.dispatchRawDelta(delta.x) else 0f
        if (dx != 0f || dy != 0f) sisaCubit += Offset(dx, dy)
    }

    /**
     * Terapkan [cubit] ke tata letak; titik isi di bawah [pusat] tetap di bawah jari. Zoom, gulir tegak, dan
     * posisi mendatar berganti di bingkai yang sama: selama batas gulir mendatar baru belum terukur,
     * isi digeser lewat [geserTertunda] (tanpa ini posisi terpotong ke batas zoom lama).
     */
    suspend fun terapkan(daftar: LazyListState) {
        // Lontaran yang masih berjalan dihentikan dulu: posisi dihitung dari tata letak yang diam.
        daftar.stopScroll(MutatePriority.PreventUserInput)
        geserX.stopScroll(MutatePriority.PreventUserInput)
        val c = pusat
        val sisa = sisaCubit
        val baru = (zoom * cubit).coerceIn(1f, ZOOM_MAKS)
        val faktor = baru / zoom
        if (abs(faktor - 1f) < 0.01f) {
            // Zoom tetap: skala dan geser yang melewati tepi kembali bersama.
            val c0 = cubit
            animate(0f, 1f, animationSpec = tween(160)) { p, _ ->
                cubit = c0 + (1f - c0) * p
                sisaCubit = sisa * (1f - p)
            }
            if (berhalaman) jepret(daftar)
            return
        }
        // Titik tata letak (sebelum zoom) yang tampil di bawah pusat jari.
        val x = c.x + sisa.x
        val y = c.y + sisa.y
        val terlihat = daftar.layoutInfo.visibleItemsInfo
        val item = terlihat.firstOrNull { y >= it.offset + atasPx && y < it.offset + atasPx + it.size }
            ?: terlihat.minByOrNull { abs(it.offset + atasPx + it.size / 2f - y) }
        // Posisi dalam halaman dihitung dari halamannya (per halaman: halaman di tengah baris yang lebih tinggi).
        val fy = item?.let { (y - (it.offset + atasPx + atasDiBarisPx(it.index))) / tinggiHalamanPx(it.index).coerceAtLeast(1f) }
        val maksBaru = max(0f, lebarDasarPx * baru + 2 * kiriPx - lebarViewport)
        val sasaranX = ((geserX.value + x - kiriPx) * faktor + kiriPx - c.x).coerceIn(0f, maksBaru)
        val infoLama = daftar.layoutInfo
        geserTertunda = sasaranX
        zoom = baru
        cubit = 1f
        sisaCubit = Offset.Zero
        if (item != null && fy != null) {
            val b = item.index
            val atasBaris = c.y - fy * tinggiHalamanPx(b) - atasDiBarisPx(b)
            // Diminta untuk pengukuran berikut, bukan digulir sekarang. Gulir langsung (scrollToItem) mengukur ulang
            // daftar saat itu juga dengan tinggi baris zoom LAMA (anak daftar belum tahu zoom berganti): geser yang
            // lebih panjang dari tinggi lama dilimpahkan ke baris sesudahnya, lalu isi melompat ke halaman lain
            // begitu tinggi baru terukur. Pengukuran berikut sudah memakai zoom baru, di bingkai yang sama.
            val (i, g) = posisiDaftar(daftar, b, (atasPx - atasBaris).roundToInt())
            daftar.requestScrollToItem(i, g)
        }
        withContext(NonCancellable) {
            val bulat = sasaranX.roundToInt()
            val maksLama = geserX.maxValue
            // Batas baru terukur pada tata letak berikutnya; zoom keluar: batas lama sudah cukup.
            if (bulat > maksLama) withTimeoutOrNull(500) { snapshotFlow { geserX.maxValue }.first { it >= bulat || it != maksLama } }
            geserX.scrollTo(bulat)
            geserTertunda = null
        }
        if (berhalaman) {
            // Jepret menilai baris dari tata letak zoom baru, bukan yang terakhir terukur sebelum zoom berganti.
            if (daftar.layoutInfo === infoLama) withTimeoutOrNull(500) { snapshotFlow { daftar.layoutInfo }.first { it !== infoLama } }
            jepret(daftar)
        }
    }

    /** Per halaman tanpa zoom: baris yang paling banyak terlihat ditaruh pas satu layar. */
    suspend fun jepret(daftar: LazyListState) {
        val info = daftar.layoutInfo.visibleItemsInfo
        val terbaik = info.maxByOrNull { min(it.offset + it.size, tinggiViewport) - max(it.offset, 0) } ?: return
        if (terbaik.index == daftar.firstVisibleItemIndex && daftar.firstVisibleItemScrollOffset == 0) return
        daftar.animateScrollToItem(terbaik.index)
    }

    /** Baris tetangga di [sisi] layar (+1 kanan, −1 kiri) dari baris [b]. */
    fun barisDiSisi(b: Int, sisi: Int): Int = b + sisi * sisiBerikut

    /** Per halaman: jari menggeser halaman mendatar; di halaman pertama/terakhir tertahan. */
    fun seretHalaman(daftar: LazyListState, dx: Float) {
        val baru = geserHalaman + dx
        // Digeser ke kanan = tetangga di kiri masuk, dan sebaliknya.
        val mentok = baru != 0f && barisDiSisi(daftar.firstVisibleItemIndex, if (baru > 0f) -1 else 1) !in 0 until tata.jumlahBaris
        val lebar = lebarViewport.toFloat()
        geserHalaman = (if (mentok) geserHalaman + dx * TAHANAN_TEPI else baru).coerceIn(-lebar, lebar)
    }

    /** Jari diangkat: lanjut ke tetangga bila digeser cukup jauh atau cukup cepat ([laju] px/dtk), selain itu kembali. */
    suspend fun lepasHalaman(daftar: LazyListState, laju: Float, ambangLaju: Float) {
        val lebar = lebarViewport.toFloat()
        // Sisi tetangga yang dituju: digeser ke kiri = tetangga kanan.
        val sisi = when {
            laju <= -ambangLaju -> 1
            laju >= ambangLaju -> -1
            geserHalaman < -lebar * AMBANG_BALIK -> 1
            geserHalaman > lebar * AMBANG_BALIK -> -1
            else -> 0
        }
        balikHalaman(daftar, sisi * sisiBerikut)
    }

    /** Pindah satu baris ke [arah] (+1 berikutnya, −1 sebelumnya) dengan geser mendatar; 0 = kembali di tempat. */
    suspend fun balikHalaman(daftar: LazyListState, arah: Int) {
        val ke = daftar.firstVisibleItemIndex + arah
        if (arah == 0 || ke !in 0 until tata.jumlahBaris) {
            animate(geserHalaman, 0f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) { v, _ -> geserHalaman = v }
            return
        }
        // Halaman kini meluncur menjauhi sisi tetangga yang masuk.
        animate(geserHalaman, -arah * sisiBerikut * lebarViewport.toFloat(), animationSpec = tween(220, easing = FastOutSlowInEasing)) { v, _ -> geserHalaman = v }
        // Tetangga yang sudah di tengah layar kini jadi baris daftar itu sendiri, di bingkai yang sama.
        withContext(NonCancellable) {
            daftar.scrollToItem(ke)
            geserHalaman = 0f
        }
    }

    /** Ketuk dua kali: perbesar 2,5× di titik ketuk, atau kembali ke lebar layar. */
    suspend fun ketukGanda(daftar: LazyListState, posisi: Offset) {
        val sasaran = if (zoom > 1.01f) 1f else 2.5f
        pusat = posisi
        animate(1f, sasaran / zoom, animationSpec = tween(180)) { v, _ -> cubit = v }
        terapkan(daftar)
    }

    /** Papan ketik (Ctrl +/−/0): zoom ke [sasaran] dengan titik layar [titik] tetap. */
    suspend fun zoomKe(daftar: LazyListState, sasaran: Float, titik: Offset) {
        val s = sasaran.coerceIn(1f, ZOOM_MAKS)
        if (abs(s - zoom) < 0.01f || menerapkan) return
        pusat = titik
        animate(1f, s / zoom, animationSpec = tween(140)) { v, _ -> cubit = v }
        terapkan(daftar)
    }

    private var jedaRoda: Job? = null
    private var menerapkan = false

    /**
     * Roda tetikus + Ctrl: halaman langsung diskalakan di layar mengitari kursor, lalu diterapkan ke
     * tata letak setelah roda diam sebentar (tata letak ulang per klik roda terlalu berat).
     */
    fun cubitRoda(lingkup: CoroutineScope, daftar: LazyListState, faktor: Float, titik: Offset) {
        if (menerapkan) return
        if (cubit == 1f) pusat = titik
        cubit = (cubit * faktor).coerceIn(1f / zoom, ZOOM_MAKS / zoom)
        jedaRoda?.cancel()
        jedaRoda = lingkup.launch {
            delay(JEDA_RODA_MS)
            menerapkan = true
            try {
                withContext(NonCancellable) { terapkan(daftar) }
            } finally {
                menerapkan = false
            }
        }
    }

    /** Papan ketik: gulir [dy] px; per halaman tanpa zoom = halaman berikut/sebelumnya. */
    suspend fun gulirTombol(daftar: LazyListState, dy: Float) {
        if (berhalaman) {
            balikHalaman(daftar, if (dy > 0f) 1 else -1)
        } else {
            daftar.animateScrollBy(dy, tween(DURASI_GULIR_TOMBOL))
        }
    }

    /** Papan ketik: geser mendatar [dx] px (hanya bermakna saat diperbesar). */
    suspend fun geserTombol(dx: Float) {
        geserX.animateScrollBy(dx, tween(DURASI_GULIR_TOMBOL))
    }

    /** Satu layar ke [arah] (PageDown/PageUp, Spasi): sisakan sedikit isi lama supaya tetap nyambung saat dibaca. */
    suspend fun layarTombol(daftar: LazyListState, arah: Int) {
        gulirTombol(daftar, arah * (tinggiViewport - atasPx) * 0.88f)
    }

    /** Gulir agar [kotak] di [halaman] tampil di sepertiga atas layar (per halaman: halamannya saja). */
    suspend fun tunjukkan(daftar: LazyListState, halaman: Int, kotak: Kotak) {
        val b = tata.baris(halaman)
        if (berhalaman) {
            if (daftar.firstVisibleItemIndex != b || daftar.firstVisibleItemScrollOffset != 0) daftar.scrollToItem(b)
            return
        }
        val sasaran = tinggiViewport * 0.3f
        gulirKe(daftar, b, (atasPx + atasDiBarisPx(b) + kotak.y0 * tinggiHalamanPx(b) - sasaran).roundToInt())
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
        if (berhalaman) {
            daftar.scrollToItem(b)
            return
        }
        gulirKe(daftar, b, if (fy <= 0f) 0 else (atasDiBarisPx(b) + fy * tinggiHalamanPx(b)).roundToInt())
    }

    // Penggeser: jarak awal tiap baris dari awal isi daftar, dihitung ulang hanya bila ukurannya berubah.
    private var petaAwal = FloatArray(0)
    private var petaZoom = -1f
    private var petaLebar = -1f
    private var petaTinggi = -1
    private var petaJarak = -1f

    /**
     * Jarak awal tiap baris dari awal isi daftar (px, tanpa padding); elemen terakhir = panjang seluruh isi.
     * [jarak] = celah antarbaris daftar. Tinggi baris dibulatkan seperti saat diukur.
     */
    fun petaBaris(jarak: Float): FloatArray {
        val n = tata.jumlahBaris
        if (petaAwal.size != n + 1 || petaZoom != zoom || petaLebar != lebarDasarPx || petaTinggi != tinggiViewport || petaJarak != jarak) {
            val a = FloatArray(n + 1)
            for (b in 0 until n) a[b + 1] = a[b] + tinggiBarisPx(b).roundToInt() + if (b < n - 1) jarak else 0f
            petaAwal = a
            petaZoom = zoom
            petaLebar = lebarDasarPx
            petaTinggi = tinggiViewport
            petaJarak = jarak
        }
        return petaAwal
    }

    /** Baris di jarak [s] px dari awal isi + sisa jarak di dalamnya. */
    fun barisDiJarak(peta: FloatArray, s: Float): Pair<Int, Int> {
        val n = peta.size - 1
        if (n <= 0) return 0 to 0
        var lo = 0
        var hi = n - 1
        while (lo < hi) {
            val m = (lo + hi + 1) / 2
            if (peta[m] <= s) lo = m else hi = m - 1
        }
        return lo to (s - peta[lo]).roundToInt().coerceAtLeast(0)
    }

    /** Batas gulir daftar (px): panjang isi + padding − tinggi layar. */
    private fun gulirMaks(daftar: LazyListState, peta: FloatArray): Float {
        val info = daftar.layoutInfo
        return peta.last() + info.beforeContentPadding + info.afterContentPadding - info.viewportSize.height
    }

    /** Posisi gulir sebagai pecahan 0–1 seluruh dokumen, per piksel (bukan per halaman). */
    fun pecahanGulir(daftar: LazyListState): Float {
        if (!daftar.canScrollForward) return if (daftar.canScrollBackward) 1f else 0f
        val peta = petaBaris(daftar.layoutInfo.mainAxisItemSpacing.toFloat())
        val maks = gulirMaks(daftar, peta)
        val i = daftar.firstVisibleItemIndex
        if (maks <= 0f || i !in 0 until tata.jumlahBaris) return 0f
        return ((peta[i] + daftar.firstVisibleItemScrollOffset) / maks).coerceIn(0f, 1f)
    }

    /** Penggeser diseret ke pecahan [f]: gulir tepat ke titik itu; per halaman = halaman terdekat. */
    suspend fun gulirKePecahan(daftar: LazyListState, f: Float) {
        val n = tata.jumlahBaris
        if (n == 0) return
        if (berhalaman) {
            daftar.scrollToItem((f * (n - 1)).roundToInt().coerceIn(0, n - 1))
            return
        }
        val peta = petaBaris(daftar.layoutInfo.mainAxisItemSpacing.toFloat())
        val (b, sisa) = barisDiJarak(peta, f.coerceIn(0f, 1f) * gulirMaks(daftar, peta).coerceAtLeast(0f))
        daftar.scrollToItem(b, sisa)
    }

    /** Halaman pertama di baris teratas layar. */
    fun halamanAtas(daftar: LazyListState): Int = tata.halaman(daftar.firstVisibleItemIndex).first

    /** Posisi baca sekarang: halaman teratas + pecahan tingginya yang sudah lewat. */
    fun posisi(daftar: LazyListState): Pair<Int, Float> {
        val b = daftar.firstVisibleItemIndex
        val h = tata.halaman(b).first
        if (berhalaman) return h to 0f
        val tinggi = if (perHalaman) {
            tinggiHalamanPx(b).roundToInt()
        } else {
            daftar.layoutInfo.visibleItemsInfo.firstOrNull { it.index == b }?.size ?: return h to 0f
        }
        val lewat = daftar.firstVisibleItemScrollOffset - atasDiBarisPx(b)
        return h to (lewat / tinggi.coerceAtLeast(1)).coerceIn(0f, 1f)
    }

    /** Titik layar → halaman + pecahan; null bila di luar halaman. */
    fun titik(daftar: LazyListState, posisi: Offset): TitikHalaman? {
        val item = daftar.layoutInfo.visibleItemsInfo
            .firstOrNull { posisi.y >= it.offset + atasPx && posisi.y < it.offset + atasPx + it.size } ?: return null
        val xBaris = posisi.x - (kiriPx - geserX.value)
        // Per halaman, baris lebih tinggi dari halamannya: ruang di atas/bawahnya bukan halaman.
        val atasHal = item.offset + atasPx + atasDiBarisPx(item.index)
        val tinggiHal = if (perHalaman) tinggiHalamanPx(item.index) else item.size.toFloat()
        val fyMentah = (posisi.y - atasHal) / tinggiHal.coerceAtLeast(1f)
        if (perHalaman && fyMentah !in 0f..1f) return null
        val fy = fyMentah.coerceIn(0f, 1f)
        for (h in tata.halaman(item.index)) {
            val fx = (xBaris - kiriHalamanPx(h)) / lebarHalamanPx(h)
            if (fx in 0f..1f) return TitikHalaman(h, fx, fy)
        }
        return null
    }

    /** Halaman [h] di layar (piksel, tanpa skala cubit); null bila tak terlihat. */
    fun kotakHalaman(daftar: LazyListState, h: Int): Rect? {
        val b = tata.baris(h)
        val item = daftar.layoutInfo.visibleItemsInfo.firstOrNull { it.index == b } ?: return null
        val kiri = kiriPx - geserX.value + kiriHalamanPx(h)
        val atas = item.offset + atasPx + atasDiBarisPx(b)
        val tinggi = if (perHalaman) tinggiHalamanPx(b) else item.size.toFloat()
        return Rect(kiri, atas, kiri + lebarHalamanPx(h), atas + tinggi)
    }

    /** Titik layar → pecahan halaman [h] (boleh di luar 0–1, mis. goresan yang keluar tepi). */
    fun pecahanDi(daftar: LazyListState, posisi: Offset, h: Int): Offset? = kotakHalaman(daftar, h)?.let { r ->
        Offset((posisi.x - r.left) / r.width.coerceAtLeast(1f), (posisi.y - r.top) / r.height.coerceAtLeast(1f))
    }

    private suspend fun gulirKe(daftar: LazyListState, indeks: Int, geser: Int) {
        val (i, g) = posisiDaftar(daftar, indeks, geser)
        daftar.scrollToItem(i, g)
    }

    /**
     * Baris [indeks] digeser [geser] px dari atas daftar, sebagai (baris pertama terlihat, geser ≥ 0).
     * Geser negatif = baris sebelumnya ikut tampil; tingginya dari zoom sekarang, bukan dari ukuran
     * terakhir daftar (yang bisa masih zoom lama).
     */
    private fun posisiDaftar(daftar: LazyListState, indeks: Int, geser: Int): Pair<Int, Int> {
        val jarak = daftar.layoutInfo.mainAxisItemSpacing
        var i = indeks
        var g = geser
        while (g < 0 && i > 0) {
            i--
            g += tinggiBarisPx(i).roundToInt() + jarak
        }
        return i to max(0, g)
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
    /** Mode BENTUK: bentuk yang ditarik dan warnanya; [onBentuk] = bentuk selesai ditarik. */
    jenisBentuk: JenisBentuk = JenisBentuk.PANAH,
    warnaBentuk: Color = Color.Red,
    onBentuk: (BentukTertunda) -> Unit = {},
    /** Penghapus di titik; radius pecahan lebar halaman; sapuan = pengenal jari (satu langkah urung). */
    onHapusDi: (TitikHalaman, Float, Long) -> Unit = { _, _, _ -> },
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
    /** Dicubit mengecil saat tak diperbesar: buka kisi semua halaman. */
    onCubitKeluar: () -> Unit = {},
    /** Stylus terakhir & jenis penunjuk yang terakhir menekan (telapak tangan, klik dua kali tetikus). */
    penunjuk: PelacakPenunjuk = remember { PelacakPenunjuk() },
    /** Ujung penghapus / tombol samping stylus menghapus anotasi (di mode pena, stabilo, bentuk, dan baca). */
    hapusStylus: Boolean = false,
    /** Edit gambar: gambar terpilih di halaman [Pair.first]; digeser/ditarik pojoknya ([onGeserGambar], lalu [onLepasGambar]). */
    gambarPilih: Pair<Int, TampilGambar>? = null,
    onGeserGambar: (Letak) -> Unit = {},
    onLepasGambar: (Letak) -> Unit = {},
    /** Kursor tetikus: bentuk teks di mana-mana (Edit teks) / tangan di atas gambar (Edit gambar). */
    kursorTeks: Boolean = false,
    kursorGambar: Boolean = false,
    /** Klik kanan tetikus, atau stylus bertombol diketuk di mode baca: titik halaman (null = di luar) + titik layar. */
    onKlikKanan: (TitikHalaman?, Offset) -> Unit = { _, _ -> },
    /** Halaman ditekan (penunjuk apa pun): pembaca mengambil fokus papan ketik. */
    onTekan: () -> Unit = {},
) {
    val kepadatan = LocalDensity.current
    val context = LocalContext.current
    val lingkup = rememberCoroutineScope()
    val cubitKeluar by rememberUpdatedState(onCubitKeluar)
    val menuKlikKanan by rememberUpdatedState(onKlikKanan)
    val tekan by rememberUpdatedState(onTekan)
    val geserGambar by rememberUpdatedState(onGeserGambar)
    val lepasGambar by rememberUpdatedState(onLepasGambar)
    val gambarKini by rememberUpdatedState(gambarPilih)
    val modeKini by rememberUpdatedState(mode)
    val kursorTeksKini by rememberUpdatedState(kursorTeks)
    val kursorGambarKini by rememberUpdatedState(kursorGambar)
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
    val jenisBentukKini by rememberUpdatedState(jenisBentuk)
    val warnaBentukKini by rememberUpdatedState(warnaBentuk)
    val bentukBaru by rememberUpdatedState(onBentuk)
    val atas = with(kepadatan) { WindowInsets.statusBarsIgnoringVisibility.getTop(this).toDp() } + 64.dp
    // Ruang di bawah halaman terakhir supaya tak tertutup kapsul alat.
    val bawah = with(kepadatan) { WindowInsets.navigationBarsIgnoringVisibility.getBottom(this).toDp() } + 104.dp
    val kertas = warnaKertas(warna)
    val saring = remember(warna) { saringWarna(warna) }
    val ubin = remember { mutableStateMapOf<Int, Ubin>() }
    // Goresan yang sedang ditarik jari (belum dikirim ke mesin).
    var goresAktif by remember { mutableStateOf<Goresan?>(null) }
    var kotakAktif by remember { mutableStateOf<Pair<Int, Kotak>?>(null) }
    var bentukAktif by remember { mutableStateOf<BentukTertunda?>(null) }
    val menggambar = mode != ModeSentuh.BACA
    val bisaGulir = pilihan == null && !menggambar
    val bisaGeserHalaman by rememberUpdatedState(bisaGulir)
    var ikon by remember { mutableStateOf(PointerIcon.Default) }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .pointerHoverIcon(ikon)
            // Tetikus & stylus, dicegat paling awal: roda (gulir, Ctrl = zoom), kursor, klik kanan, stylus yang dekat.
            .pointerInput(kamera) {
                val konfigurasi = android.view.ViewConfiguration.get(context)
                val faktorTegak = konfigurasi.scaledVerticalScrollFactor
                val faktorDatar = konfigurasi.scaledHorizontalScrollFactor
                val radiusPojok = RADIUS_POJOK.toPx()
                // Dibuat sekali: ikon yang sama = state tak berubah = tak ada rekomposisi tiap gerak tetikus.
                val ikonPegang = PointerIcon(android.view.PointerIcon.TYPE_GRAB)
                val ikonMiringKiri = PointerIcon(android.view.PointerIcon.TYPE_TOP_LEFT_DIAGONAL_DOUBLE_ARROW)
                val ikonMiringKanan = PointerIcon(android.view.PointerIcon.TYPE_TOP_RIGHT_DIAGONAL_DOUBLE_ARROW)
                var tumpukRoda = 0f
                var membalik = false
                fun ikonDi(posisi: Offset): PointerIcon {
                    when (modeKini) {
                        ModeSentuh.PENA, ModeSentuh.HAPUS, ModeSentuh.BENTUK, ModeSentuh.KOTAK -> return PointerIcon.Crosshair
                        ModeSentuh.STABILO -> return PointerIcon.Text
                        ModeSentuh.BACA -> Unit
                    }
                    val t = kamera.titik(daftar, posisi) ?: return PointerIcon.Default
                    if (kursorGambarKini) {
                        val g = gambarKini
                        val kotak = g?.let { kamera.kotakHalaman(daftar, it.first) }
                        if (g != null && kotak != null && g.first == t.halaman) {
                            pojokDi(g.second.letak, kotak, posisi, radiusPojok)?.let { p ->
                                // Panah miring searah diagonal pojok itu di layar.
                                val o = g.second.letak.pojok(p) - g.second.letak.pusat
                                return if (o.x * o.y > 0f) ikonMiringKiri else ikonMiringKanan
                            }
                            if (g.second.letak.berisi(Offset(t.fx, t.fy), kamera.tata.rasio(t.halaman))) return ikonPegang
                        }
                        val daftarGambar = st.gambarTersimpan(t.halaman)
                        if (daftarGambar == null) lingkup.launch { st.muatGambar(t.halaman) }
                        val r = kamera.tata.rasio(t.halaman)
                        return if (daftarGambar?.any { Letak.dari(it.sudut).berisi(Offset(t.fx, t.fy), r) } == true) PointerIcon.Hand else PointerIcon.Default
                    }
                    if (kursorTeksKini) return PointerIcon.Text
                    return when (st.diBawahKursor(t)) {
                        null -> {
                            lingkup.launch { st.muatUntukKursor(t.halaman) }
                            PointerIcon.Default
                        }
                        DiBawahKursor.TAUTAN -> PointerIcon.Hand
                        DiBawahKursor.TEKS -> PointerIcon.Text
                        DiBawahKursor.KOSONG -> PointerIcon.Default
                    }
                }
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        val c = e.changes.firstOrNull() ?: continue
                        if (c.type == PointerType.Stylus || c.type == PointerType.Eraser) penunjuk.catatStylus(c.uptimeMillis)
                        when (e.type) {
                            PointerEventType.Press -> {
                                penunjuk.catatTekan(c.type, c.uptimeMillis)
                                tekan()
                                if (e.klikKanan()) {
                                    e.changes.forEach { it.consume() }
                                    menuKlikKanan(kamera.titik(daftar, c.position), c.position)
                                }
                            }
                            PointerEventType.Move, PointerEventType.Enter -> if (!c.pressed && c.type == PointerType.Mouse) ikon = ikonDi(c.position)
                            PointerEventType.Scroll -> {
                                val d = c.scrollDelta
                                val tombol = e.keyboardModifiers
                                when {
                                    // Ctrl + roda = zoom di kursor, seperti peramban dan pembaca PDF di komputer.
                                    tombol.isCtrlPressed -> {
                                        if (d.y != 0f) kamera.cubitRoda(lingkup, daftar, FAKTOR_RODA.pow(-d.y), c.position)
                                        c.consume()
                                    }
                                    // Per halaman tanpa zoom: satu klik roda = satu halaman.
                                    kamera.berhalaman -> {
                                        // Roda mendatar (touchpad) ke kanan = halaman di kanan.
                                        tumpukRoda += d.y + d.x * kamera.sisiBerikut
                                        if (abs(tumpukRoda) >= 1f && !membalik) {
                                            val arah = if (tumpukRoda > 0f) 1 else -1
                                            tumpukRoda = 0f
                                            membalik = true
                                            lingkup.launch {
                                                try {
                                                    kamera.balikHalaman(daftar, arah)
                                                } finally {
                                                    membalik = false
                                                }
                                            }
                                        }
                                        c.consume()
                                    }
                                    // Shift + roda = mendatar saat diperbesar.
                                    tombol.isShiftPressed && d.x == 0f && kamera.zoom > 1.01f -> {
                                        kamera.geserX.dispatchRawDelta(d.y * faktorDatar)
                                        c.consume()
                                    }
                                    // Mode gambar/pilihan: daftar tak digulir jari, tetapi roda tetap menggulir.
                                    !bisaGeserHalaman -> {
                                        if (d.y != 0f) daftar.dispatchRawDelta(d.y * faktorTegak)
                                        if (d.x != 0f) kamera.geserX.dispatchRawDelta(d.x * faktorDatar)
                                        c.consume()
                                    }
                                }
                            }
                            else -> Unit
                        }
                    }
                }
            }
            // Dua jari dicegat di lintasan awal: cubit = zoom, geser = gulir (juga saat jari satu dipakai menggambar).
            .pointerInput(kamera) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var mencubit = false
                    do {
                        val peristiwa = awaitPointerEvent(PointerEventPass.Initial)
                        // Setelah cubit mulai, jari yang tersisa (jari dilepas tak bersamaan) tetap milik cubit: menggeser
                        // tanpa lontaran, bukan diambil daftar sebagai gulir yang bisa melontar ke halaman lain.
                        if (peristiwa.changes.count { it.pressed } >= 2 || (mencubit && peristiwa.changes.any { it.pressed })) {
                            if (!mencubit) {
                                mencubit = true
                                kamera.mulaiCubit(peristiwa.pusatTetap(kini = false).takeIf { it.isSpecified } ?: peristiwa.calculateCentroid())
                            }
                            val cubitLama = kamera.cubit
                            kamera.cubit = (kamera.cubit * peristiwa.zoomTetap())
                                .coerceIn(0.8f / kamera.zoom, ZOOM_MAKS * 1.1f / kamera.zoom)
                            // Titik di bawah pusat jari ikut berpindah bersama jari.
                            val lama = peristiwa.pusatTetap(kini = false)
                            val kini = peristiwa.pusatTetap(kini = true)
                            if (lama.isSpecified && kini.isSpecified) {
                                val p = kamera.pusat
                                val dx = (lama.x - p.x) / cubitLama - (kini.x - p.x) / kamera.cubit
                                val dy = (lama.y - p.y) / cubitLama - (kini.y - p.y) / kamera.cubit
                                kamera.geserCubit(daftar, Offset(dx, dy))
                            }
                            peristiwa.changes.forEach { it.consume() }
                        } else if (mencubit) {
                            // Jari terakhir diangkat: bukan ketukan (tak menyembunyikan kepala, tak membuka tautan).
                            peristiwa.changes.forEach { it.consume() }
                        }
                    } while (peristiwa.changes.any { it.pressed })
                    if (mencubit) {
                        // Dicubit mengecil padahal sudah selebar layar: ganti ke kisi semua halaman.
                        if (kamera.zoom <= 1.01f && kamera.cubit < AMBANG_CUBIT_KISI && bisaGeserHalaman) cubitKeluar()
                        lingkup.launch { kamera.terapkan(daftar) }
                    }
                }
            }
            // Edit gambar: gambar terpilih digeser (seret di dalamnya) atau diubah ukurannya (seret pojoknya).
            // Seret di luarnya tetap menggulir halaman; dua jari = cubit/geser seperti biasa.
            .pointerInput(kamera) {
                val radiusPojok = RADIUS_POJOK.toPx()
                val sisiMinPx = SISI_GAMBAR_MIN.toPx()
                awaitEachGesture {
                    val turun = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (!currentEvent.tombolUtama() || penunjuk.telapak()) return@awaitEachGesture
                    val (h, tampil) = gambarKini ?: return@awaitEachGesture
                    val kotak = kamera.kotakHalaman(daftar, h) ?: return@awaitEachGesture
                    val r = kamera.tata.rasio(h)
                    val awal = tampil.letak
                    val pojok = pojokDi(awal, kotak, turun.position, radiusPojok)
                    val fAwal = kamera.pecahanDi(daftar, turun.position, h) ?: return@awaitEachGesture
                    if (pojok == null && !awal.berisi(fAwal, r)) return@awaitEachGesture
                    turun.consume()
                    var kini = awal
                    var batal = false
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        if (e.changes.count { it.pressed } >= 2) {
                            batal = true
                            break
                        }
                        val c = e.changes.firstOrNull { it.id == turun.id }
                        if (c == null || !c.pressed) break
                        if (!c.positionChanged()) continue
                        c.consume()
                        val f = kamera.pecahanDi(daftar, c.position, h) ?: continue
                        kini = if (pojok != null) awal.tarikPojok(pojok, f, r, sisiMinPx / kotak.height.coerceAtLeast(1f)) else awal.geser(f - fAwal)
                        geserGambar(kini)
                    }
                    if (batal) {
                        geserGambar(awal)
                        do {
                            val e = awaitPointerEvent()
                        } while (e.changes.any { it.pressed })
                    } else if (kini != awal) {
                        lepasGambar(kini)
                    }
                }
            }
            // Ujung penghapus stylus (atau stylus + tombol samping di mode gambar) menghapus anotasi
            // tanpa memilih penghapus dulu. Mode pena menanganinya sendiri.
            .pointerInput(kamera, mode, hapusStylus) {
                if (!hapusStylus || mode == ModeSentuh.PENA || mode == ModeSentuh.HAPUS || mode == ModeSentuh.KOTAK) return@pointerInput
                val radiusHapus = RADIUS_HAPUS.toPx()
                awaitEachGesture {
                    val turun = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val e0 = currentEvent
                    val menghapus = turun.type == PointerType.Eraser || (mode != ModeSentuh.BACA && e0.tombolStylus())
                    if (!menghapus) return@awaitEachGesture
                    turun.consume()
                    fun hapus(p: Offset) = kamera.titik(daftar, p)?.let { t -> hapusDi(t, radiusHapus / kamera.lebarHalamanPx(t.halaman).coerceAtLeast(1f), turun.id.value) }
                    hapus(turun.position)
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        val c = e.changes.firstOrNull { it.id == turun.id }
                        if (c == null || !c.pressed) break
                        c.consume()
                        if (c.positionChanged()) hapus(c.position)
                    }
                }
            }
            .pointerInput(kamera) {
                detectTapGestures(
                    onTap = { posisi -> ketuk(kamera.titik(daftar, posisi)) },
                    // Tetikus: klik dua kali memilih kata, seperti di komputer; jari: zoom.
                    onDoubleTap = { posisi ->
                        if (penunjuk.jenisTekan == PointerType.Mouse && modeKini == ModeSentuh.BACA) {
                            kamera.titik(daftar, posisi)?.let(pilihMulai)
                        } else {
                            lingkup.launch { kamera.ketukGanda(daftar, posisi) }
                        }
                    },
                )
            }
            // Per halaman tanpa zoom: geser mendatar = halaman berikut/sebelumnya (daftar sendiri tak digulir).
            .pointerInput(kamera) {
                if (!kamera.perHalaman) return@pointerInput
                val pelacak = VelocityTracker()
                val ambangLaju = LAJU_BALIK.toPx()
                var aktif = false
                var lepas: Job? = null
                detectHorizontalDragGestures(
                    onDragStart = {
                        aktif = kamera.berhalaman && bisaGeserHalaman
                        if (aktif) {
                            lepas?.cancel()
                            pelacak.resetTracking()
                        }
                    },
                    onDragEnd = {
                        if (aktif) {
                            val laju = pelacak.calculateVelocity().x
                            lepas = lingkup.launch { kamera.lepasHalaman(daftar, laju, ambangLaju) }
                        }
                        aktif = false
                    },
                    onDragCancel = {
                        if (aktif) lepas = lingkup.launch { kamera.balikHalaman(daftar, 0) }
                        aktif = false
                    },
                ) { perubahan, dx ->
                    if (aktif) {
                        perubahan.consume()
                        pelacak.addPosition(perubahan.uptimeMillis, perubahan.position)
                        kamera.seretHalaman(daftar, dx)
                    }
                }
            }
            // Tetikus (tombol kiri) dan stylus bertombol samping di mode baca: seret di atas teks langsung
            // memilih (tanpa tekan lama), seret di tempat lain menggeser halaman (tetikus tak menggulir daftar).
            // Stylus bertombol yang diketuk = klik kanan (menu), seperti di Android.
            .pointerInput(kamera, mode) {
                if (mode != ModeSentuh.BACA) return@pointerInput
                val pilih = PenggulirTepi(kamera, daftar, lingkup, 88.dp.toPx(), 22.dp.toPx()) { pilihSeret(it) }
                awaitEachGesture {
                    val turun = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val e0 = currentEvent
                    val tetikus = turun.type == PointerType.Mouse && e0.buttons.isPrimaryPressed
                    val stylusBertombol = e0.tombolStylus()
                    if (!tetikus && !stylusBertombol) return@awaitEachGesture
                    // Ketukan stylus bertombol bukan ketukan biasa (bukan sembunyikan kepala/tautan).
                    if (stylusBertombol) turun.consume()
                    val t0 = kamera.titik(daftar, turun.position)
                    // Isi halaman belum dimuat = anggap teks: bila tak ada huruf di situ, tak ada yang terpilih.
                    val diTeks = t0 != null && st.diAtasTeks(t0) != false
                    if (!diTeks && kamera.berhalaman && !stylusBertombol) return@awaitEachGesture
                    var mulai = false
                    var lalu = turun.position
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        val c = e.changes.firstOrNull { it.id == turun.id } ?: break
                        if (!c.pressed) {
                            if (!mulai && stylusBertombol) menuKlikKanan(t0, c.position)
                            break
                        }
                        if (!mulai && (c.position - turun.position).getDistance() < viewConfiguration.touchSlop) continue
                        c.consume()
                        if (!mulai) {
                            mulai = true
                            if (diTeks && t0 != null) {
                                pilihMulai(t0)
                                pilih.mulai(turun.position)
                            }
                        }
                        if (diTeks) {
                            pilih.ke(c.position)
                        } else if (!kamera.berhalaman) {
                            daftar.dispatchRawDelta(lalu.y - c.position.y)
                            kamera.geserX.dispatchRawDelta(lalu.x - c.position.x)
                        }
                        lalu = c.position
                    }
                    pilih.berhenti()
                }
            }
            .pointerInput(kamera, mode) {
                when (mode) {
                    ModeSentuh.BACA -> seretPilihan(kamera, daftar, lingkup, langsung = false, { pilihMulai(it) }, { pilihSeret(it) }, {}, {})
                    // Stabilo: langsung seret di atas teks, tanpa tekan lama. Jari saat stylus dipakai = telapak tangan.
                    ModeSentuh.STABILO -> seretPilihan(
                        kamera, daftar, lingkup, langsung = true, { pilihMulai(it) }, { pilihSeret(it) }, { stabiloSelesai() }, { stabiloBatal() },
                        abaikan = { penunjuk.telapak() },
                    )
                    // Redaksi: seret menggambar kotak di satu halaman.
                    ModeSentuh.KOTAK -> {
                        val sisiMin = 6.dp.toPx()
                        awaitEachGesture {
                            val turun = awaitFirstDown(requireUnconsumed = false)
                            if (!currentEvent.tombolUtama() || penunjuk.telapak()) return@awaitEachGesture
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
                        val radiusHapus = RADIUS_HAPUS.toPx()
                        awaitEachGesture {
                            val turun = awaitFirstDown(requireUnconsumed = false)
                            if (!currentEvent.tombolUtama() || penunjuk.telapak()) return@awaitEachGesture
                            val awal = kamera.titik(daftar, turun.position) ?: return@awaitEachGesture
                            val h = awal.halaman
                            fun hapus(t: TitikHalaman) = hapusDi(t, radiusHapus / kamera.lebarHalamanPx(t.halaman).coerceAtLeast(1f), turun.id.value)
                            // Ujung penghapus atau tombol samping stylus = penghapus untuk goresan ini saja.
                            val g = if (mode == ModeSentuh.PENA && !currentEvent.penghapusStylus()) {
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
                            fun tambahTitik(p: Offset) {
                                if (g == null || (p - terakhir).getDistance() < jarakMin) return
                                terakhir = p
                                kamera.pecahanDi(daftar, p, h)?.let { f -> g.titik += Offset(f.x.coerceIn(0f, 1f), f.y.coerceIn(0f, 1f)) }
                            }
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
                                    // Sampel di antara bingkai (stylus 240 Hz+, layar 60–120 Hz): garis lebih halus.
                                    c.historical.forEach { tambahTitik(it.position) }
                                    tambahTitik(c.position)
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
                    // Bentuk: seret dari pangkal ke ujung (garis/panah) atau pojok ke pojok (kotak/elips), di satu halaman.
                    ModeSentuh.BENTUK -> {
                        val sisiMin = 6.dp.toPx()
                        awaitEachGesture {
                            val turun = awaitFirstDown(requireUnconsumed = false)
                            // Penghapus stylus ditangani di atas; klik kanan/tengah tetikus & telapak tangan bukan bentuk.
                            if (!currentEvent.tombolUtama() || penunjuk.telapak() || currentEvent.penghapusStylus()) return@awaitEachGesture
                            val awal = kamera.titik(daftar, turun.position) ?: return@awaitEachGesture
                            val h = awal.halaman
                            val a = Offset(awal.fx, awal.fy)
                            val lebarPx = kamera.lebarHalamanPx(h).coerceAtLeast(1f)
                            val tinggiPx = lebarPx / kamera.tata.rasio(h)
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
                                    val j = jenisBentukKini
                                    val x = f.x.coerceIn(0f, 1f)
                                    val y = f.y.coerceIn(0f, 1f)
                                    val b = if (j.lurus) luruskan(a.x, a.y, x, y, lebarPx, tinggiPx).let { Offset(it[0], it[1]) } else Offset(x, y)
                                    bentukAktif = BentukTertunda(h, j, a, b, warnaBentukKini, TEBAL_BENTUK_PT)
                                }
                            }
                            val b = bentukAktif
                            bentukAktif = null
                            if (!batal && b != null && b.cukupBesar(lebarPx, tinggiPx, sisiMin)) bentukBaru(b)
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
        // Per halaman: tiap baris setinggi layar, tanpa ruang untuk kepala/kapsul (keduanya melayang di atas halaman).
        kamera.atasPx = if (kamera.perHalaman) 0 else with(kepadatan) { atas.roundToPx() }
        kamera.kiriPx = with(kepadatan) { 12.dp.roundToPx() }
        kamera.celahPx = with(kepadatan) { CELAH_HALAMAN.toPx() }
        kamera.tepiPx = with(kepadatan) { TEPI_PER_HALAMAN.toPx() }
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
                    val atasHal = offset + kamera.atasPx + kamera.atasDiBarisPx(b).roundToInt()
                    val tinggiHal = if (kamera.perHalaman) kamera.tinggiHalamanPx(b).roundToInt() else tinggiBaris
                    for (i in tata.halaman(b)) {
                        indeksTerlihat += i
                        val v = versi[i] ?: 0
                        val lebarHal = kamera.lebarHalamanPx(i).roundToInt()
                        val kiri = (kamera.kiriPx - geser + kamera.kiriHalamanPx(i)).roundToInt()
                        val x0 = max(0, -kiri)
                        val x1 = min(lebarHal, kamera.lebarViewport - kiri)
                        val y0 = max(0, -atasHal)
                        val y1 = min(tinggiHal, kamera.tinggiViewport - atasHal)
                        if (x1 <= x0 || y1 <= y0) continue
                        val lama = ubin[i]
                        if (lama != null && lama.zoom == zoom && lama.versi == v && lama.x <= x0 && lama.y <= y0 && lama.x + lama.w >= x1 && lama.y + lama.h >= y1) continue
                        val gambar = st.renderUbin(i, lebarHal, tinggiHal, x0, y0, x1 - x0, y1 - y0) ?: continue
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
                    // Geser selagi mencubit yang tak bisa digulir: isi tetap mengikuti jari.
                    translationX = -kamera.sisaCubit.x * kamera.cubit
                    translationY = -kamera.sisaCubit.y * kamera.cubit
                    transformOrigin = if (size.width > 0f && size.height > 0f) {
                        TransformOrigin(kamera.pusat.x / size.width, kamera.pusat.y / size.height)
                    } else {
                        TransformOrigin.Center
                    }
                },
        ) {
            // Satu baris daftar (satu halaman, atau dua berdampingan); dipakai juga untuk tetangga yang sedang digeser masuk.
            @Composable
            fun IsiBaris(b: Int) {
                val tinggiHal = with(kepadatan) { kamera.tinggiHalamanPx(b).toDp() }
                val atasHal = with(kepadatan) { kamera.atasDiBarisPx(b).toDp() }
                // Tinggi dibaca saat diukur, bukan saat dikomposisi: gulir yang langsung mengukur ulang
                // (scrollToItem tepat setelah zoom berganti) memakai tinggi zoom baru, bukan tinggi lama.
                Box(
                    Modifier.width(lebarBaris).layout { ukur, batas ->
                        val tinggi = kamera.tinggiBarisPx(b).roundToInt()
                        val isi = ukur.measure(batas.copy(minHeight = tinggi, maxHeight = tinggi))
                        layout(isi.width, tinggi) { isi.place(0, 0) }
                    },
                ) {
                    for (i in tata.halaman(b)) {
                        val kiri = with(kepadatan) { kamera.kiriHalamanPx(i).toDp() }
                        val v = st.versi[i] ?: 0
                        Box(Modifier.offset(x = kiri, y = atasHal).width(with(kepadatan) { kamera.lebarHalamanPx(i).toDp() }).height(tinggiHal)) {
                            SatuHalaman(
                                st, i, tata.jumlah, pembacaLayar,
                                lebarRender = kamera.lebarRender(i),
                                versi = v,
                                lebarPt = siap.ukuran.getOrNull(i)?.first ?: 612f,
                                kertas = kertas,
                                saring = saring,
                                sorotan = sorotanCari[i],
                                pilih = pilihan?.kotak?.get(i),
                                warnaPilih = warnaPilih,
                                tertunda = tertunda.filter { it.halaman == i },
                                goresAktif = goresAktif?.takeIf { it.halaman == i },
                                bentukAktif = bentukAktif?.takeIf { it.halaman == i },
                                redaksi = tandaRedaksi[i],
                                kotakAktif = kotakAktif?.takeIf { it.first == i }?.second,
                                gayaKotakTtd = gayaKotakTtd,
                                kotakFokus = fokus?.takeIf { it.first == i }?.second,
                                gambarPilih = gambarPilih?.takeIf { it.first == i }?.second,
                                ubin = ubin[i]?.takeIf { it.zoom == kamera.zoom && it.versi == v },
                                onTergambar = onTergambar,
                            )
                        }
                    }
                }
            }

            val berhalaman = kamera.berhalaman
            LazyColumn(
                state = daftar,
                // Per halaman tanpa zoom: daftar tak digulir jari; geser mendatar di atas yang memindah halaman.
                userScrollEnabled = bisaGulir && !berhalaman,
                contentPadding = if (kamera.perHalaman) {
                    PaddingValues(start = 12.dp, end = 12.dp)
                } else {
                    PaddingValues(start = 12.dp, end = 12.dp, top = atas, bottom = bawah)
                },
                verticalArrangement = Arrangement.spacedBy(if (kamera.perHalaman) 0.dp else 12.dp),
                modifier = Modifier
                    .fillMaxHeight()
                    .horizontalScroll(kamera.geserX, enabled = bisaGulir && !berhalaman)
                    .width(lebarBaris + 24.dp)
                    // Di dalam wadah gulir (setelah horizontalScroll): zoom baru yang batas gulirnya belum terukur
                    // sudah tampil di posisi tujuannya, tanpa celah kosong di tepi.
                    .graphicsLayer { translationX = kamera.geserHalaman + (kamera.geserTertunda?.let { kamera.geserX.value - it } ?: 0f) },
            ) {
                items(tata.jumlahBaris, key = { it }) { b -> IsiBaris(b) }
            }

            if (kamera.perHalaman) {
                // Tetangga di sisi arah geser, ikut meluncur bersama halaman yang sedang dibaca.
                // Pasangan (sisi layar, baris); digeser ke kiri = tetangga kanan masuk.
                val tetangga by remember(kamera) {
                    derivedStateOf {
                        val g = kamera.geserHalaman
                        val sisi = if (g < 0f) 1 else -1
                        val b = kamera.barisDiSisi(daftar.firstVisibleItemIndex, sisi)
                        if (g != 0f && b in 0 until tata.jumlahBaris) sisi to b else null
                    }
                }
                tetangga?.let { (sisi, t) ->
                    Box(Modifier.padding(start = 12.dp).graphicsLayer { translationX = kamera.geserHalaman + sisi * kamera.lebarViewport }) {
                        IsiBaris(t)
                    }
                }
                // Halaman tetangga dirender lebih dulu (cache) supaya langsung tampil begitu digeser.
                LaunchedEffect(kamera, siap) {
                    snapshotFlow { daftar.firstVisibleItemIndex }.distinctUntilChanged().collectLatest { b ->
                        for (n in intArrayOf(b + 1, b - 1)) {
                            if (n !in 0 until tata.jumlahBaris) continue
                            for (i in tata.halaman(n)) st.render(i, kamera.lebarRender(i))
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
 * Pusat jari yang tertekan sebelum DAN sesudah peristiwa ini, posisi lama atau [kini]. Jari yang baru
 * turun atau baru diangkat tak dihitung, jadi pusat tak melompat saat jumlah jari berubah.
 */
internal fun PointerEvent.pusatTetap(kini: Boolean): Offset {
    var jumlah = 0
    var x = 0f
    var y = 0f
    changes.forEach {
        if (it.pressed && it.previousPressed) {
            val p = if (kini) it.position else it.previousPosition
            x += p.x
            y += p.y
            jumlah++
        }
    }
    return if (jumlah == 0) Offset.Unspecified else Offset(x / jumlah, y / jumlah)
}

/** Perubahan jarak jari ke pusatnya (cubit), hanya dari jari yang tertekan sebelum dan sesudah; 1 = tetap. */
internal fun PointerEvent.zoomTetap(): Float {
    val tetap = changes.filter { it.pressed && it.previousPressed }
    if (tetap.size < 2) return 1f
    val a = pusatTetap(kini = false)
    val b = pusatTetap(kini = true)
    val lama = tetap.sumOf { (it.previousPosition - a).getDistance().toDouble() }
    val baru = tetap.sumOf { (it.position - b).getDistance().toDouble() }
    return if (lama <= 0.0 || baru <= 0.0) 1f else (baru / lama).toFloat()
}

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
    /** Seret ini diabaikan (mis. telapak tangan saat stylus dipakai); dinilai saat seret mulai. */
    abaikan: () -> Boolean = { false },
) {
    val gulir = PenggulirTepi(kamera, daftar, lingkup, 88.dp.toPx(), 22.dp.toPx(), onSeret)
    var diabaikan = false
    val mulai: (Offset) -> Unit = { posisi ->
        diabaikan = abaikan()
        if (!diabaikan) {
            kamera.titik(daftar, posisi)?.let(onMulai)
            gulir.mulai(posisi)
        }
    }
    val seret: (PointerInputChange, Offset) -> Unit = { perubahan, _ ->
        if (!diabaikan) {
            perubahan.consume()
            gulir.ke(perubahan.position)
        }
    }
    if (langsung) {
        detectDragGestures(
            onDragStart = mulai,
            onDragEnd = {
                gulir.berhenti()
                if (!diabaikan) onSelesai()
            },
            onDragCancel = {
                gulir.berhenti()
                if (!diabaikan) onBatal()
            },
            onDrag = seret,
        )
    } else {
        detectDragGesturesAfterLongPress(onDragStart = mulai, onDragEnd = { gulir.berhenti() }, onDragCancel = { gulir.berhenti() }, onDrag = seret)
    }
}

/**
 * Seret memilih teks: titik jari dikirim ke [onSeret], dan jari di dekat tepi atas/bawah membuat
 * daftar bergulir sendiri (pilihan bisa lintas halaman). [tepi] = tinggi zona tepi bawah, [lajuMaks] px/bingkai.
 */
private class PenggulirTepi(
    private val kamera: Kamera,
    private val daftar: LazyListState,
    private val lingkup: CoroutineScope,
    private val tepi: Float,
    private val lajuMaks: Float,
    private val onSeret: (TitikHalaman) -> Unit,
) {
    private var jari: Offset? = null
    private var gulir: Job? = null

    fun mulai(posisi: Offset) {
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

    fun ke(posisi: Offset) {
        jari = posisi
        kamera.titik(daftar, posisi)?.let(onSeret)
    }

    fun berhenti() {
        jari = null
        gulir?.cancel()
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
    bentukAktif: BentukTertunda?,
    kotakFokus: Kotak?,
    redaksi: List<Kotak>?,
    kotakAktif: Kotak?,
    gayaKotakTtd: Boolean,
    gambarPilih: TampilGambar?,
    ubin: Ubin?,
    onTergambar: (Int, Int) -> Unit,
) {
    val kepadatan = LocalDensity.current
    val warnaCari = Lark.warna.aksen.copy(alpha = 0.35f)
    val aksen = Lark.warna.aksen
    // Gambar lama tetap tampil sampai versi baru (mis. setelah anotasi) selesai dirender. Yang sudah ada di
    // cache langsung dipakai di bingkai pertama: halaman yang baru masuk layar (atau digeser masuk) tak berkedip putih.
    val awal = remember(i, lebarRender) { st.dariCache(i, lebarRender)?.asImageBitmap() }
    val gambar by produceState(awal?.let { it to versi }, i, lebarRender, versi) {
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
                        is IsiTertunda -> lukisIsi(t.jalur, t.warna)
                        is BentukTertunda -> lukisBentuk(t, skala)
                    }
                }
                goresAktif?.let { lukisGoresan(it.titik, it.warna, it.tebalPt * skala) }
                bentukAktif?.let { lukisBentuk(it, skala) }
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
                gambarPilih?.let { lukisGambarTerpilih(it, versiTergambar, aksen, saring) }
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
private val TEPI_PER_HALAMAN = 12.dp

/** Jangkauan penghapus di sekitar jari/stylus. */
private val RADIUS_HAPUS = 12.dp

/** Edit gambar: pegangan pojok bisa diraih sejauh ini (jari), dan sisi gambar tak lebih kecil dari ini. */
private val RADIUS_POJOK = 24.dp
private val SISI_GAMBAR_MIN = 16.dp

// Per halaman: geser lebih dari 30% lebar layar, atau lebih cepat dari 500 dp/dtk, = pindah halaman.
private const val AMBANG_BALIK = 0.3f
private val LAJU_BALIK = 500.dp

/** Di halaman pertama/terakhir, halaman hanya ikut sepertiga gerak jari. */
private const val TAHANAN_TEPI = 0.3f

/** Roda + Ctrl diterapkan ke tata letak setelah diam segini. */
private const val JEDA_RODA_MS = 180L

/** Satu klik roda + Ctrl = zoom 10%. */
private const val FAKTOR_RODA = 1.1f
private const val DURASI_GULIR_TOMBOL = 160

/** Cubit mengecil sampai di bawah ini (zoom 1×) = buka kisi halaman. */
private const val AMBANG_CUBIT_KISI = 0.88f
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

/** Warna kertas di bawah gambar halaman (tampak selagi halaman dirender). */
fun warnaKertas(warna: WarnaHalaman): Color = when (warna) {
    WarnaHalaman.ASLI -> Color.White
    WarnaHalaman.MALAM -> Color.Black
    WarnaHalaman.SEPIA -> Color(0xFFFFF2D6)
}

/**
 * Malam: balik terang-gelap lalu putar rona 180° agar warna tetap dikenali; kertas putih jadi hitam pekat,
 * tinta hitam jadi abu terang (#D9D9D9, tak menyilaukan). Sepia: kertas hangat.
 */
fun saringWarna(warna: WarnaHalaman): ColorFilter? = when (warna) {
    WarnaHalaman.ASLI -> null
    WarnaHalaman.MALAM -> ColorFilter.colorMatrix(
        ColorMatrix(
            floatArrayOf(
                0.488f, -1.216f, -0.122f, 0f, 216.75f,
                -0.362f, -0.366f, -0.122f, 0f, 216.75f,
                -0.362f, -1.216f, 0.728f, 0f, 216.75f,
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

/**
 * Penggeser halaman di tepi kanan; saat diseret, nomor halaman tampil di sebelahnya.
 * Jempol mengikuti gulir per piksel (posisinya dibaca saat tata letak, tanpa komposisi ulang);
 * per halaman = meluncur antarhalaman.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Penggeser(daftar: LazyListState, kamera: Kamera) {
    val tata = kamera.tata
    val jumlah = tata.jumlahBaris
    val lingkup = rememberCoroutineScope()
    var seret by remember { mutableStateOf<Float?>(null) }
    val indeks by remember { derivedStateOf { daftar.firstVisibleItemIndex } }
    val sasaran = remember(kamera) { derivedStateOf { kamera.pecahanGulir(daftar) } }
    val luncur = remember(kamera) { Animatable(sasaran.value) }
    LaunchedEffect(kamera) {
        snapshotFlow { sasaran.value }.collectLatest { f ->
            if (kamera.berhalaman && seret == null) luncur.animateTo(f, spring(stiffness = Spring.StiffnessMediumLow)) else luncur.snapTo(f)
        }
    }
    val kepadatan = LocalDensity.current
    val atas = with(kepadatan) { WindowInsets.statusBarsIgnoringVisibility.getTop(this).toDp() } + 96.dp
    val bawah = with(kepadatan) { WindowInsets.navigationBarsIgnoringVisibility.getBottom(this).toDp() } + 64.dp
    BoxWithConstraints(Modifier.fillMaxHeight().width(120.dp).padding(top = atas, bottom = bawah)) {
        val tinggiJalur = with(kepadatan) { (maxHeight - 36.dp).toPx() }
        // Dibaca di fase tata letak: gulir hanya menggeser jempol, Penggeser tak dikomposisi ulang tiap bingkai.
        val y = { (tinggiJalur * (seret ?: if (kamera.berhalaman) luncur.value else sasaran.value).coerceIn(0f, 1f)).roundToInt() }
        val setengahJempol = with(kepadatan) { 18.dp.toPx() }
        Box(Modifier.align(Alignment.TopEnd).padding(end = 6.dp).width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(Lark.warna.garis))
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset { IntOffset(0, y()) }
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
                .pointerInput(kamera, tinggiJalur) {
                    fun ke(posisiY: Float) {
                        val f = ((posisiY - setengahJempol) / tinggiJalur).coerceIn(0f, 1f)
                        seret = f
                        lingkup.launch { kamera.gulirKePecahan(daftar, f) }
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
                    .offset { IntOffset(-52.dp.roundToPx(), y() + 4) }
                    .clip(RoundedCornerShape(14.dp))
                    .background(Lark.warna.kapsul)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text("${tata.halaman(indeks).first + 1}", style = Huruf.tombol, color = Lark.warna.teks)
            }
        }
    }
}
