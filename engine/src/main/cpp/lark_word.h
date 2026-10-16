// Struktur halaman untuk PDF → Word: font, potongan teks, gambar, garis, dan arsir.
#pragma once

#include <cstdint>
#include <string>
#include <vector>

#include "fpdfview.h"

namespace lark {

// Satu catatan per elemen, dipisah '|', teks selalu di kolom terakhir. Koordinat = pecahan
// 0–1 dari kiri-atas halaman seperti tampil (rotasi /Rotate sudah diterapkan); ukuran dalam poin.
//   F|indeks|tanda|basis|keluarga                  font (tanda: 1 tebal, 2 miring, 4 serif, 8 lebar tetap)
//   T|x0|y0|x1|y1|dasar|ukuran|font|warna|tanda|teks
//        potongan teks sebaris segaya; dasar = garis dasar (pecahan tinggi); warna = 0xRRGGBB;
//        tanda: 1 tebal, 2 miring, 4 tak terlihat (lapisan OCR), 8 tidak mendatar
//   G|indeks|x0|y0|x1|y1|lebarPx|tinggiPx|putar|cermin
//        gambar (indeks untuk gambarObjek); tampil diputar putar° searah jarum jam setelah dibalik
//        atas-bawah bila cermin = 1
//   L|x0|y0|x1|y1|tebal|warna                       garis lurus mendatar/tegak (tebal dalam poin)
//   K|x0|y0|x1|y1|warna                             kotak berisi warna (arsir sel tabel)
//   V|x0|y0|x1|y1                                   kotak jalur vektor rumit (lengkung/miring: rumus, grafik)
std::vector<std::u16string> strukturHalaman(FPDF_DOCUMENT doc, FPDF_PAGE page);

// Gambar ke-[indeks] (urutan catatan G) sebagai RGBA [lebar] x [tinggi] (baris rapat), masker
// transparansi ikut diterapkan. false = tak ada / gagal.
bool gambarObjek(FPDF_DOCUMENT doc, FPDF_PAGE page, int indeks, int lebar, int tinggi, uint8_t* rgba);

// ---- Dipakai bersama lark_banding.cpp ------------------------------------------------------

// Halaman (poin PDF) → tampilan (poin, kiri-atas, rotasi diterapkan). Dihitung sekali sebagai
// matriks dari FPDF_PageToDevice yang hanya memberi bilangan bulat.
struct Peta {
    double lebar = 0, tinggi = 0;
    double a = 1, b = 0, c = 0, d = 1, e = 0, f = 0;  // x' = a*x + c*y + e, y' = b*x + d*y + f

    explicit Peta(FPDF_PAGE page);

    void titik(double x, double y, double& tx, double& ty) const {
        tx = a * x + c * y + e;
        ty = b * x + d * y + f;
    }
};

// Gambar di halaman dengan kotak tampilnya (poin), urut seperti catatan G.
struct GambarTampil {
    FPDF_PAGEOBJECT objek;
    double x0, y0, x1, y1;
};
std::vector<GambarTampil> gambarTampil(FPDF_PAGE page);

// Gambar objek [o] sebagai RGBA [lebar] x [tinggi] tegak (seperti gambarObjek).
bool gambarObjek(FPDF_DOCUMENT doc, FPDF_PAGE page, FPDF_PAGEOBJECT o, int lebar, int tinggi, uint8_t* rgba);

// Tanda font (1 tebal, 2 miring, 4 serif, 8 lebar tetap) dan nama ASCII aman (basis/keluarga).
int tandaFont(FPDF_FONT f, const std::string& basis);
std::string namaFont(FPDF_FONT f, bool keluarga);

}  // namespace lark
