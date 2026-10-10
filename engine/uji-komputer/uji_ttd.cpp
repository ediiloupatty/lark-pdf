// Uji penyiapan tanda tangan di komputer (qpdf Windows, versi sama dengan app).
// uji_ttd masuk.pdf keluar.pdf halaman fx0 fy0 fx1 fy1 [tampilan.bin lebar tinggi]
// Menulis keluar.pdf (isi /Contents masih nol) dan mencetak "awalIsi akhirIsi".
#include <cstdio>
#include <cstdlib>
#include <fstream>
#include <iterator>
#include <string>

#include <qpdf/QPDF.hh>

#include "lark_tandatangan.h"

int main(int argc, char** argv) {
    if (argc < 8) {
        std::fprintf(stderr, "pakai: uji_ttd masuk.pdf keluar.pdf halaman fx0 fy0 fx1 fy1\n");
        return 2;
    }
    std::ifstream f(argv[1], std::ios::binary);
    const std::string isi((std::istreambuf_iterator<char>(f)), std::istreambuf_iterator<char>());
    QPDF pdf;
    pdf.setSuppressWarnings(true);
    pdf.processMemoryFile("masuk", isi.data(), isi.size());
    lark::PermintaanTtd p;
    p.halaman = std::atoi(argv[3]);
    p.fx0 = std::atof(argv[4]);
    p.fy0 = std::atof(argv[5]);
    p.fx1 = std::atof(argv[6]);
    p.fy1 = std::atof(argv[7]);
    p.lebar = 200;
    p.tinggi = 60;
    p.nama = "Edi Uji Ñ";
    p.waktu = "D:20261010150000+08'00'";
    p.tampilan = "q 0.92 0.95 1 rg 0 0 200 60 re f 0 0 0 RG 1 w 0.5 0.5 199 59 re S BT /F1 11 Tf 0 0 0 rg 8 36 Td (Ditandatangani Lark) Tj ET Q";
    if (argc >= 11) {
        std::ifstream t(argv[8], std::ios::binary);
        p.tampilan.assign((std::istreambuf_iterator<char>(t)), std::istreambuf_iterator<char>());
        p.lebar = std::atof(argv[9]);
        p.tinggi = std::atof(argv[10]);
    }
    const lark::SiapTtd s = lark::siapkanTtd(
        pdf, [&](long long pos, size_t n) { return pos < 0 || pos >= (long long)isi.size() ? std::string() : isi.substr((size_t)pos, n); },
        (long long)isi.size(), p);
    if (s.galat != 0) {
        std::fprintf(stderr, "galat %d\n", s.galat);
        return 1;
    }
    std::ofstream o(argv[2], std::ios::binary);
    o << isi << s.tambahan;
    o.close();
    std::printf("%lld %lld\n", s.awalIsi, s.akhirIsi);
    return 0;
}
