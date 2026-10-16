package com.larkpdf.app.data.banding

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SelisihTest {
    private fun ids(teks: String, kamus: MutableMap<String, Int>) =
        teks.split(' ').filter { it.isNotEmpty() }.map { kamus.getOrPut(it) { kamus.size } }.toIntArray()

    private fun cocok(a: String, b: String): Pair<List<String>, List<String>> {
        val kamus = HashMap<String, Int>()
        val x = ids(a, kamus)
        val y = ids(b, kamus)
        val c = Selisih.cocokkan(x, y)
        periksa(x, y, c)
        val ta = a.split(' ').filter { it.isNotEmpty() }
        val tb = b.split(' ').filter { it.isNotEmpty() }
        return c.a.map { ta[it] } to c.b.map { tb[it] }
    }

    /** Pasangan sah: naik di kedua sisi dan kuncinya sama. */
    private fun periksa(a: IntArray, b: IntArray, c: Selisih.Cocok) {
        for (p in 0 until c.jumlah) {
            assertEquals(a[c.a[p]], b[c.b[p]])
            if (p > 0) assertTrue(c.a[p] > c.a[p - 1] && c.b[p] > c.b[p - 1])
        }
    }

    private fun lcs(a: IntArray, b: IntArray): Int {
        val d = Array(a.size + 1) { IntArray(b.size + 1) }
        for (i in a.indices.reversed()) for (j in b.indices.reversed()) {
            d[i][j] = if (a[i] == b[j]) d[i + 1][j + 1] + 1 else maxOf(d[i + 1][j], d[i][j + 1])
        }
        return d[0][0]
    }

    @Test
    fun samaPersis() {
        val (a, b) = cocok("satu dua tiga", "satu dua tiga")
        assertEquals(listOf("satu", "dua", "tiga"), a)
        assertEquals(a, b)
    }

    @Test
    fun sisipanDanHapusan() {
        val (a, _) = cocok("a b c d e f", "a b x c d f")
        assertEquals(listOf("a", "b", "c", "d", "f"), a)
    }

    @Test
    fun kataUmumTakDipasangkanLintasKalimat() {
        // "dan" di kalimat yang dihapus tak boleh menarik pasangan dari kalimat lain.
        val (a, _) = cocok(
            "Pasal 1 ayam dan bebek dihapus semua . Pasal 2 kucing dan anjing tetap .",
            "Pasal 1 baru sama sekali . Pasal 2 kucing dan anjing tetap .",
        )
        assertEquals(listOf("Pasal", "1", ".", "Pasal", "2", "kucing", "dan", "anjing", "tetap", "."), a)
    }

    @Test
    fun paragrafDipindahTetapSahih() {
        val (a, _) = cocok("p q r s t u v", "u v p q r s t")
        assertEquals(listOf("p", "q", "r", "s", "t"), a)
    }

    @Test
    fun celahTanpaTokenUnikMemakaiMyersOptimal() {
        val r = Random(7)
        repeat(200) {
            // Abjad kecil: hampir tak ada token unik, jadi celah diselesaikan Myers.
            val a = IntArray(r.nextInt(0, 40)) { r.nextInt(3) }
            val b = IntArray(r.nextInt(0, 40)) { r.nextInt(3) }
            val c = Selisih.cocokkan(a, b)
            periksa(a, b, c)
            if (a.groupBy { it }.values.all { it.size >= 2 } && b.groupBy { it }.values.all { it.size >= 2 }) {
                assertEquals(lcs(a, b), c.jumlah)
            }
        }
    }

    @Test
    fun acakTetapSahih() {
        val r = Random(11)
        repeat(300) {
            val a = IntArray(r.nextInt(0, 120)) { r.nextInt(60) }
            val b = a.toMutableList()
            repeat(r.nextInt(0, 12)) {
                when (r.nextInt(3)) {
                    0 -> if (b.isNotEmpty()) b.removeAt(r.nextInt(b.size))
                    1 -> b.add(r.nextInt(b.size + 1), r.nextInt(60))
                    else -> if (b.isNotEmpty()) b[r.nextInt(b.size)] = r.nextInt(60)
                }
            }
            val bb = b.toIntArray()
            val c = Selisih.cocokkan(a, bb)
            periksa(a, bb, c)
            // Patience tak selalu optimal, tapi untuk suntingan kecil harus dekat dengan LCS.
            assertTrue(c.jumlah >= lcs(a, bb) - 3)
        }
    }

    @Test
    fun melebihiBatasLangkahDianggapDiganti() {
        val a = IntArray(300) { it % 2 }
        val b = IntArray(300) { 2 + it % 2 }
        val c = Selisih.cocokkan(a, b, batasLangkah = 50)
        assertEquals(0, c.jumlah)
        val d = Selisih.cocokkan(IntArray(0), IntArray(5) { it })
        assertArrayEquals(IntArray(0), d.a)
    }
}
