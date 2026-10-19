// Lark Engine — sunting teks (lihat lark_sunting.h).
#include "lark_sunting.h"

#include <algorithm>
#include <array>
#include <cctype>
#include <initializer_list>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <functional>
#include <string>
#include <unordered_map>
#include <unordered_set>
#include <vector>

#include "fpdf_edit.h"
#include "fpdf_ppo.h"
#include "fpdf_text.h"
#include "fpdf_transformpage.h"

#ifdef __ANDROID__
#include <android/log.h>
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, "LarkSunting", __VA_ARGS__)
#else
#include <cstdio>
#define LOGW(...) (std::fprintf(stderr, "[sunting] " __VA_ARGS__), std::fputc('\n', stderr))
#endif

namespace lark {
namespace {

// Tanda isi bertanda (BDC) pada objek buatan suntingan: id + peran. Ikut tertulis di
// aliran isi, jadi objeknya tetap dikenali setelah halaman dimuat ulang.
constexpr char TANDA[] = "LarkSunting";
constexpr int PERAN_BARU = 1;

constexpr int MAKS_PUTARAN = 6;
constexpr int MAKS_HURUF = 2000;
constexpr float SKALA_UJI = 1.5f;     // piksel per poin saat membandingkan gambar halaman
constexpr int SISI_MAKS_UJI = 1800;
constexpr int BEDA_PIKSEL = 48;       // selisih kecerahan yang dihitung berbeda
constexpr double GESER_MAKS = 0.2;    // poin
constexpr float SPASI_EM = 0.25f;     // lebar spasi bila font tak punya glif spasi
constexpr int HALAMAN_KENAL = 60;     // halaman lain yang dipindai untuk huruf yang dimiliki font
constexpr float CELAH_EM = 1.5f;      // celah antarhuruf yang memisahkan potongan (× tinggi huruf)
constexpr double CELAH_KATA = 0.12;   // celah antarhuruf yang memisahkan kata (× tinggi huruf)

bool spasi(unsigned int k) {
    return k <= 0x20 || k == 0xA0 || k == 0xFFFE || k == 0xFFFF || (k >= 0x2000 && k <= 0x200B) || k == 0x3000;
}

bool tanpaUnicode(unsigned int k) {
    return k == 0 || k == 0xFFFE || k == 0xFFFF;
}

void tambahUtf16(std::vector<FPDF_WCHAR>& s, unsigned int kode) {
    if (kode >= 0x10000 && kode <= 0x10FFFF) {
        kode -= 0x10000;
        s.push_back(static_cast<FPDF_WCHAR>(0xD800 + (kode >> 10)));
        s.push_back(static_cast<FPDF_WCHAR>(0xDC00 + (kode & 0x3FF)));
    } else {
        s.push_back(static_cast<FPDF_WCHAR>(kode));
    }
}

std::vector<unsigned int> keKode(const std::vector<FPDF_WCHAR>& s) {
    std::vector<unsigned int> hasil;
    for (size_t i = 0; i < s.size(); ++i) {
        unsigned int c = s[i];
        if (c >= 0xD800 && c <= 0xDBFF && i + 1 < s.size() && s[i + 1] >= 0xDC00 && s[i + 1] <= 0xDFFF) {
            c = 0x10000 + ((c - 0xD800) << 10) + (s[i + 1] - 0xDC00);
            ++i;
        }
        hasil.push_back(c);
    }
    return hasil;
}

KotakPdf dariRect(const FS_RECTF& r) {
    return {std::min(r.left, r.right), std::min(r.bottom, r.top), std::max(r.left, r.right), std::max(r.bottom, r.top)};
}

void gabung(KotakPdf& a, const KotakPdf& b, bool pertama) {
    if (pertama) {
        a = b;
        return;
    }
    a.kiri = std::min(a.kiri, b.kiri);
    a.bawah = std::min(a.bawah, b.bawah);
    a.kanan = std::max(a.kanan, b.kanan);
    a.atas = std::max(a.atas, b.atas);
}

struct Huruf {
    FPDF_PAGEOBJECT objek = nullptr;  // null = huruf buatan PDFium (spasi/baris baru)
    FPDF_FONT font = nullptr;
    unsigned int kode = 0;
    bool buatan = false;
    bool galatUnicode = false;
    double ox = 0, oy = 0;
    FS_MATRIX m{1, 0, 0, 1, 0, 0};
    KotakPdf kotak;
    float ukuran = 0;
    unsigned int warna = 0;
    bool samar = false;  // tak terlihat (mode render 3): lapisan OCR di atas gambar
};

bool isi(const Huruf& h) {
    return h.objek != nullptr && !h.buatan && !spasi(h.kode);
}

std::vector<Huruf> bacaHuruf(FPDF_TEXTPAGE tp) {
    const int n = FPDFText_CountChars(tp);
    std::vector<Huruf> hasil(static_cast<size_t>(std::max(0, n)));
    for (int i = 0; i < n; ++i) {
        Huruf& h = hasil[static_cast<size_t>(i)];
        h.objek = FPDFText_GetTextObject(tp, i);
        h.font = h.objek != nullptr ? FPDFTextObj_GetFont(h.objek) : nullptr;
        h.kode = FPDFText_GetUnicode(tp, i);
        h.buatan = FPDFText_IsGenerated(tp, i) == 1;
        h.galatUnicode = FPDFText_HasUnicodeMapError(tp, i) == 1;
        FPDFText_GetCharOrigin(tp, i, &h.ox, &h.oy);
        FPDFText_GetMatrix(tp, i, &h.m);
        FS_RECTF r{};
        if (FPDFText_GetLooseCharBox(tp, i, &r)) h.kotak = dariRect(r);
        h.ukuran = static_cast<float>(FPDFText_GetFontSize(tp, i));
        unsigned int r8 = 0, g8 = 0, b8 = 0, a8 = 0;
        if (FPDFText_GetFillColor(tp, i, &r8, &g8, &b8, &a8)) h.warna = (a8 << 24) | (r8 << 16) | (g8 << 8) | b8;
        h.samar = h.objek != nullptr && FPDFTextObj_GetTextRenderMode(h.objek) == FPDF_TEXTRENDERMODE_INVISIBLE;
    }
    return hasil;
}

std::vector<FPDF_PAGEOBJECT> objekHalaman(FPDF_PAGE page) {
    std::vector<FPDF_PAGEOBJECT> hasil;
    const int n = FPDFPage_CountObjects(page);
    for (int i = 0; i < n; ++i) hasil.push_back(FPDFPage_GetObject(page, i));
    return hasil;
}

std::unordered_map<FPDF_PAGEOBJECT, int> petaIndeks(const std::vector<FPDF_PAGEOBJECT>& objek) {
    std::unordered_map<FPDF_PAGEOBJECT, int> peta;
    for (size_t i = 0; i < objek.size(); ++i) peta[objek[i]] = static_cast<int>(i);
    return peta;
}

std::string namaFont(FPDF_TEXTPAGE tp, int i) {
    char buf[256] = {0};
    int bendera = 0;
    const unsigned long n = FPDFText_GetFontInfo(tp, i, buf, sizeof(buf), &bendera);
    return (n > 0 && n <= sizeof(buf)) ? std::string(buf) : std::string();
}

// --- Potongan -----------------------------------------------------------------

// Arah tulis (satuan) dan tinggi huruf h di halaman.
struct Arah {
    double vx = 1, vy = 0;  // sepanjang baris
    double nx = 0, ny = 1;  // tegak lurus baris
};

Arah arahHuruf(const Huruf& h) {
    Arah a;
    const double p = std::hypot(h.m.a, h.m.b);
    if (p > 1e-6) {
        a.vx = h.m.a / p;
        a.vy = h.m.b / p;
    }
    a.nx = -a.vy;
    a.ny = a.vx;
    return a;
}

// Rentang kotak huruf diproyeksikan ke arah (x, y).
std::pair<double, double> proyeksi(const KotakPdf& k, double x, double y) {
    const double t[4] = {k.kiri * x + k.bawah * y, k.kanan * x + k.bawah * y, k.kiri * x + k.atas * y, k.kanan * x + k.atas * y};
    return {*std::min_element(t, t + 4), *std::max_element(t, t + 4)};
}

bool segaya(const Huruf& a, const Huruf& b) {
    if (a.samar != b.samar) return false;
    if (a.samar) {
        // Lapisan OCR: tiap kata objek sendiri, matriksnya direntangkan ke kotak katanya.
        // Sebaris = tinggi huruf mirip dan searah.
        const double ta = std::hypot(a.m.c, a.m.d), tb = std::hypot(b.m.c, b.m.d);
        return ta > 0 && tb > 0 && std::fabs(ta - tb) <= 0.25 * std::max(ta, tb) && a.m.a * b.m.a + a.m.b * b.m.b > 0;
    }
    if (a.font != b.font || a.warna != b.warna) return false;
    if (std::fabs(a.ukuran - b.ukuran) > 0.05f * std::max(a.ukuran, 1.f)) return false;
    const float s = std::max({std::fabs(a.m.a), std::fabs(a.m.b), std::fabs(a.m.c), std::fabs(a.m.d), 1e-3f});
    return std::fabs(a.m.a - b.m.a) <= 0.02f * s && std::fabs(a.m.b - b.m.b) <= 0.02f * s &&
           std::fabs(a.m.c - b.m.c) <= 0.02f * s && std::fabs(a.m.d - b.m.d) <= 0.02f * s;
}

double tinggiHuruf(const Huruf& h) {
    const Arah a = arahHuruf(h);
    const auto t = proyeksi(h.kotak, a.nx, a.ny);
    return std::max(t.second - t.first, 1.0);
}

// Huruf satu baris dengan huruf [acuan] (searah, garis dasar sama), urut sepanjang
// baris menurut posisinya, bukan urutan di aliran isi: teks hasil suntingan berada
// di ujung aliran isi tetapi tetap sebaris dengan tetangganya.
std::vector<int> sebaris(const std::vector<Huruf>& huruf, int acuan, double toleransi) {
    const Huruf& a = huruf[static_cast<size_t>(acuan)];
    const Arah ar = arahHuruf(a);
    const double tinggi = tinggiHuruf(a);
    const double dasar = a.ox * ar.nx + a.oy * ar.ny;
    std::vector<std::pair<double, int>> urut;
    for (size_t k = 0; k < huruf.size(); ++k) {
        const Huruf& h = huruf[k];
        if (!isi(h)) continue;
        const Arah ah = arahHuruf(h);
        if (ah.vx * ar.vx + ah.vy * ar.vy < 0.995) continue;
        if (std::fabs(h.ox * ar.nx + h.oy * ar.ny - dasar) > toleransi * tinggi) continue;
        urut.emplace_back(h.ox * ar.vx + h.oy * ar.vy, static_cast<int>(k));
    }
    std::sort(urut.begin(), urut.end());
    std::vector<int> hasil;
    for (const auto& u : urut) hasil.push_back(u.second);
    return hasil;
}

// Celah antara huruf [kiri] dan [kanan] sepanjang baris.
double celahAntara(const std::vector<Huruf>& huruf, int kiri, int kanan) {
    const Arah a = arahHuruf(huruf[static_cast<size_t>(kiri)]);
    const auto pa = proyeksi(huruf[static_cast<size_t>(kiri)].kotak, a.vx, a.vy);
    const auto pb = proyeksi(huruf[static_cast<size_t>(kanan)].kotak, a.vx, a.vy);
    return pb.first - pa.second;
}

// Dua huruf berurutan satu kata: bersebelahan di teks halaman (tanpa spasi di antaranya) dan rapat.
bool sekata(const std::vector<Huruf>& huruf, int kiri, int kanan, double tinggi) {
    return kanan == kiri + 1 && celahAntara(huruf, kiri, kanan) <= CELAH_KATA * tinggi;
}

std::vector<FPDF_WCHAR> teksPotongan(const std::vector<Huruf>& huruf, const std::vector<int>& potongan) {
    std::vector<FPDF_WCHAR> teks;
    if (potongan.empty()) return teks;
    const double tinggi = tinggiHuruf(huruf[static_cast<size_t>(potongan.front())]);
    for (size_t i = 0; i < potongan.size(); ++i) {
        if (i > 0 && !sekata(huruf, potongan[i - 1], potongan[i], tinggi)) teks.push_back(' ');
        tambahUtf16(teks, huruf[static_cast<size_t>(potongan[i])].kode);
    }
    return teks;
}

}  // namespace

Potongan potonganDi(FPDF_PAGE page, double x, double y) {
    Potongan p;
    FPDF_TEXTPAGE tp = FPDFText_LoadPage(page);
    if (tp == nullptr) return p;
    const std::vector<Huruf> huruf = bacaHuruf(tp);
    int i = FPDFText_GetCharIndexAtPos(tp, x, y, 4, 4);
    if (i < 0) i = FPDFText_GetCharIndexAtPos(tp, x, y, 12, 12);
    FPDFText_ClosePage(tp);
    const int n = static_cast<int>(huruf.size());
    if (i < 0 || i >= n) return p;
    // Ketukan di spasi: huruf terdekat di sebelahnya.
    if (!isi(huruf[static_cast<size_t>(i)])) {
        int j = -1;
        for (int d = 1; d <= 3 && j < 0; ++d) {
            if (i + d < n && isi(huruf[static_cast<size_t>(i + d)])) j = i + d;
            else if (i - d >= 0 && isi(huruf[static_cast<size_t>(i - d)])) j = i - d;
        }
        if (j < 0) return p;
        i = j;
    }
    const Huruf& acuan = huruf[static_cast<size_t>(i)];
    const double tinggi = tinggiHuruf(acuan);
    const std::vector<int> baris = sebaris(huruf, i, 0.3);
    const auto pos = std::find(baris.begin(), baris.end(), i) - baris.begin();
    auto cocok = [&](int kiri, int kanan, int k) {
        if (!segaya(acuan, huruf[static_cast<size_t>(k)])) return false;
        const double celah = celahAntara(huruf, kiri, kanan);
        return celah <= CELAH_EM * tinggi && celah >= -0.6 * tinggi;
    };
    auto kiri = pos, kanan = pos;
    while (kanan + 1 < static_cast<long>(baris.size()) && kanan - kiri < MAKS_HURUF &&
           cocok(baris[static_cast<size_t>(kanan)], baris[static_cast<size_t>(kanan + 1)], baris[static_cast<size_t>(kanan + 1)])) {
        ++kanan;
    }
    while (kiri > 0 && kanan - kiri < MAKS_HURUF &&
           cocok(baris[static_cast<size_t>(kiri - 1)], baris[static_cast<size_t>(kiri)], baris[static_cast<size_t>(kiri - 1)])) {
        --kiri;
    }

    std::unordered_set<FPDF_PAGEOBJECT> atas;
    for (FPDF_PAGEOBJECT o : objekHalaman(page)) atas.insert(o);
    p.galat = SUNTING_OK;
    p.gambar = acuan.samar;
    p.huruf.assign(baris.begin() + kiri, baris.begin() + kanan + 1);
    p.ukuran = static_cast<float>(tinggi);
    p.teks = teksPotongan(huruf, p.huruf);
    bool pertama = true;
    for (int k : p.huruf) {
        const Huruf& h = huruf[static_cast<size_t>(k)];
        gabung(p.kotak, h.kotak, pertama);
        pertama = false;
        // Huruf di dalam form XObject tak bisa dicabut; huruf tanpa Unicode tak bisa ditulis ulang.
        if (!atas.count(h.objek) || tanpaUnicode(h.kode) || h.galatUnicode) p.galat = SUNTING_TAK_BISA;
    }
        return p;
}

namespace {

// --- Font teks baru -----------------------------------------------------------

bool winAnsi(unsigned int u) {
    if ((u >= 0x20 && u <= 0x7E) || (u >= 0xA0 && u <= 0xFF)) return true;
    static const unsigned int tambahan[] = {0x20AC, 0x201A, 0x0192, 0x201E, 0x2026, 0x2020, 0x2021, 0x02C6, 0x2030,
                                            0x0160, 0x2039, 0x0152, 0x017D, 0x2018, 0x2019, 0x201C, 0x201D, 0x2022,
                                            0x2013, 0x2014, 0x02DC, 0x2122, 0x0161, 0x203A, 0x0153, 0x017E, 0x0178};
    return std::find(std::begin(tambahan), std::end(tambahan), u) != std::end(tambahan);
}

bool berisi(const std::string& s, const char* kata) {
    return s.find(kata) != std::string::npos;
}

// Font standar yang paling mirip (keluarga + tebal/miring) untuk font [f].
std::string fontStandar(FPDF_FONT f) {
    std::string nama;
    if (f != nullptr) {
        char buf[256] = {0};
        const size_t n = FPDFFont_GetBaseFontName(f, buf, sizeof(buf));
        if (n > 0 && n <= sizeof(buf)) nama = buf;
    }
    const size_t plus = nama.find('+');
    if (plus != std::string::npos && plus < 8) nama = nama.substr(plus + 1);
    for (char& c : nama) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    const int bendera = f != nullptr ? FPDFFont_GetFlags(f) : 0;
    const int berat = f != nullptr ? FPDFFont_GetWeight(f) : -1;
    int sudut = 0;
    if (f != nullptr) FPDFFont_GetItalicAngle(f, &sudut);
    const bool tetap = (bendera > 0 && (bendera & 1)) || berisi(nama, "courier") || berisi(nama, "mono") || berisi(nama, "consol");
    bool serif = (bendera > 0 && (bendera & 2)) || berisi(nama, "times") || berisi(nama, "serif") || berisi(nama, "georgia") ||
                 berisi(nama, "cambria") || berisi(nama, "garamond") || berisi(nama, "roman") || berisi(nama, "palatino") ||
                 berisi(nama, "bookman") || berisi(nama, "antiqua");
    if (berisi(nama, "sans")) serif = false;
    const bool tebal = berat >= 600 || berisi(nama, "bold") || berisi(nama, "black") || berisi(nama, "heavy") ||
                       berisi(nama, "semibold") || berisi(nama, "demi") || (bendera > 0 && (bendera & (1 << 18)));
    const bool miring = sudut != 0 || (bendera > 0 && (bendera & 64)) || berisi(nama, "italic") || berisi(nama, "oblique");
    if (tetap) return std::string("Courier") + (tebal && miring ? "-BoldOblique" : tebal ? "-Bold" : miring ? "-Oblique" : "");
    if (serif) return tebal && miring ? "Times-BoldItalic" : tebal ? "Times-Bold" : miring ? "Times-Italic" : "Times-Roman";
    return std::string("Helvetica") + (tebal && miring ? "-BoldOblique" : tebal ? "-Bold" : miring ? "-Oblique" : "");
}

// Cara menulis teks baru, dari yang paling setia ke yang paling aman.
enum class Cara { ASLI_SATU, ASLI_KATA, ASLI_HURUF, STANDAR_SATU, STANDAR_HURUF };

bool caraAsli(Cara c) {
    return c == Cara::ASLI_SATU || c == Cara::ASLI_KATA || c == Cara::ASLI_HURUF;
}

bool caraHuruf(Cara c) {
    return c == Cara::ASLI_HURUF || c == Cara::STANDAR_HURUF;
}

// Gaya teks tambahan (bukan pengganti teks yang ada).
struct Gaya {
    FS_MATRIX m{1, 0, 0, 1, 0, 0};  // arah teks + titik awal garis dasar (e, f)
    float ukuran = 12;
};

struct Rencana {
    std::vector<int> ganti;  // objek lain (indeks urutan halaman dimuat) yang ditulis ulang per huruf
    Cara cara = Cara::STANDAR_SATU;
    bool spasiFont = true;   // font punya glif spasi (lebarnya bisa dipakai)
    bool gambar = false;     // potongan = lapisan OCR: teks lama ditutup, teks baru ditulis tampak
};

bool namaTanda(FPDF_PAGEOBJECTMARK t, const char* dicari) {
    FPDF_WCHAR nama[32] = {0};
    unsigned long panjang = 0;
    if (t == nullptr || !FPDFPageObjMark_GetName(t, nama, sizeof(nama), &panjang)) return false;
    std::string s;
    for (size_t k = 0; k < sizeof(nama) / sizeof(nama[0]) && nama[k] != 0; ++k) s.push_back(static_cast<char>(nama[k]));
    return s == dicari;
}

// Tanda isi bernama [dicari] pada objek, atau null.
FPDF_PAGEOBJECTMARK cariTanda(FPDF_PAGEOBJECT o, const char* dicari) {
    const int n = FPDFPageObj_CountMarks(o);
    for (int i = 0; i < n; ++i) {
        FPDF_PAGEOBJECTMARK t = FPDFPageObj_GetMark(o, static_cast<unsigned long>(i));
        if (namaTanda(t, dicari)) return t;
    }
    return nullptr;
}

// Tanda suntingan pada objek: (id, peran), atau (0, 0) bila tak bertanda.
std::pair<int, int> bacaTanda(FPDF_PAGEOBJECT o) {
    FPDF_PAGEOBJECTMARK t = cariTanda(o, TANDA);
    if (t == nullptr) return {0, 0};
    int id = 0, peran = 0;
    FPDFPageObjMark_GetParamIntValue(t, "id", &id);
    FPDFPageObjMark_GetParamIntValue(t, "peran", &peran);
    return {id, peran};
}

// Huruf yang dikembalikan saat suntingan [id] diurungkan diberi tanda kedua ini (tanda
// suntingannya sendiri tetap tanda aslinya), supaya bisa dicabut lagi saat diulang.
constexpr char TANDA_KEMBALI[] = "LarkKembali";

int idKembali(FPDF_PAGEOBJECT o) {
    FPDF_PAGEOBJECTMARK t = cariTanda(o, TANDA_KEMBALI);
    int id = 0;
    if (t != nullptr) FPDFPageObjMark_GetParamIntValue(t, "id", &id);
    return id;
}

void beriTanda(FPDF_DOCUMENT doc, FPDF_PAGEOBJECT o, std::pair<int, int> tanda) {
    if (tanda.first == 0) return;
    FPDF_PAGEOBJECTMARK t = FPDFPageObj_AddMark(o, TANDA);
    if (t == nullptr) return;
    FPDFPageObjMark_SetIntParam(doc, o, t, "id", tanda.first);
    FPDFPageObjMark_SetIntParam(doc, o, t, "peran", tanda.second);
}

void salinGaya(FPDF_PAGEOBJECT asal, FPDF_PAGEOBJECT t) {
    unsigned int r = 0, g = 0, b = 0, a = 255;
    if (FPDFPageObj_GetFillColor(asal, &r, &g, &b, &a)) FPDFPageObj_SetFillColor(t, r, g, b, a);
    if (FPDFPageObj_GetStrokeColor(asal, &r, &g, &b, &a)) FPDFPageObj_SetStrokeColor(t, r, g, b, a);
    float tebal = 0;
    if (FPDFPageObj_GetStrokeWidth(asal, &tebal)) FPDFPageObj_SetStrokeWidth(t, tebal);
    const FPDF_TEXT_RENDERMODE mode = FPDFTextObj_GetTextRenderMode(asal);
    if (mode != FPDF_TEXTRENDERMODE_UNKNOWN) FPDFTextObj_SetTextRenderMode(t, mode);
}

constexpr std::pair<int, int> TANDA_ASAL{-1, -1};

// Satu huruf objek [asal] ditulis ulang di (ox, oy). Tandanya: [tanda], atau tanda objek asal (bila ada).
FPDF_PAGEOBJECT salinHuruf(FPDF_DOCUMENT doc, FPDF_PAGEOBJECT asal, unsigned int kode, double ox, double oy, const FS_MATRIX& m,
                           std::pair<int, int> tanda = TANDA_ASAL) {
    float ukuran = 0;
    FPDF_FONT font = FPDFTextObj_GetFont(asal);
    if (font == nullptr || !FPDFTextObj_GetFontSize(asal, &ukuran) || ukuran <= 0) return nullptr;
    FPDF_PAGEOBJECT t = FPDFPageObj_CreateTextObj(doc, font, ukuran);
    if (t == nullptr) return nullptr;
    std::vector<FPDF_WCHAR> s;
    tambahUtf16(s, kode);
    s.push_back(0);
    if (!FPDFText_SetText(t, s.data())) {
        FPDFPageObj_Destroy(t);
        return nullptr;
    }
    const FS_MATRIX posisi{m.a, m.b, m.c, m.d, static_cast<float>(ox), static_cast<float>(oy)};
    FPDFPageObj_SetMatrix(t, &posisi);
    salinGaya(asal, t);
    beriTanda(doc, t, tanda.first < 0 ? bacaTanda(asal) : tanda);
    return t;
}

float lebarHuruf(FPDF_FONT font, unsigned int kode, float ukuran) {
    float w = 0;
    if (FPDFFont_GetGlyphWidth(font, kode, ukuran, &w) && w >= 0 && w < ukuran * 4) return w;
    return ukuran * 0.5f;
}

struct Terapan {
    int galat = SUNTING_OK;
    unsigned int huruf = 0;
    bool tetap = false;                    // teks baru sama dengan yang lama
    std::vector<FPDF_PAGEOBJECT> dicabut;  // objek asli yang dicabut (milik pemanggil)
    std::vector<FPDF_PAGEOBJECT> baru;     // teks baru (di halaman)
    std::vector<std::vector<FPDF_WCHAR>> harapan;
    int dibangun = 0;
    std::vector<KotakPdf> topeng;          // area yang memang berubah
    std::vector<Suntingan::HurufAsal> diganti;
    // Edit gambar: gambar asli yang dicabut (GANTI/HAPUS; milik pemanggil) dan letak aslinya.
    FPDF_PAGEOBJECT gambarAsal = nullptr;
    FS_MATRIX mAsal{1, 0, 0, 1, 0, 0};
};

// Kata dalam potongan: huruf berurutan tanpa spasi.
struct Kata {
    std::vector<int> huruf;  // indeks huruf halaman
    std::vector<unsigned int> teks;
};

// Potongan lama dibanding teks baru per kata. Hanya kata yang berubah yang ditulis
// ulang; kata yang sama di depan tetap di tempatnya, yang di belakang (dan sisa
// baris) digeser sebesar selisih panjangnya.
struct Beda {
    std::vector<Kata> lama;
    std::vector<std::vector<unsigned int>> baru;
    size_t samaDepan = 0;
    size_t samaBelakang = 0;
    int acuan = -1;      // huruf acuan gaya teks baru (font, ukuran, warna, arah)
    bool tetap = false;  // tak ada yang berubah
    size_t ujungLama() const { return lama.size() - samaBelakang; }
    size_t ujungBaru() const { return baru.size() - samaBelakang; }
};

std::vector<std::vector<unsigned int>> pecahKata(const std::vector<unsigned int>& kode) {
    std::vector<std::vector<unsigned int>> hasil;
    bool mulai = true;
    for (unsigned int c : kode) {
        if (spasi(c)) {
            mulai = true;
            continue;
        }
        if (mulai) hasil.emplace_back();
        mulai = false;
        hasil.back().push_back(c);
    }
    return hasil;
}

Beda hitungBeda(const std::vector<Huruf>& huruf, const std::vector<int>& potongan, const std::vector<unsigned int>& kode) {
    Beda b;
    const double tinggi = potongan.empty() ? 1 : tinggiHuruf(huruf[static_cast<size_t>(potongan.front())]);
    for (size_t i = 0; i < potongan.size(); ++i) {
        if (i == 0 || !sekata(huruf, potongan[i - 1], potongan[i], tinggi)) b.lama.emplace_back();
        b.lama.back().huruf.push_back(potongan[i]);
        b.lama.back().teks.push_back(huruf[static_cast<size_t>(potongan[i])].kode);
    }
    b.baru = pecahKata(kode);
    while (b.samaDepan < b.lama.size() && b.samaDepan < b.baru.size() && b.lama[b.samaDepan].teks == b.baru[b.samaDepan]) {
        ++b.samaDepan;
    }
    while (b.samaBelakang < b.lama.size() - b.samaDepan && b.samaBelakang < b.baru.size() - b.samaDepan &&
           b.lama[b.lama.size() - 1 - b.samaBelakang].teks == b.baru[b.baru.size() - 1 - b.samaBelakang]) {
        ++b.samaBelakang;
    }
    b.tetap = b.lama.size() == b.baru.size() && b.samaDepan + b.samaBelakang == b.lama.size();
    if (b.lama.empty()) return b;
    if (b.samaDepan < b.ujungLama()) b.acuan = b.lama[b.samaDepan].huruf.front();
    else if (b.samaDepan > 0) b.acuan = b.lama[b.samaDepan - 1].huruf.back();
    else b.acuan = b.lama.front().huruf.front();
    return b;
}

KotakPdf geserKotak(const KotakPdf& k, double dx, double dy) {
    return {static_cast<float>(k.kiri + dx), static_cast<float>(k.bawah + dy), static_cast<float>(k.kanan + dx),
            static_cast<float>(k.atas + dy)};
}

struct Warna {
    unsigned int r = 0, g = 0, b = 0;
};

// Teks yang tampak di gambar halaman pindaian, untuk ditutup dan ditulis ulang.
struct Tinta {
    bool ada = false;
    KotakPdf tutup;                 // kotak penutup (koordinat halaman)
    float ukuran = 0;               // ukuran huruf teks baru (poin)
    FS_MATRIX m{1, 0, 0, 1, 0, 0};  // arah teks (satuan) + titik awal garis dasar
    Warna latar{255, 255, 255}, teks{0, 0, 0};
    float skala = 1;                // piksel per poin gambar yang diperiksa
    double lebarPx = 0;             // lebar tinta (piksel)
    double kepadatan = 0;           // pecahan piksel bertinta di kotak tinta: tebal tipisnya huruf
};

// [perkiraan] = gabungan kotak longgar huruf lapisan OCR (setinggi baris). Kotak OCR bisa
// meleset beberapa poin, jadi tepi teks dicari dari pikselnya: kolom bertinta diteruskan
// ke kiri/kanan sampai bertemu celah selebar spasi. [atas]/[bawah] = tinggi huruf di
// atas/bawah garis dasar (em) menurut huruf teks lama. Teks pindaian selalu mendatar di
// layar (OCR membaca gambar halaman yang dirender), jadi pencarian di ruang perangkat.
Tinta cariTinta(FPDF_PAGE page, const KotakPdf& perkiraan, double atas, double bawah) {
    Tinta t;
    const float lw = FPDF_GetPageWidthF(page), lh = FPDF_GetPageHeightF(page);
    if (lw <= 0 || lh <= 0) return t;
    float s = 2.f;
    if (std::max(lw, lh) * s > 2400) s = 2400 / std::max(lw, lh);
    const int w = std::max(1, static_cast<int>(std::lround(lw * s))), h = std::max(1, static_cast<int>(std::lround(lh * s)));
    FPDF_BITMAP bmp = FPDFBitmap_Create(w, h, 0);
    if (bmp == nullptr) return t;
    FPDFBitmap_FillRect(bmp, 0, 0, w, h, 0xFFFFFFFF);
    FPDF_RenderPageBitmap(bmp, page, 0, 0, w, h, 0, 0);
    const auto* px = static_cast<const uint8_t*>(FPDFBitmap_GetBuffer(bmp));
    const int stride = FPDFBitmap_GetStride(bmp);
    auto titik = [&](int x, int y) { return px + static_cast<size_t>(y) * static_cast<size_t>(stride) + static_cast<size_t>(x) * 4; };
    int x0 = 0, y0 = 0, x1 = 0, y1 = 0;
    FPDF_PageToDevice(page, 0, 0, w, h, 0, perkiraan.kiri, perkiraan.bawah, &x0, &y0);
    FPDF_PageToDevice(page, 0, 0, w, h, 0, perkiraan.kanan, perkiraan.atas, &x1, &y1);
    if (x0 > x1) std::swap(x0, x1);
    if (y0 > y1) std::swap(y0, y1);
    x0 = std::clamp(x0, 0, w - 1);
    x1 = std::clamp(x1, 0, w - 1);
    y0 = std::clamp(y0, 0, h - 1);
    y1 = std::clamp(y1, 0, h - 1);
    if (x1 - x0 < 2 || y1 - y0 < 2) {
        FPDFBitmap_Destroy(bmp);
        return t;
    }
    auto median = [](std::vector<int>& v) {
        std::nth_element(v.begin(), v.begin() + static_cast<long>(v.size() / 2), v.end());
        return static_cast<unsigned int>(v[v.size() / 2]);
    };
    // Latar: cincin di sekeliling perkiraan.
    std::vector<int> cr, cg, cb;
    const int m = std::max(2, (y1 - y0) / 4);
    for (int y = std::max(0, y0 - m); y < std::min(h, y1 + m); ++y) {
        for (int x = std::max(0, x0 - m); x < std::min(w, x1 + m); ++x) {
            if (x >= x0 && x <= x1 && y >= y0 && y <= y1) continue;
            const uint8_t* q = titik(x, y);
            cb.push_back(q[0]);
            cg.push_back(q[1]);
            cr.push_back(q[2]);
        }
    }
    if (!cr.empty()) t.latar = {median(cr), median(cg), median(cb)};
    auto bertinta = [&](int x, int y) {
        const uint8_t* q = titik(x, y);
        return std::abs(q[2] - static_cast<int>(t.latar.r)) + std::abs(q[1] - static_cast<int>(t.latar.g)) +
                   std::abs(q[0] - static_cast<int>(t.latar.b)) > 120;
    };
    auto kolom = [&](int x) {
        for (int y = y0; y <= y1; ++y) {
            if (bertinta(x, y)) return true;
        }
        return false;
    };
    int kiri = -1, kanan = -1;
    for (int x = x0; x <= x1; ++x) {
        if (!kolom(x)) continue;
        if (kiri < 0) kiri = x;
        kanan = x;
    }
    if (kiri < 0) {
        FPDFBitmap_Destroy(bmp);
        return t;
    }
    const int celah = std::max(2, static_cast<int>((y1 - y0) * 0.12));
    for (int x = kiri - 1, kosong = 0; x >= 0 && kosong <= celah; --x) {
        if (kolom(x)) {
            kiri = x;
            kosong = 0;
        } else {
            ++kosong;
        }
    }
    for (int x = kanan + 1, kosong = 0; x < w && kosong <= celah; ++x) {
        if (kolom(x)) {
            kanan = x;
            kosong = 0;
        } else {
            ++kosong;
        }
    }
    int atasPx = -1, bawahPx = -1;
    // Warna teks: dari piksel paling kontras saja; tepi huruf yang setengah tercampur latar
    // membuat warnanya pudar (abu-abu) bila ikut dihitung.
    struct Piksel {
        int beda;
        uint8_t r, g, b;
    };
    std::vector<Piksel> tintaPx;
    for (int y = y0; y <= y1; ++y) {
        for (int x = kiri; x <= kanan; ++x) {
            if (!bertinta(x, y)) continue;
            if (atasPx < 0) atasPx = y;
            bawahPx = y;
            const uint8_t* q = titik(x, y);
            const int beda = std::abs(q[2] - static_cast<int>(t.latar.r)) + std::abs(q[1] - static_cast<int>(t.latar.g)) +
                             std::abs(q[0] - static_cast<int>(t.latar.b));
            tintaPx.push_back({beda, q[2], q[1], q[0]});
        }
    }
    const size_t inti = std::max<size_t>(1, tintaPx.size() * 2 / 5);
    std::nth_element(tintaPx.begin(), tintaPx.begin() + static_cast<long>(inti - 1), tintaPx.end(),
                     [](const Piksel& a, const Piksel& b) { return a.beda > b.beda; });
    cr.clear();
    cg.clear();
    cb.clear();
    for (size_t i = 0; i < inti; ++i) {
        cr.push_back(tintaPx[i].r);
        cg.push_back(tintaPx[i].g);
        cb.push_back(tintaPx[i].b);
    }
    t.teks = {median(cr), median(cg), median(cb)};
    t.skala = s;
    t.lebarPx = kanan - kiri + 1;
    // Tebal huruf diukur pada ambang 50% kontras: tepi huruf yang kabur (JPEG, pindaian)
    // tak ikut menebalkan, dan sebanding dengan contoh tajam yang diukur pada 50% juga.
    const int kontras = std::abs(static_cast<int>(t.teks.r) - static_cast<int>(t.latar.r)) +
                        std::abs(static_cast<int>(t.teks.g) - static_cast<int>(t.latar.g)) +
                        std::abs(static_cast<int>(t.teks.b) - static_cast<int>(t.latar.b));
    long inti50 = 0;
    for (const Piksel& p : tintaPx) {
        if (p.beda * 2 >= kontras) ++inti50;
    }
    t.kepadatan = static_cast<double>(inti50) / (static_cast<double>(kanan - kiri + 1) * (bawahPx - atasPx + 1));
    FPDFBitmap_Destroy(bmp);

    auto keHalaman = [&](int x, int y) {
        double hx = 0, hy = 0;
        FPDF_DeviceToPage(page, 0, 0, w, h, 0, x, y, &hx, &hy);
        return std::pair<double, double>{hx, hy};
    };
    const int pad = 2;
    const auto a = keHalaman(kiri - pad, atasPx - pad), b = keHalaman(kanan + 1 + pad, bawahPx + 1 + pad);
    t.tutup = {static_cast<float>(std::min(a.first, b.first)), static_cast<float>(std::min(a.second, b.second)),
               static_cast<float>(std::max(a.first, b.first)), static_cast<float>(std::max(a.second, b.second))};
    const auto dasar = keHalaman(kiri, bawahPx + 1), puncak = keHalaman(kiri, atasPx), kanan100 = keHalaman(kiri + 100, bawahPx + 1);
    const double tinggi = std::hypot(puncak.first - dasar.first, puncak.second - dasar.second);
    double ux = kanan100.first - dasar.first, uy = kanan100.second - dasar.second, wx = puncak.first - dasar.first,
           wy = puncak.second - dasar.second;
    const double pu = std::hypot(ux, uy), pw = std::hypot(wx, wy);
    if (tinggi <= 0 || pu <= 0 || pw <= 0) return t;
    ux /= pu;
    uy /= pu;
    wx /= pw;
    wy /= pw;
    t.ukuran = static_cast<float>(std::clamp(tinggi / (atas + bawah), 3.0, 300.0));
    const double turun = bawah * t.ukuran;
    t.m = {static_cast<float>(ux), static_cast<float>(uy), static_cast<float>(wx), static_cast<float>(wy),
           static_cast<float>(dasar.first + wx * turun), static_cast<float>(dasar.second + wy * turun)};
    t.ada = true;
    return t;
}

// Lebar (piksel) dan kepadatan tinta [teks] bila ditulis dengan [font] pada [skala] piksel/poin.
std::pair<double, double> ukurTeks(FPDF_DOCUMENT doc, FPDF_FONT font, float ukuran, const std::vector<FPDF_WCHAR>& teks, float skala) {
    std::pair<double, double> hasil{0, 0};
    FPDF_PAGEOBJECT o = FPDFPageObj_CreateTextObj(doc, font, ukuran);
    if (o == nullptr) return hasil;
    std::vector<FPDF_WCHAR> sz = teks;
    sz.push_back(0);
    FPDF_BITMAP b = FPDFText_SetText(o, sz.data()) ? FPDFTextObj_GetRenderedBitmap(doc, nullptr, o, skala) : nullptr;
    if (b != nullptr) {
        const int w = FPDFBitmap_GetWidth(b), h = FPDFBitmap_GetHeight(b), stride = FPDFBitmap_GetStride(b);
        const int format = FPDFBitmap_GetFormat(b);
        const auto* px = static_cast<const uint8_t*>(FPDFBitmap_GetBuffer(b));
        int kiri = w, kanan = -1, atas = h, bawah = -1;
        long n = 0;
        for (int y = 0; px != nullptr && y < h; ++y) {
            for (int x = 0; x < w; ++x) {
                const uint8_t* q = px + static_cast<size_t>(y) * static_cast<size_t>(stride) + static_cast<size_t>(x) * 4;
                const bool tinta = format == FPDFBitmap_BGRA ? q[3] >= 128 : (q[0] + q[1] + q[2]) < 3 * 128;
                if (!tinta) continue;
                ++n;
                kiri = std::min(kiri, x);
                kanan = std::max(kanan, x);
                atas = std::min(atas, y);
                bawah = std::max(bawah, y);
            }
        }
        if (kanan >= kiri && bawah >= atas) {
            hasil.first = kanan - kiri + 1;
            hasil.second = static_cast<double>(n) / (static_cast<double>(kanan - kiri + 1) * (bawah - atas + 1));
        }
        FPDFBitmap_Destroy(b);
    }
    FPDFPageObj_Destroy(o);
    return hasil;
}

// Lapisan OCR (teks tak terlihat di atas gambar pindaian): yang tampak adalah gambarnya.
// Teks lama ditutup kotak sewarna latar, teks baru ditulis tampak di atasnya dengan warna
// dan tinggi huruf dari gambar, dan lapisan OCR kata-kata itu dibuang.
Terapan terapkanGambar(FPDF_DOCUMENT doc, FPDF_PAGE page, const std::vector<FPDF_PAGEOBJECT>& objek,
                       const std::unordered_map<FPDF_PAGEOBJECT, int>& peta, const std::vector<Huruf>& huruf,
                       const std::vector<int>& potongan, const Rencana& r, const std::vector<unsigned int>& kode, int id) {
    Terapan t;
    std::unordered_set<FPDF_PAGEOBJECT> kata, dicabut;
    for (int k : potongan) kata.insert(huruf[static_cast<size_t>(k)].objek);
    dicabut = kata;
    for (int i : r.ganti) {
        if (i >= 0 && i < static_cast<int>(objek.size())) dicabut.insert(objek[static_cast<size_t>(i)]);
    }
    for (FPDF_PAGEOBJECT o : dicabut) {
        if (!peta.count(o) || FPDFPageObj_GetType(o) != FPDF_PAGEOBJ_TEXT) {
            t.galat = SUNTING_TAK_BISA;
            return t;
        }
    }
    // Tinggi huruf teks lama: huruf besar/berkepala (0,72 em) atau huruf kecil saja (0,52 em),
    // ditambah ekor huruf (0,21 em) bila ada.
    KotakPdf kira;
    bool pertama = true, kepala = false, ekor = false;
    for (int k : potongan) {
        const Huruf& h = huruf[static_cast<size_t>(k)];
        gabung(kira, h.kotak, pertama);
        pertama = false;
        const unsigned int c = h.kode;
        if (c < 0x80 && std::strchr("gjpqyQ,;()[]{}|", static_cast<int>(c)) != nullptr) ekor = true;
        if (!(c >= 'a' && c <= 'z') || std::strchr("bdfhiklt", static_cast<int>(c)) != nullptr) kepala = true;
    }
    const Tinta tinta = cariTinta(page, kira, kepala ? 0.72 : 0.52, ekor ? 0.21 : 0.0);
    if (!tinta.ada) {
        t.galat = SUNTING_TAK_BISA;  // tak ada teks yang tampak di gambar
        return t;
    }

    std::vector<FPDF_PAGEOBJECT> bangun;
    auto batal = [&](int galat) {
        for (FPDF_PAGEOBJECT o : bangun) FPDFPageObj_Destroy(o);
        for (FPDF_PAGEOBJECT o : t.baru) FPDFPageObj_Destroy(o);
        bangun.clear();
        t.baru.clear();
        t.diganti.clear();
        t.galat = galat;
    };
    for (size_t k = 0; k < huruf.size(); ++k) {
        const Huruf& h = huruf[k];
        if (h.objek == nullptr || !dicabut.count(h.objek) || h.buatan || spasi(h.kode)) continue;
        if (kata.count(h.objek)) {
            t.diganti.push_back({h.objek, h.kode, h.ox, h.oy, h.m});
            continue;
        }
        FPDF_PAGEOBJECT o = tanpaUnicode(h.kode) || h.galatUnicode ? nullptr : salinHuruf(doc, h.objek, h.kode, h.ox, h.oy, h.m);
        if (o == nullptr) {
            batal(SUNTING_TAK_BISA);
            return t;
        }
        bangun.push_back(o);
    }

    const KotakPdf& k = tinta.tutup;
    FPDF_PAGEOBJECT kotak = FPDFPageObj_CreateNewRect(k.kiri, k.bawah, k.kanan - k.kiri, k.atas - k.bawah);
    if (kotak == nullptr) {
        batal(SUNTING_GAGAL);
        return t;
    }
    FPDFPageObj_SetFillColor(kotak, tinta.latar.r, tinta.latar.g, tinta.latar.b, 255);
    FPDFPath_SetDrawMode(kotak, FPDF_FILLMODE_WINDING, 0);
    beriTanda(doc, kotak, {id, PERAN_BARU});

    // Tebal tipis huruf ditiru: teks lama ditulis contoh dengan Helvetica dan Helvetica-Bold,
    // dipilih yang kepadatan tintanya paling dekat dengan gambar. Lebar huruf disamakan dengan
    // meregangkan/merapatkan teks (font gambar tak diketahui; Calibri lebih sempit dari Helvetica).
    const std::vector<FPDF_WCHAR> lama = teksPotongan(huruf, potongan);
    FPDF_FONT biasa = FPDFText_LoadStandardFont(doc, "Helvetica");
    FPDF_FONT tebal = FPDFText_LoadStandardFont(doc, "Helvetica-Bold");
    const auto ukurBiasa = biasa != nullptr ? ukurTeks(doc, biasa, tinta.ukuran, lama, tinta.skala) : std::pair<double, double>{0, 0};
    const auto ukurTebal = tebal != nullptr ? ukurTeks(doc, tebal, tinta.ukuran, lama, tinta.skala) : std::pair<double, double>{0, 0};
    // Tebal hanya bila tinta gambar jelas lebih dekat ke contoh tebal (condong ke huruf biasa).
    const bool pilihTebal = ukurBiasa.first > 0 && ukurTebal.first > 0 &&
                            tinta.kepadatan > ukurBiasa.second + 0.6 * (ukurTebal.second - ukurBiasa.second);
    FPDF_FONT font = pilihTebal ? tebal : biasa;
    if (font == tebal && biasa != nullptr) FPDFFont_Close(biasa);
    if (font == biasa && tebal != nullptr) FPDFFont_Close(tebal);
    const double lebarContoh = pilihTebal ? ukurTebal.first : ukurBiasa.first;
    const double regang = lebarContoh > 0 ? std::clamp(tinta.lebarPx / lebarContoh, 0.7, 1.4) : 1.0;
    if (font == nullptr) {
        FPDFPageObj_Destroy(kotak);
        batal(SUNTING_GAGAL);
        return t;
    }
    struct Bagian {
        std::vector<FPDF_WCHAR> teks;
        double x;
    };
    std::vector<Bagian> bagian;
    double x = 0;
    for (unsigned int c : kode) {
        if (caraHuruf(r.cara)) {
            if (!spasi(c)) {
                bagian.push_back({{}, x});
                tambahUtf16(bagian.back().teks, c);
            }
        } else {
            if (bagian.empty()) bagian.push_back({{}, 0});
            tambahUtf16(bagian.back().teks, c);
        }
        x += lebarHuruf(font, c, tinta.ukuran) * regang;
    }
    // Tinta huruf pertama mulai sedikit di kanan titik asalnya (ruang kiri glif): geser balik
    // supaya tepi kiri teks baru tepat di tepi kiri tinta lama.
    double kiriGlif = 0;
    if (!bagian.empty()) {
        FPDF_PAGEOBJECT contoh = FPDFPageObj_CreateTextObj(doc, font, tinta.ukuran);
        std::vector<FPDF_WCHAR> sz = bagian.front().teks;
        sz.push_back(0);
        float l = 0, b = 0, rr = 0, a = 0;
        if (contoh != nullptr && FPDFText_SetText(contoh, sz.data()) && FPDFPageObj_GetBounds(contoh, &l, &b, &rr, &a)) {
            kiriGlif = std::clamp(static_cast<double>(l), 0.0, 0.3 * tinta.ukuran) * regang;
        }
        if (contoh != nullptr) FPDFPageObj_Destroy(contoh);
    }
    const FS_MATRIX& m0 = tinta.m;
    const FS_MATRIX mm{static_cast<float>(m0.a * regang), static_cast<float>(m0.b * regang), m0.c, m0.d,
                       static_cast<float>(m0.e - kiriGlif * m0.a), static_cast<float>(m0.f - kiriGlif * m0.b)};
    for (const Bagian& bg : bagian) {
        FPDF_PAGEOBJECT o = FPDFPageObj_CreateTextObj(doc, font, tinta.ukuran);
        std::vector<FPDF_WCHAR> sz = bg.teks;
        sz.push_back(0);
        if (o == nullptr || !FPDFText_SetText(o, sz.data())) {
            if (o != nullptr) FPDFPageObj_Destroy(o);
            FPDFPageObj_Destroy(kotak);
            FPDFFont_Close(font);
            const std::vector<unsigned int> kk = keKode(bg.teks);
            batal(SUNTING_HURUF);
            t.huruf = kk.empty() ? 0 : kk.front();
            return t;
        }
        const FS_MATRIX posisi{mm.a, mm.b, mm.c, mm.d, static_cast<float>(mm.e + bg.x * m0.a), static_cast<float>(mm.f + bg.x * m0.b)};
        FPDFPageObj_SetMatrix(o, &posisi);
        FPDFPageObj_SetFillColor(o, tinta.teks.r, tinta.teks.g, tinta.teks.b, 255);
        beriTanda(doc, o, {id, PERAN_BARU});
        t.baru.push_back(o);
        t.harapan.push_back(bg.teks);
    }
    FPDFFont_Close(font);

    for (FPDF_PAGEOBJECT o : objek) {
        if (!dicabut.count(o)) continue;
        if (!FPDFPage_RemoveObject(page, o)) {
            for (FPDF_PAGEOBJECT d : t.dicabut) FPDFPage_InsertObject(page, d);
            t.dicabut.clear();
            FPDFPageObj_Destroy(kotak);
            batal(SUNTING_GAGAL);
            return t;
        }
        t.dicabut.push_back(o);
    }
    for (FPDF_PAGEOBJECT o : bangun) FPDFPage_InsertObject(page, o);
    FPDFPage_InsertObject(page, kotak);
    t.topeng.push_back(k);
    for (FPDF_PAGEOBJECT o : t.baru) {
        FPDFPage_InsertObject(page, o);
        float l = 0, bb = 0, rr = 0, a = 0;
        if (FPDFPageObj_GetBounds(o, &l, &bb, &rr, &a)) t.topeng.push_back({l, bb, rr, a});
    }
    t.dibangun = static_cast<int>(bangun.size());
    return t;
}

// Terapkan rencana pada [page] (belum ditulis ke aliran isi). awal < 0 = teks tambahan dengan [tambah].
Terapan terapkan(FPDF_DOCUMENT doc, FPDF_PAGE page, const std::vector<int>& potongan, const Rencana& r, const Gaya& tambah,
                 const std::vector<unsigned int>& kode, int id) {
    Terapan t;
    const std::vector<FPDF_PAGEOBJECT> objek = objekHalaman(page);
    const auto peta = petaIndeks(objek);
    FPDF_TEXTPAGE tp = FPDFText_LoadPage(page);
    if (tp == nullptr) {
        t.galat = SUNTING_GAGAL;
        return t;
    }
    const std::vector<Huruf> huruf = bacaHuruf(tp);
    FPDFText_ClosePage(tp);
    for (int k : potongan) {
        if (k < 0 || k >= static_cast<int>(huruf.size())) {
            t.galat = SUNTING_TAK_BISA;
            return t;
        }
    }
    const bool ganti = !potongan.empty();
    const Beda b = hitungBeda(huruf, potongan, kode);
    if (ganti && (b.tetap || b.acuan < 0)) {
        t.tetap = b.tetap;
        t.galat = b.tetap ? SUNTING_OK : SUNTING_TAK_BISA;
        return t;
    }
    if (ganti && r.gambar) return terapkanGambar(doc, page, objek, peta, huruf, potongan, r, kode, id);

    // Gaya teks baru: dari huruf acuan potongan, atau gaya teks tambahan.
    FPDF_PAGEOBJECT sumber = nullptr;
    FS_MATRIX m = tambah.m;
    float ukuran = tambah.ukuran;
    double bx = tambah.m.e, by = tambah.m.f;  // titik nol garis dasar
    std::string standar = "Helvetica";
    double tinggi = ukuran;
    if (ganti) {
        const Huruf& h = huruf[static_cast<size_t>(b.acuan)];
        sumber = h.objek;
        ukuran = 0;
        FPDFTextObj_GetFontSize(sumber, &ukuran);
        m = h.m;
        standar = fontStandar(h.font);
        const Huruf& nol = huruf[static_cast<size_t>(b.lama.front().huruf.front())];
        bx = nol.ox;
        by = nol.oy;
        const Arah a = arahHuruf(h);
        const auto tg = proyeksi(h.kotak, a.nx, a.ny);
        tinggi = std::max(tg.second - tg.first, 1.0);
    }
    const double skala = std::hypot(m.a, m.b);
    if (ukuran <= 0 || skala < 1e-6) {
        t.galat = SUNTING_GAGAL;
        return t;
    }
    const double vx = m.a / skala, vy = m.b / skala;
    auto posisi = [&](double x, double y) { return (x - bx) * vx + (y - by) * vy; };
    auto lebarAsli = [&](const Huruf& h) {
        float u = 0;
        FPDFTextObj_GetFontSize(h.objek, &u);
        return lebarHuruf(h.font, h.kode, u) * std::hypot(h.m.a, h.m.b);
    };
    auto mulai = [&](const Kata& k) {
        const Huruf& h = huruf[static_cast<size_t>(k.huruf.front())];
        return posisi(h.ox, h.oy);
    };
    auto akhir = [&](const Kata& k) {
        const Huruf& h = huruf[static_cast<size_t>(k.huruf.back())];
        return posisi(h.ox, h.oy) + lebarAsli(h);
    };

    FPDF_FONT font = nullptr;
    FPDF_FONT fontDimuat = nullptr;
    if (caraAsli(r.cara) && sumber != nullptr) {
        font = FPDFTextObj_GetFont(sumber);
    } else {
        fontDimuat = FPDFText_LoadStandardFont(doc, standar.c_str());
        font = fontDimuat;
    }
    if (font == nullptr) {
        t.galat = SUNTING_GAGAL;
        return t;
    }
    struct TutupFont {
        FPDF_FONT f;
        ~TutupFont() {
            if (f != nullptr) FPDFFont_Close(f);
        }
    } tutupFont{fontDimuat};
    const double lebarSpasi = (r.spasiFont ? lebarHuruf(font, ' ', ukuran) : SPASI_EM * ukuran) * skala;
    auto lebarBaru = [&](unsigned int c) { return lebarHuruf(font, c, ukuran) * skala; };

    // Tata letak kata baru: posisi sepanjang garis dasar (poin dari huruf pertama potongan).
    const size_t l0 = b.samaDepan, l1 = b.ujungLama(), n0 = b.samaDepan, n1 = b.ujungBaru();
    double tMulai = 0;
    if (ganti) {
        if (l0 > 0) tMulai = akhir(b.lama[l0 - 1]) + (l0 < b.lama.size() ? mulai(b.lama[l0]) - akhir(b.lama[l0 - 1]) : lebarSpasi);
        else tMulai = mulai(b.lama.front());
    }
    std::vector<double> tKata;
    double tt = tMulai;
    for (size_t i = n0; i < n1; ++i) {
        tKata.push_back(tt);
        for (unsigned int c : b.baru[i]) tt += lebarBaru(c);
        if (i + 1 < n1) tt += lebarSpasi;
    }
    double geser = 0;
    if (ganti) {
        double ujung;  // akhir bagian yang diganti, setelah diganti
        if (n1 > n0) ujung = tt;
        else if (l0 > 0) ujung = akhir(b.lama[l0 - 1]);
        else ujung = mulai(b.lama.front());
        if (b.samaBelakang > 0) {
            const double celah = l1 > 0 ? mulai(b.lama[l1]) - akhir(b.lama[l1 - 1]) : lebarSpasi;
            geser = ((n1 > n0 || l0 > 0) ? ujung + celah : ujung) - mulai(b.lama[l1]);
        } else {
            geser = ujung - akhir(b.lama.back());
        }
    }

    // Huruf yang dibuang (kata lama yang berubah) dan yang bergeser (kata sama di
    // belakang + sisa baris sesudah potongan, sampai celah kolom).
    std::unordered_set<int> hapus, pindah;
    for (size_t i = l0; i < l1; ++i) {
        for (int k : b.lama[i].huruf) hapus.insert(k);
    }
    if (ganti && std::fabs(geser) > 0.01) {
        for (size_t i = l1; i < b.lama.size(); ++i) {
            for (int k : b.lama[i].huruf) pindah.insert(k);
        }
        const std::vector<int> baris = sebaris(huruf, potongan.back(), 0.6);
        const std::unordered_set<int> dalam(potongan.begin(), potongan.end());
        int sebelum = potongan.back();
        for (auto it = std::find(baris.begin(), baris.end(), sebelum); it != baris.end(); ++it) {
            const int k = *it;
            if (dalam.count(k)) continue;
            const Huruf& h = huruf[static_cast<size_t>(k)];
            if (!peta.count(h.objek) || tanpaUnicode(h.kode) || h.galatUnicode) break;
            const double celah = celahAntara(huruf, sebelum, k);
            if (celah > 3 * tinggi || celah < -0.6 * tinggi) break;
            pindah.insert(k);
            sebelum = k;
        }
    }

    std::unordered_set<FPDF_PAGEOBJECT> dicabut;
    for (int k : hapus) dicabut.insert(huruf[static_cast<size_t>(k)].objek);
    for (int k : pindah) dicabut.insert(huruf[static_cast<size_t>(k)].objek);
    for (int i : r.ganti) {
        if (i < 0 || i >= static_cast<int>(objek.size())) {
            t.galat = SUNTING_GAGAL;
            return t;
        }
        dicabut.insert(objek[static_cast<size_t>(i)]);
    }
    for (FPDF_PAGEOBJECT o : dicabut) {
        if (!peta.count(o) || FPDFPageObj_GetType(o) != FPDF_PAGEOBJ_TEXT) {
            t.galat = SUNTING_TAK_BISA;
            return t;
        }
    }

    std::vector<FPDF_PAGEOBJECT> bangun, dipindah;
    auto batal = [&](int galat) {
        for (FPDF_PAGEOBJECT o : bangun) FPDFPageObj_Destroy(o);
        for (FPDF_PAGEOBJECT o : dipindah) FPDFPageObj_Destroy(o);
        for (FPDF_PAGEOBJECT o : t.baru) FPDFPageObj_Destroy(o);
        bangun.clear();
        dipindah.clear();
        t.baru.clear();
        t.diganti.clear();
        t.galat = galat;
    };

    // 1. Huruf objek yang dicabut: dibuang, digeser, atau ditulis ulang di tempatnya.
    const double dx = geser * vx, dy = geser * vy;
    for (size_t k = 0; k < huruf.size(); ++k) {
        const Huruf& h = huruf[k];
        if (h.objek == nullptr || !dicabut.count(h.objek) || h.buatan || spasi(h.kode)) continue;
        const int ik = static_cast<int>(k);
        if (hapus.count(ik)) {
            t.diganti.push_back({h.objek, h.kode, h.ox, h.oy, h.m});
            t.topeng.push_back(h.kotak);
            continue;
        }
        if (tanpaUnicode(h.kode) || h.galatUnicode) {
            LOGW("huruf U+%04X tanpa Unicode tak bisa ditulis ulang", h.kode);
            batal(SUNTING_TAK_BISA);
            return t;
        }
        FPDF_PAGEOBJECT o = nullptr;
        if (pindah.count(ik)) {
            o = salinHuruf(doc, h.objek, h.kode, h.ox + dx, h.oy + dy, h.m, {id, PERAN_BARU});
            if (o != nullptr) {
                dipindah.push_back(o);
                t.diganti.push_back({h.objek, h.kode, h.ox, h.oy, h.m});
                t.topeng.push_back(h.kotak);
                t.topeng.push_back(geserKotak(h.kotak, dx, dy));
            }
        } else {
            o = salinHuruf(doc, h.objek, h.kode, h.ox, h.oy, h.m);
            if (o != nullptr) bangun.push_back(o);
        }
        if (o == nullptr) {
            LOGW("huruf U+%04X tak bisa ditulis ulang", h.kode);
            batal(SUNTING_TAK_BISA);
            return t;
        }
    }

    // 2. Kata baru: satu objek, per kata, atau per huruf.
    struct Bagian {
        std::vector<FPDF_WCHAR> teks;
        double t;
    };
    std::vector<Bagian> bagian;
    for (size_t i = n0; i < n1; ++i) {
        const std::vector<unsigned int>& kata = b.baru[i];
        const double t0 = tKata[i - n0];
        if (r.cara == Cara::ASLI_SATU || r.cara == Cara::STANDAR_SATU) {
            if (bagian.empty()) bagian.push_back({{}, t0});
            else bagian.back().teks.push_back(' ');
            for (unsigned int c : kata) tambahUtf16(bagian.back().teks, c);
        } else if (r.cara == Cara::ASLI_KATA) {
            bagian.push_back({{}, t0});
            for (unsigned int c : kata) tambahUtf16(bagian.back().teks, c);
        } else {
            double x = t0;
            for (unsigned int c : kata) {
                bagian.push_back({{}, x});
                tambahUtf16(bagian.back().teks, c);
                x += lebarBaru(c);
            }
        }
    }
    for (const Bagian& bg : bagian) {
        FPDF_PAGEOBJECT o = FPDFPageObj_CreateTextObj(doc, font, ukuran);
        std::vector<FPDF_WCHAR> sz = bg.teks;
        sz.push_back(0);
        if (o == nullptr || !FPDFText_SetText(o, sz.data())) {
            if (o != nullptr) FPDFPageObj_Destroy(o);
            const std::vector<unsigned int> k = keKode(bg.teks);
            batal(SUNTING_HURUF);
            t.huruf = k.empty() ? 0 : k.front();
            return t;
        }
        const FS_MATRIX mm{m.a, m.b, m.c, m.d, static_cast<float>(bx + bg.t * vx), static_cast<float>(by + bg.t * vy)};
        FPDFPageObj_SetMatrix(o, &mm);
        if (sumber != nullptr) {
            salinGaya(sumber, o);
        } else {
            FPDFPageObj_SetFillColor(o, 0, 0, 0, 255);
        }
        beriTanda(doc, o, {id, PERAN_BARU});
        t.baru.push_back(o);
        t.harapan.push_back(bg.teks);
    }

    // 3. Cabut objek lama, pasang yang baru (di ujung: urutan di memori = urutan di aliran isi).
    for (FPDF_PAGEOBJECT o : objek) {
        if (!dicabut.count(o)) continue;
        if (!FPDFPage_RemoveObject(page, o)) {
            for (FPDF_PAGEOBJECT d : t.dicabut) FPDFPage_InsertObject(page, d);
            t.dicabut.clear();
            batal(SUNTING_GAGAL);
            return t;
        }
        t.dicabut.push_back(o);
    }
    for (FPDF_PAGEOBJECT o : bangun) FPDFPage_InsertObject(page, o);
    for (FPDF_PAGEOBJECT o : dipindah) FPDFPage_InsertObject(page, o);
    for (FPDF_PAGEOBJECT o : t.baru) {
        FPDFPage_InsertObject(page, o);
        float l = 0, bb = 0, rr = 0, a = 0;
        if (FPDFPageObj_GetBounds(o, &l, &bb, &rr, &a)) t.topeng.push_back({l, bb, rr, a});
    }
    t.dibangun = static_cast<int>(bangun.size());
    return t;
}

// --- Uji di dokumen sementara -------------------------------------------------

struct Gambar {
    int w = 0, h = 0;
    std::vector<uint8_t> px;
};

Gambar render(FPDF_PAGE page) {
    Gambar g;
    const float lw = FPDF_GetPageWidthF(page), lh = FPDF_GetPageHeightF(page);
    if (lw <= 0 || lh <= 0) return g;
    float s = SKALA_UJI;
    if (std::max(lw, lh) * s > SISI_MAKS_UJI) s = SISI_MAKS_UJI / std::max(lw, lh);
    g.w = std::max(1, static_cast<int>(std::lround(lw * s)));
    g.h = std::max(1, static_cast<int>(std::lround(lh * s)));
    FPDF_BITMAP b = FPDFBitmap_Create(g.w, g.h, 0);
    if (b == nullptr) {
        g.w = g.h = 0;
        return g;
    }
    FPDFBitmap_FillRect(b, 0, 0, g.w, g.h, 0xFFFFFFFF);
    FPDF_RenderPageBitmap(b, page, 0, 0, g.w, g.h, 0, 0);
    const auto* px = static_cast<const uint8_t*>(FPDFBitmap_GetBuffer(b));
    const int stride = FPDFBitmap_GetStride(b);
    g.px.resize(static_cast<size_t>(g.w) * static_cast<size_t>(g.h));
    for (int y = 0; y < g.h; ++y) {
        const uint8_t* baris = px + static_cast<size_t>(y) * static_cast<size_t>(stride);
        for (int xx = 0; xx < g.w; ++xx) {
            const uint8_t* q = baris + static_cast<size_t>(xx) * 4;
            g.px[static_cast<size_t>(y) * static_cast<size_t>(g.w) + static_cast<size_t>(xx)] =
                static_cast<uint8_t>((q[0] + 2 * q[1] + q[2]) / 4);
        }
    }
    FPDFBitmap_Destroy(b);
    return g;
}

// Jumlah piksel yang berbeda di luar [tutup] (kotak piksel x0, y0, x1, y1).
long beda(const Gambar& a, const Gambar& b, const std::vector<std::array<int, 4>>& tutup) {
    if (a.w != b.w || a.h != b.h || a.w == 0) return -1;
    long n = 0;
    for (int y = 0; y < a.h; ++y) {
        for (int x = 0; x < a.w; ++x) {
            const size_t i = static_cast<size_t>(y) * static_cast<size_t>(a.w) + static_cast<size_t>(x);
            if (std::abs(static_cast<int>(a.px[i]) - static_cast<int>(b.px[i])) <= BEDA_PIKSEL) continue;
            bool tertutup = false;
            for (const auto& t : tutup) {
                if (x >= t[0] && x <= t[2] && y >= t[1] && y <= t[3]) {
                    tertutup = true;
                    break;
                }
            }
            if (!tertutup) ++n;
        }
    }
    return n;
}

bool mirip(long n, const Gambar& g) {
    return n >= 0 && n <= std::max(6L, static_cast<long>(g.w) * g.h / 40000);
}

std::vector<std::array<int, 4>> kePiksel(FPDF_PAGE page, const Gambar& g, const std::vector<KotakPdf>& kotak) {
    std::vector<std::array<int, 4>> hasil;
    for (const KotakPdf& k : kotak) {
        int x0 = 0, y0 = 0, x1 = 0, y1 = 0;
        FPDF_PageToDevice(page, 0, 0, g.w, g.h, 0, k.kiri, k.bawah, &x0, &y0);
        FPDF_PageToDevice(page, 0, 0, g.w, g.h, 0, k.kanan, k.atas, &x1, &y1);
        hasil.push_back({std::min(x0, x1) - 3, std::min(y0, y1) - 3, std::max(x0, x1) + 3, std::max(y0, y1) + 3});
    }
    return hasil;
}

struct Titik {
    unsigned int kode;
    double x, y;
    int asal;  // indeks objek asli; -1 = objek buatan suntingan; -2 = di dalam form XObject
};

std::vector<Titik> titikHuruf(FPDF_PAGE page, const std::unordered_map<FPDF_PAGEOBJECT, int>* asal,
                              const std::unordered_set<FPDF_PAGEOBJECT>* buatan) {
    std::vector<Titik> hasil;
    FPDF_TEXTPAGE tp = FPDFText_LoadPage(page);
    if (tp == nullptr) return hasil;
    for (const Huruf& h : bacaHuruf(tp)) {
        if (!isi(h)) continue;
        int i = -2;
        if (asal != nullptr) {
            auto it = asal->find(h.objek);
            if (it != asal->end()) i = it->second;
            else if (buatan != nullptr && buatan->count(h.objek)) i = -1;
        }
        hasil.push_back({h.kode, h.ox, h.oy, i});
    }
    FPDFText_ClosePage(tp);
    return hasil;
}

struct HasilUji {
    int galat = SUNTING_OK;
    unsigned int huruf = 0;
    bool bacaGagal = false;     // teks baru terbaca lain (font tak bisa menulisnya)
    bool kamiBergeser = false;  // teks buatan suntingan bergeser setelah ditulis ulang
    std::vector<int> pelaku;    // objek asli yang bergeser setelah ditulis ulang
    int dibangun = 0;
};

// Perubahan yang diuji: diterapkan pada [page] milik [doc] menurut rencana (objek yang ditulis ulang per huruf).
using Penerap = std::function<Terapan(FPDF_DOCUMENT doc, FPDF_PAGE page, const Rencana& r)>;

// Coba [r] pada salinan halaman di dokumen sementara: dokumen asli tak disentuh.
HasilUji uji(FPDF_DOCUMENT doc, int halaman, const Rencana& r, const Penerap& penerap, Gambar& asli) {
    HasilUji u;
    FPDF_DOCUMENT tmp = FPDF_CreateNewDocument();
    if (tmp == nullptr) {
        u.galat = SUNTING_GAGAL;
        return u;
    }
    struct Tutup {
        FPDF_DOCUMENT d;
        ~Tutup() { FPDF_CloseDocument(d); }
    } tutupDok{tmp};
    int indeks[1] = {halaman};
    FPDF_PAGE p = FPDF_ImportPagesByIndex(tmp, doc, indeks, 1, 0) ? FPDF_LoadPage(tmp, 0) : nullptr;
    if (p == nullptr) {
        u.galat = SUNTING_GAGAL;
        return u;
    }
    if (asli.w == 0) asli = render(p);
    const std::unordered_map<FPDF_PAGEOBJECT, int> peta = petaIndeks(objekHalaman(p));
    Terapan t = penerap(tmp, p, r);
    auto selesai = [&]() {
        for (FPDF_PAGEOBJECT o : t.dicabut) FPDFPageObj_Destroy(o);
        t.dicabut.clear();
        if (t.gambarAsal != nullptr) FPDFPageObj_Destroy(t.gambarAsal);
        t.gambarAsal = nullptr;
        if (p != nullptr) FPDF_ClosePage(p);
        p = nullptr;
    };
    if (t.galat != SUNTING_OK) {
        u.galat = t.galat;
        u.huruf = t.huruf;
        selesai();
        return u;
    }
    u.dibangun = t.dibangun;
    std::unordered_set<FPDF_PAGEOBJECT> buatan(t.baru.begin(), t.baru.end());
    for (FPDF_PAGEOBJECT o : objekHalaman(p)) {
        if (!peta.count(o)) buatan.insert(o);
    }

    // Teks baru harus terbaca persis (font sanggup menulis semua hurufnya). Objek baru edit gambar tanpa harapan.
    FPDF_TEXTPAGE tp = t.harapan.empty() ? nullptr : FPDFText_LoadPage(p);
    for (size_t i = 0; tp != nullptr && i < t.baru.size() && i < t.harapan.size(); ++i) {
        const unsigned long bita = FPDFTextObj_GetText(t.baru[i], tp, nullptr, 0);
        std::vector<FPDF_WCHAR> buf(bita / sizeof(FPDF_WCHAR) + 1, 0);
        FPDFTextObj_GetText(t.baru[i], tp, buf.data(), static_cast<unsigned long>(buf.size() * sizeof(FPDF_WCHAR)));
        std::vector<FPDF_WCHAR> terbaca(buf.begin(), std::find(buf.begin(), buf.end(), static_cast<FPDF_WCHAR>(0)));
        while (!terbaca.empty() && spasi(terbaca.back())) terbaca.pop_back();
        while (!terbaca.empty() && spasi(terbaca.front())) terbaca.erase(terbaca.begin());
        if (terbaca != t.harapan[i]) {
            u.bacaGagal = true;
            break;
        }
    }
    if (tp != nullptr) FPDFText_ClosePage(tp);
    if (u.bacaGagal) {
        selesai();
        return u;
    }

    // A. Sebelum ditulis: di luar area suntingan, halaman harus tetap sama.
    const std::vector<Titik> harapan = titikHuruf(p, &peta, &buatan);
    const Gambar memori = render(p);
    const long nA = beda(asli, memori, kePiksel(p, memori, t.topeng));
    if (!mirip(nA, memori)) {
        LOGW("huruf yang ditulis ulang tampak berbeda (%ld piksel)", nA);
        u.galat = SUNTING_TAK_AMAN;
        selesai();
        return u;
    }
    if (!FPDFPage_GenerateContent(p)) {
        u.galat = SUNTING_GAGAL;
        selesai();
        return u;
    }
    selesai();

    // B. Sesudah ditulis ke aliran isi dan dimuat ulang: harus sama dengan isi di memori.
    p = FPDF_LoadPage(tmp, 0);
    if (p == nullptr) {
        u.galat = SUNTING_GAGAL;
        return u;
    }
    std::vector<Titik> nyata = titikHuruf(p, nullptr, nullptr);
    const Gambar ditulis = render(p);
    const long nB = beda(memori, ditulis, {});
    FPDF_ClosePage(p);
    p = nullptr;

    std::unordered_map<unsigned int, std::vector<size_t>> perKode;
    for (size_t i = 0; i < nyata.size(); ++i) perKode[nyata[i].kode].push_back(i);
    std::vector<bool> dipakai(nyata.size(), false);
    std::unordered_set<int> pelaku;
    bool takTerperbaiki = false;
    for (const Titik& e : harapan) {
        bool ketemu = false;
        auto it = perKode.find(e.kode);
        if (it != perKode.end()) {
            for (size_t j : it->second) {
                if (dipakai[j] || std::fabs(nyata[j].x - e.x) > GESER_MAKS || std::fabs(nyata[j].y - e.y) > GESER_MAKS) continue;
                dipakai[j] = true;
                ketemu = true;
                break;
            }
        }
        if (ketemu) continue;
        if (e.asal >= 0) pelaku.insert(e.asal);
        else if (e.asal == -1) u.kamiBergeser = true;
        else takTerperbaiki = true;
    }
    u.pelaku.assign(pelaku.begin(), pelaku.end());
    std::sort(u.pelaku.begin(), u.pelaku.end());
    if (takTerperbaiki || (u.pelaku.empty() && !u.kamiBergeser && (!mirip(nB, ditulis) || harapan.size() != nyata.size()))) {
        LOGW("penulisan ulang mengubah halaman (%ld piksel, huruf %zu → %zu)", nB, harapan.size(), nyata.size());
        u.galat = SUNTING_TAK_AMAN;
    }
    return u;
}

// Uji rencana, perbaiki, ulangi; bila lolos, terapkan pada dokumen asli.
HasilSunting jalankan(FPDF_DOCUMENT doc, int halaman, const std::vector<int>& potongan, Rencana r, const Gaya& gaya,
                      const std::vector<unsigned int>& kode, const std::vector<unsigned int>& perlu, int id) {
    HasilSunting hasil;
    Gambar asli;
    const Penerap penerap = [&](FPDF_DOCUMENT d, FPDF_PAGE p, const Rencana& rr) { return terapkan(d, p, potongan, rr, gaya, kode, id); };
    for (int putaran = 0; putaran < MAKS_PUTARAN; ++putaran) {
        HasilUji u = uji(doc, halaman, r, penerap, asli);
        if (u.galat == SUNTING_HURUF && caraAsli(r.cara)) u.bacaGagal = true;
        else if (u.galat != SUNTING_OK) {
            hasil.galat = u.galat;
            hasil.huruf = u.huruf;
            return hasil;
        }
        if (u.bacaGagal) {
            // Font asli tak sanggup: font standar (hanya huruf Latin/WinAnsi).
            if (caraAsli(r.cara)) {
                for (unsigned int c : perlu) {
                    if (!spasi(c) && !winAnsi(c)) {
                        hasil.galat = SUNTING_HURUF;
                        hasil.huruf = c;
                        return hasil;
                    }
                }
                r.cara = caraHuruf(r.cara) ? Cara::STANDAR_HURUF : Cara::STANDAR_SATU;
                r.spasiFont = true;
                continue;
            }
            hasil.galat = SUNTING_HURUF;
            for (unsigned int c : perlu) {
                if (!spasi(c)) {
                    hasil.huruf = c;
                    break;
                }
            }
            return hasil;
        }
        bool ubah = false;
        if (u.kamiBergeser) {
            // Status teks dari isi lama terbawa ke isi baru: per huruf tak terpengaruh spasi huruf/kata.
            if (caraHuruf(r.cara)) {
                hasil.galat = SUNTING_TAK_AMAN;
                return hasil;
            }
            r.cara = caraAsli(r.cara) ? Cara::ASLI_HURUF : Cara::STANDAR_HURUF;
            ubah = true;
        }
        for (int i : u.pelaku) {
            if (std::find(r.ganti.begin(), r.ganti.end(), i) == r.ganti.end()) {
                r.ganti.push_back(i);
                ubah = true;
            }
        }
        if (ubah) continue;
        if (!u.pelaku.empty()) {
            hasil.galat = SUNTING_TAK_AMAN;
            return hasil;
        }

        // Lolos uji: terapkan pada dokumen asli (halaman yang sama, langkah yang sama).
        FPDF_PAGE page = FPDF_LoadPage(doc, halaman);
        if (page == nullptr) return hasil;
        Terapan t = terapkan(doc, page, potongan, r, gaya, kode, id);
        if (t.galat != SUNTING_OK || !FPDFPage_GenerateContent(page)) {
            // Belum tertulis ke aliran isi: menutup halaman membuang perubahan di memori.
            for (FPDF_PAGEOBJECT o : t.dicabut) FPDFPageObj_Destroy(o);
            FPDF_ClosePage(page);
            hasil.galat = t.galat != SUNTING_OK ? t.galat : SUNTING_GAGAL;
            return hasil;
        }
        FPDF_ClosePage(page);
        auto catatan = std::make_unique<Suntingan>();
        catatan->id = id;
        catatan->halaman = halaman;
        catatan->asal = std::move(t.dicabut);
        catatan->diganti = std::move(t.diganti);
        hasil.galat = SUNTING_OK;
        hasil.fontAsli = caraAsli(r.cara);
        hasil.dibangun = t.dibangun;
        hasil.catatan = std::move(catatan);
        return hasil;
    }
    hasil.galat = SUNTING_TAK_AMAN;
    return hasil;
}

// Huruf yang pasti punya glif di font [nama]: yang sudah tampil dengan font itu di dokumen.
std::unordered_set<unsigned int> hurufDikenal(FPDF_DOCUMENT doc, int halaman, const std::string& nama,
                                              const std::unordered_set<unsigned int>& perlu) {
    std::unordered_set<unsigned int> kenal;
    auto sudah = [&]() {
        for (unsigned int c : perlu) {
            if (!kenal.count(c)) return false;
        }
        return true;
    };
    const int jumlah = FPDF_GetPageCount(doc);
    for (int d = 0; d <= HALAMAN_KENAL && !sudah(); ++d) {
        for (int arah : {1, -1}) {
            const int h = halaman + d * arah;
            if ((d == 0 && arah < 0) || h < 0 || h >= jumlah) continue;
            FPDF_PAGE p = FPDF_LoadPage(doc, h);
            if (p == nullptr) continue;
            FPDF_TEXTPAGE tp = FPDFText_LoadPage(p);
            if (tp != nullptr) {
                const int n = FPDFText_CountChars(tp);
                for (int i = 0; i < n; ++i) {
                    if (FPDFText_IsGenerated(tp, i) == 1) continue;
                    const unsigned int c = FPDFText_GetUnicode(tp, i);
                    if (perlu.count(c) && !kenal.count(c) && namaFont(tp, i) == nama) kenal.insert(c);
                }
                FPDFText_ClosePage(tp);
            }
            FPDF_ClosePage(p);
        }
    }
    return kenal;
}

bool subset(const std::string& nama) {
    if (nama.size() < 8 || nama[6] != '+') return false;
    return std::all_of(nama.begin(), nama.begin() + 6, [](char c) { return c >= 'A' && c <= 'Z'; });
}

std::vector<unsigned int> rapikan(const std::vector<FPDF_WCHAR>& baru) {
    std::vector<unsigned int> kode = keKode(baru);
    for (unsigned int& c : kode) {
        if (spasi(c)) c = ' ';
    }
    while (!kode.empty() && kode.back() == ' ') kode.pop_back();
    while (!kode.empty() && kode.front() == ' ') kode.erase(kode.begin());
    return kode;
}

// --- Gambar -------------------------------------------------------------------

// Peran tanda suntingan pada gambar asli yang letaknya diubah di tempat.
constexpr int PERAN_UBAH = 2;
constexpr int KEDALAMAN_FORM = 8;
constexpr double SELISIH_LETAK = 0.5;   // poin: letak yang dikirim app vs di halaman
constexpr double LETAK_TETAP = 0.01;    // poin: letak baru dianggap sama dengan yang lama
constexpr double SISI_GAMBAR_MIN = 0.5; // poin: gambar lebih kecil dari ini tak bisa dipilih

// p lalu q (vektor baris: titik · p · q).
FS_MATRIX kaliM(const FS_MATRIX& p, const FS_MATRIX& q) {
    return {p.a * q.a + p.b * q.c, p.a * q.b + p.b * q.d, p.c * q.a + p.d * q.c,
            p.c * q.b + p.d * q.d, p.e * q.a + p.f * q.c + q.e, p.e * q.b + p.f * q.d + q.f};
}

bool balikM(const FS_MATRIX& m, FS_MATRIX& h) {
    const double det = static_cast<double>(m.a) * m.d - static_cast<double>(m.b) * m.c;
    if (std::fabs(det) < 1e-9) return false;
    h.a = static_cast<float>(m.d / det);
    h.b = static_cast<float>(-m.b / det);
    h.c = static_cast<float>(-m.c / det);
    h.d = static_cast<float>(m.a / det);
    h.e = static_cast<float>((static_cast<double>(m.c) * m.f - static_cast<double>(m.d) * m.e) / det);
    h.f = static_cast<float>((static_cast<double>(m.b) * m.e - static_cast<double>(m.a) * m.f) / det);
    return true;
}

// Titik (u, v) ruang gambar di halaman.
std::pair<double, double> titikM(const FS_MATRIX& m, double u, double v) {
    return {m.a * u + m.c * v + m.e, m.b * u + m.d * v + m.f};
}

// Dua letak sama bila tiga sudut gambarnya berjarak paling jauh [toleransi] poin.
bool letakSama(const FS_MATRIX& p, const FS_MATRIX& q, double toleransi) {
    for (const auto& uv : {std::pair<double, double>{0, 0}, {1, 0}, {0, 1}}) {
        const auto a = titikM(p, uv.first, uv.second), b = titikM(q, uv.first, uv.second);
        if (std::hypot(a.first - b.first, a.second - b.second) > toleransi) return false;
    }
    return true;
}

bool letakWajar(const FS_MATRIX& m) {
    const double det = static_cast<double>(m.a) * m.d - static_cast<double>(m.b) * m.c;
    return std::isfinite(det) && std::hypot(m.a, m.b) >= SISI_GAMBAR_MIN && std::hypot(m.c, m.d) >= SISI_GAMBAR_MIN &&
           std::fabs(det) > 1e-6 && std::fabs(m.e) < 1e6 && std::fabs(m.f) < 1e6;
}

// Objek memuat tanda suntingan (id, peran), di antara tanda lain (gambar bisa diubah berkali-kali).
bool bertanda(FPDF_PAGEOBJECT o, const char* nama, int id, int peran) {
    const int n = FPDFPageObj_CountMarks(o);
    for (int i = 0; i < n; ++i) {
        FPDF_PAGEOBJECTMARK t = FPDFPageObj_GetMark(o, static_cast<unsigned long>(i));
        if (!namaTanda(t, nama)) continue;
        int a = 0, b = 0;
        FPDFPageObjMark_GetParamIntValue(t, "id", &a);
        if (peran < 0) {
            if (a == id) return true;
            continue;
        }
        FPDFPageObjMark_GetParamIntValue(t, "peran", &b);
        if (a == id && b == peran) return true;
    }
    return false;
}

// Urutan objek pertama yang bertanda (id, peran) di halaman; -1 bila tak ada. peran < 0 = TANDA_KEMBALI.
int cariBertanda(FPDF_PAGE page, int id, int peran) {
    const int n = FPDFPage_CountObjects(page);
    for (int i = 0; i < n; ++i) {
        FPDF_PAGEOBJECT o = FPDFPage_GetObject(page, i);
        if (peran < 0 ? bertanda(o, TANDA_KEMBALI, id, -1) : bertanda(o, TANDA, id, peran)) return i;
    }
    return -1;
}

int urutanDi(FPDF_PAGE page, FPDF_PAGEOBJECT o) {
    const int n = FPDFPage_CountObjects(page);
    for (int i = 0; i < n; ++i) {
        if (FPDFPage_GetObject(page, i) == o) return i;
    }
    return -1;
}

void tandaiKembali(FPDF_DOCUMENT doc, FPDF_PAGEOBJECT o, int id) {
    if (bertanda(o, TANDA_KEMBALI, id, -1)) return;
    if (FPDF_PAGEOBJECTMARK t = FPDFPageObj_AddMark(o, TANDA_KEMBALI); t != nullptr) FPDFPageObjMark_SetIntParam(doc, o, t, "id", id);
}

// Letak baru + jepit (clip) gambarnya ikut berpindah: jepit tersimpan dalam koordinat halaman.
void aturLetak(FPDF_PAGEOBJECT o, const FS_MATRIX& dari, const FS_MATRIX& ke) {
    FS_MATRIX balik{};
    if (FPDFPageObj_GetClipPath(o) != nullptr && balikM(dari, balik)) {
        const FS_MATRIX t = kaliM(balik, ke);
        FPDFPageObj_TransformClipPath(o, t.a, t.b, t.c, t.d, t.e, t.f);
    }
    FPDFPageObj_SetMatrix(o, &ke);
}

// Pengganti gambar yang dihapus: persegi tembus pandang di luar halaman. Gambar yang
// dikembalikan (urung) masuk lagi tepat di urutan jangkarnya, jadi tumpukan isi halaman
// sama seperti semula walau teks di sekitarnya sempat ditulis ulang.
FPDF_PAGEOBJECT buatJangkar(FPDF_PAGE page) {
    FS_RECTF r{};
    float x = -100, y = -100;
    if (FPDF_GetPageBoundingBox(page, &r)) {
        x = std::min(r.left, r.right) - 100;
        y = std::min(r.top, r.bottom) - 100;
    }
    FPDF_PAGEOBJECT o = FPDFPageObj_CreateNewRect(x, y, 1, 1);
    if (o == nullptr) return nullptr;
    FPDFPageObj_SetFillColor(o, 255, 255, 255, 0);
    FPDFPath_SetDrawMode(o, FPDF_FILLMODE_WINDING, 0);
    return o;
}

FPDF_PAGEOBJECT buatGambar(FPDF_DOCUMENT doc, const IsiGambar& isi) {
    FPDF_PAGEOBJECT o = FPDFPageObj_NewImageObj(doc);
    if (o == nullptr) return nullptr;
    bool ok = false;
    if (isi.jpeg != nullptr) {
        ok = FPDFImageObj_LoadJpegFileInline(nullptr, 0, o, isi.jpeg);
    } else if (isi.bgra != nullptr && isi.lebar > 0 && isi.tinggi > 0) {
        // Bitmap meminjam piksel pemanggil; SetBitmap menyalinnya ke aliran gambar baru.
        FPDF_BITMAP b = FPDFBitmap_CreateEx(isi.lebar, isi.tinggi, FPDFBitmap_BGRA, const_cast<uint8_t*>(isi.bgra), isi.lebar * 4);
        if (b != nullptr) {
            ok = FPDFImageObj_SetBitmap(nullptr, 0, o, b);
            FPDFBitmap_Destroy(b);
        }
    }
    if (!ok) {
        FPDFPageObj_Destroy(o);
        return nullptr;
    }
    return o;
}

void kumpulkanGambar(FPDF_PAGEOBJECT o, const FS_MATRIX& luar, int indeks, int kedalaman, std::vector<InfoGambar>& hasil) {
    const int jenis = FPDFPageObj_GetType(o);
    FS_MATRIX m{};
    if (!FPDFPageObj_GetMatrix(o, &m)) return;
    const FS_MATRIX semua = kaliM(m, luar);
    if (jenis == FPDF_PAGEOBJ_IMAGE) {
        InfoGambar g;
        g.indeks = indeks;
        g.m = semua;
        if (!letakWajar(g.m)) return;
        FPDFImageObj_GetImagePixelSize(o, &g.lebarPx, &g.tinggiPx);
        hasil.push_back(g);
    } else if (jenis == FPDF_PAGEOBJ_FORM && kedalaman < KEDALAMAN_FORM) {
        const int n = FPDFFormObj_CountObjects(o);
        for (int i = 0; i < n; ++i) {
            FPDF_PAGEOBJECT anak = FPDFFormObj_GetObject(o, static_cast<unsigned long>(i));
            if (anak != nullptr) kumpulkanGambar(anak, semua, -1, kedalaman + 1, hasil);
        }
    }
}

struct OpGambar {
    int jenis = GAMBAR_UBAH;
    int indeks = -1;
    FS_MATRIX lama{1, 0, 0, 1, 0, 0}, baru{1, 0, 0, 1, 0, 0};
    const IsiGambar* isi = nullptr;
};

// Terapkan [op] pada [page] (belum ditulis ke aliran isi). Teks [r.ganti] yang akan bergeser bila
// alirannya ditulis ulang (ditemukan oleh uji) ditulis ulang per huruf di posisi aslinya.
Terapan terapkanGambarObjek(FPDF_DOCUMENT doc, FPDF_PAGE page, const OpGambar& op, const Rencana& r, int id) {
    Terapan t;
    const std::vector<FPDF_PAGEOBJECT> objek = objekHalaman(page);
    FPDF_PAGEOBJECT x = nullptr;
    if (op.jenis != GAMBAR_TAMBAH) {
        if (op.indeks < 0 || op.indeks >= static_cast<int>(objek.size())) {
            t.galat = SUNTING_TAK_ADA;
            return t;
        }
        x = objek[static_cast<size_t>(op.indeks)];
        // Halaman berubah sejak gambarnya dipilih: tolak.
        if (FPDFPageObj_GetType(x) != FPDF_PAGEOBJ_IMAGE || !FPDFPageObj_GetMatrix(x, &t.mAsal) || !letakSama(t.mAsal, op.lama, SELISIH_LETAK)) {
            t.galat = SUNTING_TAK_BISA;
            return t;
        }
    }
    std::unordered_set<FPDF_PAGEOBJECT> ganti;
    for (int i : r.ganti) {
        if (i < 0 || i >= static_cast<int>(objek.size()) || FPDFPageObj_GetType(objek[static_cast<size_t>(i)]) != FPDF_PAGEOBJ_TEXT) {
            t.galat = SUNTING_TAK_BISA;
            return t;
        }
        ganti.insert(objek[static_cast<size_t>(i)]);
    }

    std::vector<FPDF_PAGEOBJECT> bangun;
    FPDF_PAGEOBJECT y = nullptr;
    auto batal = [&](int galat) {
        for (FPDF_PAGEOBJECT o : bangun) FPDFPageObj_Destroy(o);
        bangun.clear();
        if (y != nullptr) FPDFPageObj_Destroy(y);
        y = nullptr;
        t.baru.clear();
        t.galat = galat;
    };
    // 1. Huruf teks yang ditulis ulang (dibaca sebelum objeknya dicabut: halaman teks jadi tak sah).
    if (!ganti.empty()) {
        FPDF_TEXTPAGE tp = FPDFText_LoadPage(page);
        if (tp == nullptr) {
            t.galat = SUNTING_GAGAL;
            return t;
        }
        const std::vector<Huruf> huruf = bacaHuruf(tp);
        FPDFText_ClosePage(tp);
        for (const Huruf& h : huruf) {
            if (h.objek == nullptr || !ganti.count(h.objek) || h.buatan || spasi(h.kode)) continue;
            FPDF_PAGEOBJECT o = tanpaUnicode(h.kode) || h.galatUnicode ? nullptr : salinHuruf(doc, h.objek, h.kode, h.ox, h.oy, h.m);
            if (o == nullptr) {
                batal(SUNTING_TAK_BISA);
                return t;
            }
            bangun.push_back(o);
        }
    }
    // 2. Objek baru: gambar pengganti/tambahan, atau jangkar gambar yang dihapus.
    if (op.jenis == GAMBAR_GANTI || op.jenis == GAMBAR_TAMBAH) {
        y = op.isi != nullptr ? buatGambar(doc, *op.isi) : nullptr;
        if (y == nullptr) {
            batal(SUNTING_FORMAT);
            return t;
        }
        FPDFPageObj_SetMatrix(y, &op.baru);
    } else if (op.jenis == GAMBAR_HAPUS) {
        y = buatJangkar(page);
        if (y == nullptr) {
            batal(SUNTING_GAGAL);
            return t;
        }
    }
    if (y != nullptr) {
        beriTanda(doc, y, {id, PERAN_BARU});
        t.baru.push_back(y);
    }
    float l = 0, b = 0, rr = 0, a = 0;
    if (x != nullptr && FPDFPageObj_GetBounds(x, &l, &b, &rr, &a)) t.topeng.push_back({l, b, rr, a});

    // 3. Cabut teks yang ditulis ulang, lalu ubah gambarnya.
    for (FPDF_PAGEOBJECT o : objek) {
        if (!ganti.count(o)) continue;
        if (!FPDFPage_RemoveObject(page, o)) {
            for (FPDF_PAGEOBJECT d : t.dicabut) FPDFPage_InsertObject(page, d);
            t.dicabut.clear();
            batal(SUNTING_GAGAL);
            return t;
        }
        t.dicabut.push_back(o);
    }
    if (op.jenis == GAMBAR_UBAH) {
        aturLetak(x, t.mAsal, op.baru);
        if (!bertanda(x, TANDA, id, PERAN_UBAH)) beriTanda(doc, x, {id, PERAN_UBAH});
    } else if (op.jenis == GAMBAR_GANTI || op.jenis == GAMBAR_HAPUS) {
        const int k = urutanDi(page, x);
        if (k < 0 || !FPDFPage_RemoveObject(page, x)) {
            for (FPDF_PAGEOBJECT d : t.dicabut) FPDFPage_InsertObject(page, d);
            t.dicabut.clear();
            batal(SUNTING_GAGAL);
            return t;
        }
        t.gambarAsal = x;
        // Objek baru di urutan gambar lama: yang di atasnya (teks keterangan, cap) tetap di atas.
        // Sisip yang gagal membuang objeknya sendiri (kepemilikan sudah pindah ke PDFium).
        if (!FPDFPage_InsertObjectAtIndex(page, y, static_cast<size_t>(k))) {
            y = nullptr;
            FPDFPage_InsertObjectAtIndex(page, x, static_cast<size_t>(k));
            t.gambarAsal = nullptr;
            for (FPDF_PAGEOBJECT d : t.dicabut) FPDFPage_InsertObject(page, d);
            t.dicabut.clear();
            batal(SUNTING_GAGAL);
            return t;
        }
    }
    for (FPDF_PAGEOBJECT o : bangun) FPDFPage_InsertObject(page, o);
    if (op.jenis == GAMBAR_TAMBAH) FPDFPage_InsertObject(page, y);
    FPDF_PAGEOBJECT kini = op.jenis == GAMBAR_UBAH ? x : op.jenis == GAMBAR_HAPUS ? nullptr : y;
    if (kini != nullptr && FPDFPageObj_GetBounds(kini, &l, &b, &rr, &a)) t.topeng.push_back({l, b, rr, a});
    t.dibangun = static_cast<int>(bangun.size());
    return t;
}

// Seperti jalankan(), untuk edit gambar: uji di dokumen sementara, tulis ulang teks yang bergeser, ulangi.
HasilSunting jalankanGambar(FPDF_DOCUMENT doc, int halaman, const OpGambar& op, int id) {
    HasilSunting hasil;
    Rencana r;
    Gambar asli;
    const Penerap penerap = [&](FPDF_DOCUMENT d, FPDF_PAGE p, const Rencana& rr) { return terapkanGambarObjek(d, p, op, rr, id); };
    for (int putaran = 0; putaran < MAKS_PUTARAN; ++putaran) {
        HasilUji u = uji(doc, halaman, r, penerap, asli);
        if (u.galat != SUNTING_OK) {
            hasil.galat = u.galat;
            return hasil;
        }
        // Huruf yang sudah ditulis ulang per huruf tetap bergeser: tak ada cara lain yang lebih aman.
        if (u.kamiBergeser) {
            hasil.galat = SUNTING_TAK_AMAN;
            return hasil;
        }
        bool ubah = false;
        for (int i : u.pelaku) {
            if (std::find(r.ganti.begin(), r.ganti.end(), i) == r.ganti.end()) {
                r.ganti.push_back(i);
                ubah = true;
            }
        }
        if (ubah) continue;
        if (!u.pelaku.empty()) {
            hasil.galat = SUNTING_TAK_AMAN;
            return hasil;
        }

        FPDF_PAGE page = FPDF_LoadPage(doc, halaman);
        if (page == nullptr) return hasil;
        Terapan t = terapkanGambarObjek(doc, page, op, r, id);
        if (t.galat != SUNTING_OK || !FPDFPage_GenerateContent(page)) {
            // Belum tertulis ke aliran isi: menutup halaman membuang perubahan di memori.
            for (FPDF_PAGEOBJECT o : t.dicabut) FPDFPageObj_Destroy(o);
            if (t.gambarAsal != nullptr) FPDFPageObj_Destroy(t.gambarAsal);
            FPDF_ClosePage(page);
            hasil.galat = t.galat != SUNTING_OK ? t.galat : SUNTING_GAGAL;
            return hasil;
        }
        FPDF_ClosePage(page);
        auto catatan = std::make_unique<Suntingan>();
        catatan->id = id;
        catatan->halaman = halaman;
        catatan->asal = std::move(t.dicabut);
        catatan->jenisGambar = op.jenis;
        catatan->lama = t.mAsal;
        catatan->letakBaru = op.baru;
        catatan->gambarAsal = t.gambarAsal;
        hasil.galat = SUNTING_OK;
        hasil.dibangun = t.dibangun;
        hasil.catatan = std::move(catatan);
        return hasil;
    }
    hasil.galat = SUNTING_TAK_AMAN;
    return hasil;
}

bool urungGambar(FPDF_DOCUMENT doc, Suntingan& s) {
    FPDF_PAGE page = FPDF_LoadPage(doc, s.halaman);
    if (page == nullptr) return false;
    bool ok = true;
    if (s.jenisGambar == GAMBAR_UBAH) {
        const int i = cariBertanda(page, s.id, PERAN_UBAH);
        if (i < 0) ok = false;
        else aturLetak(FPDFPage_GetObject(page, i), s.letakBaru, s.lama);
    } else {
        // Objek baru dicabut (dipegang untuk diulang); gambar asli kembali ke urutannya.
        const int i = cariBertanda(page, s.id, PERAN_BARU);
        FPDF_PAGEOBJECT y = i >= 0 ? FPDFPage_GetObject(page, i) : nullptr;
        if (y == nullptr || !FPDFPage_RemoveObject(page, y)) {
            ok = false;
        } else {
            s.baru.push_back(y);
            if (s.gambarAsal != nullptr) {
                tandaiKembali(doc, s.gambarAsal, s.id);
                // Berhasil = milik halaman; gagal = sudah dibuang PDFium.
                ok = FPDFPage_InsertObjectAtIndex(page, s.gambarAsal, static_cast<size_t>(i));
                s.gambarAsal = nullptr;
            }
        }
    }
    ok = ok && FPDFPage_GenerateContent(page);
    FPDF_ClosePage(page);
    s.diurung = true;
    return ok;
}

bool ulangGambar(FPDF_DOCUMENT doc, Suntingan& s) {
    FPDF_PAGE page = FPDF_LoadPage(doc, s.halaman);
    if (page == nullptr) return false;
    bool ok = true;
    if (s.jenisGambar == GAMBAR_UBAH) {
        const int i = cariBertanda(page, s.id, PERAN_UBAH);
        if (i < 0) ok = false;
        else aturLetak(FPDFPage_GetObject(page, i), s.lama, s.letakBaru);
    } else if (s.baru.empty()) {
        ok = false;
    } else {
        FPDF_PAGEOBJECT y = s.baru.front();
        size_t k = static_cast<size_t>(FPDFPage_CountObjects(page));  // TAMBAH: paling atas
        if (s.jenisGambar != GAMBAR_TAMBAH) {
            const int i = cariBertanda(page, s.id, -1);
            FPDF_PAGEOBJECT x = i >= 0 ? FPDFPage_GetObject(page, i) : nullptr;
            if (x == nullptr || !FPDFPage_RemoveObject(page, x)) {
                ok = false;
            } else {
                s.gambarAsal = x;
                k = static_cast<size_t>(i);
            }
        }
        if (ok) {
            ok = FPDFPage_InsertObjectAtIndex(page, y, k);
            s.baru.clear();
        }
    }
    ok = ok && FPDFPage_GenerateContent(page);
    FPDF_ClosePage(page);
    s.diurung = false;
    return ok;
}

}  // namespace

Suntingan::~Suntingan() {
    for (FPDF_PAGEOBJECT o : asal) FPDFPageObj_Destroy(o);
    for (FPDF_PAGEOBJECT o : baru) FPDFPageObj_Destroy(o);
    if (gambarAsal != nullptr) FPDFPageObj_Destroy(gambarAsal);
}

HasilSunting sunting(FPDF_DOCUMENT doc, int halaman, const std::vector<int>& potongan, const std::vector<FPDF_WCHAR>& lama,
                     const std::vector<FPDF_WCHAR>& baru, int id) {
    HasilSunting hasil;
    if (potongan.empty() || potongan.size() > MAKS_HURUF || baru.size() > MAKS_HURUF) return hasil;
    FPDF_PAGE page = FPDF_LoadPage(doc, halaman);
    if (page == nullptr) return hasil;
    FPDF_TEXTPAGE tp = FPDFText_LoadPage(page);
    if (tp == nullptr) {
        FPDF_ClosePage(page);
        return hasil;
    }
    const std::vector<Huruf> huruf = bacaHuruf(tp);
    const auto peta = petaIndeks(objekHalaman(page));
    const std::vector<unsigned int> kode = rapikan(baru);
    int galat = SUNTING_OK;
    for (int k : potongan) {
        if (k < 0 || k >= static_cast<int>(huruf.size()) || !isi(huruf[static_cast<size_t>(k)])) {
            galat = SUNTING_TAK_BISA;
            break;
        }
        const Huruf& h = huruf[static_cast<size_t>(k)];
        if (!peta.count(h.objek) || tanpaUnicode(h.kode) || h.galatUnicode) galat = SUNTING_TAK_BISA;
    }
    // Halaman berubah sejak potongan dipilih: tolak.
    if (galat == SUNTING_OK && teksPotongan(huruf, potongan) != lama) galat = SUNTING_TAK_BISA;
    Beda b;
    std::string nama;
    FPDF_FONT font = nullptr;
    if (galat == SUNTING_OK) {
        b = hitungBeda(huruf, potongan, kode);
        if (b.acuan < 0) galat = SUNTING_TAK_BISA;
        else {
            nama = namaFont(tp, b.acuan);
            font = huruf[static_cast<size_t>(b.acuan)].font;
        }
    }
    if (galat != SUNTING_OK || b.tetap) {
        FPDFText_ClosePage(tp);
        FPDF_ClosePage(page);
        hasil.galat = galat;
        return hasil;
    }
    if (huruf[static_cast<size_t>(potongan.front())].samar) {
        // Lapisan OCR di atas gambar: ditutup lalu ditulis ulang dengan font standar.
        FPDFText_ClosePage(tp);
        FPDF_ClosePage(page);
        for (unsigned int c : kode) {
            if (!spasi(c) && !winAnsi(c)) {
                hasil.galat = SUNTING_HURUF;
                hasil.huruf = c;
                return hasil;
            }
        }
        Rencana r;
        r.cara = Cara::STANDAR_SATU;
        r.gambar = true;
        return jalankan(doc, halaman, potongan, r, Gaya(), kode, kode, id);
    }

    // Huruf kata baru. Font asli dipakai bila sanggup: font yang disematkan sebagian
    // (subset) hanya punya glif huruf yang pernah dipakai. Glif yang tak ada lebarnya 0;
    // font bertanda subset (ABCDEF+Nama) juga harus pernah menampilkan huruf itu.
    // Font dibaca selagi halamannya masih terbuka (dimiliki objek teks halaman itu).
    std::vector<unsigned int> perlu;
    std::unordered_set<unsigned int> set;
    for (size_t i = b.samaDepan; i < b.ujungBaru(); ++i) {
        for (unsigned int c : b.baru[i]) {
            if (set.insert(c).second) perlu.push_back(c);
        }
    }
    const bool adaSpasi = b.ujungBaru() > b.samaDepan + 1;
    Rencana r;
    r.cara = Cara::ASLI_SATU;
    if (font != nullptr && FPDFFont_GetIsEmbedded(font) == 1) {
        const bool bertanda = subset(nama);
        std::unordered_set<unsigned int> kenal;
        if (bertanda) {
            std::unordered_set<unsigned int> cari(perlu.begin(), perlu.end());
            if (adaSpasi) cari.insert(' ');
            kenal = hurufDikenal(doc, halaman, nama, cari);
        }
        auto ada = [&](unsigned int c) {
            float w = 0;
            return FPDFFont_GetGlyphWidth(font, c, 12, &w) && w > 0 && (!bertanda || kenal.count(c) > 0);
        };
        if (!std::all_of(perlu.begin(), perlu.end(), ada)) {
            r.cara = Cara::STANDAR_SATU;
        } else if (adaSpasi && !ada(' ')) {
            r.cara = Cara::ASLI_KATA;
            r.spasiFont = false;
        }
    }
    FPDFText_ClosePage(tp);
    FPDF_ClosePage(page);
    if (r.cara == Cara::STANDAR_SATU) {
        for (unsigned int c : perlu) {
            if (!winAnsi(c)) {
                hasil.galat = SUNTING_HURUF;
                hasil.huruf = c;
                return hasil;
            }
        }
    }
    return jalankan(doc, halaman, potongan, r, Gaya(), kode, perlu, id);
}

HasilSunting tambahTeks(FPDF_DOCUMENT doc, int halaman, const FS_MATRIX& m, float ukuran,
                        const std::vector<FPDF_WCHAR>& baru, int id) {
    HasilSunting hasil;
    const std::vector<unsigned int> kode = rapikan(baru);
    if (kode.empty() || kode.size() > MAKS_HURUF) return hasil;
    for (unsigned int c : kode) {
        if (!winAnsi(c)) {
            hasil.galat = SUNTING_HURUF;
            hasil.huruf = c;
            return hasil;
        }
    }
    if (ukuran <= 0) {
        // Ukuran teks yang paling umum di halaman (median), supaya serasi dengan isinya.
        std::vector<float> semua;
        FPDF_PAGE page = FPDF_LoadPage(doc, halaman);
        if (page == nullptr) return hasil;
        FPDF_TEXTPAGE tp = FPDFText_LoadPage(page);
        if (tp != nullptr) {
            for (const Huruf& h : bacaHuruf(tp)) {
                if (isi(h) && h.ukuran > 0) semua.push_back(h.ukuran);
            }
            FPDFText_ClosePage(tp);
        }
        FPDF_ClosePage(page);
        ukuran = 11;
        if (!semua.empty()) {
            std::nth_element(semua.begin(), semua.begin() + static_cast<long>(semua.size() / 2), semua.end());
            ukuran = semua[semua.size() / 2];
        }
    }
    ukuran = std::clamp(ukuran, 4.f, 72.f);
    Gaya gaya;
    gaya.ukuran = ukuran;
    // Titik yang diketuk = tengah tinggi huruf besar; garis dasar sedikit di bawahnya.
    const float turun = 0.35f * ukuran;
    gaya.m = {m.a, m.b, m.c, m.d, m.e - m.c * turun, m.f - m.d * turun};
    Rencana r;
    r.cara = Cara::STANDAR_SATU;
    return jalankan(doc, halaman, {}, r, gaya, kode, kode, id);
}

bool urungkan(FPDF_DOCUMENT doc, Suntingan& s) {
    if (s.diurung) return false;
    if (s.jenisGambar >= 0) return urungGambar(doc, s);
    FPDF_PAGE page = FPDF_LoadPage(doc, s.halaman);
    if (page == nullptr) return false;
    // Objek baru dicabut tetapi tidak dibuang: dipasang lagi bila diulang.
    for (int i = FPDFPage_CountObjects(page) - 1; i >= 0; --i) {
        FPDF_PAGEOBJECT o = FPDFPage_GetObject(page, i);
        const auto tanda = bacaTanda(o);
        if (tanda.first == s.id && tanda.second == PERAN_BARU && FPDFPage_RemoveObject(page, o)) s.baru.push_back(o);
    }
    std::reverse(s.baru.begin(), s.baru.end());  // urutan gambar semula
    for (const Suntingan::HurufAsal& h : s.diganti) {
        FPDF_PAGEOBJECT o = salinHuruf(doc, h.objek, h.kode, h.ox, h.oy, h.m);
        if (o == nullptr) continue;
        if (FPDF_PAGEOBJECTMARK t = FPDFPageObj_AddMark(o, TANDA_KEMBALI); t != nullptr) FPDFPageObjMark_SetIntParam(doc, o, t, "id", s.id);
        FPDFPage_InsertObject(page, o);
    }
    const bool ok = FPDFPage_GenerateContent(page);
    FPDF_ClosePage(page);
    s.diurung = true;
    return ok;
}

bool ulangi(FPDF_DOCUMENT doc, Suntingan& s) {
    if (!s.diurung) return false;
    if (s.jenisGambar >= 0) return ulangGambar(doc, s);
    FPDF_PAGE page = FPDF_LoadPage(doc, s.halaman);
    if (page == nullptr) return false;
    for (int i = FPDFPage_CountObjects(page) - 1; i >= 0; --i) {
        FPDF_PAGEOBJECT o = FPDFPage_GetObject(page, i);
        if (idKembali(o) == s.id && FPDFPage_RemoveObject(page, o)) FPDFPageObj_Destroy(o);
    }
    for (FPDF_PAGEOBJECT o : s.baru) FPDFPage_InsertObject(page, o);  // kini milik halaman
    s.baru.clear();
    const bool ok = FPDFPage_GenerateContent(page);
    FPDF_ClosePage(page);
    s.diurung = false;
    return ok;
}

std::vector<InfoGambar> daftarGambar(FPDF_PAGE page) {
    std::vector<InfoGambar> hasil;
    const FS_MATRIX satuan{1, 0, 0, 1, 0, 0};
    const int n = FPDFPage_CountObjects(page);
    for (int i = 0; i < n; ++i) {
        FPDF_PAGEOBJECT o = FPDFPage_GetObject(page, i);
        if (o != nullptr) kumpulkanGambar(o, satuan, i, 0, hasil);
    }
    return hasil;
}

HasilSunting ubahGambar(FPDF_DOCUMENT doc, int halaman, int jenis, int indeks, const FS_MATRIX& lama, const FS_MATRIX& baru,
                        const IsiGambar* isi, int id) {
    HasilSunting hasil;
    if (jenis < GAMBAR_UBAH || jenis > GAMBAR_TAMBAH) return hasil;
    if (jenis != GAMBAR_HAPUS && !letakWajar(baru)) {
        hasil.galat = SUNTING_TAK_BISA;
        return hasil;
    }
    if ((jenis == GAMBAR_GANTI || jenis == GAMBAR_TAMBAH) && (isi == nullptr || (isi->jpeg == nullptr && isi->bgra == nullptr))) {
        hasil.galat = SUNTING_FORMAT;
        return hasil;
    }
    if (jenis == GAMBAR_UBAH && letakSama(lama, baru, LETAK_TETAP)) {
        hasil.galat = SUNTING_OK;
        return hasil;
    }
    OpGambar op;
    op.jenis = jenis;
    op.indeks = indeks;
    op.lama = lama;
    op.baru = baru;
    op.isi = isi;
    return jalankanGambar(doc, halaman, op, id);
}

std::vector<uint8_t> jpegAsli(FPDF_PAGE page, FPDF_PAGEOBJECT o) {
    std::vector<uint8_t> data;
    if (o == nullptr || FPDFPageObj_GetType(o) != FPDF_PAGEOBJ_IMAGE || FPDFImageObj_GetImageFilterCount(o) != 1) return data;
    char filter[32] = {0};
    const unsigned long n = FPDFImageObj_GetImageFilter(o, 0, filter, sizeof(filter));
    if (n == 0 || n > sizeof(filter) || std::strcmp(filter, "DCTDecode") != 0) return data;
    // CMYK (sering terbalik di PDF), Lab, berpalet, atau bertopeng/transparan: JPEG apa adanya akan tampil lain.
    FPDF_IMAGEOBJ_METADATA md{};
    if (!FPDFImageObj_GetImageMetadata(o, page, &md) || FPDFPageObj_HasTransparency(o)) return data;
    const bool warna = md.colorspace == FPDF_COLORSPACE_DEVICERGB || md.colorspace == FPDF_COLORSPACE_DEVICEGRAY ||
                       (md.colorspace == FPDF_COLORSPACE_ICCBASED && (md.bits_per_pixel == 24 || md.bits_per_pixel == 8));
    if (!warna) return data;
    const unsigned long panjang = FPDFImageObj_GetImageDataRaw(o, nullptr, 0);
    if (panjang < 4 || panjang > 200UL * 1024 * 1024) return data;
    data.resize(panjang);
    if (FPDFImageObj_GetImageDataRaw(o, data.data(), panjang) != panjang || data[0] != 0xFF || data[1] != 0xD8) data.clear();
    return data;
}

}  // namespace lark
