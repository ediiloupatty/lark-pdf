// Uji edit gambar di komputer: PDFium (Windows, versi sama dengan Android).
// uji_gambar buat keluar.pdf foto.jpg      PDF uji: teks + gambar BGRA + JPEG + teks di atas gambar
// uji_gambar periksa masuk.pdf foto.jpg awalan
//   Untuk setiap gambar di setiap halaman: geser+perkecil, putar, ganti (JPEG), hapus, lalu tambah;
//   tiap langkah diurung (gambar halaman harus kembali sama) dan diulang. Hasil akhir disimpan
//   penuh lalu dibuka ulang untuk memastikan perubahan tertulis. <awalan>_hN_*.ppm = gambar halaman.
#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>
#include <vector>

#include "fpdf_edit.h"
#include "fpdf_save.h"
#include "fpdfview.h"
#include "lark_sunting.h"

namespace {

struct Tulis : FPDF_FILEWRITE {
    FILE* f;
};
int tulisBlok(FPDF_FILEWRITE* s, const void* d, unsigned long n) {
    return fwrite(d, 1, n, static_cast<Tulis*>(s)->f) == n;
}

bool simpan(FPDF_DOCUMENT doc, const std::string& nama) {
    Tulis t;
    t.version = 1;
    t.WriteBlock = tulisBlok;
    t.f = fopen(nama.c_str(), "wb");
    if (t.f == nullptr) return false;
    const bool ok = FPDF_SaveAsCopy(doc, &t, FPDF_NO_INCREMENTAL);
    fclose(t.f);
    return ok;
}

struct Piksel {
    int w = 0, h = 0;
    std::vector<unsigned char> abu;
};

Piksel render(FPDF_DOCUMENT doc, int hal, const std::string& ppm = "") {
    Piksel g;
    FPDF_PAGE p = FPDF_LoadPage(doc, hal);
    if (p == nullptr) return g;
    g.w = (int)(FPDF_GetPageWidthF(p) * 1.5);
    g.h = (int)(FPDF_GetPageHeightF(p) * 1.5);
    FPDF_BITMAP b = FPDFBitmap_Create(g.w, g.h, 0);
    FPDFBitmap_FillRect(b, 0, 0, g.w, g.h, 0xFFFFFFFF);
    FPDF_RenderPageBitmap(b, p, 0, 0, g.w, g.h, 0, getenv("TANPA_ANOT") ? 0 : FPDF_ANNOT);
    auto* px = (unsigned char*)FPDFBitmap_GetBuffer(b);
    const int st = FPDFBitmap_GetStride(b);
    FILE* f = ppm.empty() ? nullptr : fopen(ppm.c_str(), "wb");
    if (f != nullptr) fprintf(f, "P6\n%d %d\n255\n", g.w, g.h);
    g.abu.resize((size_t)g.w * g.h);
    for (int y = 0; y < g.h; ++y)
        for (int x = 0; x < g.w; ++x) {
            unsigned char* q = px + y * st + x * 4;
            g.abu[(size_t)y * g.w + x] = (unsigned char)((q[0] + 2 * q[1] + q[2]) / 4);
            if (f != nullptr) {
                unsigned char rgb[3] = {q[2], q[1], q[0]};
                fwrite(rgb, 1, 3, f);
            }
        }
    if (f != nullptr) fclose(f);
    FPDFBitmap_Destroy(b);
    FPDF_ClosePage(p);
    return g;
}

long beda(const Piksel& a, const Piksel& b) {
    if (a.w != b.w || a.h != b.h) return -1;
    long n = 0;
    for (size_t i = 0; i < a.abu.size(); ++i)
        if (std::abs((int)a.abu[i] - (int)b.abu[i]) > 48) ++n;
    return n;
}

// Kotak piksel yang berbeda (untuk melacak sisa beda), dalam poin halaman dari kiri-atas.
std::string kotakBeda(const Piksel& a, const Piksel& b) {
    int x0 = a.w, y0 = a.h, x1 = -1, y1 = -1;
    for (int y = 0; y < a.h && a.w == b.w && a.h == b.h; ++y)
        for (int x = 0; x < a.w; ++x) {
            const size_t i = (size_t)y * a.w + x;
            if (std::abs((int)a.abu[i] - (int)b.abu[i]) <= 48) continue;
            x0 = std::min(x0, x), y0 = std::min(y0, y), x1 = std::max(x1, x), y1 = std::max(y1, y);
        }
    if (x1 < 0) return "";
    char s[96];
    snprintf(s, sizeof(s), " di [%.0f,%.0f – %.0f,%.0f] pt", x0 / 1.5, y0 / 1.5, x1 / 1.5, y1 / 1.5);
    return s;
}

std::vector<lark::InfoGambar> gambar(FPDF_DOCUMENT doc, int hal) {
    FPDF_PAGE p = FPDF_LoadPage(doc, hal);
    if (p == nullptr) return {};
    std::vector<lark::InfoGambar> g = lark::daftarGambar(p);
    FPDF_ClosePage(p);
    return g;
}

const char* namaGalat(int g) {
    static const char* nama[] = {"OK", "TAK_ADA", "TAK_BISA", "HURUF", "TAK_AMAN", "GAGAL", "FORMAT"};
    return g >= 0 && g <= 6 ? nama[g] : "?";
}

// p lalu q.
FS_MATRIX kali(const FS_MATRIX& p, const FS_MATRIX& q) {
    return {p.a * q.a + p.b * q.c, p.a * q.b + p.b * q.d, p.c * q.a + p.d * q.c,
            p.c * q.b + p.d * q.d, p.e * q.a + p.f * q.c + q.e, p.e * q.b + p.f * q.d + q.f};
}

bool sama(const FS_MATRIX& a, const FS_MATRIX& b, double tol = 0.05) {
    return std::fabs(a.a - b.a) < tol && std::fabs(a.b - b.b) < tol && std::fabs(a.c - b.c) < tol && std::fabs(a.d - b.d) < tol &&
           std::fabs(a.e - b.e) < tol && std::fabs(a.f - b.f) < tol;
}

struct BerkasJpeg {
    FILE* f = nullptr;
    long ukuran = 0;
    FPDF_FILEACCESS akses{};
};

int bacaJpeg(void* param, unsigned long pos, unsigned char* buf, unsigned long n) {
    auto* j = static_cast<BerkasJpeg*>(param);
    return fseek(j->f, (long)pos, SEEK_SET) == 0 && fread(buf, 1, n, j->f) == n;
}

bool bukaJpeg(const char* nama, BerkasJpeg& j) {
    j.f = fopen(nama, "rb");
    if (j.f == nullptr) return false;
    fseek(j.f, 0, SEEK_END);
    j.ukuran = ftell(j.f);
    j.akses.m_FileLen = (unsigned long)j.ukuran;
    j.akses.m_GetBlock = bacaJpeg;
    j.akses.m_Param = &j;
    return j.ukuran > 0;
}

// PDF uji: judul, gambar gradasi (BGRA, sebagian transparan), keterangan teks DI ATAS gambar,
// foto JPEG, dan paragraf di bawahnya. Semua teks dibuat PDFium (tanpa Tc/Tw).
int buat(const char* keluar, const char* jpeg) {
    FPDF_DOCUMENT doc = FPDF_CreateNewDocument();
    FPDF_PAGE page = FPDFPage_New(doc, 0, 612, 792);
    FPDF_FONT font = FPDFText_LoadStandardFont(doc, "Helvetica");
    auto teks = [&](const char* s, float x, float y, float u) {
        FPDF_PAGEOBJECT o = FPDFPageObj_CreateTextObj(doc, font, u);
        std::vector<FPDF_WCHAR> w;
        for (const char* c = s; *c; ++c) w.push_back((FPDF_WCHAR)*c);
        w.push_back(0);
        FPDFText_SetText(o, w.data());
        FPDFPageObj_Transform(o, 1, 0, 0, 1, x, y);
        FPDFPage_InsertObject(page, o);
    };
    teks("Laporan uji gambar Lark PDF", 72, 720, 20);
    const int W = 300, H = 200;
    std::vector<unsigned char> bgra((size_t)W * H * 4);
    for (int y = 0; y < H; ++y)
        for (int x = 0; x < W; ++x) {
            unsigned char* q = &bgra[((size_t)y * W + x) * 4];
            q[0] = (unsigned char)(255 * x / W);
            q[1] = (unsigned char)(255 * y / H);
            q[2] = 200;
            q[3] = (x < 40 && y < 40) ? 0 : 255;  // pojok kiri-atas transparan
        }
    FPDF_BITMAP b = FPDFBitmap_CreateEx(W, H, FPDFBitmap_BGRA, bgra.data(), W * 4);
    FPDF_PAGEOBJECT g1 = FPDFPageObj_NewImageObj(doc);
    FPDFImageObj_SetBitmap(nullptr, 0, g1, b);
    FPDFBitmap_Destroy(b);
    FPDFImageObj_SetMatrix(g1, 240, 0, 0, 160, 72, 520);
    FPDFPage_InsertObject(page, g1);
    teks("Keterangan di atas gambar", 90, 560, 14);
    BerkasJpeg j;
    if (bukaJpeg(jpeg, j)) {
        FPDF_PAGEOBJECT g2 = FPDFPageObj_NewImageObj(doc);
        if (FPDFImageObj_LoadJpegFileInline(nullptr, 0, g2, &j.akses)) {
            unsigned int pw = 0, ph = 0;
            FPDFImageObj_GetImagePixelSize(g2, &pw, &ph);
            const double l = 200, t = ph > 0 ? 200.0 * ph / pw : 150;
            FPDFImageObj_SetMatrix(g2, l, 0, 0, t, 340, 480);
            FPDFPage_InsertObject(page, g2);
        } else {
            FPDFPageObj_Destroy(g2);
        }
        fclose(j.f);
    }
    teks("Paragraf di bawah gambar: isi halaman lain yang tak boleh berubah.", 72, 300, 11);
    FPDFPage_GenerateContent(page);
    FPDFFont_Close(font);
    FPDF_ClosePage(page);
    const bool ok = simpan(doc, keluar);
    FPDF_CloseDocument(doc);
    return ok ? 0 : 1;
}

int gagal = 0;

void laporkan(const char* langkah, bool ok, const char* rincian = "") {
    printf("  %-34s %s %s\n", langkah, ok ? "ok" : "GAGAL", rincian);
    if (!ok) ++gagal;
}

// Satu langkah: terapkan, periksa, urung (halaman = sebelum), ulang (halaman = sesudah). Hasil diterapkan tetap.
// Galat TAK_AMAN dilaporkan sebagai ditolak dengan aman (dokumen tak berubah), bukan gagal.
bool langkah(FPDF_DOCUMENT doc, int hal, const char* nama, int jenis, int indeks, const FS_MATRIX& lama, const FS_MATRIX& baru,
             const lark::IsiGambar* isi, int id, std::vector<std::unique_ptr<lark::Suntingan>>& simpanan, const std::string& ppm) {
    const Piksel sebelum = render(doc, hal);
    const std::vector<lark::InfoGambar> daftarSebelum = gambar(doc, hal);
    const size_t jumlahSebelum = daftarSebelum.size();
    // Penulisan ulang pertama aliran isi buatan app lain boleh menggeser raster huruf sedikit (dalam batas uji
    // mesin, seperti sunting teks); urung/ulang tak boleh menambah beda lebih dari itu.
    const long batas = 2 * std::max(6L, (long)sebelum.abu.size() / 40000);
    auto letakSama = [&](const std::vector<lark::InfoGambar>& a, const std::vector<lark::InfoGambar>& b) {
        if (a.size() != b.size()) return false;
        for (size_t i = 0; i < a.size(); ++i)
            if (a[i].indeks != b[i].indeks || !sama(a[i].m, b[i].m) || a[i].lebarPx != b[i].lebarPx || a[i].tinggiPx != b[i].tinggiPx) return false;
        return true;
    };
    lark::HasilSunting h = lark::ubahGambar(doc, hal, jenis, indeks, lama, baru, isi, id);
    char r[160];
    snprintf(r, sizeof(r), "%s dibangun=%d", namaGalat(h.galat), h.dibangun);
    if (h.galat == lark::SUNTING_TAK_AMAN) {
        const long n = beda(sebelum, render(doc, hal));
        laporkan(nama, n == 0, (std::string("ditolak aman (") + r + ")").c_str());
        return false;
    }
    if (h.galat != lark::SUNTING_OK || !h.catatan) {
        laporkan(nama, false, r);
        return false;
    }
    const Piksel sesudah = render(doc, hal, ppm);
    const long ubah = beda(sebelum, sesudah);
    const std::vector<lark::InfoGambar> daftarSesudah = gambar(doc, hal);
    const size_t jumlahSesudah = daftarSesudah.size();
    snprintf(r + strlen(r), sizeof(r) - strlen(r), " piksel berubah=%ld gambar %zu→%zu", ubah, jumlahSebelum, jumlahSesudah);
    // Ganti dengan gambar yang sama persis (foto uji = foto di halaman) memang tak mengubah tampilan.
    laporkan(nama, ubah > 0 || jenis == lark::GAMBAR_GANTI, r);
    lark::Suntingan& s = *h.catatan;
    const bool u = lark::urungkan(doc, s);
    const Piksel diurung = render(doc, hal, ppm.empty() ? "" : ppm.substr(0, ppm.size() - 4) + "_urung.ppm");
    const long nU = beda(sebelum, diurung);
    snprintf(r, sizeof(r), "beda dgn sebelum=%ld gambar=%zu%s", nU, gambar(doc, hal).size(), kotakBeda(sebelum, diurung).c_str());
    laporkan("    urung (letak + urutan sama)", u && nU <= batas && letakSama(gambar(doc, hal), daftarSebelum), r);
    const bool l = lark::ulangi(doc, s);
    const long nL = beda(sesudah, render(doc, hal));
    snprintf(r, sizeof(r), "beda dgn sesudah=%ld gambar=%zu", nL, gambar(doc, hal).size());
    laporkan("    ulang (letak + urutan sama)", l && nL <= batas && letakSama(gambar(doc, hal), daftarSesudah), r);
    simpanan.push_back(std::move(h.catatan));
    return true;
}

int periksa(const char* masuk, const char* jpeg, const std::string& awalan) {
    FPDF_DOCUMENT doc = FPDF_LoadDocument(masuk, nullptr);
    if (doc == nullptr) {
        fprintf(stderr, "gagal buka %s\n", masuk);
        return 1;
    }
    BerkasJpeg j;
    const bool adaJpeg = bukaJpeg(jpeg, j);
    lark::IsiGambar isiJpeg;
    isiJpeg.jpeg = adaJpeg ? &j.akses : nullptr;
    std::vector<std::unique_ptr<lark::Suntingan>> simpanan;
    int id = 1000;
    const int jumlah = FPDF_GetPageCount(doc);
    int diubah = 0;
    std::vector<std::pair<int, int>> harapanAkhir;  // (halaman, jumlah gambar setelah semua langkah)
    for (int hal = 0; hal < jumlah && hal < 12; ++hal) {
        std::vector<lark::InfoGambar> daftar = gambar(doc, hal);
        printf("halaman %d: %zu gambar\n", hal + 1, daftar.size());
        int k = 0;
        for (size_t urut = 0; urut < daftar.size() && k < 3; ++urut) {
            const lark::InfoGambar g = gambar(doc, hal)[urut];
            if (g.indeks < 0) {
                printf(" gambar %zu: di dalam form XObject (tak bisa diubah)\n", urut);
                continue;
            }
            ++k;
            printf(" gambar %zu: objek %d %ux%u px, matriks [%.1f %.1f %.1f %.1f %.1f %.1f]\n", urut, g.indeks, g.lebarPx, g.tinggiPx, g.m.a,
                   g.m.b, g.m.c, g.m.d, g.m.e, g.m.f);
            const std::string dasar = awalan + "_h" + std::to_string(hal + 1) + "_g" + std::to_string(urut);
            // Geser 20 pt ke kanan, 15 pt ke bawah, perkecil 80% dari pojok kiri-bawahnya.
            const FS_MATRIX geser{g.m.a * 0.8f, g.m.b * 0.8f, g.m.c * 0.8f, g.m.d * 0.8f, g.m.e + 20, g.m.f - 15};
            if (langkah(doc, hal, "geser + perkecil", lark::GAMBAR_UBAH, g.indeks, g.m, geser, nullptr, ++id, simpanan, dasar + "_geser.ppm")) {
                ++diubah;
                const lark::InfoGambar kini = gambar(doc, hal)[urut];
                laporkan("    letak tertulis", sama(kini.m, geser), "");
            }
            lark::InfoGambar g2 = gambar(doc, hal)[urut];
            // Putar 90° searah jarum jam di layar (halaman tegak: -90° di ruang halaman) mengitari pusatnya.
            const double cx = g2.m.e + (g2.m.a + g2.m.c) / 2, cy = g2.m.f + (g2.m.b + g2.m.d) / 2;
            const FS_MATRIX putar = kali(kali(g2.m, FS_MATRIX{1, 0, 0, 1, (float)-cx, (float)-cy}), FS_MATRIX{0, -1, 1, 0, (float)cx, (float)cy});
            if (langkah(doc, hal, "putar 90", lark::GAMBAR_UBAH, g2.indeks, g2.m, putar, nullptr, ++id, simpanan, dasar + "_putar.ppm")) ++diubah;
            if (adaJpeg) {
                lark::InfoGambar g3 = gambar(doc, hal)[urut];
                if (langkah(doc, hal, "ganti (JPEG)", lark::GAMBAR_GANTI, g3.indeks, g3.m, g3.m, &isiJpeg, ++id, simpanan, dasar + "_ganti.ppm")) {
                    ++diubah;
                    const lark::InfoGambar kini = gambar(doc, hal)[urut];
                    char r[64];
                    snprintf(r, sizeof(r), "%ux%u px, objek %d", kini.lebarPx, kini.tinggiPx, kini.indeks);
                    laporkan("    gambar baru di urutan lama", kini.indeks == g3.indeks, r);
                }
            }
        }
        // Hapus gambar pertama yang bisa diubah, lalu tambah satu gambar baru.
        daftar = gambar(doc, hal);
        const auto pertama = std::find_if(daftar.begin(), daftar.end(), [](const lark::InfoGambar& g) { return g.indeks >= 0; });
        int akhir = (int)daftar.size();
        if (pertama != daftar.end()) {
            if (langkah(doc, hal, "hapus", lark::GAMBAR_HAPUS, pertama->indeks, pertama->m, pertama->m, nullptr, ++id, simpanan,
                        awalan + "_h" + std::to_string(hal + 1) + "_hapus.ppm")) {
                ++diubah;
                --akhir;
            }
        }
        if (adaJpeg) {
            const FS_MATRIX letak{150, 0, 0, 100, 60, 60};
            if (langkah(doc, hal, "tambah (JPEG)", lark::GAMBAR_TAMBAH, -1, letak, letak, &isiJpeg, ++id, simpanan,
                        awalan + "_h" + std::to_string(hal + 1) + "_tambah.ppm")) {
                ++diubah;
                ++akhir;
            }
        }
        harapanAkhir.push_back({hal, akhir});
    }
    // Disimpan penuh lalu dibuka ulang: jumlah gambar = hasil semua langkah.
    const std::string akhir = awalan + "_hasil.pdf";
    const bool tersimpan = simpan(doc, akhir);
    simpanan.clear();
    FPDF_CloseDocument(doc);
    if (adaJpeg) fclose(j.f);
    laporkan("simpan penuh", tersimpan, akhir.c_str());
    FPDF_DOCUMENT ulang = FPDF_LoadDocument(akhir.c_str(), nullptr);
    laporkan("buka ulang hasil", ulang != nullptr, "");
    if (ulang != nullptr) {
        for (const auto& [hal, n] : harapanAkhir) {
            const size_t ada = gambar(ulang, hal).size();
            char r[64];
            snprintf(r, sizeof(r), "halaman %d: %zu gambar (harap %d)", hal + 1, ada, n);
            laporkan("jumlah gambar tersimpan", (int)ada == n, r);
        }
        FPDF_CloseDocument(ulang);
    }
    printf("%d langkah diterapkan, %d gagal\n", diubah, gagal);
    return gagal == 0 ? 0 : 5;
}

}  // namespace

int main(int argc, char** argv) {
    if (argc < 4) {  // tulis-ulang masuk.pdf halaman
        fprintf(stderr, "pakai: uji_gambar buat keluar.pdf foto.jpg | periksa masuk.pdf foto.jpg awalan\n");
        return 2;
    }
    FPDF_InitLibrary();
    const std::string mode = argv[1];
    int kode = 2;
    if (mode == "buat") kode = buat(argv[2], argv[3]);
    else if (mode == "periksa" && argc >= 5) kode = periksa(argv[2], argv[3], argv[4]);
    else if (mode == "tulis-ulang") {
        // Halaman [argv[3]] ditulis ulang PDFium tanpa perubahan, dua kali: beda tiap kali.
        FPDF_DOCUMENT doc = FPDF_LoadDocument(argv[2], nullptr);
        const int hal = atoi(argv[3]);
        const Piksel asal = render(doc, hal, argc > 4 ? std::string(argv[4]) + "_asal.ppm" : "");
        for (int k = 1; k <= 3 && doc != nullptr; ++k) {
            FPDF_PAGE p = FPDF_LoadPage(doc, hal);
            FPDF_PAGEOBJECT o = FPDFPage_GetObject(p, 0);
            FS_MATRIX m{};
            FPDFPageObj_GetMatrix(o, &m);
            FPDFPageObj_SetMatrix(o, &m);  // tandai berubah: aliran isinya ditulis ulang
            FPDFPage_GenerateContent(p);
            FPDF_ClosePage(p);
            const Piksel kini = render(doc, hal, argc > 4 ? std::string(argv[4]) + "_ulang" + std::to_string(k) + ".ppm" : "");
            printf("tulis ulang %d: beda dgn asal=%ld%s\n", k, beda(asal, kini), kotakBeda(asal, kini).c_str());
        }
        if (doc != nullptr) FPDF_CloseDocument(doc);
        kode = 0;
    }
    FPDF_DestroyLibrary();
    return kode;
}
