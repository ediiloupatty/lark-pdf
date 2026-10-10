// Uji struktur PDF → Word di komputer: PDFium (Windows, versi sama dengan Android).
// uji_word masuk.pdf keluar.txt [awalanGambar]
// Menulis catatan strukturHalaman semua halaman (UTF-8, "P|halaman|lebarPt|tinggiPt" di depan tiap halaman).
// Dengan awalanGambar: tiap gambar ditulis <awalan>_<hal>_<i>.ppm (RGB, alfa dicampur putih).
#include <cstdio>
#include <string>
#include <vector>

#include "fpdf_edit.h"
#include "fpdfview.h"
#include "lark_word.h"

std::string utf8(const std::u16string& s) {
    std::string h;
    for (size_t i = 0; i < s.size(); ++i) {
        unsigned int u = s[i];
        if (u >= 0xD800 && u < 0xDC00 && i + 1 < s.size()) u = 0x10000 + ((u - 0xD800) << 10) + (s[++i] - 0xDC00);
        if (u < 0x80) h += (char)u;
        else if (u < 0x800) { h += (char)(0xC0 | (u >> 6)); h += (char)(0x80 | (u & 0x3F)); }
        else if (u < 0x10000) { h += (char)(0xE0 | (u >> 12)); h += (char)(0x80 | ((u >> 6) & 0x3F)); h += (char)(0x80 | (u & 0x3F)); }
        else { h += (char)(0xF0 | (u >> 18)); h += (char)(0x80 | ((u >> 12) & 0x3F)); h += (char)(0x80 | ((u >> 6) & 0x3F)); h += (char)(0x80 | (u & 0x3F)); }
    }
    return h;
}

int main(int argc, char** argv) {
    if (argc < 3) { fprintf(stderr, "uji_word masuk.pdf keluar.txt [awalanGambar]\n"); return 2; }
    FPDF_InitLibrary();
    FPDF_DOCUMENT doc = FPDF_LoadDocument(argv[1], nullptr);
    if (!doc) { fprintf(stderr, "gagal buka %lu\n", FPDF_GetLastError()); return 1; }
    FILE* f = fopen(argv[2], "wb");
    const int n = FPDF_GetPageCount(doc);
    for (int h = 0; h < n; ++h) {
        FPDF_PAGE p = FPDF_LoadPage(doc, h);
        fprintf(f, "P|%d|%.3f|%.3f\n", h, FPDF_GetPageWidthF(p), FPDF_GetPageHeightF(p));
        for (const auto& c : lark::strukturHalaman(doc, p)) {
            const std::string s = utf8(c);
            fprintf(f, "%s\n", s.c_str());
            if (argc > 3 && s.rfind("G|", 0) == 0) {
                int i = 0, w = 0, t = 0;
                double a, b, cc, d;
                sscanf(s.c_str(), "G|%d|%lf|%lf|%lf|%lf|%d|%d", &i, &a, &b, &cc, &d, &w, &t);
                std::vector<unsigned char> buf((size_t)w * t * 4);
                if (!lark::gambarObjek(doc, p, i, w, t, buf.data())) { fprintf(stderr, "gambar %d/%d gagal\n", h, i); continue; }
                const std::string nama = std::string(argv[3]) + "_" + std::to_string(h) + "_" + std::to_string(i) + ".ppm";
                FILE* g = fopen(nama.c_str(), "wb");
                fprintf(g, "P6\n%d %d\n255\n", w, t);
                for (size_t k = 0; k < (size_t)w * t; ++k) {
                    const unsigned a8 = buf[k * 4 + 3];
                    for (int j = 0; j < 3; ++j) { unsigned char v = (unsigned char)(buf[k * 4 + j] + (255 - a8)); fputc(v, g); }
                }
                fclose(g);
            }
        }
        FPDF_ClosePage(p);
    }
    fclose(f);
    FPDF_CloseDocument(doc);
    FPDF_DestroyLibrary();
    return 0;
}
