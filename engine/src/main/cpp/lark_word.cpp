// Struktur halaman untuk PDF → Word (lihat lark_word.h). Hanya membaca: tak ada yang diubah
// di dokumen kecuali matriks gambar yang dipinjam sebentar di gambarObjek lalu dikembalikan.
#include "lark_word.h"

#include <algorithm>
#include <cctype>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <functional>
#include <map>

#include "fpdf_edit.h"
#include "fpdf_text.h"

namespace lark {
namespace {

constexpr int MAKS_GARIS = 4000;   // catatan garis + arsir per halaman (peta, gambar vektor rumit)
constexpr int MAKS_GAMBAR = 300;
constexpr int MAKS_VEKTOR = 3000;  // catatan gambar vektor (rumus, grafik) per halaman
constexpr int SISI_GAMBAR_MAKS = 2000;
constexpr double DPI_GAMBAR_MAKS = 300;
constexpr int KEDALAMAN_MAKS = 8;

// Halaman (poin PDF) → tampilan (poin, kiri-atas, rotasi diterapkan). Dihitung sekali sebagai
// matriks dari FPDF_PageToDevice yang hanya memberi bilangan bulat.
struct Peta {
    double lebar = 0, tinggi = 0;
    double a = 1, b = 0, c = 0, d = 1, e = 0, f = 0;  // x' = a*x + c*y + e, y' = b*x + d*y + f

    explicit Peta(FPDF_PAGE page) {
        lebar = FPDF_GetPageWidthF(page);
        tinggi = FPDF_GetPageHeightF(page);
        constexpr int S = 1000000;
        constexpr double JAUH = 10000;
        int x0 = 0, y0 = 0, x1 = 0, y1 = 0, x2 = 0, y2 = 0;
        FPDF_PageToDevice(page, 0, 0, S, S, 0, 0, 0, &x0, &y0);
        FPDF_PageToDevice(page, 0, 0, S, S, 0, JAUH, 0, &x1, &y1);
        FPDF_PageToDevice(page, 0, 0, S, S, 0, 0, JAUH, &x2, &y2);
        const double sx = lebar / S, sy = tinggi / S;
        e = x0 * sx;
        f = y0 * sy;
        a = (x1 - x0) * sx / JAUH;
        b = (y1 - y0) * sy / JAUH;
        c = (x2 - x0) * sx / JAUH;
        d = (y2 - y0) * sy / JAUH;
    }

    void titik(double x, double y, double& tx, double& ty) const {
        tx = a * x + c * y + e;
        ty = b * x + d * y + f;
    }
};

FS_MATRIX kali(const FS_MATRIX& p, const FS_MATRIX& q) {  // p lalu q
    return {p.a * q.a + p.b * q.c, p.a * q.b + p.b * q.d, p.c * q.a + p.d * q.c,
            p.c * q.b + p.d * q.d, p.e * q.a + p.f * q.c + q.e, p.e * q.b + p.f * q.d + q.f};
}

void terapkan(const FS_MATRIX& m, double x, double y, double& tx, double& ty) {
    tx = m.a * x + m.c * y + m.e;
    ty = m.b * x + m.d * y + m.f;
}

struct Kotak {
    double x0 = 1e18, y0 = 1e18, x1 = -1e18, y1 = -1e18;
    void tambah(double x, double y) {
        x0 = std::min(x0, x);
        y0 = std::min(y0, y);
        x1 = std::max(x1, x);
        y1 = std::max(y1, y);
    }
    bool ada() const { return x1 >= x0 && y1 >= y0; }
};

std::string angka(double v) {
    char b[32];
    std::snprintf(b, sizeof(b), "%.5f", v);
    return b;
}

std::u16string u16(const std::string& s) { return {s.begin(), s.end()}; }

void tambahKode(std::u16string& s, unsigned int u) {
    if (u > 0xFFFF && u <= 0x10FFFF) {
        u -= 0x10000;
        s.push_back(static_cast<char16_t>(0xD800 + (u >> 10)));
        s.push_back(static_cast<char16_t>(0xDC00 + (u & 0x3FF)));
    } else if (u < 0xD800 || u > 0xDFFF) {
        s.push_back(static_cast<char16_t>(u));
    }
}

// Nama font hanya ASCII terlihat, tanpa pemisah catatan.
std::string namaAman(const char* s) {
    std::string h;
    for (const char* p = s; *p != 0; ++p) {
        const unsigned char c = static_cast<unsigned char>(*p);
        if (c >= 0x20 && c < 0x7F && c != '|') h.push_back(static_cast<char>(c));
    }
    return h;
}

bool memuat(std::string s, const char* kata) {
    std::transform(s.begin(), s.end(), s.begin(), [](unsigned char c) { return static_cast<char>(std::tolower(c)); });
    return s.find(kata) != std::string::npos;
}

// ---- Gambar -----------------------------------------------------------------------------

struct Gambar {
    FPDF_PAGEOBJECT objek;
    Kotak kotak;          // tampilan, poin
    int lebarPx, tinggiPx;
    int putar;            // 0/90/180/270 searah jarum jam
    bool cermin;          // dibalik atas-bawah sebelum diputar
};

// kunjung(objek, matriks total objek → halaman, matriks wadahnya → halaman).
using Kunjung = std::function<void(FPDF_PAGEOBJECT, const FS_MATRIX&, const FS_MATRIX&)>;

void telusuri(FPDF_PAGEOBJECT o, const FS_MATRIX& induk, int dalam, const Kunjung& kunjung) {
    FS_MATRIX m{1, 0, 0, 1, 0, 0};
    if (!FPDFPageObj_GetMatrix(o, &m)) return;
    const FS_MATRIX total = kali(m, induk);
    if (FPDFPageObj_GetType(o) == FPDF_PAGEOBJ_FORM) {
        if (dalam >= KEDALAMAN_MAKS) return;
        const int n = FPDFFormObj_CountObjects(o);
        for (int i = 0; i < n; ++i) {
            FPDF_PAGEOBJECT anak = FPDFFormObj_GetObject(o, static_cast<unsigned long>(i));
            if (anak != nullptr) telusuri(anak, total, dalam + 1, kunjung);
        }
        return;
    }
    kunjung(o, total, induk);
}

void semuaObjek(FPDF_PAGE page, const Kunjung& kunjung) {
    const FS_MATRIX satu{1, 0, 0, 1, 0, 0};
    const int n = FPDFPage_CountObjects(page);
    for (int i = 0; i < n; ++i) {
        FPDF_PAGEOBJECT o = FPDFPage_GetObject(page, i);
        if (o != nullptr) telusuri(o, satu, 0, kunjung);
    }
}

// Objek teks yang bertinta tapi teksnya hanya spasi (huruf tanpa Unicode, mis. rumus Cambria
// Math): wilayahnya dicatat sebagai gambar vektor supaya tetap tampak di Word.
void teksTanpaKode(FPDF_DOCUMENT doc, FPDF_PAGE page, FPDF_TEXTPAGE tp, const Peta& peta, std::vector<std::u16string>& keluar) {
    int jumlah = 0;
    semuaObjek(page, [&](FPDF_PAGEOBJECT o, const FS_MATRIX&, const FS_MATRIX& induk) {
        if (FPDFPageObj_GetType(o) != FPDF_PAGEOBJ_TEXT || jumlah >= MAKS_VEKTOR) return;
        if (FPDFTextObj_GetTextRenderMode(o) == FPDF_TEXTRENDERMODE_INVISIBLE) return;
        const unsigned long bita = FPDFTextObj_GetText(o, tp, nullptr, 0);
        std::vector<FPDF_WCHAR> buf(bita / 2 + 1, 0);
        if (bita > 0) FPDFTextObj_GetText(o, tp, buf.data(), bita);
        for (FPDF_WCHAR c : buf) {
            if (c != 0 && c != ' ' && c != 0xA0 && c != 0xFFFD && c != '\r' && c != '\n' && c != '\t') return;
        }
        float l = 0, b = 0, r = 0, t = 0;
        if (!FPDFPageObj_GetBounds(o, &l, &b, &r, &t) || r - l < 1 || t - b < 1) return;
        // Spasi biasa juga objek teks tanpa huruf: pastikan ada tintanya.
        FPDF_BITMAP bmp = FPDFTextObj_GetRenderedBitmap(doc, page, o, 1);
        if (bmp == nullptr) return;
        const int w = FPDFBitmap_GetWidth(bmp), h = FPDFBitmap_GetHeight(bmp), stride = FPDFBitmap_GetStride(bmp);
        const auto* px = static_cast<const uint8_t*>(FPDFBitmap_GetBuffer(bmp));
        int tinta = 0;
        for (int y = 0; px != nullptr && y < h; ++y) {
            for (int x = 0; x < w; ++x) tinta += px[static_cast<size_t>(y) * static_cast<size_t>(stride) + static_cast<size_t>(x) * 4 + 3] > 64;
        }
        FPDFBitmap_Destroy(bmp);
        if (tinta < 4) return;
        Kotak k;
        const double sudut[4][2] = {{l, b}, {r, b}, {l, t}, {r, t}};
        for (const auto& s : sudut) {
            double px2 = 0, py2 = 0, tx = 0, ty = 0;
            terapkan(induk, s[0], s[1], px2, py2);
            peta.titik(px2, py2, tx, ty);
            k.tambah(tx, ty);
        }
        ++jumlah;
        keluar.push_back(u16("V|" + angka(k.x0 / peta.lebar) + "|" + angka(k.y0 / peta.tinggi) + "|" + angka(k.x1 / peta.lebar) + "|" +
                             angka(k.y1 / peta.tinggi)));
    });
}

std::vector<Gambar> daftarGambar(FPDF_PAGE page, const Peta& peta) {
    std::vector<Gambar> hasil;
    semuaObjek(page, [&](FPDF_PAGEOBJECT o, const FS_MATRIX& m, const FS_MATRIX&) {
        if (FPDFPageObj_GetType(o) != FPDF_PAGEOBJ_IMAGE || hasil.size() >= MAKS_GAMBAR) return;
        unsigned int w = 0, h = 0;
        if (!FPDFImageObj_GetImagePixelSize(o, &w, &h) || w == 0 || h == 0) return;
        Gambar g{o, {}, 0, 0, 0, false};
        double tx = 0, ty = 0;
        constexpr double SUDUT[4][2] = {{0, 0}, {1, 0}, {0, 1}, {1, 1}};
        for (const auto& s : SUDUT) {
            double px = 0, py = 0;
            terapkan(m, s[0], s[1], px, py);
            peta.titik(px, py, tx, ty);
            g.kotak.tambah(tx, ty);
        }
        const double lebarPt = g.kotak.x1 - g.kotak.x0, tinggiPt = g.kotak.y1 - g.kotak.y0;
        if (lebarPt < 2 || tinggiPt < 2) return;
        // Arah: sumbu x gambar dan arah "atas" gambar di tampilan (y ke bawah).
        double ox = 0, oy = 0, xx = 0, xy = 0, yx = 0, yy = 0, p = 0, q = 0;
        terapkan(m, 0, 0, p, q);
        peta.titik(p, q, ox, oy);
        terapkan(m, 1, 0, p, q);
        peta.titik(p, q, xx, xy);
        terapkan(m, 0, 1, p, q);
        peta.titik(p, q, yx, yy);
        const double ex = xx - ox, ey = xy - oy, ux = yx - ox, uy = yy - oy;
        const double sudut = std::atan2(ey, ex) * 180 / 3.14159265358979323846;
        g.putar = ((static_cast<int>(std::lround(sudut / 90)) % 4) + 4) % 4 * 90;
        g.cermin = ex * uy - ey * ux > 0;
        // Resolusi: asli, tapi tak lebih dari 300 dpi di halaman dan sisi terpanjang 2000 px.
        const bool tegak = g.putar == 90 || g.putar == 270;
        const double sisiPt = std::max(tegak ? tinggiPt : lebarPt, tegak ? lebarPt : tinggiPt);
        double skala = std::min({1.0, SISI_GAMBAR_MAKS / static_cast<double>(std::max(w, h)),
                                 sisiPt / 72 * DPI_GAMBAR_MAKS / std::max(w, h)});
        skala = std::max(skala, 1.0 / std::max(w, h));
        g.lebarPx = std::max(1, static_cast<int>(std::lround(w * skala)));
        g.tinggiPx = std::max(1, static_cast<int>(std::lround(h * skala)));
        hasil.push_back(g);
    });
    return hasil;
}

// ---- Garis dan arsir ---------------------------------------------------------------------

bool putih(unsigned r, unsigned g, unsigned b) { return r >= 245 && g >= 245 && b >= 245; }

unsigned int rgb(unsigned r, unsigned g, unsigned b) { return (r << 16) | (g << 8) | b; }

void garisDanArsir(FPDF_PAGE page, const Peta& peta, std::vector<std::u16string>& keluar) {
    int jumlah = 0;
    int vektor = 0;
    auto garis = [&](double x0, double y0, double x1, double y1, double tebal, unsigned int warna) {
        if (jumlah >= MAKS_GARIS) return;
        const bool datar = std::fabs(y1 - y0) <= 0.8 && std::fabs(x1 - x0) >= 2;
        const bool tegak = std::fabs(x1 - x0) <= 0.8 && std::fabs(y1 - y0) >= 2;
        if (!datar && !tegak) return;
        if (datar) y0 = y1 = (y0 + y1) / 2;
        if (tegak) x0 = x1 = (x0 + x1) / 2;
        ++jumlah;
        keluar.push_back(u16("L|" + angka(std::min(x0, x1) / peta.lebar) + "|" + angka(std::min(y0, y1) / peta.tinggi) + "|" +
                             angka(std::max(x0, x1) / peta.lebar) + "|" + angka(std::max(y0, y1) / peta.tinggi) + "|" +
                             angka(tebal) + "|" + std::to_string(warna)));
    };
    semuaObjek(page, [&](FPDF_PAGEOBJECT o, const FS_MATRIX& m, const FS_MATRIX&) {
        if (FPDFPageObj_GetType(o) != FPDF_PAGEOBJ_PATH || jumlah >= MAKS_GARIS) return;
        int isi = 0;
        FPDF_BOOL gores = 0;
        if (!FPDFPath_GetDrawMode(o, &isi, &gores)) return;
        unsigned fr = 0, fg = 0, fb = 0, fa = 0, sr = 0, sg = 0, sb = 0, sa = 0;
        FPDFPageObj_GetFillColor(o, &fr, &fg, &fb, &fa);
        FPDFPageObj_GetStrokeColor(o, &sr, &sg, &sb, &sa);
        float lebarGores = 1;
        FPDFPageObj_GetStrokeWidth(o, &lebarGores);
        const double skala = std::sqrt(std::fabs(m.a * m.d - m.b * m.c));
        const double tebal = std::max(0.25, lebarGores * skala);
        const bool goresTampak = gores && sa > 0 && !putih(sr, sg, sb);
        const bool isiTampak = isi != FPDF_FILLMODE_NONE && fa > 0;

        std::vector<std::pair<double, double>> titik;
        bool lurus = true;
        // Jalur yang bukan garis lurus/kotak (lengkung, miring, poligon) = bagian gambar vektor
        // (rumus, grafik, diagram); kotaknya dicatat supaya wilayahnya bisa dijadikan gambar.
        bool rumit = false;
        Kotak semua;
        auto tutupSub = [&]() {
            if (isiTampak && (!lurus || (titik.size() >= 3 && titik.size() != 4 && titik.size() != 5))) rumit = true;
            if (!isiTampak || !lurus || titik.size() < 4) return;
            std::vector<std::pair<double, double>> t = titik;
            if (t.size() == 5 && std::fabs(t[0].first - t[4].first) < 0.3 && std::fabs(t[0].second - t[4].second) < 0.3) t.pop_back();
            if (t.size() != 4) {
                rumit = true;
                return;
            }
            Kotak k;
            for (auto& [x, y] : t) k.tambah(x, y);
            for (auto& [x, y] : t) {
                const bool sudut = (std::fabs(x - k.x0) < 0.5 || std::fabs(x - k.x1) < 0.5) && (std::fabs(y - k.y0) < 0.5 || std::fabs(y - k.y1) < 0.5);
                if (!sudut) {
                    rumit = true;
                    return;
                }
            }
            const double w = k.x1 - k.x0, h = k.y1 - k.y0;
            if (std::min(w, h) <= 2.5 && std::max(w, h) >= 2) {
                // Kotak tipis = garis (Word menggambar garis tabel sebagai kotak berisi).
                if (putih(fr, fg, fb)) return;
                if (w >= h) garis(k.x0, (k.y0 + k.y1) / 2, k.x1, (k.y0 + k.y1) / 2, h, rgb(fr, fg, fb));
                else garis((k.x0 + k.x1) / 2, k.y0, (k.x0 + k.x1) / 2, k.y1, w, rgb(fr, fg, fb));
            } else if (std::min(w, h) > 2.5 && !putih(fr, fg, fb) && w * h < 0.6 * peta.lebar * peta.tinggi && jumlah < MAKS_GARIS) {
                ++jumlah;
                keluar.push_back(u16("K|" + angka(k.x0 / peta.lebar) + "|" + angka(k.y0 / peta.tinggi) + "|" + angka(k.x1 / peta.lebar) + "|" +
                                     angka(k.y1 / peta.tinggi) + "|" + std::to_string(rgb(fr, fg, fb))));
            }
        };
        const int n = FPDFPath_CountSegments(o);
        double awalX = 0, awalY = 0, lalX = 0, lalY = 0;
        for (int s = 0; s < n && jumlah < MAKS_GARIS; ++s) {
            FPDF_PATHSEGMENT seg = FPDFPath_GetPathSegment(o, s);
            float px = 0, py = 0;
            if (seg == nullptr || !FPDFPathSegment_GetPoint(seg, &px, &py)) continue;
            double qx = 0, qy = 0, tx = 0, ty = 0;
            terapkan(m, px, py, qx, qy);
            peta.titik(qx, qy, tx, ty);
            const int jenis = FPDFPathSegment_GetType(seg);
            semua.tambah(tx, ty);
            if (jenis == FPDF_SEGMENT_LINETO && std::fabs(tx - lalX) > 0.8 && std::fabs(ty - lalY) > 0.8) rumit = true;
            if (jenis == FPDF_SEGMENT_MOVETO) {
                tutupSub();
                titik.clear();
                lurus = true;
                awalX = tx;
                awalY = ty;
            } else if (jenis == FPDF_SEGMENT_LINETO) {
                if (goresTampak) garis(lalX, lalY, tx, ty, tebal, rgb(sr, sg, sb));
            } else {
                lurus = false;
                rumit = true;
            }
            titik.emplace_back(tx, ty);
            lalX = tx;
            lalY = ty;
            if (FPDFPathSegment_GetClose(seg)) {
                if (goresTampak) garis(tx, ty, awalX, awalY, tebal, rgb(sr, sg, sb));
                lalX = awalX;
                lalY = awalY;
            }
        }
        tutupSub();
        if (rumit && (goresTampak || isiTampak) && semua.ada() && vektor < MAKS_VEKTOR) {
            ++vektor;
            const double t = goresTampak ? tebal / 2 : 0;
            keluar.push_back(u16("V|" + angka((semua.x0 - t) / peta.lebar) + "|" + angka((semua.y0 - t) / peta.tinggi) + "|" +
                                 angka((semua.x1 + t) / peta.lebar) + "|" + angka((semua.y1 + t) / peta.tinggi)));
        }
    });
}

// ---- Teks ------------------------------------------------------------------------------------

struct Potong {
    Kotak kotak;
    double dasar = 0, ukuran = 0, akhir = 0, pusatX = 0, pusatY = 0;
    int font = -1, tanda = 0;
    unsigned int warna = 0;
    std::u16string teks;
};

int tandaFont(FPDF_FONT f, const std::string& basis) {
    int t = 0;
    const int berat = FPDFFont_GetWeight(f);
    if (berat >= 600 || memuat(basis, "bold") || memuat(basis, "black") || memuat(basis, "heavy") || memuat(basis, "demi")) t |= 1;
    const int flags = FPDFFont_GetFlags(f);
    int miring = 0;
    FPDFFont_GetItalicAngle(f, &miring);
    if ((flags > 0 && (flags & 64) != 0) || miring != 0 || memuat(basis, "italic") || memuat(basis, "oblique")) t |= 2;
    if (flags > 0 && (flags & 2) != 0) t |= 4;
    if (flags > 0 && (flags & 1) != 0) t |= 8;
    return t;
}

std::string namaFont(FPDF_FONT f, bool keluarga) {
    char buf[256] = {};
    const size_t n = keluarga ? FPDFFont_GetFamilyName(f, buf, sizeof(buf)) : FPDFFont_GetBaseFontName(f, buf, sizeof(buf));
    if (n == 0 || n > sizeof(buf)) return "";
    return namaAman(buf);
}

}  // namespace

std::vector<std::u16string> strukturHalaman(FPDF_DOCUMENT doc, FPDF_PAGE page) {
    std::vector<std::u16string> keluar;
    const Peta peta(page);
    if (peta.lebar <= 0 || peta.tinggi <= 0) return keluar;

    FPDF_TEXTPAGE tp = FPDFText_LoadPage(page);
    if (tp != nullptr) {
        std::map<FPDF_FONT, int> fonts;
        auto indeksFont = [&](FPDF_FONT f) {
            if (f == nullptr) return -1;
            auto it = fonts.find(f);
            if (it != fonts.end()) return it->second;
            const int i = static_cast<int>(fonts.size());
            fonts[f] = i;
            const std::string basis = namaFont(f, false);
            keluar.push_back(u16("F|" + std::to_string(i) + "|" + std::to_string(tandaFont(f, basis)) + "|" + basis + "|" + namaFont(f, true)));
            return i;
        };

        Potong kini;
        bool ada = false, spasi = false;
        int tanpaTeks = 0;
        auto keluarkan = [&]() {
            if (ada && !kini.teks.empty()) {
                while (!kini.teks.empty() && kini.teks.back() == u' ') kini.teks.pop_back();
                if (!kini.teks.empty()) {
                    std::string kepala = "T|" + angka(kini.kotak.x0 / peta.lebar) + "|" + angka(kini.kotak.y0 / peta.tinggi) + "|" +
                                         angka(kini.kotak.x1 / peta.lebar) + "|" + angka(kini.kotak.y1 / peta.tinggi) + "|" +
                                         angka(kini.dasar / peta.tinggi) + "|" + angka(kini.ukuran) + "|" + std::to_string(kini.font) + "|" +
                                         std::to_string(kini.warna) + "|" + std::to_string(kini.tanda) + "|";
                    keluar.push_back(u16(kepala) + kini.teks);
                }
            }
            ada = false;
            kini = Potong{};
        };

        const int n = FPDFText_CountChars(tp);
        for (int i = 0; i < n; ++i) {
            const unsigned int u = FPDFText_GetUnicode(tp, i);
            if (u == '\r' || u == '\n') {
                if (ada && spasi) kini.teks.push_back(u' ');
                keluarkan();
                spasi = false;
                continue;
            }
            // Huruf tampak tanpa kode Unicode (mis. rumus Cambria Math yang terbaca sebagai spasi):
            // tak bisa jadi teks, jadi kotaknya dicatat sebagai bagian gambar vektor.
            if (FPDFText_IsGenerated(tp, i) == 0 && (u == ' ' || u == 0 || u == 0xFFFD || FPDFText_HasUnicodeMapError(tp, i) == 1)) {
                double l = 0, r = 0, bw = 0, t = 0;
                if (FPDFText_GetCharBox(tp, i, &l, &r, &bw, &t) && r - l > 0.5 && t - bw > 0.5 && tanpaTeks < MAKS_VEKTOR) {
                    Kotak k;
                    double tx = 0, ty = 0;
                    const double sudut[4][2] = {{l, t}, {r, t}, {l, bw}, {r, bw}};
                    for (const auto& c : sudut) {
                        peta.titik(c[0], c[1], tx, ty);
                        k.tambah(tx, ty);
                    }
                    ++tanpaTeks;
                    keluar.push_back(u16("V|" + angka(k.x0 / peta.lebar) + "|" + angka(k.y0 / peta.tinggi) + "|" + angka(k.x1 / peta.lebar) + "|" +
                                         angka(k.y1 / peta.tinggi)));
                }
                spasi = true;
                continue;
            }
            if (u == ' ' || u == '\t' || u == 0xA0 || u == 0x3000) {
                spasi = true;
                continue;
            }
            if (u < 0x20 || u == 0xFFFE || u == 0xFFFF || (u >= 0x7F && u < 0xA0)) continue;

            FPDF_PAGEOBJECT obj = FPDFText_GetTextObject(tp, i);
            FPDF_FONT font = obj != nullptr ? FPDFTextObj_GetFont(obj) : nullptr;
            const int fi = indeksFont(font);
            FS_MATRIX m{1, 0, 0, 1, 0, 0};
            FPDFText_GetMatrix(tp, i, &m);
            // Ukuran efektif = ukuran font × skala tegak matriks huruf (banyak PDF memakai "1 Tf" + Tm).
            double ukuran = FPDFText_GetFontSize(tp, i) * std::sqrt(std::fabs(m.a * m.d - m.b * m.c));
            const int mode = obj != nullptr ? FPDFTextObj_GetTextRenderMode(obj) : FPDF_TEXTRENDERMODE_FILL;
            unsigned r = 0, g = 0, b = 0, a = 255;
            if (mode == FPDF_TEXTRENDERMODE_STROKE) FPDFText_GetStrokeColor(tp, i, &r, &g, &b, &a);
            else FPDFText_GetFillColor(tp, i, &r, &g, &b, &a);
            int tanda = 0;
            if (mode == FPDF_TEXTRENDERMODE_FILL_STROKE) tanda |= 1;  // tebal tiruan
            if (mode == FPDF_TEXTRENDERMODE_INVISIBLE) tanda |= 4;
            // Arah huruf di tampilan.
            const double dx = peta.a * m.a + peta.c * m.b, dy = peta.b * m.a + peta.d * m.b;
            if (dx <= 0 || std::fabs(dy) > 0.1 * std::fabs(dx)) tanda |= 8;

            FS_RECTF r0{};
            Kotak k;
            if (FPDFText_GetLooseCharBox(tp, i, &r0)) {
                double tx = 0, ty = 0;
                const double sudut[4][2] = {{r0.left, r0.top}, {r0.right, r0.top}, {r0.left, r0.bottom}, {r0.right, r0.bottom}};
                for (const auto& s : sudut) {
                    peta.titik(s[0], s[1], tx, ty);
                    k.tambah(tx, ty);
                }
            }
            double ox = 0, oy = 0, tx = 0, ty = 0;
            FPDFText_GetCharOrigin(tp, i, &ox, &oy);
            peta.titik(ox, oy, tx, ty);
            if (!k.ada()) k = Kotak{tx, ty - ukuran * 0.8, tx + ukuran * 0.5, ty + ukuran * 0.2};
            if (ukuran <= 0.1) ukuran = std::max(1.0, k.y1 - k.y0);
            const unsigned int warna = rgb(r, g, b);
            const double cx = (k.x0 + k.x1) / 2, cy = (k.y0 + k.y1) / 2;

            bool sambung = ada && kini.font == fi && kini.warna == warna && kini.tanda == tanda &&
                           std::fabs(kini.ukuran - ukuran) <= 0.04 * std::max(kini.ukuran, ukuran);
            double celah = 0;
            if (sambung && (tanda & 8) == 0) {
                celah = k.x0 - kini.akhir;
                sambung = std::fabs(ty - kini.dasar) <= 0.3 * ukuran && celah <= 1.0 * ukuran && celah >= -0.6 * ukuran;
            } else if (sambung) {
                sambung = std::hypot(cx - kini.pusatX, cy - kini.pusatY) <= 1.6 * ukuran;
            }
            if (!sambung) {
                // Spasi di antara dua gaya berbeda tetap tercatat di ujung potongan sebelumnya.
                if (ada && spasi) kini.teks.push_back(u' ');
                keluarkan();
                ada = true;
                kini.font = fi;
                kini.warna = warna;
                kini.tanda = tanda;
                kini.ukuran = ukuran;
                kini.dasar = ty;
            } else if ((spasi || celah > 0.25 * ukuran) && !kini.teks.empty() && kini.teks.back() != u' ') {
                kini.teks.push_back(u' ');
            }
            spasi = false;
            // Tanda hubung di ujung baris = tanda hubung lunak: hilang bila baris disambung di Word.
            if (u == '-' && FPDFText_IsHyphen(tp, i) == 1) tambahKode(kini.teks, 0xAD);
            else tambahKode(kini.teks, u);
            kini.kotak.tambah(k.x0, k.y0);
            kini.kotak.tambah(k.x1, k.y1);
            kini.akhir = k.x1;
            kini.pusatX = cx;
            kini.pusatY = cy;
        }
        keluarkan();
        teksTanpaKode(doc, page, tp, peta, keluar);
        FPDFText_ClosePage(tp);
    }

    const std::vector<Gambar> gambar = daftarGambar(page, peta);
    for (size_t i = 0; i < gambar.size(); ++i) {
        const Gambar& g = gambar[i];
        keluar.push_back(u16("G|" + std::to_string(i) + "|" + angka(g.kotak.x0 / peta.lebar) + "|" + angka(g.kotak.y0 / peta.tinggi) + "|" +
                             angka(g.kotak.x1 / peta.lebar) + "|" + angka(g.kotak.y1 / peta.tinggi) + "|" + std::to_string(g.lebarPx) + "|" +
                             std::to_string(g.tinggiPx) + "|" + std::to_string(g.putar) + "|" + (g.cermin ? "1" : "0")));
    }
    garisDanArsir(page, peta, keluar);
    return keluar;
}

bool gambarObjek(FPDF_DOCUMENT doc, FPDF_PAGE page, int indeks, int lebar, int tinggi, uint8_t* rgba) {
    if (lebar <= 0 || tinggi <= 0 || rgba == nullptr) return false;
    const Peta peta(page);
    const std::vector<Gambar> gambar = daftarGambar(page, peta);
    if (indeks < 0 || indeks >= static_cast<int>(gambar.size())) return false;
    FPDF_PAGEOBJECT o = gambar[static_cast<size_t>(indeks)].objek;
    // GetRenderedBitmap merender seukuran matriks gambar (dalam poin): matriks dipinjam supaya
    // keluarannya tepat lebar x tinggi piksel, tegak, lalu dikembalikan.
    FS_MATRIX asal{};
    if (!FPDFPageObj_GetMatrix(o, &asal)) return false;
    const FS_MATRIX pinjam{static_cast<float>(lebar), 0, 0, static_cast<float>(tinggi), 0, 0};
    if (!FPDFPageObj_SetMatrix(o, &pinjam)) return false;
    FPDF_BITMAP bmp = FPDFImageObj_GetRenderedBitmap(doc, page, o);
    FPDFPageObj_SetMatrix(o, &asal);
    if (bmp == nullptr) return false;
    const int w = std::min(lebar, FPDFBitmap_GetWidth(bmp)), h = std::min(tinggi, FPDFBitmap_GetHeight(bmp));
    const int stride = FPDFBitmap_GetStride(bmp);
    const int format = FPDFBitmap_GetFormat(bmp);
    const auto* sumber = static_cast<const uint8_t*>(FPDFBitmap_GetBuffer(bmp));
    std::memset(rgba, 0, static_cast<size_t>(lebar) * static_cast<size_t>(tinggi) * 4);
    for (int y = 0; sumber != nullptr && y < h; ++y) {
        const uint8_t* s = sumber + static_cast<size_t>(y) * static_cast<size_t>(stride);
        uint8_t* t = rgba + static_cast<size_t>(y) * static_cast<size_t>(lebar) * 4;
        for (int x = 0; x < w; ++x, t += 4) {
            uint8_t bb = 0, gg = 0, rr = 0, aa = 255;
            if (format == FPDFBitmap_Gray) {
                bb = gg = rr = s[x];
            } else if (format == FPDFBitmap_BGR) {
                bb = s[x * 3];
                gg = s[x * 3 + 1];
                rr = s[x * 3 + 2];
            } else {
                bb = s[x * 4];
                gg = s[x * 4 + 1];
                rr = s[x * 4 + 2];
                if (format == FPDFBitmap_BGRA) aa = s[x * 4 + 3];
            }
            // Bitmap Android memakai warna terkali-alfa.
            t[0] = static_cast<uint8_t>(rr * aa / 255);
            t[1] = static_cast<uint8_t>(gg * aa / 255);
            t[2] = static_cast<uint8_t>(bb * aa / 255);
            t[3] = aa;
        }
    }
    FPDFBitmap_Destroy(bmp);
    return true;
}

}  // namespace lark
