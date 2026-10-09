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

    /** Mengambil alih [fd]. Pegangan (> 0) atau kode galat negatif. */
    @JvmStatic external fun buka(fd: Int, sandi: ByteArray?): Long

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
}
