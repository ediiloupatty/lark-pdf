// Uji isi Bandingkan di komputer: PDFium (Windows, versi sama dengan app).
// uji_banding masuk.pdf keluar.txt [batasHuruf]
// Menulis catatan isiBanding semua halaman (UTF-8, "P|halaman|lebarPt|tinggiPt" di depan tiap
// halaman). Catatan M dijalankan seperti di app: panggil lagi sampai habis (batas kecil = uji M).
#include <cstdio>
#include <cstdlib>
#include <string>
#include <vector>

#include "fpdfview.h"
#include "lark_banding.h"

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
    if (argc < 3) { fprintf(stderr, "uji_banding masuk.pdf keluar.txt [batasHuruf]\n"); return 2; }
    const size_t batas = argc > 3 ? (size_t)atol(argv[3]) : 300000;
    FPDF_InitLibrary();
    FPDF_DOCUMENT doc = FPDF_LoadDocument(argv[1], nullptr);
    if (!doc) { fprintf(stderr, "gagal buka %lu\n", FPDF_GetLastError()); return 1; }
    FILE* f = fopen(argv[2], "wb");
    const int n = FPDF_GetPageCount(doc);
    int panggilan = 0;
    for (int h = 0; h < n; ++h) {
        FPDF_PAGE p = FPDF_LoadPage(doc, h);
        fprintf(f, "P|%d|%.3f|%.3f\n", h, FPDF_GetPageWidthF(p), FPDF_GetPageHeightF(p));
        int mulai = 0;
        while (true) {
            ++panggilan;
            int berikut = -1;
            for (const auto& c : lark::isiBanding(doc, p, mulai, batas)) {
                const std::string s = utf8(c);
                if (s.rfind("M|", 0) == 0) { berikut = atoi(s.c_str() + 2); continue; }
                // F diulang tiap panggilan: tulis sekali saja.
                if (mulai > 0 && s.rfind("F|", 0) == 0) continue;
                fprintf(f, "%s\n", s.c_str());
            }
            if (berikut <= mulai) break;
            mulai = berikut;
        }
        FPDF_ClosePage(p);
    }
    fclose(f);
    fprintf(stderr, "%d halaman, %d panggilan\n", n, panggilan);
    FPDF_CloseDocument(doc);
    FPDF_DestroyLibrary();
    return 0;
}
