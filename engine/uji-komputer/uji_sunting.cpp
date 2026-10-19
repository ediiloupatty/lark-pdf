// Uji sunting teks di komputer: PDFium (Windows, versi sama dengan Android).
// uji_sunting masuk.pdf keluar_awalan halaman fx fy "teks baru" [tambah|urung]
// fx, fy = pecahan dari kiri-atas halaman, seperti di app. Keluaran:
//   <awalan>.pdf            hasil suntingan (simpan penuh)
//   <awalan>_a.ppm/_b.ppm   gambar halaman sebelum/sesudah
//   <awalan>_u.pdf          (urung) setelah suntingan diurungkan
#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <string>
#include <vector>

#include "fpdf_edit.h"
#include "fpdf_save.h"
#include "fpdf_text.h"
#include "fpdfview.h"
#include "lark_sunting.h"

constexpr int SKALA = 100000;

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
    const bool ok = FPDF_SaveAsCopy(doc, &t, FPDF_NO_INCREMENTAL);
    fclose(t.f);
    return ok;
}

void render(FPDF_DOCUMENT doc, int hal, const std::string& nama) {
    FPDF_PAGE p = FPDF_LoadPage(doc, hal);
    const int w = (int)(FPDF_GetPageWidthF(p) * 2), h = (int)(FPDF_GetPageHeightF(p) * 2);
    FPDF_BITMAP b = FPDFBitmap_Create(w, h, 0);
    FPDFBitmap_FillRect(b, 0, 0, w, h, 0xFFFFFFFF);
    FPDF_RenderPageBitmap(b, p, 0, 0, w, h, 0, FPDF_ANNOT);
    FILE* f = fopen(nama.c_str(), "wb");
    fprintf(f, "P6\n%d %d\n255\n", w, h);
    auto* px = (unsigned char*)FPDFBitmap_GetBuffer(b);
    const int st = FPDFBitmap_GetStride(b);
    for (int y = 0; y < h; ++y)
        for (int x = 0; x < w; ++x) {
            unsigned char* q = px + y * st + x * 4;
            unsigned char rgb[3] = {q[2], q[1], q[0]};
            fwrite(rgb, 1, 3, f);
        }
    fclose(f);
    FPDFBitmap_Destroy(b);
    FPDF_ClosePage(p);
}

std::string utf8(const std::vector<FPDF_WCHAR>& s) {
    std::string o;
    for (size_t i = 0; i < s.size(); ++i) {
        unsigned c = s[i];
        if (c >= 0xD800 && c <= 0xDBFF && i + 1 < s.size()) c = 0x10000 + ((c - 0xD800) << 10) + (s[++i] - 0xDC00);
        if (c < 0x80) o += (char)c;
        else if (c < 0x800) o += (char)(0xC0 | (c >> 6)), o += (char)(0x80 | (c & 0x3F));
        else if (c < 0x10000) o += (char)(0xE0 | (c >> 12)), o += (char)(0x80 | ((c >> 6) & 0x3F)), o += (char)(0x80 | (c & 0x3F));
        else o += (char)(0xF0 | (c >> 18)), o += (char)(0x80 | ((c >> 12) & 0x3F)), o += (char)(0x80 | ((c >> 6) & 0x3F)), o += (char)(0x80 | (c & 0x3F));
    }
    return o;
}

std::vector<FPDF_WCHAR> dariUtf8(const std::string& s) {
    std::vector<FPDF_WCHAR> o;
    for (size_t i = 0; i < s.size();) {
        unsigned c = (unsigned char)s[i];
        int n = c < 0x80 ? 1 : c < 0xE0 ? 2 : c < 0xF0 ? 3 : 4;
        unsigned v = n == 1 ? c : n == 2 ? c & 0x1F : n == 3 ? c & 0x0F : c & 0x07;
        for (int k = 1; k < n && i + k < s.size(); ++k) v = (v << 6) | ((unsigned char)s[i + k] & 0x3F);
        i += n;
        if (v >= 0x10000) {
            v -= 0x10000;
            o.push_back((FPDF_WCHAR)(0xD800 + (v >> 10)));
            o.push_back((FPDF_WCHAR)(0xDC00 + (v & 0x3FF)));
        } else {
            o.push_back((FPDF_WCHAR)v);
        }
    }
    return o;
}

std::string teksHalaman(FPDF_DOCUMENT doc, int hal) {
    FPDF_PAGE p = FPDF_LoadPage(doc, hal);
    FPDF_TEXTPAGE t = FPDFText_LoadPage(p);
    const int n = FPDFText_CountChars(t);
    std::vector<FPDF_WCHAR> buf(n + 1, 0);
    FPDFText_GetText(t, 0, n, buf.data());
    FPDFText_ClosePage(t);
    FPDF_ClosePage(p);
    buf.resize(n);
    return utf8(buf);
}

FS_POINTF keHalaman(FPDF_PAGE page, double fx, double fy) {
    double x = 0, y = 0;
    FPDF_DeviceToPage(page, 0, 0, SKALA, SKALA, 0, (int)std::lround(fx * SKALA), (int)std::lround(fy * SKALA), &x, &y);
    return {(float)x, (float)y};
}

const char* namaGalat(int g) {
    static const char* nama[] = {"OK", "TAK_ADA", "TAK_BISA", "HURUF", "TAK_AMAN", "GAGAL"};
    return g >= 0 && g <= 5 ? nama[g] : "?";
}

int main(int argc, char** argv) {
    if (argc < 7) {
        fprintf(stderr, "pakai: uji_sunting masuk.pdf keluar halaman fx fy \"teks\" [tambah|urung]\n");
        return 2;
    }
    const std::string awalan = argv[2];
    const int hal = atoi(argv[3]);
    const double fx = atof(argv[4]), fy = atof(argv[5]);
    const std::vector<FPDF_WCHAR> baru = dariUtf8(argv[6]);
    const std::string mode = argc > 7 ? argv[7] : "";
    FPDF_InitLibrary();
    FPDF_DOCUMENT doc = FPDF_LoadDocument(argv[1], nullptr);
    if (doc == nullptr) {
        fprintf(stderr, "gagal buka\n");
        return 1;
    }
    const std::string teksAwal = teksHalaman(doc, hal);
    render(doc, hal, awalan + "_a.ppm");
    lark::HasilSunting h;
    FS_POINTF t{0, 0};
    if (mode == "tambah") {
        FPDF_PAGE page = FPDF_LoadPage(doc, hal);
        const FS_POINTF o = keHalaman(page, fx, fy), kanan = keHalaman(page, fx + 0.01, fy), atas = keHalaman(page, fx, fy - 0.01);
        FPDF_ClosePage(page);
        const float vx = kanan.x - o.x, vy = kanan.y - o.y, ux = atas.x - o.x, uy = atas.y - o.y;
        const float pv = std::hypot(vx, vy), pu = std::hypot(ux, uy);
        const FS_MATRIX m{vx / pv, vy / pv, ux / pu, uy / pu, o.x, o.y};
        h = lark::tambahTeks(doc, hal, m, 0, baru, 777);
    } else {
        FPDF_PAGE page = FPDF_LoadPage(doc, hal);
        t = keHalaman(page, fx, fy);
        const lark::Potongan p = lark::potonganDi(page, t.x, t.y);
        FPDF_ClosePage(page);
        printf("potongan: %s huruf=%zu ukuran=%.1f kotak=[%.1f %.1f %.1f %.1f] \"%s\"\n", namaGalat(p.galat), p.huruf.size(),
               p.ukuran, p.kotak.kiri, p.kotak.bawah, p.kotak.kanan, p.kotak.atas, utf8(p.teks).c_str());
        if (p.galat != lark::SUNTING_OK) return 3;
        // "A||B": sunting jadi A, lalu potongan yang sama (kini A) jadi B; urung = B lalu A.
        const std::string semua = argv[6];
        const size_t pisah = semua.find("||");
        if (pisah != std::string::npos) {
            lark::HasilSunting h1 = lark::sunting(doc, hal, p.huruf, p.teks, dariUtf8(semua.substr(0, pisah)), 776);
            printf("hasil 1: %s fontAsli=%d dibangun=%d\n", namaGalat(h1.galat), h1.fontAsli, h1.dibangun);
            if (h1.galat != lark::SUNTING_OK || !h1.catatan) return 4;
            FPDF_PAGE pg = FPDF_LoadPage(doc, hal);
            const lark::Potongan p2 = lark::potonganDi(pg, t.x, t.y);
            FPDF_ClosePage(pg);
            printf("potongan 2: %s \"%s\"\n", namaGalat(p2.galat), utf8(p2.teks).c_str());
            h = lark::sunting(doc, hal, p2.huruf, p2.teks, dariUtf8(semua.substr(pisah + 2)), 777);
            if (h.galat == lark::SUNTING_OK && mode == "urung") {
                printf("hasil 2: %s\n", namaGalat(h.galat));
                render(doc, hal, awalan + "_b.ppm");
                printf("--- teks sesudah ---\n%s\n", teksHalaman(doc, hal).c_str());
                const bool ok2 = lark::urungkan(doc, *h.catatan) && lark::urungkan(doc, *h1.catatan);
                const std::string teksUrung = teksHalaman(doc, hal);
                render(doc, hal, awalan + "_u.ppm");
                std::string a = teksAwal, b = teksUrung;
                a.erase(std::remove_if(a.begin(), a.end(), [](char c) { return isspace((unsigned char)c); }), a.end());
                b.erase(std::remove_if(b.begin(), b.end(), [](char c) { return isspace((unsigned char)c); }), b.end());
                std::sort(a.begin(), a.end());
                std::sort(b.begin(), b.end());
                printf("urung dua: %s, teks %s\n", ok2 ? "ok" : "GAGAL", a == b ? "sama dengan asli" : "BEDA");
                // Ulang berurutan (A lalu B) = teks sesudah B.
                const bool ulang2 = lark::ulangi(doc, *h1.catatan) && lark::ulangi(doc, *h.catatan);
                std::string c = teksHalaman(doc, hal);
                render(doc, hal, awalan + "_ulang.ppm");
                printf("ulang dua: %s\n--- teks setelah ulang ---\n%s\n", ulang2 ? "ok" : "GAGAL", c.c_str());
                h.catatan.reset();
                h1.catatan.reset();
                FPDF_CloseDocument(doc);
                return ok2 && a == b && ulang2 ? 0 : 5;
            }
        } else {
            h = lark::sunting(doc, hal, p.huruf, p.teks, baru, 777);
        }
    }
    printf("hasil: %s fontAsli=%d dibangun=%d huruf=U+%04X\n", namaGalat(h.galat), h.fontAsli, h.dibangun, h.huruf);
    if (h.galat != lark::SUNTING_OK) return 4;
    render(doc, hal, awalan + "_b.ppm");
    const std::string teksAkhir = teksHalaman(doc, hal);
    printf("--- teks sesudah ---\n%s\n", teksAkhir.c_str());
    simpan(doc, awalan + ".pdf");
    int kode = 0;
    if (mode == "urung") {
        const bool ok = lark::urungkan(doc, *h.catatan);
        const std::string teksUrung = teksHalaman(doc, hal);
        render(doc, hal, awalan + "_u.ppm");
        simpan(doc, awalan + "_u.pdf");
        // Huruf halaman setelah diurungkan = huruf aslinya (abaikan spasi dan urutan).
        auto padat = [](const std::string& s) {
            std::string o;
            for (char c : s)
                if (!isspace((unsigned char)c)) o += c;
            std::sort(o.begin(), o.end());
            return o;
        };
        const bool sama = padat(teksUrung) == padat(teksAwal);
        printf("urung: %s, teks %s\n", ok ? "ok" : "GAGAL", sama ? "sama dengan asli" : "BEDA");
        if (!sama) printf("--- teks setelah urung ---\n%s\n", teksUrung.c_str());
        if (!ok || !sama) kode = 5;
        // Ulang = teks sesudah disunting; urung lagi = asli lagi.
        const bool ulang = lark::ulangi(doc, *h.catatan);
        const bool samaUlang = padat(teksHalaman(doc, hal)) == padat(teksAkhir);
        render(doc, hal, awalan + "_ulang.ppm");
        const bool urung2 = lark::urungkan(doc, *h.catatan);
        const bool samaUrung2 = padat(teksHalaman(doc, hal)) == padat(teksAwal);
        printf("ulang: %s, teks %s; urung lagi: %s, teks %s\n", ulang ? "ok" : "GAGAL", samaUlang ? "sama dengan sesudah" : "BEDA",
               urung2 ? "ok" : "GAGAL", samaUrung2 ? "sama dengan asli" : "BEDA");
        if (kode == 0 && (!ulang || !samaUlang || !urung2 || !samaUrung2)) kode = 6;
    }
    h.catatan.reset();
    FPDF_CloseDocument(doc);
    FPDF_DestroyLibrary();
    return kode;
}
