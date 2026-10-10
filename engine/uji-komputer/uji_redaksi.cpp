// Uji redaksi di komputer: PDFium (Windows, versi sama dengan Android) + qpdf.
// uji_redaksi masuk.pdf keluar_awalan [rata] halaman fx0 fy0 fx1 fy1 [halaman fx0 fy0 fx1 fy1 ...]
// Pecahan dari kiri-atas halaman, seperti di app.
#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <map>
#include <string>
#include <vector>

#include <qpdf/QPDF.hh>
#include <qpdf/QPDFWriter.hh>

#include "fpdf_edit.h"
#include "fpdf_save.h"
#include "fpdf_text.h"
#include "fpdfview.h"
#include "lark_rapikan.h"
#include "lark_redaksi.h"

using lark::KotakPdf;

constexpr int SKALA = 100000;

KotakPdf keHalaman(FPDF_PAGE page, float fx0, float fy0, float fx1, float fy1) {
    double x0, y0, x1, y1;
    FPDF_DeviceToPage(page, 0, 0, SKALA, SKALA, 0, (int)std::lround(fx0 * SKALA), (int)std::lround(fy0 * SKALA), &x0, &y0);
    FPDF_DeviceToPage(page, 0, 0, SKALA, SKALA, 0, (int)std::lround(fx1 * SKALA), (int)std::lround(fy1 * SKALA), &x1, &y1);
    return {(float)std::min(x0, x1), (float)std::min(y0, y1), (float)std::max(x0, x1), (float)std::max(y0, y1)};
}

struct Tulis : FPDF_FILEWRITE {
    FILE* f;
};
int tulisBlok(FPDF_FILEWRITE* s, const void* d, unsigned long n) {
    return fwrite(d, 1, n, static_cast<Tulis*>(s)->f) == n;
}

void render(FPDF_DOCUMENT doc, int hal, const std::string& nama) {
    FPDF_PAGE p = FPDF_LoadPage(doc, hal);
    const int w = (int)(FPDF_GetPageWidthF(p) * 1.5), h = (int)(FPDF_GetPageHeightF(p) * 1.5);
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

// Teks huruf (bukan spasi) yang pusatnya di luar area, untuk dibandingkan sebelum/sesudah.
struct Titik {
    unsigned int kode;
    double x, y;
};

std::u16string teksLuar(FPDF_PAGE page, const std::vector<KotakPdf>& area, int* dalam, std::vector<Titik>* titik = nullptr) {
    std::u16string s;
    FPDF_TEXTPAGE tp = FPDFText_LoadPage(page);
    const int n = FPDFText_CountChars(tp);
    *dalam = 0;
    for (int i = 0; i < n; ++i) {
        const unsigned int u = FPDFText_GetUnicode(tp, i);
        if (u <= 0x20 || u == 0xA0 || u == 0xFFFE || u == 0xFFFF) continue;
        FS_RECTF r{};
        FPDFText_GetLooseCharBox(tp, i, &r);
        const float cx = (r.left + r.right) / 2, cy = (r.top + r.bottom) / 2;
        bool kena = false;
        const float l = std::min(r.left, r.right), rr = std::max(r.left, r.right), b = std::min(r.top, r.bottom), t = std::max(r.top, r.bottom);
        float tutup = 0;
        for (auto& a : area) {
            kena |= cx >= a.kiri && cx <= a.kanan && cy >= a.bawah && cy <= a.atas;
            const float w = std::min(rr, a.kanan) - std::max(l, a.kiri), h = std::min(t, a.atas) - std::max(b, a.bawah);
            if (w > 0 && h > 0) tutup += w * h;
        }
        const float luas = (rr - l) * (t - b);
        kena |= luas > 0 && tutup >= luas * 0.4f;
        if (kena) {
            ++*dalam;
            continue;
        }
        s.push_back((char16_t)u);
        if (titik != nullptr) {
            double x = 0, y = 0;
            FPDFText_GetCharOrigin(tp, i, &x, &y);
            titik->push_back({u, x, y});
        }
    }
    FPDFText_ClosePage(tp);
    return s;
}

int main(int argc, char** argv) {
    if (argc < 8) {
        fprintf(stderr, "pakai: uji masuk.pdf awalan [rata] hal fx0 fy0 fx1 fy1 ...\n");
        return 2;
    }
    const std::string masuk = argv[1], awalan = argv[2];
    int a = 3;
    bool paksaRata = false;
    if (std::string(argv[a]) == "rata") {
        paksaRata = true;
        ++a;
    }
    std::map<int, std::vector<float>> pecahan;
    for (; a + 4 < argc; a += 5) {
        auto& v = pecahan[atoi(argv[a])];
        for (int k = 1; k <= 4; ++k) v.push_back((float)atof(argv[a + k]));
    }
    FPDF_InitLibrary();
    FPDF_DOCUMENT doc = FPDF_LoadDocument(masuk.c_str(), nullptr);
    if (!doc) {
        fprintf(stderr, "gagal buka %lu\n", FPDF_GetLastError());
        return 1;
    }
    std::map<int, std::vector<KotakPdf>> area;
    std::map<int, std::u16string> sebelum;
    std::map<int, std::vector<Titik>> posisi;
    std::map<int, bool> diratakan;
    int gagal = 0;
    for (auto& [hal, v] : pecahan) {
        render(doc, hal, awalan + "_h" + std::to_string(hal) + "_a.ppm");
        FPDF_PAGE p = FPDF_LoadPage(doc, hal);
        for (size_t i = 0; i + 3 < v.size(); i += 4) area[hal].push_back(keHalaman(p, v[i], v[i + 1], v[i + 2], v[i + 3]));
        int dalam = 0;
        sebelum[hal] = teksLuar(p, area[hal], &dalam, &posisi[hal]);
        const lark::HasilRedaksi h = paksaRata ? lark::ratakanHalaman(doc, p, area[hal]) : lark::redaksiHalaman(doc, hal, p, area[hal]);
        printf("hal %d: ok=%d rata=%d huruf=%d (di area sebelum %d) dibangun=%d gambar=%d vektor=%d anotasi=%d\n", hal, h.ok, h.rata,
               h.huruf, dalam, h.dibangun, h.gambar, h.vektor, h.anotasi);
        if (!h.ok) ++gagal;
        diratakan[hal] = h.rata;
        FPDF_ClosePage(p);
    }
    const std::string sementara = awalan + "_pdfium.pdf", hasil = awalan + ".pdf";
    Tulis t{};
    t.version = 1;
    t.WriteBlock = tulisBlok;
    t.f = fopen(sementara.c_str(), "wb");
    const bool simpan = FPDF_SaveAsCopy(doc, &t, FPDF_REMOVE_SECURITY);
    fclose(t.f);
    FPDF_CloseDocument(doc);
    if (!simpan) {
        fprintf(stderr, "simpan PDFium gagal\n");
        return 1;
    }
    {
        QPDF q;
        q.processFile(sementara.c_str());
        lark::rapikanRedaksi(q);
        QPDFWriter w(q, hasil.c_str());
        w.setObjectStreamMode(qpdf_o_generate);
        w.setCompressStreams(true);
        w.setPreserveEncryption(false);
        w.write();
    }
    // Periksa hasil yang dibuka ulang dari berkas.
    FPDF_DOCUMENT d2 = FPDF_LoadDocument(hasil.c_str(), nullptr);
    if (!d2) {
        fprintf(stderr, "hasil tak terbuka\n");
        return 1;
    }
    for (auto& [hal, k] : area) {
        FPDF_PAGE p = FPDF_LoadPage(d2, hal);
        const int sisa = lark::sisaHuruf(p, k);
        int dalam = 0;
        std::vector<Titik> kini;
        const std::u16string sesudah = teksLuar(p, k, &dalam, &kini);
        // Huruf di luar area harus tetap di tempatnya (halaman yang diratakan: lapisan teks tak terlihat, dilewati).
        int bergeser = 0;
        for (const Titik& t : posisi[hal]) {
            auto it = std::find_if(kini.begin(), kini.end(), [&](const Titik& q) {
                return q.kode == t.kode && std::fabs(q.x - t.x) <= 0.2 && std::fabs(q.y - t.y) <= 0.2;
            });
            if (it != kini.end()) kini.erase(it);
            else ++bergeser;
        }
        if (!diratakan[hal]) {
            printf("hal %d: huruf luar bergeser=%d\n", hal, bergeser);
            if (bergeser > 0) ++gagal;
        }
        const bool sama = sesudah == sebelum[hal];
        size_t beda = 0;
        while (beda < std::min(sesudah.size(), sebelum[hal].size()) && sesudah[beda] == sebelum[hal][beda]) ++beda;
        printf("hal %d: sisa di area=%d, teks luar sama=%s (%zu vs %zu, beda mulai %zu)\n", hal, sisa, sama ? "ya" : "TIDAK",
               sebelum[hal].size(), sesudah.size(), beda);
        if (!sama) {
            auto cuplik = [&](const std::u16string& u) {
                std::string o;
                for (size_t k = beda > 20 ? beda - 20 : 0; k < std::min(u.size(), beda + 40); ++k) o += u[k] < 128 ? (char)u[k] : '?';
                return o;
            };
            printf("   sebelum: %s\n   sesudah: %s\n", cuplik(sebelum[hal]).c_str(), cuplik(sesudah).c_str());
        }
        if (sisa != 0) ++gagal;
        FPDF_ClosePage(p);
        render(d2, hal, awalan + "_h" + std::to_string(hal) + "_b.ppm");
    }
    FPDF_CloseDocument(d2);
    FPDF_DestroyLibrary();
    return gagal == 0 ? 0 : 1;
}
