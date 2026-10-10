// Sisipkan dua catatan (Text annot) di halaman 1: satu di dalam area uji, satu di luar.
#include <cstdio>
#include <string>
#include "fpdf_annot.h"
#include "fpdf_save.h"
#include "fpdfview.h"
struct Tulis : FPDF_FILEWRITE { FILE* f; };
int blok(FPDF_FILEWRITE* s, const void* d, unsigned long n) { return fwrite(d, 1, n, static_cast<Tulis*>(s)->f) == n; }
void tambah(FPDF_PAGE p, float x, float y, const char* teks) {
    FPDF_ANNOTATION a = FPDFPage_CreateAnnot(p, FPDF_ANNOT_TEXT);
    FS_RECTF r{x, y + 20, x + 20, y};
    FPDFAnnot_SetRect(a, &r);
    std::u16string u(teks, teks + std::char_traits<char>::length(teks));
    FPDFAnnot_SetStringValue(a, "Contents", reinterpret_cast<FPDF_WIDESTRING>(u.c_str()));
    FPDFPage_CloseAnnot(a);
}
int main(int, char** argv) {
    FPDF_InitLibrary();
    FPDF_DOCUMENT d = FPDF_LoadDocument(argv[1], nullptr);
    FPDF_PAGE p = FPDF_LoadPage(d, 1);
    const float w = FPDF_GetPageWidthF(p), h = FPDF_GetPageHeightF(p);
    tambah(p, w * 0.5f, h * 0.55f, "RAHASIA123");  // di dalam area 0.12-0.88 x 0.30-0.52 (dari atas)
    tambah(p, w * 0.5f, h * 0.10f, "AMAN456");      // jauh di bawah
    FPDF_ClosePage(p);
    Tulis t{}; t.version = 1; t.WriteBlock = blok; t.f = fopen(argv[2], "wb");
    FPDF_SaveAsCopy(d, &t, FPDF_NO_INCREMENTAL); fclose(t.f);
    FPDF_CloseDocument(d); FPDF_DestroyLibrary();
}
