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

    /** Bit izin /P; -1 = semua (tanpa enkripsi atau dibuka dengan password pemilik). */
    @JvmStatic external fun izin(pegangan: Long): Int

    /** /ViewerPreferences /Direction: 1 = kanan ke kiri (/R2L), 0 = kiri ke kanan. */
    @JvmStatic external fun arah(pegangan: Long): Int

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

    /** "bendera|nama" anotasi yang disembunyikan penghapus; null bila tak ada yang kena. */
    @JvmStatic external fun sembunyikanAnotasiDi(pegangan: Long, halaman: Int, fx: Float, fy: Float, radius: Float, namaBaru: String): String?

    @JvmStatic external fun sembunyikanAnotasi(pegangan: Long, halaman: Int, indeks: Int, namaBaru: String): String?

    @JvmStatic external fun aturBenderaAnotasi(pegangan: Long, halaman: Int, nama: String, bendera: Int): Boolean

    /** "indeks|x0|y0|x1|y1|isi" per catatan. */
    @JvmStatic external fun catatan(pegangan: Long, halaman: Int): Array<String>

    @JvmStatic external fun ubahCatatan(pegangan: Long, halaman: Int, indeks: Int, teks: String): Boolean

    @JvmStatic external fun simpan(pegangan: Long, fd: Int, inkremental: Boolean): Boolean

    /** Isian formulir di halaman; format baris lihat [Isian.urai]. */
    @JvmStatic external fun isian(pegangan: Long, halaman: Int): Array<String>

    /** Teks OCR tak terlihat; [kotak] = [x0, y0, x1, y1] pecahan per kata. Jumlah kata yang ditambahkan. */
    @JvmStatic external fun tambahTeksTersembunyi(pegangan: Long, halaman: Int, kotak: FloatArray, kata: Array<String>): Int

    @JvmStatic external fun isiTeks(pegangan: Long, halaman: Int, indeks: Int, teks: String): Boolean

    @JvmStatic external fun ketukIsian(pegangan: Long, halaman: Int, indeks: Int): Boolean

    @JvmStatic external fun pilihOpsi(pegangan: Long, halaman: Int, indeks: Int, opsi: IntArray): Boolean

    // --- qpdf: langsung pada berkas (fd), tak memakai dokumen PDFium yang terbuka ---

    /** 0 = tanpa enkripsi, 1 = terenkripsi, negatif = galat (-4 = perlu atau salah password). */
    @JvmStatic external fun periksaSandi(fd: Int, sandi: ByteArray?): Int

    /** [tingkat] 0 = tanpa rugi, 1 = seimbang, 2 = terkecil. 0 = berhasil, negatif = galat. */
    @JvmStatic external fun kompres(fdMasuk: Int, sandi: ByteArray?, fdKeluar: Int, tingkat: Int): Int

    /** AES-256; [sandiLama] untuk PDF yang sudah berpassword. [izin] = bit /P yang diberikan. 0 = berhasil. */
    @JvmStatic external fun kunci(fdMasuk: Int, sandiLama: ByteArray?, fdKeluar: Int, sandiBaru: ByteArray, sandiPemilik: ByteArray?, izin: Int): Int

    /** Salinan tanpa enkripsi. 0 = berhasil. */
    @JvmStatic external fun hapusSandi(fdMasuk: Int, sandi: ByteArray?, fdKeluar: Int): Int

    /** Redaksi halaman; [kotak] pecahan berulang. [ok, rata, huruf, dibangun, gambar, vektor, anotasi] atau null. */
    @JvmStatic external fun redaksi(pegangan: Long, halaman: Int, kotak: FloatArray, rata: Boolean): IntArray?

    /** Huruf yang masih ada di [kotak]; negatif = galat. */
    @JvmStatic external fun sisaRedaksi(pegangan: Long, halaman: Int, kotak: FloatArray): Int

    /** Tulis penuh tanpa enkripsi. */
    @JvmStatic external fun simpanBersih(pegangan: Long, fd: Int): Boolean

    /** qpdf: rapikan hasil redaksi + tulis ulang penuh. 0 = berhasil. */
    @JvmStatic external fun rapikanRedaksi(fdMasuk: Int, fdKeluar: Int): Int

    /** Tanda tangan digital: "rentang|subfilter|waktu|docmdp|alasan" per tanda tangan. */
    @JvmStatic external fun daftarTtd(pegangan: Long): Array<String>

    /** PDF → Word: catatan struktur halaman (lark_word.h), atau null bila halaman gagal dimuat. */
    @JvmStatic external fun strukturHalaman(pegangan: Long, halaman: Int): Array<String>?

    /** Bandingkan: catatan isi halaman mulai token [mulai] (lark_banding.h), atau null bila halaman gagal dimuat. */
    @JvmStatic external fun isiBanding(pegangan: Long, halaman: Int, mulai: Int): Array<String>?

    /** Gambar objek ke [kanvas] RGBA [lebar] x [tinggi]. */
    @JvmStatic external fun gambarObjek(pegangan: Long, halaman: Int, indeks: Int, kanvas: ByteBuffer, lebar: Int, tinggi: Int): Boolean

    @JvmStatic external fun potonganTeks(pegangan: Long, halaman: Int, fx: Float, fy: Float): String?

    @JvmStatic external fun suntingTeks(pegangan: Long, halaman: Int, huruf: IntArray, lama: String, baru: String): IntArray?

    @JvmStatic external fun tambahTeks(pegangan: Long, halaman: Int, fx: Float, fy: Float, teks: String): IntArray?

    @JvmStatic external fun urungSunting(pegangan: Long, id: Int): Boolean

    @JvmStatic external fun ulangSunting(pegangan: Long, id: Int): Boolean

    /** Edit gambar: gambar di halaman (lihat ObjekGambar), atau null bila halaman gagal dimuat. */
    @JvmStatic external fun daftarGambar(pegangan: Long, halaman: Int): Array<String>?

    /** [galat, id, 0, 0]; gambar baru lewat [fdJpeg] (>= 0) atau [bgra] [lebar] x [tinggi]. */
    @JvmStatic external fun ubahGambar(
        pegangan: Long,
        halaman: Int,
        jenis: Int,
        indeks: Int,
        lama: FloatArray?,
        baru: FloatArray?,
        fdJpeg: Int,
        bgra: ByteBuffer?,
        lebar: Int,
        tinggi: Int,
    ): IntArray?

    @JvmStatic external fun pikselGambar(pegangan: Long, halaman: Int, indeks: Int, kanvas: ByteBuffer, lebar: Int, tinggi: Int): Boolean

    /** JPEG asli ke [fd]: 1 = tertulis, 0 = tak bisa disalin apa adanya, negatif = galat. */
    @JvmStatic external fun jpegGambar(pegangan: Long, halaman: Int, indeks: Int, fd: Int): Int

    /** Siapkan tanda tangan digital. [galat, awalIsi, akhirIsi]. */
    @JvmStatic external fun siapkanTtd(
        fdMasuk: Int,
        fdKeluar: Int,
        halaman: Int,
        kotak: FloatArray,
        nama: ByteArray,
        waktu: ByteArray,
        tampilan: ByteArray,
        lebar: Float,
        tinggi: Float,
        ruang: Int,
    ): LongArray?
}
