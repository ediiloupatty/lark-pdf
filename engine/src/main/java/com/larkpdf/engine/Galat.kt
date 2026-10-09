package com.larkpdf.engine

/** Kode galat mesin. Cermin FPDF_ERR_* (1–8) + kode sendiri di lark_engine.cpp. */
enum class Galat(val kode: Int) {
    TAK_DIKENAL(1),
    BERKAS(2),
    FORMAT(3),
    SANDI(4),
    KEAMANAN(5),
    HALAMAN(6),
    TAK_BISA_DICARI(100),
    DOKUMEN_TAK_ADA(101),
    KANVAS(102),
    MESIN_MATI(103),
    SIMPAN(104),
    FORMAT_GAMBAR(105),
    ;

    companion object {
        /** Kode dari mesin (boleh negatif) → [Galat]; yang asing jadi [TAK_DIKENAL]. */
        fun dari(kode: Long): Galat {
            val k = if (kode < 0) -kode else kode
            return entries.firstOrNull { it.kode.toLong() == k } ?: TAK_DIKENAL
        }
    }
}

class GalatMesin(val galat: Galat) : Exception("Lark Engine: $galat")
