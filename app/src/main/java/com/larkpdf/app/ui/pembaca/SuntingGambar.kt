package com.larkpdf.app.ui.pembaca

import android.content.res.Resources
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asAndroidColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.larkpdf.app.R
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import com.larkpdf.engine.GalatSunting
import com.larkpdf.engine.ObjekGambar
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Pojok gambar yang bisa ditarik untuk mengubah ukurannya. */
enum class Pojok {
    KIRI_ATAS, KANAN_ATAS, KANAN_BAWAH, KIRI_BAWAH;

    /** Pojok di ujung diagonal yang sama (tetap di tempat saat pojok ini ditarik). */
    val seberang: Pojok get() = entries[(ordinal + 2) % 4]
}

/**
 * Letak gambar: sudut kiri-atas [ka], kanan-atas [kn], dan kiri-bawah [kb] gambarnya seperti
 * tersimpan (piksel pertama di kiri-atas), pecahan halaman. Gambar boleh diputar, dicerminkan,
 * atau keluar sebagian dari halaman. Hitungan sudut memakai [r] = lebar/tinggi halaman, supaya
 * siku tetap siku dan putaran tak memipihkan gambar.
 */
@Immutable
data class Letak(val ka: Offset, val kn: Offset, val kb: Offset) {
    val kanb: Offset get() = kn + kb - ka
    val pusat: Offset get() = (kn + kb) / 2f

    fun sudut(): FloatArray = floatArrayOf(ka.x, ka.y, kn.x, kn.y, kb.x, kb.y)

    fun pojok(p: Pojok): Offset = when (p) {
        Pojok.KIRI_ATAS -> ka
        Pojok.KANAN_ATAS -> kn
        Pojok.KANAN_BAWAH -> kanb
        Pojok.KIRI_BAWAH -> kb
    }

    fun geser(d: Offset) = Letak(ka + d, kn + d, kb + d)

    /** Jarak terjauh antarsudut dua letak (pecahan): gambar yang sama setelah dibulatkan mesin ≈ 0. */
    fun selisih(lain: Letak): Float = maxOf((ka - lain.ka).getDistance(), (kn - lain.kn).getDistance(), (kb - lain.kb).getDistance())

    /** Diperbesar/diperkecil [f] kali dengan [jangkar] tetap (sama di semua arah: rasio gambar terjaga). */
    fun skala(f: Float, jangkar: Offset) = Letak(jangkar + (ka - jangkar) * f, jangkar + (kn - jangkar) * f, jangkar + (kb - jangkar) * f)

    fun batas(): Rect {
        val x = floatArrayOf(ka.x, kn.x, kb.x, kanb.x)
        val y = floatArrayOf(ka.y, kn.y, kb.y, kanb.y)
        return Rect(x.min(), y.min(), x.max(), y.max())
    }

    /** Titik [p] (pecahan) ada di dalam gambar. */
    fun berisi(p: Offset, r: Float): Boolean {
        val u = (kn - ka).setara(r)
        val v = (kb - ka).setara(r)
        val w = (p - ka).setara(r)
        val det = u.x * v.y - u.y * v.x
        if (abs(det) < 1e-12f) return false
        val s = (w.x * v.y - w.y * v.x) / det
        val t = (u.x * w.y - u.y * w.x) / det
        return s in 0f..1f && t in 0f..1f
    }

    /** Diputar 90° searah jarum jam di layar, mengitari pusatnya. */
    fun putar(r: Float): Letak {
        val c = pusat
        fun p(o: Offset): Offset {
            val v = (o - c).setara(r)
            return c + Offset(-v.y, v.x).dariSetara(r)
        }
        return Letak(p(ka), p(kn), p(kb))
    }

    /** Gambar [lebarPx] x [tinggiPx] di dalam letak ini: dimuatkan utuh di tengah, arah dan cerminnya sama. */
    fun muat(lebarPx: Int, tinggiPx: Int, r: Float): Letak {
        val u = (kn - ka).setara(r)
        val v = (kb - ka).setara(r)
        val lu = u.getDistance()
        val lv = v.getDistance()
        if (lu <= 0f || lv <= 0f || lebarPx <= 0 || tinggiPx <= 0) return this
        val rasio = lebarPx.toFloat() / tinggiPx
        val (a, b) = if (lu / lv > rasio) lv * rasio to lv else lu to lu / rasio
        val ue = u / lu * a
        val ve = v / lv * b
        val kaBaru = pusat.setara(r) - ue / 2f - ve / 2f
        return Letak(kaBaru.dariSetara(r), (kaBaru + ue).dariSetara(r), (kaBaru + ve).dariSetara(r))
    }

    /**
     * Pojok [p] ditarik ke [jari] (pecahan): pojok seberangnya tetap, rasio gambar terjaga.
     * Sisi terpendek tak kurang dari [sisiMin] (satuan tinggi halaman).
     */
    fun tarikPojok(p: Pojok, jari: Offset, r: Float, sisiMin: Float): Letak {
        val tetap = pojok(p.seberang)
        val d = (pojok(p) - tetap).setara(r)
        val j = (jari - tetap).setara(r)
        val dd = d.x * d.x + d.y * d.y
        if (dd < 1e-12f) return this
        val pendek = min((kn - ka).setara(r).getDistance(), (kb - ka).setara(r).getDistance())
        // Proyeksi jari pada diagonal: jari yang melenceng dari diagonal tak memipihkan gambar.
        val f = max((j.x * d.x + j.y * d.y) / dd, if (pendek > 0f) sisiMin / pendek else 0f)
        return skala(f, tetap)
    }

    companion object {
        fun dari(s: FloatArray) = Letak(Offset(s[0], s[1]), Offset(s[2], s[3]), Offset(s[4], s[5]))

        /**
         * Gambar baru [lebarPx] x [tinggiPx] tegak di [pusat] (pecahan), selebar [lebar] (pecahan lebar
         * halaman) tetapi tak lebih tinggi dari 80% halaman, dan seluruhnya di dalam halaman.
         */
        fun tegak(pusat: Offset, lebar: Float, lebarPx: Int, tinggiPx: Int, r: Float): Letak {
            var w = lebar * r
            var h = if (lebarPx > 0) w * tinggiPx / lebarPx else w
            if (h > 0.8f) {
                w *= 0.8f / h
                h = 0.8f
            }
            val wf = w / r
            val x = (pusat.x - wf / 2).coerceIn(0f, max(0f, 1f - wf))
            val y = (pusat.y - h / 2).coerceIn(0f, max(0f, 1f - h))
            return Letak(Offset(x, y), Offset(x + wf, y), Offset(x, y + h))
        }
    }
}

/** Pecahan → satuan setara (tinggi halaman = 1). */
private fun Offset.setara(r: Float) = Offset(x * r, y)

private fun Offset.dariSetara(r: Float) = Offset(x / r, y)

/** Gambar yang dipilih di mode Edit gambar. [letak] = letak di layar (bisa sedang digeser); [objek] = di PDF. */
@Immutable
data class GambarAktif(
    val halaman: Int,
    val objek: ObjekGambar,
    val letak: Letak,
    val pratinjau: ImageBitmap? = null,
    /** Pratinjau digambar di [letak] sampai gambar halaman versi ini tampil; MAX selagi digeser/diproses. */
    val versiPratinjau: Int = -1,
) {
    val letakPdf: Letak get() = Letak.dari(objek.sudut)
}

/** Yang dilukis di atas halaman untuk gambar terpilih. */
@Immutable
class TampilGambar(val letak: Letak, val asal: Letak?, val pratinjau: ImageBitmap?, val versiPratinjau: Int)

fun GambarAktif.tampil() = TampilGambar(letak, letakPdf.takeIf { it != letak }, pratinjau, versiPratinjau)

/** Pojok [g] di dekat titik layar [posisi] (≤ [radius] px), di halaman yang tampil di [kotak] (px). */
fun pojokDi(g: Letak, kotak: Rect, posisi: Offset, radius: Float): Pojok? =
    Pojok.entries
        .map { it to Offset(kotak.left + g.pojok(it).x * kotak.width, kotak.top + g.pojok(it).y * kotak.height) }
        .filter { (_, p) -> hypot(p.x - posisi.x, p.y - posisi.y) <= radius }
        .minByOrNull { (_, p) -> hypot(p.x - posisi.x, p.y - posisi.y) }
        ?.first

/**
 * Gambar terpilih: pratinjau di letak barunya (gambar lama masih tampil di halaman sampai dirender
 * ulang, jadi letak lamanya diberi garis putus-putus), bingkai, dan empat pegangan pojok.
 */
fun DrawScope.lukisGambarTerpilih(t: TampilGambar, versiTergambar: Int, aksen: Color, saring: ColorFilter?) {
    fun px(o: Offset) = Offset(o.x * size.width, o.y * size.height)
    fun jalur(l: Letak) = Path().apply {
        val a = px(l.ka)
        moveTo(a.x, a.y)
        px(l.kn).let { lineTo(it.x, it.y) }
        px(l.kanb).let { lineTo(it.x, it.y) }
        px(l.kb).let { lineTo(it.x, it.y) }
        close()
    }
    val tebal = 1.5.dp.toPx()
    val gambar = t.pratinjau
    if (gambar != null && t.versiPratinjau > versiTergambar) {
        t.asal?.let { drawPath(jalur(it), aksen.copy(alpha = 0.7f), style = Stroke(tebal, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())))) }
        val b = gambar.asAndroidBitmap()
        val ka = px(t.letak.ka)
        val kn = px(t.letak.kn)
        val kb = px(t.letak.kb)
        val m = android.graphics.Matrix()
        m.setPolyToPoly(
            floatArrayOf(0f, 0f, b.width.toFloat(), 0f, 0f, b.height.toFloat()), 0,
            floatArrayOf(ka.x, ka.y, kn.x, kn.y, kb.x, kb.y), 0, 3,
        )
        val cat = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG).apply {
            alpha = 235
            colorFilter = saring?.asAndroidColorFilter()
        }
        drawIntoCanvas { it.nativeCanvas.drawBitmap(b, m, cat) }
    }
    drawPath(jalur(t.letak), aksen, style = Stroke(tebal))
    val r = 6.dp.toPx()
    for (p in Pojok.entries) {
        val o = px(t.letak.pojok(p))
        drawCircle(Color.White, r, o)
        drawCircle(aksen, r, o, style = Stroke(2.dp.toPx()))
    }
}

/** Kapsul kecil mode Edit gambar: tanpa pilihan = petunjuk + Tambah; terpilih = Ganti · Putar · Simpan · Hapus. */
@Composable
fun PaletGambar(
    terpilih: Boolean,
    sibuk: Boolean,
    onTambah: () -> Unit,
    onGanti: () -> Unit,
    onPutar: () -> Unit,
    onSimpan: () -> Unit,
    onHapus: () -> Unit,
    bisaUrung: Boolean,
    onUrung: () -> Unit,
    bisaUlang: Boolean,
    onUlang: () -> Unit,
    modifier: Modifier = Modifier,
) {
    KapsulKecil(modifier) {
        if (terpilih) {
            TombolGambar(Ikon.gantiGambar, stringResource(R.string.gambar_ganti), !sibuk, onGanti)
            TombolGambar(Ikon.putar, stringResource(R.string.putar), !sibuk, onPutar)
            TombolGambar(Ikon.unduh, stringResource(R.string.gambar_simpan), !sibuk, onSimpan)
            TombolGambar(Ikon.hapus, stringResource(R.string.gambar_hapus), !sibuk, onHapus, Lark.warna.merah)
        } else {
            Text(stringResource(R.string.gambar_petunjuk), style = Huruf.kecil, color = Lark.warna.teks2, modifier = Modifier.padding(horizontal = 12.dp))
            Garis()
            TombolGambar(Ikon.tambah, stringResource(R.string.gambar_tambah), !sibuk, onTambah)
        }
        if (sibuk) {
            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Lark.warna.aksen, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
            }
        }
        TombolUrungUlang(bisaUrung && !sibuk, onUrung, bisaUlang && !sibuk, onUlang, garisDulu = true)
    }
}

@Composable
private fun TombolGambar(ikon: ImageVector, nama: String, aktif: Boolean, onClick: () -> Unit, warna: Color = Lark.warna.teks) {
    IconButton(onClick = onClick, enabled = aktif) {
        Icon(ikon, contentDescription = nama, tint = if (aktif) warna else Lark.warna.teks3, modifier = Modifier.size(20.dp))
    }
}

/** Pesan untuk edit gambar yang gagal; null = berhasil. */
fun pesanGambar(r: Resources, galat: GalatSunting?): String? = when (galat) {
    null -> null
    GalatSunting.TAK_AMAN -> r.getString(R.string.sunting_galat_tak_aman)
    GalatSunting.FORMAT -> r.getString(R.string.gambar_galat_format)
    GalatSunting.TAK_BISA, GalatSunting.TAK_ADA -> r.getString(R.string.gambar_galat_tak_bisa)
    GalatSunting.HURUF, GalatSunting.GAGAL -> r.getString(R.string.gambar_galat)
}

/** Ukuran gambar [g] dibatasi sisi terpanjang [sisi] px, rasio piksel aslinya tetap. */
fun ukuranGambar(g: ObjekGambar, sisi: Int): Pair<Int, Int> {
    val l = g.lebarPx.coerceAtLeast(1)
    val t = g.tinggiPx.coerceAtLeast(1)
    val f = min(1f, sisi.toFloat() / max(l, t))
    return max(1, (l * f).toInt()) to max(1, (t * f).toInt())
}
