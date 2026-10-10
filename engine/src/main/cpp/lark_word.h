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

}  // namespace lark
