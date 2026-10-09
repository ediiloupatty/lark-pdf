package com.larkpdf.app.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

/** Satu PDF di penyimpanan HP. [jalurFolder] = kunci kelompok, [namaFolder] = yang ditampilkan. */
data class BerkasPdf(
    val uri: String,
    val nama: String,
    val jalurFolder: String,
    val namaFolder: String,
    val ukuran: Long,
    val diubah: Long,
)

/** Izin untuk melihat semua PDF: "Akses semua file" (Android 11+) atau baca penyimpanan (Android 9–10). */
object AksesSemuaFile {
    fun diizinkan(context: Context): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }

    /** Layar setelan sistem untuk menyalakan "Akses semua file" (Android 11+). */
    fun intentSetelan(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.fromParts("package", context.packageName, null))
}

/**
 * Semua PDF di HP, langsung dari indeks MediaStore (tak memindai berkas sendiri,
 * jadi 1.000 PDF tetap tampil seketika). Null = izin belum diberikan.
 */
class SemuaPdf(private val context: Context) {
    private val _daftar = MutableStateFlow<List<BerkasPdf>?>(null)
    val daftar: StateFlow<List<BerkasPdf>?> = _daftar.asStateFlow()

    suspend fun muat() = withContext(Dispatchers.IO) {
        if (!AksesSemuaFile.diizinkan(context)) {
            _daftar.value = null
            return@withContext
        }
        val koleksi = MediaStore.Files.getContentUri("external")
        val kolomJalur = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) MediaStore.MediaColumns.RELATIVE_PATH else @Suppress("DEPRECATION") MediaStore.MediaColumns.DATA
        val proyeksi = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            kolomJalur,
        )
        val hasil = ArrayList<BerkasPdf>()
        runCatching {
            context.contentResolver.query(
                koleksi,
                proyeksi,
                "${MediaStore.MediaColumns.MIME_TYPE} = ? OR ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?",
                arrayOf("application/pdf", "%.pdf"),
                "${MediaStore.MediaColumns.DATE_MODIFIED} DESC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val nama = c.getString(1) ?: continue
                    val jalur = c.getString(4).orEmpty()
                    val jalurFolder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) jalur.trimEnd('/') else File(jalur).parent.orEmpty()
                    hasil += BerkasPdf(
                        uri = ContentUris.withAppendedId(koleksi, c.getLong(0)).toString(),
                        nama = nama.removeSuffix(".pdf").removeSuffix(".PDF"),
                        jalurFolder = jalurFolder,
                        namaFolder = jalurFolder.substringAfterLast('/').ifBlank { jalurFolder.ifBlank { "/" } },
                        ukuran = c.getLong(2),
                        diubah = c.getLong(3) * 1000,
                    )
                }
            }
        }
        _daftar.value = hasil
    }
}
