// Lark Engine — redaksi: isi PDF di area terpilih DIHAPUS dari berkas, bukan
// sekadar ditutup kotak hitam. Hanya PDFium (tanpa JNI), jadi bisa diuji di
// komputer dengan PDFium versi yang sama.
#pragma once

#include <vector>

#include "fpdfview.h"

namespace lark {

// Kotak dalam koordinat halaman PDF (poin, y ke atas).
struct KotakPdf {
    float kiri = 0, bawah = 0, kanan = 0, atas = 0;
};

struct HasilRedaksi {
    bool ok = false;
    bool rata = false;     // halaman diratakan jadi gambar (cara cadangan)
    int huruf = 0;         // huruf yang dihapus
    int dibangun = 0;      // huruf di luar area yang ditulis ulang
    int gambar = 0;        // gambar yang pikselnya dihitamkan
    int vektor = 0;        // gambar vektor yang dibuang
    int anotasi = 0;       // anotasi/isian formulir yang dibuang
};

// Redaksi satu halaman. Teks yang kena dihapus per huruf (huruf lain pada objek
// yang sama ditulis ulang di posisi aslinya), piksel gambar di area dihitamkan,
// gambar vektor yang sebagian besar di dalam area dibuang, anotasi yang
// menyentuh area dibuang, lalu kotak hitam digambar di atasnya. Bila cara itu
// tak bisa dijamin (teks di dalam form XObject, gambar bertransparansi, font
// yang tak bisa ditulis ulang), halaman diratakan: dirender jadi satu gambar
// dengan kotak hitam, ditambah lapisan teks tak terlihat untuk huruf di luar
// area. Aliran isi halaman dibuat ulang; simpan dokumen secara PENUH (bukan
// inkremental) supaya isi lama tak tertinggal.
// [indeks] = nomor halaman [page] di [doc]: redaksi dicoba dulu pada salinannya supaya teks
// di luar area yang akan bergeser (Tc/Tw/Ts hilang saat ditulis ulang) ikut ditulis per huruf.
HasilRedaksi redaksiHalaman(FPDF_DOCUMENT doc, int indeks, FPDF_PAGE page, const std::vector<KotakPdf>& area);

// Paksa cara rata (dipakai bila pemeriksaan hasil cara biasa gagal).
HasilRedaksi ratakanHalaman(FPDF_DOCUMENT doc, FPDF_PAGE page, const std::vector<KotakPdf>& area);

// Jumlah huruf yang masih ada di area (pemeriksaan setelah berkas hasil dibuka ulang). Harus 0.
int sisaHuruf(FPDF_PAGE page, const std::vector<KotakPdf>& area);

}  // namespace lark
