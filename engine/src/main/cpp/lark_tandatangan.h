// Lark Engine — tanda tangan digital PDF (PAdES, ETSI.CAdES.detached).
//
// Bagian ini hanya MENYIAPKAN: membaca struktur PDF dengan qpdf lalu menyusun
// pembaruan inkremental (objek tanda tangan berisi tempat kosong untuk CMS,
// kolom tanda tangan + tampilannya, halaman dan AcroForm yang diperbarui, xref).
// Berkas asli tak diubah sedikit pun, jadi tanda tangan yang sudah ada tetap sah.
// CMS-nya dibuat di app (kunci privat tak pernah masuk proses mesin), lalu ditulis
// ke tempat kosong itu. Tanpa JNI: bisa diuji di komputer.
#pragma once

#include <functional>
#include <string>

#include <qpdf/QPDF.hh>

namespace lark {

struct PermintaanTtd {
    int halaman = 0;
    // Kotak tampilan, pecahan dari kiri-atas halaman seperti di layar.
    float fx0 = 0, fy0 = 0, fx1 = 0, fy1 = 0;
    std::string nama;      // UTF-8, untuk /Name
    std::string waktu;     // tanggal PDF, mis. "D:20261010145000+08'00'"
    // Isi aliran tampilan untuk BBox [0 0 lebar tinggi] (arah layar). Sumber daya tersedia:
    // /F1 Helvetica, /F2 Helvetica-Bold (WinAnsi), /GS1 isian 85% buram.
    std::string tampilan;
    float lebar = 0, tinggi = 0;
    int ruangIsi = 16384;  // bita disediakan untuk CMS (ditulis heksadesimal: 2x)
};

struct SiapTtd {
    int galat = 0;          // 0 = berhasil; lihat GALAT_TTD_*
    std::string tambahan;   // bita yang ditambahkan di ujung berkas asli
    long long awalIsi = 0;  // posisi mutlak '<' /Contents
    long long akhirIsi = 0; // posisi mutlak setelah '>'
};

constexpr int GALAT_TTD_TERKUNCI = 1;  // PDF berpassword: hapus password dulu
constexpr int GALAT_TTD_HALAMAN = 2;
constexpr int GALAT_TTD_STRUKTUR = 3;  // startxref/trailer tak terbaca

// [baca](posisi, n) mengembalikan bita berkas asli; [panjang] = ukuran berkas asli.
SiapTtd siapkanTtd(QPDF& pdf, const std::function<std::string(long long, size_t)>& baca, long long panjang, const PermintaanTtd& p);

}  // namespace lark
