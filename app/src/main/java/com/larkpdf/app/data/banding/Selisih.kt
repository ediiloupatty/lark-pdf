package com.larkpdf.app.data.banding

import kotlin.math.min

/**
 * Pencocokan dua deret token (kunci berupa bilangan 0 until jumlah kosakata): pasangan indeks
 * yang sama, naik di kedua sisi.
 *
 * Patience diff: token yang muncul tepat sekali di kedua sisi jadi jangkar, diambil urutan
 * naik terpanjangnya, lalu celah di antara jangkar diselesaikan dengan cara yang sama. Teks yang
 * mengalir ulang (paragraf disisipkan, halaman bergeser) tetap terpasang di tempat yang benar,
 * tak seperti beda terkecil murni yang suka memasangkan kata umum ("dan", "yang") lintas
 * kalimat. Celah tanpa token unik diselesaikan Myers (beda terkecil) dengan batas langkah;
 * celah yang melebihi batas dianggap diganti seluruhnya.
 */
object Selisih {
    /** Batas langkah Myers per celah: memori ±langkah² bilangan. */
    const val BATAS_LANGKAH = 1200

    /** Pasangan yang sama: [Cocok.a] dan [Cocok.b] naik, panjang sama. */
    class Cocok(val a: IntArray, val b: IntArray) {
        val jumlah get() = a.size
    }

    fun cocokkan(a: IntArray, b: IntArray, batasLangkah: Int = BATAS_LANGKAH): Cocok {
        val kosakata = maxOf(a.maxOrNull() ?: -1, b.maxOrNull() ?: -1) + 1
        val k = Kerja(a, b, kosakata)
        val tumpuk = ArrayDeque<IntArray>()
        tumpuk.addLast(intArrayOf(0, a.size, 0, b.size))
        while (tumpuk.isNotEmpty()) {
            val r = tumpuk.removeLast()
            var aLo = r[0]
            var aHi = r[1]
            var bLo = r[2]
            var bHi = r[3]
            while (aLo < aHi && bLo < bHi && a[aLo] == b[bLo]) k.pasang(aLo++, bLo++)
            while (aHi > aLo && bHi > bLo && a[aHi - 1] == b[bHi - 1]) k.pasang(--aHi, --bHi)
            if (aLo == aHi || bLo == bHi) continue
            val jangkar = k.jangkar(aLo, aHi, bLo, bHi)
            if (jangkar.isNotEmpty()) {
                var pA = aLo
                var pB = bLo
                for (j in jangkar) {
                    val ja = (j ushr 32).toInt()
                    val jb = j.toInt()
                    tumpuk.addLast(intArrayOf(pA, ja, pB, jb))
                    k.pasang(ja, jb)
                    pA = ja + 1
                    pB = jb + 1
                }
                tumpuk.addLast(intArrayOf(pA, aHi, pB, bHi))
            } else {
                k.myers(aLo, aHi, bLo, bHi, batasLangkah)
            }
        }
        return k.hasil()
    }

    private class Kerja(private val a: IntArray, private val b: IntArray, kosakata: Int) {
        // Pasangan per indeks a (-1 = tak berpasangan): celah yang berbeda tak pernah tumpang tindih.
        private val pasanganA = IntArray(a.size) { -1 }
        private var jumlah = 0

        // Hitungan per kunci di satu celah; [cap] menandai entri milik celah yang sedang dihitung.
        private val cap = IntArray(kosakata)
        private val hitungA = IntArray(kosakata)
        private val hitungB = IntArray(kosakata)
        private val posB = IntArray(kosakata)
        private var versi = 0

        fun pasang(i: Int, j: Int) {
            pasanganA[i] = j
            jumlah++
        }

        fun hasil(): Cocok {
            val ha = IntArray(jumlah)
            val hb = IntArray(jumlah)
            var n = 0
            for (i in pasanganA.indices) {
                if (pasanganA[i] < 0) continue
                ha[n] = i
                hb[n] = pasanganA[i]
                n++
            }
            return Cocok(ha, hb)
        }

        /** Jangkar celah ini (a shl 32 or b), urut naik di kedua sisi; kosong bila tak ada token unik bersama. */
        fun jangkar(aLo: Int, aHi: Int, bLo: Int, bHi: Int): LongArray {
            versi++
            for (i in aLo until aHi) {
                val t = a[i]
                if (cap[t] != versi) mulai(t)
                hitungA[t]++
            }
            for (j in bLo until bHi) {
                val t = b[j]
                if (cap[t] != versi) mulai(t)
                hitungB[t]++
                posB[t] = j
            }
            var n = 0
            val calon = LongArray(min(aHi - aLo, bHi - bLo))
            for (i in aLo until aHi) {
                val t = a[i]
                if (hitungA[t] == 1 && hitungB[t] == 1 && n < calon.size) calon[n++] = (i.toLong() shl 32) or posB[t].toLong()
            }
            return if (n == 0) LongArray(0) else naikTerpanjang(calon, n)
        }

        private fun mulai(t: Int) {
            cap[t] = versi
            hitungA[t] = 0
            hitungB[t] = 0
        }

        /** Urutan naik terpanjang menurut b dari [calon] (sudah naik menurut a): patience sorting. */
        private fun naikTerpanjang(calon: LongArray, n: Int): LongArray {
            val puncak = IntArray(n)  // indeks calon di puncak tiap tumpukan
            val sebelum = IntArray(n)
            var tumpukan = 0
            for (i in 0 until n) {
                val nb = calon[i].toInt()
                var lo = 0
                var hi = tumpukan
                while (lo < hi) {
                    val m = (lo + hi) ushr 1
                    if (calon[puncak[m]].toInt() < nb) lo = m + 1 else hi = m
                }
                sebelum[i] = if (lo > 0) puncak[lo - 1] else -1
                puncak[lo] = i
                if (lo == tumpukan) tumpukan++
            }
            val hasil = LongArray(tumpukan)
            var i = puncak[tumpukan - 1]
            for (p in tumpukan - 1 downTo 0) {
                hasil[p] = calon[i]
                i = sebelum[i]
            }
            return hasil
        }

        /** Beda terkecil (Myers) celah ini; melebihi [batas] langkah = tak ada pasangan. */
        fun myers(aLo: Int, aHi: Int, bLo: Int, bHi: Int, batas: Int) {
            val n = aHi - aLo
            val m = bHi - bLo
            val maks = min(n + m, batas)
            val off = maks + 1
            val v = IntArray(2 * maks + 3)
            val jejak = ArrayList<IntArray>()
            var akhir = -1
            loop@ for (d in 0..maks) {
                // Keadaan sesudah langkah d-1, cukup k = -(d+1)..(d+1) untuk menelusur balik.
                jejak += v.copyOfRange(off - d - 1, off + d + 2)
                var k = -d
                while (k <= d) {
                    var x = if (k == -d || (k != d && v[off + k - 1] < v[off + k + 1])) v[off + k + 1] else v[off + k - 1] + 1
                    var y = x - k
                    while (x < n && y < m && a[aLo + x] == b[bLo + y]) {
                        x++
                        y++
                    }
                    v[off + k] = x
                    if (x >= n && y >= m) {
                        akhir = d
                        break@loop
                    }
                    k += 2
                }
            }
            if (akhir < 0) return
            var x = n
            var y = m
            for (d in akhir downTo 0) {
                val vd = jejak[d]
                fun nilai(k: Int) = vd[k + d + 1]
                val k = x - y
                val kSebelum = if (k == -d || (k != d && nilai(k - 1) < nilai(k + 1))) k + 1 else k - 1
                val xSebelum = if (d == 0) 0 else nilai(kSebelum)
                val ySebelum = if (d == 0) 0 else xSebelum - kSebelum
                while (x > xSebelum && y > ySebelum) {
                    x--
                    y--
                    pasang(aLo + x, bLo + y)
                }
                x = xSebelum
                y = ySebelum
            }
        }
    }
}
