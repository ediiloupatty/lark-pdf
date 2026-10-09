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

    /** Jumlah halaman PDF baru, atau galat negatif. [daftar] = [indeksSumber, halaman, putar] berulang. */
    @JvmStatic external fun susun(sumber: LongArray, daftar: IntArray, fdKeluar: Int): Int

    /** Jumlah halaman PDF baru dari JPEG, atau galat negatif. [ukuran] = [lebarPt, tinggiPt] per gambar. */
    @JvmStatic external fun dariGambar(fdGambar: IntArray, ukuran: FloatArray, fdKeluar: Int): Int

    /** Anotasi baru; [jenis] lihat [Anotasi]. */
    @JvmStatic external fun tambahAnotasi(
        pegangan: Long,
        halaman: Int,
        jenis: Int,
        data: FloatArray,
        warna: Int,
        tebal: Float,
        teks: String?,
        nama: String,
    ): Boolean

    @JvmStatic external fun hapusAnotasi(pegangan: Long, halaman: Int, nama: String): Boolean

    @JvmStatic external fun hapusAnotasiDi(pegangan: Long, halaman: Int, fx: Float, fy: Float, radius: Float): Boolean

    /** "indeks|x0|y0|x1|y1|isi" per catatan. */
    @JvmStatic external fun catatan(pegangan: Long, halaman: Int): Array<String>

    @JvmStatic external fun ubahCatatan(pegangan: Long, halaman: Int, indeks: Int, teks: String): Boolean

    @JvmStatic external fun simpan(pegangan: Long, fd: Int, inkremental: Boolean): Boolean
}
