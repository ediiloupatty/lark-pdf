package com.larkpdf.app.data.ttd

import java.io.ByteArrayOutputStream
import java.math.BigInteger

/** Penyandi DER secukupnya untuk CMS (RFC 5652). */
object Der {
    fun tlv(tag: Int, isi: ByteArray): ByteArray {
        val o = ByteArrayOutputStream(isi.size + 6)
        o.write(tag)
        tulisPanjang(o, isi.size)
        o.write(isi)
        return o.toByteArray()
    }

    private fun tulisPanjang(o: ByteArrayOutputStream, n: Int) {
        when {
            n < 0x80 -> o.write(n)
            n <= 0xFF -> {
                o.write(0x81)
                o.write(n)
            }
            n <= 0xFFFF -> {
                o.write(0x82)
                o.write(n shr 8)
                o.write(n and 0xFF)
            }
            else -> {
                o.write(0x83)
                o.write(n shr 16)
                o.write((n shr 8) and 0xFF)
                o.write(n and 0xFF)
            }
        }
    }

    fun gabung(bagian: List<ByteArray>): ByteArray {
        val o = ByteArrayOutputStream(bagian.sumOf { it.size })
        bagian.forEach(o::write)
        return o.toByteArray()
    }

    fun seq(vararg isi: ByteArray) = tlv(0x30, gabung(isi.toList()))

    fun set(vararg isi: ByteArray) = tlv(0x31, gabung(isi.toList()))

    /** SET OF dengan urutan DER (isi diurutkan menurut penyandiannya). */
    fun setUrut(isi: List<ByteArray>) = tlv(0x31, gabung(isi.sortedWith(::bandingkan)))

    fun konteks(nomor: Int, isi: ByteArray) = tlv(0xA0 + nomor, isi)

    fun oktet(isi: ByteArray) = tlv(0x04, isi)

    fun bilangan(v: BigInteger) = tlv(0x02, v.toByteArray())

    fun bilangan(v: Int) = bilangan(BigInteger.valueOf(v.toLong()))

    fun nol() = byteArrayOf(0x05, 0x00)

    fun oid(titik: String): ByteArray {
        val busur = titik.split('.').map { it.toLong() }
        require(busur.size >= 2)
        val o = ByteArrayOutputStream()
        tulisBasis128(o, busur[0] * 40 + busur[1])
        for (b in busur.drop(2)) tulisBasis128(o, b)
        return tlv(0x06, o.toByteArray())
    }

    private fun tulisBasis128(o: ByteArrayOutputStream, nilai: Long) {
        val tujuh = ArrayList<Int>()
        var v = nilai
        do {
            tujuh.add((v and 0x7F).toInt())
            v = v shr 7
        } while (v > 0)
        for (i in tujuh.indices.reversed()) o.write(if (i > 0) tujuh[i] or 0x80 else tujuh[i])
    }

    private fun bandingkan(a: ByteArray, b: ByteArray): Int {
        for (i in 0 until minOf(a.size, b.size)) {
            val d = (a[i].toInt() and 0xFF) - (b[i].toInt() and 0xFF)
            if (d != 0) return d
        }
        return a.size - b.size
    }
}
