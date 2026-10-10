package com.larkpdf.app.data.ttd

import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.X509Certificate

/**
 * CMS SignedData terpisah (detached) untuk PAdES baseline B (SubFilter
 * ETSI.CAdES.detached): atribut bertanda tangan contentType, messageDigest, dan
 * signingCertificateV2; tanpa signingTime (waktu ada di /M kamus tanda tangan).
 */
object Cms {
    private const val OID_DATA = "1.2.840.113549.1.7.1"
    private const val OID_SIGNED_DATA = "1.2.840.113549.1.7.2"
    private const val OID_SHA256 = "2.16.840.1.101.3.4.2.1"
    private const val OID_CONTENT_TYPE = "1.2.840.113549.1.9.3"
    private const val OID_MESSAGE_DIGEST = "1.2.840.113549.1.9.4"
    private const val OID_SIGNING_CERT_V2 = "1.2.840.113549.1.9.16.2.47"
    private const val OID_RSA = "1.2.840.113549.1.1.1"
    private const val OID_ECDSA_SHA256 = "1.2.840.10045.4.3.2"

    fun sha256(b: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(b)

    /** Atribut bertanda tangan sebagai DER SET: inilah yang ditandatangani kunci privat. */
    fun atribut(intisari: ByteArray, sertifikat: X509Certificate): ByteArray = Der.setUrut(
        listOf(
            atributSatu(OID_CONTENT_TYPE, Der.oid(OID_DATA)),
            atributSatu(OID_MESSAGE_DIGEST, Der.oktet(intisari)),
            // SigningCertificateV2 { certs { ESSCertIDv2 { certHash } } }; hashAlgorithm bawaan SHA-256.
            atributSatu(OID_SIGNING_CERT_V2, Der.seq(Der.seq(Der.seq(Der.oktet(sha256(sertifikat.encoded)))))),
        ),
    )

    private fun atributSatu(oid: String, nilai: ByteArray) = Der.seq(Der.oid(oid), Der.set(nilai))

    /** Nama algoritma java.security untuk kunci ini. */
    fun algoritma(kunci: PrivateKey): String = if (kunci.algorithm == "EC") "SHA256withECDSA" else "SHA256withRSA"

    /** Tanda tangani [atribut] dengan [kunci] (AndroidKeyStore/KeyChain: tetap lewat java.security). */
    fun tandatangani(atribut: ByteArray, kunci: PrivateKey): ByteArray =
        Signature.getInstance(algoritma(kunci)).run {
            initSign(kunci)
            update(atribut)
            sign()
        }

    /** ContentInfo { signedData } siap ditulis ke /Contents. [rantai] dimulai sertifikat penanda tangan. */
    fun susun(atribut: ByteArray, tandaTangan: ByteArray, rantai: List<X509Certificate>, algoritmaKunci: String): ByteArray {
        val penanda = rantai.first()
        val algIntisari = Der.seq(Der.oid(OID_SHA256))
        val algTtd = if (algoritmaKunci == "EC") Der.seq(Der.oid(OID_ECDSA_SHA256)) else Der.seq(Der.oid(OID_RSA), Der.nol())
        val sid = Der.seq(penanda.issuerX500Principal.encoded, Der.bilangan(penanda.serialNumber))
        // signedAttrs [0] IMPLICIT: penyandian yang sama dengan SET, hanya tag-nya diganti.
        val atributTersirat = atribut.copyOf().also { it[0] = 0xA0.toByte() }
        val infoPenanda = Der.seq(Der.bilangan(1), sid, algIntisari, atributTersirat, algTtd, Der.oktet(tandaTangan))
        val signedData = Der.seq(
            Der.bilangan(1),
            Der.set(algIntisari),
            Der.seq(Der.oid(OID_DATA)),
            Der.konteks(0, Der.gabung(rantai.map { it.encoded })),
            Der.set(infoPenanda),
        )
        return Der.seq(Der.oid(OID_SIGNED_DATA), Der.konteks(0, signedData))
    }
}
