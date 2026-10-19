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

    // Bit izin /P (lihat IzinPdf); -1 = semua diizinkan.
    int izin(long dok);

    // /ViewerPreferences /Direction: 1 = kanan ke kiri (/R2L), 0 = kiri ke kanan.
    int arah(long dok);

    // PDF baru dari halaman dokumen terbuka, ditulis ke keluar. daftar = [indeksSumber, halaman, putar] berulang;
    // [-1, lebar, tinggi] = halaman kosong (1/100 poin). Mengembalikan jumlah halaman, atau galat negatif.
    int susun(in long[] dok, in int[] daftar, in ParcelFileDescriptor keluar);

    // PDF baru dari gambar JPEG; ukuran = [lebarPt, tinggiPt] per gambar.
    int dariGambar(in ParcelFileDescriptor[] gambar, in float[] ukuran, in ParcelFileDescriptor keluar);

    // Anotasi baru (jenis lihat Anotasi.kt; data pecahan halaman). nama = /NM unik.
    boolean tambahAnotasi(long dok, int halaman, int jenis, in float[] data, int warna, float tebal, String teks, String nama);

    // Hapus anotasi bernama nama (urung).
    boolean hapusAnotasi(long dok, int halaman, String nama);

    // Penghapus: sembunyikan anotasi teratas di titik; radius pecahan lebar halaman.
    // "bendera|nama" (lihat Tersembunyi), null bila tak ada yang kena.
    String sembunyikanAnotasiDi(long dok, int halaman, float fx, float fy, float radius, String namaBaru);

    // Sembunyikan anotasi ke-indeks (hapus catatan). Seperti sembunyikanAnotasiDi.
    String sembunyikanAnotasi(long dok, int halaman, int indeks, String namaBaru);

    // Ganti /F anotasi bernama nama: munculkan lagi (urung penghapus) atau sembunyikan lagi (ulang).
    boolean aturBenderaAnotasi(long dok, int halaman, String nama, int bendera);

    // Catatan di halaman: "indeks|x0|y0|x1|y1|isi".
    String[] catatan(long dok, int halaman);

    // Ubah isi catatan ke-indeks; teks kosong = hapus.
    boolean ubahCatatan(long dok, int halaman, int indeks, String teks);

    // Tulis dokumen beserta perubahannya ke keluar. inkremental = berkas asli + perubahan di ujung.
    boolean simpan(long dok, in ParcelFileDescriptor keluar, boolean inkremental);

    // Lapisan teks OCR tak terlihat: kotak [x0, y0, x1, y1] per kata. Jumlah kata yang ditambahkan.
    int tambahTeksTersembunyi(long dok, int halaman, in float[] kotak, in String[] kata);

    // Isian formulir di halaman (lihat Isian.kt).
    String[] isian(long dok, int halaman);

    // Ganti isi kolom teks ke-indeks.
    boolean isiTeks(long dok, int halaman, int indeks, String teks);

    // Ketuk centang/radio ke-indeks.
    boolean ketukIsian(long dok, int halaman, int indeks);

    // Pilihan menu/daftar ke-indeks = opsi.
    boolean pilihOpsi(long dok, int halaman, int indeks, in int[] opsi);

    // qpdf, langsung pada berkas. 0 = tanpa enkripsi, 1 = terenkripsi, negatif = galat.
    int periksaSandi(in ParcelFileDescriptor masuk, in byte[] sandi);

    // PDF lebih kecil; tingkat 0 = tanpa rugi, 1 = seimbang, 2 = terkecil. 0 = berhasil.
    int kompres(in ParcelFileDescriptor masuk, in byte[] sandi, in ParcelFileDescriptor keluar, int tingkat);

    // Kunci AES-256. sandiBaru kosong = terbuka tanpa password; sandiPemilik null = sama dengan sandiBaru;
    // izin = bit /P yang diberikan (cetak, salin). 0 = berhasil.
    int kunci(in ParcelFileDescriptor masuk, in byte[] sandiLama, in ParcelFileDescriptor keluar, in byte[] sandiBaru, in byte[] sandiPemilik, int izin);

    // Salinan tanpa password/pembatasan. 0 = berhasil.
    int hapusSandi(in ParcelFileDescriptor masuk, in byte[] sandi, in ParcelFileDescriptor keluar);

    // Redaksi halaman: kotak pecahan [x0, y0, x1, y1] berulang; rata = paksa diratakan jadi gambar.
    // [ok, rata, huruf, dibangun, gambar, vektor, anotasi], atau null bila gagal.
    int[] redaksi(long dok, int halaman, in float[] kotak, boolean rata);

    // Huruf yang masih ada di kotak (pemeriksaan hasil redaksi). Negatif = galat.
    int sisaRedaksi(long dok, int halaman, in float[] kotak);

    // Tulis dokumen penuh tanpa enkripsi (hasil redaksi).
    boolean simpanBersih(long dok, in ParcelFileDescriptor keluar);

    // qpdf: rapikan hasil redaksi lalu tulis ulang penuh. 0 = berhasil.
    int rapikanRedaksi(in ParcelFileDescriptor masuk, in ParcelFileDescriptor keluar);

    // Tanda tangan digital di dokumen (lihat TtdPdf.kt).
    String[] daftarTtd(long dok);

    // PDF → Word: catatan struktur halaman (lihat Word.kt), null bila halaman gagal dimuat.
    String[] strukturHalaman(long dok, int halaman);

    // Gambar objek [indeks] dari strukturHalaman ke kanvas RGBA lebar x tinggi.
    boolean gambarObjek(long dok, int halaman, int indeks, in SharedMemory kanvas, int lebar, int tinggi);

    // Bandingkan: token bergaya + gambar bersidik mulai token [mulai] (lihat Banding.kt / lark_banding.h).
    // null bila halaman gagal dimuat; catatan "M|berikut" = panggil lagi mulai berikut.
    String[] isiBanding(long dok, int halaman, int mulai);

    // Sunting teks (lihat Sunting.kt). Potongan di titik (pecahan): "galat|x0,y0,x1,y1|i1,i2,...|gambar|teks".
    String potonganTeks(long dok, int halaman, float fx, float fy);

    // [galat, id, huruf, fontAsli]; id 0 = tak ada yang berubah.
    int[] suntingTeks(long dok, int halaman, in int[] huruf, String lama, String baru);

    // Tambah teks di titik (pecahan, kiri-tengah teks). Hasil seperti suntingTeks.
    int[] tambahTeks(long dok, int halaman, float fx, float fy, String teks);

    // Batalkan suntingan/tambahan teks [id].
    boolean urungSunting(long dok, int id);

    // Terapkan lagi suntingan [id] yang sudah dibatalkan.
    boolean ulangSunting(long dok, int id);

    // Edit gambar (lihat ObjekGambar.kt). Gambar di halaman, dari bawah ke atas:
    // "indeks|x0,y0,x1,y1,x2,y2|lebarPx,tinggiPx"; null bila halaman gagal dimuat.
    String[] daftarGambar(long dok, int halaman);

    // jenis = EditGambar.*; lama/baru = sudut pecahan. Gambar baru (ganti/tambah) lewat jpeg (JPEG utuh)
    // atau piksel (BGRA tak terkali alfa, lebar x tinggi); yang tak dipakai null. Hasil seperti suntingTeks;
    // id bisa diurung/diulang lewat urungSunting/ulangSunting.
    int[] ubahGambar(long dok, int halaman, int jenis, int indeks, in float[] lama, in float[] baru,
            in ParcelFileDescriptor jpeg, in SharedMemory piksel, int lebar, int tinggi);

    // Gambar objek [indeks] ke kanvas RGBA lebar x tinggi, tegak seperti tersimpan.
    boolean pikselGambar(long dok, int halaman, int indeks, in SharedMemory kanvas, int lebar, int tinggi);

    // JPEG asli gambar [indeks] ke keluar: 1 = tertulis, 0 = tak bisa disalin apa adanya, negatif = galat.
    int jpegGambar(long dok, int halaman, int indeks, in ParcelFileDescriptor keluar);

    // qpdf: salinan masuk + pembaruan inkremental tanda tangan digital dengan tempat CMS kosong.
    // kotak = pecahan [x0, y0, x1, y1]; nama/waktu/tampilan UTF-8. [galat, awalIsi, akhirIsi].
    long[] siapkanTtd(in ParcelFileDescriptor masuk, in ParcelFileDescriptor keluar, int halaman, in float[] kotak,
            in byte[] nama, in byte[] waktu, in byte[] tampilan, float lebar, float tinggi, int ruang);
}
