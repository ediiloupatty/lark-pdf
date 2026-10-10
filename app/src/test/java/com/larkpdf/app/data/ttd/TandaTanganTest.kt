package com.larkpdf.app.data.ttd

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate

class TandaTanganTest {
    private fun muat(nama: String): Pair<PrivateKey, List<X509Certificate>> {
        val ks = KeyStore.getInstance("PKCS12")
        javaClass.getResourceAsStream("/ttd/$nama")!!.use { ks.load(it, "uji".toCharArray()) }
        val kunci = ks.getKey("uji", "uji".toCharArray()) as PrivateKey
        val rantai = ks.getCertificateChain("uji").map { it as X509Certificate }
        return kunci to rantai
    }

    @Test
    fun derOidDanPanjang() {
        // id-signedData
        assertArrayEquals(
            byteArrayOf(0x06, 0x09, 0x2A, 0x86.toByte(), 0x48, 0x86.toByte(), 0xF7.toByte(), 0x0D, 0x01, 0x07, 0x02),
            Der.oid("1.2.840.113549.1.7.2"),
        )
        assertArrayEquals(byteArrayOf(0x04, 0x81.toByte(), 0x80.toByte()), Der.oktet(ByteArray(128)).copyOf(3))
        assertArrayEquals(byteArrayOf(0x04, 0x82.toByte(), 0x01, 0x00), Der.oktet(ByteArray(256)).copyOf(4))
        // SET OF diurutkan menurut penyandian.
        assertArrayEquals(byteArrayOf(0x31, 0x06, 0x02, 0x01, 0x01, 0x02, 0x01, 0x05), Der.setUrut(listOf(Der.bilangan(5), Der.bilangan(1))))
    }

    @Test
    fun isiBerkasSintetis() {
        for (nama in listOf("uji-ec.p12", "uji-rsa.p12")) {
            val (kunci, rantai) = muat(nama)
            val awal = "%PDF-1.7 awal /Contents ".toByteArray()
            val akhir = " akhir %%EOF".toByteArray()
            val ruang = 8192
            val f = File.createTempFile("ttd", ".bin")
            f.writeBytes(awal + "<".toByteArray() + ByteArray(ruang * 2) { '0'.code.toByte() } + ">".toByteArray() + akhir)
            val awalIsi = awal.size.toLong()
            val akhirIsi = awalIsi + ruang * 2 + 2
            Pengisi.isi(f, awalIsi, akhirIsi, kunci, rantai)
            val hasil = f.readBytes()
            // Bagian di luar /Contents tak berubah; CMS diawali SEQUENCE (heks "30").
            assertArrayEquals(awal, hasil.copyOf(awal.size))
            assertArrayEquals(akhir, hasil.copyOfRange(hasil.size - akhir.size, hasil.size))
            assertEquals("30", String(hasil, awal.size + 1, 2))
            val semua = heksKeBita(String(hasil, awal.size + 1, ruang * 2))
            // Panjang CMS dari kepala DER (30 82 hh ll).
            assertEquals(0x82, semua[1].toInt() and 0xFF)
            val panjang = 4 + ((semua[2].toInt() and 0xFF) shl 8) + (semua[3].toInt() and 0xFF)
            assertTrue(panjang in 300 until ruang)
            assertTrue(semua.copyOfRange(panjang, semua.size).all { it == 0.toByte() })
            // Simpan untuk diperiksa openssl (cms -verify) di luar uji.
            val keluar = File("build/uji-ttd").apply { mkdirs() }
            File(keluar, "$nama.cms.der").writeBytes(semua.copyOf(panjang))
            File(keluar, "$nama.data.bin").writeBytes(awal + akhir)
            f.delete()
        }
    }

    /** PDF yang disiapkan mesin (engine/uji-komputer/uji_ttd): LARK_UJI_TTD="berkas.pdf;awalIsi;akhirIsi;ec|rsa". */
    @Test
    fun tandatanganiPdfDariMesin() {
        val env = System.getenv("LARK_UJI_TTD")
        assumeTrue(env != null)
        val (jalur, awal, akhir, jenis) = env!!.split(';')
        val (kunci, rantai) = muat("uji-$jenis.p12")
        val f = File(jalur)
        val keluar = File(f.parentFile, f.nameWithoutExtension + "_ttd.pdf")
        f.copyTo(keluar, overwrite = true)
        Pengisi.isi(keluar, awal.toLong(), akhir.toLong(), kunci, rantai)
    }

    /** Tulis tampilan contoh untuk uji_ttd: LARK_UJI_TAMPILAN="berkas.bin;lebar;tinggi". */
    @Test
    fun tulisTampilanContoh() {
        val env = System.getenv("LARK_UJI_TAMPILAN")
        assumeTrue(env != null)
        val (jalur, lebar, tinggi) = env!!.split(';')
        // Coretan "tanda tangan" sederhana: gelombang + garis bawah.
        val gelombang = FloatArray(40) { i -> if (i % 2 == 0) i / 38f else 0.5f + 0.35f * kotlin.math.sin(i * 0.6f) }
        val bawah = floatArrayOf(0.05f, 0.95f, 0.95f, 0.9f)
        File(jalur).writeBytes(
            Tampilan.buat(lebar.toFloat(), tinggi.toFloat(), "Ditandatangani secara digital oleh", "Edi Loupatty", "10 Okt 2026, 15.10", listOf(gelombang, bawah), 2.4f),
        )
    }

    private fun heksKeBita(s: String) = ByteArray(s.length / 2) { i -> s.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
}
