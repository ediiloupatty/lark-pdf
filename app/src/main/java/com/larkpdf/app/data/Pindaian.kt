package com.larkpdf.app.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Menyimpan PDF hasil pemindai ML Kit ke Download/Lark PDF agar terlihat di app lain. */
object Pindaian {
    suspend fun simpan(context: Context, sumber: Uri): Uri = withContext(Dispatchers.IO) {
        val nama = "Pindaian " + SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.ROOT).format(Date()) + ".pdf"
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val nilai = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, nama)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Lark PDF")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val tujuan = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, nilai)
                ?: error("MediaStore menolak berkas baru")
            try {
                salin(context, sumber, tujuan)
                resolver.update(tujuan, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            } catch (e: Exception) {
                resolver.delete(tujuan, null, null)
                throw e
            }
            tujuan
        } else {
            // Android 9: tanpa izin penyimpanan, simpan di folder milik app.
            val folder = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir
            val berkas = File(folder, nama)
            resolver.openInputStream(sumber)?.use { input -> berkas.outputStream().use { input.copyTo(it) } }
                ?: error("hasil pindai tak terbaca")
            Uri.fromFile(berkas)
        }
    }

    private fun salin(context: Context, dari: Uri, ke: Uri) {
        val resolver = context.contentResolver
        val masuk = resolver.openInputStream(dari) ?: error("hasil pindai tak terbaca")
        val keluar = resolver.openOutputStream(ke) ?: error("tujuan tak bisa ditulis")
        masuk.use { input -> keluar.use { input.copyTo(it) } }
    }
}
