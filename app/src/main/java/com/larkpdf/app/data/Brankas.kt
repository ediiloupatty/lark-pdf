package com.larkpdf.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Sandi PDF yang diingat. Dienkripsi AES-GCM dengan kunci Android Keystore
 * (tak pernah keluar dari perangkat); nama kuncinya sidik URI, jadi nama berkas
 * pun tak tersimpan polos. Bila kunci Keystore hilang, sandi lama dibuang diam-diam.
 */
class Brankas(context: Context) {
    private val prefs = context.getSharedPreferences("brankas", Context.MODE_PRIVATE)
    private val _versi = MutableStateFlow(0)

    /** Naik setiap ada sandi disimpan/dilupakan: indeks teks ikut menyesuaikan. */
    val versi: StateFlow<Int> = _versi.asStateFlow()

    fun ada(uri: String): Boolean = prefs.contains(sidik(uri))

    fun ambil(uri: String): String? {
        val simpan = prefs.getString(sidik(uri), null) ?: return null
        return runCatching {
            val bita = Base64.decode(simpan, Base64.NO_WRAP)
            val sandi = Cipher.getInstance(TRANSFORMASI).run {
                init(Cipher.DECRYPT_MODE, kunci(), GCMParameterSpec(128, bita, 0, PANJANG_IV))
                doFinal(bita, PANJANG_IV, bita.size - PANJANG_IV)
            }
            try {
                sandi.decodeToString()
            } finally {
                sandi.fill(0)
            }
        }.onFailure {
            Log.w(TAG, "sandi tak terbaca, dibuang", it)
            lupa(uri)
        }.getOrNull()
    }

    fun simpan(uri: String, sandi: String) {
        runCatching {
            val polos = sandi.encodeToByteArray()
            try {
                val c = Cipher.getInstance(TRANSFORMASI).apply { init(Cipher.ENCRYPT_MODE, kunci()) }
                val rahasia = c.doFinal(polos)
                prefs.edit().putString(sidik(uri), Base64.encodeToString(c.iv + rahasia, Base64.NO_WRAP)).apply()
                _versi.update { it + 1 }
            } finally {
                polos.fill(0)
            }
        }.onFailure { Log.w(TAG, "sandi tak tersimpan", it) }
    }

    fun lupa(uri: String) {
        if (!prefs.contains(sidik(uri))) return
        prefs.edit().remove(sidik(uri)).apply()
        _versi.update { it + 1 }
    }

    fun lupaSemua() {
        prefs.edit().clear().apply()
        runCatching { KeyStore.getInstance(KEYSTORE).apply { load(null) }.deleteEntry(ALIAS) }
        _versi.update { it + 1 }
    }

    private fun kunci(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            generateKey()
        }
    }

    private fun sidik(uri: String): String =
        MessageDigest.getInstance("SHA-256").digest(uri.toByteArray()).joinToString("") { "%02x".format(it) }

    private companion object {
        const val TAG = "LarkBrankas"
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "lark-sandi-pdf"
        const val TRANSFORMASI = "AES/GCM/NoPadding"
        const val PANJANG_IV = 12
    }
}
