package com.larkpdf.app.data.ttd

import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.X509Certificate

/**
 * Mengisi tempat kosong /Contents pada PDF yang sudah disiapkan mesin: intisari
 * SHA-256 semua bita kecuali isi /Contents ([awalIsi] = posisi '<', [akhirIsi] =
 * setelah '>'), lalu CMS ditulis heksadesimal. Kunci privat tak pernah keluar
 * dari proses app (dan tak keluar dari Keystore bila kuncinya di sana).
 */
object Pengisi {
    fun isi(berkas: File, awalIsi: Long, akhirIsi: Long, kunci: PrivateKey, rantai: List<X509Certificate>) {
        RandomAccessFile(berkas, "rw").use { f ->
            val panjang = f.length()
            require(awalIsi in 1 until akhirIsi && akhirIsi <= panjang)
            f.seek(awalIsi)
            require(f.read() == '<'.code)
            f.seek(akhirIsi - 1)
            require(f.read() == '>'.code)

            val md = MessageDigest.getInstance("SHA-256")
            hash(f, md, 0, awalIsi)
            hash(f, md, akhirIsi, panjang)
            val atribut = Cms.atribut(md.digest(), rantai.first())
            val tandaTangan = Cms.tandatangani(atribut, kunci)
            // Periksa sendiri sebelum ditulis: kunci dan sertifikat memang pasangan.
            val cek = Signature.getInstance(Cms.algoritma(kunci)).run {
                initVerify(rantai.first().publicKey)
                update(atribut)
                verify(tandaTangan)
            }
            check(cek) { "kunci tak cocok dengan sertifikat" }
            val cms = Cms.susun(atribut, tandaTangan, rantai, kunci.algorithm)
            val heks = heks(cms)
            val ruang = (akhirIsi - awalIsi - 2).toInt()
            if (heks.size > ruang) throw RuangKurang(heks.size, ruang)
            f.seek(awalIsi + 1)
            f.write(heks)
        }
    }

    class RuangKurang(perlu: Int, ada: Int) : IllegalStateException("CMS $perlu bita heks, tempat $ada")

    private fun hash(f: RandomAccessFile, md: MessageDigest, dari: Long, sampai: Long) {
        val buf = ByteArray(64 * 1024)
        f.seek(dari)
        var sisa = sampai - dari
        while (sisa > 0) {
            val n = f.read(buf, 0, minOf(buf.size.toLong(), sisa).toInt())
            if (n <= 0) error("berkas terpotong")
            md.update(buf, 0, n)
            sisa -= n
        }
    }

    private fun heks(b: ByteArray): ByteArray {
        val angka = "0123456789ABCDEF"
        val o = ByteArray(b.size * 2)
        b.forEachIndexed { i, x ->
            o[i * 2] = angka[(x.toInt() shr 4) and 0xF].code.toByte()
            o[i * 2 + 1] = angka[x.toInt() and 0xF].code.toByte()
        }
        return o
    }
}
