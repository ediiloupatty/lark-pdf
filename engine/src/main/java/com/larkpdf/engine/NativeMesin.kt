package com.larkpdf.engine

import java.nio.ByteBuffer

/**
 * Pintu JNI ke liblarkengine.so. Hanya dipanggil dari [MesinService], di proses
 * mesin terisolasi, dan selalu berurutan (PDFium tidak thread-safe).
 */
internal object NativeMesin {
    init {
        System.loadLibrary("larkengine")
    }

    @JvmStatic external fun mulai()

    /**
     * Mengambil alih [fd]. Pegangan dokumen, atau 0 bila gagal (kodenya di galat[0]).
     * Pegangan adalah pointer native: bisa bernilai negatif (pointer bertag di arm64).
     */
    @JvmStatic external fun buka(fd: Int, sandi: ByteArray?, galat: IntArray): Long

    @JvmStatic external fun jumlahHalaman(pegangan: Long): Int

    @JvmStatic external fun ukuranHalaman(pegangan: Long, halaman: Int): FloatArray?

    @JvmStatic external fun render(
        pegangan: Long,
        halaman: Int,
        kanvas: ByteBuffer,
        lebar: Int,
        tinggi: Int,
        x: Int,
        y: Int,
        lebarHalaman: Int,
        tinggiHalaman: Int,
        flags: Int,
    ): Int

    @JvmStatic external fun tutup(pegangan: Long)

    /** [nomorHasil, x0, y0, x1, y1, ...] dalam pecahan halaman. */
    @JvmStatic external fun cari(pegangan: Long, halaman: Int, kueri: String): FloatArray

    @JvmStatic external fun karakterDi(pegangan: Long, halaman: Int, fx: Float, fy: Float): Int

    /** [x0, y0, x1, y1, ...] dalam pecahan halaman. */
    @JvmStatic external fun kotakTeks(pegangan: Long, halaman: Int, awal: Int, jumlah: Int): FloatArray

    @JvmStatic external fun teks(pegangan: Long, halaman: Int, awal: Int, jumlah: Int): String

    /** "tingkat|halaman|fy|judul" per butir, urut dokumen. */
    @JvmStatic external fun daftarIsi(pegangan: Long): Array<String>

    /** "x0|y0|x1|y1|halaman|fy|uri" per kotak tautan. */
    @JvmStatic external fun tautan(pegangan: Long, halaman: Int): Array<String>

    @JvmStatic external fun info(pegangan: Long): Array<String>
}
