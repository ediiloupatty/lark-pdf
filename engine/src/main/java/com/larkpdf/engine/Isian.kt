package com.larkpdf.engine

/** Jenis isian formulir (cermin FPDF_FORMFIELD_*). */
enum class JenisIsian(val kode: Int) {
    CENTANG(2),
    RADIO(3),
    MENU(4),
    DAFTAR(5),
    TEKS(6),
    ;

    companion object {
        fun dari(kode: Int): JenisIsian? = entries.firstOrNull { it.kode == kode }
    }
}

/**
 * Satu kolom formulir (widget) di halaman. [indeks] = urutan anotasinya di
 * halaman; [kotak] pecahan halaman. [opsi]/[terpilih] untuk menu dan daftar.
 */
data class Isian(
    val indeks: Int,
    val jenis: JenisIsian,
    val bendera: Int,
    val kotak: Kotak,
    val label: String,
    val nilai: String,
    val dicentang: Boolean,
    val opsi: List<String>,
    val terpilih: Set<Int>,
) {
    val bacaSaja get() = bendera and READONLY != 0
    val banyakBaris get() = jenis == JenisIsian.TEKS && bendera and MULTILINE != 0
    val sandi get() = jenis == JenisIsian.TEKS && bendera and PASSWORD != 0
    val banyakPilihan get() = jenis == JenisIsian.DAFTAR && bendera and MULTI_SELECT != 0

    /** Label untuk manusia: "form1[0].nama_lengkap[0]" → "nama lengkap". */
    val labelRapi: String
        get() = label.substringAfterLast('.').replace(Regex("""\[\d+]"""), "").replace('_', ' ').trim().ifEmpty { label }

    companion object {
        const val READONLY = 1
        const val MULTILINE = 1 shl 12
        const val PASSWORD = 1 shl 13
        const val MULTI_SELECT = 1 shl 21

        private const val PEMISAH = '\u001F'
        private const val PEMISAH_OPSI = '\u001E'

        /** Satu baris dari mesin (kolom dipisah \u001F, opsi \u001E); null bila rusak atau jenisnya tak ditangani. */
        fun urai(baris: String): Isian? {
            val b = baris.split(PEMISAH)
            if (b.size < 12) return null
            val indeks = b[0].toIntOrNull()?.takeIf { it >= 0 } ?: return null
            val jenis = b[1].toIntOrNull()?.let(JenisIsian::dari) ?: return null
            val bendera = b[2].toIntOrNull() ?: 0
            val angka = b.subList(3, 7).map { it.toFloatOrNull() ?: return null }
            val kotak = Kotak(angka[0], angka[1], angka[2], angka[3])
            if (kotak.x1 <= kotak.x0 || kotak.y1 <= kotak.y0) return null
            val opsi = if (b[10].isEmpty()) emptyList() else b[10].split(PEMISAH_OPSI)
            val terpilih = b[11].split(',').mapNotNull { it.toIntOrNull() }.toSet()
            return Isian(indeks, jenis, bendera, kotak, b[7], b[8], b[9] == "1", opsi, terpilih)
        }
    }
}
