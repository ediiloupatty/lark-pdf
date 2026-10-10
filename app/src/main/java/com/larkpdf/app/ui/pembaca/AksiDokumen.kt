package com.larkpdf.app.ui.pembaca

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/** Bagikan dan cetak. Berkas asli tak pernah diubah. */
object AksiDokumen {
    /**
     * Izin baca dari app pengirim (mis. WhatsApp) belum tentu boleh diteruskan,
     * jadi PDF disalin dulu ke cache privat lalu dibagikan lewat FileProvider sendiri.
     */
    suspend fun bagikan(context: Context, uri: String, nama: String) {
        val salinan = withContext(Dispatchers.IO) {
            val folder = File(context.cacheDir, "bagikan").apply {
                deleteRecursively()
                mkdirs()
            }
            val berkas = File(folder, namaAman(nama) + ".pdf")
            // Izin dari app asal bisa sudah habis: batal diam-diam, bukan menjatuhkan app.
            runCatching { context.contentResolver.openInputStream(Uri.parse(uri)) }.getOrNull()?.use { input ->
                berkas.outputStream().use { input.copyTo(it) }
            } ?: return@withContext null
            berkas
        } ?: return
        val uriBagikan = FileProvider.getUriForFile(context, context.packageName + ".berkas", salinan)
        val kirim = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uriBagikan)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(Intent.createChooser(kirim, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
        }
    }

    fun cetak(context: Context, uri: String, nama: String, jumlahHalaman: Int) {
        val pencetak = context.getSystemService(PrintManager::class.java) ?: return
        pencetak.print(nama, AdaptorCetak(context.applicationContext, Uri.parse(uri), nama, jumlahHalaman), null)
    }

    private fun namaAman(nama: String) = nama.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(80).ifBlank { "dokumen" }

    /** PDF sudah siap cetak: cukup alirkan bita aslinya ke layanan cetak. */
    private class AdaptorCetak(
        private val context: Context,
        private val uri: Uri,
        private val nama: String,
        private val jumlahHalaman: Int,
    ) : PrintDocumentAdapter() {
        override fun onLayout(
            lama: PrintAttributes?,
            baru: PrintAttributes,
            batal: CancellationSignal?,
            callback: LayoutResultCallback,
            ekstra: Bundle?,
        ) {
            if (batal?.isCanceled == true) {
                callback.onLayoutCancelled()
                return
            }
            val info = PrintDocumentInfo.Builder("$nama.pdf")
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .setPageCount(if (jumlahHalaman > 0) jumlahHalaman else PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                .build()
            callback.onLayoutFinished(info, lama != baru)
        }

        override fun onWrite(
            halaman: Array<out PageRange>,
            tujuan: ParcelFileDescriptor,
            batal: CancellationSignal?,
            callback: WriteResultCallback,
        ) {
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(tujuan.fileDescriptor).use { input.copyTo(it) }
                } ?: error("PDF tak terbaca")
                callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (e: Exception) {
                callback.onWriteFailed(e.message)
            }
        }
    }
}
