package com.larkpdf.app.data

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.larkpdf.app.R

/** Nama, ukuran, dan asal PDF menurut penyedianya (WhatsApp, Gmail, Drive, …). */
data class InfoBerkas(val nama: String, val ukuranBita: Long?, val sumber: String) {
    companion object {
        fun dari(context: Context, uri: Uri): InfoBerkas {
            var nama: String? = null
            var ukuran: Long? = null
            if (uri.scheme == ContentResolver.SCHEME_CONTENT) {
                runCatching {
                    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                        ?.use { c ->
                            if (c.moveToFirst()) {
                                nama = c.getString(0)
                                if (!c.isNull(1)) ukuran = c.getLong(1)
                            }
                        }
                }
            } else {
                nama = uri.lastPathSegment
            }
            val bersih = (nama ?: uri.lastPathSegment ?: "PDF").removeSuffix(".pdf").removeSuffix(".PDF")
            return InfoBerkas(bersih, ukuran, sumberDari(context, uri))
        }

        private fun sumberDari(context: Context, uri: Uri): String {
            val otoritas = uri.authority ?: return context.getString(R.string.sumber_berkas)
            return when {
                "whatsapp" in otoritas -> "WhatsApp"
                otoritas.startsWith("com.google.android.gm") -> "Gmail"
                otoritas.startsWith("com.google.android.apps.docs") -> "Drive"
                else -> runCatching {
                    val pm = context.packageManager
                    pm.resolveContentProvider(otoritas, 0)?.loadLabel(pm)?.toString()
                }.getOrNull() ?: context.getString(R.string.sumber_berkas)
            }
        }
    }
}
