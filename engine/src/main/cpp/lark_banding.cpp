// Isi halaman untuk Bandingkan PDF (lihat lark_banding.h). Hanya membaca: tak ada yang diubah di
// dokumen kecuali matriks gambar yang dipinjam sebentar oleh gambarObjek lalu dikembalikan.
#include "lark_banding.h"

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <map>

#include "fpdf_edit.h"
#include "fpdf_text.h"
#include "lark_word.h"

namespace lark {
namespace {

constexpr size_t MAKS_GAMBAR = 200;
constexpr double SISI_GAMBAR_MIN = 4;  // poin; lebih kecil = hiasan (titik daftar, garis)
// Sidik: gambar dirender 36 x 32 lalu dirata-ratakan per blok 4 x 4 jadi 9 x 8.
constexpr int SIDIK_X = 36, SIDIK_Y = 32, BLOK = 4;

enum class Kelas { SPASI, HURUF, TANDA, AKSARA };

// HURUF bersambung jadi kata; TANDA dan AKSARA (bahasa tanpa spasi antarkata) satu token per huruf.
Kelas kelas(unsigned u) {
    if (u == ' ' || u == '\t' || u == 0xA0 || (u >= 0x2000 && u <= 0x200B) || u == 0x202F || u == 0x205F || u == 0x3000 || u == 0xFEFF) {
        return Kelas::SPASI;
    }
    if (u < 0x80) return (u >= '0' && u <= '9') || (u >= 'A' && u <= 'Z') || (u >= 'a' && u <= 'z') ? Kelas::HURUF : Kelas::TANDA;
    // Latin-1: tanda baca dan simbol, kecuali ª ² ³ µ ¹ º ¼–¾ yang bagian dari kata/angka.
    if (u <= 0xBF) return (u == 0xAA || u == 0xB2 || u == 0xB3 || u == 0xB5 || u == 0xB9 || u == 0xBA || (u >= 0xBC && u <= 0xBE)) ? Kelas::HURUF : Kelas::TANDA;
    if (u == 0xD7 || u == 0xF7) return Kelas::TANDA;
    if (u >= 0x2010 && u <= 0x2BFF) return Kelas::TANDA;  // tanda baca umum, mata uang, panah, matematika, bentuk
    if (u >= 0x3001 && u <= 0x303F) return Kelas::TANDA;  // tanda baca CJK
    if ((u >= 0xFF01 && u <= 0xFF0F) || (u >= 0xFF1A && u <= 0xFF20) || (u >= 0xFF3B && u <= 0xFF40) || (u >= 0xFF5B && u <= 0xFF65)) {
        return Kelas::TANDA;
    }
    if (u >= 0xE000 && u <= 0xF8FF) return Kelas::TANDA;    // area pribadi: simbol Wingdings/Symbol
    if (u >= 0x1F000 && u <= 0x1FAFF) return Kelas::TANDA;  // emoji
    if ((u >= 0x0E00 && u <= 0x0EFF) || (u >= 0x1000 && u <= 0x109F) || (u >= 0x1780 && u <= 0x17FF) || (u >= 0x2E80 && u <= 0x2FFF) ||
        (u >= 0x3040 && u <= 0x9FFF) || (u >= 0xF900 && u <= 0xFAFF) || (u >= 0x20000 && u <= 0x3FFFF)) {
        return Kelas::AKSARA;
    }
    return Kelas::HURUF;
}

bool angka(unsigned u) { return (u >= '0' && u <= '9') || (u >= 0xFF10 && u <= 0xFF19); }

bool hurufBukanAngka(unsigned u) { return kelas(u) == Kelas::HURUF && !angka(u); }

struct Kotak {
    double x0 = 1e18, y0 = 1e18, x1 = -1e18, y1 = -1e18;
    void tambah(double x, double y) {
        x0 = std::min(x0, x);
        y0 = std::min(y0, y);
        x1 = std::max(x1, x);
        y1 = std::max(y1, y);
    }
    void tambah(const Kotak& k) {
        tambah(k.x0, k.y0);
        tambah(k.x1, k.y1);
    }
    bool ada() const { return x1 >= x0 && y1 >= y0; }
};

struct Gaya {
    double ukuran = 0;
    int font = -1, tanda = 0;
    unsigned warna = 0;
};

struct Token {
    std::u16string teks;
    std::vector<Kotak> kotak;  // per baris, poin tampilan
    int pisah = 0;
    Kelas jenis = Kelas::HURUF;
    Gaya gaya;
};

std::string angka4(double v) {
    char b[32];
    std::snprintf(b, sizeof(b), "%.4f", v);
    return b;
}

std::u16string u16(const std::string& s) { return {s.begin(), s.end()}; }

void tambahKode(std::u16string& s, unsigned u) {
    if (u > 0xFFFF && u <= 0x10FFFF) {
        u -= 0x10000;
        s.push_back(static_cast<char16_t>(0xD800 + (u >> 10)));
        s.push_back(static_cast<char16_t>(0xDC00 + (u & 0x3FF)));
    } else if (u < 0xD800 || u > 0xDFFF) {
        s.push_back(static_cast<char16_t>(u));
    }
}

unsigned rgb(unsigned r, unsigned g, unsigned b) { return (r << 16) | (g << 8) | b; }

class Pemecah {
public:
    Pemecah(FPDF_TEXTPAGE tp, const Peta& peta, std::vector<std::u16string>& catatanFont)
        : tp_(tp), peta_(peta), catatanFont_(catatanFont), n_(FPDFText_CountChars(tp)) {}

    std::vector<Token> pecah() {
        for (int i = 0; i < n_; ++i) satu(i);
        keluarkan();
        return std::move(hasil_);
    }

private:
    FPDF_TEXTPAGE tp_;
    const Peta& peta_;
    std::vector<std::u16string>& catatanFont_;
    std::map<FPDF_FONT, int> font_;
    const int n_;
    std::vector<Token> hasil_;

    Token kini_;
    bool ada_ = false;
    int pisah_ = 0;            // pemisah sebelum token berikutnya
    unsigned akhir_ = 0;       // huruf terakhir token kini
    bool barisBaru_ = false;   // huruf berikut mulai kotak baru (kata dipenggal)
    // Tanda hubung pemenggal di ujung baris: kata mungkin berlanjut di baris berikut.
    bool gantung_ = false;
    Token hubung_;

    unsigned kode(int i) const { return i >= 0 && i < n_ ? FPDFText_GetUnicode(tp_, i) : 0; }

    void keluarkan() {
        if (ada_ && !kini_.teks.empty()) hasil_.push_back(std::move(kini_));
        kini_ = Token{};
        ada_ = false;
        barisBaru_ = false;
    }

    void satu(int i) {
        const unsigned u = FPDFText_GetUnicode(tp_, i);
        const bool buatan = FPDFText_IsGenerated(tp_, i) == 1;
        const bool barisPutus = u == '\r' || u == '\n';

        if (gantung_) {
            if (barisPutus) return;
            gantung_ = false;
            if (!buatan && hurufBukanAngka(u) && ada_) {
                barisBaru_ = true;  // kata berlanjut di baris ini, tanpa tanda hubung
            } else {
                // Bukan pemenggalan: tanda hubungnya tetap token sendiri.
                keluarkan();
                hasil_.push_back(hubung_);
                pisah_ = 2;
            }
        }
        if (barisPutus) {
            keluarkan();
            pisah_ = 2;
            return;
        }
        // Tanda hubung lunak atau pemenggal di ujung baris (kata huruf di depannya).
        const bool lunak = u == 0x02 || u == 0xAD || u == 0xFFFE;
        const bool pemenggal = (u == '-' || u == 0x2010) && FPDFText_IsHyphen(tp_, i) == 1;
        if ((lunak || pemenggal) && ada_ && kini_.jenis == Kelas::HURUF && hurufBukanAngka(akhir_)) {
            gantung_ = true;
            hubung_ = Token{};
            hubung_.teks = u"-";
            hubung_.jenis = Kelas::TANDA;
            hubung_.gaya = gaya(i);
            hubung_.kotak.push_back(kotakHuruf(i, hubung_.gaya.ukuran));
            return;
        }
        if (lunak) return;
        // Huruf tanpa kode Unicode (glif tak dikenal): tak bisa dibandingkan.
        if (u == 0 || u == 0xFFFD || (!buatan && FPDFText_HasUnicodeMapError(tp_, i) == 1)) {
            keluarkan();
            pisah_ = std::max(pisah_, 1);
            return;
        }
        const Kelas k = kelas(u);
        if (k == Kelas::SPASI) {
            keluarkan();
            pisah_ = std::max(pisah_, 1);
            return;
        }
        if (u < 0x20 || (u >= 0x7F && u < 0xA0) || u == 0xFFFF) return;

        if (ada_ && kini_.jenis == Kelas::HURUF && pisah_ == 0) {
            if (k == Kelas::HURUF || bagianKata(u, i)) {
                tambahHuruf(i, u);
                return;
            }
        }
        keluarkan();
        mulai(i, u, k);
        if (k != Kelas::HURUF) keluarkan();
    }

    // 1.000.000, 3,14, Jum'at: tanda di antara angka/huruf tetap bagian kata.
    bool bagianKata(unsigned u, int i) const {
        const unsigned berikut = kode(i + 1);
        if ((u == '.' || u == ',') && angka(akhir_) && angka(berikut)) return true;
        if ((u == '\'' || u == 0x2019) && hurufBukanAngka(akhir_) && hurufBukanAngka(berikut)) return true;
        return false;
    }

    void mulai(int i, unsigned u, Kelas k) {
        ada_ = true;
        kini_.jenis = k;
        kini_.pisah = pisah_;
        kini_.gaya = gaya(i);
        pisah_ = 0;
        kini_.kotak.emplace_back();
        tambahHuruf(i, u);
    }

    void tambahHuruf(int i, unsigned u) {
        if (barisBaru_ || kini_.kotak.empty()) {
            kini_.kotak.emplace_back();
            barisBaru_ = false;
        }
        kini_.kotak.back().tambah(kotakHuruf(i, kini_.gaya.ukuran));
        tambahKode(kini_.teks, u);
        akhir_ = u;
    }

    Kotak kotakHuruf(int i, double ukuran) const {
        Kotak k;
        FS_RECTF r{};
        if (FPDFText_GetLooseCharBox(tp_, i, &r)) {
            double tx = 0, ty = 0;
            const double sudut[4][2] = {{r.left, r.top}, {r.right, r.top}, {r.left, r.bottom}, {r.right, r.bottom}};
            for (const auto& s : sudut) {
                peta_.titik(s[0], s[1], tx, ty);
                k.tambah(tx, ty);
            }
        }
        if (!k.ada()) {
            double ox = 0, oy = 0, tx = 0, ty = 0;
            FPDFText_GetCharOrigin(tp_, i, &ox, &oy);
            peta_.titik(ox, oy, tx, ty);
            const double s = std::max(1.0, ukuran);
            k = Kotak{tx, ty - s * 0.8, tx + s * 0.5, ty + s * 0.2};
        }
        return k;
    }

    Gaya gaya(int i) {
        Gaya g;
        FPDF_PAGEOBJECT obj = FPDFText_GetTextObject(tp_, i);
        FPDF_FONT font = obj != nullptr ? FPDFTextObj_GetFont(obj) : nullptr;
        g.font = indeksFont(font);
        FS_MATRIX m{1, 0, 0, 1, 0, 0};
        FPDFText_GetMatrix(tp_, i, &m);
        // Ukuran efektif = ukuran font × skala tegak matriks huruf (banyak PDF memakai "1 Tf" + Tm).
        g.ukuran = FPDFText_GetFontSize(tp_, i) * std::sqrt(std::fabs(m.a * m.d - m.b * m.c));
        const int mode = obj != nullptr ? FPDFTextObj_GetTextRenderMode(obj) : FPDF_TEXTRENDERMODE_FILL;
        unsigned r = 0, gg = 0, b = 0, a = 255;
        if (mode == FPDF_TEXTRENDERMODE_STROKE) FPDFText_GetStrokeColor(tp_, i, &r, &gg, &b, &a);
        else FPDFText_GetFillColor(tp_, i, &r, &gg, &b, &a);
        g.warna = rgb(r, gg, b);
        if (mode == FPDF_TEXTRENDERMODE_FILL_STROKE) g.tanda |= 1;
        if (mode == FPDF_TEXTRENDERMODE_INVISIBLE) g.tanda |= 4;
        const double dx = peta_.a * m.a + peta_.c * m.b, dy = peta_.b * m.a + peta_.d * m.b;
        if (dx <= 0 || std::fabs(dy) > 0.1 * std::fabs(dx)) g.tanda |= 8;
        return g;
    }

    int indeksFont(FPDF_FONT f) {
        if (f == nullptr) return -1;
        auto it = font_.find(f);
        if (it != font_.end()) return it->second;
        const int i = static_cast<int>(font_.size());
        font_[f] = i;
        const std::string basis = namaFont(f, false);
        catatanFont_.push_back(u16("F|" + std::to_string(i) + "|" + std::to_string(tandaFont(f, basis)) + "|" + basis + "|" + namaFont(f, true)));
        return i;
    }
};

// dHash 64 bit + warna rata-rata gambar yang tampil (alfa dicampur putih).
bool sidik(FPDF_DOCUMENT doc, FPDF_PAGE page, FPDF_PAGEOBJECT o, uint64_t& hash, unsigned& rata) {
    std::vector<uint8_t> px(static_cast<size_t>(SIDIK_X) * SIDIK_Y * 4);
    if (!gambarObjek(doc, page, o, SIDIK_X, SIDIK_Y, px.data())) return false;
    double blok[SIDIK_Y / BLOK][SIDIK_X / BLOK] = {};
    double jr = 0, jg = 0, jb = 0;
    for (int y = 0; y < SIDIK_Y; ++y) {
        for (int x = 0; x < SIDIK_X; ++x) {
            const uint8_t* p = &px[(static_cast<size_t>(y) * SIDIK_X + x) * 4];
            // Warna terkali-alfa: campur dengan putih = tambah (255 - alfa).
            const double putih = 255.0 - p[3];
            const double r = p[0] + putih, g = p[1] + putih, b = p[2] + putih;
            jr += r;
            jg += g;
            jb += b;
            blok[y / BLOK][x / BLOK] += 0.299 * r + 0.587 * g + 0.114 * b;
        }
    }
    hash = 0;
    for (int y = 0; y < SIDIK_Y / BLOK; ++y) {
        for (int x = 0; x + 1 < SIDIK_X / BLOK; ++x) hash = (hash << 1) | (blok[y][x] > blok[y][x + 1] ? 1u : 0u);
    }
    const double n = static_cast<double>(SIDIK_X) * SIDIK_Y;
    auto saluran = [](double v) { return static_cast<unsigned>(std::clamp(std::lround(v), 0L, 255L)); };
    rata = rgb(saluran(jr / n), saluran(jg / n), saluran(jb / n));
    return true;
}

}  // namespace

std::vector<std::u16string> isiBanding(FPDF_DOCUMENT doc, FPDF_PAGE page, int mulai, size_t batasHuruf) {
    std::vector<std::u16string> keluar;
    const Peta peta(page);
    if (peta.lebar <= 0 || peta.tinggi <= 0) return keluar;

    std::vector<Token> token;
    FPDF_TEXTPAGE tp = FPDFText_LoadPage(page);
    if (tp != nullptr) {
        token = Pemecah(tp, peta, keluar).pecah();
        FPDFText_ClosePage(tp);
    }
    size_t total = 0;
    for (const auto& c : keluar) total += c.size();

    if (mulai <= 0) {
        size_t jumlah = 0;
        for (const GambarTampil& g : gambarTampil(page)) {
            if (jumlah >= MAKS_GAMBAR) break;
            if (g.x1 - g.x0 < SISI_GAMBAR_MIN || g.y1 - g.y0 < SISI_GAMBAR_MIN) continue;
            uint64_t hash = 0;
            unsigned rata = 0;
            if (!sidik(doc, page, g.objek, hash, rata)) continue;
            char hex[20];
            std::snprintf(hex, sizeof(hex), "%016llx", static_cast<unsigned long long>(hash));
            keluar.push_back(u16("G|" + angka4(g.x0 / peta.lebar) + "|" + angka4(g.y0 / peta.tinggi) + "|" + angka4(g.x1 / peta.lebar) + "|" +
                                 angka4(g.y1 / peta.tinggi) + "|" + hex + "|" + std::to_string(rata)));
            total += keluar.back().size();
            ++jumlah;
        }
    }

    const size_t awal = static_cast<size_t>(std::max(0, mulai));
    for (size_t i = awal; i < token.size(); ++i) {
        const Token& t = token[i];
        std::string kepala = "W|" + std::to_string(t.pisah) + "|" + angka4(t.gaya.ukuran) + "|" + std::to_string(t.gaya.font) + "|" +
                             std::to_string(t.gaya.warna) + "|" + std::to_string(t.gaya.tanda) + "|";
        for (size_t k = 0; k < t.kotak.size(); ++k) {
            const Kotak& b = t.kotak[k];
            if (k > 0) kepala += ';';
            kepala += angka4(b.x0 / peta.lebar) + "," + angka4(b.y0 / peta.tinggi) + "," + angka4(b.x1 / peta.lebar) + "," + angka4(b.y1 / peta.tinggi);
        }
        kepala += '|';
        std::u16string c = u16(kepala) + t.teks;
        // Selalu maju minimal satu token per panggilan, walau batasnya sempit.
        if (i > awal && total + c.size() > batasHuruf) {
            keluar.push_back(u16("M|" + std::to_string(i)));
            break;
        }
        total += c.size();
        keluar.push_back(std::move(c));
    }
    return keluar;
}

}  // namespace lark
