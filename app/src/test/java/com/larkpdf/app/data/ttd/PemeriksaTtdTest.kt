package com.larkpdf.app.data.ttd

import com.larkpdf.engine.TtdPdf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate

class PemeriksaTtdTest {
    private fun muat(nama: String): Pair<PrivateKey, List<X509Certificate>> {
        val ks = KeyStore.getInstance("PKCS12")
        javaClass.getResourceAsStream("/ttd/$nama")!!.use { ks.load(it, "uji".toCharArray()) }
        return ks.getKey("uji", "uji".toCharArray()) as PrivateKey to ks.getCertificateChain("uji").map { it as X509Certificate }
    }

    private fun berkas(f: File): BerkasAcak {
        val raf = RandomAccessFile(f, "r")
        return BerkasAcak(raf.length()) { pos, buf, o, n ->
            raf.seek(pos)
            raf.read(buf, o, n)
        }
    }

    /** Berkas mirip PDF yang ditandatangani Pengisi; kembalian = (berkas, ttd). */
    private fun bertandaTangan(kunci: String, sub: String = "ETSI.CAdES.detached"): Pair<File, TtdPdf> {
        val (k, rantai) = muat(kunci)
        val awal = "%PDF-1.7\n1 0 obj << /Type /Sig /Contents ".toByteArray()
        val akhir = " >> endobj\ntrailer << >>\n%%EOF\n".toByteArray()
        val ruang = 8192
        val f = File.createTempFile("periksa", ".pdf")
        f.writeBytes(awal + "<".toByteArray() + ByteArray(ruang * 2) { '0'.code.toByte() } + ">".toByteArray() + akhir)
        val a = awal.size.toLong()
        val b = a + ruang * 2 + 2
        Pengisi.isi(f, a, b, k, rantai)
        return f to TtdPdf(listOf(0L, a, b, f.length() - b), sub, "D:20261010150000+08'00'", 0, "Setuju")
    }

    private val tolak: (List<X509Certificate>, X509Certificate, java.util.Date) -> Boolean = { _, _, _ -> false }

    @Test
    fun derTakTentuDanOid() {
        // SEQUENCE panjang tak tentu berisi OID id-data dan INTEGER 5.
        val ber = byteArrayOf(0x30, 0x80.toByte()) + Der.oid("1.2.840.113549.1.7.1") + Der.bilangan(5) + byteArrayOf(0, 0)
        val (e, akhir) = DerBaca.satu(ber)
        assertEquals(ber.size, akhir)
        assertEquals("1.2.840.113549.1.7.1", e.anak()[0].oid())
        assertEquals(5, e.anak()[1].bilangan().toInt())
        assertEquals("2.16.840.1.101.3.4.2.1", DerBaca.satu(Der.oid("2.16.840.1.101.3.4.2.1")).first.oid())
    }

    @Test
    fun utuhLaluAdaPerubahanLaluRusak() {
        for (kunci in listOf("uji-ec.p12", "uji-rsa.p12")) {
            val (f, ttd) = bertandaTangan(kunci)
            val h = PemeriksaTtd.periksa(ttd, berkas(f), tolak)
            assertEquals(StatusTtd.UTUH, h.status)
            assertTrue(h.nama!!.startsWith("Lark Uji"))
            assertTrue(h.buatanSendiri)
            assertTrue(h.sertifikatBerlaku)
            assertEquals("Setuju", h.alasan)
            assertNotNull(h.waktu)

            // Pembaruan inkremental sesudahnya: tetap sah untuk versinya.
            f.appendBytes("2 0 obj << >> endobj\ntrailer << >>\n%%EOF\n".toByteArray())
            assertEquals(StatusTtd.ADA_PERUBAHAN, PemeriksaTtd.periksa(ttd, berkas(f), tolak).status)

            // Satu bita di wilayah bertanda tangan diubah.
            RandomAccessFile(f, "rw").use { it.seek(3); it.write('X'.code) }
            assertEquals(StatusTtd.RUSAK, PemeriksaTtd.periksa(ttd, berkas(f), tolak).status)
            f.delete()
        }
    }

    @Test
    fun byteRangeCurangDanFormatLain() {
        val (f, ttd) = bertandaTangan("uji-ec.p12")
        // Wilayah tak berakhir di batas revisi padahal berkas lebih panjang.
        f.appendBytes("sisipan tanpa EOF".toByteArray())
        val pendek = ttd.copy(rentang = listOf(0L, ttd.rentang[1], ttd.rentang[2], ttd.rentang[3] - 3))
        assertEquals(StatusTtd.RUSAK, PemeriksaTtd.periksa(pendek, berkas(f), tolak).status)
        // ByteRange tak mulai dari 0.
        assertEquals(StatusTtd.RUSAK, PemeriksaTtd.periksa(ttd.copy(rentang = listOf(1L, ttd.rentang[1] - 1, ttd.rentang[2], ttd.rentang[3])), berkas(f), tolak).status)
        // Celah bukan /Contents.
        assertEquals(StatusTtd.RUSAK, PemeriksaTtd.periksa(ttd.copy(rentang = listOf(0L, 5L, ttd.rentang[2], ttd.rentang[3])), berkas(f), tolak).status)
        assertEquals(StatusTtd.TAK_DIDUKUNG, PemeriksaTtd.periksa(ttd.copy(subFilter = "adbe.x509.rsa_sha1"), berkas(f), tolak).status)
        f.delete()
    }

    @Test
    fun tanggalPdf() {
        assertEquals(1_791_615_600_000L, PemeriksaTtd.tanggalPdf("D:20261010150000+08'00'")!!.time)
        assertEquals(1_791_615_600_000L, PemeriksaTtd.tanggalPdf("D:20261010070000Z")!!.time)
        assertNotNull(PemeriksaTtd.tanggalPdf("D:2026"))
    }

    /** PDF bertanda tangan aplikasi lain: LARK_UJI_PERIKSA="berkas.pdf". */
    @Test
    fun pdfDariAplikasiLain() {
        val jalur = System.getenv("LARK_UJI_PERIKSA")
        assumeTrue(!jalur.isNullOrBlank())
        val f = File(jalur!!)
        val teks = String(f.readBytes(), Charsets.ISO_8859_1)
        val ttd = Regex("""/ByteRange\s*\[\s*(\d+)\s+(\d+)\s+(\d+)\s+(\d+)\s*]""").findAll(teks).map { m ->
            val sub = Regex("""/SubFilter\s*/([A-Za-z0-9.]+)""").find(teks, maxOf(0, m.range.first - 4000))?.groupValues?.get(1) ?: "adbe.pkcs7.detached"
            TtdPdf(m.groupValues.drop(1).map { it.toLong() }, sub, null, 0, null)
        }.toList()
        assertTrue(ttd.isNotEmpty())
        ttd.forEachIndexed { i, t ->
            val h = PemeriksaTtd.periksa(t, berkas(f), tolak)
            println("ttd ${i + 1}: ${h.status} ${h.nama} penerbit=${h.penerbit} waktu=${h.waktu}")
            assertEquals(if (i == ttd.lastIndex) StatusTtd.UTUH else StatusTtd.ADA_PERUBAHAN, h.status)
        }
    }
}
