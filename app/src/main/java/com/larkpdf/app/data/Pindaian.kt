package com.larkpdf.app.data

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Menyimpan PDF hasil pemindai ML Kit ke Download/Lark PDF agar terlihat di app lain. */
object Pindaian {
    fun namaBaru(): String = "Pindaian " + SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.ROOT).format(Date())

    suspend fun simpan(context: Context, sumber: Uri, nama: String = namaBaru()): Uri {
        return Keluaran.tulis(context, nama) { pfd ->
            val masuk = context.contentResolver.openInputStream(sumber) ?: error("hasil pindai tak terbaca")
            masuk.use { input -> ParcelFileDescriptor.AutoCloseOutputStream(pfd.dup()).use { input.copyTo(it) } }
        }
    }
}
