package com.larkpdf.app.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Berkas buatan app (PDF pindaian, gabungan, hasil atur halaman, DOCX, …) disimpan di
 * Download/Lark PDF supaya terlihat di app lain. Android 9 (tanpa izin
 * penyimpanan): folder dokumen milik app.
 */
object Keluaran {
    /** Membuat [nama].[ekstensi] lalu [isi] menulis ke deskriptornya. Berkas setengah jadi dibuang bila gagal. */
    suspend fun tulis(
        context: Context,
        nama: String,
        ekstensi: String = "pdf",
        mime: String = "application/pdf",
        isi: suspend (ParcelFileDescriptor) -> Unit,
    ): Uri = withContext(Dispatchers.IO) {
        val namaBerkas = bersihkan(nama) + "." + ekstensi
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val nilai = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, namaBerkas)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Lark PDF")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val tujuan = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, nilai)
                ?: error("MediaStore menolak berkas baru")
            try {
                val pfd = resolver.openFileDescriptor(tujuan, "w") ?: error("tujuan tak bisa ditulis")
                pfd.use { isi(it) }
                resolver.update(tujuan, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            } catch (e: Throwable) {
                resolver.delete(tujuan, null, null)
                throw e
            }
            tujuan
        } else {
            val folder = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir
            var berkas = File(folder, namaBerkas)
            var n = 1
            while (berkas.exists()) berkas = File(folder, bersihkan(nama) + " (${n++}).$ekstensi")
            try {
                ParcelFileDescriptor.open(berkas, ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_WRITE_ONLY).use { isi(it) }
            } catch (e: Throwable) {
                berkas.delete()
                throw e
            }
            Uri.fromFile(berkas)
        }
    }

    /** Karakter yang dilarang sistem berkas diganti; nama dibatasi panjangnya. */
    fun bersihkan(nama: String): String =
        nama.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]"), "_").trim().take(120).ifEmpty { "PDF" }
}
