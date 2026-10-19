package com.larkpdf.app.data

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.UserNotAuthenticatedException
import android.util.AtomicFile
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.spec.MGF1ParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec

/**
 * Tanda tangan tersimpan (paling banyak [MAKS], yang terakhir dipakai di depan). Satu berkas per
 * tanda tangan di penyimpanan privat app (tak ikut cadangan), dienkripsi AES-256-GCM:
 * - biasa: kunci AES di Android Keystore (StrongBox bila ada), tak pernah keluar perangkat;
 * - terkunci (bawaan bila HP punya kunci layar, Android 10+): kunci data acak per berkas dibungkus
 *   RSA-OAEP, dan kunci privatnya hanya bisa dipakai [JEDA_BUKA] detik setelah sidik jari/PIN.
 *   Menyimpan cukup kunci publik (tanpa membuka kunci); membaca selalu perlu.
 * Yang sudah dibuka diingat di memori [LAMA_TERBUKA] sejak terakhir dipakai. Kunci Keystore yang
 * tak berlaku lagi (mis. kunci layar dicabut) membuat berkasnya dibuang: tanda tangan dibuat ulang.
 */
class SimpananTtd(private val app: Context) {
    private val folder = File(app.filesDir, "tanda_tangan")
    private val lama = File(app.filesDir, "tanda_tangan.json")
    private val prefs = app.getSharedPreferences("tanda_tangan", Context.MODE_PRIVATE)
    private val kunci = Mutex()
    private val terbuka = HashMap<String, TandaTangan>()
    private var terakhirDipakai = 0L

    private val _terkunci = MutableStateFlow(prefs.getBoolean(PREF_TERKUNCI, true) && bisaDikunci())

    /** Membaca tanda tangan perlu sidik jari/PIN (lihat [bisaDikunci]). */
    val terkunci: StateFlow<Boolean> = _terkunci.asStateFlow()

    /** Ada tanda tangan yang dibuang karena kuncinya tak berlaku lagi; dibaca sekali oleh UI. */
    @Volatile
    var hilang = false

    fun bisaDikunci(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && app.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

    /** Jumlah tanda tangan tersimpan, tanpa membuka kunci. */
    fun jumlah(): Int = urutan().size + if (lama.exists()) 1 else 0

    /** Ada yang baru bisa dibaca setelah sidik jari/PIN. */
    fun perluBuka(): Boolean {
        kedaluwarsa()
        return urutan().any { it !in terbuka && mode(it) == MODE_TERKUNCI }
    }

    /** Semua yang bisa dibaca sekarang, terakhir dipakai dulu. Dipanggil sesaat setelah kunci dibuka. */
    suspend fun muat(): List<TandaTangan> = withContext(Dispatchers.IO) {
        kunci.withLock {
            pindahkanLama()
            kedaluwarsa()
            terakhirDipakai = System.currentTimeMillis()
            urutan().mapNotNull { id -> terbuka[id] ?: baca(id)?.also { terbuka[id] = it } }
        }
    }

    /** [ttd] baru (atau yang diubah) jadi yang terakhir dipakai; yang ke-[MAKS] + 1 dibuang. */
    suspend fun simpan(ttd: TandaTangan) = withContext(Dispatchers.IO) {
        kunci.withLock {
            tulis(ttd, _terkunci.value && bisaDikunci())
            terbuka[ttd.id] = ttd
            terakhirDipakai = System.currentTimeMillis()
            val baru = listOf(ttd.id) + urutan().filter { it != ttd.id }
            baru.drop(MAKS).forEach(::buang)
            aturUrutan(baru.take(MAKS))
        }
    }

    /** Tanda tangan [id] dipakai: pindah ke depan. */
    suspend fun pakai(id: String) = withContext(Dispatchers.IO) {
        kunci.withLock {
            val u = urutan()
            if (id in u) aturUrutan(listOf(id) + u.filter { it != id })
        }
    }

    suspend fun hapus(id: String) = withContext(Dispatchers.IO) {
        kunci.withLock {
            buang(id)
            aturUrutan(urutan().filter { it != id })
        }
    }

    /**
     * Nyalakan/matikan kunci; berkas yang sudah ada ditulis ulang dengan cara yang baru. Mematikan
     * hanya berlaku untuk yang sudah terbuka (buka kunci + [muat] dulu). False = HP tanpa kunci layar.
     */
    suspend fun aturKunci(aktif: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (aktif && !bisaDikunci()) return@withContext false
        kunci.withLock {
            for (id in urutan()) {
                val t = terbuka[id] ?: if (mode(id) == MODE_BIASA) baca(id) else null
                if (t != null) runCatching { tulis(t, aktif) }.onFailure { Log.w(TAG, "tulis ulang gagal", it) }
            }
            prefs.edit().putBoolean(PREF_TERKUNCI, aktif).apply()
            _terkunci.value = aktif
        }
        true
    }

    private fun kedaluwarsa() {
        if (System.currentTimeMillis() - terakhirDipakai > LAMA_TERBUKA) terbuka.clear()
    }

    private fun berkas(id: String) = AtomicFile(File(folder, "$id.ttd"))

    /** Urutan tersimpan (terakhir dipakai dulu); berkas di luar daftar ikut di ujung. */
    private fun urutan(): List<String> {
        val ada = folder.list()?.filter { it.endsWith(".ttd") }?.map { it.removeSuffix(".ttd") }?.toSet().orEmpty()
        val simpan = prefs.getString(PREF_URUTAN, null)?.split(',')?.filter { it in ada }.orEmpty()
        return simpan + (ada - simpan.toSet()).sorted()
    }

    private fun aturUrutan(u: List<String>) {
        prefs.edit().putString(PREF_URUTAN, u.joinToString(",")).apply()
    }

    private fun buang(id: String) {
        terbuka.remove(id)
        berkas(id).delete()
    }

    private fun mode(id: String): Int = runCatching {
        File(folder, "$id.ttd").inputStream().use { s ->
            val awal = ByteArray(3)
            if (s.read(awal) == 3) awal[2].toInt() else -1
        }
    }.getOrDefault(-1)

    private fun tulis(ttd: TandaTangan, terkunci: Boolean) {
        folder.mkdirs()
        val polos = ByteArrayOutputStream().also { b -> DataOutputStream(b).use(ttd::tulis) }.toByteArray()
        try {
            val aad = ttd.id.toByteArray()
            val isi = ByteArrayOutputStream()
            isi.write(byteArrayOf(AWAL_1, AWAL_2, if (terkunci) MODE_TERKUNCI.toByte() else MODE_BIASA.toByte()))
            if (terkunci) {
                val kunciData = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES).apply { init(256) }.generateKey()
                val bungkus = Cipher.getInstance(RSA).apply { init(Cipher.ENCRYPT_MODE, kunciPublik(), OAEP) }.doFinal(kunciData.encoded)
                DataOutputStream(isi).writeShort(bungkus.size)
                isi.write(bungkus)
                isi.write(enkripsi(kunciData, aad, polos))
            } else {
                isi.write(enkripsi(kunciAes(), aad, polos))
            }
            val b = berkas(ttd.id)
            val keluar = b.startWrite()
            try {
                keluar.write(isi.toByteArray())
                b.finishWrite(keluar)
            } catch (e: Exception) {
                b.failWrite(keluar)
                throw e
            }
        } finally {
            polos.fill(0)
        }
    }

    private fun enkripsi(k: SecretKey, aad: ByteArray, polos: ByteArray): ByteArray {
        val c = Cipher.getInstance(AES).apply {
            init(Cipher.ENCRYPT_MODE, k)
            updateAAD(aad)
        }
        val rahasia = c.doFinal(polos)
        return c.iv + rahasia
    }

    /** Null = belum bisa dibaca (kunci belum dibuka) atau rusak (berkasnya dibuang). */
    private fun baca(id: String): TandaTangan? {
        val data = runCatching { berkas(id).readFully() }.getOrNull() ?: return null
        try {
            if (data.size < 3 + PANJANG_IV + 16 || data[0] != AWAL_1 || data[1] != AWAL_2) throw IOException("bukan berkas tanda tangan")
            var i = 3
            val kunciData: SecretKey = when (data[2].toInt()) {
                MODE_BIASA -> kunciAes()
                MODE_TERKUNCI -> {
                    val n = ((data[3].toInt() and 0xFF) shl 8) or (data[4].toInt() and 0xFF)
                    i = 5 + n
                    if (i + PANJANG_IV + 16 > data.size) throw IOException("bungkus kunci rusak")
                    val privat = keystore().getKey(ALIAS_RSA, null) as? PrivateKey ?: throw KeyPermanentlyInvalidatedException()
                    val mentah = Cipher.getInstance(RSA).apply { init(Cipher.DECRYPT_MODE, privat, OAEP) }.doFinal(data, 5, n)
                    try {
                        SecretKeySpec(mentah.copyOf(), KeyProperties.KEY_ALGORITHM_AES)
                    } finally {
                        mentah.fill(0)
                    }
                }
                else -> throw IOException("mode tak dikenal")
            }
            val polos = Cipher.getInstance(AES).run {
                init(Cipher.DECRYPT_MODE, kunciData, GCMParameterSpec(128, data, i, PANJANG_IV))
                updateAAD(id.toByteArray())
                doFinal(data, i + PANJANG_IV, data.size - i - PANJANG_IV)
            }
            return try {
                TandaTangan.baca(DataInputStream(ByteArrayInputStream(polos))).takeIf { it.id == id } ?: throw IOException("id tak cocok")
            } finally {
                polos.fill(0)
            }
        } catch (e: UserNotAuthenticatedException) {
            return null
        } catch (e: KeyPermanentlyInvalidatedException) {
            Log.w(TAG, "kunci tanda tangan tak berlaku lagi, dibuang", e)
            hilang = true
            buang(id)
        } catch (e: AEADBadTagException) {
            Log.w(TAG, "tanda tangan rusak, dibuang", e)
            buang(id)
        } catch (e: IOException) {
            Log.w(TAG, "tanda tangan rusak, dibuang", e)
            buang(id)
        } catch (e: Exception) {
            // Galat Keystore lain (mis. sibuk): berkas dibiarkan, dicoba lagi lain kali.
            Log.w(TAG, "tanda tangan tak terbaca", e)
        }
        return null
    }

    /** Tanda tangan versi lama (JSON polos) dipindahkan ke berkas terenkripsi, lalu ditimpa nol dan dihapus. */
    private fun pindahkanLama() {
        if (!lama.exists()) return
        runCatching {
            val o = JSONObject(lama.readText())
            val g = o.getJSONArray("garis")
            val t = TandaTangan(
                o.getDouble("rasio").toFloat(),
                List(g.length()) { i -> g.getJSONArray(i).let { a -> FloatArray(a.length()) { a.getDouble(it).toFloat() } } },
            )
            if (t.garis.isNotEmpty() && t.rasio > 0f) {
                tulis(t, _terkunci.value && bisaDikunci())
                aturUrutan(listOf(t.id) + urutan().filter { it != t.id })
            }
        }.onFailure { Log.w(TAG, "tanda tangan lama tak terbaca", it) }
        // Penimpaan nol sebatas yang bisa dilakukan app: memori flash dapat menyimpan salinan lama.
        runCatching { lama.writeBytes(ByteArray(lama.length().toInt())) }
        lama.delete()
    }

    private fun keystore() = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    private fun kunciAes(): SecretKey {
        (keystore().getKey(ALIAS_AES, null) as? SecretKey)?.let { return it }
        fun buat(strongBox: Boolean) = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).run {
            init(
                KeyGenParameterSpec.Builder(ALIAS_AES, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setIsStrongBoxBacked(strongBox)
                    .build(),
            )
            generateKey()
        }
        // StrongBox tak ada (atau menolak) di banyak HP: kunci di TEE.
        return runCatching { buat(true) }.getOrElse { buat(false) }
    }

    /** Kunci publik RSA (dibuat bila belum ada); enkripsinya di perangkat lunak, tanpa perlu membuka kunci. */
    private fun kunciPublik(): java.security.PublicKey {
        val ks = keystore()
        if (!ks.containsAlias(ALIAS_RSA)) {
            fun buat(strongBox: Boolean) = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, KEYSTORE).run {
                val spec = KeyGenParameterSpec.Builder(ALIAS_RSA, KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(2048)
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP)
                    .setUserAuthenticationRequired(true)
                    .setInvalidatedByBiometricEnrollment(false)
                    .setIsStrongBoxBacked(strongBox)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    spec.setUserAuthenticationParameters(JEDA_BUKA, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
                } else {
                    @Suppress("DEPRECATION")
                    spec.setUserAuthenticationValidityDurationSeconds(JEDA_BUKA)
                }
                initialize(spec.build())
                generateKeyPair()
            }
            runCatching { buat(true) }.getOrElse { buat(false) }
        }
        val publik = ks.getCertificate(ALIAS_RSA).publicKey
        return KeyFactory.getInstance(KeyProperties.KEY_ALGORITHM_RSA).generatePublic(X509EncodedKeySpec(publik.encoded))
    }

    private companion object {
        const val TAG = "LarkTtd"
        const val MAKS = 5
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS_AES = "lark-ttd"
        const val ALIAS_RSA = "lark-ttd-terkunci"
        const val AES = "AES/GCM/NoPadding"
        const val RSA = "RSA/ECB/OAEPWithSHA-256AndMGF1Padding"
        const val PANJANG_IV = 12
        const val AWAL_1 = 'L'.code.toByte()
        const val AWAL_2 = 'T'.code.toByte()
        const val MODE_BIASA = 0
        const val MODE_TERKUNCI = 1
        const val PREF_TERKUNCI = "terkunci"
        const val PREF_URUTAN = "urutan"

        /** Detik kunci privat boleh dipakai setelah sidik jari/PIN. */
        const val JEDA_BUKA = 30

        /** Tanda tangan yang sudah terbuka dilupakan dari memori setelah 5 menit tak dipakai. */
        const val LAMA_TERBUKA = 5 * 60_000L

        // Keystore Android memakai SHA-1 untuk MGF1 OAEP; kedua sisi harus sama.
        val OAEP = OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA1, PSource.PSpecified.DEFAULT)
    }
}
