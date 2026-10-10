package com.larkpdf.app.data.word

import com.larkpdf.engine.GambarPdf

/** Gambar [indeks] di halaman [halaman] (indeks dari strukturHalaman). */
data class KunciGambar(val halaman: Int, val indeks: Int)

enum class Rata { KIRI, TENGAH, KANAN, PENUH }

/** Isi paragraf: teks, gambar sebaris, atau gambar mengambang di posisi halaman. Ukuran dalam poin. */
sealed interface Isi

data class Lari(
    val teks: String,
    val font: String,
    val ukuran: Float,
    val tebal: Boolean = false,
    val miring: Boolean = false,
    val garisBawah: Boolean = false,
    /** 0xRRGGBB; 0 = hitam (bawaan). */
    val warna: Int = 0,
    /** 1 = superskrip, -1 = subskrip. */
    val posisi: Int = 0,
) : Isi

/** Nomor halaman otomatis (kepala/kaki) bergaya [gaya]. */
data class NomorHalaman(val gaya: Lari) : Isi

data class GambarSebaris(val kunci: KunciGambar, val lebar: Float, val tinggi: Float) : Isi

/** [x], [y] dari kiri-atas halaman. [belakang] = di belakang teks (latar). */
data class GambarApung(val kunci: KunciGambar, val x: Float, val y: Float, val lebar: Float, val tinggi: Float, val belakang: Boolean) : Isi

/** Garis di bawah paragraf (garis kop surat, pemisah). */
data class GarisParagraf(val ganda: Boolean, val tebal: Float, val warna: Int)

/** Tab: posisi dari tepi kiri teks; [kanan] = rata kanan. */
data class Tab(val posisi: Float, val kanan: Boolean = false)

sealed interface Blok

/**
 * Paragraf. [kiri] = indentasi kiri, [barisPertama] = tambahan baris pertama (negatif = gantung),
 * [sebelum] = jarak sebelum paragraf, [jarakBaris] = jarak antarbaris (paling sedikit; [jarakPas] = tepat).
 */
data class Paragraf(
    val isi: List<Isi>,
    val rata: Rata = Rata.KIRI,
    val kiri: Float = 0f,
    /** Indentasi kanan; negatif = masuk ke margin (baris yang lebih panjang dari lebar teks). */
    val kanan: Float = 0f,
    val barisPertama: Float = 0f,
    val sebelum: Float = 0f,
    val jarakBaris: Float? = null,
    val jarakPas: Boolean = false,
    val tab: List<Tab> = emptyList(),
    val garis: GarisParagraf? = null,
    val pisahHalaman: Boolean = false,
    /** Mulai di kolom berikutnya (halaman berkolom). */
    val kolomBaru: Boolean = false,
    /** Ukuran tanda paragraf (paragraf kosong dibuat setipis mungkin). */
    val ukuranTanda: Float? = null,
) : Blok

/** Mulai dari sini teks mengalir dalam kolom selebar [lebar] berjarak [jarak]; kosong = satu kolom. */
data class PisahKolom(val lebar: List<Float>, val jarak: List<Float>) : Blok

data class Tepi(val tebal: Float, val warna: Int)

enum class Gabung { TIDAK, AWAL, LANJUT }

data class Sel(
    val lebar: Float,
    val rentang: Int,
    val gabung: Gabung,
    val isi: List<Paragraf>,
    val arsir: Int?,
    val atas: Tepi?,
    val bawah: Tepi?,
    val kiri: Tepi?,
    val kanan: Tepi?,
)

data class BarisTabel(val tinggi: Float, val sel: List<Sel>)

/** [kiri] = jarak tepi kiri tabel dari margin. */
data class Tabel(val kolom: List<Float>, val baris: List<BarisTabel>, val kiri: Float) : Blok

data class Margin(val kiri: Float, val kanan: Float, val atas: Float, val bawah: Float)

/** Satu bagian Word (ukuran halaman sama); halaman PDF berikutnya dimulai dengan pisah halaman. */
data class Bagian(
    val lebar: Float,
    val tinggi: Float,
    val margin: Margin,
    val blok: List<Blok>,
    val kepala: Tepian? = null,
    val kaki: Tepian? = null,
    val nomor: Penomoran? = null,
    /** Semua gambar yang dirujuk bagian ini; indeks ≥ [VEKTOR] = wilayah vektor yang dirender dari halaman. */
    val gambar: Map<KunciGambar, GambarPdf> = emptyMap(),
)

/** Indeks gambar pertama untuk wilayah vektor (rumus, grafik) yang dirender jadi gambar. */
const val VEKTOR = 100_000
