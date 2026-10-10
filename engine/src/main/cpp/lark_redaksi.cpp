// Lark Engine — redaksi (lihat lark_redaksi.h).
#include "lark_redaksi.h"

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <unordered_map>
#include <unordered_set>
#include <vector>

#include "fpdf_annot.h"
#include "fpdf_edit.h"
#include "fpdf_ppo.h"
#include "fpdf_text.h"

#ifdef __ANDROID__
#include <android/log.h>
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, "LarkRedaksi", __VA_ARGS__)
#else
#include <cstdio>
#define LOGW(...) (std::fprintf(stderr, "[redaksi] " __VA_ARGS__), std::fputc('\n', stderr))
#endif

namespace lark {
namespace {

// Resolusi halaman yang diratakan; sisi terpanjang dibatasi supaya memori aman.
constexpr float DPI_RATA = 200;
constexpr int SISI_MAKS_RATA = 3000;

// Huruf dianggap kena bila titik tengahnya di area atau sebagian besar tertutup.
constexpr float TUTUP_HURUF = 0.4f;
// Gambar vektor dibuang bila setidaknya separuhnya di dalam area.
constexpr float TUTUP_VEKTOR = 0.5f;

KotakPdf dariRect(const FS_RECTF& r) {
    return {std::min(r.left, r.right), std::min(r.bottom, r.top), std::max(r.left, r.right), std::max(r.bottom, r.top)};
}

float luas(const KotakPdf& k) {
    return std::max(0.f, k.kanan - k.kiri) * std::max(0.f, k.atas - k.bawah);
}

float iris(const KotakPdf& a, const KotakPdf& b) {
    const float w = std::min(a.kanan, b.kanan) - std::max(a.kiri, b.kiri);
    const float h = std::min(a.atas, b.atas) - std::max(a.bawah, b.bawah);
    return (w > 0 && h > 0) ? w * h : 0;
}

bool beririsan(const KotakPdf& k, const std::vector<KotakPdf>& area) {
    for (const KotakPdf& a : area) {
        if (k.kiri <= a.kanan && k.kanan >= a.kiri && k.bawah <= a.atas && k.atas >= a.bawah) return true;
    }
    return false;
}

bool titikDalam(float x, float y, const std::vector<KotakPdf>& area) {
    for (const KotakPdf& a : area) {
        if (x >= a.kiri && x <= a.kanan && y >= a.bawah && y <= a.atas) return true;
    }
    return false;
}

// Pecahan kotak yang tertutup area (area yang tumpang-tindih bisa terhitung dua kali; dibatasi 1).
float tertutup(const KotakPdf& k, const std::vector<KotakPdf>& area) {
    const float l = luas(k);
    if (l <= 0) return titikDalam((k.kiri + k.kanan) / 2, (k.bawah + k.atas) / 2, area) ? 1.f : 0.f;
    float t = 0;
    for (const KotakPdf& a : area) t += iris(k, a);
    return std::min(1.f, t / l);
}

bool hurufKena(const KotakPdf& k, const std::vector<KotakPdf>& area) {
    return titikDalam((k.kiri + k.kanan) / 2, (k.bawah + k.atas) / 2, area) || tertutup(k, area) >= TUTUP_HURUF;
}

// p lalu q (konvensi PDF: titik baris × matriks).
FS_MATRIX kali(const FS_MATRIX& p, const FS_MATRIX& q) {
    return {p.a * q.a + p.b * q.c, p.a * q.b + p.b * q.d, p.c * q.a + p.d * q.c, p.c * q.b + p.d * q.d,
            p.e * q.a + p.f * q.c + q.e, p.e * q.b + p.f * q.d + q.f};
}

FS_POINTF terapkan(const FS_MATRIX& m, float x, float y) {
    return {x * m.a + y * m.c + m.e, x * m.b + y * m.d + m.f};
}

bool balik(const FS_MATRIX& m, FS_MATRIX& hasil) {
    const double det = static_cast<double>(m.a) * m.d - static_cast<double>(m.b) * m.c;
    if (std::fabs(det) < 1e-12) return false;
    hasil = {static_cast<float>(m.d / det), static_cast<float>(-m.b / det), static_cast<float>(-m.c / det),
             static_cast<float>(m.a / det), static_cast<float>((m.c * m.f - m.d * m.e) / det),
             static_cast<float>((m.b * m.e - m.a * m.f) / det)};
    return true;
}

// Kotak [k] dipetakan [m], lalu dibungkus kotak tegak.
KotakPdf petakan(const FS_MATRIX& m, const KotakPdf& k) {
    const FS_POINTF p[4] = {terapkan(m, k.kiri, k.bawah), terapkan(m, k.kanan, k.bawah), terapkan(m, k.kiri, k.atas),
                            terapkan(m, k.kanan, k.atas)};
    KotakPdf b{p[0].x, p[0].y, p[0].x, p[0].y};
    for (const FS_POINTF& q : p) {
        b.kiri = std::min(b.kiri, q.x);
        b.kanan = std::max(b.kanan, q.x);
        b.bawah = std::min(b.bawah, q.y);
        b.atas = std::max(b.atas, q.y);
    }
    return b;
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

bool kosongAtauSpasi(unsigned int kode) {
    return kode <= 0x20 || kode == 0xA0 || kode == 0xFFFE || kode == 0xFFFF || (kode >= 0x2000 && kode <= 0x200B) || kode == 0x3000;
}

// Objek halaman beserta induknya (form XObject) dan batasnya di ruang halaman.
struct Simpul {
    FPDF_PAGEOBJECT obj = nullptr;
    FPDF_PAGEOBJECT induk = nullptr;  // null = langsung di halaman
    int jenis = 0;
    KotakPdf batas;
};

void kumpulkan(FPDF_PAGEOBJECT obj, FPDF_PAGEOBJECT induk, const FS_MATRIX& ruang, int dalam, std::vector<Simpul>& keluar) {
    Simpul s;
    s.obj = obj;
    s.induk = induk;
    s.jenis = FPDFPageObj_GetType(obj);
    float l = 0, b = 0, r = 0, t = 0;
    if (FPDFPageObj_GetBounds(obj, &l, &b, &r, &t)) s.batas = petakan(ruang, {l, b, r, t});
    keluar.push_back(s);
    if (s.jenis != FPDF_PAGEOBJ_FORM || dalam > 12) return;
    FS_MATRIX m{1, 0, 0, 1, 0, 0};
    FPDFPageObj_GetMatrix(obj, &m);
    const FS_MATRIX anak = kali(m, ruang);
    const int n = FPDFFormObj_CountObjects(obj);
    for (int i = 0; i < n; ++i) {
        FPDF_PAGEOBJECT o = FPDFFormObj_GetObject(obj, static_cast<unsigned long>(i));
        if (o != nullptr) kumpulkan(o, obj, anak, dalam + 1, keluar);
    }
}

std::vector<Simpul> pohon(FPDF_PAGE page) {
    std::vector<Simpul> hasil;
    const FS_MATRIX satu{1, 0, 0, 1, 0, 0};
    const int n = FPDFPage_CountObjects(page);
    for (int i = 0; i < n; ++i) {
        FPDF_PAGEOBJECT o = FPDFPage_GetObject(page, i);
        if (o != nullptr) kumpulkan(o, nullptr, satu, 0, hasil);
    }
    return hasil;
}

int indeksDi(FPDF_PAGE page, FPDF_PAGEOBJECT obj) {
    const int n = FPDFPage_CountObjects(page);
    for (int i = 0; i < n; ++i) {
        if (FPDFPage_GetObject(page, i) == obj) return i;
    }
    return -1;
}

struct Huruf {
    FPDF_PAGEOBJECT objek = nullptr;  // null = huruf buatan PDFium (spasi/baris baru)
    unsigned int kode = 0;
    KotakPdf kotak;
    double ox = 0, oy = 0;
    FS_MATRIX m{1, 0, 0, 1, 0, 0};
    bool kena = false;
};

std::vector<Huruf> bacaHuruf(FPDF_PAGE page, const std::vector<KotakPdf>& area) {
    std::vector<Huruf> hasil;
    FPDF_TEXTPAGE tp = FPDFText_LoadPage(page);
    if (tp == nullptr) return hasil;
    const int n = FPDFText_CountChars(tp);
    hasil.resize(static_cast<size_t>(std::max(0, n)));
    for (int i = 0; i < n; ++i) {
        Huruf& h = hasil[static_cast<size_t>(i)];
        h.objek = FPDFText_GetTextObject(tp, i);
        h.kode = FPDFText_GetUnicode(tp, i);
        FS_RECTF r{};
        if (FPDFText_GetLooseCharBox(tp, i, &r)) h.kotak = dariRect(r);
        FPDFText_GetCharOrigin(tp, i, &h.ox, &h.oy);
        FPDFText_GetMatrix(tp, i, &h.m);
        h.kena = h.objek != nullptr && hurufKena(h.kotak, area);
    }
    FPDFText_ClosePage(tp);
    return hasil;
}

// Kata (huruf berurutan di luar area) untuk lapisan teks tak terlihat halaman yang diratakan.
// Huruf yang menyentuh area dilewati: glif pengganti yang direntangkan bisa sedikit
// bergeser dan tak boleh sampai terbaca di dalam area.
struct Kata {
    KotakPdf kotak;
    std::vector<FPDF_WCHAR> teks;
};

std::vector<Kata> kataSisa(const std::vector<Huruf>& huruf, const std::vector<KotakPdf>& area) {
    std::vector<Kata> hasil;
    Kata kini;
    std::vector<const Huruf*> isi;
    auto tutup = [&]() {
        if (isi.empty()) return;
        if (!beririsan(kini.kotak, area)) {
            for (const Huruf* h : isi) tambahUtf16(kini.teks, h->kode);
            kini.teks.push_back(0);
            hasil.push_back(std::move(kini));
        } else {
            // Kotak kata melintasi area (area sempit di antara huruf): per huruf saja.
            for (const Huruf* h : isi) {
                Kata k;
                k.kotak = h->kotak;
                tambahUtf16(k.teks, h->kode);
                k.teks.push_back(0);
                hasil.push_back(std::move(k));
            }
        }
        kini = Kata();
        isi.clear();
    };
    for (const Huruf& h : huruf) {
        if (h.objek == nullptr || h.kena || kosongAtauSpasi(h.kode) || luas(h.kotak) <= 0 || beririsan(h.kotak, area)) {
            tutup();
            continue;
        }
        // Huruf berjauhan (baris lain, atau celah lebar) = kata baru.
        if (!isi.empty()) {
            const float tinggi = std::max(h.kotak.atas - h.kotak.bawah, 1.f);
            if (h.kotak.kiri - kini.kotak.kanan > tinggi || h.kotak.kanan < kini.kotak.kiri ||
                std::fabs(h.kotak.bawah - kini.kotak.bawah) > tinggi / 2) {
                tutup();
            }
        }
        if (isi.empty()) {
            kini.kotak = h.kotak;
        } else {
            kini.kotak.kiri = std::min(kini.kotak.kiri, h.kotak.kiri);
            kini.kotak.kanan = std::max(kini.kotak.kanan, h.kotak.kanan);
            kini.kotak.bawah = std::min(kini.kotak.bawah, h.kotak.bawah);
            kini.kotak.atas = std::max(kini.kotak.atas, h.kotak.atas);
        }
        isi.push_back(&h);
    }
    tutup();
    return hasil;
}

// Huruf tak terlihat (Helvetica, mode render 3) direntangkan ke kotaknya: tetap bisa dicari dan disalin.
bool tambahKataTersembunyi(FPDF_DOCUMENT doc, FPDF_PAGE page, const Kata& k) {
    FPDF_PAGEOBJECT obj = FPDFPageObj_NewTextObj(doc, "Helvetica", 1.0f);
    if (obj == nullptr) return false;
    float l = 0, b = 0, r = 0, t = 0;
    if (!FPDFText_SetText(obj, k.teks.data()) || !FPDFTextObj_SetTextRenderMode(obj, FPDF_TEXTRENDERMODE_INVISIBLE) ||
        !FPDFPageObj_GetBounds(obj, &l, &b, &r, &t) || r - l <= 0.0001f) {
        FPDFPageObj_Destroy(obj);
        return false;
    }
    // Helvetica 1 pt: tinggi glif ~0,93 em (naik 0,718 + turun 0,207).
    const float sx = (k.kotak.kanan - k.kotak.kiri) / (r - l);
    const float sy = (k.kotak.atas - k.kotak.bawah) / 0.93f;
    const FS_MATRIX m{sx, 0, 0, sy, k.kotak.kiri - l * sx, k.kotak.bawah + 0.207f * sy};
    FPDFPageObj_TransformF(obj, &m);
    FPDFPage_InsertObject(page, obj);
    return true;
}

// Isian formulir: nilai dan tampilannya ikut dibuang (anotasinya bisa tetap dirujuk AcroForm).
void kosongkanIsian(FPDF_ANNOTATION a) {
    if (FPDFAnnot_GetSubtype(a) != FPDF_ANNOT_WIDGET) return;
    const FPDF_WCHAR kosong[1] = {0};
    FPDFAnnot_SetStringValue(a, "V", kosong);
    for (FPDF_ANNOT_APPEARANCEMODE mode : {FPDF_ANNOT_APPEARANCEMODE_NORMAL, FPDF_ANNOT_APPEARANCEMODE_ROLLOVER,
                                            FPDF_ANNOT_APPEARANCEMODE_DOWN}) {
        FPDFAnnot_SetAP(a, mode, nullptr);
    }
}

// Buang anotasi yang menyentuh area, beserta pasangan popup/induknya (isi catatan ada di induk).
int buangAnotasi(FPDF_PAGE page, const std::vector<KotakPdf>& area, bool semua) {
    const int n = FPDFPage_GetAnnotCount(page);
    if (n <= 0) return 0;
    std::vector<bool> buang(static_cast<size_t>(n), semua);
    if (!semua) {
        for (int i = 0; i < n; ++i) {
            FPDF_ANNOTATION a = FPDFPage_GetAnnot(page, i);
            if (a == nullptr) continue;
            FS_RECTF r{};
            if (FPDFAnnot_GetRect(a, &r) && beririsan(dariRect(r), area)) buang[static_cast<size_t>(i)] = true;
            FPDFPage_CloseAnnot(a);
        }
        const std::vector<bool> awal = buang;
        for (int i = 0; i < n; ++i) {
            if (!awal[static_cast<size_t>(i)]) continue;
            FPDF_ANNOTATION a = FPDFPage_GetAnnot(page, i);
            if (a == nullptr) continue;
            for (const char* kunci : {"Popup", "Parent"}) {
                FPDF_ANNOTATION pasangan = FPDFAnnot_GetLinkedAnnot(a, kunci);
                if (pasangan == nullptr) continue;
                const int j = FPDFPage_GetAnnotIndex(page, pasangan);
                if (j >= 0 && j < n) buang[static_cast<size_t>(j)] = true;
                FPDFPage_CloseAnnot(pasangan);
            }
            FPDFPage_CloseAnnot(a);
        }
    }
    int dibuang = 0;
    for (int i = n - 1; i >= 0; --i) {
        if (!buang[static_cast<size_t>(i)]) continue;
        FPDF_ANNOTATION a = FPDFPage_GetAnnot(page, i);
        if (a != nullptr) {
            kosongkanIsian(a);
            FPDFPage_CloseAnnot(a);
        }
        if (FPDFPage_RemoveAnnot(page, i)) ++dibuang;
    }
    return dibuang;
}

void kotakHitam(FPDF_PAGE page, const std::vector<KotakPdf>& area) {
    for (const KotakPdf& k : area) {
        FPDF_PAGEOBJECT r = FPDFPageObj_CreateNewRect(k.kiri, k.bawah, k.kanan - k.kiri, k.atas - k.bawah);
        if (r == nullptr) continue;
        FPDFPageObj_SetFillColor(r, 0, 0, 0, 255);
        FPDFPath_SetDrawMode(r, FPDF_FILLMODE_WINDING, 0);
        FPDFPage_InsertObject(page, r);
    }
}

// Piksel gambar di area dihitamkan, pada salinan baru: aliran gambar asli bisa
// dipakai halaman lain dan tak boleh ikut berubah. Null bila gagal.
FPDF_PAGEOBJECT gambarTerredaksi(FPDF_DOCUMENT doc, FPDF_PAGE page, FPDF_PAGEOBJECT asal, const std::vector<KotakPdf>& area) {
    FS_MATRIX m{};
    FS_MATRIX balikM{};
    if (!FPDFPageObj_GetMatrix(asal, &m) || !balik(m, balikM)) return nullptr;
    FPDF_BITMAP bmp = FPDFImageObj_GetBitmap(asal);
    if (bmp == nullptr) return nullptr;
    const int w = FPDFBitmap_GetWidth(bmp), h = FPDFBitmap_GetHeight(bmp), stride = FPDFBitmap_GetStride(bmp);
    const int format = FPDFBitmap_GetFormat(bmp);
    auto* px = static_cast<uint8_t*>(FPDFBitmap_GetBuffer(bmp));
    const int bpp = format == FPDFBitmap_Gray ? 1 : format == FPDFBitmap_BGR ? 3 : (format == FPDFBitmap_BGRx || format == FPDFBitmap_BGRA) ? 4 : 0;
    if (px == nullptr || bpp == 0 || w <= 0 || h <= 0) {
        FPDFBitmap_Destroy(bmp);
        return nullptr;
    }
    for (const KotakPdf& a : area) {
        // Area → ruang satuan gambar (0–1); baris piksel pertama = sisi atas (v = 1).
        const KotakPdf u = petakan(balikM, a);
        const float u0 = std::clamp(u.kiri, 0.f, 1.f), u1 = std::clamp(u.kanan, 0.f, 1.f);
        const float v0 = std::clamp(u.bawah, 0.f, 1.f), v1 = std::clamp(u.atas, 0.f, 1.f);
        if (u1 <= u0 || v1 <= v0) continue;
        const int x0 = std::max(0, static_cast<int>(std::floor(u0 * w)) - 1);
        const int x1 = std::min(w, static_cast<int>(std::ceil(u1 * w)) + 1);
        const int y0 = std::max(0, static_cast<int>(std::floor((1 - v1) * h)) - 1);
        const int y1 = std::min(h, static_cast<int>(std::ceil((1 - v0) * h)) + 1);
        for (int y = y0; y < y1; ++y) {
            uint8_t* baris = px + static_cast<size_t>(y) * stride;
            for (int x = x0; x < x1; ++x) {
                uint8_t* p = baris + static_cast<size_t>(x) * bpp;
                for (int k = 0; k < bpp; ++k) p[k] = 0;
                if (format == FPDFBitmap_BGRA) p[3] = 255;
            }
        }
    }
    FPDF_PAGEOBJECT baru = FPDFPageObj_NewImageObj(doc);
    FPDF_PAGE halaman[1] = {page};
    const bool ok = baru != nullptr && FPDFImageObj_SetBitmap(halaman, 1, baru, bmp) && FPDFPageObj_SetMatrix(baru, &m);
    FPDFBitmap_Destroy(bmp);
    if (!ok) {
        if (baru != nullptr) FPDFPageObj_Destroy(baru);
        return nullptr;
    }
    return baru;
}

struct HurufBaru {
    FPDF_PAGEOBJECT obj;
    std::vector<FPDF_WCHAR> teks;  // tanpa NUL
    KotakPdf kotak;                // kotak huruf asli, untuk memeriksa posisi
};

// Satu huruf yang tak kena, ditulis ulang dengan font, ukuran, warna, dan mode render objek asalnya.
FPDF_PAGEOBJECT tulisUlang(FPDF_DOCUMENT doc, FPDF_PAGEOBJECT asal, const Huruf& h) {
    float ukuran = 0;
    FPDF_FONT font = FPDFTextObj_GetFont(asal);
    if (font == nullptr || !FPDFTextObj_GetFontSize(asal, &ukuran) || ukuran <= 0) return nullptr;
    FPDF_PAGEOBJECT t = FPDFPageObj_CreateTextObj(doc, font, ukuran);
    if (t == nullptr) return nullptr;
    std::vector<FPDF_WCHAR> s;
    tambahUtf16(s, h.kode);
    s.push_back(0);
    if (!FPDFText_SetText(t, s.data())) {
        FPDFPageObj_Destroy(t);
        return nullptr;
    }
    const FS_MATRIX m{h.m.a, h.m.b, h.m.c, h.m.d, static_cast<float>(h.ox), static_cast<float>(h.oy)};
    FPDFPageObj_SetMatrix(t, &m);
    unsigned int r = 0, g = 0, b = 0, a = 255;
    if (FPDFPageObj_GetFillColor(asal, &r, &g, &b, &a)) FPDFPageObj_SetFillColor(t, r, g, b, a);
    if (FPDFPageObj_GetStrokeColor(asal, &r, &g, &b, &a)) FPDFPageObj_SetStrokeColor(t, r, g, b, a);
    float tebal = 0;
    if (FPDFPageObj_GetStrokeWidth(asal, &tebal)) FPDFPageObj_SetStrokeWidth(t, tebal);
    const FPDF_TEXT_RENDERMODE mode = FPDFTextObj_GetTextRenderMode(asal);
    if (mode != FPDF_TEXTRENDERMODE_UNKNOWN) FPDFTextObj_SetTextRenderMode(t, mode);
    return t;
}

bool posisiCocok(FPDF_PAGEOBJECT t, const KotakPdf& asli) {
    float l = 0, b = 0, r = 0, a = 0;
    if (!FPDFPageObj_GetBounds(t, &l, &b, &r, &a)) return false;
    const float lebar = std::max(asli.kanan - asli.kiri, 1.f), tinggi = std::max(asli.atas - asli.bawah, 1.f);
    const float dx = std::fabs((l + r) / 2 - (asli.kiri + asli.kanan) / 2);
    const float dy = std::fabs((b + a) / 2 - (asli.bawah + asli.atas) / 2);
    return dx <= std::max(2.f, lebar * 0.6f) && dy <= std::max(2.f, tinggi * 0.6f);
}

// Cara biasa (vektor). False = tak bisa dijamin; halaman tak diubah sama sekali.
// [tambahan] = indeks objek teks halaman lain yang ikut ditulis ulang per huruf (lihat objekBergeser).
bool redaksiVektor(FPDF_DOCUMENT doc, FPDF_PAGE page, const std::vector<KotakPdf>& area, const std::vector<Huruf>& huruf,
                   const std::vector<Simpul>& simpul, const std::vector<int>& tambahan, HasilRedaksi& hasil) {
    std::unordered_set<FPDF_PAGEOBJECT> teksKena;
    for (const Huruf& h : huruf) {
        if (h.kena) teksKena.insert(h.objek);
    }
    for (int i : tambahan) {
        FPDF_PAGEOBJECT o = FPDFPage_GetObject(page, i);
        if (o != nullptr && FPDFPageObj_GetType(o) == FPDF_PAGEOBJ_TEXT) teksKena.insert(o);
    }
    std::unordered_map<FPDF_PAGEOBJECT, const Simpul*> cari;
    for (const Simpul& s : simpul) cari[s.obj] = &s;

    std::vector<FPDF_PAGEOBJECT> gambarAsal, buangVektor;
    for (const Simpul& s : simpul) {
        switch (s.jenis) {
            case FPDF_PAGEOBJ_TEXT:
                if (teksKena.count(s.obj) && s.induk != nullptr) return false;
                break;
            case FPDF_PAGEOBJ_IMAGE:
                if (!beririsan(s.batas, area)) break;
                // Gambar di dalam form XObject atau bertopeng/transparan: piksel aslinya tak bisa diganti dengan aman.
                if (s.induk != nullptr || FPDFPageObj_HasTransparency(s.obj)) return false;
                gambarAsal.push_back(s.obj);
                break;
            case FPDF_PAGEOBJ_PATH:
            case FPDF_PAGEOBJ_SHADING:
                if (tertutup(s.batas, area) < TUTUP_VEKTOR) break;
                if (s.induk != nullptr) return false;
                buangVektor.push_back(s.obj);
                break;
            default:
                break;
        }
    }
    for (FPDF_PAGEOBJECT o : teksKena) {
        if (!cari.count(o)) return false;  // objek huruf tak ditemukan di halaman
    }

    // 1. Siapkan gambar pengganti (belum dipasang).
    std::vector<std::pair<FPDF_PAGEOBJECT, FPDF_PAGEOBJECT>> gambar;  // asal, baru
    auto batalGambar = [&]() {
        for (auto& g : gambar) FPDFPageObj_Destroy(g.second);
    };
    for (FPDF_PAGEOBJECT g : gambarAsal) {
        FPDF_PAGEOBJECT baru = gambarTerredaksi(doc, page, g, area);
        if (baru == nullptr) {
            batalGambar();
            return false;
        }
        gambar.emplace_back(g, baru);
    }

    // 2. Tulis ulang huruf yang tak kena dari objek teks yang kena, sisipkan tepat sebelum objek asalnya.
    std::vector<HurufBaru> baru;
    auto batalTeks = [&]() {
        for (HurufBaru& b : baru) {
            if (FPDFPage_RemoveObject(page, b.obj)) FPDFPageObj_Destroy(b.obj);
        }
        baru.clear();
    };
    for (FPDF_PAGEOBJECT asal : teksKena) {
        int posisi = indeksDi(page, asal);
        if (posisi < 0) {
            batalTeks();
            batalGambar();
            return false;
        }
        for (const Huruf& h : huruf) {
            if (h.objek != asal || h.kena) continue;
            // Huruf tanpa Unicode tak bisa ditulis ulang dengan setia.
            if (h.kode == 0 || h.kode == 0xFFFE || h.kode == 0xFFFF) {
                batalTeks();
                batalGambar();
                return false;
            }
            if (kosongAtauSpasi(h.kode)) continue;
            FPDF_PAGEOBJECT t = tulisUlang(doc, asal, h);
            if (t == nullptr || !FPDFPage_InsertObjectAtIndex(page, t, static_cast<size_t>(posisi))) {
                if (t != nullptr) FPDFPageObj_Destroy(t);
                LOGW("huruf U+%04X tak bisa ditulis ulang", h.kode);
                batalTeks();
                batalGambar();
                return false;
            }
            ++posisi;
            HurufBaru b{t, {}, h.kotak};
            tambahUtf16(b.teks, h.kode);
            baru.push_back(std::move(b));
        }
    }

    // 3. Cabut objek teks yang kena (masih dipegang: bisa dikembalikan), lalu periksa tiap
    //    huruf baru terbaca sama dan di tempat yang sama. Selama objek asal masih di halaman,
    //    PDFium menganggap huruf baru duplikat yang bertumpuk dan tak membacanya.
    std::vector<std::pair<int, FPDF_PAGEOBJECT>> dicabut;
    for (FPDF_PAGEOBJECT o : teksKena) dicabut.emplace_back(indeksDi(page, o), o);
    std::sort(dicabut.begin(), dicabut.end(), [](auto& x, auto& y) { return x.first > y.first; });
    for (auto& c : dicabut) {
        if (c.first < 0 || !FPDFPage_RemoveObject(page, c.second)) c.second = nullptr;
    }
    auto kembalikan = [&]() {
        for (auto it = dicabut.rbegin(); it != dicabut.rend(); ++it) {
            if (it->second != nullptr) FPDFPage_InsertObjectAtIndex(page, it->second, static_cast<size_t>(it->first));
        }
        batalTeks();
        batalGambar();
    };
    for (auto& c : dicabut) {
        if (c.second == nullptr) {
            kembalikan();
            return false;
        }
    }
    if (!baru.empty()) {
        FPDF_TEXTPAGE tp = FPDFText_LoadPage(page);
        bool ok = tp != nullptr;
        for (size_t i = 0; ok && i < baru.size(); ++i) {
            FPDF_WCHAR buf[8] = {0};
            const unsigned long bita = FPDFTextObj_GetText(baru[i].obj, tp, buf, sizeof(buf));
            std::vector<FPDF_WCHAR> terbaca;
            for (unsigned long k = 0; k + 1 < bita / sizeof(FPDF_WCHAR) && k < 7; ++k) terbaca.push_back(buf[k]);
            // PDFium bisa menambahkan spasi buatan sebagai pemisah antarobjek: abaikan di tepi.
            while (!terbaca.empty() && kosongAtauSpasi(terbaca.back())) terbaca.pop_back();
            while (!terbaca.empty() && kosongAtauSpasi(terbaca.front())) terbaca.erase(terbaca.begin());
            if (terbaca != baru[i].teks) {
                LOGW("huruf ditulis ulang terbaca beda (U+%04X, terbaca %zu huruf)", baru[i].teks.empty() ? 0 : baru[i].teks[0], terbaca.size());
                ok = false;
            } else if (!posisiCocok(baru[i].obj, baru[i].kotak)) {
                LOGW("huruf ditulis ulang bergeser (U+%04X)", baru[i].teks[0]);
                ok = false;
            }
        }
        if (tp != nullptr) FPDFText_ClosePage(tp);
        if (!ok) {
            kembalikan();
            return false;
        }
    }

    // 4. Terapkan: objek teks yang kena dimusnahkan, gambar diganti, gambar vektor dibuang.
    for (auto& c : dicabut) FPDFPageObj_Destroy(c.second);
    for (auto& g : gambar) {
        const int i = indeksDi(page, g.first);
        if (i < 0 || !FPDFPage_InsertObjectAtIndex(page, g.second, static_cast<size_t>(i))) {
            FPDFPageObj_Destroy(g.second);
            continue;
        }
        if (FPDFPage_RemoveObject(page, g.first)) FPDFPageObj_Destroy(g.first);
        ++hasil.gambar;
    }
    for (FPDF_PAGEOBJECT o : buangVektor) {
        if (FPDFPage_RemoveObject(page, o)) {
            FPDFPageObj_Destroy(o);
            ++hasil.vektor;
        }
    }
    hasil.dibangun = static_cast<int>(baru.size());
    for (const Huruf& h : huruf) {
        if (h.kena) ++hasil.huruf;
    }
    hasil.anotasi = buangAnotasi(page, area, false);
    kotakHitam(page, area);
    return FPDFPage_GenerateContent(page);
}

// PDFium menulis ulang aliran isi halaman tanpa spasi huruf/kata (Tc/Tw) dan teks naik
// (Ts): teks lain di aliran yang sama bisa bergeser. Coba redaksi pada salinan halaman
// di dokumen sementara, muat ulang, lalu cari objek teks (indeks halaman) yang hurufnya
// di luar area tak lagi di tempatnya. Objek itu ditulis ulang per huruf di posisi aslinya.
std::vector<int> objekBergeser(FPDF_DOCUMENT doc, int indeks, const std::vector<KotakPdf>& area, const std::vector<int>& tambahan) {
    std::vector<int> hasil;
    FPDF_DOCUMENT tmp = FPDF_CreateNewDocument();
    if (tmp == nullptr) return hasil;
    int halaman[1] = {indeks};
    FPDF_PAGE p = FPDF_ImportPagesByIndex(tmp, doc, halaman, 1, 0) ? FPDF_LoadPage(tmp, 0) : nullptr;
    if (p == nullptr) {
        FPDF_CloseDocument(tmp);
        return hasil;
    }
    std::unordered_map<FPDF_PAGEOBJECT, int> nomor;
    for (int i = 0; i < FPDFPage_CountObjects(p); ++i) nomor[FPDFPage_GetObject(p, i)] = i;
    struct Titik {
        unsigned int kode;
        double x, y;
        int objek;
    };
    const std::vector<Huruf> huruf = bacaHuruf(p, area);
    std::vector<Titik> harapan;
    for (const Huruf& h : huruf) {
        if (h.objek == nullptr || h.kena || kosongAtauSpasi(h.kode)) continue;
        auto it = nomor.find(h.objek);
        if (it != nomor.end()) harapan.push_back({h.kode, h.ox, h.oy, it->second});
    }
    HasilRedaksi abaikan;
    const bool ok = redaksiVektor(tmp, p, area, huruf, pohon(p), tambahan, abaikan);
    FPDF_ClosePage(p);
    p = ok ? FPDF_LoadPage(tmp, 0) : nullptr;
    if (p != nullptr) {
        std::unordered_map<unsigned int, std::vector<std::pair<double, double>>> nyata;
        FPDF_TEXTPAGE tp = FPDFText_LoadPage(p);
        const int n = tp != nullptr ? FPDFText_CountChars(tp) : 0;
        for (int i = 0; i < n; ++i) {
            if (FPDFText_GetTextObject(tp, i) == nullptr) continue;
            double x = 0, y = 0;
            FPDFText_GetCharOrigin(tp, i, &x, &y);
            nyata[FPDFText_GetUnicode(tp, i)].emplace_back(x, y);
        }
        if (tp != nullptr) FPDFText_ClosePage(tp);
        FPDF_ClosePage(p);
        std::unordered_set<int> geser;
        for (const Titik& t : harapan) {
            auto& daftar = nyata[t.kode];
            auto it = std::find_if(daftar.begin(), daftar.end(),
                                   [&](const auto& q) { return std::fabs(q.first - t.x) <= 0.2 && std::fabs(q.second - t.y) <= 0.2; });
            if (it != daftar.end()) daftar.erase(it);
            else geser.insert(t.objek);
        }
        hasil.assign(geser.begin(), geser.end());
        std::sort(hasil.begin(), hasil.end());
    }
    FPDF_CloseDocument(tmp);
    return hasil;
}

}  // namespace

HasilRedaksi ratakanHalaman(FPDF_DOCUMENT doc, FPDF_PAGE page, const std::vector<KotakPdf>& area) {
    HasilRedaksi hasil;
    hasil.rata = true;
    const std::vector<Huruf> huruf = bacaHuruf(page, area);
    const std::vector<Kata> kata = kataSisa(huruf, area);
    for (const Huruf& h : huruf) {
        if (h.kena) ++hasil.huruf;
    }

    const float lebarPt = FPDF_GetPageWidthF(page), tinggiPt = FPDF_GetPageHeightF(page);
    if (lebarPt <= 0 || tinggiPt <= 0) return hasil;
    float skala = DPI_RATA / 72.f;
    if (std::max(lebarPt, tinggiPt) * skala > SISI_MAKS_RATA) skala = SISI_MAKS_RATA / std::max(lebarPt, tinggiPt);
    const int w = std::max(1, static_cast<int>(std::lround(lebarPt * skala)));
    const int h = std::max(1, static_cast<int>(std::lround(tinggiPt * skala)));
    FPDF_BITMAP bmp = FPDFBitmap_Create(w, h, 0);
    if (bmp == nullptr) return hasil;
    FPDFBitmap_FillRect(bmp, 0, 0, w, h, 0xFFFFFFFF);
    FPDF_RenderPageBitmap(bmp, page, 0, 0, w, h, 0, FPDF_ANNOT);
    for (const KotakPdf& a : area) {
        int x0 = 0, y0 = 0, x1 = 0, y1 = 0;
        FPDF_PageToDevice(page, 0, 0, w, h, 0, a.kiri, a.bawah, &x0, &y0);
        FPDF_PageToDevice(page, 0, 0, w, h, 0, a.kanan, a.atas, &x1, &y1);
        const int kiri = std::max(0, std::min(x0, x1) - 1), atas = std::max(0, std::min(y0, y1) - 1);
        FPDFBitmap_FillRect(bmp, kiri, atas, std::abs(x1 - x0) + 2, std::abs(y1 - y0) + 2, 0xFF000000);
    }

    // Gambar halaman disiapkan dulu: isi lama baru dibuang setelah penggantinya pasti ada.
    FPDF_PAGEOBJECT img = FPDFPageObj_NewImageObj(doc);
    FPDF_PAGE halaman[1] = {page};
    const bool ok = img != nullptr && FPDFImageObj_SetBitmap(halaman, 1, img, bmp);
    FPDFBitmap_Destroy(bmp);
    if (!ok) {
        if (img != nullptr) FPDFPageObj_Destroy(img);
        return hasil;
    }
    // Sudut gambar → ruang halaman (benar untuk halaman diputar atau ber-CropBox).
    double x00 = 0, y00 = 0, x10 = 0, y10 = 0, x01 = 0, y01 = 0;
    FPDF_DeviceToPage(page, 0, 0, w, h, 0, 0, h, &x00, &y00);
    FPDF_DeviceToPage(page, 0, 0, w, h, 0, w, h, &x10, &y10);
    FPDF_DeviceToPage(page, 0, 0, w, h, 0, 0, 0, &x01, &y01);
    const FS_MATRIX m{static_cast<float>(x10 - x00), static_cast<float>(y10 - y00), static_cast<float>(x01 - x00),
                      static_cast<float>(y01 - y00), static_cast<float>(x00), static_cast<float>(y00)};
    FPDFPageObj_SetMatrix(img, &m);

    hasil.anotasi = buangAnotasi(page, area, true);
    for (int i = FPDFPage_CountObjects(page) - 1; i >= 0; --i) {
        FPDF_PAGEOBJECT o = FPDFPage_GetObject(page, i);
        if (o != nullptr && FPDFPage_RemoveObject(page, o)) FPDFPageObj_Destroy(o);
    }
    FPDFPage_InsertObject(page, img);
    for (const Kata& k : kata) tambahKataTersembunyi(doc, page, k);
    hasil.ok = FPDFPage_GenerateContent(page);
    return hasil;
}

HasilRedaksi redaksiHalaman(FPDF_DOCUMENT doc, int indeks, FPDF_PAGE page, const std::vector<KotakPdf>& area) {
    HasilRedaksi hasil;
    if (area.empty()) {
        hasil.ok = true;
        return hasil;
    }
    std::vector<int> tambahan;
    for (int putaran = 0; putaran < 4; ++putaran) {
        bool baru = false;
        for (int i : objekBergeser(doc, indeks, area, tambahan)) {
            if (std::find(tambahan.begin(), tambahan.end(), i) == tambahan.end()) {
                tambahan.push_back(i);
                baru = true;
            }
        }
        if (!baru) break;
    }
    if (!tambahan.empty()) LOGW("%zu objek teks ditulis ulang per huruf supaya tak bergeser", tambahan.size());
    const std::vector<Huruf> huruf = bacaHuruf(page, area);
    const std::vector<Simpul> simpul = pohon(page);
    if (redaksiVektor(doc, page, area, huruf, simpul, tambahan, hasil)) {
        hasil.ok = true;
        return hasil;
    }
    LOGW("cara vektor tak bisa dijamin, halaman diratakan");
    return ratakanHalaman(doc, page, area);
}

int sisaHuruf(FPDF_PAGE page, const std::vector<KotakPdf>& area) {
    int sisa = 0;
    for (const Huruf& h : bacaHuruf(page, area)) {
        if (h.kena && !kosongAtauSpasi(h.kode)) ++sisa;
    }
    return sisa;
}

}  // namespace lark
