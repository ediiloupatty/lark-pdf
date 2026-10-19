package com.larkpdf.app.data

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Tanda tangan dari foto kertas, tanpa pustaka gambar: kecerahan dibagi perkiraan latarnya
 * (bayangan dan cahaya miring hilang), tinta dipisahkan dengan ambang Otsu, bintik dan tepi
 * kertas dibuang, lalu tepi tinta dijejak jadi bentuk vektor. Semua di atas FloatArray
 * (0 = gelap, 1 = putih), jadi bisa diuji di komputer.
 */
object Jejak {
    /** Hasil [siapkan]: kecerahan ternormalisasi selebar [lebar] × [tinggi]. */
    class Medan(val nilai: FloatArray, val lebar: Int, val tinggi: Int)

    /**
     * Kecerahan [l] dibagi latarnya. Latar = kecerahan maksimum per blok (tinta lebih tipis dari blok
     * hilang), dilebarkan, dihaluskan, lalu dibesarkan lagi bilinear. Hasilnya dihaluskan sedikit.
     */
    fun normalkanLatar(l: FloatArray, lebar: Int, tinggi: Int): Medan {
        val blok = max(4, max(lebar, tinggi) / 64)
        val lb = (lebar + blok - 1) / blok
        val tb = (tinggi + blok - 1) / blok
        var latar = FloatArray(lb * tb)
        for (y in 0 until tinggi) {
            val by = y / blok
            for (x in 0 until lebar) {
                val i = by * lb + x / blok
                latar[i] = max(latar[i], l[y * lebar + x])
            }
        }
        repeat(2) { latar = tetangga(latar, lb, tb) { a, b -> max(a, b) } }
        repeat(2) { latar = rataRata(latar, lb, tb) }
        val hasil = FloatArray(lebar * tinggi)
        for (y in 0 until tinggi) {
            val fy = ((y + 0.5f) / blok - 0.5f).coerceIn(0f, (tb - 1).toFloat())
            val y0 = fy.toInt()
            val y1 = min(y0 + 1, tb - 1)
            val ty = fy - y0
            for (x in 0 until lebar) {
                val fx = ((x + 0.5f) / blok - 0.5f).coerceIn(0f, (lb - 1).toFloat())
                val x0 = fx.toInt()
                val x1 = min(x0 + 1, lb - 1)
                val tx = fx - x0
                val atas = latar[y0 * lb + x0] * (1 - tx) + latar[y0 * lb + x1] * tx
                val bawah = latar[y1 * lb + x0] * (1 - tx) + latar[y1 * lb + x1] * tx
                val b = max(atas * (1 - ty) + bawah * ty, 0.08f)
                hasil[y * lebar + x] = (l[y * lebar + x] / b).coerceIn(0f, 1f)
            }
        }
        return Medan(haluskan(hasil, lebar, tinggi), lebar, tinggi)
    }

    /** Ambang Otsu (0–1), dibatasi supaya kertas polos tak dianggap tinta seluruhnya. */
    fun ambangOtsu(m: Medan): Float {
        val hist = IntArray(256)
        for (v in m.nilai) hist[(v * 255).roundToInt().coerceIn(0, 255)]++
        val total = m.nilai.size.toDouble()
        var jumlahSemua = 0.0
        for (i in 0 until 256) jumlahSemua += i * hist[i].toDouble()
        var bobotBelakang = 0.0
        var jumlahBelakang = 0.0
        var terbaik = 0.0
        var ambang = 191
        for (t in 0 until 256) {
            bobotBelakang += hist[t]
            if (bobotBelakang == 0.0) continue
            val bobotDepan = total - bobotBelakang
            if (bobotDepan == 0.0) break
            jumlahBelakang += t * hist[t].toDouble()
            val rataBelakang = jumlahBelakang / bobotBelakang
            val rataDepan = (jumlahSemua - jumlahBelakang) / bobotDepan
            val antar = bobotBelakang * bobotDepan * (rataBelakang - rataDepan) * (rataBelakang - rataDepan)
            if (antar > terbaik) {
                terbaik = antar
                ambang = t
            }
        }
        return ((ambang + 0.5f) / 255f).coerceIn(AMBANG_MIN, AMBANG_MAKS)
    }

    /**
     * Medan siap dijejak pada [ambang]: bintik kecil dan bagian yang menyentuh tepi gambar (tepi
     * kertas, bayangan) diputihkan, lalu dipotong ke kotak tinta. Null bila tak ada tinta.
     */
    fun bersihkan(m: Medan, ambang: Float): Medan? {
        val w = m.lebar
        val h = m.tinggi
        val label = IntArray(w * h) { -1 }
        val antrean = IntArray(w * h)
        val minLuas = max(8, (w * h * 0.00002f).roundToInt())
        var x0 = w
        var y0 = h
        var x1 = -1
        var y1 = -1
        val nilai = m.nilai.copyOf()
        for (awal in 0 until w * h) {
            if (label[awal] != -1 || nilai[awal] >= ambang) continue
            // Satu komponen tinta (8 arah).
            var kepala = 0
            var ekor = 0
            antrean[ekor++] = awal
            label[awal] = awal
            var kenaTepi = false
            var kx0 = w
            var ky0 = h
            var kx1 = -1
            var ky1 = -1
            while (kepala < ekor) {
                val i = antrean[kepala++]
                val x = i % w
                val y = i / w
                if (x == 0 || y == 0 || x == w - 1 || y == h - 1) kenaTepi = true
                kx0 = min(kx0, x)
                kx1 = max(kx1, x)
                ky0 = min(ky0, y)
                ky1 = max(ky1, y)
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = x + dx
                    val ny = y + dy
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                    val j = ny * w + nx
                    if (label[j] == -1 && nilai[j] < ambang) {
                        label[j] = awal
                        antrean[ekor++] = j
                    }
                }
            }
            if (kenaTepi || ekor < minLuas) {
                for (k in 0 until ekor) nilai[antrean[k]] = 1f
            } else {
                x0 = min(x0, kx0)
                x1 = max(x1, kx1)
                y0 = min(y0, ky0)
                y1 = max(y1, ky1)
            }
        }
        if (x1 < 0) return null
        val tepi = 3
        x0 = max(0, x0 - tepi)
        y0 = max(0, y0 - tepi)
        x1 = min(w - 1, x1 + tepi)
        y1 = min(h - 1, y1 + tepi)
        val lp = x1 - x0 + 1
        val tp = y1 - y0 + 1
        val potong = FloatArray(lp * tp)
        for (y in 0 until tp) System.arraycopy(nilai, (y + y0) * w + x0, potong, y * lp, lp)
        return Medan(potong, lp, tp)
    }

    /**
     * Tepi bagian "dalam" (nilai < [ambang]) sebagai bentuk tertutup [x0, y0, x1, y1, ...] dalam
     * piksel. Marching squares dengan titik potong diinterpolasi, jadi tepinya halus. Semua bentuk
     * berarah sama terhadap bagian dalamnya: tepi luar dan lubang berlawanan arah, dan aturan isi
     * nonzero menghasilkan bentuk yang benar. Di luar gambar dianggap putih.
     */
    fun kontur(m: Medan, ambang: Float): List<FloatArray> {
        val w = m.lebar
        val h = m.tinggi
        val lebarSel = w + 2
        val tinggiSel = h + 2
        fun v(x: Int, y: Int): Float = if (x < 0 || y < 0 || x >= w || y >= h) 1f else m.nilai[y * w + x]
        // Kunci sisi: datar (x, y)-(x+1, y) = genap, tegak (x, y)-(x, y+1) = ganjil; x, y mulai -1.
        fun datar(x: Int, y: Int) = ((y + 1) * lebarSel + (x + 1)) * 2
        fun tegak(x: Int, y: Int) = ((y + 1) * lebarSel + (x + 1)) * 2 + 1
        val berikut = IntArray(lebarSel * tinggiSel * 2) { -1 }
        fun ruas(dari: Int, ke: Int) {
            berikut[dari] = ke
        }
        for (cy in -1 until h) {
            for (cx in -1 until w) {
                val tl = v(cx, cy)
                val tr = v(cx + 1, cy)
                val br = v(cx + 1, cy + 1)
                val bl = v(cx, cy + 1)
                val kasus = (if (tl < ambang) 8 else 0) or (if (tr < ambang) 4 else 0) or
                    (if (br < ambang) 2 else 0) or (if (bl < ambang) 1 else 0)
                if (kasus == 0 || kasus == 15) continue
                val t = datar(cx, cy)
                val b = datar(cx, cy + 1)
                val l = tegak(cx, cy)
                val r = tegak(cx + 1, cy)
                // Arah: bagian dalam selalu di kiri (koordinat layar, y ke bawah).
                when (kasus) {
                    1 -> ruas(b, l)
                    2 -> ruas(r, b)
                    3 -> ruas(r, l)
                    4 -> ruas(t, r)
                    6 -> ruas(t, b)
                    7 -> ruas(t, l)
                    8 -> ruas(l, t)
                    9 -> ruas(b, t)
                    11 -> ruas(r, t)
                    12 -> ruas(l, r)
                    13 -> ruas(b, r)
                    14 -> ruas(l, b)
                    5, 10 -> {
                        val tengahDalam = (tl + tr + br + bl) / 4 < ambang
                        if (kasus == 5) {
                            if (tengahDalam) {
                                ruas(t, l)
                                ruas(b, r)
                            } else {
                                ruas(t, r)
                                ruas(b, l)
                            }
                        } else if (tengahDalam) {
                            ruas(r, t)
                            ruas(l, b)
                        } else {
                            ruas(l, t)
                            ruas(r, b)
                        }
                    }
                }
            }
        }
        fun titik(kunci: Int, ke: FloatDaftar) {
            val sel = kunci / 2
            val x = sel % lebarSel - 1
            val y = sel / lebarSel - 1
            if (kunci % 2 == 0) {
                val a = v(x, y)
                val b = v(x + 1, y)
                ke.tambah(x + potongan(a, b, ambang), y.toFloat())
            } else {
                val a = v(x, y)
                val b = v(x, y + 1)
                ke.tambah(x.toFloat(), y + potongan(a, b, ambang))
            }
        }
        val hasil = ArrayList<FloatArray>()
        val kini = FloatDaftar()
        for (awal in berikut.indices) {
            if (berikut[awal] == -1) continue
            kini.kosongkan()
            var k = awal
            while (true) {
                val lanjut = berikut[k]
                if (lanjut == -1) break
                berikut[k] = -1
                titik(k, kini)
                k = lanjut
                if (k == awal) break
            }
            if (kini.ukuran >= 6) hasil += kini.keArray()
        }
        return hasil
    }

    /**
     * Bentuk siap disimpan: disederhanakan (Ramer–Douglas–Peucker) dan bentuk remah dibuang.
     * Toleransi naik sampai jumlah titik total ≤ [maksTitik].
     */
    fun sederhanakanSemua(bentuk: List<FloatArray>, maksTitik: Int = MAKS_TITIK): List<FloatArray> {
        var toleransi = 0.35f
        while (true) {
            val hasil = bentuk.asSequence()
                .filter { abs(luas(it)) >= LUAS_MIN }
                .map { sederhanakan(it, toleransi) }
                .filter { it.size >= 6 }
                .toList()
            if (hasil.sumOf { it.size / 2 } <= maksTitik || toleransi > 4f) return hasil
            toleransi *= 1.6f
        }
    }

    /** Luas bertanda (rumus tali sepatu); tanda = arah putaran. */
    fun luas(t: FloatArray): Float {
        val n = t.size / 2
        var s = 0.0
        for (i in 0 until n) {
            val j = (i + 1) % n
            s += t[i * 2].toDouble() * t[j * 2 + 1] - t[j * 2].toDouble() * t[i * 2 + 1]
        }
        return (s / 2).toFloat()
    }

    /** RDP untuk bentuk tertutup: dua titik terjauh jadi jangkar, tiap belahan disederhanakan. */
    fun sederhanakan(t: FloatArray, toleransi: Float): FloatArray {
        val n = t.size / 2
        if (n < 4) return t
        var jauh = 0
        var jarakJauh = -1f
        for (i in 1 until n) {
            val dx = t[i * 2] - t[0]
            val dy = t[i * 2 + 1] - t[1]
            val d = dx * dx + dy * dy
            if (d > jarakJauh) {
                jarakJauh = d
                jauh = i
            }
        }
        val simpan = BooleanArray(n)
        simpan[0] = true
        simpan[jauh] = true
        rdp(t, 0, jauh, toleransi, simpan)
        rdp(t, jauh, n, toleransi, simpan)
        val hasil = FloatDaftar()
        for (i in 0 until n) if (simpan[i]) hasil.tambah(t[i * 2], t[i * 2 + 1])
        return hasil.keArray()
    }

    /** Titik a..b (b = n berarti titik 0 lagi) yang perlu disimpan; tanpa rekursi. */
    private fun rdp(t: FloatArray, a: Int, b: Int, toleransi: Float, simpan: BooleanArray) {
        val n = t.size / 2
        val tumpuk = ArrayDeque<Long>()
        tumpuk.addLast((a.toLong() shl 32) or b.toLong())
        while (tumpuk.isNotEmpty()) {
            val p = tumpuk.removeLast()
            val i0 = (p shr 32).toInt()
            val i1 = p.toInt()
            if (i1 - i0 < 2) continue
            val ax = t[i0 * 2]
            val ay = t[i0 * 2 + 1]
            val bx = t[(i1 % n) * 2]
            val by = t[(i1 % n) * 2 + 1]
            val dx = bx - ax
            val dy = by - ay
            val panjang = sqrt(dx * dx + dy * dy)
            var terjauh = -1
            var jarak = toleransi
            for (i in i0 + 1 until i1) {
                val px = t[i * 2] - ax
                val py = t[i * 2 + 1] - ay
                val d = if (panjang < 1e-6f) sqrt(px * px + py * py) else abs(px * dy - py * dx) / panjang
                if (d > jarak) {
                    jarak = d
                    terjauh = i
                }
            }
            if (terjauh >= 0) {
                simpan[terjauh] = true
                tumpuk.addLast((i0.toLong() shl 32) or terjauh.toLong())
                tumpuk.addLast((terjauh.toLong() shl 32) or i1.toLong())
            }
        }
    }

    /** Letak titik potong (0–1) di antara nilai [a] dan [b]. */
    private fun potongan(a: Float, b: Float, ambang: Float): Float {
        val d = b - a
        return if (abs(d) < 1e-6f) 0.5f else ((ambang - a) / d).coerceIn(0f, 1f)
    }

    private fun tetangga(a: FloatArray, w: Int, h: Int, pilih: (Float, Float) -> Float): FloatArray {
        val b = FloatArray(a.size)
        for (y in 0 until h) for (x in 0 until w) {
            var v = a[y * w + x]
            for (dy in -1..1) for (dx in -1..1) {
                val nx = x + dx
                val ny = y + dy
                if (nx in 0 until w && ny in 0 until h) v = pilih(v, a[ny * w + nx])
            }
            b[y * w + x] = v
        }
        return b
    }

    private fun rataRata(a: FloatArray, w: Int, h: Int): FloatArray {
        val b = FloatArray(a.size)
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0f
            var n = 0
            for (dy in -1..1) for (dx in -1..1) {
                val nx = x + dx
                val ny = y + dy
                if (nx in 0 until w && ny in 0 until h) {
                    s += a[ny * w + nx]
                    n++
                }
            }
            b[y * w + x] = s / n
        }
        return b
    }

    /** Penghalus [1 2 1] dua arah: tepi tinta tak bergerigi, garis tipis tetap ada. */
    private fun haluskan(a: FloatArray, w: Int, h: Int): FloatArray {
        val c = FloatArray(a.size)
        for (y in 0 until h) for (x in 0 until w) {
            val k = a[y * w + max(0, x - 1)]
            val n = a[y * w + min(w - 1, x + 1)]
            c[y * w + x] = (k + 2 * a[y * w + x] + n) / 4
        }
        val d = FloatArray(a.size)
        for (y in 0 until h) for (x in 0 until w) {
            val atas = c[max(0, y - 1) * w + x]
            val bawah = c[min(h - 1, y + 1) * w + x]
            d[y * w + x] = (atas + 2 * c[y * w + x] + bawah) / 4
        }
        return d
    }

    const val AMBANG_MIN = 0.3f
    const val AMBANG_MAKS = 0.9f
    private const val MAKS_TITIK = 60_000
    private const val LUAS_MIN = 2f
}

/** FloatArray yang bisa bertambah, tanpa kotak Float. */
internal class FloatDaftar {
    private var isi = FloatArray(256)
    var ukuran = 0
        private set

    fun tambah(x: Float, y: Float) {
        if (ukuran + 2 > isi.size) isi = isi.copyOf(isi.size * 2)
        isi[ukuran++] = x
        isi[ukuran++] = y
    }

    fun kosongkan() {
        ukuran = 0
    }

    fun keArray(): FloatArray = isi.copyOf(ukuran)
}
