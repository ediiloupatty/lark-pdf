package com.larkpdf.app.data.ttd

import java.math.BigInteger

/** Satu elemen ASN.1. [isi] = nilai; [mentah] = seluruh TLV seperti tertulis. */
class Elemen(val tag: Int, val isi: ByteArray, val mentah: ByteArray) {
    val terkonstruksi get() = tag and 0x20 != 0

    fun anak(): List<Elemen> = DerBaca.semua(isi)

    fun oid(): String {
        require(tag == 0x06 && isi.isNotEmpty())
        val busur = ArrayList<Long>()
        var v = 0L
        for (b in isi) {
            v = (v shl 7) or (b.toLong() and 0x7F)
            if (b.toInt() and 0x80 == 0) {
                if (busur.isEmpty()) {
                    val a = minOf(v / 40, 2)
                    busur += a
                    busur += v - a * 40
                } else {
                    busur += v
                }
                v = 0
            }
        }
        return busur.joinToString(".")
    }

    fun bilangan(): BigInteger {
        require(tag == 0x02)
        return BigInteger(isi)
    }
}

/**
 * Pengurai DER/BER secukupnya untuk CMS dari berbagai aplikasi penanda tangan:
 * panjang pendek/panjang dan panjang tak tentu (BER, diakhiri 00 00).
 */
object DerBaca {
    private const val DALAM_MAKS = 64

    /** Elemen di [mulai]; kedua = posisi sesudahnya. */
    fun satu(b: ByteArray, mulai: Int = 0): Pair<Elemen, Int> = baca(b, mulai, 0)

    fun semua(b: ByteArray): List<Elemen> {
        val hasil = ArrayList<Elemen>()
        var i = 0
        while (i < b.size) {
            val (e, berikut) = baca(b, i, 0)
            hasil += e
            i = berikut
        }
        return hasil
    }

    private fun baca(b: ByteArray, mulai: Int, dalam: Int): Pair<Elemen, Int> {
        if (dalam > DALAM_MAKS) throw IllegalArgumentException("ASN.1 terlalu dalam")
        var i = mulai
        if (i + 2 > b.size) throw IllegalArgumentException("ASN.1 terpotong")
        val tag = b[i++].toInt() and 0xFF
        if (tag and 0x1F == 0x1F) throw IllegalArgumentException("tag panjang tak didukung")
        val p0 = b[i++].toInt() and 0xFF
        if (p0 == 0x80) {
            // Panjang tak tentu: anak-anak sampai penanda akhir 00 00.
            if (tag and 0x20 == 0) throw IllegalArgumentException("panjang tak tentu pada nilai primitif")
            val awalIsi = i
            while (true) {
                if (i + 2 > b.size) throw IllegalArgumentException("ASN.1 terpotong")
                if (b[i].toInt() == 0 && b[i + 1].toInt() == 0) break
                i = baca(b, i, dalam + 1).second
            }
            val isi = b.copyOfRange(awalIsi, i)
            i += 2
            return Elemen(tag, isi, b.copyOfRange(mulai, i)) to i
        }
        val panjang = if (p0 < 0x80) {
            p0
        } else {
            val n = p0 and 0x7F
            if (n > 4 || i + n > b.size) throw IllegalArgumentException("panjang ASN.1 tak wajar")
            var v = 0L
            repeat(n) { v = (v shl 8) or (b[i++].toLong() and 0xFF) }
            if (v > Int.MAX_VALUE) throw IllegalArgumentException("panjang ASN.1 tak wajar")
            v.toInt()
        }
        if (panjang < 0 || i + panjang > b.size) throw IllegalArgumentException("ASN.1 terpotong")
        val isi = b.copyOfRange(i, i + panjang)
        return Elemen(tag, isi, b.copyOfRange(mulai, i + panjang)) to (i + panjang)
    }
}
