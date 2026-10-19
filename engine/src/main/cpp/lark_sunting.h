// Lark Engine — sunting isi: ganti teks yang sudah ada di PDF, tambah teks baru,
// dan ubah gambar (geser, ubah ukuran, putar, ganti, hapus, tambah). Hanya PDFium
// (tanpa JNI), jadi bisa diuji di komputer.
//
// PDFium menulis ulang aliran isi halaman yang berubah, dan penulisan ulang itu
// tak sempurna: spasi huruf/kata (Tc/Tw) dan teks naik (Ts) hilang, dan status
// teks dari isi lama terbawa ke isi baru. Karena itu setiap suntingan dicoba
// dulu pada salinan halaman di dokumen sementara: hasil sebelum dan sesudah
// ditulis ulang dibandingkan (posisi tiap huruf + gambar halaman). Objek yang
// bergeser ditulis ulang per huruf di posisi aslinya; bila tetap berbeda,
// suntingan ditolak dan dokumen tak disentuh.
#pragma once

#include <cstdint>
#include <memory>
#include <vector>

#include "fpdfview.h"
#include "lark_redaksi.h"

namespace lark {

constexpr int SUNTING_OK = 0;
constexpr int SUNTING_TAK_ADA = 1;    // tak ada teks (atau gambar) di titik itu
constexpr int SUNTING_TAK_BISA = 2;   // tak bisa disunting (di dalam form XObject, tanpa Unicode, sudah berubah)
constexpr int SUNTING_HURUF = 3;      // ada huruf yang tak bisa ditulis dengan font mana pun
constexpr int SUNTING_TAK_AMAN = 4;   // menulis ulang halaman akan mengubah bagian lain
constexpr int SUNTING_GAGAL = 5;
constexpr int SUNTING_FORMAT = 6;     // gambar baru tak terbaca

// Edit gambar.
constexpr int GAMBAR_UBAH = 0;    // letak baru: geser, ubah ukuran, putar (gambarnya sama, urutannya tetap)
constexpr int GAMBAR_GANTI = 1;   // gambar lain di letak baru, di urutan gambar lama
constexpr int GAMBAR_HAPUS = 2;
constexpr int GAMBAR_TAMBAH = 3;  // gambar baru di atas semua isi halaman

// Potongan teks yang bisa disunting: huruf berdekatan pada satu baris dengan font,
// ukuran, dan warna yang sama (kata bergaya lain = potongan lain).
struct Potongan {
    int galat = SUNTING_TAK_ADA;
    std::vector<int> huruf;        // indeks huruf halaman teks, urut sepanjang baris
    std::vector<FPDF_WCHAR> teks;  // tanpa NUL; kata dipisah spasi
    KotakPdf kotak;                // koordinat halaman
    float ukuran = 0;              // tinggi huruf di halaman (poin)
    bool gambar = false;           // lapisan OCR tak terlihat di atas gambar: diganti dengan menutup teks lama
};

// Potongan di titik (x, y) koordinat halaman.
Potongan potonganDi(FPDF_PAGE page, double x, double y);

// Satu suntingan yang sudah diterapkan; memegang objek teks asli yang dicabut
// supaya bisa dikembalikan. Harus dilepas sebelum dokumennya ditutup.
struct Suntingan {
    struct HurufAsal {
        FPDF_PAGEOBJECT objek;  // salah satu dari [asal]
        unsigned int kode;
        double ox, oy;
        FS_MATRIX m;
    };
    int id = 0;
    int halaman = 0;
    std::vector<FPDF_PAGEOBJECT> asal;
    std::vector<HurufAsal> diganti;
    // Selagi diurungkan: objek baru suntingan ini, dicabut dari halaman dan dipegang di sini
    // supaya bisa dipasang lagi (ulang).
    std::vector<FPDF_PAGEOBJECT> baru;
    bool diurung = false;
    // Edit gambar (GAMBAR_*; -1 = suntingan teks). UBAH: letak [lama] → [baru] di tempat.
    // GANTI/HAPUS: gambar asli diganti objek baru (gambar lain, atau jangkar tembus pandang
    // yang menjaga urutannya); selagi tak di halaman, gambar asli dipegang [gambarAsal].
    int jenisGambar = -1;
    FS_MATRIX lama{1, 0, 0, 1, 0, 0};
    FS_MATRIX letakBaru{1, 0, 0, 1, 0, 0};
    FPDF_PAGEOBJECT gambarAsal = nullptr;
    Suntingan() = default;
    Suntingan(const Suntingan&) = delete;
    Suntingan& operator=(const Suntingan&) = delete;
    ~Suntingan();
};

struct HasilSunting {
    int galat = SUNTING_GAGAL;
    unsigned int huruf = 0;    // SUNTING_HURUF: huruf pertama yang tak bisa ditulis
    bool fontAsli = false;     // teks baru memakai font aslinya
    int dibangun = 0;          // huruf lain yang ditulis ulang di posisi aslinya
    std::unique_ptr<Suntingan> catatan;
};

// Ganti potongan [potongan] (Potongan::huruf) di [halaman] dengan [baru] (tanpa NUL;
// kosong = hapus). Hanya kata yang berubah yang ditulis ulang; sisa baris digeser
// sebesar selisih panjangnya. [lama] = teks potongan saat dipilih: bila halaman sudah
// berubah, ditolak. Tak ada yang berubah = SUNTING_OK tanpa catatan.
HasilSunting sunting(FPDF_DOCUMENT doc, int halaman, const std::vector<int>& potongan, const std::vector<FPDF_WCHAR>& lama,
                     const std::vector<FPDF_WCHAR>& baru, int id);

// Tambah teks baru. [m] = arah sumbu x/y teks (vektor satuan, koordinat halaman) dan
// titik kiri-tengah teks di (e, f). [ukuran] poin; 0 = ukuran teks yang umum di halaman.
HasilSunting tambahTeks(FPDF_DOCUMENT doc, int halaman, const FS_MATRIX& m, float ukuran,
                        const std::vector<FPDF_WCHAR>& baru, int id);

// Batalkan suntingan [s]: teks barunya dicabut (disimpan di s.baru), huruf yang diganti dikembalikan.
// Edit gambar: letak lama dipulihkan, atau gambar asli kembali ke urutannya semula.
bool urungkan(FPDF_DOCUMENT doc, Suntingan& s);

// Terapkan lagi suntingan [s] yang sudah diurungkan: huruf yang dikembalikan dicabut, teks barunya dipasang lagi.
bool ulangi(FPDF_DOCUMENT doc, Suntingan& s);

// --- Gambar -------------------------------------------------------------------

// Gambar di halaman. [m] memetakan ruang gambar (persegi satuan; (0, 1) = piksel pertama,
// kiri-atas gambar seperti tersimpan) ke koordinat halaman. [indeks] = urutan objeknya di
// halaman; -1 = di dalam form XObject: terlihat, tetapi tak bisa diubah. Urut dari bawah ke atas.
struct InfoGambar {
    int indeks = -1;
    FS_MATRIX m{1, 0, 0, 1, 0, 0};
    unsigned int lebarPx = 0, tinggiPx = 0;
};

std::vector<InfoGambar> daftarGambar(FPDF_PAGE page);

// Gambar baru (GANTI/TAMBAH): JPEG utuh (disalin apa adanya, tanpa kompres ulang), atau
// piksel BGRA tak terkali alfa (transparansi jadi SMask).
struct IsiGambar {
    FPDF_FILEACCESS* jpeg = nullptr;
    const uint8_t* bgra = nullptr;
    int lebar = 0, tinggi = 0;
};

// Ubah gambar [indeks] (InfoGambar::indeks; diabaikan untuk TAMBAH) di [halaman]. [lama] = letaknya
// saat dipilih: bila sudah berbeda (halaman berubah), ditolak. [baru] = letak baru (UBAH, GANTI,
// TAMBAH). Letak sama dengan [lama] = SUNTING_OK tanpa catatan.
HasilSunting ubahGambar(FPDF_DOCUMENT doc, int halaman, int jenis, int indeks, const FS_MATRIX& lama, const FS_MATRIX& baru,
                        const IsiGambar* isi, int id);

// JPEG asli gambar [o] (aliran DCT tunggal, RGB/abu-abu, tanpa transparansi) apa adanya; kosong bila bukan.
std::vector<uint8_t> jpegAsli(FPDF_PAGE page, FPDF_PAGEOBJECT o);

}  // namespace lark
