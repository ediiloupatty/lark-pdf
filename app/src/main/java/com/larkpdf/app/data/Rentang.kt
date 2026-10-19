package com.larkpdf.app.data

import com.larkpdf.engine.ButirIsi

/** Rentang halaman ketikan pengguna. Nomor di teks mulai 1; hasil memakai indeks mulai 0. */
object Rentang {
    /**
     * "1-3, 5, 8-" → [0..2, 4..4, 7..jumlah-1]. Pemisah koma, titik koma, atau spasi;
     * "8-" = sampai halaman terakhir. Null bila kosong, terbalik, atau di luar dokumen.
     */
    fun urai(teks: String, jumlah: Int): List<IntRange>? {
        val bagian = teks.replace('–', '-').replace('—', '-').replace(Regex("""\s*-\s*"""), "-")
            .split(',', ';', ' ', '\n').map { it.trim() }.filter { it.isNotEmpty() }
        if (bagian.isEmpty() || jumlah <= 0) return null
        return bagian.map { b ->
            val m = Regex("""^(\d{1,6})(?:-(\d{0,6}))?$""").find(b) ?: return null
            val awal = m.groupValues[1].toInt()
            val akhir = when {
                !b.contains('-') -> awal
                m.groupValues[2].isEmpty() -> jumlah
                else -> m.groupValues[2].toInt()
            }
            if (awal < 1 || akhir > jumlah || akhir < awal) return null
            (awal - 1)..(akhir - 1)
        }
    }

    /** 0..2 → "1-3", 4..4 → "5". */
    fun teks(r: IntRange): String = if (r.first == r.last) "${r.first + 1}" else "${r.first + 1}-${r.last + 1}"

    /** Tiap [n] halaman; sisa di ujung jadi rentang terakhir yang lebih pendek. */
    fun perN(jumlah: Int, n: Int): List<IntRange> =
        if (jumlah <= 0 || n <= 0) emptyList() else (0 until jumlah step n).map { it..minOf(it + n, jumlah) - 1 }

    /**
     * Satu rentang per bab = butir teratas daftar isi, dari halamannya sampai sebelum bab berikutnya.
     * Halaman sebelum bab pertama (sampul, kata pengantar) ikut bab pertama; butir yang menunjuk
     * halaman yang sama digabung (judul pertama dipakai). Kosong bila kurang dari dua bab.
     */
    fun perBab(butir: List<ButirIsi>, jumlah: Int): List<Pair<IntRange, String>> {
        val sah = butir.filter { it.halaman in 0 until jumlah }
        val atas = sah.minOfOrNull { it.tingkat } ?: return emptyList()
        val bab = sah.filter { it.tingkat == atas }.sortedBy { it.halaman }.distinctBy { it.halaman }
        if (bab.size < 2) return emptyList()
        return bab.mapIndexed { i, b ->
            val awal = if (i == 0) 0 else b.halaman
            val akhir = if (i == bab.lastIndex) jumlah - 1 else bab[i + 1].halaman - 1
            (awal..akhir) to b.judul.trim()
        }
    }
}
