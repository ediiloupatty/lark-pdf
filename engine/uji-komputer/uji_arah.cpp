// Uji arah baca (/ViewerPreferences /Direction) di komputer: PDFium (Windows, versi sama dengan Android).
// uji_arah            PDF kecil dengan berbagai bentuk /ViewerPreferences dibuat di memori lalu diperiksa.
// uji_arah a.pdf ...  cetak arah tiap berkas.
#include <cstdio>
#include <string>
#include <vector>

#include "fpdfview.h"
#include "lark_arah.h"

namespace {

// PDF satu halaman; [vp] = isi tambahan katalog, [lain] = objek 4 bila ada. Offset xref dihitung benar.
std::string buatPdf(const std::string& vp, const std::string& lain = "") {
    std::vector<std::string> obj = {
        "<< /Type /Catalog /Pages 2 0 R " + vp + " >>",
        "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
        "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 200 200] >>",
    };
    if (!lain.empty()) obj.push_back(lain);
    std::string s = "%PDF-1.7\n";
    std::vector<size_t> posisi;
    for (size_t i = 0; i < obj.size(); ++i) {
        posisi.push_back(s.size());
        s += std::to_string(i + 1) + " 0 obj\n" + obj[i] + "\nendobj\n";
    }
    const size_t xref = s.size();
    s += "xref\n0 " + std::to_string(obj.size() + 1) + "\n0000000000 65535 f \n";
    for (size_t p : posisi) {
        char baris[24];
        std::snprintf(baris, sizeof(baris), "%010zu 00000 n \n", p);
        s += baris;
    }
    s += "trailer\n<< /Size " + std::to_string(obj.size() + 1) + " /Root 1 0 R >>\nstartxref\n" + std::to_string(xref) + "\n%%EOF\n";
    return s;
}

struct Kasus {
    const char* nama;
    std::string vp;
    std::string lain;
    bool harap;
};

}  // namespace

int main(int argc, char** argv) {
    FPDF_InitLibrary();
    int gagal = 0;
    if (argc > 1) {
        for (int i = 1; i < argc; ++i) {
            FPDF_DOCUMENT d = FPDF_LoadDocument(argv[i], nullptr);
            if (d == nullptr) {
                std::printf("%s: tak bisa dibuka (%lu)\n", argv[i], FPDF_GetLastError());
                ++gagal;
                continue;
            }
            std::printf("%s: %s\n", argv[i], kananKeKiri(d) ? "kanan ke kiri" : "kiri ke kanan");
            FPDF_CloseDocument(d);
        }
    } else {
        const std::vector<Kasus> kasus = {
            {"tanpa ViewerPreferences", "", "", false},
            {"/Direction /R2L", "/ViewerPreferences << /Direction /R2L >>", "", true},
            {"/Direction /L2R", "/ViewerPreferences << /Direction /L2R >>", "", false},
            {"kunci lain di sekitarnya", "/ViewerPreferences << /HideToolbar true /Direction /R2L /PrintScaling /None >>", "", true},
            {"ViewerPreferences tak langsung", "/ViewerPreferences 4 0 R", "<< /Direction /R2L >>", true},
            // Batasan PDFium (GenericName tak mengikuti rujukan): nama tak langsung dibaca kiri ke kanan.
            // Sah menurut spesifikasi tapi praktis tak pernah dibuat; pengguna bisa menyalakan sendiri di menu.
            {"Direction tak langsung (batasan)", "/ViewerPreferences << /Direction 4 0 R >>", "/R2L", false},
            {"string, bukan nama", "/ViewerPreferences << /Direction (R2L) >>", "", false},
            {"huruf kecil", "/ViewerPreferences << /Direction /r2l >>", "", false},
            {"nama lebih panjang", "/ViewerPreferences << /Direction /R2LX >>", "", false},
            {"nama sangat panjang", "/ViewerPreferences << /Direction /R2LRightToLeftSekali >>", "", false},
            {"ViewerPreferences bukan kamus", "/ViewerPreferences /R2L", "", false},
        };
        for (const Kasus& k : kasus) {
            const std::string pdf = buatPdf(k.vp, k.lain);
            FPDF_DOCUMENT d = FPDF_LoadMemDocument(pdf.data(), static_cast<int>(pdf.size()), nullptr);
            if (d == nullptr) {
                std::printf("GAGAL %-32s tak bisa dibuka (%lu)\n", k.nama, FPDF_GetLastError());
                ++gagal;
                continue;
            }
            const bool hasil = kananKeKiri(d);
            FPDF_CloseDocument(d);
            if (hasil != k.harap) ++gagal;
            std::printf("%s %-32s %s\n", hasil == k.harap ? "ok   " : "GAGAL", k.nama, hasil ? "kanan ke kiri" : "kiri ke kanan");
        }
    }
    FPDF_DestroyLibrary();
    std::printf("%d gagal\n", gagal);
    return gagal == 0 ? 0 : 1;
}
