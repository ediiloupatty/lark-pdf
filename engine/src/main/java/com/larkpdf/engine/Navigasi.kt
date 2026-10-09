package com.larkpdf.engine

import java.util.Calendar
import java.util.TimeZone

/** Satu butir daftar isi. [halaman] -1 = tanpa tujuan (judul bagian saja); [fy] -1 = awal halaman. */
data class ButirIsi(val tingkat: Int, val halaman: Int, val fy: Float, val judul: String) {
    companion object {
        /** "tingkat|halaman|fy|judul"; judul boleh berisi "|". */
        fun urai(baris: String): ButirIsi? {
            val b = baris.split('|', limit = 4)
            if (b.size < 4) return null
            val tingkat = b[0].toIntOrNull() ?: return null
            val halaman = b[1].toIntOrNull() ?: return null
            val judul = b[3].trim().replace(Regex("\\s+"), " ")
            return ButirIsi(tingkat, halaman, b[2].toFloatOrNull() ?: -1f, judul)
        }
    }
}

/** Kotak tautan di halaman. Tautan dalam: [halaman] >= 0. Tautan luar: [alamat] (http, https, mailto saja). */
data class Tautan(val kotak: Kotak, val halaman: Int, val fy: Float, val alamat: String?) {
    companion object {
        private val SKEMA_AMAN = listOf("http://", "https://", "mailto:")

        /** "x0|y0|x1|y1|halaman|fy|uri"; null bila rusak atau skemanya tak aman (javascript:, file:, intent:, ...). */
        fun urai(baris: String): Tautan? {
            val b = baris.split('|', limit = 7)
            if (b.size < 7) return null
            val angka = b.take(6).map { it.toFloatOrNull() ?: return null }
            val kotak = Kotak(angka[0], angka[1], angka[2], angka[3])
            if (kotak.x1 <= kotak.x0 || kotak.y1 <= kotak.y0) return null
            val halaman = angka[4].toInt()
            if (halaman >= 0) return Tautan(kotak, halaman, angka[5], null)
            val alamat = b[6].trim()
            if (SKEMA_AMAN.none { alamat.startsWith(it, ignoreCase = true) }) return null
            if (alamat.any { it.isISOControl() }) return null
            return Tautan(kotak, -1, -1f, alamat)
        }
    }
}

/** Metadata dokumen. Kosong = tak diisi pembuatnya. */
data class InfoDokumen(
    val judul: String,
    val penulis: String,
    val subjek: String,
    val kataKunci: String,
    val pembuat: String,
    val produser: String,
    val dibuat: Long?,
    val diubah: Long?,
    /** Mis. "1.7"; null bila tak diketahui. */
    val versi: String?,
) {
    companion object {
        fun urai(isi: Array<out String?>): InfoDokumen? {
            if (isi.size < 9) return null
            val v = isi[8]?.toIntOrNull()?.takeIf { it in 10..29 }
            return InfoDokumen(
                judul = isi[0].orEmpty().trim(),
                penulis = isi[1].orEmpty().trim(),
                subjek = isi[2].orEmpty().trim(),
                kataKunci = isi[3].orEmpty().trim(),
                pembuat = isi[4].orEmpty().trim(),
                produser = isi[5].orEmpty().trim(),
                dibuat = tanggal(isi[6].orEmpty()),
                diubah = tanggal(isi[7].orEmpty()),
                versi = v?.let { "${it / 10}.${it % 10}" },
            )
        }

        /** Tanggal PDF "D:YYYYMMDDHHmmSSOHH'mm'" (bagian belakang boleh hilang) → milidetik epoch. */
        fun tanggal(teks: String): Long? {
            val m = Regex("""^(?:D:)?(\d{4})(\d{2})?(\d{2})?(\d{2})?(\d{2})?(\d{2})?([Zz+\-])?(\d{2})?'?(\d{2})?""")
                .find(teks.trim()) ?: return null
            val g = m.groupValues
            val tahun = g[1].toInt()
            val bulan = g[2].ifEmpty { "01" }.toInt()
            val hari = g[3].ifEmpty { "01" }.toInt()
            val jam = g[4].ifEmpty { "0" }.toInt()
            val menit = g[5].ifEmpty { "0" }.toInt()
            val detik = g[6].ifEmpty { "0" }.toInt()
            if (tahun < 1900 || bulan !in 1..12 || hari !in 1..31 || jam > 23 || menit > 59 || detik > 59) return null
            val zona = when (g[7]) {
                "+", "-" -> {
                    val h = g[8].ifEmpty { "00" }
                    val mm = g[9].ifEmpty { "00" }
                    TimeZone.getTimeZone("GMT${g[7]}$h:$mm")
                }
                // Tanpa zona: anggap UTC, sama dengan pembaca PDF lain.
                else -> TimeZone.getTimeZone("UTC")
            }
            return Calendar.getInstance(zona).apply {
                clear()
                set(tahun, bulan - 1, hari, jam, menit, detik)
            }.timeInMillis
        }
    }
}
