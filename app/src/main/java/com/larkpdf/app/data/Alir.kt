package com.larkpdf.app.data

import java.text.BreakIterator
import java.util.Locale

/**
 * Satu paragraf hasil alir ulang. [peta] = indeks karakter halaman (PDFium)
 * untuk tiap huruf [teks], jadi rentang di teks bisa disorot di halaman.
 */
class Paragraf(val teks: String, val peta: IntArray) {
    /** Rentang [awal, akhir) di [teks] → (indeks karakter halaman pertama, jumlah). */
    fun diHalaman(awal: Int, akhir: Int): Pair<Int, Int> {
        val a = peta[awal]
        return a to (peta[akhir - 1] - a + 1)
    }
}

/** Rentang satu kalimat [awal, akhir) di teks paragraf. */
data class Kalimat(val awal: Int, val akhir: Int)

/**
 * Alir ulang teks halaman PDF. PDFium memberi teks per baris cetak; di sini
 * baris-baris disambung jadi paragraf (pemenggalan kata di ujung baris dibuang),
 * lalu paragraf bisa dipecah jadi kalimat untuk baca keras.
 */
object Alir {
    private class Baris(val awal: Int, val akhir: Int) {
        val panjang get() = akhir - awal
    }

    fun paragraf(mentah: String): List<Paragraf> {
        val baris = pecahBaris(mentah)
        val panjang = baris.filterNotNull().map { it.panjang }.sorted()
        if (panjang.isEmpty()) return emptyList()
        // Lebar baris penuh = persentil 75: baris akhir paragraf dan judul lebih pendek.
        val penuh = if (panjang.size < 3) panjang.last() else panjang[panjang.size * 3 / 4]

        val hasil = mutableListOf<Paragraf>()
        val sb = StringBuilder()
        val peta = ArrayList<Int>()

        fun tutupParagraf() {
            while (sb.isNotEmpty() && sb.last() == ' ') {
                sb.setLength(sb.length - 1)
                peta.removeAt(peta.lastIndex)
            }
            if (sb.any { it.isLetterOrDigit() }) hasil += Paragraf(sb.toString(), peta.toIntArray())
            sb.setLength(0)
            peta.clear()
        }

        for ((n, b) in baris.withIndex()) {
            if (b == null) {
                tutupParagraf()
                continue
            }
            if (sb.isNotEmpty()) {
                val pertama = mentah[b.awal]
                if (sb.last() == '-' && sb.length >= 2 && sb[sb.length - 2].isLetter() && pertama.isLowerCase()) {
                    // "pan-" + "jang" = "panjang"
                    sb.setLength(sb.length - 1)
                    peta.removeAt(peta.lastIndex)
                } else {
                    sb.append(' ')
                    peta += peta.last()
                }
            }
            tambahBaris(mentah, b, sb, peta)
            if (pisah(mentah, b, baris.getOrNull(n + 1), penuh)) tutupParagraf()
        }
        tutupParagraf()
        return hasil
    }

    /** Kalimat di [teks]; kalimat yang terlalu panjang dipotong di spasi supaya mesin suara sanggup. */
    fun kalimat(teks: String, bahasa: Locale = Locale.getDefault()): List<Kalimat> {
        val hasil = mutableListOf<Kalimat>()
        val it = BreakIterator.getSentenceInstance(bahasa)
        it.setText(teks)
        var a = it.first()
        var b = it.next()
        while (b != BreakIterator.DONE) {
            var awal = a
            var akhir = b
            while (awal < akhir && teks[awal].isWhitespace()) awal++
            while (akhir > awal && teks[akhir - 1].isWhitespace()) akhir--
            while (akhir - awal > MAKS_KALIMAT) {
                val spasi = teks.lastIndexOf(' ', awal + MAKS_KALIMAT).takeIf { it > awal } ?: (awal + MAKS_KALIMAT)
                hasil += Kalimat(awal, spasi)
                awal = spasi
                while (awal < akhir && teks[awal].isWhitespace()) awal++
            }
            if (akhir > awal && (awal until akhir).any { teks[it].isLetterOrDigit() }) hasil += Kalimat(awal, akhir)
            a = b
            b = it.next()
        }
        return hasil
    }

    /** Baris-baris teks, sudah dipangkas; null = baris kosong (pemisah paragraf). */
    private fun pecahBaris(mentah: String): List<Baris?> {
        val hasil = mutableListOf<Baris?>()
        var i = 0
        while (i < mentah.length) {
            var j = i
            while (j < mentah.length && mentah[j] != '\r' && mentah[j] != '\n') j++
            var a = i
            var b = j
            while (a < b && kosong(mentah[a])) a++
            while (b > a && kosong(mentah[b - 1])) b--
            hasil += if (b > a) Baris(a, b) else null
            i = if (j + 1 < mentah.length && mentah[j] == '\r' && mentah[j + 1] == '\n') j + 2 else j + 1
        }
        return hasil
    }

    /** Isi baris ke paragraf: spasi berderet jadi satu, tanda pemenggalan PDFium jadi "-". */
    private fun tambahBaris(mentah: String, b: Baris, sb: StringBuilder, peta: MutableList<Int>) {
        for (k in b.awal until b.akhir) {
            val c = mentah[k]
            when {
                c.isWhitespace() || c == '\u0000' -> if (sb.isNotEmpty() && sb.last() != ' ') {
                    sb.append(' ')
                    peta += k
                }
                c == '\u0002' || c == '­' -> if (k == b.akhir - 1) {
                    sb.append('-')
                    peta += k
                }
                c < ' ' || c == '￾' || c == '￿' -> Unit
                else -> {
                    sb.append(c)
                    peta += k
                }
            }
        }
    }

    private fun pisah(mentah: String, kini: Baris, berikut: Baris?, penuh: Int): Boolean {
        if (berikut == null) return true
        val p = kini.panjang
        // Baris pendek: judul, atau baris terakhir paragraf.
        if (p < penuh * 0.6f) return true
        var akhir = kini.akhir - 1
        while (akhir > kini.awal && mentah[akhir] in PENUTUP) akhir--
        if (mentah[akhir] in AKHIR_KALIMAT && p < penuh * 0.85f) return true
        return mulaiButir(mentah, berikut)
    }

    /** Baris berikutnya butir daftar: "•", "–", "1.", "a)". */
    private fun mulaiButir(mentah: String, b: Baris): Boolean {
        val c = mentah[b.awal]
        if (c in BUTIR) return true
        var k = b.awal
        while (k < b.akhir && k - b.awal < 3 && (mentah[k].isDigit() || (k == b.awal && mentah[k].isLetter()))) k++
        return k > b.awal && k < b.akhir - 1 && (mentah[k] == '.' || mentah[k] == ')') && mentah[k + 1] == ' '
    }

    private fun kosong(c: Char) = c.isWhitespace() || c == '\u0000' || (c < ' ' && c != '\u0002')

    private const val AKHIR_KALIMAT = ".!?:;"
    private const val PENUTUP = "\"'”’)]»"
    private const val BUTIR = "•·▪◦‣–—-*"

    /** Batas panjang satu ucapan (TextToSpeech menolak di atas ±4000 huruf). */
    private const val MAKS_KALIMAT = 1000
}
