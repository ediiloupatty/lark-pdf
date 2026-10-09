package com.larkpdf.engine;

import android.os.ParcelFileDescriptor;
import android.os.SharedMemory;

// Antarmuka proses mesin terisolasi. Nilai negatif = kode galat (lihat Galat.kt).
interface IMesin {
    // Membuka PDF dari deskriptor baca-saja. Mengembalikan id dokumen (> 0).
    long buka(in ParcelFileDescriptor berkas, in byte[] sandi);

    int jumlahHalaman(long dok);

    // [lebar, tinggi] dalam poin PDF, atau null bila halaman tak ada.
    float[] ukuranHalaman(long dok, int halaman);

    // Ukuran semua halaman sekaligus: [l0, t0, l1, t1, ...] dalam poin PDF.
    float[] ukuranSemua(long dok);

    // Merender satu ubin halaman ke kanvas (RGBA 8888, baris = lebar * 4).
    int render(long dok, int halaman, in SharedMemory kanvas, int lebar, int tinggi,
            int x, int y, int lebarHalaman, int tinggiHalaman, int flags);

    void tutup(long dok);

    // Semua kemunculan kueri di satu halaman: [nomorHasil, x0, y0, x1, y1, ...], pecahan 0-1.
    float[] cari(long dok, int halaman, String kueri);

    // Indeks karakter di titik (pecahan halaman), atau -1.
    int karakterDi(long dok, int halaman, float fx, float fy);

    // Kotak-kotak rentang teks: [x0, y0, x1, y1, ...], pecahan 0-1.
    float[] kotakTeks(long dok, int halaman, int awal, int jumlah);

    // Teks rentang; jumlah < 0 = sampai akhir halaman.
    String teks(long dok, int halaman, int awal, int jumlah);

    // Daftar isi yang diratakan: "tingkat|halaman|fy|judul" (fy -1 = tak ditentukan).
    String[] daftarIsi(long dok);

    // Tautan di halaman: "x0|y0|x1|y1|halaman|fy|uri"; tautan luar = halaman -1.
    String[] tautan(long dok, int halaman);

    // Metadata: Title, Author, Subject, Keywords, Creator, Producer, CreationDate, ModDate, versi.
    String[] info(long dok);

    // PDF baru dari halaman dokumen terbuka, ditulis ke keluar. daftar = [indeksSumber, halaman, putar] berulang.
    // Mengembalikan jumlah halaman, atau galat negatif.
    int susun(in long[] dok, in int[] daftar, in ParcelFileDescriptor keluar);

    // PDF baru dari gambar JPEG; ukuran = [lebarPt, tinggiPt] per gambar.
    int dariGambar(in ParcelFileDescriptor[] gambar, in float[] ukuran, in ParcelFileDescriptor keluar);
}
