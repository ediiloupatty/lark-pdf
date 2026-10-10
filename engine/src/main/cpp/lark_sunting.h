// Lark Engine — sunting teks: ganti teks yang sudah ada di PDF, atau tambah teks
// baru. Hanya PDFium (tanpa JNI), jadi bisa diuji di komputer.
//
// PDFium menulis ulang aliran isi halaman yang berubah, dan penulisan ulang itu
// tak sempurna: spasi huruf/kata (Tc/Tw) dan teks naik (Ts) hilang, dan status
// teks dari isi lama terbawa ke isi baru. Karena itu setiap suntingan dicoba
// dulu pada salinan halaman di dokumen sementara: hasil sebelum dan sesudah
// ditulis ulang dibandingkan (posisi tiap huruf + gambar halaman). Objek yang
// bergeser ditulis ulang per huruf di posisi aslinya; bila tetap berbeda,
// suntingan ditolak dan dokumen tak disentuh.
#pragma once

#include <memory>
#include <vector>

#include "fpdfview.h"
#include "lark_redaksi.h"

namespace lark {

constexpr int SUNTING_OK = 0;
constexpr int SUNTING_TAK_ADA = 1;    // tak ada teks di titik itu
constexpr int SUNTING_TAK_BISA = 2;   // teks tak bisa disunting (di dalam form XObject, tanpa Unicode, sudah berubah)
constexpr int SUNTING_HURUF = 3;      // ada huruf yang tak bisa ditulis dengan font mana pun
constexpr int SUNTING_TAK_AMAN = 4;   // menulis ulang halaman akan mengubah bagian lain
constexpr int SUNTING_GAGAL = 5;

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

// Batalkan suntingan [s]: teks barunya dibuang, huruf yang diganti dikembalikan.
bool urungkan(FPDF_DOCUMENT doc, const Suntingan& s);

}  // namespace lark
