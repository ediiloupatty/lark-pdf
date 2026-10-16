// Isi halaman untuk Bandingkan PDF: token teks bergaya dan gambar bersidik. Hanya membaca.
#pragma once

#include <cstddef>
#include <string>
#include <vector>

#include "fpdfview.h"

namespace lark {

// Satu catatan per elemen, dipisah '|', teks token selalu di kolom terakhir. Koordinat = pecahan
// 0–1 dari kiri-atas halaman seperti tampil (rotasi /Rotate sudah diterapkan); ukuran dalam poin.
//   F|indeks|tanda|basis|keluarga            font (seperti lark_word.h)
//   G|x0|y0|x1|y1|sidik|rata                 gambar; sidik = dHash 64 bit (hex) gambar 9x8 abu-abu,
//                                            rata = warna rata-rata 0xRRGGBB (desimal)
//   W|pisah|ukuran|font|warna|tanda|kotak|teks
//        satu token: kata (huruf/angka), satu tanda baca, atau satu aksara tanpa spasi (CJK, Thai).
//        pisah: 0 menempel ke token sebelumnya, 1 spasi, 2 baris baru. warna = 0xRRGGBB (desimal).
//        tanda (seperti catatan T lark_word.h): 1 tebal tiruan (isi + garis), 4 tak terlihat
//        (lapisan OCR), 8 tidak mendatar; tebal/miring sebenarnya dari font (F).
//        kotak: "x0,y0,x1,y1" per baris dipisah ';' (kata dipenggal di ujung baris = dua kotak;
//        tanda hubung pemenggalnya dibuang).
//   M|berikut                                token belum habis: panggil lagi dengan mulai = berikut
// Token dimulai dari indeks [mulai]; F selalu ikut, G hanya bila mulai = 0. Keluaran dibatasi
// [batasHuruf] unit UTF-16 (transaksi binder), sisanya lewat M.
std::vector<std::u16string> isiBanding(FPDF_DOCUMENT doc, FPDF_PAGE page, int mulai, size_t batasHuruf);

}  // namespace lark
