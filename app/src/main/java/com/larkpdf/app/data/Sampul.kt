package com.larkpdf.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import com.larkpdf.engine.LarkEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/** Sampul = halaman pertama dokumen, dirender kecil sekali lalu disimpan di cache privat. */
class Sampul(context: Context, private val engine: LarkEngine, private val brankas: Brankas) {
    private val folder = File(context.cacheDir, "sampul")
    private val kunci = Mutex()
    private val memori = object : LruCache<String, Bitmap>(Memori.bita(context, 16 * 1024 * 1024)) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    init {
        // Sampul ada di cache disk; di latar cukup dibaca ulang dari sana.
        Memori.saatDiLatar(context) { memori.evictAll() }
    }

    /** Null bila dokumen tak bisa dibuka (izin habis, berpassword, rusak). */
    suspend fun ambil(uri: String, lebarPx: Int): Bitmap? = withContext(Dispatchers.IO) {
        val nama = sidik(uri) + "-" + lebarPx
        memori.get(nama)?.let { return@withContext it }
        val berkas = File(folder, "$nama.jpg")
        if (berkas.exists()) {
            BitmapFactory.decodeFile(berkas.path)?.let {
                memori.put(nama, it)
                return@withContext it
            }
        }
        kunci.withLock {
            val gambar = runCatching {
                val dokumen = engine.buka(Uri.parse(uri), brankas.ambil(uri))
                try {
                    dokumen.render(0, lebarPx)
                } finally {
                    dokumen.tutup()
                }
            }.getOrNull() ?: return@withLock null
            folder.mkdirs()
            runCatching { berkas.outputStream().use { gambar.compress(Bitmap.CompressFormat.JPEG, 85, it) } }
            memori.put(nama, gambar)
            gambar
        }
    }

    /** Sampul satu dokumen (mis. sandinya dilupakan: halaman pertamanya tak boleh tertinggal). */
    fun hapus(uri: String) {
        val awalan = sidik(uri) + "-"
        memori.snapshot().keys.filter { it.startsWith(awalan) }.forEach { memori.remove(it) }
        folder.listFiles { f -> f.name.startsWith(awalan) }?.forEach { it.delete() }
    }

    fun hapusSemua() {
        memori.evictAll()
        folder.deleteRecursively()
    }

    companion object {
        /**
         * Sampul yang sudah ada di cache disk saja, tanpa merender: widget yang dibangunkan sistem
         * saat UI app belum dibuka tak boleh menghidupkan proses mesin.
         */
        fun dariCache(context: Context, uri: String, lebarPx: Int): Bitmap? {
            val berkas = File(File(context.cacheDir, "sampul"), sidik(uri) + "-" + lebarPx + ".jpg")
            return if (berkas.exists()) BitmapFactory.decodeFile(berkas.path) else null
        }

        private fun sidik(teks: String): String =
            MessageDigest.getInstance("SHA-1").digest(teks.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}
