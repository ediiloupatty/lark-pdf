package com.larkpdf.app.ui.banding

import android.graphics.Bitmap
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.tween
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.larkpdf.app.data.banding.SesiBanding
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Lark
import com.larkpdf.engine.Dokumen
import com.larkpdf.engine.Kotak
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Gambar halaman untuk [PanelHalaman]: satu dokumen, atau tumpukan dua dokumen. */
interface SumberHalaman {
    val jumlah: Int

    /** Lebar / tinggi halaman [h]. */
    fun rasio(h: Int): Float

    suspend fun render(h: Int, lebarPx: Int): Bitmap?

    /** Bagian ([x], [y], [lebar], [tinggi]) halaman yang diskalakan ke [lebarHalaman] x [tinggiHalaman] piksel. */
    suspend fun ubin(h: Int, lebarHalaman: Int, tinggiHalaman: Int, x: Int, y: Int, lebar: Int, tinggi: Int): Bitmap?
}

/** Galat render (mesin mati, halaman rusak) = halaman kosong; pembatalan tetap diteruskan. */
private suspend fun <T> aman(blok: suspend () -> T): T? = try {
    blok()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

private fun rasioDari(u: Pair<Float, Float>) = (u.first / u.second).coerceIn(0.1f, 10f)

class SumberDokumen(private val dok: Dokumen, private val ukuran: List<Pair<Float, Float>>) : SumberHalaman {
    override val jumlah = ukuran.size

    override fun rasio(h: Int) = rasioDari(ukuran[h])

    override suspend fun render(h: Int, lebarPx: Int) = aman { dok.render(h, lebarPx, ukuran[h]) }

    override suspend fun ubin(h: Int, lebarHalaman: Int, tinggiHalaman: Int, x: Int, y: Int, lebar: Int, tinggi: Int) =
        aman { dok.renderUbin(h, lebarHalaman, tinggiHalaman, x, y, lebar, tinggi) }
}

/**
 * Tumpuk: tiap pasangan halaman lama/baru digambar bertumpuk selebar sama. Tinta yang sama di
 * keduanya abu-abu, yang hanya ada di lama merah, yang hanya ada di baru hijau.
 */
class SumberTumpuk(private val sesi: SesiBanding) : SumberHalaman {
    private val pasangan = sesi.hasil.pasanganHalaman
    private val ukuranA = sesi.hasil.lama.ukuran
    private val ukuranB = sesi.hasil.baru.ukuran

    override val jumlah = pasangan.size

    override fun rasio(h: Int): Float = pasangan[h].let { (a, b) -> if (a != null) rasioDari(ukuranA[a]) else rasioDari(ukuranB[b!!]) }

    /** Halaman lama/baru yang ditumpuk di posisi [h]. */
    fun pasangan(h: Int): Pair<Int?, Int?> = pasangan[h]

    override suspend fun render(h: Int, lebarPx: Int): Bitmap? = coroutineScope {
        val (a, b) = pasangan[h]
        val tinggi = (lebarPx / rasio(h)).roundToInt()
        val ga = async { a?.let { aman { sesi.dokLama.render(it, lebarPx, ukuranA[it]) } } }
        val gb = async { b?.let { aman { sesi.dokBaru.render(it, lebarPx, ukuranB[it]) } } }
        campurKe(ga.await(), gb.await(), lebarPx, tinggi)
    }

    override suspend fun ubin(h: Int, lebarHalaman: Int, tinggiHalaman: Int, x: Int, y: Int, lebar: Int, tinggi: Int): Bitmap? = coroutineScope {
        val (a, b) = pasangan[h]
        val ga = async { a?.let { potong(sesi.dokLama, it, rasioDari(ukuranA[it]), lebarHalaman, x, y, lebar, tinggi) } }
        val gb = async { b?.let { potong(sesi.dokBaru, it, rasioDari(ukuranB[it]), lebarHalaman, x, y, lebar, tinggi) } }
        campurKe(ga.await(), gb.await(), lebar, tinggi)
    }

    /** Bagian halaman selebar [lebarHalaman] (tinggi menurut rasionya sendiri); di luar halaman = putih. */
    private suspend fun potong(d: Dokumen, hal: Int, rasio: Float, lebarHalaman: Int, x: Int, y: Int, lebar: Int, tinggi: Int): Bitmap? {
        val tinggiHalaman = (lebarHalaman / rasio).roundToInt()
        val t = min(tinggi, tinggiHalaman - y)
        if (t <= 0) return null
        return aman { d.renderUbin(hal, lebarHalaman, tinggiHalaman, x, y, lebar, t) }
    }

    private suspend fun campurKe(a: Bitmap?, b: Bitmap?, lebar: Int, tinggi: Int): Bitmap = withContext(Dispatchers.Default) {
        try {
            campur(a, b, lebar, tinggi)
        } finally {
            a?.recycle()
            b?.recycle()
        }
    }
}

/** Tumpuk dua halaman (kiri-atas sejajar): tinta bersama abu-abu, tinta lama saja merah, baru saja hijau. */
internal fun campur(a: Bitmap?, b: Bitmap?, lebar: Int, tinggi: Int): Bitmap {
    val pa = piksel(a, lebar, tinggi)
    val pb = piksel(b, lebar, tinggi)
    val ra = (WarnaBanding.LAMA_SAJA.red * 255).roundToInt()
    val ga = (WarnaBanding.LAMA_SAJA.green * 255).roundToInt()
    val ba = (WarnaBanding.LAMA_SAJA.blue * 255).roundToInt()
    val rb = (WarnaBanding.BARU_SAJA.red * 255).roundToInt()
    val gb = (WarnaBanding.BARU_SAJA.green * 255).roundToInt()
    val bb = (WarnaBanding.BARU_SAJA.blue * 255).roundToInt()
    for (i in pa.indices) {
        val ta = 255 - kecerahan(pa[i])
        val tb = 255 - kecerahan(pb[i])
        val sama = min(ta, tb)
        val hanyaA = ta - sama
        val hanyaB = tb - sama
        val abu = sama * 4 / 5
        val r = 255 - abu - hanyaA * (255 - ra) / 255 - hanyaB * (255 - rb) / 255
        val g = 255 - abu - hanyaA * (255 - ga) / 255 - hanyaB * (255 - gb) / 255
        val bl = 255 - abu - hanyaA * (255 - ba) / 255 - hanyaB * (255 - bb) / 255
        pa[i] = (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or bl.coerceIn(0, 255)
    }
    return Bitmap.createBitmap(pa, lebar, tinggi, Bitmap.Config.ARGB_8888)
}

private fun piksel(bmp: Bitmap?, lebar: Int, tinggi: Int): IntArray {
    val hasil = IntArray(lebar * tinggi) { -1 }
    if (bmp == null) return hasil
    bmp.getPixels(hasil, 0, lebar, 0, 0, min(bmp.width, lebar), min(bmp.height, tinggi))
    return hasil
}

private fun kecerahan(argb: Int): Int {
    val a = argb ushr 24
    val r = (argb shr 16) and 0xFF
    val g = (argb shr 8) and 0xFF
    val b = argb and 0xFF
    // Piksel tembus pandang = kertas putih.
    val l = (r * 299 + g * 587 + b * 114) / 1000
    return l + (255 - l) * (255 - a) / 255
}

/** Bentuk sorotan: isi (teks), titik sisip (teks ditambah/dihapus di sisi lain), atau bingkai (gambar). */
enum class BentukSorot { ISI, SISIP, BINGKAI, BINGKAI_PUTUS }

data class Sorotan(val kotak: Kotak, val warna: Color, val aktif: Boolean, val bentuk: BentukSorot)

/**
 * Kamera panel: halaman ditumpuk tegak, selebar panel pada zoom 1. Zoom = halaman benar-benar
 * diperbesar (lalu dirender ulang tajam per ubin), digulir dua arah.
 */
@Stable
class KameraPanel(private val sumber: SumberHalaman) {
    var zoom by mutableFloatStateOf(1f)
        private set
    var gulirX by mutableFloatStateOf(0f)
        private set
    var gulirY by mutableFloatStateOf(0f)
        private set
    var lebar by mutableFloatStateOf(0f)
        private set
    var tinggi by mutableFloatStateOf(0f)
        private set
    private var tepi = 0f
    private var celah = 0f

    private var atasTersimpan = FloatArray(0)
    private var kunciAtas = Triple(-1f, -1f, -1)

    val siap get() = lebar > 0f && tinggi > 0f

    internal fun ukur(lebar: Float, tinggi: Float, tepi: Float, celah: Float) {
        if (lebar == this.lebar && tinggi == this.tinggi) return
        // Ukuran panel berubah (rotasi): titik tengah tetap.
        val tengah = if (siap && sumber.jumlah > 0) titik(Offset(this.lebar / 2, this.tinggi / 2)) else null
        this.tepi = tepi
        this.celah = celah
        this.lebar = lebar
        this.tinggi = tinggi
        if (tengah != null) taruh(tengah.halaman, tengah.fx, tengah.fy, Offset(lebar / 2, tinggi / 2)) else batasi()
    }

    fun lebarHalaman() = max(1f, lebar - 2 * tepi) * zoom

    fun tinggiHalaman(h: Int) = lebarHalaman() / sumber.rasio(h)

    /** Atas tiap halaman di konten (px); entri terakhir = tinggi konten. */
    private fun atas(): FloatArray {
        val kunci = Triple(zoom, lebar, sumber.jumlah)
        if (kunci != kunciAtas) {
            val a = FloatArray(sumber.jumlah + 1)
            var y = tepi
            for (h in 0 until sumber.jumlah) {
                a[h] = y
                y += tinggiHalaman(h) + celah
            }
            a[sumber.jumlah] = y - celah + tepi
            atasTersimpan = a
            kunciAtas = kunci
        }
        return atasTersimpan
    }

    private fun maksX() = max(0f, lebarHalaman() + 2 * tepi - lebar)

    private fun maksY() = max(0f, atas()[sumber.jumlah] - tinggi)

    private fun batasi() {
        gulirX = gulirX.coerceIn(0f, maksX())
        gulirY = gulirY.coerceIn(0f, maksY())
    }

    /** Geser; hasilnya bagian yang benar-benar terpakai (untuk menghentikan lontaran di tepi). */
    fun geser(dx: Float, dy: Float): Offset {
        val x = gulirX
        val y = gulirY
        gulirX = (gulirX + dx).coerceIn(0f, maksX())
        gulirY = (gulirY + dy).coerceIn(0f, maksY())
        return Offset(gulirX - x, gulirY - y)
    }

    /** Halaman [h] di layar panel. */
    fun kotakHalaman(h: Int): Rect {
        val a = atas()
        val kiri = tepi - gulirX
        return Rect(kiri, a[h] - gulirY, kiri + lebarHalaman(), a[h] - gulirY + tinggiHalaman(h))
    }

    fun terlihat(): IntRange {
        if (sumber.jumlah == 0 || !siap) return IntRange.EMPTY
        return indeksDi(gulirY)..indeksDi(gulirY + tinggi)
    }

    private fun indeksDi(y: Float): Int {
        val a = atas()
        var lo = 0
        var hi = sumber.jumlah - 1
        while (lo < hi) {
            val m = (lo + hi + 1) ushr 1
            if (a[m] <= y) lo = m else hi = m - 1
        }
        return lo
    }

    class Titik(val halaman: Int, val fx: Float, val fy: Float)

    /** Titik layar → halaman + pecahan (boleh di luar 0–1 di celah antarhalaman). */
    fun titik(p: Offset): Titik {
        if (sumber.jumlah == 0) return Titik(0, 0f, 0f)
        val y = gulirY + p.y
        val h = indeksDi(y)
        return Titik(h, (gulirX + p.x - tepi) / lebarHalaman(), (y - atas()[h]) / tinggiHalaman(h))
    }

    /** Gulir supaya titik ([fx], [fy]) halaman [h] berada di [layar]. */
    fun taruh(h: Int, fx: Float, fy: Float, layar: Offset) {
        if (sumber.jumlah == 0) return
        val hal = h.coerceIn(0, sumber.jumlah - 1)
        gulirX = tepi + fx * lebarHalaman() - layar.x
        gulirY = atas()[hal] + fy * tinggiHalaman(hal) - layar.y
        batasi()
    }

    fun zoomDi(pusat: Offset, faktor: Float) {
        if (sumber.jumlah == 0) return
        val t = titik(pusat)
        zoom = (zoom * faktor).coerceIn(1f, ZOOM_MAKS)
        taruh(t.halaman, t.fx, t.fy, pusat)
    }

    /** Halaman + posisi tegak di tengah panel (untuk gulir bersama). */
    fun tengah(): Pair<Int, Float> = titik(Offset(lebar / 2, tinggi / 2)).let { it.halaman to it.fy }

    /** Taruh (halaman, fy) di tengah panel; posisi mendatar tetap. */
    fun aturTengah(h: Int, fy: Float) {
        if (!siap) return
        val fx = titik(Offset(lebar / 2, tinggi / 2)).fx
        taruh(h, fx, fy, Offset(lebar / 2, tinggi / 2))
    }

    /** Animasi ke [kotak] di halaman [h]: tampil sedikit di atas tengah; mendatar hanya saat diperbesar. */
    suspend fun fokus(h: Int, kotak: Kotak) {
        if (!siap || sumber.jumlah == 0) return
        val hal = h.coerceIn(0, sumber.jumlah - 1)
        val x0 = gulirX
        val y0 = gulirY
        val tx = if (zoom > 1.01f) (tepi + (kotak.x0 + kotak.x1) / 2 * lebarHalaman() - lebar / 2).coerceIn(0f, maksX()) else 0f
        val ty = (atas()[hal] + (kotak.y0 + kotak.y1) / 2 * tinggiHalaman(hal) - tinggi * POSISI_FOKUS).coerceIn(0f, maksY())
        animate(0f, 1f, animationSpec = tween(320, easing = FastOutSlowInEasing)) { t, _ ->
            gulirX = x0 + (tx - x0) * t
            gulirY = y0 + (ty - y0) * t
        }
    }

    /** Lompat ke awal halaman [h] (tanpa animasi). */
    fun lompat(h: Int) {
        if (!siap || sumber.jumlah == 0) return
        gulirY = atas()[h.coerceIn(0, sumber.jumlah - 1)] - tepi
        batasi()
    }

    /** Ketuk dua kali: perbesar 2,5× di titik ketuk, atau kembali selebar panel. */
    suspend fun ketukGanda(p: Offset) {
        val sasaran = if (zoom > 1.01f) 1f else 2.5f
        var kini = zoom
        animate(zoom, sasaran, animationSpec = tween(220)) { z, _ ->
            zoomDi(p, z / kini)
            kini = zoom
        }
    }

    companion object {
        const val ZOOM_MAKS = 5f
        private const val POSISI_FOKUS = 0.4f
    }
}

private class Ubin(val gambar: ImageBitmap, val fx0: Float, val fy0: Float, val fx1: Float, val fy1: Float)

/**
 * Satu panel halaman Bandingkan: cubit/geser/lontar, ketuk dua kali untuk zoom, sorotan
 * perubahan, dan label di pojok. [onDigeser] dipanggil tiap kali jari (atau lontarannya) menggulir.
 */
@Composable
fun PanelHalaman(
    sumber: SumberHalaman,
    kamera: KameraPanel,
    sorot: (Int) -> List<Sorotan>,
    modifier: Modifier = Modifier,
    label: String? = null,
    onDigeser: () -> Unit = {},
) {
    val kepadatan = LocalDensity.current
    val lingkup = rememberCoroutineScope()
    val halaman = remember(sumber) { mutableStateMapOf<Int, ImageBitmap>() }
    val ubin = remember(sumber) { mutableStateMapOf<Int, Ubin>() }
    val digeser by rememberUpdatedState(onDigeser)
    val sorotan by rememberUpdatedState(sorot)
    val peluruhan = rememberSplineBasedDecay<Float>()
    var lontaran by remember { mutableStateOf<Job?>(null) }

    val tepi = with(kepadatan) { 10.dp.toPx() }
    val celah = with(kepadatan) { 10.dp.toPx() }
    Box(modifier.clipToBounds().background(Lark.warna.latar).onSizeChanged { kamera.ukur(it.width.toFloat(), it.height.toFloat(), tepi, celah) }) {

        // Gambar halaman yang terlihat (± satu) selebar panel; yang jauh dibuang.
        LaunchedEffect(sumber, kamera) {
            snapshotFlow { kamera.terlihat() to kamera.lebar }.distinctUntilChanged().collectLatest { (r, l) ->
                if (r.isEmpty() || l <= 0f) return@collectLatest
                val lebarRender = min(l.roundToInt(), LEBAR_RENDER_MAKS)
                halaman.keys.filter { it < r.first - 2 || it > r.last + 2 }.forEach { halaman.remove(it) }
                ubin.keys.filter { it !in r }.forEach { ubin.remove(it) }
                for (h in r + listOf(r.last + 1, r.first - 1)) {
                    if (h !in 0 until sumber.jumlah || h in halaman) continue
                    sumber.render(h, lebarRender)?.let { halaman[h] = it.asImageBitmap() }
                }
            }
        }
        // Saat diperbesar: bagian yang terlihat dirender ulang tajam begitu gerakan berhenti.
        LaunchedEffect(sumber, kamera) {
            snapshotFlow { Triple(kamera.zoom, kamera.gulirX, kamera.gulirY) }.collectLatest { (z, _, _) ->
                if (z < 1.15f) {
                    ubin.clear()
                    return@collectLatest
                }
                delay(JEDA_UBIN_MS)
                for (h in kamera.terlihat()) {
                    val r = kamera.kotakHalaman(h)
                    val lh = r.width.roundToInt()
                    val th = r.height.roundToInt()
                    val x0 = max(0f, -r.left).roundToInt()
                    val y0 = max(0f, -r.top).roundToInt()
                    val x1 = min(r.width, kamera.lebar - r.left).roundToInt()
                    val y1 = min(r.height, kamera.tinggi - r.top).roundToInt()
                    if (x1 <= x0 || y1 <= y0 || lh <= 0 || th <= 0) continue
                    val bmp = sumber.ubin(h, lh, th, x0, y0, x1 - x0, y1 - y0) ?: continue
                    ubin[h] = Ubin(bmp.asImageBitmap(), x0.toFloat() / lh, y0.toFloat() / th, x1.toFloat() / lh, y1.toFloat() / th)
                }
            }
        }

        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(kamera) {
                    val slop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val turun = awaitFirstDown(requireUnconsumed = false)
                        lontaran?.cancel()
                        val pelacak = VelocityTracker()
                        pelacak.addPosition(turun.uptimeMillis, turun.position)
                        var jalan = false
                        var banyakJari = false
                        var kumpul = Offset.Zero
                        while (true) {
                            val e = awaitPointerEvent()
                            if (e.changes.none { it.pressed }) break
                            if (e.changes.count { it.pressed } >= 2) banyakJari = true
                            val z = e.calculateZoom()
                            val pan = e.calculatePan()
                            if (!jalan) {
                                kumpul += pan
                                if (kumpul.getDistance() > slop || (banyakJari && z != 1f)) jalan = true
                            }
                            if (jalan) {
                                if (z != 1f) kamera.zoomDi(e.calculateCentroid(useCurrent = true), z)
                                kamera.geser(-pan.x, -pan.y)
                                digeser()
                                e.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                            e.changes.firstOrNull { it.pressed }?.let { pelacak.addPosition(it.uptimeMillis, it.position) }
                        }
                        if (jalan && !banyakJari) {
                            val v = pelacak.calculateVelocity()
                            lontaran = lingkup.launch {
                                launch { lontar(-v.x, peluruhan) { kamera.geser(it, 0f).x } }
                                launch { lontar(-v.y, peluruhan) { kamera.geser(0f, it).y } }
                            }
                        }
                    }
                }
                .pointerInput(kamera) {
                    detectTapGestures(onDoubleTap = { p -> lingkup.launch { kamera.ketukGanda(p) } })
                },
        ) {
            val garisKertas = Color(0x22000000)
            for (h in kamera.terlihat()) {
                val r = kamera.kotakHalaman(h)
                drawRect(Color.White, r.topLeft, r.size)
                halaman[h]?.let { g ->
                    drawImage(
                        g,
                        dstOffset = IntOffset(r.left.roundToInt(), r.top.roundToInt()),
                        dstSize = IntSize(r.width.roundToInt(), r.height.roundToInt()),
                        filterQuality = FilterQuality.Medium,
                    )
                }
                ubin[h]?.let { u ->
                    drawImage(
                        u.gambar,
                        dstOffset = IntOffset((r.left + u.fx0 * r.width).roundToInt(), (r.top + u.fy0 * r.height).roundToInt()),
                        dstSize = IntSize(((u.fx1 - u.fx0) * r.width).roundToInt(), ((u.fy1 - u.fy0) * r.height).roundToInt()),
                        filterQuality = FilterQuality.Medium,
                    )
                }
                drawRect(garisKertas, r.topLeft, r.size, style = Stroke(1f))
                for (s in sorotan(h)) gambarSorotan(s, r)
            }
        }
        if (label != null) {
            Text(
                label,
                style = Huruf.kecil,
                color = Lark.warna.teks,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 16.dp, top = 14.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Lark.warna.kapsul)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

/** Lontaran satu sumbu sampai berhenti atau membentur tepi ([geser] = bagian yang terpakai). */
private suspend fun lontar(kecepatan: Float, peluruhan: androidx.compose.animation.core.DecayAnimationSpec<Float>, geser: (Float) -> Float) {
    if (kotlin.math.abs(kecepatan) < 50f) return
    var lalu = 0f
    AnimationState(0f, kecepatan).animateDecay(peluruhan) {
        val d = value - lalu
        lalu = value
        if (d != 0f && geser(d) == 0f) cancelAnimation()
    }
}

private fun DrawScope.gambarSorotan(s: Sorotan, halaman: Rect) {
    val k = s.kotak
    val pad = 1.5.dp.toPx()
    val kiri = halaman.left + k.x0 * halaman.width
    val atas = halaman.top + k.y0 * halaman.height
    val kanan = halaman.left + k.x1 * halaman.width
    val bawah = halaman.top + k.y1 * halaman.height
    when (s.bentuk) {
        BentukSorot.ISI -> {
            val tl = Offset(kiri - pad, atas - pad)
            val ukuran = Size(kanan - kiri + 2 * pad, bawah - atas + 2 * pad)
            drawRect(s.warna.copy(alpha = if (s.aktif) 0.36f else 0.2f), tl, ukuran)
            if (s.aktif) drawRect(s.warna, tl, ukuran, style = Stroke(2.dp.toPx()))
        }
        BentukSorot.SISIP -> {
            // Tanda sisip: garis tegak + segitiga kecil di bawah.
            val x = (kiri + kanan) / 2
            val lebarGaris = if (s.aktif) 3.dp.toPx() else 2.dp.toPx()
            drawLine(s.warna, Offset(x, atas - pad), Offset(x, bawah + pad), strokeWidth = lebarGaris)
            val sisi = if (s.aktif) 6.dp.toPx() else 4.dp.toPx()
            val segitiga = androidx.compose.ui.graphics.Path().apply {
                moveTo(x, bawah + pad - sisi * 0.2f)
                lineTo(x - sisi, bawah + pad + sisi)
                lineTo(x + sisi, bawah + pad + sisi)
                close()
            }
            drawPath(segitiga, s.warna)
        }
        BentukSorot.BINGKAI, BentukSorot.BINGKAI_PUTUS -> {
            val tl = Offset(kiri - pad, atas - pad)
            val ukuran = Size(kanan - kiri + 2 * pad, bawah - atas + 2 * pad)
            val putus = s.bentuk == BentukSorot.BINGKAI_PUTUS
            if (!putus) drawRect(s.warna.copy(alpha = if (s.aktif) 0.16f else 0.08f), tl, ukuran)
            drawRect(
                s.warna,
                tl,
                ukuran,
                style = Stroke(
                    width = if (s.aktif) 3.dp.toPx() else 2.dp.toPx(),
                    pathEffect = if (putus) PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 5.dp.toPx())) else null,
                ),
            )
        }
    }
}

private const val LEBAR_RENDER_MAKS = 1440
private const val JEDA_UBIN_MS = 160L
