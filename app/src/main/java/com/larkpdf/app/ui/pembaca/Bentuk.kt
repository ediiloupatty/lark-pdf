package com.larkpdf.app.ui.pembaca

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.larkpdf.app.R
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import com.larkpdf.engine.Anotasi
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Bentuk alat Bentuk. [lurus] = ditarik dari pangkal ke ujung (bukan dua pojok kotak). */
enum class JenisBentuk(val mesin: Int, val lurus: Boolean, @param:StringRes val nama: Int) {
    GARIS(Anotasi.GARIS, true, R.string.bentuk_garis),
    PANAH(Anotasi.PANAH, true, R.string.bentuk_panah),
    KOTAK(Anotasi.KOTAK, false, R.string.bentuk_kotak),
    ELIPS(Anotasi.ELIPS, false, R.string.bentuk_elips),
}

val JenisBentuk.ikon: ImageVector
    get() = when (this) {
        JenisBentuk.GARIS -> Ikon.bentukGaris
        JenisBentuk.PANAH -> Ikon.bentukPanah
        JenisBentuk.KOTAK -> Ikon.bentukKotak
        JenisBentuk.ELIPS -> Ikon.bentukElips
    }

/** Tebal garis bentuk dalam poin PDF. */
const val TEBAL_BENTUK_PT = 2f

/** Indeks PALET_PENA bawaan untuk bentuk: merah, warna coretan koreksi. */
const val WARNA_BENTUK_BAWAAN = 2

// Kepala panah terbuka; cermin lark_engine.cpp (SUDUT_PANAH, KEPALA_PANAH_*).
private const val SUDUT_PANAH = 28.0 * PI / 180.0
private const val KEPALA_PANAH_KALI = 3.5f
private const val KEPALA_PANAH_MIN_PT = 8f
private const val KEPALA_PANAH_MAKS = 0.45f

// Garis ditarik mendekati mendatar/tegak/diagonal (kurang dari ini) diluruskan.
private const val SUDUT_LURUS = 4.0 * PI / 180.0

/**
 * Bentuk yang sedang ditarik atau sudah dikirim ke mesin; [awal] dan [akhir] pecahan halaman
 * (pangkal-ujung garis/panah, atau dua pojok kotak/elips).
 */
@Stable
class BentukTertunda(
    override val halaman: Int,
    val jenis: JenisBentuk,
    val awal: Offset,
    val akhir: Offset,
    val warna: Color,
    val tebalPt: Float,
) : Tertunda {
    override var versi by mutableIntStateOf(Int.MAX_VALUE)

    /** Cukup besar untuk disengaja; [lebarPx]/[tinggiPx] = halaman di layar. */
    fun cukupBesar(lebarPx: Float, tinggiPx: Float, minPx: Float): Boolean {
        val w = abs(akhir.x - awal.x) * lebarPx
        val t = abs(akhir.y - awal.y) * tinggiPx
        return if (jenis.lurus) hypot(w, t) >= minPx else max(w, t) >= minPx && min(w, t) >= minPx / 3
    }
}

/**
 * Ujung garis ([bx], [by]) yang hampir mendatar, tegak, atau diagonal 45Â° dari pangkal
 * ([ax], [ay]) diluruskan. Koordinat pecahan; [lebarPx] x [tinggiPx] = ukuran halaman, jadi
 * sudut dihitung di ruang yang tak gepeng. Hasil [x, y], tetap di dalam halaman.
 */
fun luruskan(ax: Float, ay: Float, bx: Float, by: Float, lebarPx: Float, tinggiPx: Float): FloatArray {
    val dx = (bx - ax) * lebarPx
    val dy = (by - ay) * tinggiPx
    val panjang = hypot(dx, dy)
    if (panjang < 1f) return floatArrayOf(bx, by)
    val sudut = atan2(dy.toDouble(), dx.toDouble())
    val terdekat = (sudut / (PI / 4)).roundToInt() * (PI / 4)
    if (abs(sudut - terdekat) >= SUDUT_LURUS) return floatArrayOf(bx, by)
    return floatArrayOf(
        (ax + (cos(terdekat) * panjang / lebarPx).toFloat()).coerceIn(0f, 1f),
        (ay + (sin(terdekat) * panjang / tinggiPx).toFloat()).coerceIn(0f, 1f),
    )
}

/**
 * Dua sayap kepala panah ujung ([bx], [by]) dari pangkal ([ax], [ay]), di ruang yang tak gepeng
 * (piksel atau poin). [tebal] dan [minimum] (panjang sayap terpendek) di ruang yang sama.
 * [kiriX, kiriY, kananX, kananY]; null bila batangnya nol.
 */
fun sayapPanah(ax: Float, ay: Float, bx: Float, by: Float, tebal: Float, minimum: Float): FloatArray? {
    val panjang = hypot(ax - bx, ay - by)
    if (panjang <= 0f) return null
    val dx = (ax - bx) / panjang
    val dy = (ay - by) / panjang
    val sayap = min(max(KEPALA_PANAH_KALI * tebal, minimum), KEPALA_PANAH_MAKS * panjang)
    val c = cos(SUDUT_PANAH).toFloat()
    val s = sin(SUDUT_PANAH).toFloat()
    return floatArrayOf(
        bx + sayap * (dx * c - dy * s), by + sayap * (dx * s + dy * c),
        bx + sayap * (dx * c + dy * s), by + sayap * (-dx * s + dy * c),
    )
}

/**
 * [b] dilukis seperti hasilnya di PDF (garis tumpul, sudut lancip). [skala] = piksel per poin;
 * [ukuran] = halaman di layar.
 */
fun DrawScope.lukisBentuk(b: BentukTertunda, skala: Float, ukuran: Size = size) {
    val tebal = (b.tebalPt * skala).coerceAtLeast(1f)
    val a = Offset(b.awal.x * ukuran.width, b.awal.y * ukuran.height)
    val z = Offset(b.akhir.x * ukuran.width, b.akhir.y * ukuran.height)
    val gaya = Stroke(width = tebal, cap = StrokeCap.Butt, join = StrokeJoin.Miter)
    when (b.jenis) {
        JenisBentuk.GARIS, JenisBentuk.PANAH -> {
            drawLine(b.warna, a, z, strokeWidth = tebal, cap = StrokeCap.Butt)
            if (b.jenis == JenisBentuk.PANAH) {
                sayapPanah(a.x, a.y, z.x, z.y, tebal, KEPALA_PANAH_MIN_PT * skala)?.let { s ->
                    val kepala = Path().apply {
                        moveTo(s[0], s[1])
                        lineTo(z.x, z.y)
                        lineTo(s[2], s[3])
                    }
                    drawPath(kepala, b.warna, style = gaya)
                }
            }
        }
        JenisBentuk.KOTAK, JenisBentuk.ELIPS -> {
            val kiriAtas = Offset(min(a.x, z.x), min(a.y, z.y))
            val sisi = Size(abs(z.x - a.x), abs(z.y - a.y))
            if (b.jenis == JenisBentuk.KOTAK) drawRect(b.warna, kiriAtas, sisi, style = gaya) else drawOval(b.warna, kiriAtas, sisi, style = gaya)
        }
    }
}

/** Kapsul kecil alat Bentuk: jenis bentuk, warna (ketuk = pilihan warna), urung/ulang. */
@Composable
fun PaletBentuk(
    jenis: JenisBentuk,
    onJenis: (JenisBentuk) -> Unit,
    dipilih: Int,
    onWarna: (Int) -> Unit,
    bisaUrung: Boolean,
    onUrung: () -> Unit,
    bisaUlang: Boolean,
    onUlang: () -> Unit,
    modifier: Modifier = Modifier,
) {
    KapsulKecil(modifier) {
        JenisBentuk.entries.forEach { j ->
            val aktif = j == jenis
            TombolBulat(j.ikon, stringResource(j.nama), aktif, Role.RadioButton) { onJenis(j) }
        }
        Garis()
        var pilihWarna by remember { mutableStateOf(false) }
        val w = PALET_PENA[dipilih.coerceIn(0, PALET_PENA.lastIndex)]
        val nama = stringResource(R.string.warna)
        Box {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .selectable(selected = pilihWarna, role = Role.Button, onClick = { pilihWarna = true })
                    .semantics { contentDescription = nama },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(22.dp).clip(CircleShape).background(w.warna))
            }
            DropdownMenu(expanded = pilihWarna, onDismissRequest = { pilihWarna = false }, containerColor = Lark.warna.kapsul) {
                Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    PALET_PENA.forEachIndexed { i, p ->
                        val aktif = i == dipilih
                        val namaWarna = stringResource(p.nama)
                        Box(
                            Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .selectable(selected = aktif, role = Role.RadioButton, onClick = {
                                    pilihWarna = false
                                    onWarna(i)
                                })
                                .semantics { contentDescription = namaWarna },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier
                                    .size(if (aktif) 26.dp else 22.dp)
                                    .then(if (aktif) Modifier.border(2.dp, Lark.warna.teks, CircleShape).padding(4.dp) else Modifier)
                                    .clip(CircleShape)
                                    .background(p.warna),
                            )
                        }
                    }
                }
            }
        }
        TombolUrungUlang(bisaUrung, onUrung, bisaUlang, onUlang, garisDulu = true)
    }
}
