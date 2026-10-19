package com.larkpdf.app.data

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.larkpdf.app.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Menyimpan PDF hasil pemindai ML Kit ke Download/Lark PDF agar terlihat di app lain. */
object Pindaian {
    /** "Pindaian 2026-10-18 14.05.33" menurut bahasa app; cap waktunya tetap angka Latin agar urut di pengelola berkas. */
    fun namaBaru(context: Context): String =
        context.getString(R.string.nama_pindaian, SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.ROOT).format(Date()))

    suspend fun simpan(context: Context, sumber: Uri, nama: String = namaBaru(context)): Uri {
        return Keluaran.tulis(context, nama) { pfd ->
            val masuk = context.contentResolver.openInputStream(sumber) ?: error("hasil pindai tak terbaca")
            masuk.use { input -> ParcelFileDescriptor.AutoCloseOutputStream(pfd.dup()).use { input.copyTo(it) } }
        }
    }
}
