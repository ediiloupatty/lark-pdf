package com.larkpdf.app.data

import android.app.RecoverableSecurityException
import android.content.ContentResolver
import android.content.Context
import android.content.ContentValues
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Hasil ganti nama berkas. */
sealed interface HasilGantiNama {
    /** Berhasil; [uri] bisa berbeda dari semula (penyedia dokumen memberi id baru). [nama] tanpa ekstensi. */
    data class Berhasil(val uri: Uri, val nama: String) : HasilGantiNama

    /** Berkas milik app lain di MediaStore: pengguna perlu mengizinkan dulu, lalu coba lagi. */
    data class PerluIzin(val permintaan: IntentSender) : HasilGantiNama

    /** Penyedia tak mengizinkan (lampiran WhatsApp/Gmail, berkas hanya-baca). */
    data object TakBisa : HasilGantiNama
}

/**
 * Ganti nama PDF di tempatnya (bukan salinan): dokumen dari pemilih berkas (penyedia dokumen),
 * MediaStore (Semua PDF, hasil Lark di Download), atau berkas app sendiri (salinan diterima,
 * Android 9). Ekstensi asli dipertahankan; nama yang sudah dipakai di folder yang sama diberi " (n)".
 */
object GantiNama {
    suspend fun ganti(context: Context, uri: Uri, namaBaru: String): HasilGantiNama = withContext(Dispatchers.IO) {
        val nama = Keluaran.bersihkan(namaBaru)
        try {
            when {
                uri.scheme == ContentResolver.SCHEME_FILE -> berkas(uri, nama)
                DocumentsContract.isDocumentUri(context, uri) -> dokumen(context, uri, nama)
                uri.authority == MediaStore.AUTHORITY -> media(context, uri, nama)
                else -> HasilGantiNama.TakBisa
            }
        } catch (e: SecurityException) {
            // Android 10: berkas MediaStore milik app lain = pengguna bisa mengizinkan berkas ini saja.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && e is RecoverableSecurityException) {
                HasilGantiNama.PerluIzin(e.userAction.actionIntent.intentSender)
            } else {
                Log.w(TAG, "ganti nama ditolak: $uri", e)
                HasilGantiNama.TakBisa
            }
        } catch (e: Exception) {
            Log.w(TAG, "ganti nama gagal: $uri", e)
            HasilGantiNama.TakBisa
        }
    }

    /** ".pdf" persis seperti di nama asli (".PDF" tetap kapital); tanpa ekstensi = ".pdf". */
    internal fun ekstensi(namaAsli: String?): String =
        namaAsli?.let { Regex("\\.pdf$", RegexOption.IGNORE_CASE).find(it)?.value } ?: ".pdf"

    /** Nama tanpa ekstensi PDF. */
    internal fun tanpaEkstensi(nama: String): String = nama.replace(Regex("\\.pdf$", RegexOption.IGNORE_CASE), "")

    /** "[nama][ext]", atau "[nama] (n)[ext]" bila [dipakai]. */
    internal fun unik(nama: String, ext: String, dipakai: (String) -> Boolean): String {
        var calon = nama + ext
        var n = 1
        while (dipakai(calon) && n < 1000) calon = "$nama (${n++})$ext"
        return calon
    }

    private fun berkas(uri: Uri, nama: String): HasilGantiNama {
        val lama = File(uri.path ?: return HasilGantiNama.TakBisa)
        val folder = lama.parentFile ?: return HasilGantiNama.TakBisa
        val ext = ekstensi(lama.name)
        // Ganti huruf besar/kecil saja tetap nama berkas yang sama di sistem berkas tak peka huruf.
        val calon = unik(nama, ext) { n -> !n.equals(lama.name, ignoreCase = true) && File(folder, n).exists() }
        if (calon == lama.name) return HasilGantiNama.Berhasil(uri, tanpaEkstensi(calon))
        val tujuan = File(folder, calon)
        return if (lama.renameTo(tujuan)) HasilGantiNama.Berhasil(Uri.fromFile(tujuan), tanpaEkstensi(calon)) else HasilGantiNama.TakBisa
    }

    private fun dokumen(context: Context, uri: Uri, nama: String): HasilGantiNama {
        val resolver = context.contentResolver
        val namaAsli = namaTampil(context, uri)
        val bendera = runCatching {
            resolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_FLAGS), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getInt(0) else 0
            } ?: 0
        }.getOrDefault(0)
        if (bendera and DocumentsContract.Document.FLAG_SUPPORTS_RENAME == 0) {
            // Dokumen MediaStore lewat pemilih berkas (Download, Dokumen) bisa diganti namanya di MediaStore-nya.
            return mediaDariDokumen(context, uri)?.let { media(context, it, nama, kembalikan = uri) } ?: HasilGantiNama.TakBisa
        }
        val namaPenuh = nama + ekstensi(namaAsli)
        if (namaPenuh == namaAsli) return HasilGantiNama.Berhasil(uri, nama)
        // Penyedia sendiri menjaga nama unik di foldernya. null = id dokumen tak berubah.
        val baru = DocumentsContract.renameDocument(resolver, uri, namaPenuh) ?: uri
        if (baru != uri) {
            // Izin dokumen lama dicabut penyedia; yang baru diberikan sementara, disimpan bila boleh.
            runCatching { resolver.takePersistableUriPermission(baru, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
                .recoverCatching { resolver.takePersistableUriPermission(baru, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
        return HasilGantiNama.Berhasil(baru, tanpaEkstensi(namaTampil(context, baru) ?: namaPenuh))
    }

    /** [kembalikan] = URI yang dipakai app (dokumen), bila berbeda dari baris MediaStore yang diubah. */
    private fun media(context: Context, uri: Uri, nama: String, kembalikan: Uri = uri): HasilGantiNama {
        // Android 9: MediaStore hanya mengubah catatannya, bukan nama berkas di penyimpanan.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return HasilGantiNama.TakBisa
        val resolver = context.contentResolver
        val namaAsli = namaTampil(context, uri)
        val ext = ekstensi(namaAsli)
        val id = runCatching { android.content.ContentUris.parseId(uri) }.getOrDefault(-1L)
        val (volume, folder) = resolver.query(uri, arrayOf(MediaStore.MediaColumns.VOLUME_NAME, MediaStore.MediaColumns.RELATIVE_PATH), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) to c.getString(1) else null
        } ?: return HasilGantiNama.TakBisa
        val semua = MediaStore.Files.getContentUri(volume)
        val calon = unik(nama, ext) { n ->
            resolver.query(
                semua,
                arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} = ? COLLATE NOCASE AND ${MediaStore.MediaColumns._ID} != ?",
                arrayOf(folder, n, id.toString()),
                null,
            )?.use { it.count > 0 } == true
        }
        if (calon == namaAsli) return HasilGantiNama.Berhasil(kembalikan, tanpaEkstensi(calon))
        val nilai = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, calon) }
        val berubah = try {
            resolver.update(uri, nilai, null, null)
        } catch (e: SecurityException) {
            // Android 11+: berkas app lain tanpa izin Semua file = minta persetujuan pengguna untuk berkas ini saja.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && e !is RecoverableSecurityException) {
                return HasilGantiNama.PerluIzin(MediaStore.createWriteRequest(resolver, listOf(uri)).intentSender)
            }
            throw e
        }
        if (berubah <= 0) return HasilGantiNama.TakBisa
        return HasilGantiNama.Berhasil(kembalikan, tanpaEkstensi(namaTampil(context, uri) ?: calon))
    }

    /** Baris MediaStore di balik dokumen pemilih berkas (Download/Dokumen di Android 10+); null bila bukan. */
    private fun mediaDariDokumen(context: Context, uri: Uri): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return runCatching { MediaStore.getMediaUri(context, uri) }.getOrNull()
    }

    private fun namaTampil(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    private const val TAG = "LarkGantiNama"
}
