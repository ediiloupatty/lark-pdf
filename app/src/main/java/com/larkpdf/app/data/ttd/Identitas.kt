package com.larkpdf.app.data.ttd

import android.content.Context
import android.security.KeyChain
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Date
import java.util.UUID
import javax.security.auth.x500.X500Principal

/** Sumber kunci penanda tangan. [kode] untuk diingat di Setelan. */
sealed interface Identitas {
    val kode: String

    /** Sertifikat Lark: kunci EC P-256 dibuat di Android Keystore (tak bisa dikeluarkan), sertifikat ditandatangani sendiri. */
    data class Lark(val alias: String) : Identitas {
        override val kode get() = "lark:$alias"
    }

    /** Sertifikat yang terpasang di HP (KeyChain), mis. .p12 dari penyelenggara sertifikat elektronik. */
    data class Sistem(val alias: String) : Identitas {
        override val kode get() = "sistem:$alias"
    }

    companion object {
        fun urai(kode: String?): Identitas? = when {
            kode == null -> null
            kode.startsWith("lark:") -> Lark(kode.removePrefix("lark:"))
            kode.startsWith("sistem:") -> Sistem(kode.removePrefix("sistem:"))
            else -> null
        }
    }
}

data class InfoIdentitas(val identitas: Identitas, val nama: String, val penerbit: String, val berlakuSampai: Date)

/** Kelola identitas penanda tangan. Semua akses kunci di luar thread utama. */
class KelolaIdentitas(private val context: Context) {
    private fun keystore() = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    suspend fun daftarLark(): List<InfoIdentitas> = withContext(Dispatchers.IO) {
        val ks = keystore()
        ks.aliases().toList().filter { it.startsWith(AWALAN) }.mapNotNull { alias ->
            (ks.getCertificate(alias) as? X509Certificate)?.let { info(Identitas.Lark(alias), it) }
        }.sortedBy { it.nama }
    }

    /** Kunci baru di Android Keystore; sertifikatnya atas nama [nama], berlaku 10 tahun. */
    suspend fun buatLark(nama: String): InfoIdentitas = withContext(Dispatchers.IO) {
        val alias = AWALAN + UUID.randomUUID()
        val sekarang = System.currentTimeMillis()
        val spek = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setCertificateSubject(X500Principal("CN=" + lolosDn(nama.trim())))
            .setCertificateSerialNumber(BigInteger(63, SecureRandom()).add(BigInteger.ONE))
            .setCertificateNotBefore(Date(sekarang - HARI))
            .setCertificateNotAfter(Date(sekarang + 3653 * HARI))
            .build()
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, KEYSTORE).run {
            initialize(spek)
            generateKeyPair()
        }
        info(Identitas.Lark(alias), keystore().getCertificate(alias) as X509Certificate)
    }

    suspend fun hapusLark(alias: String) = withContext(Dispatchers.IO) { keystore().deleteEntry(alias) }

    /** Info sertifikat; null bila sudah tak ada atau akses dicabut. */
    suspend fun info(id: Identitas): InfoIdentitas? = withContext(Dispatchers.IO) {
        runCatching { rantai(id).firstOrNull()?.let { info(id, it) } }.getOrNull()
    }

    /** Kunci privat + rantai sertifikat (penanda tangan lebih dulu). Melempar bila akses ditolak. */
    suspend fun kunci(id: Identitas): Pair<PrivateKey, List<X509Certificate>> = withContext(Dispatchers.IO) {
        when (id) {
            is Identitas.Lark -> {
                val e = keystore().getEntry(id.alias, null) as KeyStore.PrivateKeyEntry
                e.privateKey to e.certificateChain.map { it as X509Certificate }
            }
            is Identitas.Sistem -> {
                val k = KeyChain.getPrivateKey(context, id.alias) ?: error("akses kunci ditolak")
                k to rantai(id)
            }
        }
    }

    private fun rantai(id: Identitas): List<X509Certificate> = when (id) {
        is Identitas.Lark -> keystore().getCertificateChain(id.alias)?.map { it as X509Certificate }.orEmpty()
        is Identitas.Sistem -> KeyChain.getCertificateChain(context, id.alias)?.toList().orEmpty()
    }

    private fun info(id: Identitas, c: X509Certificate) =
        InfoIdentitas(id, namaUmum(c.subjectX500Principal), namaUmum(c.issuerX500Principal), c.notAfter)

    companion object {
        private const val KEYSTORE = "AndroidKeyStore"
        private const val AWALAN = "lark-ttd-"
        private const val HARI = 24L * 60 * 60 * 1000

        /** CN dari nama X.500 (RFC 2253); seluruh nama bila tak ada CN. */
        fun namaUmum(p: X500Principal): String {
            val dn = p.getName(X500Principal.RFC2253)
            var i = 0
            while (i < dn.length) {
                val akhir = ujungRdn(dn, i)
                val rdn = dn.substring(i, akhir)
                if (rdn.startsWith("CN=", ignoreCase = true)) return bukaDn(rdn.substring(3))
                i = akhir + 1
            }
            return dn
        }

        private fun ujungRdn(dn: String, mulai: Int): Int {
            var i = mulai
            while (i < dn.length) {
                when (dn[i]) {
                    '\\' -> i++
                    ',' -> return i
                }
                i++
            }
            return dn.length
        }

        private fun bukaDn(v: String): String {
            val s = StringBuilder()
            var i = 0
            while (i < v.length) {
                if (v[i] == '\\' && i + 1 < v.length) {
                    val heks = v.substring(i + 1, minOf(v.length, i + 3))
                    if (heks.length == 2 && heks.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) {
                        s.append(heks.toInt(16).toChar())
                        i += 3
                    } else {
                        s.append(v[i + 1])
                        i += 2
                    }
                } else {
                    s.append(v[i++])
                }
            }
            return s.toString()
        }

        fun lolosDn(nama: String): String {
            val s = StringBuilder()
            nama.forEachIndexed { i, c ->
                if (c in ",+\"\\<>;=" || (i == 0 && (c == '#' || c == ' ')) || (i == nama.lastIndex && c == ' ')) s.append('\\')
                s.append(c)
            }
            return s.toString()
        }
    }
}
