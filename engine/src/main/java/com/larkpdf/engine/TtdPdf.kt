package com.larkpdf.engine

/**
 * Tanda tangan digital seperti tertulis di PDF (belum diperiksa). [rentang] = /ByteRange
 * (pasangan awal, panjang); [waktu] = /M apa adanya ("D:2026..."); [izinDocMdp] 0 = bukan
 * tanda tangan sertifikasi.
 */
data class TtdPdf(val rentang: List<Long>, val subFilter: String, val waktu: String?, val izinDocMdp: Int, val alasan: String?) {
    companion object {
        /** "rentang|subfilter|waktu|docmdp|alasan"; alasan boleh berisi "|". */
        fun urai(baris: String): TtdPdf? {
            val b = baris.split('|', limit = 5)
            if (b.size < 5) return null
            val rentang = if (b[0].isEmpty()) emptyList() else b[0].split(',').map { it.toLongOrNull() ?: return null }
            return TtdPdf(rentang, b[1], b[2].ifBlank { null }, b[3].toIntOrNull() ?: 0, b[4].trim().ifBlank { null })
        }
    }
}
