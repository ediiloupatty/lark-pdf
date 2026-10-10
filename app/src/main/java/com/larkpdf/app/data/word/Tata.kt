package com.larkpdf.app.data.word

import com.larkpdf.engine.FontPdf
import com.larkpdf.engine.GambarPdf
import com.larkpdf.engine.GarisPdf
import com.larkpdf.engine.PotongTeks
import com.larkpdf.engine.StrukturHalaman
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Tata letak PDF → Word: potongan teks, gambar, dan garis tiap halaman disusun jadi paragraf,
 * tabel, dan gambar yang bisa diedit. Teks mengalir lagi di Word, jadi yang dijaga adalah urutan
 * baca, indentasi, rata, jarak, gaya huruf, garis bawah, tab, dan tabel bergaris.
 */
object Tata {
    /** Halaman berurutan → bagian Word (halaman berukuran sama digabung; tiap halaman PDF mulai di halaman baru). */
    fun susun(halaman: List<StrukturHalaman>): List<Bagian> {
        val bagian = ArrayList<Bagian>()
        var i = 0
        while (i < halaman.size) {
            var j = i + 1
            while (j < halaman.size && abs(halaman[j].lebar - halaman[i].lebar) < 1f && abs(halaman[j].tinggi - halaman[i].tinggi) < 1f) j++
            val tepian = CariTepian.cari(halaman.subList(i, j))
            val kelompok = tepian.halaman
            val m = tepian.batasi(margin(kelompok), halaman[i].tinggi)
            val blok = ArrayList<Blok>()
            val gambar = HashMap<KunciGambar, GambarPdf>()
            kelompok.forEachIndexed { k, s ->
                val sh = SusunHalaman(s, i + k, m)
                val isi = sh.susun(pisah = k > 0)
                sh.semuaGambar.forEach { g -> gambar[KunciGambar(i + k, g.indeks)] = g }
                blok += isi.ifEmpty { listOf(Paragraf(emptyList(), pisahHalaman = k > 0, ukuranTanda = 1f)) }
            }
            bagian += Bagian(halaman[i].lebar, halaman[i].tinggi, m, blok, tepian.kepala(m), tepian.kaki(m), tepian.nomor, gambar)
            i = j
        }
        return bagian
    }

    /** Margin bagian dari isi semua halamannya: teks mulai di tempat yang sama seperti di PDF. */
    internal fun margin(halaman: List<StrukturHalaman>): Margin {
        val lebar = halaman.first().lebar
        val tinggi = halaman.first().tinggi
        var x0 = Float.MAX_VALUE
        var x1 = -Float.MAX_VALUE
        var y0 = Float.MAX_VALUE
        var y1 = -Float.MAX_VALUE
        for (s in halaman) {
            for (t in s.teks) {
                if (t.tegak || t.teks.isBlank()) continue
                x0 = min(x0, t.x0)
                x1 = max(x1, t.x1)
                y0 = min(y0, t.y0)
                y1 = max(y1, t.y1)
            }
            for (g in s.gambar) {
                if ((g.x1 - g.x0) * (g.y1 - g.y0) > 0.5f * s.lebar * s.tinggi) continue
                x0 = min(x0, g.x0)
                y0 = min(y0, g.y0)
                y1 = max(y1, g.y1)
            }
        }
        if (x0 > x1) return Margin(72f, 72f, 72f, 72f)
        // Tepi kanan teks = kerumunan ujung baris paling kanan (baris rata kanan-kiri), bukan baris
        // terpanjang: catatan kaki/lisensi yang menjorok ke margin tak boleh melebarkan teks.
        val ujung = ArrayList<Float>()
        for (s in halaman) {
            s.teks.filter { !it.tegak && it.teks.isNotBlank() }.groupBy { (it.dasar / 2f).roundToInt() }.values.forEach { b -> ujung += b.maxOf { it.x1 } }
        }
        ujung.sort()
        val cukup = max(3, ujung.size / 20)
        var i = ujung.size - 1
        while (i >= 0) {
            var j = i
            while (j > 0 && ujung[i] - ujung[j - 1] <= 1.5f) j--
            if (i - j + 1 >= cukup) {
                x1 = ujung[i]
                break
            }
            i = j - 1
        }
        return Margin(
            kiri = x0.coerceIn(14f, lebar * 0.3f),
            // Sedikit lebih sempit dari ujung baris terpanjang: huruf terakhir baris rata kanan-kiri melewati margin.
            kanan = (lebar - x1 + 0.5f).coerceIn(14f, lebar * 0.3f),
            atas = (y0 - 2f).coerceIn(14f, tinggi * 0.3f),
            bawah = (tinggi - y1 - 6f).coerceIn(14f, 72f),
        )
    }

    /** Nama font Word dari font PDF ("ABCDEF+TimesNewRomanPS-BoldMT" → "Times New Roman"). */
    fun namaFont(f: FontPdf?, teks: String = ""): String {
        if (f == null) return BAWAAN
        var n = f.basis
        if (n.length > 7 && n[6] == '+' && n.take(6).all { it in 'A'..'Z' }) n = n.substring(7)
        n = n.substringBefore(',').substringBefore('-')
        for (akhir in listOf("PSMT", "PS", "MT")) if (n.length > akhir.length + 2) n = n.removeSuffix(akhir)
        val kenal = FONT_DIKENAL[n.lowercase()]
        val nama = when {
            kenal != null -> kenal
            n.isEmpty() || GENERIK.matches(n) -> f.keluarga.takeIf { it.isNotBlank() && !GENERIK.matches(it) }
            else -> pisahKapital(n)
        } ?: if (f.lebarTetap) "Courier New" else if (f.serif) "Times New Roman" else BAWAAN
        // Simbol PDF yang sudah berupa Unicode biasa (•, ✓) lebih aman dengan font biasa.
        if ((nama == "Symbol" || nama == "Wingdings") && teks.none { it in ''..'' }) return BAWAAN
        return nama
    }

    private fun pisahKapital(n: String): String {
        val b = StringBuilder()
        n.forEachIndexed { i, c ->
            if (i > 0 && c.isUpperCase() && (n[i - 1].isLowerCase() || (i + 1 < n.length && n[i + 1].isLowerCase() && n[i - 1].isUpperCase()))) b.append(' ')
            b.append(c)
        }
        return b.toString()
    }

    const val BAWAAN = "Calibri"
    private val GENERIK = Regex("^(F\\d+|T\\d+(_\\d+)?|C\\d+_\\d+|CIDFont.*|Font\\d*|[A-Z]?\\d+)$")
    private val FONT_DIKENAL = mapOf(
        "helvetica" to "Arial",
        "arial" to "Arial",
        "times" to "Times New Roman",
        "timesnewroman" to "Times New Roman",
        "courier" to "Courier New",
        "couriernew" to "Courier New",
        "symbol" to "Symbol",
        "zapfdingbats" to "Wingdings",
        "calibri" to "Calibri",
        "cambria" to "Cambria",
        "arialnarrow" to "Arial Narrow",
        "segoeui" to "Segoe UI",
    )
}

// ---- Bahan --------------------------------------------------------------------------------

private class Span(val p: PotongTeks) {
    val garisBawah = ArrayList<ClosedFloatingPointRange<Float>>()
    val x0 get() = p.x0
    val x1 get() = p.x1
}

private class Baris(val span: List<Span>) {
    val x0 = span.minOf { it.x0 }
    val x1 = span.maxOf { it.x1 }
    val y0 = span.minOf { it.p.y0 }
    val y1 = span.maxOf { it.p.y1 }
    val utama = span.maxBy { it.p.teks.length }
    val dasar get() = utama.p.dasar
    val ukuran get() = utama.p.ukuran
    val tegak = span.any { it.p.tegak }
    val tebal = span.all { it.p.tebal }
    var segmen: List<Segmen>? = null
}

private class Segmen(val span: List<Span>) {
    val x0 = span.first().x0
    val x1 = span.maxOf { it.x1 }
    val teks get() = span.joinToString(" ") { it.p.teks }.trim()
}

/** Wilayah aliran teks: [x0]..[x1] tempat baris membungkus, [dasar] titik nol indentasi, [rataX0]..[rataX1] acuan rata tengah/kanan. */
private data class Konteks(
    val x0: Float,
    val x1: Float,
    val dasar: Float,
    val rataX0: Float,
    val rataX1: Float,
    /** Pita berkolom (0 = tanpa kolom) dan kolom ke berapa di pita itu. */
    val pita: Int = 0,
    val kolom: Int = 0,
)

private sealed class Benda(val x0: Float, val y0: Float, val x1: Float, val y1: Float)
private class BendaTeks(val span: Span) : Benda(span.p.x0, span.p.y0, span.p.x1, span.p.y1)
private class BendaGambar(val g: GambarPdf) : Benda(g.x0, g.y0, g.x1, g.y1)
private class BendaGaris(val garis: GarisParagraf, x0: Float, y: Float, x1: Float) : Benda(x0, y, x1, y)
private class BendaTabel(val tabel: Tabel, x0: Float, y0: Float, x1: Float, y1: Float) : Benda(x0, y0, x1, y1)

private sealed class Unsur(val k: Konteks) {
    abstract val y0: Float
}

private class UBaris(val baris: Baris, k: Konteks) : Unsur(k) {
    override val y0 get() = baris.y0
}

private class UBenda(val b: Benda, k: Konteks, val apung: Boolean) : Unsur(k) {
    override val y0 get() = b.y0
}

private val PENANDA = Regex("^([•·▪■□◦○●‣⁃–—*✓➢➤►\\-]|\\(?([0-9]{1,3}|[a-zA-Z]|[ivxIVX]{1,4})[.)])$")
private val AWAL_DAFTAR = Regex("^([•·▪■□◦○●‣⁃*✓➢➤►]\\s|\\(?([0-9]{1,3}|[a-zA-Z]|[ivxIVX]{1,4})[.)]\\s)")
private const val LUNAK = '­'

// ---- Satu halaman ---------------------------------------------------------------------------

private class SusunHalaman(val s: StrukturHalaman, val nomor: Int, val m: Margin) {
    val kiriIsi = m.kiri
    val kananIsi = s.lebar - m.kanan
    val lebarIsi = kananIsi - kiriIsi
    val akar = Konteks(kiriIsi, kananIsi, kiriIsi, kiriIsi, kananIsi)
    val span = s.teks.filter { it.teks.isNotBlank() }.map { Span(it) }.toMutableList()
    val gambar = s.gambar.toMutableList()

    /** Gambar halaman ini termasuk wilayah vektor (diisi saat [susun]). */
    val semuaGambar = ArrayList<GambarPdf>()
    val pitch = HashMap<Int, Float>()

    /** Pita berkolom di halaman ini: lebar kolom dan jaraknya. */
    val pita = HashMap<Int, PisahKolom>()

    fun susun(pisah: Boolean): List<Blok> {
        // Halaman pindaian ber-OCR: lapisan teks tak terlihat menggantikan gambar pindaiannya.
        val samar = span.filter { it.p.samar }.sumOf { sp -> sp.p.teks.count { it.isLetterOrDigit() } }
        if (samar >= 20) gambar.removeAll { (it.x1 - it.x0) * (it.y1 - it.y0) >= 0.4f * s.lebar * s.tinggi }
        // Gambar latar (≥ separuh halaman) tak ikut dipotong-potong; diletakkan di belakang teks.
        val latar = gambar.filter { (it.x1 - it.x0) * (it.y1 - it.y0) >= 0.5f * s.lebar * s.tinggi && span.isNotEmpty() }
        gambar.removeAll(latar.toSet())

        val benda = ArrayList<Benda>()
        val sisaGaris = tabel(benda)
        wilayahVektor(benda)
        semuaGambar += gambar
        semuaGambar += latar
        benda += garisBawahDanPemisah(sisaGaris)
        span.forEach { benda += BendaTeks(it) }
        gambar.forEach { benda += BendaGambar(it) }

        val daun = ArrayList<Pair<List<Benda>, Konteks>>()
        potong(benda, akar, daun)
        val unsur = ArrayList<Unsur>()
        for ((isi, k) in daun) unsur += unsurDaun(isi, k)
        hitungPitch(unsur)

        val rakit = Perakit(this, m.atas, pisah)
        latar.forEach { g -> rakit.apung(GambarApung(KunciGambar(nomor, g.indeks), g.x0, g.y0, g.x1 - g.x0, g.y1 - g.y0, belakang = true)) }
        unsur.forEach { rakit.tambah(it) }
        return rakit.selesai()
    }

    // ---- Tabel bergaris ----

    private class Gar(val pos: Float, var a: Float, var b: Float, val tebal: Float, val warna: Int)

    private fun gabung(garis: List<GarisPdf>, datar: Boolean): MutableList<Gar> {
        val g = garis.map { if (datar) Gar(it.y0, it.x0, it.x1, it.tebal, it.warna) else Gar(it.x0, it.y0, it.y1, it.tebal, it.warna) }
            .sortedWith(compareBy({ it.pos }, { it.a }))
        val hasil = ArrayList<Gar>()
        for (x in g) {
            val lalu = hasil.lastOrNull { abs(it.pos - x.pos) <= 1f && x.a <= it.b + 1.5f }
            if (lalu != null) lalu.b = max(lalu.b, x.b) else hasil += Gar(x.pos, x.a, x.b, x.tebal, x.warna)
        }
        return hasil
    }

    /** Tabel dari garis yang saling bersilangan. Mengembalikan garis yang bukan bagian tabel. */
    private fun tabel(benda: MutableList<Benda>): List<GarisPdf> {
        val h = gabung(s.garis.filter { it.datar }, true)
        val v = gabung(s.garis.filter { !it.datar }, false)
        val induk = IntArray(h.size + v.size) { it }
        fun cari(i: Int): Int {
            var x = i
            while (induk[x] != x) x = induk[x]
            return x
        }
        for ((i, a) in h.withIndex()) for ((j, b) in v.withIndex()) {
            if (b.pos >= a.a - 2f && b.pos <= a.b + 2f && a.pos >= b.a - 2f && a.pos <= b.b + 2f) induk[cari(i)] = cari(h.size + j)
        }
        val komponen = (0 until h.size + v.size).groupBy { cari(it) }.values
        val dipakai = HashSet<Int>()
        for (kom in komponen) {
            val hh = kom.filter { it < h.size }.map { h[it] }
            val vv = kom.filter { it >= h.size }.map { v[it - h.size] }
            if (hh.size < 2 || vv.size < 2) continue
            val xs = kelompokPos(vv.map { it.pos })
            val ys = kelompokPos(hh.map { it.pos })
            if (xs.size < 2 || ys.size < 2) continue
            val luas = (xs.last() - xs.first()) * (ys.last() - ys.first())
            if (xs.size == 2 && ys.size == 2 && luas > 0.5f * s.lebar * s.tinggi) continue  // bingkai halaman
            val t = bangunTabel(xs, ys, hh, vv) ?: continue
            benda += BendaTabel(t, xs.first(), ys.first(), xs.last(), ys.last())
            dipakai += kom.filter { it < h.size }
        }
        tabelMendatar(h.indices.filter { it !in dipakai }.map { h[it] }, benda)
        // Garis asli yang tak tertutup tabel mana pun.
        val tabelKotak = benda.filterIsInstance<BendaTabel>()
        return s.garis.filter { g -> tabelKotak.none { t -> g.x0 >= t.x0 - 2 && g.x1 <= t.x1 + 2 && g.y0 >= t.y0 - 2 && g.y1 <= t.y1 + 2 } }
    }

    /**
     * Tabel bergaris mendatar saja (gaya jurnal: garis atas, bawah kepala, bawah): dua garis sejajar
     * selebar sama atau lebih, teks di antaranya tersusun dalam kolom. Kolom dari celah tegak yang
     * kosong di semua baris; satu baris teks = satu baris tabel.
     */
    private fun tabelMendatar(garis: List<Gar>, benda: MutableList<Benda>) {
        val sisa = garis.filter { it.b - it.a >= 0.2f * lebarIsi }.sortedBy { it.pos }.toMutableList()
        while (sisa.isNotEmpty()) {
            val a = sisa.removeAt(0)
            val sejajar = arrayListOf(a)
            sisa.filter { abs(it.a - a.a) <= 3f && abs(it.b - a.b) <= 3f }.forEach { sejajar += it }
            sisa.removeAll(sejajar.toSet())
            // Dua tabel bergaris sama lebar di satu halaman: pecah di antara garis yang mengapit
            // paragraf biasa (baris tanpa celah kolom), bukan baris tabel.
            var mulai = 0
            for (i in 0 until sejajar.size - 1) {
                val g0 = sejajar[i]
                val g1 = sejajar[i + 1]
                val di = span.filter { sp -> (sp.x0 + sp.x1) / 2 in g0.a..g0.b && (sp.p.y0 + sp.p.y1) / 2 in g0.pos..g1.pos }
                val brs = kelompokBaris(di)
                val berkolom = brs.count { b -> b.span.zipWithNext().any { (p, q) -> q.x0 - p.x1 >= 0.8f * q.p.ukuran } }
                if (brs.isNotEmpty() && berkolom * 2 < brs.size) {
                    tabelMendatarDari(sejajar.subList(mulai, i + 1), benda)
                    mulai = i + 1
                }
            }
            tabelMendatarDari(sejajar.subList(mulai, sejajar.size), benda)
        }
    }

    private fun tabelMendatarDari(grup: List<Gar>, benda: MutableList<Benda>) {
        if (grup.size < 2) return
        val x0 = grup.minOf { it.a }
        val x1 = grup.maxOf { it.b }
        val y0 = grup.first().pos
        val y1 = grup.last().pos
        val isi = span.filter { sp -> !sp.p.tegak && (sp.x0 + sp.x1) / 2 in x0..x1 && (sp.p.y0 + sp.p.y1) / 2 in y0..y1 }
        val baris = kelompokBaris(isi)
        if (baris.size < 2) return
        // Kolom: rentang mendatar teks digabung; celah di antaranya memisah kolom.
        val rentang = ArrayList<FloatArray>()
        for (sp in isi.sortedBy { it.x0 }) {
            val r = rentang.lastOrNull()
            if (r != null && sp.x0 <= r[1] + 4f) r[1] = max(r[1], sp.x1) else rentang += floatArrayOf(sp.x0, sp.x1)
        }
        if (rentang.size < 2) return
        val batas = listOf(x0) + rentang.zipWithNext { p, q -> (p[1] + q[0]) / 2 } + listOf(x1)
        fun kolomDari(x: Float) = (0 until batas.size - 1).firstOrNull { x <= batas[it + 1] } ?: (batas.size - 2)
        val berkolom = baris.count { b -> b.span.map { kolomDari((it.x0 + it.x1) / 2) }.distinct().size >= 2 }
        if (berkolom * 2 < baris.size) return
        // Batas baris: garis di antara dua baris teks dipakai apa adanya, selain itu titik tengah.
        val tepiBaris = ArrayList<Float>()
        tepiBaris += y0
        for (r in 0 until baris.size - 1) {
            val g = grup.firstOrNull { it.pos > baris[r].dasar && it.pos < baris[r + 1].y0 }
            tepiBaris += g?.pos ?: ((baris[r].y1 + baris[r + 1].y0) / 2)
        }
        tepiBaris += y1
        fun garisDi(y: Float) = grup.firstOrNull { abs(it.pos - y) <= 1.5f }?.let { Tepi(it.tebal, it.warna) }
        val barisTabel = baris.mapIndexed { r, b ->
            BarisTabel(tepiBaris[r + 1] - tepiBaris[r], (0 until batas.size - 1).map { c ->
                val dalam = b.span.filter { kolomDari((it.x0 + it.x1) / 2) == c }
                Sel(
                    lebar = batas[c + 1] - batas[c],
                    rentang = 1,
                    gabung = Gabung.TIDAK,
                    isi = isiSel(dalam, emptyList(), batas[c], batas[c + 1], tepiBaris[r]),
                    arsir = arsirDi(batas[c], tepiBaris[r], batas[c + 1], tepiBaris[r + 1]),
                    atas = garisDi(tepiBaris[r]),
                    bawah = garisDi(tepiBaris[r + 1]),
                    kiri = null,
                    kanan = null,
                )
            })
        }
        span.removeAll(isi.toSet())
        benda += BendaTabel(Tabel(batas.zipWithNext { p, q -> q - p }, barisTabel, x0 - kiriIsi), x0, y0, x1, y1)
    }

    /**
     * Gambar vektor tanpa teks (rumus yang digambar sebagai garis, grafik, diagram) dijadikan gambar
     * hasil render wilayahnya. Wilayah yang kebanyakan teks (kotak teks berbingkai) dibiarkan jadi teks.
     */
    private fun wilayahVektor(benda: List<Benda>) {
        val tabel = benda.filterIsInstance<BendaTabel>()
        val kotak = s.vektor.filter { v ->
            tabel.none { t -> v.x0 >= t.x0 - 2 && v.x1 <= t.x1 + 2 && v.y0 >= t.y0 - 2 && v.y1 <= t.y1 + 2 } &&
                gambar.none { g -> v.x0 >= g.x0 - 2 && v.x1 <= g.x1 + 2 && v.y0 >= g.y0 - 2 && v.y1 <= g.y1 + 2 }
        }.map { floatArrayOf(it.x0, it.y0, it.x1, it.y1) }.toMutableList()
        // Gabung kotak yang bersentuhan/berdekatan sampai tak ada lagi yang bisa digabung.
        val jarak = 5f
        var berubah = true
        while (berubah) {
            berubah = false
            var i = 0
            while (i < kotak.size) {
                var j = i + 1
                while (j < kotak.size) {
                    val a = kotak[i]
                    val b = kotak[j]
                    val dekat = b[0] <= a[2] + jarak && a[0] <= b[2] + jarak && b[1] <= a[3] + jarak && a[1] <= b[3] + jarak
                    // Sebaris (rumus): celah mendatar sampai ~2 em masih satu wilayah.
                    val sebaris = min(a[3], b[3]) - max(a[1], b[1]) >= 0.5f * min(a[3] - a[1], b[3] - b[1]) &&
                        b[0] <= a[2] + 20f && a[0] <= b[2] + 20f
                    if (dekat || sebaris) {
                        a[0] = min(a[0], b[0]); a[1] = min(a[1], b[1]); a[2] = max(a[2], b[2]); a[3] = max(a[3], b[3])
                        kotak.removeAt(j)
                        berubah = true
                    } else {
                        j++
                    }
                }
                i++
            }
        }
        var n = 0
        for (k in kotak) {
            val w = k[2] - k[0]
            val h = k[3] - k[1]
            if (w * h < 30f || max(w, h) < 6f || w * h > 0.6f * s.lebar * s.tinggi) continue
            val dalam = span.filter { sp -> (sp.x0 + sp.x1) / 2 in k[0]..k[2] && (sp.p.y0 + sp.p.y1) / 2 in k[1]..k[3] }
            val luasTeks = dalam.sumOf { ((it.x1 - it.x0) * (it.p.y1 - it.p.y0)).toDouble() }
            if (luasTeks > 0.35 * w * h) continue
            span.removeAll(dalam.toSet())
            val x0 = k[0] - 1f
            val y0 = k[1] - 1f
            val x1 = k[2] + 1f
            val y1 = k[3] + 1f
            val skala = min(DPI_VEKTOR / 72f, 2000f / max(x1 - x0, y1 - y0))
            gambar += GambarPdf(VEKTOR + n++, x0, y0, x1, y1, ((x1 - x0) * skala).roundToInt().coerceAtLeast(1), ((y1 - y0) * skala).roundToInt().coerceAtLeast(1), 0, false)
        }
    }

    private fun kelompokPos(pos: List<Float>): List<Float> {
        val hasil = ArrayList<Float>()
        for (p in pos.sorted()) if (hasil.isEmpty() || p - hasil.last() > 2f) hasil += p
        return hasil
    }

    private fun bangunTabel(xs: List<Float>, ys: List<Float>, hh: List<Gar>, vv: List<Gar>): Tabel? {
        val r = ys.size - 1
        val c = xs.size - 1
        fun tepiTegak(x: Float, ya: Float, yb: Float): Tepi? = vv.firstOrNull { g ->
            abs(g.pos - x) <= 2f && min(g.b, yb) - max(g.a, ya) >= 0.7f * (yb - ya)
        }?.let { Tepi(it.tebal, it.warna) }
        fun tepiDatar(y: Float, xa: Float, xb: Float): Tepi? = hh.firstOrNull { g ->
            abs(g.pos - y) <= 2f && min(g.b, xb) - max(g.a, xa) >= 0.7f * (xb - xa)
        }?.let { Tepi(it.tebal, it.warna) }

        // Sel per baris: kolom tanpa garis tegak di antaranya digabung.
        class SelGrid(val baris: Int, val c0: Int, val c1: Int) {
            var akar: SelGrid = this
            var lanjut = false
            var punyaLanjutan = false
        }
        val grid = Array(r) { b ->
            val sel = ArrayList<SelGrid>()
            var k = 0
            while (k < c) {
                var e = k
                while (e < c - 1 && tepiTegak(xs[e + 1], ys[b], ys[b + 1]) == null) e++
                sel += SelGrid(b, k, e)
                k = e + 1
            }
            sel
        }
        // Gabung tegak: tak ada garis datar di antara dua sel berkolom sama.
        for (b in 1 until r) for (sel in grid[b]) {
            val atas = grid[b - 1].firstOrNull { it.c0 == sel.c0 && it.c1 == sel.c1 } ?: continue
            if (tepiDatar(ys[b], xs[sel.c0], xs[sel.c1 + 1]) != null) continue
            sel.lanjut = true
            sel.akar = atas.akar
            atas.punyaLanjutan = true
        }
        // Isi: teks dan gambar masuk sel menurut titik tengahnya.
        fun selDi(x: Float, y: Float): SelGrid? {
            if (x < xs.first() || x > xs.last() || y < ys.first() || y > ys.last()) return null
            val kol = (0 until c).firstOrNull { x <= xs[it + 1] } ?: (c - 1)
            val bar = (0 until r).firstOrNull { y <= ys[it + 1] } ?: (r - 1)
            return grid[bar].firstOrNull { kol in it.c0..it.c1 }?.akar
        }
        val isiSpan = HashMap<SelGrid, MutableList<Span>>()
        val isiGambar = HashMap<SelGrid, MutableList<GambarPdf>>()
        val ambilSpan = span.filter { sp -> selDi((sp.x0 + sp.x1) / 2, (sp.p.y0 + sp.p.y1) / 2)?.let { isiSpan.getOrPut(it) { ArrayList() }.add(sp) } != null }
        val ambilGambar = gambar.filter { g -> selDi((g.x0 + g.x1) / 2, (g.y0 + g.y1) / 2)?.let { isiGambar.getOrPut(it) { ArrayList() }.add(g) } != null }
        if (ambilSpan.isEmpty() && ambilGambar.isEmpty()) return null
        span.removeAll(ambilSpan.toSet())
        gambar.removeAll(ambilGambar.toSet())

        val baris = (0 until r).map { b ->
            BarisTabel(ys[b + 1] - ys[b], grid[b].map { sel ->
                val akar = sel.akar
                val akhirBaris = generateSequence(akar.baris) { it + 1 }.takeWhile { it < r }.last { bb -> bb == akar.baris || grid[bb].any { it.lanjut && it.akar === akar } }
                val x0 = xs[sel.c0]
                val x1 = xs[sel.c1 + 1]
                val isi = if (sel.lanjut) {
                    listOf(Paragraf(emptyList(), ukuranTanda = 1f))
                } else {
                    isiSel(isiSpan[sel].orEmpty(), isiGambar[sel].orEmpty(), x0, x1, ys[b])
                }
                val kotakY1 = ys[akhirBaris + 1]
                Sel(
                    lebar = x1 - x0,
                    rentang = sel.c1 - sel.c0 + 1,
                    gabung = if (sel.lanjut) Gabung.LANJUT else if (sel.punyaLanjutan) Gabung.AWAL else Gabung.TIDAK,
                    isi = isi,
                    arsir = arsirDi(x0, ys[akar.baris], x1, kotakY1),
                    atas = if (sel.lanjut) null else tepiDatar(ys[b], x0, x1),
                    bawah = if (sel.punyaLanjutan) null else tepiDatar(ys[b + 1], x0, x1),
                    kiri = tepiTegak(x0, ys[b], ys[b + 1]),
                    kanan = tepiTegak(x1, ys[b], ys[b + 1]),
                )
            })
        }
        return Tabel(xs.zipWithNext { a, b -> b - a }, baris, xs.first() - kiriIsi)
    }

    private fun arsirDi(x0: Float, y0: Float, x1: Float, y1: Float): Int? {
        val luas = (x1 - x0) * (y1 - y0)
        return s.arsir.filter { a -> (min(a.x1, x1) - max(a.x0, x0)).coerceAtLeast(0f) * (min(a.y1, y1) - max(a.y0, y0)).coerceAtLeast(0f) >= 0.7f * luas }
            .maxByOrNull { (it.x1 - it.x0) * (it.y1 - it.y0) }?.warna
    }

    private fun isiSel(sp: List<Span>, gb: List<GambarPdf>, x0: Float, x1: Float, y0: Float): List<Paragraf> {
        val dalam = Konteks(x0 + SEL_TEPI, x1 - SEL_TEPI, x0 + SEL_TEPI, x0 + SEL_TEPI, x1 - SEL_TEPI)
        val unsur = ArrayList<Unsur>()
        kelompokBaris(sp).forEach { unsur += UBaris(it, dalam) }
        gb.forEach { unsur += UBenda(BendaGambar(it), dalam, apung = false) }
        unsur.sortBy { it.y0 }
        val rakit = Perakit(this, y0, pisah = false, sel = true)
        unsur.forEach { rakit.tambah(it) }
        return rakit.selesai().filterIsInstance<Paragraf>().ifEmpty { listOf(Paragraf(emptyList())) }
    }

    // ---- Garis bawah teks dan garis pemisah ----

    private fun garisBawahDanPemisah(garis: List<GarisPdf>): List<Benda> {
        val pemisah = ArrayList<GarisPdf>()
        for (g in garis) {
            if (!g.datar) continue
            var kena = false
            if (g.tebal <= 2.5f) {
                val sentuh = span.filter { sp ->
                    val u = sp.p.ukuran
                    !sp.p.tegak && g.y0 >= sp.p.dasar - 0.05f * u && g.y0 <= sp.p.dasar + 0.4f * u &&
                        min(g.x1, sp.x1) - max(g.x0, sp.x0) >= min(2f, 0.3f * (sp.x1 - sp.x0))
                }
                // Garis bawah tak lebih panjang dari teks yang digarisbawahi; yang lebih panjang = garis tabel/pemisah.
                if (sentuh.isNotEmpty() && g.x0 >= sentuh.minOf { it.x0 } - 3f && g.x1 <= sentuh.maxOf { it.x1 } + 3f) {
                    for (sp in sentuh) sp.garisBawah += max(g.x0, sp.x0)..min(g.x1, sp.x1)
                    kena = true
                }
            }
            if (!kena && g.x1 - g.x0 >= 0.3f * lebarIsi) pemisah += g
        }
        // Dua garis sejajar berdekatan (kop surat) = garis ganda.
        val hasil = ArrayList<Benda>()
        val urut = pemisah.sortedBy { it.y0 }.toMutableList()
        while (urut.isNotEmpty()) {
            val a = urut.removeAt(0)
            val b = urut.firstOrNull { it.y0 - a.y0 in 0.5f..5f && min(it.x1, a.x1) - max(it.x0, a.x0) >= 0.8f * (a.x1 - a.x0) }
            if (b != null) urut.remove(b)
            val ganda = b != null
            hasil += BendaGaris(GarisParagraf(ganda, if (ganda) a.tebal + b!!.tebal else a.tebal, a.warna), a.x0, a.y0, a.x1)
        }
        return hasil
    }

    // ---- Urutan baca: potong XY ----

    private fun potong(benda: List<Benda>, k: Konteks, keluar: MutableList<Pair<List<Benda>, Konteks>>) {
        if (benda.size <= 1) {
            if (benda.isNotEmpty()) keluar += benda to k
            return
        }
        val datar = celahDatar(benda)
        val maksDatar = datar.maxOfOrNull { it.second } ?: 0f
        val tegak = celahTegak(benda)
        if (tegak != null && tegak.second >= maksDatar) {
            val (kiri, kanan) = benda.partition { (it.x0 + it.x1) / 2 < tegak.first }
            val lk = kiri.maxOf { it.x1 } - kiri.minOf { it.x0 }
            val lka = kanan.maxOf { it.x1 } - kanan.minOf { it.x0 }
            // Kolom teks lebar mengalir sendiri; blok sempit (mis. dua tanda tangan) tetap di posisinya.
            val relatif = lk >= 0.38f * lebarIsi && lka >= 0.38f * lebarIsi
            val kx1 = kiri.maxOf { it.x1 }
            val nx0 = kanan.minOf { it.x0 }
            // Dua kolom teks di halaman (bukan di dalam kolom lain) jadi kolom Word sungguhan.
            val idPita = if (relatif && k.pita == 0 && kx1 > kiriIsi && nx0 < kananIsi) nomor * 1000 + pita.size + 1 else 0
            if (idPita != 0) pita[idPita] = PisahKolom(listOf(kx1 - kiriIsi, kananIsi - nx0), listOf(nx0 - kx1))
            listOf(kiri, kanan).forEachIndexed { i, sisi ->
                val x0 = sisi.minOf { it.x0 }
                val x1 = sisi.maxOf { it.x1 }
                val baru = when {
                    idPita != 0 && i == 0 -> Konteks(x0, x1, kiriIsi, kiriIsi, x1, idPita, 0)
                    idPita != 0 -> Konteks(x0, x1, x0, x0, kananIsi, idPita, 1)
                    relatif -> Konteks(x0, x1, x0, x0, x1, k.pita, k.kolom)
                    else -> k.copy(x0 = x0, x1 = x1)
                }
                potong(sisi, baru, keluar)
            }
            return
        }
        if (datar.isEmpty()) {
            keluar += benda to k
            return
        }
        val batas = datar.filter { it.second >= maksDatar - 0.5f }.map { it.first }.sorted()
        val pita = List(batas.size + 1) { ArrayList<Benda>() }
        for (b in benda) {
            val cy = (b.y0 + b.y1) / 2
            pita[batas.count { it < cy }] += b
        }
        pita.filter { it.isNotEmpty() }.forEach { potong(it, k, keluar) }
    }

    /** Celah mendatar kosong: (titik potong, tinggi celah). */
    private fun celahDatar(benda: List<Benda>): List<Pair<Float, Float>> {
        val urut = benda.sortedBy { it.y0 }
        val hasil = ArrayList<Pair<Float, Float>>()
        var bawah = urut.first().y1
        for (b in urut.drop(1)) {
            if (b.y0 - bawah > 0.5f) hasil += ((bawah + b.y0) / 2) to (b.y0 - bawah)
            bawah = max(bawah, b.y1)
        }
        return hasil
    }

    /** Celah tegak terlebar yang memisahkan dua kolom teks sungguhan. */
    private fun celahTegak(benda: List<Benda>): Pair<Float, Float>? {
        val teks = benda.filterIsInstance<BendaTeks>()
        if (teks.size < 4) return null
        val ukuran = teks.map { it.span.p.ukuran }.sorted()[teks.size / 2]
        val urut = benda.sortedBy { it.x0 }
        val calon = ArrayList<Pair<Float, Float>>()
        var kanan = urut.first().x1
        for (b in urut.drop(1)) {
            val lebar = b.x0 - kanan
            if (lebar >= max(8f, 0.8f * ukuran)) calon += ((kanan + b.x0) / 2) to lebar
            kanan = max(kanan, b.x1)
        }
        for ((x, lebar) in calon.sortedByDescending { it.second }) {
            val (kiri, kn) = benda.partition { (it.x0 + it.x1) / 2 < x }
            val tk = kiri.filterIsInstance<BendaTeks>()
            val tn = kn.filterIsInstance<BendaTeks>()
            if (tk.isEmpty() || tn.isEmpty()) continue
            val lk = tk.maxOf { it.x1 } - tk.minOf { it.x0 }
            val ln = tn.maxOf { it.x1 } - tn.minOf { it.x0 }
            if (lk < 0.25f * lebarIsi || ln < 0.25f * lebarIsi) continue
            if (jumlahBaris(tk) < 2 || jumlahBaris(tn) < 2) continue
            return x to lebar
        }
        return null
    }

    private fun jumlahBaris(t: List<BendaTeks>): Int {
        var n = 0
        var lalu = -1e9f
        for (d in t.map { it.span.p.dasar }.sorted()) {
            if (d - lalu > 2f) n++
            lalu = d
        }
        return n
    }

    private fun unsurDaun(isi: List<Benda>, k: Konteks): List<Unsur> {
        val baris = kelompokBaris(isi.filterIsInstance<BendaTeks>().map { it.span })
        val hasil = ArrayList<Unsur>()
        baris.forEach { hasil += UBaris(it, k) }
        for (b in isi) {
            if (b is BendaTeks) continue
            // Gambar di samping baris teks (logo kop surat) mengambang di posisinya.
            // Gambar di area kepala/kaki (logo jurnal) juga mengambang: tak boleh mendorong isi halaman.
            val apung = b is BendaGambar && (
                baris.any { l -> min(l.y1, b.y1) - max(l.y0, b.y0) >= 0.5f * (l.y1 - l.y0) } ||
                    b.y1 <= m.atas + 1f || b.y0 >= s.tinggi - m.bawah - 1f
                )
            hasil += UBenda(b, k, apung)
        }
        hasil.sortBy { it.y0 }
        return hasil
    }

    private fun hitungPitch(unsur: List<Unsur>) {
        val kumpulan = HashMap<Int, MutableList<Float>>()
        unsur.zipWithNext { a, b ->
            if (a is UBaris && b is UBaris && a.k == b.k && !a.baris.tegak && !b.baris.tegak) {
                val u = a.baris.ukuran
                val d = b.baris.dasar - a.baris.dasar
                // Hanya baris yang membungkus (penuh sampai kanan): jarak antarbaris di dalam paragraf.
                val penuh = a.baris.x1 >= a.k.x1 - 2f * u
                if (penuh && abs(b.baris.ukuran - u) <= 0.05f * u && d > 0.9f * u && d < 3f * u) kumpulan.getOrPut((u * 2).roundToInt()) { ArrayList() } += d
            }
        }
        for ((u, d) in kumpulan) pitch[u] = d.sorted()[d.size / 2]
    }

    fun pitchTipikal(ukuran: Float): Float = pitch[(ukuran * 2).roundToInt()] ?: (ukuran * 1.2f)

    companion object {
        /** Jarak teks dari tepi sel (bawaan Word 0,08 inci). */
        const val SEL_TEPI = 5.4f

        /** Resolusi render wilayah vektor. */
        const val DPI_VEKTOR = 200f
    }
}

private fun kelompokBaris(span: List<Span>): List<Baris> {
    class Kumpul(s: Span) {
        val isi = arrayListOf(s)
        var utama = s
        var y0 = s.p.y0
        var y1 = s.p.y1
        val tegak = s.p.tegak

        fun muat(s: Span): Boolean {
            if (tegak || s.p.tegak) return false
            val cy = (s.p.y0 + s.p.y1) / 2
            val cu = (utama.p.y0 + utama.p.y1) / 2
            if ((cy < y0 || cy > y1) && (cu < s.p.y0 || cu > s.p.y1)) return false
            val u = max(utama.p.ukuran, s.p.ukuran)
            val geser = abs(s.p.dasar - utama.p.dasar)
            if (geser <= 0.35f * u) return true
            // Superskrip/subskrip: lebih kecil dan hanya bergeser sedikit dari garis dasar.
            return geser <= 0.6f * u && (s.p.ukuran < 0.85f * utama.p.ukuran || utama.p.ukuran < 0.85f * s.p.ukuran)
        }

        fun tambah(s: Span) {
            isi += s
            if (s.p.teks.length > utama.p.teks.length) utama = s
            y0 = min(y0, s.p.y0)
            y1 = max(y1, s.p.y1)
        }
    }
    val kumpul = ArrayList<Kumpul>()
    for (s in span.sortedWith(compareBy({ it.p.dasar }, { it.x0 }))) {
        val k = kumpul.lastOrNull { it.muat(s) }
        if (k != null) k.tambah(s) else kumpul += Kumpul(s)
    }
    return kumpul.map { k -> Baris(k.isi.sortedBy { it.x0 }) }.sortedBy { it.y0 }
}

// ---- Paragraf ---------------------------------------------------------------------------------

/** Menyusun unsur berurutan jadi blok: baris digabung jadi paragraf, gambar/tabel/garis jadi blok sendiri. */
private class Perakit(val h: SusunHalaman, atas: Float, var pisah: Boolean, val sel: Boolean = false) {
    private val blok = ArrayList<Blok>()
    private val kini = ArrayList<UBaris>()
    private val apung = ArrayList<GambarApung>()
    private var dasarLalu: Float? = null
    private var bawahLalu = atas
    private var pitaKini = 0
    private var kolomKini = 0
    private var kolomBaru = false
    private var atasPita = atas

    private fun pakaiKolom(): Boolean = kolomBaru.also { kolomBaru = false }

    /** Pindah pita/kolom: pita baru = pisah bagian berkolom; kolom berikutnya = pisah kolom. */
    private fun cekKolom(k: Konteks) {
        if (sel) return
        if (k.pita != pitaKini || k.kolom != kolomKini) tutupDeret()
        if (k.pita != pitaKini) {
            tutup()
            blok += h.pita[k.pita] ?: PisahKolom(emptyList(), emptyList())
            atasPita = bawahLalu
            pitaKini = k.pita
            kolomKini = k.kolom
            kolomBaru = k.kolom > 0
            dasarLalu = null
        } else if (k.kolom != kolomKini) {
            tutup()
            kolomKini = k.kolom
            kolomBaru = true
            dasarLalu = null
            bawahLalu = atasPita
        }
    }

    fun apung(g: GambarApung) {
        apung += g
    }

    fun tambah(u: Unsur) {
        if (!(u is UBenda && u.apung)) cekKolom(u.k)
        if (!(u is UBenda && (u.apung || u.b is BendaGambar))) tutupDeret()
        when (u) {
            is UBaris -> {
                if (kini.isNotEmpty() && !lanjut(u)) tutup()
                kini += u
            }
            is UBenda -> {
                val b = u.b
                if (u.apung && b is BendaGambar) {
                    apung += GambarApung(KunciGambar(h.nomor, b.g.indeks), b.x0, b.y0, b.x1 - b.x0, b.y1 - b.y0, belakang = false)
                    return
                }
                tutup()
                when (b) {
                    is BendaGambar -> gambar(b, u.k)
                    is BendaGaris -> garis(b)
                    is BendaTabel -> tabel(b)
                    is BendaTeks -> Unit
                }
            }
        }
    }

    fun selesai(): List<Blok> {
        tutup()
        tutupDeret()
        if (apung.isNotEmpty()) {
            blok += Paragraf(apung.toList(), pisahHalaman = pakaiPisah(), ukuranTanda = 1f)
            apung.clear()
        }
        // Halaman berikutnya selalu mulai satu kolom.
        if (pitaKini != 0) blok += PisahKolom(emptyList(), emptyList())
        return blok
    }

    private fun pakaiPisah(): Boolean = pisah.also { pisah = false }

    private fun sebelumDari(atasBaru: Float): Float = if (sel && blok.isEmpty()) 0f else (atasBaru - bawahLalu).coerceIn(0f, 400f)

    /** Gambar sebaris yang berjajar mendatar (a, b, c, …) dikumpulkan jadi satu paragraf. */
    private val deret = ArrayList<BendaGambar>()
    private var deretK: Konteks? = null

    private fun gambar(b: BendaGambar, k: Konteks) {
        val lalu = deret.lastOrNull()
        if (lalu != null && (deretK != k || min(lalu.y1, b.y1) - max(lalu.y0, b.y0) < 0.5f * min(lalu.y1 - lalu.y0, b.y1 - b.y0))) tutupDeret()
        deret += b
        deretK = k
    }

    private fun tutupDeret() {
        val k = deretK ?: return
        if (deret.isEmpty()) return
        val urut = deret.sortedBy { it.x0 }
        deret.clear()
        val x0 = urut.first().x0
        val x1 = urut.last().x1
        val kiriCelah = x0 - k.rataX0
        val kananCelah = k.rataX1 - x1
        val rata = when {
            urut.size > 1 -> Rata.KIRI
            abs(kiriCelah - kananCelah) <= 6f && kiriCelah > 10f -> Rata.TENGAH
            kananCelah <= 3f && kiriCelah > 0.3f * (k.rataX1 - k.rataX0) -> Rata.KANAN
            else -> Rata.KIRI
        }
        val isi = ArrayList<Isi>(apung)
        apung.clear()
        urut.forEachIndexed { i, b ->
            if (i > 0) isi += Lari("	", Tata.BAWAAN, 10f)
            isi += GambarSebaris(KunciGambar(h.nomor, b.g.indeks), b.x1 - b.x0, b.y1 - b.y0)
        }
        blok += Paragraf(
            isi, rata,
            kiri = if (rata == Rata.KIRI) (x0 - k.dasar).coerceAtLeast(0f) else 0f,
            sebelum = sebelumDari(urut.minOf { it.y0 }),
            tab = urut.drop(1).map { Tab(it.x0 - k.dasar) },
            pisahHalaman = pakaiPisah(),
            kolomBaru = pakaiKolom(),
        )
        bawahLalu = urut.maxOf { it.y1 }
        dasarLalu = null
    }

    private fun garis(b: BendaGaris) {
        val isi = ArrayList<Isi>(apung)
        apung.clear()
        blok += Paragraf(
            isi,
            kiri = (b.x0 - h.kiriIsi).coerceAtLeast(0f),
            sebelum = sebelumDari(b.y0 - 2f),
            jarakBaris = 1f,
            jarakPas = true,
            garis = b.garis,
            pisahHalaman = pakaiPisah(),
            kolomBaru = pakaiKolom(),
            ukuranTanda = 1f,
        )
        bawahLalu = b.y0 + if (b.garis.ganda) 3f else 1f
        dasarLalu = null
    }

    private fun tabel(b: BendaTabel) {
        val jarak = b.y0 - bawahLalu
        if (pisah || kolomBaru || apung.isNotEmpty() || jarak > 4f) {
            // Jarak sebelum tabel (dan pisah halaman) dibawa paragraf kosong setipis jaraknya.
            blok += Paragraf(
                apung.toList(),
                jarakBaris = jarak.coerceIn(1f, 400f),
                jarakPas = true,
                pisahHalaman = pakaiPisah(),
                kolomBaru = pakaiKolom(),
                ukuranTanda = 1f,
            )
            apung.clear()
        }
        blok += b.tabel
        bawahLalu = b.y1
        dasarLalu = null
    }

    // ---- Baris → paragraf ----

    private fun segmen(b: Baris, k: Konteks): List<Segmen> {
        b.segmen?.let { return it }
        val sp = b.span
        val besar = ArrayList<Int>()
        for (i in 1 until sp.size) {
            val u = max(sp[i - 1].p.ukuran, sp[i].p.ukuran)
            if (sp[i].x0 - sp[i - 1].x1 > 0.8f * u) besar += i
        }
        val hasil = if (besar.isEmpty()) {
            listOf(Segmen(sp))
        } else {
            // Baris rata kanan-kiri: celah antarkata melebar merata, bukan tab.
            val u = b.ukuran
            val celah = besar.map { sp[it].x0 - sp[it - 1].x1 }
            val rataPenuh = celah.all { it <= 4f * u } &&
                ((celah.size >= 2 && celah.max() <= 1.35f * celah.min()) || (abs(b.x1 - k.x1) <= 2f && celah.all { it <= 3f * u }))
            if (rataPenuh) {
                listOf(Segmen(sp))
            } else {
                val potong = listOf(0) + besar + listOf(sp.size)
                potong.zipWithNext { a, c -> Segmen(sp.subList(a, c)) }
            }
        }
        b.segmen = hasil
        return hasil
    }

    private fun gantung(seg: List<Segmen>): Boolean = seg.size == 2 && PENANDA.matches(seg[0].teks)

    /** Baris pertama butir daftar ("a. ...", "1. ...", "• ...") yang baris lanjutannya menjorok (indentasi gantung). */
    private fun gantungLanjut(a: Baris, b: Baris): Boolean {
        val awal = a.span.first().p.teks.trim()
        val penanda = PENANDA.matches(awal) || AWAL_DAFTAR.containsMatchIn(a.span.first().p.teks)
        return penanda && b.x0 > a.x0 + 0.5f * b.ukuran && b.x0 - a.x0 <= 4f * b.ukuran
    }

    private fun lanjut(u: UBaris): Boolean {
        val a = kini.last()
        val b = u.baris
        val k = u.k
        if (a.k != k || a.baris.tegak || b.tegak) return false
        val sa = segmen(a.baris, k)
        val sb = segmen(b, k)
        if (sb.size > 1) return false
        val hangingLanjut = kini.size == 1 && ((gantung(sa) && abs(b.x0 - sa[1].x0) <= 2f) || (sa.size == 1 && gantungLanjut(a.baris, b)))
        if (sa.size > 1 && !hangingLanjut) return false
        val ua = a.baris.ukuran
        val ub = b.ukuran
        if (abs(ua - ub) > 0.12f * max(ua, ub)) return false
        if (a.baris.tebal != b.tebal) return false
        val jarak = b.dasar - a.baris.dasar
        if (jarak <= 0.3f * ub) return false
        if (kini.size >= 2) {
            val p = kini[kini.size - 1].baris.dasar - kini[kini.size - 2].baris.dasar
            if (jarak > p + 0.3f * ub) return false
        } else if (jarak > h.pitchTipikal(ub) + 0.35f * ub) {
            return false
        }
        if (AWAL_DAFTAR.containsMatchIn(b.span.first().p.teks)) return false
        // Baris sebelumnya berhenti lebih awal padahal kata pertama baris ini muat: akhir paragraf.
        if (a.baris.x1 + lebarKataPertama(b) + 0.3f * ub < k.x1 - 1f) return false
        if (hangingLanjut) return true
        if (kini.size >= 2) return abs(b.x0 - a.baris.x0) <= 0.5f * ub
        return b.x0 <= a.baris.x0 + 0.5f * ub
    }

    private fun lebarKataPertama(b: Baris): Float {
        val s = b.span.first()
        val t = s.p.teks
        val n = t.indexOf(' ').let { if (it < 0) t.length else it }
        return (s.x1 - s.x0) * n / t.length.coerceAtLeast(1)
    }

    private fun tutup() {
        if (kini.isEmpty()) return
        val baris = kini.map { it.baris }
        val k = kini.first().k
        val seg = baris.map { segmen(it, k) }
        val ukuran = baris.first().ukuran
        val jarakBaris = if (baris.size >= 2) {
            baris.zipWithNext { a, b -> b.dasar - a.dasar }.sorted()[(baris.size - 1) / 2]
        } else {
            h.pitchTipikal(ukuran).takeIf { it <= 2.6f * ukuran } ?: (ukuran * 1.2f)
        }
        val pertama = baris.first()
        val atasBaru = pertama.dasar - 0.78f * jarakBaris
        val sebelum = when {
            sel && blok.isEmpty() -> 0f
            dasarLalu != null -> (pertama.dasar - dasarLalu!! - jarakBaris).coerceIn(0f, 400f)
            else -> (atasBaru - bawahLalu).coerceIn(0f, 400f)
        }
        val gantung = gantung(seg[0]) && (baris.size == 1 || abs(baris[1].x0 - seg[0][1].x0) <= 2f)
        val tabBaris = !gantung && baris.size == 1 && seg[0].size >= 2

        var rata = Rata.KIRI
        var kiri: Float
        var pertamaIndent = 0f
        val tab = ArrayList<Tab>()
        when {
            gantung -> {
                if (baris.size >= 2 && baris.dropLast(1).all { abs(it.x1 - k.x1) <= 1.5f }) rata = Rata.PENUH
                kiri = seg[0][1].x0 - k.dasar
                pertamaIndent = seg[0][0].x0 - seg[0][1].x0
                tab += Tab(kiri)
            }
            tabBaris -> {
                kiri = seg[0][0].x0 - k.dasar
                seg[0].drop(1).forEachIndexed { i, sg ->
                    val akhir = i == seg[0].size - 2
                    tab += if (akhir && abs(sg.x1 - k.rataX1) <= 2f) Tab(sg.x1 - k.dasar, kanan = true) else Tab(sg.x0 - k.dasar)
                }
            }
            else -> {
                rata = rataDari(baris, k)
                kiri = if (baris.size >= 2) baris.drop(1).minOf { it.x0 } - k.dasar else pertama.x0 - k.dasar
                pertamaIndent = pertama.x0 - k.dasar - kiri
                if (rata == Rata.TENGAH || rata == Rata.KANAN) {
                    kiri = 0f
                    pertamaIndent = 0f
                }
            }
        }
        val isi = ArrayList<Isi>(apung)
        apung.clear()
        isi += lari(baris, seg)
        val lebih = baris.maxOf { it.x1 } - k.x1
        blok += Paragraf(
            isi, rata,
            kiri = kiri.coerceAtLeast(0f),
            kanan = if (!sel && lebih > 1f) -(lebih + 2f) else 0f,
            barisPertama = if (kiri + pertamaIndent < 0f) -kiri.coerceAtLeast(0f) else pertamaIndent,
            sebelum = sebelum,
            jarakBaris = jarakBaris,
            tab = tab,
            pisahHalaman = pakaiPisah(),
            kolomBaru = pakaiKolom(),
        )
        dasarLalu = baris.last().dasar
        bawahLalu = baris.last().y1
        kini.clear()
    }

    private fun rataDari(baris: List<Baris>, k: Konteks): Rata {
        val lebar = k.rataX1 - k.rataX0
        fun tengah(b: Baris): Boolean {
            val kiri = b.x0 - k.rataX0
            val kanan = k.rataX1 - b.x1
            return abs(kiri - kanan) <= max(2.5f, 0.015f * lebar) && kiri > 8f
        }
        fun penuhKanan(b: Baris) = abs(b.x1 - k.x1) <= 1.5f
        if (baris.size >= 2) {
            if (baris.dropLast(1).all { penuhKanan(it) }) return Rata.PENUH
            if (baris.all { tengah(it) }) return Rata.TENGAH
            if (baris.all { abs(k.rataX1 - it.x1) <= 2f } && baris.any { abs(it.x0 - baris[0].x0) > 2f }) return Rata.KANAN
            return Rata.KIRI
        }
        val b = baris[0]
        return when {
            tengah(b) -> Rata.TENGAH
            abs(k.rataX1 - b.x1) <= 2f && b.x0 - k.rataX0 > 0.4f * lebar -> Rata.KANAN
            else -> Rata.KIRI
        }
    }

    private fun lari(baris: List<Baris>, seg: List<List<Segmen>>): List<Lari> {
        val hasil = ArrayList<Lari>()
        fun tambah(l: Lari) {
            if (l.teks.isEmpty()) return
            val lalu = hasil.lastOrNull()
            if (lalu != null && lalu.copy(teks = "") == l.copy(teks = "")) hasil[hasil.size - 1] = lalu.copy(teks = lalu.teks + l.teks)
            else hasil += l
        }
        baris.forEachIndexed { i, b ->
            if (i > 0 && hasil.isNotEmpty()) {
                val akhir = hasil.last()
                when {
                    akhir.teks.endsWith(LUNAK) -> hasil[hasil.size - 1] = akhir.copy(teks = akhir.teks.dropLast(1))
                    akhir.teks.endsWith(' ') -> Unit
                    akhir.garisBawah -> tambah(gaya(b.span.first(), b).copy(teks = " ", garisBawah = false))
                    else -> hasil[hasil.size - 1] = akhir.copy(teks = akhir.teks + " ")
                }
            }
            seg[i].forEachIndexed { k, sg ->
                if (k > 0) tambah(gaya(sg.span.first(), b).copy(teks = "\t", garisBawah = false))
                sg.span.forEachIndexed { j, s ->
                    // Penanda butir lalu teks tepat di indentasi gantung: dipisah tab, bukan spasi.
                    if (i == 0 && k == 0 && j == 1 && baris.size >= 2 && PENANDA.matches(sg.span[0].p.teks.trim()) && abs(s.x0 - baris[1].x0) <= 2f) {
                        tambah(gaya(sg.span[0], b).copy(teks = "	", garisBawah = false))
                        kata(s, b).forEach { tambah(it) }
                        return@forEachIndexed
                    }
                    if (j > 0) {
                        val lalu = sg.span[j - 1]
                        val celah = s.x0 - lalu.x1
                        val akhir = hasil.lastOrNull()?.teks.orEmpty()
                        if (!akhir.endsWith(' ') && !akhir.endsWith('\t') && celah > 0.12f * max(s.p.ukuran, lalu.p.ukuran)) {
                            tambah(gaya(lalu, b).copy(teks = " ", garisBawah = false))
                        }
                    }
                    kata(s, b).forEach { tambah(it) }
                }
            }
        }
        // Tanda hubung lunak yang tersisa (bukan di sambungan baris) jadi tanda hubung biasa.
        return hasil.map { if (LUNAK in it.teks) it.copy(teks = it.teks.replace(LUNAK, '-')) else it }
            .let { l -> if (l.isNotEmpty() && l.last().teks.endsWith(' ')) l.dropLast(1) + l.last().copy(teks = l.last().teks.trimEnd()) else l }
            .filter { it.teks.isNotEmpty() }
    }

    private fun gaya(s: Span, b: Baris): Lari {
        val utama = b.utama.p
        var posisi = 0
        if (s.p.ukuran < 0.85f * utama.ukuran) {
            if (s.p.dasar < utama.dasar - 0.12f * utama.ukuran) posisi = 1
            else if (s.p.dasar > utama.dasar + 0.08f * utama.ukuran) posisi = -1
        }
        val ukuran = if (posisi != 0) utama.ukuran else s.p.ukuran
        val w = s.p.warna and 0xFFFFFF
        val hitam = s.p.samar || ((w shr 16) and 0xFF) < 16 && ((w shr 8) and 0xFF) < 16 && (w and 0xFF) < 16
        return Lari(
            teks = "",
            font = Tata.namaFont(s.p.font, s.p.teks),
            ukuran = ((ukuran * 2).roundToInt() / 2f).coerceAtLeast(1f),
            tebal = s.p.tebal,
            miring = s.p.miring,
            warna = if (hitam) 0 else w,
            posisi = posisi,
        )
    }

    /** Teks satu potongan; kata yang bergaris bawah dipisah jadi lari sendiri. */
    private fun kata(s: Span, b: Baris): List<Lari> {
        val dasar = gaya(s, b)
        val t = s.p.teks
        if (s.garisBawah.isEmpty()) return listOf(dasar.copy(teks = t))
        val token = Regex("\\S+|\\s+").findAll(t).toList()
        val lebar = s.x1 - s.x0
        val tanda = token.map { m ->
            if (m.value.isBlank()) {
                null
            } else {
                val tengah = s.x0 + lebar * ((m.range.first + m.range.last + 1) / 2f) / t.length
                s.garisBawah.any { tengah in it }
            }
        }
        return token.mapIndexed { i, m ->
            val garis = tanda[i] ?: (tanda.getOrNull(i - 1) == true && tanda.getOrNull(i + 1) == true)
            dasar.copy(teks = m.value, garisBawah = garis)
        }
    }
}
