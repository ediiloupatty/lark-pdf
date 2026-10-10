package com.larkpdf.app.data.ttd

import com.larkpdf.engine.TtdPdf
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class StatusTtd {
    /** Tanda tangan sah dan mencakup seluruh berkas. */
    UTUH,

    /** Sah untuk versi yang ditandatangani, tapi berkas ditambah sesudahnya (tanda tangan lain atau perubahan). */
    ADA_PERUBAHAN,

    /** Isi tak cocok dengan tanda tangan, atau struktur tanda tangan dimanipulasi. */
    RUSAK,

    /** Format yang belum bisa diperiksa (mis. RSASSA-PSS, adbe.x509.rsa_sha1). */
    TAK_DIDUKUNG,
}

data class HasilTtd(
    val status: StatusTtd,
    val nama: String?,
    val penerbit: String?,
    val waktu: Date?,
    val alasan: String?,
    /** Rantai sertifikat sampai ke CA tepercaya perangkat. */
    val dikenal: Boolean,
    val buatanSendiri: Boolean,
    /** Sertifikat penanda tangan berlaku pada waktu penandatanganan. */
    val sertifikatBerlaku: Boolean,
)

/** Akses acak ke berkas PDF yang diperiksa. */
class BerkasAcak(val panjang: Long, private val bacaKe: (posisi: Long, buf: ByteArray, mulai: Int, n: Int) -> Int) {
    fun baca(posisi: Long, n: Int): ByteArray {
        val buf = ByteArray(n)
        var isi = 0
        while (isi < n) {
            val r = bacaKe(posisi + isi, buf, isi, n - isi)
            if (r <= 0) throw IllegalStateException("berkas terpotong")
            isi += r
        }
        return buf
    }

    /** Alirkan bita [awal, awal + panjang) ke [ke] per potongan. */
    fun alirkan(awal: Long, panjang: Long, ke: (ByteArray, Int, Int) -> Unit) {
        val buf = ByteArray(64 * 1024)
        var sisa = panjang
        var pos = awal
        while (sisa > 0) {
            val n = minOf(buf.size.toLong(), sisa).toInt()
            val r = bacaKe(pos, buf, 0, n)
            if (r <= 0) throw IllegalStateException("berkas terpotong")
            ke(buf, 0, r)
            pos += r
            sisa -= r
        }
    }
}

/**
 * Pemeriksa tanda tangan PDF (adbe.pkcs7.detached, ETSI.CAdES.detached, adbe.pkcs7.sha1).
 * Memeriksa: /ByteRange wajar dan mencakup dari awal berkas sampai batas revisi, celahnya
 * tepat berisi /Contents, intisari isi cocok dengan messageDigest, tanda tangan atas atribut
 * sah untuk kunci publik sertifikat penanda tangan. Kepercayaan penerbit diserahkan ke [percaya].
 */
object PemeriksaTtd {
    private const val OID_SIGNED_DATA = "1.2.840.113549.1.7.2"
    private const val OID_MESSAGE_DIGEST = "1.2.840.113549.1.9.4"
    private const val OID_SIGNING_TIME = "1.2.840.113549.1.9.5"

    private val INTISARI = mapOf(
        "1.3.14.3.2.26" to "SHA-1",
        "2.16.840.1.101.3.4.2.1" to "SHA-256",
        "2.16.840.1.101.3.4.2.2" to "SHA-384",
        "2.16.840.1.101.3.4.2.3" to "SHA-512",
    )

    private class TakDidukung(pesan: String) : Exception(pesan)

    fun periksa(ttd: TtdPdf, berkas: BerkasAcak, percaya: (List<X509Certificate>, X509Certificate, Date) -> Boolean): HasilTtd {
        val waktuM = ttd.waktu?.let(::tanggalPdf)
        fun rusak() = HasilTtd(StatusTtd.RUSAK, null, null, waktuM, ttd.alasan, dikenal = false, buatanSendiri = false, sertifikatBerlaku = false)
        val sub = ttd.subFilter
        if (sub != "adbe.pkcs7.detached" && sub != "ETSI.CAdES.detached" && sub != "adbe.pkcs7.sha1") {
            return HasilTtd(StatusTtd.TAK_DIDUKUNG, null, null, waktuM, ttd.alasan, dikenal = false, buatanSendiri = false, sertifikatBerlaku = false)
        }
        val r = ttd.rentang
        if (r.size != 4) return rusak()
        val (a0, n0, a1, n1) = r
        if (a0 != 0L || n0 <= 0 || a1 <= n0 + 1 || n1 < 0 || a1 + n1 > berkas.panjang) return rusak()
        val ujung = a1 + n1
        // Wilayah bertanda tangan harus berakhir di batas revisi (%%EOF); kalau tidak, ByteRange tak bisa dipercaya.
        if (ujung < berkas.panjang && !akhirRevisi(berkas, ujung)) return rusak()

        return try {
            val cms = isiCelah(berkas, n0, a1) ?: return rusak()
            periksaCms(cms, ttd, berkas, waktuM, ujung == berkas.panjang, percaya)
        } catch (e: TakDidukung) {
            HasilTtd(StatusTtd.TAK_DIDUKUNG, null, null, waktuM, ttd.alasan, dikenal = false, buatanSendiri = false, sertifikatBerlaku = false)
        } catch (e: Exception) {
            rusak()
        }
    }

    /** Celah ByteRange harus tepat "<heks...>"; isinya CMS (sisa nol diabaikan). */
    private fun isiCelah(berkas: BerkasAcak, awal: Long, akhir: Long): ByteArray? {
        val panjang = akhir - awal
        if (panjang < 4 || panjang > 2L * 1024 * 1024) return null
        val celah = berkas.baca(awal, panjang.toInt())
        if (celah.first() != '<'.code.toByte() || celah.last() != '>'.code.toByte()) return null
        val heks = StringBuilder(celah.size)
        for (i in 1 until celah.size - 1) {
            val c = celah[i].toInt().toChar()
            when {
                c.isWhitespace() -> Unit
                c.isDigit() || c.lowercaseChar() in 'a'..'f' -> heks.append(c)
                else -> return null
            }
        }
        if (heks.length % 2 == 1) heks.append('0')
        val bita = ByteArray(heks.length / 2) { i -> heks.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
        return DerBaca.satu(bita).first.mentah
    }

    private fun akhirRevisi(berkas: BerkasAcak, ujung: Long): Boolean {
        val n = minOf(ujung, 32L).toInt()
        return String(berkas.baca(ujung - n, n), Charsets.ISO_8859_1).trimEnd().endsWith("%%EOF")
    }

    private fun periksaCms(
        cms: ByteArray,
        ttd: TtdPdf,
        berkas: BerkasAcak,
        waktuM: Date?,
        seluruhBerkas: Boolean,
        percaya: (List<X509Certificate>, X509Certificate, Date) -> Boolean,
    ): HasilTtd {
        val info = DerBaca.satu(cms).first.anak()
        if (info.size < 2 || info[0].oid() != OID_SIGNED_DATA) throw IllegalArgumentException("bukan SignedData")
        val sd = info[1].anak().first().anak()
        // version, digestAlgorithms, encapContentInfo, [0] certificates?, [1] crls?, signerInfos
        val encap = sd[2].anak()
        val eContent = encap.getOrNull(1)?.anak()?.firstOrNull()?.let(::oktet)
        val sertifikat = sd.filter { it.tag == 0xA0 }.flatMap { it.anak() }.mapNotNull { c ->
            runCatching {
                CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(c.mentah)) as X509Certificate
            }.getOrNull()
        }
        val penanda = sd.last().anak().firstOrNull()?.anak() ?: throw IllegalArgumentException("tanpa SignerInfo")
        val sid = penanda[1]
        val algIntisari = penanda[2].anak().first().oid()
        var i = 3
        val atribut = penanda.getOrNull(i)?.takeIf { it.tag == 0xA0 }?.also { i++ }
        val algTtd = penanda[i].anak().first().oid()
        val nilaiTtd = oktet(penanda[i + 1])

        val namaIntisari = INTISARI[algIntisari] ?: throw TakDidukung("intisari $algIntisari")
        val sertPenanda = cariPenanda(sid, sertifikat) ?: throw IllegalArgumentException("sertifikat penanda tak ada")

        // Isi yang ditandatangani: bita ByteRange, atau (adbe.pkcs7.sha1) intisari SHA-1-nya di eContent.
        fun alirkanRentang(ke: (ByteArray, Int, Int) -> Unit) {
            berkas.alirkan(ttd.rentang[0], ttd.rentang[1], ke)
            berkas.alirkan(ttd.rentang[2], ttd.rentang[3], ke)
        }
        val isiSah: ByteArray? = if (ttd.subFilter == "adbe.pkcs7.sha1") {
            val sha1 = MessageDigest.getInstance("SHA-1")
            alirkanRentang { b, o, n -> sha1.update(b, o, n) }
            if (eContent == null || !MessageDigest.isEqual(eContent, sha1.digest())) return hasil(StatusTtd.RUSAK, sertPenanda, waktuM, ttd, sertifikat, percaya)
            eContent
        } else {
            null
        }

        val sig = Signature.getInstance(namaAlgoritma(algTtd, namaIntisari))
        sig.initVerify(sertPenanda.publicKey)
        var waktuTtd: Date? = null
        if (atribut != null) {
            val md = MessageDigest.getInstance(namaIntisari)
            if (isiSah != null) md.update(isiSah) else alirkanRentang { b, o, n -> md.update(b, o, n) }
            val intisari = md.digest()
            var cocok = false
            for (a in atribut.anak()) {
                val p = a.anak()
                when (p[0].oid()) {
                    OID_MESSAGE_DIGEST -> cocok = MessageDigest.isEqual(oktet(p[1].anak().first()), intisari)
                    OID_SIGNING_TIME -> waktuTtd = runCatching { waktuAsn1(p[1].anak().first()) }.getOrNull()
                }
            }
            if (!cocok) return hasil(StatusTtd.RUSAK, sertPenanda, waktuTtd ?: waktuM, ttd, sertifikat, percaya)
            // Atribut ditandatangani sebagai SET (tag 0x31), bukan [0] tersirat.
            val dataAtribut = atribut.mentah.copyOf().also { it[0] = 0x31 }
            if (atribut.mentah.size > 1 && atribut.mentah[1].toInt() and 0xFF == 0x80) throw TakDidukung("atribut BER")
            sig.update(dataAtribut)
        } else if (isiSah != null) {
            sig.update(isiSah)
        } else {
            alirkanRentang { b, o, n -> sig.update(b, o, n) }
        }
        val sah = runCatching { sig.verify(nilaiTtd) }.getOrDefault(false)
        val status = when {
            !sah -> StatusTtd.RUSAK
            seluruhBerkas -> StatusTtd.UTUH
            else -> StatusTtd.ADA_PERUBAHAN
        }
        return hasil(status, sertPenanda, waktuTtd ?: waktuM, ttd, sertifikat, percaya)
    }

    private fun hasil(
        status: StatusTtd,
        c: X509Certificate,
        waktu: Date?,
        ttd: TtdPdf,
        semua: List<X509Certificate>,
        percaya: (List<X509Certificate>, X509Certificate, Date) -> Boolean,
    ): HasilTtd {
        val saat = waktu ?: Date()
        val buatanSendiri = c.subjectX500Principal == c.issuerX500Principal && runCatching { c.verify(c.publicKey) }.isSuccess
        val berlaku = runCatching { c.checkValidity(saat) }.isSuccess
        val dikenal = !buatanSendiri && runCatching { percaya(semua, c, saat) }.getOrDefault(false)
        return HasilTtd(
            status,
            KelolaIdentitas.namaUmum(c.subjectX500Principal),
            KelolaIdentitas.namaUmum(c.issuerX500Principal),
            waktu,
            ttd.alasan,
            dikenal,
            buatanSendiri,
            berlaku,
        )
    }

    private fun cariPenanda(sid: Elemen, sertifikat: List<X509Certificate>): X509Certificate? {
        if (sid.tag == 0x30) {
            val p = sid.anak()
            val penerbit = p[0].mentah
            val nomor = p[1].bilangan()
            sertifikat.firstOrNull { it.serialNumber == nomor && it.issuerX500Principal.encoded.contentEquals(penerbit) }?.let { return it }
        } else if (sid.tag == 0x80) {
            // subjectKeyIdentifier [0] IMPLICIT OCTET STRING
            sertifikat.firstOrNull { c ->
                c.getExtensionValue("2.5.29.14")?.let { e -> oktet(DerBaca.satu(oktet(DerBaca.satu(e).first)).first) }?.contentEquals(sid.isi) == true
            }?.let { return it }
        }
        return sertifikat.singleOrNull()
    }

    private fun oktet(e: Elemen): ByteArray = when (e.tag) {
        0x04 -> e.isi
        0x24 -> Der.gabung(e.anak().map(::oktet))
        else -> throw IllegalArgumentException("bukan OCTET STRING")
    }

    private fun namaAlgoritma(oid: String, intisari: String): String {
        val d = intisari.replace("-", "")
        return when (oid) {
            "1.2.840.113549.1.1.1" -> "${d}withRSA"
            "1.2.840.113549.1.1.5" -> "SHA1withRSA"
            "1.2.840.113549.1.1.11" -> "SHA256withRSA"
            "1.2.840.113549.1.1.12" -> "SHA384withRSA"
            "1.2.840.113549.1.1.13" -> "SHA512withRSA"
            "1.2.840.10045.2.1" -> "${d}withECDSA"
            "1.2.840.10045.4.1" -> "SHA1withECDSA"
            "1.2.840.10045.4.3.2" -> "SHA256withECDSA"
            "1.2.840.10045.4.3.3" -> "SHA384withECDSA"
            "1.2.840.10045.4.3.4" -> "SHA512withECDSA"
            else -> throw TakDidukung("algoritma $oid")
        }
    }

    private fun waktuAsn1(e: Elemen): Date {
        val s = String(e.isi, Charsets.US_ASCII).removeSuffix("Z")
        val pola = if (e.tag == 0x17) "yyMMddHHmmss" else "yyyyMMddHHmmss"
        return SimpleDateFormat(pola, Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(s.substringBefore('.'))!!
    }

    /** "D:YYYYMMDDHHmmSS+HH'mm'" (bagian akhir boleh tak ada) → Date; null bila rusak. */
    fun tanggalPdf(s: String): Date? {
        val m = Regex("""D?:?(\d{4})(\d{2})?(\d{2})?(\d{2})?(\d{2})?(\d{2})?([Zz+\-])?(\d{2})?'?(\d{2})?'?""").matchEntire(s.trim()) ?: return null
        val g = m.groupValues
        val zona = when (g[7]) {
            "+", "-" -> TimeZone.getTimeZone("GMT${g[7]}${g[8].ifEmpty { "00" }}:${g[9].ifEmpty { "00" }}")
            else -> TimeZone.getTimeZone("UTC")
        }
        val teks = g[1] + g[2].ifEmpty { "01" } + g[3].ifEmpty { "01" } + g[4].ifEmpty { "00" } + g[5].ifEmpty { "00" } + g[6].ifEmpty { "00" }
        return runCatching { SimpleDateFormat("yyyyMMddHHmmss", Locale.ROOT).apply { timeZone = zona }.parse(teks) }.getOrNull()
    }
}
