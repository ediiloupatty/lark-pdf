// Lark Engine — lapisan JNI tipis di atas PDFium.
//
// Hanya berjalan di proses mesin terisolasi (MesinService): tanpa izin, tanpa
// akses berkas, tanpa jaringan. PDF dibaca lewat deskriptor yang dikirim app.
// PDFium tidak thread-safe (lihat fpdfview.h), jadi MesinService menyerialkan
// semua panggilan ke berkas ini.
#include <jni.h>
#include <android/log.h>

#include <algorithm>
#include <cerrno>
#include <cfloat>
#include <climits>
#include <cmath>
#include <cstdio>
#include <cstdint>
#include <memory>
#include <random>
#include <string>
#include <unordered_set>
#include <vector>

#include <sys/stat.h>
#include <unistd.h>

#include "fpdf_annot.h"
#include "fpdf_doc.h"
#include "fpdf_edit.h"
#include "fpdf_formfill.h"
#include "fpdf_ppo.h"
#include "fpdf_save.h"
#include "fpdf_signature.h"
#include "fpdf_text.h"
#include "fpdfview.h"
#include "lark_arah.h"
#include "lark_banding.h"
#include "lark_redaksi.h"
#include "lark_sunting.h"
#include "lark_word.h"

#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, "LarkMesin", __VA_ARGS__)

namespace {

// Kode galat di luar FPDF_ERR_* (1–8). Dikembalikan negatif; cermin di Galat.kt.
constexpr jint GALAT_TAK_BISA_DICARI = 100;  // deskriptor bukan berkas biasa (mis. pipa)
constexpr jint GALAT_KANVAS = 102;           // ukuran kanvas tak masuk akal
constexpr jint GALAT_HALAMAN = FPDF_ERR_PAGE;
constexpr jint GALAT_SIMPAN = 104;           // PDF baru gagal dibuat/ditulis
constexpr jint GALAT_FORMAT_GAMBAR = 105;    // gambar bukan JPEG yang terbaca

// Sumber "halaman kosong" di daftar susun; cermin HalamanSusun.KOSONG.
constexpr jint SUSUN_KOSONG = -1;

struct Dokumen {
    int fd = -1;
    FPDF_FILEACCESS akses{};
    FPDF_DOCUMENT doc = nullptr;

    // Formulir (AcroForm): diisi lewat lingkungan formulir PDFium. Isian hanya
    // tergambar lewat FPDF_FFLDraw, bukan FPDF_RenderPageBitmap.
    FPDF_FORMFILLINFO infoForm{};
    FPDF_FORMHANDLE form = nullptr;

    // Halaman teks terakhir di-cache: seret pilihan teks memanggil berkali-kali di halaman yang sama.
    int halamanTeks = -1;
    FPDF_PAGE halamanTeksPage = nullptr;
    FPDF_TEXTPAGE teks = nullptr;

    // Suntingan teks yang masih bisa diurungkan; memegang objek teks asli yang dicabut,
    // jadi harus dilepas sebelum dokumen ditutup. Id acak: tanda suntingan yang
    // tersimpan di berkas dari sesi lain tak tertukar.
    std::vector<std::unique_ptr<lark::Suntingan>> suntingan;
    int idSunting = 0;

    int idBaru() {
        if (idSunting <= 0 || idSunting >= 0x3FFFFFFF) idSunting = static_cast<int>(std::random_device{}() & 0x1FFFFFFF) + 1;
        return ++idSunting;
    }

    void lepasTeks() {
        if (teks != nullptr) FPDFText_ClosePage(teks);
        if (halamanTeksPage != nullptr) FPDF_ClosePage(halamanTeksPage);
        teks = nullptr;
        halamanTeksPage = nullptr;
        halamanTeks = -1;
    }

    ~Dokumen() {
        suntingan.clear();
        lepasTeks();
        if (form != nullptr) FPDFDOC_ExitFormFillEnvironment(form);
        if (doc != nullptr) FPDF_CloseDocument(doc);
        if (fd >= 0) close(fd);
    }
};

// Koordinat halaman dipetakan ke ruang perangkat SKALA x SKALA lalu dibagi:
// hasilnya pecahan 0–1 dari kiri-atas halaman, benar untuk halaman diputar/di-crop.
constexpr int SKALA = 100000;

FPDF_TEXTPAGE ambilTeks(Dokumen* d, int halaman) {
    if (d->halamanTeks == halaman && d->teks != nullptr) return d->teks;
    d->lepasTeks();
    FPDF_PAGE page = FPDF_LoadPage(d->doc, halaman);
    if (page == nullptr) return nullptr;
    FPDF_TEXTPAGE teks = FPDFText_LoadPage(page);
    if (teks == nullptr) {
        FPDF_ClosePage(page);
        return nullptr;
    }
    d->halamanTeksPage = page;
    d->teks = teks;
    d->halamanTeks = halaman;
    return teks;
}

// Kotak teks [awal, awal+jumlah) sebagai pecahan, empat float per kotak.
void kotakRentang(Dokumen* d, int awal, int jumlah, std::vector<float>& keluar, float awalan, bool pakaiAwalan) {
    const int n = FPDFText_CountRects(d->teks, awal, jumlah);
    for (int i = 0; i < n; ++i) {
        double kiri = 0, atas = 0, kanan = 0, bawah = 0;
        if (!FPDFText_GetRect(d->teks, i, &kiri, &atas, &kanan, &bawah)) continue;
        int x0 = 0, y0 = 0, x1 = 0, y1 = 0;
        FPDF_PageToDevice(d->halamanTeksPage, 0, 0, SKALA, SKALA, 0, kiri, atas, &x0, &y0);
        FPDF_PageToDevice(d->halamanTeksPage, 0, 0, SKALA, SKALA, 0, kanan, bawah, &x1, &y1);
        if (pakaiAwalan) keluar.push_back(awalan);
        keluar.push_back(static_cast<float>(std::min(x0, x1)) / SKALA);
        keluar.push_back(static_cast<float>(std::min(y0, y1)) / SKALA);
        keluar.push_back(static_cast<float>(std::max(x0, x1)) / SKALA);
        keluar.push_back(static_cast<float>(std::max(y0, y1)) / SKALA);
    }
}

jfloatArray keJava(JNIEnv* env, const std::vector<float>& isi) {
    jfloatArray hasil = env->NewFloatArray(static_cast<jsize>(isi.size()));
    if (hasil != nullptr && !isi.empty()) env->SetFloatArrayRegion(hasil, 0, static_cast<jsize>(isi.size()), isi.data());
    return hasil;
}

// Panggilan balik PDFium: baca `ukuran` bita mulai `posisi`. 1 = berhasil.
int bacaBlok(void* param, unsigned long posisi, unsigned char* buf, unsigned long ukuran) {
    auto* d = static_cast<Dokumen*>(param);
    unsigned long terbaca = 0;
    while (terbaca < ukuran) {
        const ssize_t n = pread64(d->fd, buf + terbaca, ukuran - terbaca,
                                  static_cast<off64_t>(posisi) + static_cast<off64_t>(terbaca));
        if (n < 0) {
            if (errno == EINTR) continue;
            LOGW("pread gagal di %lu: errno %d", posisi, errno);
            return 0;
        }
        if (n == 0) {
            LOGW("pread berhenti di %lu dari %lu bita", posisi + terbaca, d->akses.m_FileLen);
            return 0;  // berkas lebih pendek dari yang diklaim
        }
        terbaca += static_cast<unsigned long>(n);
    }
    return 1;
}

Dokumen* dari(jlong pegangan) {
    return reinterpret_cast<Dokumen*>(pegangan);
}

// Penulis PDF keluaran ke fd milik pemanggil (tak ditutup di sini).
struct Penulis : FPDF_FILEWRITE {
    int fd = -1;
    bool gagal = false;
};

int tulisBlok(FPDF_FILEWRITE* self, const void* data, unsigned long ukuran) {
    auto* p = static_cast<Penulis*>(self);
    const auto* b = static_cast<const unsigned char*>(data);
    unsigned long tertulis = 0;
    while (tertulis < ukuran) {
        const ssize_t n = write(p->fd, b + tertulis, ukuran - tertulis);
        if (n < 0) {
            if (errno == EINTR) continue;
            LOGW("write gagal: errno %d", errno);
            p->gagal = true;
            return 0;
        }
        tertulis += static_cast<unsigned long>(n);
    }
    return 1;
}

bool simpanKe(FPDF_DOCUMENT doc, int fd, FPDF_DWORD cara = FPDF_NO_INCREMENTAL) {
    Penulis p;
    p.version = 1;
    p.WriteBlock = tulisBlok;
    p.fd = fd;
    return FPDF_SaveAsCopy(doc, &p, cara) && !p.gagal;
}

// Berkas masukan (mis. JPEG) yang dibaca lewat fd milik pemanggil.
struct Masukan {
    int fd = -1;
    FPDF_FILEACCESS akses{};
};

int bacaMasukan(void* param, unsigned long posisi, unsigned char* buf, unsigned long ukuran) {
    auto* m = static_cast<Masukan*>(param);
    unsigned long terbaca = 0;
    while (terbaca < ukuran) {
        const ssize_t n = pread64(m->fd, buf + terbaca, ukuran - terbaca, static_cast<off64_t>(posisi + terbaca));
        if (n < 0 && errno == EINTR) continue;
        if (n <= 0) return 0;
        terbaca += static_cast<unsigned long>(n);
    }
    return 1;
}

// UTF-16LE dari PDFium (panjang dalam bita, termasuk NUL) → jstring.
jstring utf16(JNIEnv* env, const std::vector<unsigned short>& buf, unsigned long bita) {
    const jsize panjang = bita >= 2 ? static_cast<jsize>(bita / 2 - 1) : 0;
    return env->NewString(reinterpret_cast<const jchar*>(buf.data()), panjang);
}

std::string keUtf8(JNIEnv* env, jstring s) {
    const char* c = env->GetStringUTFChars(s, nullptr);
    std::string hasil = c != nullptr ? c : "";
    if (c != nullptr) env->ReleaseStringUTFChars(s, c);
    return hasil;
}

jobjectArray keArray(JNIEnv* env, const std::vector<std::string>& baris) {
    jobjectArray hasil = env->NewObjectArray(static_cast<jsize>(baris.size()), env->FindClass("java/lang/String"), nullptr);
    for (size_t i = 0; i < baris.size() && hasil != nullptr; ++i) {
        jstring j = env->NewStringUTF(baris[i].c_str());
        env->SetObjectArrayElement(hasil, static_cast<jsize>(i), j);
        env->DeleteLocalRef(j);
    }
    return hasil;
}

// UTF-16LE (dengan NUL) → UTF-8 untuk NewStringUTF; di luar BMP diganti '?'.
std::string utf8Dari16(const std::vector<unsigned short>& buf, unsigned long bita) {
    std::string s;
    const size_t n = bita >= 2 ? bita / 2 - 1 : 0;
    for (size_t i = 0; i < n && i < buf.size(); ++i) {
        unsigned int c = buf[i];
        if (c == 0) break;
        if (c >= 0xD800 && c <= 0xDFFF) c = '?';
        if (c < 0x80) {
            s += static_cast<char>(c);
        } else if (c < 0x800) {
            s += static_cast<char>(0xC0 | (c >> 6));
            s += static_cast<char>(0x80 | (c & 0x3F));
        } else {
            s += static_cast<char>(0xE0 | (c >> 12));
            s += static_cast<char>(0x80 | ((c >> 6) & 0x3F));
            s += static_cast<char>(0x80 | (c & 0x3F));
        }
    }
    return s;
}

std::string rupa(float v) {
    char buf[32];
    snprintf(buf, sizeof(buf), "%.5f", static_cast<double>(v));
    return buf;
}

// Halaman tujuan + posisi vertikalnya (pecahan dari atas, -1 = tak ditentukan).
bool tujuan(FPDF_DOCUMENT doc, FPDF_DEST dest, int* halaman, float* fy) {
    if (dest == nullptr) return false;
    *halaman = FPDFDest_GetDestPageIndex(doc, dest);
    *fy = -1;
    if (*halaman < 0) return false;
    FPDF_BOOL adaX = 0, adaY = 0, adaZoom = 0;
    FS_FLOAT x = 0, y = 0, zoom = 0;
    FS_SIZEF ukuran{};
    if (FPDFDest_GetLocationInPage(dest, &adaX, &adaY, &adaZoom, &x, &y, &zoom) && adaY &&
        FPDF_GetPageSizeByIndexF(doc, *halaman, &ukuran) && ukuran.height > 0) {
        *fy = std::clamp(1.0f - y / ukuran.height, 0.0f, 1.0f);
    }
    return true;
}

// Alamat tautan luar apa adanya (ASCII 7-bit); skemanya disaring di sisi app.
std::string alamat(FPDF_DOCUMENT doc, FPDF_ACTION aksi) {
    const unsigned long n = FPDFAction_GetURIPath(doc, aksi, nullptr, 0);
    if (n <= 1 || n > 8192) return "";
    std::string uri(n, '\0');
    FPDFAction_GetURIPath(doc, aksi, uri.data(), n);
    uri.resize(n - 1);
    return uri;
}

// --- Anotasi -----------------------------------------------------------------

// Jenis anotasi buatan app; cermin Anotasi.kt.
constexpr jint ANOT_STABILO = 0;
constexpr jint ANOT_TINTA = 1;
constexpr jint ANOT_CATATAN = 2;
constexpr jint ANOT_ISI = 3;
constexpr jint ANOT_GARIS = 4;
constexpr jint ANOT_PANAH = 5;
constexpr jint ANOT_KOTAK = 6;
constexpr jint ANOT_ELIPS = 7;

// Sisi ikon catatan (poin); PDFium menggambar ikon 20 x 20 di pojok kiri-bawah Rect.
constexpr float SISI_CATATAN = 20;

// Kepala panah terbuka (cermin Bentuk.kt): dua sayap 28° dari batang, sepanjang
// max(3,5 x tebal, 8 pt) tetapi tak lebih dari 45% batang.
constexpr float SUDUT_PANAH = 28.0f * 3.14159265f / 180.0f;
constexpr float KEPALA_PANAH_KALI = 3.5f;
constexpr float KEPALA_PANAH_MIN = 8.0f;
constexpr float KEPALA_PANAH_MAKS = 0.45f;

// Bentuk lebih kecil dari ini (poin) dianggap tak sengaja.
constexpr float BENTUK_MIN = 0.5f;

// Halaman yang dimuat sebentar untuk mengubah anotasinya.
struct Halaman {
    FPDF_PAGE page = nullptr;
    Halaman(FPDF_DOCUMENT doc, int indeks) : page(FPDF_LoadPage(doc, indeks)) {}
    ~Halaman() {
        if (page != nullptr) FPDF_ClosePage(page);
    }
    Halaman(const Halaman&) = delete;
    Halaman& operator=(const Halaman&) = delete;
};

// Halaman yang dimuat dengan kait formulir: lingkungan formulir butuh tahu
// halaman mana yang terbuka (untuk menggambar & mengubah isian).
struct HalamanForm {
    FPDF_PAGE page = nullptr;
    FPDF_FORMHANDLE form = nullptr;
    HalamanForm(Dokumen* d, int indeks) : page(FPDF_LoadPage(d->doc, indeks)), form(d->form) {
        if (page != nullptr && form != nullptr) FORM_OnAfterLoadPage(page, form);
    }
    ~HalamanForm() {
        if (page == nullptr) return;
        if (form != nullptr) FORM_OnBeforeClosePage(page, form);
        FPDF_ClosePage(page);
    }
    HalamanForm(const HalamanForm&) = delete;
    HalamanForm& operator=(const HalamanForm&) = delete;
};

// Pegangan anotasi yang ditutup otomatis.
struct Anot {
    FPDF_ANNOTATION a = nullptr;
    explicit Anot(FPDF_ANNOTATION x) : a(x) {}
    ~Anot() {
        if (a != nullptr) FPDFPage_CloseAnnot(a);
    }
    Anot(const Anot&) = delete;
    Anot& operator=(const Anot&) = delete;
};

// Pecahan halaman (kiri-atas, seperti di layar) → koordinat halaman PDF.
FS_POINTF keHalaman(FPDF_PAGE page, float fx, float fy) {
    double x = 0, y = 0;
    FPDF_DeviceToPage(page, 0, 0, SKALA, SKALA, 0, static_cast<int>(std::lround(fx * SKALA)),
                      static_cast<int>(std::lround(fy * SKALA)), &x, &y);
    return {static_cast<float>(x), static_cast<float>(y)};
}

// Kotak batas titik-titik, dalam koordinat halaman (y ke atas).
struct Batas {
    float kiri = FLT_MAX, bawah = FLT_MAX, kanan = -FLT_MAX, atas = -FLT_MAX;
    void tambah(FS_POINTF p) {
        kiri = std::min(kiri, p.x);
        kanan = std::max(kanan, p.x);
        bawah = std::min(bawah, p.y);
        atas = std::max(atas, p.y);
    }
    bool kosong() const { return kiri > kanan; }
    FS_RECTF rect(float lebihan) const { return {kiri - lebihan, atas + lebihan, kanan + lebihan, bawah - lebihan}; }
};

std::vector<FPDF_WCHAR> lebar(JNIEnv* env, jstring s) {
    const jsize n = s != nullptr ? env->GetStringLength(s) : 0;
    std::vector<FPDF_WCHAR> buf(static_cast<size_t>(n) + 1, 0);
    if (n > 0) env->GetStringRegion(s, 0, n, reinterpret_cast<jchar*>(buf.data()));
    return buf;
}

// Nilai teks anotasi (UTF-16LE) apa adanya; kosong bila tak ada atau kepanjangan.
std::vector<FPDF_WCHAR> nilaiTeks(FPDF_ANNOTATION a, const char* kunci) {
    unsigned long n = FPDFAnnot_GetStringValue(a, kunci, nullptr, 0);
    if (n < 2 || n > 64 * 1024) return {0};
    std::vector<FPDF_WCHAR> buf(n / 2 + 1, 0);
    FPDFAnnot_GetStringValue(a, kunci, buf.data(), n);
    buf.resize(n / 2 - 1);  // tanpa nol penutup
    buf.push_back(0);
    return buf;
}

bool samaNama(FPDF_ANNOTATION a, const std::vector<FPDF_WCHAR>& nama) {
    return nilaiTeks(a, "NM") == nama;
}

// Anotasi buatan pengguna yang boleh dihapus; tautan, isian formulir, dan popup tidak.
bool bolehDihapus(FPDF_ANNOTATION_SUBTYPE s) {
    switch (s) {
        case FPDF_ANNOT_TEXT:
        case FPDF_ANNOT_FREETEXT:
        case FPDF_ANNOT_LINE:
        case FPDF_ANNOT_SQUARE:
        case FPDF_ANNOT_CIRCLE:
        case FPDF_ANNOT_POLYGON:
        case FPDF_ANNOT_POLYLINE:
        case FPDF_ANNOT_HIGHLIGHT:
        case FPDF_ANNOT_UNDERLINE:
        case FPDF_ANNOT_SQUIGGLY:
        case FPDF_ANNOT_STRIKEOUT:
        case FPDF_ANNOT_STAMP:
        case FPDF_ANNOT_CARET:
        case FPDF_ANNOT_INK:
            return true;
        default:
            return false;
    }
}

// Hapus anotasi ke-[indeks] beserta popup-nya (bila ada). Pegangan [a] tetap milik pemanggil.
bool hapusAnot(FPDF_PAGE page, FPDF_ANNOTATION a, int indeks) {
    int popup = -1;
    if (FPDF_ANNOTATION p = FPDFAnnot_GetLinkedAnnot(a, "Popup"); p != nullptr) {
        popup = FPDFPage_GetAnnotIndex(page, p);
        FPDFPage_CloseAnnot(p);
    }
    // Indeks yang lebih besar dihapus dulu supaya indeks lainnya tak bergeser.
    if (popup > indeks) FPDFPage_RemoveAnnot(page, popup);
    const bool ok = FPDFPage_RemoveAnnot(page, indeks);
    if (popup >= 0 && popup < indeks) FPDFPage_RemoveAnnot(page, popup);
    return ok;
}

// Penghapus: anotasi disembunyikan (/F Hidden), bukan dicabut, supaya bisa dimunculkan lagi
// (urung); app mencabutnya sebelum menyimpan. /NM dipastikan unik di halaman (diganti
// [namaBaru] bila kosong atau kembar) supaya bisa ditemukan lagi. Hasil: "bendera|nama"
// (bendera = /F sebelum disembunyikan), atau null bila gagal.
jstring sembunyikan(JNIEnv* env, FPDF_PAGE page, FPDF_ANNOTATION a, jstring namaBaru) {
    std::vector<FPDF_WCHAR> nama = nilaiTeks(a, "NM");
    bool unik = nama.size() > 1;
    for (int i = 0, n = FPDFPage_GetAnnotCount(page), sama = 0; unik && i < n; ++i) {
        Anot b(FPDFPage_GetAnnot(page, i));
        if (b.a != nullptr && samaNama(b.a, nama) && ++sama > 1) unik = false;
    }
    if (!unik) {
        nama = lebar(env, namaBaru);
        if (nama.size() <= 1 || !FPDFAnnot_SetStringValue(a, "NM", nama.data())) return nullptr;
    }
    const int bendera = FPDFAnnot_GetFlags(a);
    if (!FPDFAnnot_SetFlags(a, bendera | FPDF_ANNOT_FLAG_HIDDEN)) return nullptr;
    const std::string kepala = std::to_string(bendera) + "|";
    std::vector<jchar> semua(kepala.begin(), kepala.end());
    semua.insert(semua.end(), nama.begin(), nama.end() - 1);
    return env->NewString(semua.data(), static_cast<jsize>(semua.size()));
}

float jarakRuas(FS_POINTF p, FS_POINTF a, FS_POINTF b) {
    const float dx = b.x - a.x, dy = b.y - a.y;
    const float panjang2 = dx * dx + dy * dy;
    float t = panjang2 > 0 ? ((p.x - a.x) * dx + (p.y - a.y) * dy) / panjang2 : 0;
    t = std::clamp(t, 0.0f, 1.0f);
    return std::hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy));
}

bool dalam(float x0, float y0, float x1, float y1, FS_POINTF p, float r) {
    return p.x >= std::min(x0, x1) - r && p.x <= std::max(x0, x1) + r && p.y >= std::min(y0, y1) - r && p.y <= std::max(y0, y1) + r;
}

// Kotak/elips: yang berisi (/IC) kena di mana saja di dalamnya, yang kosong hanya di garisnya,
// supaya coretan di dalam kotak tetap bisa dihapus sendiri.
bool kenaBentuk(FPDF_ANNOTATION a, FPDF_ANNOTATION_SUBTYPE jenis, FS_POINTF p, float r) {
    FS_RECTF k{};
    if (!FPDFAnnot_GetRect(a, &k)) return false;
    unsigned int cr = 0, cg = 0, cb = 0, ca = 0;
    if (FPDFAnnot_GetColor(a, FPDFANNOT_COLORTYPE_InteriorColor, &cr, &cg, &cb, &ca) && dalam(k.left, k.bottom, k.right, k.top, p, r)) return true;
    float h = 0, v = 0, w = 1;
    FPDFAnnot_GetBorder(a, &h, &v, &w);
    w = std::max(w, 0.0f);
    // Garis digambar di tengah tebalnya, di dalam Rect (seperti tampilan buatan PDFium).
    float kiri = std::min(k.left, k.right) + w / 2, kanan = std::max(k.left, k.right) - w / 2;
    float bawah = std::min(k.bottom, k.top) + w / 2, atas = std::max(k.bottom, k.top) - w / 2;
    if (kiri > kanan) kiri = kanan = (kiri + kanan) / 2;
    if (bawah > atas) bawah = atas = (bawah + atas) / 2;
    const float batas = r + std::max(w, 1.0f) / 2;
    if (jenis == FPDF_ANNOT_SQUARE) {
        const FS_POINTF s[4] = {{kiri, bawah}, {kanan, bawah}, {kanan, atas}, {kiri, atas}};
        for (int i = 0; i < 4; ++i) {
            if (jarakRuas(p, s[i], s[(i + 1) % 4]) <= batas) return true;
        }
        return false;
    }
    // Elips didekati 64 ruas.
    const float cx = (kiri + kanan) / 2, cy = (bawah + atas) / 2, rx = (kanan - kiri) / 2, ry = (atas - bawah) / 2;
    FS_POINTF lalu{cx + rx, cy};
    for (int i = 1; i <= 64; ++i) {
        const float t = static_cast<float>(i) * 2.0f * 3.14159265f / 64.0f;
        const FS_POINTF kini{cx + rx * std::cos(t), cy + ry * std::sin(t)};
        if (jarakRuas(p, lalu, kini) <= batas) return true;
        lalu = kini;
    }
    return false;
}

// Titik [p] (koordinat halaman) mengenai anotasi, dengan kelonggaran [r] poin.
bool kena(FPDF_ANNOTATION a, FPDF_ANNOTATION_SUBTYPE jenis, FS_POINTF p, float r) {
    if (jenis == FPDF_ANNOT_SQUARE || jenis == FPDF_ANNOT_CIRCLE) return kenaBentuk(a, jenis, p, r);
    if (jenis == FPDF_ANNOT_INK) {
        float h = 0, v = 0, w = 1;
        FPDFAnnot_GetBorder(a, &h, &v, &w);
        const float batas = r + std::max(w, 1.0f) / 2;
        const unsigned long nGaris = std::min(FPDFAnnot_GetInkListCount(a), 2000UL);
        std::vector<FS_POINTF> titik;
        for (unsigned long g = 0; g < nGaris; ++g) {
            const unsigned long n = FPDFAnnot_GetInkListPath(a, g, nullptr, 0);
            if (n == 0 || n > 100000) continue;
            titik.assign(n, FS_POINTF{});
            FPDFAnnot_GetInkListPath(a, g, titik.data(), n);
            if (n == 1 && std::hypot(p.x - titik[0].x, p.y - titik[0].y) <= batas) return true;
            for (unsigned long i = 1; i < n; ++i) {
                if (jarakRuas(p, titik[i - 1], titik[i]) <= batas) return true;
            }
        }
        if (nGaris > 0) return false;
    }
    if (FPDFAnnot_HasAttachmentPoints(a)) {
        const size_t n = std::min<size_t>(FPDFAnnot_CountAttachmentPoints(a), 5000);
        for (size_t i = 0; i < n; ++i) {
            FS_QUADPOINTSF q{};
            if (!FPDFAnnot_GetAttachmentPoints(a, i, &q)) continue;
            const float x0 = std::min({q.x1, q.x2, q.x3, q.x4}), x1 = std::max({q.x1, q.x2, q.x3, q.x4});
            const float y0 = std::min({q.y1, q.y2, q.y3, q.y4}), y1 = std::max({q.y1, q.y2, q.y3, q.y4});
            if (dalam(x0, y0, x1, y1, p, r)) return true;
        }
        if (n > 0) return false;
    }
    FS_RECTF k{};
    return FPDFAnnot_GetRect(a, &k) && dalam(k.left, k.bottom, k.right, k.top, p, r);
}

// Render 1 x 1 dengan anotasi: PDFium membuat tampilan (/AP) anotasi baru saat
// itu, jadi anotasi ikut tampil di penampil lain walau halamannya belum dibuka lagi.
void buatTampilan(FPDF_PAGE page) {
    FPDF_BITMAP b = FPDFBitmap_Create(1, 1, 0);
    if (b == nullptr) return;
    FPDF_RenderPageBitmap(b, page, 0, 0, 1, 1, 0, FPDF_ANNOT);
    FPDFBitmap_Destroy(b);
}

// Teks UTF-16 dari getter PDFium berpola (buffer, panjang bita) → UTF-8 lewat JNI.
template <typename F>
std::string teksPdfium(JNIEnv* env, F ambil) {
    unsigned long n = ambil(nullptr, 0);
    if (n < 2 || n > 64 * 1024) return "";
    std::vector<unsigned short> buf(n / 2 + 1, 0);
    ambil(buf.data(), n);
    jstring j = utf16(env, buf, n);
    std::string hasil = keUtf8(env, j);
    env->DeleteLocalRef(j);
    return hasil;
}

// Isian ke-[indeks] yang bisa diubah: widget formulir yang tak hanya-baca. Null bila bukan.
FPDF_ANNOTATION isianBisaDiubah(Dokumen* d, FPDF_PAGE page, int indeks) {
    if (d->form == nullptr || page == nullptr) return nullptr;
    FPDF_ANNOTATION a = FPDFPage_GetAnnot(page, indeks);
    if (a == nullptr) return nullptr;
    if (FPDFAnnot_GetSubtype(a) != FPDF_ANNOT_WIDGET || (FPDFAnnot_GetFormFieldFlags(d->form, a) & FPDF_FORMFLAG_READONLY) != 0) {
        FPDFPage_CloseAnnot(a);
        return nullptr;
    }
    return a;
}

// Kotak pecahan [x0, y0, x1, y1] berulang → kotak halaman PDF (tegak; benar untuk halaman diputar).
std::vector<lark::KotakPdf> kotakPdf(JNIEnv* env, FPDF_PAGE page, jfloatArray kotak) {
    std::vector<lark::KotakPdf> hasil;
    if (kotak == nullptr) return hasil;
    const jsize n = env->GetArrayLength(kotak);
    if (n <= 0 || n % 4 != 0 || n > 4 * 20000) return hasil;
    std::vector<float> k(static_cast<size_t>(n));
    env->GetFloatArrayRegion(kotak, 0, n, k.data());
    for (size_t i = 0; i + 3 < k.size(); i += 4) {
        const FS_POINTF a = keHalaman(page, k[i], k[i + 1]);
        const FS_POINTF b = keHalaman(page, k[i + 2], k[i + 3]);
        if (std::fabs(a.x - b.x) < 0.01f || std::fabs(a.y - b.y) < 0.01f) continue;
        hasil.push_back({std::min(a.x, b.x), std::min(a.y, b.y), std::max(a.x, b.x), std::max(a.y, b.y)});
    }
    return hasil;
}

}  // namespace

namespace {

constexpr size_t MAKS_SUNTINGAN = 256;

std::vector<FPDF_WCHAR> tanpaNul(JNIEnv* env, jstring s) {
    std::vector<FPDF_WCHAR> v = lebar(env, s);
    v.pop_back();
    return v;
}

// [galat, id, huruf, fontAsli]; id 0 = tak ada yang berubah (atau gagal).
jintArray hasilSunting(JNIEnv* env, Dokumen* d, lark::HasilSunting& h) {
    jint id = 0;
    if (h.galat == lark::SUNTING_OK && h.catatan) {
        id = h.catatan->id;
        // Suntingan baru memutus ulang (redo): yang sudah diurungkan tak akan dipakai lagi.
        d->suntingan.erase(std::remove_if(d->suntingan.begin(), d->suntingan.end(),
                                          [](const std::unique_ptr<lark::Suntingan>& s) { return s->diurung; }),
                           d->suntingan.end());
        d->suntingan.push_back(std::move(h.catatan));
        if (d->suntingan.size() > MAKS_SUNTINGAN) d->suntingan.erase(d->suntingan.begin());
    }
    const jint isi[4] = {h.galat, id, static_cast<jint>(h.huruf), h.fontAsli ? 1 : 0};
    jintArray hasil = env->NewIntArray(4);
    if (hasil != nullptr) env->SetIntArrayRegion(hasil, 0, 4, isi);
    return hasil;
}

// Titik ruang gambar (u, v) → pecahan halaman "x,y" (kiri-atas halaman di layar).
std::string pecahanGambar(FPDF_PAGE page, const FS_MATRIX& m, double u, double v) {
    int x = 0, y = 0;
    FPDF_PageToDevice(page, 0, 0, SKALA, SKALA, 0, m.a * u + m.c * v + m.e, m.b * u + m.d * v + m.f, &x, &y);
    char buf[48];
    std::snprintf(buf, sizeof(buf), "%.6f,%.6f", static_cast<double>(x) / SKALA, static_cast<double>(y) / SKALA);
    return buf;
}

// Sudut gambar [kiri-atas x, y, kanan-atas x, y, kiri-bawah x, y] (pecahan; ruang gambar (0, 1),
// (1, 1), (0, 0)) → matriks ruang gambar → halaman. Boleh di luar 0–1 (gambar keluar tepi halaman).
bool letakDari(JNIEnv* env, FPDF_PAGE page, jfloatArray sudut, FS_MATRIX& m) {
    if (sudut == nullptr || env->GetArrayLength(sudut) != 6) return false;
    float s[6] = {0};
    env->GetFloatArrayRegion(sudut, 0, 6, s);
    for (float v : s) {
        if (!std::isfinite(v) || std::fabs(v) > 100) return false;
    }
    const FS_POINTF ka = keHalaman(page, s[0], s[1]), kn = keHalaman(page, s[2], s[3]), kb = keHalaman(page, s[4], s[5]);
    m = {kn.x - ka.x, kn.y - ka.y, ka.x - kb.x, ka.y - kb.y, kb.x, kb.y};
    return true;
}

}  // namespace

extern "C" {

JNIEXPORT void JNICALL
Java_com_larkpdf_engine_NativeMesin_mulai(JNIEnv*, jclass) {
    FPDF_LIBRARY_CONFIG konfigurasi{};
    konfigurasi.version = 2;  // tanpa V8: build PDFium kita memang tanpa JavaScript
    FPDF_InitLibraryWithConfig(&konfigurasi);
}

// Mengambil alih `fd` (selalu ditutup, berhasil atau tidak). Mengembalikan
// pegangan dokumen, atau 0 bila gagal dengan kodenya di galat[0].
// Pegangan TIDAK boleh dibaca tandanya: di arm64 dengan pointer bertag (MTE,
// mis. Pixel 8) bit atas pointer menyala, jadi nilainya negatif sebagai jlong.
JNIEXPORT jlong JNICALL
Java_com_larkpdf_engine_NativeMesin_buka(JNIEnv* env, jclass, jint fd, jbyteArray sandi, jintArray galat) {
    auto tulisGalat = [&](jint kode) -> jlong {
        env->SetIntArrayRegion(galat, 0, 1, &kode);
        return 0;
    };
    auto d = std::make_unique<Dokumen>();
    d->fd = fd;

    struct stat64 info{};
    if (fstat64(fd, &info) != 0) {
        LOGW("fstat gagal: errno %d", errno);
        return tulisGalat(FPDF_ERR_FILE);
    }
    if (!S_ISREG(info.st_mode)) {
        LOGW("bukan berkas biasa (mode %o)", static_cast<unsigned>(info.st_mode));
        return tulisGalat(GALAT_TAK_BISA_DICARI);
    }
    if (info.st_size <= 0 || static_cast<unsigned long long>(info.st_size) > ULONG_MAX) {
        return tulisGalat(FPDF_ERR_FILE);
    }

    d->akses.m_FileLen = static_cast<unsigned long>(info.st_size);
    d->akses.m_GetBlock = bacaBlok;
    d->akses.m_Param = d.get();

    std::string kata;
    if (sandi != nullptr) {
        const jsize n = env->GetArrayLength(sandi);
        kata.resize(static_cast<size_t>(n));
        env->GetByteArrayRegion(sandi, 0, n, reinterpret_cast<jbyte*>(kata.data()));
    }
    d->doc = FPDF_LoadCustomDocument(&d->akses, sandi != nullptr ? kata.c_str() : nullptr);
    std::fill(kata.begin(), kata.end(), '\0');

    if (d->doc == nullptr) {
        const unsigned long kode = FPDF_GetLastError();
        return tulisGalat(static_cast<jint>(kode != FPDF_ERR_SUCCESS ? kode : FPDF_ERR_UNKNOWN));
    }
    if (FPDF_GetFormType(d->doc) != FORMTYPE_NONE) {
        // Versi 1 tanpa panggilan balik: PDFium memeriksa tiap callback sebelum dipakai.
        d->infoForm.version = 1;
        d->form = FPDFDOC_InitFormFillEnvironment(d->doc, &d->infoForm);
        if (d->form != nullptr) {
            // Kolom yang bisa diisi ditandai biru muda, seperti penampil PDF lain.
            FPDF_SetFormFieldHighlightColor(d->form, FPDF_FORMFIELD_UNKNOWN, 0x3D7BFF);
            FPDF_SetFormFieldHighlightAlpha(d->form, 36);
        }
    }
    return reinterpret_cast<jlong>(d.release());
}

JNIEXPORT jint JNICALL
Java_com_larkpdf_engine_NativeMesin_jumlahHalaman(JNIEnv*, jclass, jlong pegangan) {
    return FPDF_GetPageCount(dari(pegangan)->doc);
}

// [lebar, tinggi] dalam poin PDF (1/72 inci), atau null bila halaman tak ada.
JNIEXPORT jfloatArray JNICALL
Java_com_larkpdf_engine_NativeMesin_ukuranHalaman(JNIEnv* env, jclass, jlong pegangan, jint halaman) {
    FS_SIZEF ukuran{};
    if (!FPDF_GetPageSizeByIndexF(dari(pegangan)->doc, halaman, &ukuran)) return nullptr;
    jfloatArray hasil = env->NewFloatArray(2);
    if (hasil == nullptr) return nullptr;
    const jfloat isi[2] = {ukuran.width, ukuran.height};
    env->SetFloatArrayRegion(hasil, 0, 2, isi);
    return hasil;
}

// Merender sebagian halaman ke `kanvas` (ByteBuffer langsung, RGBA 8888, baris
// rapat = lebar * 4). Halaman diskalakan ke lebarHalaman x tinggiHalaman piksel
// lalu digeser (-x, -y), jadi satu panggilan = satu ubin. 0 = berhasil.
JNIEXPORT jint JNICALL
Java_com_larkpdf_engine_NativeMesin_render(JNIEnv* env, jclass, jlong pegangan, jint halaman,
                                           jobject kanvas, jint lebar, jint tinggi, jint x, jint y,
                                           jint lebarHalaman, jint tinggiHalaman, jint flags) {
    if (lebar <= 0 || tinggi <= 0 || lebar > 8192 || tinggi > 8192) return -GALAT_KANVAS;
    if (lebarHalaman <= 0 || tinggiHalaman <= 0) return -GALAT_KANVAS;

    void* piksel = env->GetDirectBufferAddress(kanvas);
    const jlong kapasitas = env->GetDirectBufferCapacity(kanvas);
    const int64_t perlu = static_cast<int64_t>(lebar) * tinggi * 4;
    if (piksel == nullptr || kapasitas < perlu) return -GALAT_KANVAS;

    HalamanForm h(dari(pegangan), halaman);
    if (h.page == nullptr) return -GALAT_HALAMAN;

    FPDF_BITMAP bitmap = FPDFBitmap_CreateEx(lebar, tinggi, FPDFBitmap_BGRA, piksel, lebar * 4);
    if (bitmap == nullptr) return -GALAT_KANVAS;
    FPDFBitmap_FillRect(bitmap, 0, 0, lebar, tinggi, 0xFFFFFFFF);
    // REVERSE_BYTE_ORDER: keluaran RGBA, sama dengan tata letak Bitmap.Config.ARGB_8888.
    FPDF_RenderPageBitmap(bitmap, h.page, -x, -y, lebarHalaman, tinggiHalaman, 0,
                          flags | FPDF_REVERSE_BYTE_ORDER);
    // Isian formulir (teks, centang, pilihan) digambar terpisah di atas halaman.
    if (h.form != nullptr) {
        FPDF_FFLDraw(h.form, bitmap, h.page, -x, -y, lebarHalaman, tinggiHalaman, 0, flags | FPDF_REVERSE_BYTE_ORDER);
    }
    FPDFBitmap_Destroy(bitmap);
    return 0;
}

JNIEXPORT void JNICALL
Java_com_larkpdf_engine_NativeMesin_tutup(JNIEnv*, jclass, jlong pegangan) {
    delete dari(pegangan);
}

// Semua kemunculan `kueri` (tanpa beda huruf besar-kecil) di satu halaman:
// [nomorHasil, x0, y0, x1, y1, ...]; satu hasil bisa terdiri dari beberapa kotak.
JNIEXPORT jfloatArray JNICALL
Java_com_larkpdf_engine_NativeMesin_cari(JNIEnv* env, jclass, jlong pegangan, jint halaman, jstring kueri) {
    std::vector<float> keluar;
    Dokumen* d = dari(pegangan);
    if (ambilTeks(d, halaman) == nullptr || kueri == nullptr) return keJava(env, keluar);
    const jsize panjang = env->GetStringLength(kueri);
    if (panjang == 0) return keJava(env, keluar);
    std::vector<FPDF_WCHAR> cari(static_cast<size_t>(panjang) + 1, 0);
    env->GetStringRegion(kueri, 0, panjang, reinterpret_cast<jchar*>(cari.data()));
    FPDF_SCHHANDLE pencari = FPDFText_FindStart(d->teks, cari.data(), 0, 0);
    if (pencari == nullptr) return keJava(env, keluar);
    int nomor = 0;
    while (nomor < 2000 && FPDFText_FindNext(pencari)) {
        kotakRentang(d, FPDFText_GetSchResultIndex(pencari), FPDFText_GetSchCount(pencari), keluar, static_cast<float>(nomor), true);
        ++nomor;
    }
    FPDFText_FindClose(pencari);
    return keJava(env, keluar);
}

// Indeks karakter di titik (fx, fy) pecahan halaman, atau -1 bila tak ada teks di dekatnya.
JNIEXPORT jint JNICALL
Java_com_larkpdf_engine_NativeMesin_karakterDi(JNIEnv*, jclass, jlong pegangan, jint halaman, jfloat fx, jfloat fy) {
    Dokumen* d = dari(pegangan);
    if (ambilTeks(d, halaman) == nullptr) return -1;
    double x = 0, y = 0;
    FPDF_DeviceToPage(d->halamanTeksPage, 0, 0, SKALA, SKALA, 0,
                      static_cast<int>(fx * SKALA), static_cast<int>(fy * SKALA), &x, &y);
    int indeks = FPDFText_GetCharIndexAtPos(d->teks, x, y, 6, 6);
    if (indeks < 0) indeks = FPDFText_GetCharIndexAtPos(d->teks, x, y, 18, 18);
    return indeks < 0 ? -1 : indeks;
}

JNIEXPORT jfloatArray JNICALL
Java_com_larkpdf_engine_NativeMesin_kotakTeks(JNIEnv* env, jclass, jlong pegangan, jint halaman, jint awal, jint jumlah) {
    std::vector<float> keluar;
    Dokumen* d = dari(pegangan);
    // jumlah < 0 = sampai akhir halaman (pilihan lintas halaman).
    if (ambilTeks(d, halaman) != nullptr && awal >= 0 && jumlah != 0) {
        const int total = FPDFText_CountChars(d->teks);
        if (awal < total) kotakRentang(d, awal, jumlah < 0 ? total - awal : std::min(jumlah, total - awal), keluar, 0, false);
    }
    return keJava(env, keluar);
}

// Teks [awal, awal+jumlah); jumlah < 0 = sampai akhir halaman.
JNIEXPORT jstring JNICALL
Java_com_larkpdf_engine_NativeMesin_teks(JNIEnv* env, jclass, jlong pegangan, jint halaman, jint awal, jint jumlah) {
    Dokumen* d = dari(pegangan);
    if (ambilTeks(d, halaman) == nullptr) return env->NewStringUTF("");
    const int total = FPDFText_CountChars(d->teks);
    if (awal < 0 || awal >= total) return env->NewStringUTF("");
    const int n = jumlah < 0 ? total - awal : std::min(jumlah, total - awal);
    std::vector<unsigned short> buf(static_cast<size_t>(n) + 1, 0);
    const int tertulis = FPDFText_GetText(d->teks, awal, n, buf.data());
    const jsize panjang = tertulis > 0 ? tertulis - 1 : 0;  // tanpa nol penutup
    return env->NewString(reinterpret_cast<const jchar*>(buf.data()), panjang);
}

// Daftar isi (outline) yang diratakan: "tingkat|halaman|fy|judul". Dibatasi
// kedalaman dan jumlahnya, dan dijaga dari rujukan melingkar (PDF rusak/jahat).
JNIEXPORT jobjectArray JNICALL
Java_com_larkpdf_engine_NativeMesin_daftarIsi(JNIEnv* env, jclass, jlong pegangan) {
    FPDF_DOCUMENT doc = dari(pegangan)->doc;
    std::vector<std::string> baris;
    std::unordered_set<FPDF_BOOKMARK> dilihat;
    std::vector<unsigned short> buf;
    struct Simpul {
        FPDF_BOOKMARK b;
        int tingkat;
    };
    std::vector<Simpul> tumpukan;
    // Anak dimasukkan terbalik supaya urutan keluaran sama dengan urutan dokumen.
    auto masukkanAnak = [&](FPDF_BOOKMARK induk, int tingkat) {
        std::vector<FPDF_BOOKMARK> anak;
        for (FPDF_BOOKMARK b = FPDFBookmark_GetFirstChild(doc, induk); b != nullptr && anak.size() < 5000;
             b = FPDFBookmark_GetNextSibling(doc, b)) {
            if (!dilihat.insert(b).second) break;
            anak.push_back(b);
        }
        for (auto it = anak.rbegin(); it != anak.rend(); ++it) tumpukan.push_back({*it, tingkat});
    };
    masukkanAnak(nullptr, 0);
    while (!tumpukan.empty() && baris.size() < 5000) {
        const Simpul s = tumpukan.back();
        tumpukan.pop_back();
        // Judul kepanjangan (PDF rusak/jahat) dikosongkan, bukan dipotong: PDFium tak mengisi buffer yang kurang.
        unsigned long n = FPDFBookmark_GetTitle(s.b, nullptr, 0);
        if (n > 4096) n = 0;
        buf.assign(n / 2 + 1, 0);
        if (n > 0) FPDFBookmark_GetTitle(s.b, buf.data(), n);
        jstring j = utf16(env, buf, n);
        const std::string judul = keUtf8(env, j);
        env->DeleteLocalRef(j);
        int halaman = -1;
        float fy = -1;
        FPDF_DEST dest = FPDFBookmark_GetDest(doc, s.b);
        if (dest == nullptr) {
            FPDF_ACTION aksi = FPDFBookmark_GetAction(s.b);
            if (aksi != nullptr && FPDFAction_GetType(aksi) == PDFACTION_GOTO) dest = FPDFAction_GetDest(doc, aksi);
        }
        tujuan(doc, dest, &halaman, &fy);
        baris.push_back(std::to_string(s.tingkat) + "|" + std::to_string(halaman) + "|" + rupa(fy) + "|" + judul);
        if (s.tingkat < 16) masukkanAnak(s.b, s.tingkat + 1);
    }
    return keArray(env, baris);
}

// Tautan di satu halaman: "x0|y0|x1|y1|halaman|fy|uri" (pecahan halaman).
// Tautan dalam: halaman >= 0, uri kosong. Tautan luar: halaman -1. Alamat yang
// hanya berupa teks (tanpa anotasi) ikut dideteksi lewat FPDFLink_LoadWebLinks.
JNIEXPORT jobjectArray JNICALL
Java_com_larkpdf_engine_NativeMesin_tautan(JNIEnv* env, jclass, jlong pegangan, jint halaman) {
    Dokumen* d = dari(pegangan);
    std::vector<std::string> baris;
    if (ambilTeks(d, halaman) == nullptr) return keArray(env, baris);
    auto kotak = [&](double kiri, double atas, double kanan, double bawah) {
        int x0 = 0, y0 = 0, x1 = 0, y1 = 0;
        FPDF_PageToDevice(d->halamanTeksPage, 0, 0, SKALA, SKALA, 0, kiri, atas, &x0, &y0);
        FPDF_PageToDevice(d->halamanTeksPage, 0, 0, SKALA, SKALA, 0, kanan, bawah, &x1, &y1);
        return rupa(static_cast<float>(std::min(x0, x1)) / SKALA) + "|" + rupa(static_cast<float>(std::min(y0, y1)) / SKALA) + "|" +
               rupa(static_cast<float>(std::max(x0, x1)) / SKALA) + "|" + rupa(static_cast<float>(std::max(y0, y1)) / SKALA);
    };
    int posisi = 0;
    FPDF_LINK link = nullptr;
    while (baris.size() < 1000 && FPDFLink_Enumerate(d->halamanTeksPage, &posisi, &link)) {
        FS_RECTF r{};
        if (!FPDFLink_GetAnnotRect(link, &r)) continue;
        int ke = -1;
        float fy = -1;
        std::string uri;
        FPDF_DEST dest = FPDFLink_GetDest(d->doc, link);
        FPDF_ACTION aksi = dest == nullptr ? FPDFLink_GetAction(link) : nullptr;
        if (aksi != nullptr) {
            const unsigned long jenis = FPDFAction_GetType(aksi);
            if (jenis == PDFACTION_GOTO) dest = FPDFAction_GetDest(d->doc, aksi);
            else if (jenis == PDFACTION_URI) uri = alamat(d->doc, aksi);
        }
        if (dest != nullptr && !tujuan(d->doc, dest, &ke, &fy)) continue;
        if (dest == nullptr && uri.empty()) continue;
        baris.push_back(kotak(r.left, r.top, r.right, r.bottom) + "|" + std::to_string(ke) + "|" + rupa(fy) + "|" + uri);
    }
    FPDF_PAGELINK web = FPDFLink_LoadWebLinks(d->teks);
    if (web != nullptr) {
        const int n = std::min(FPDFLink_CountWebLinks(web), 500);
        std::vector<unsigned short> buf;
        for (int i = 0; i < n; ++i) {
            const int panjang = FPDFLink_GetURL(web, i, nullptr, 0);
            if (panjang <= 1 || panjang > 4096) continue;
            buf.assign(static_cast<size_t>(panjang), 0);
            FPDFLink_GetURL(web, i, buf.data(), panjang);
            jstring j = env->NewString(reinterpret_cast<const jchar*>(buf.data()), panjang - 1);
            const std::string uri = keUtf8(env, j);
            env->DeleteLocalRef(j);
            const int nKotak = std::min(FPDFLink_CountRects(web, i), 16);
            for (int k = 0; k < nKotak; ++k) {
                double kiri = 0, atas = 0, kanan = 0, bawah = 0;
                if (FPDFLink_GetRect(web, i, k, &kiri, &atas, &kanan, &bawah)) {
                    baris.push_back(kotak(kiri, atas, kanan, bawah) + "|-1|-1|" + uri);
                }
            }
        }
        FPDFLink_CloseWebLinks(web);
    }
    return keArray(env, baris);
}

// Metadata dokumen, urutan tetap: Title, Author, Subject, Keywords, Creator,
// Producer, CreationDate, ModDate, lalu versi PDF (mis. "17" untuk 1.7).
JNIEXPORT jobjectArray JNICALL
Java_com_larkpdf_engine_NativeMesin_info(JNIEnv* env, jclass, jlong pegangan) {
    FPDF_DOCUMENT doc = dari(pegangan)->doc;
    static const char* const KUNCI[] = {"Title", "Author", "Subject", "Keywords", "Creator", "Producer", "CreationDate", "ModDate"};
    std::vector<std::string> baris;
    std::vector<unsigned short> buf;
    for (const char* kunci : KUNCI) {
        unsigned long n = FPDF_GetMetaText(doc, kunci, nullptr, 0);
        if (n > 8192) n = 0;
        buf.assign(n / 2 + 1, 0);
        if (n > 0) FPDF_GetMetaText(doc, kunci, buf.data(), n);
        jstring j = utf16(env, buf, n);
        baris.push_back(keUtf8(env, j));
        env->DeleteLocalRef(j);
    }
    int versi = 0;
    FPDF_GetFileVersion(doc, &versi);
    baris.push_back(std::to_string(versi));
    return keArray(env, baris);
}

// Izin dokumen: bit /P (PDF 32000 tabel 22). Semua bit (-1) = tanpa enkripsi atau dibuka
// dengan password pemilik.
JNIEXPORT jint JNICALL
Java_com_larkpdf_engine_NativeMesin_izin(JNIEnv*, jclass, jlong pegangan) {
    return static_cast<jint>(FPDF_GetDocPermissions(dari(pegangan)->doc));
}

// Arah baca dari /ViewerPreferences /Direction: 1 = kanan ke kiri (/R2L), 0 = kiri ke kanan atau tak ditentukan.
JNIEXPORT jint JNICALL
Java_com_larkpdf_engine_NativeMesin_arah(JNIEnv*, jclass, jlong pegangan) {
    return kananKeKiri(dari(pegangan)->doc) ? 1 : 0;
}

// PDF baru dari halaman dokumen-dokumen terbuka, ditulis ke fdKeluar.
// daftar = [indeksSumber, halaman, putar (kelipatan 90 derajat searah jarum jam)] berulang;
// [SUSUN_KOSONG, lebar, tinggi] = halaman kosong, ukurannya dalam 1/100 poin.
// Halaman berurutan dari sumber yang sama diimpor sekaligus supaya sumber daya
// bersama (huruf, gambar) tak tergandakan. Mengembalikan jumlah halaman, atau galat negatif.
JNIEXPORT jint JNICALL
Java_com_larkpdf_engine_NativeMesin_susun(JNIEnv* env, jclass, jlongArray sumber, jintArray daftar, jint fdKeluar) {
    const jsize nSumber = env->GetArrayLength(sumber);
    const jsize n = env->GetArrayLength(daftar);
    if (nSumber <= 0 || n <= 0 || n % 3 != 0) return -GALAT_HALAMAN;
    std::vector<jlong> pegangan(static_cast<size_t>(nSumber));
    env->GetLongArrayRegion(sumber, 0, nSumber, pegangan.data());
    std::vector<jint> d(static_cast<size_t>(n));
    env->GetIntArrayRegion(daftar, 0, n, d.data());

    FPDF_DOCUMENT baru = FPDF_CreateNewDocument();
    if (baru == nullptr) return -GALAT_SIMPAN;
    int posisi = 0;
    jint hasil = 0;
    for (jsize i = 0; i < n && hasil == 0;) {
        const jint s = d[i];
        if (s == SUSUN_KOSONG) {
            const double lebar = d[i + 1] / 100.0;
            const double tinggi = d[i + 2] / 100.0;
            if (!(lebar >= 3 && lebar <= 14400 && tinggi >= 3 && tinggi <= 14400)) {
                hasil = -GALAT_HALAMAN;
                break;
            }
            FPDF_PAGE page = FPDFPage_New(baru, posisi, lebar, tinggi);
            if (page == nullptr) {
                hasil = -GALAT_SIMPAN;
                break;
            }
            FPDF_ClosePage(page);
            ++posisi;
            i += 3;
            continue;
        }
        if (s < 0 || s >= nSumber) {
            hasil = -GALAT_HALAMAN;
            break;
        }
        FPDF_DOCUMENT asal = dari(pegangan[s])->doc;
        const int jumlahAsal = FPDF_GetPageCount(asal);
        std::vector<int> halaman;
        jsize j = i;
        while (j < n && d[j] == s) {
            if (d[j + 1] < 0 || d[j + 1] >= jumlahAsal) {
                hasil = -GALAT_HALAMAN;
                break;
            }
            halaman.push_back(d[j + 1]);
            j += 3;
        }
        if (hasil != 0) break;
        if (!FPDF_ImportPagesByIndex(baru, asal, halaman.data(), static_cast<unsigned long>(halaman.size()), posisi)) {
            hasil = -GALAT_SIMPAN;
            break;
        }
        for (size_t k = 0; k < halaman.size(); ++k) {
            const int putar = ((d[i + static_cast<jsize>(k) * 3 + 2] % 4) + 4) % 4;
            if (putar == 0) continue;
            FPDF_PAGE page = FPDF_LoadPage(baru, posisi + static_cast<int>(k));
            if (page == nullptr) continue;
            FPDFPage_SetRotation(page, (FPDFPage_GetRotation(page) + putar) % 4);
            FPDF_ClosePage(page);
        }
        posisi += static_cast<int>(halaman.size());
        i = j;
    }
    if (hasil == 0) {
        FPDF_CopyViewerPreferences(baru, dari(pegangan[0])->doc);
        hasil = simpanKe(baru, fdKeluar) ? posisi : -GALAT_SIMPAN;
    }
    FPDF_CloseDocument(baru);
    return hasil;
}

// PDF baru dari gambar JPEG (satu gambar = satu halaman, memenuhi halaman).
// ukuran = [lebarPt, tinggiPt] per gambar. JPEG disalin apa adanya (tanpa kompres ulang).
JNIEXPORT jint JNICALL
Java_com_larkpdf_engine_NativeMesin_dariGambar(JNIEnv* env, jclass, jintArray fdGambar, jfloatArray ukuran, jint fdKeluar) {
    const jsize n = env->GetArrayLength(fdGambar);
    if (n <= 0 || env->GetArrayLength(ukuran) != n * 2) return -GALAT_HALAMAN;
    std::vector<jint> fd(static_cast<size_t>(n));
    env->GetIntArrayRegion(fdGambar, 0, n, fd.data());
    std::vector<jfloat> u(static_cast<size_t>(n) * 2);
    env->GetFloatArrayRegion(ukuran, 0, n * 2, u.data());

    FPDF_DOCUMENT baru = FPDF_CreateNewDocument();
    if (baru == nullptr) return -GALAT_SIMPAN;
    jint hasil = 0;
    for (jsize k = 0; k < n && hasil == 0; ++k) {
        const double lebar = u[k * 2];
        const double tinggi = u[k * 2 + 1];
        struct stat st {};
        if (lebar < 1 || tinggi < 1 || lebar > 14400 || tinggi > 14400 || fstat(fd[k], &st) != 0 || st.st_size <= 0) {
            hasil = -GALAT_HALAMAN;
            break;
        }
        Masukan m;
        m.fd = fd[k];
        m.akses.m_FileLen = static_cast<unsigned long>(st.st_size);
        m.akses.m_GetBlock = bacaMasukan;
        m.akses.m_Param = &m;
        FPDF_PAGE page = FPDFPage_New(baru, k, lebar, tinggi);
        FPDF_PAGEOBJECT gambar = page != nullptr ? FPDFPageObj_NewImageObj(baru) : nullptr;
        if (gambar == nullptr || !FPDFImageObj_LoadJpegFileInline(&page, 1, gambar, &m.akses)) {
            if (gambar != nullptr) FPDFPageObj_Destroy(gambar);
            hasil = -GALAT_FORMAT_GAMBAR;
        } else {
            FPDFImageObj_SetMatrix(gambar, lebar, 0, 0, tinggi, 0, 0);
            FPDFPage_InsertObject(page, gambar);
            if (!FPDFPage_GenerateContent(page)) hasil = -GALAT_SIMPAN;
        }
        if (page != nullptr) FPDF_ClosePage(page);
    }
    if (hasil == 0) hasil = simpanKe(baru, fdKeluar) ? n : -GALAT_SIMPAN;
    FPDF_CloseDocument(baru);
    return hasil;
}

// Anotasi baru di halaman. data (pecahan halaman, kiri-atas):
//   stabilo: [x0, y0, x1, y1] per kotak teks
//   tinta:   [n, x, y, x, y, ...] per goresan (n = jumlah titik)
//   catatan: [x, y] tempat ikon, teks = isinya
//   isi:     [n, x, y, x, y, ...] per bentuk tertutup (tanda tangan diketik/dari foto), diisi aturan nonzero
//   garis, panah: [x0, y0, x1, y1] pangkal dan ujung; jadi tinta (PDFium tak bisa membuat /Line),
//            panah = batang + kepala terbuka, jadi tampil sama di semua penampil
//   kotak, elips: [x0, y0, x1, y1] dua pojok; jadi /Square, /Circle bergaris tanpa isi
// warna ARGB, tebal = tebal garis tinta/bentuk (poin), nama = /NM unik untuk urung.
JNIEXPORT jboolean JNICALL
Java_com_larkpdf_engine_NativeMesin_tambahAnotasi(JNIEnv* env, jclass, jlong pegangan, jint halaman, jint jenis,
                                                  jfloatArray data, jint warna, jfloat tebal, jstring teks, jstring nama) {
    const jsize n = data != nullptr ? env->GetArrayLength(data) : 0;
    if (n <= 0 || n > 400000) return JNI_FALSE;
    std::vector<float> v(static_cast<size_t>(n));
    env->GetFloatArrayRegion(data, 0, n, v.data());
    Halaman h(dari(pegangan)->doc, halaman);
    if (h.page == nullptr) return JNI_FALSE;

    FPDF_ANNOTATION_SUBTYPE jenisPdf;
    switch (jenis) {
        case ANOT_STABILO: jenisPdf = FPDF_ANNOT_HIGHLIGHT; break;
        case ANOT_TINTA: jenisPdf = FPDF_ANNOT_INK; break;
        case ANOT_CATATAN: jenisPdf = FPDF_ANNOT_TEXT; break;
        case ANOT_ISI: jenisPdf = FPDF_ANNOT_STAMP; break;
        case ANOT_GARIS:
        case ANOT_PANAH: jenisPdf = FPDF_ANNOT_INK; break;
        case ANOT_KOTAK: jenisPdf = FPDF_ANNOT_SQUARE; break;
        case ANOT_ELIPS: jenisPdf = FPDF_ANNOT_CIRCLE; break;
        default: return JNI_FALSE;
    }
    Anot a(FPDFPage_CreateAnnot(h.page, jenisPdf));
    if (a.a == nullptr) return JNI_FALSE;

    bool ok = true;
    Batas batas;
    float lebihan = 0;
    const float tebalBentuk = std::clamp(tebal, 0.25f, 50.0f);
    if (jenis == ANOT_GARIS || jenis == ANOT_PANAH) {
        ok = n == 4;
        const FS_POINTF p0 = ok ? keHalaman(h.page, v[0], v[1]) : FS_POINTF{};
        const FS_POINTF p1 = ok ? keHalaman(h.page, v[2], v[3]) : FS_POINTF{};
        const float panjang = std::hypot(p1.x - p0.x, p1.y - p0.y);
        ok = ok && panjang >= BENTUK_MIN;
        if (ok) {
            FS_POINTF batang[2] = {p0, p1};
            ok = FPDFAnnot_AddInkStroke(a.a, batang, 2) >= 0;
            batas.tambah(p0);
            batas.tambah(p1);
        }
        if (ok && jenis == ANOT_PANAH) {
            // Arah dari ujung kembali ke pangkal, diputar ±SUDUT_PANAH: sayap kiri, ujung, sayap kanan.
            const float dx = (p0.x - p1.x) / panjang, dy = (p0.y - p1.y) / panjang;
            const float sayap = std::min(std::max(KEPALA_PANAH_KALI * tebalBentuk, KEPALA_PANAH_MIN), KEPALA_PANAH_MAKS * panjang);
            const float c = std::cos(SUDUT_PANAH), s = std::sin(SUDUT_PANAH);
            FS_POINTF kepala[3] = {
                {p1.x + sayap * (dx * c - dy * s), p1.y + sayap * (dx * s + dy * c)},
                p1,
                {p1.x + sayap * (dx * c + dy * s), p1.y + sayap * (-dx * s + dy * c)},
            };
            ok = FPDFAnnot_AddInkStroke(a.a, kepala, 3) >= 0;
            batas.tambah(kepala[0]);
            batas.tambah(kepala[2]);
        }
        ok = ok && FPDFAnnot_SetBorder(a.a, 0, 0, tebalBentuk);
        // Sudut lancip di ujung panah menjorok ±1 x tebal melewati titik ujung.
        lebihan = jenis == ANOT_PANAH ? tebalBentuk : tebalBentuk / 2;
    } else if (jenis == ANOT_KOTAK || jenis == ANOT_ELIPS) {
        ok = n == 4;
        if (ok) {
            // Keempat pojok dipetakan: halaman yang diputar tetap benar.
            for (const FS_POINTF& t : {keHalaman(h.page, v[0], v[1]), keHalaman(h.page, v[2], v[1]), keHalaman(h.page, v[0], v[3]),
                                       keHalaman(h.page, v[2], v[3])}) {
                batas.tambah(t);
            }
            ok = batas.kanan - batas.kiri >= BENTUK_MIN && batas.atas - batas.bawah >= BENTUK_MIN;
        }
        // Tampilan buatan PDFium menggambar garis di dalam Rect (Rect diciutkan setengah tebal):
        // Rect diperlebar setengah tebal supaya garisnya tepat di kotak yang ditarik.
        ok = ok && FPDFAnnot_SetBorder(a.a, 0, 0, tebalBentuk);
        lebihan = tebalBentuk / 2;
    } else if (jenis == ANOT_STABILO) {
        ok = n % 4 == 0;
        for (jsize i = 0; ok && i + 3 < n; i += 4) {
            // Keempat pojok dipetakan: halaman yang diputar tetap benar.
            const FS_POINTF p[4] = {keHalaman(h.page, v[i], v[i + 1]), keHalaman(h.page, v[i + 2], v[i + 1]),
                                    keHalaman(h.page, v[i], v[i + 3]), keHalaman(h.page, v[i + 2], v[i + 3])};
            Batas k;
            for (const FS_POINTF& t : p) k.tambah(t);
            // Urutan QuadPoints yang diharapkan penampil: kiri-atas, kanan-atas, kiri-bawah, kanan-bawah.
            const FS_QUADPOINTSF q{k.kiri, k.atas, k.kanan, k.atas, k.kiri, k.bawah, k.kanan, k.bawah};
            ok = FPDFAnnot_AppendAttachmentPoints(a.a, &q);
            for (const FS_POINTF& t : p) batas.tambah(t);
        }
    } else if (jenis == ANOT_TINTA) {
        std::vector<FS_POINTF> titik;
        for (jsize i = 0; ok && i < n;) {
            const int jumlah = static_cast<int>(v[i]);
            if (jumlah <= 0 || i + 1 + jumlah * 2 > n) {
                ok = false;
                break;
            }
            titik.clear();
            for (int k = 0; k < jumlah; ++k) {
                titik.push_back(keHalaman(h.page, v[i + 1 + k * 2], v[i + 2 + k * 2]));
                batas.tambah(titik.back());
            }
            ok = FPDFAnnot_AddInkStroke(a.a, titik.data(), titik.size()) >= 0;
            i += 1 + jumlah * 2;
        }
        ok = ok && FPDFAnnot_SetBorder(a.a, 0, 0, std::clamp(tebal, 0.25f, 50.0f));
        lebihan = tebal / 2;
    } else if (jenis == ANOT_ISI) {
        std::vector<std::vector<FS_POINTF>> bentuk;
        for (jsize i = 0; ok && i < n;) {
            const int jumlah = static_cast<int>(v[i]);
            if (jumlah < 3 || i + 1 + jumlah * 2 > n) {
                ok = false;
                break;
            }
            std::vector<FS_POINTF> p;
            p.reserve(static_cast<size_t>(jumlah));
            for (int k = 0; k < jumlah; ++k) {
                p.push_back(keHalaman(h.page, v[i + 1 + k * 2], v[i + 2 + k * 2]));
                batas.tambah(p.back());
            }
            bentuk.push_back(std::move(p));
            i += 1 + jumlah * 2;
        }
        ok = ok && !bentuk.empty();
        // Rect lebih dulu: tampilan (/AP) kosong dibuat dengan BBox = Rect, lalu path diisikan ke sana
        // dalam koordinat halaman. Satu path banyak subpath: lubang huruf (o, e) tetap berlubang.
        lebihan = 0.5f;
        if (ok) {
            const FS_RECTF r = batas.rect(lebihan);
            ok = FPDFAnnot_SetRect(a.a, &r);
        }
        FPDF_PAGEOBJECT path = ok ? FPDFPageObj_CreateNewPath(bentuk[0][0].x, bentuk[0][0].y) : nullptr;
        ok = ok && path != nullptr;
        for (size_t s = 0; ok && s < bentuk.size(); ++s) {
            const std::vector<FS_POINTF>& p = bentuk[s];
            if (s > 0) ok = FPDFPath_MoveTo(path, p[0].x, p[0].y);
            for (size_t k = 1; ok && k < p.size(); ++k) ok = FPDFPath_LineTo(path, p[k].x, p[k].y);
            ok = ok && FPDFPath_Close(path);
        }
        ok = ok && FPDFPath_SetDrawMode(path, FPDF_FILLMODE_WINDING, 0) &&
             FPDFPageObj_SetFillColor(path, (warna >> 16) & 0xFF, (warna >> 8) & 0xFF, warna & 0xFF,
                                      (static_cast<unsigned int>(warna) >> 24) & 0xFF);
        if (ok) {
            ok = FPDFAnnot_AppendObject(a.a, path);
            if (ok) path = nullptr;  // kini milik anotasi
        }
        if (path != nullptr) FPDFPageObj_Destroy(path);
    } else {
        ok = n == 2;
        if (ok) {
            const FS_POINTF p = keHalaman(h.page, v[0], v[1]);
            // Ikon berpusat di titik ketukan.
            batas.tambah({p.x - SISI_CATATAN / 2, p.y - SISI_CATATAN / 2});
            batas.tambah({p.x + SISI_CATATAN / 2, p.y + SISI_CATATAN / 2});
            ok = FPDFAnnot_SetStringValue(a.a, "Contents", lebar(env, teks).data());
        }
    }
    if (ok && !batas.kosong() && jenis != ANOT_ISI) {
        const FS_RECTF r = batas.rect(lebihan);
        ok = FPDFAnnot_SetRect(a.a, &r);
    }
    if (ok) {
        // Warna stempel ada di path-nya sendiri; /C pada stempel tak bermakna.
        if (jenis != ANOT_ISI) {
            FPDFAnnot_SetColor(a.a, FPDFANNOT_COLORTYPE_Color, (warna >> 16) & 0xFF, (warna >> 8) & 0xFF, warna & 0xFF,
                               (static_cast<unsigned int>(warna) >> 24) & 0xFF);
        }
        const int bendera = jenis == ANOT_CATATAN ? FPDF_ANNOT_FLAG_PRINT | FPDF_ANNOT_FLAG_NOZOOM | FPDF_ANNOT_FLAG_NOROTATE
                                                  : FPDF_ANNOT_FLAG_PRINT;
        FPDFAnnot_SetFlags(a.a, bendera);
        ok = FPDFAnnot_SetStringValue(a.a, "NM", lebar(env, nama).data());
    }
    if (!ok) {
        // Anotasi setengah jadi tak boleh tertinggal di dokumen.
        const int indeks = FPDFPage_GetAnnotIndex(h.page, a.a);
        if (indeks >= 0) FPDFPage_RemoveAnnot(h.page, indeks);
        return JNI_FALSE;
    }
    buatTampilan(h.page);
    return JNI_TRUE;
}

// Hapus anotasi bernama [nama] (urung).
JNIEXPORT jboolean JNICALL
Java_com_larkpdf_engine_NativeMesin_hapusAnotasi(JNIEnv* env, jclass, jlong pegangan, jint halaman, jstring nama) {
    Halaman h(dari(pegangan)->doc, halaman);
    if (h.page == nullptr) return JNI_FALSE;
    const std::vector<FPDF_WCHAR> dicari = lebar(env, nama);
    for (int i = FPDFPage_GetAnnotCount(h.page) - 1; i >= 0; --i) {
        Anot a(FPDFPage_GetAnnot(h.page, i));
        if (a.a != nullptr && samaNama(a.a, dicari)) return hapusAnot(h.page, a.a, i) ? JNI_TRUE : JNI_FALSE;
    }
    return JNI_FALSE;
}

// Penghapus: anotasi teratas di titik (fx, fy) disembunyikan (lihat sembunyikan). radius =
// kelonggaran, pecahan lebar halaman. null = tak ada yang kena.
JNIEXPORT jstring JNICALL
Java_com_larkpdf_engine_NativeMesin_sembunyikanAnotasiDi(JNIEnv* env, jclass, jlong pegangan, jint halaman, jfloat fx, jfloat fy,
                                                         jfloat radius, jstring namaBaru) {
    Halaman h(dari(pegangan)->doc, halaman);
    if (h.page == nullptr) return nullptr;
    const FS_POINTF p = keHalaman(h.page, fx, fy);
    const FS_POINTF q = keHalaman(h.page, fx + radius, fy);
    const float r = std::hypot(q.x - p.x, q.y - p.y);
    for (int i = FPDFPage_GetAnnotCount(h.page) - 1; i >= 0; --i) {
        Anot a(FPDFPage_GetAnnot(h.page, i));
        if (a.a == nullptr) continue;
        const FPDF_ANNOTATION_SUBTYPE jenis = FPDFAnnot_GetSubtype(a.a);
        if (!bolehDihapus(jenis) || (FPDFAnnot_GetFlags(a.a) & FPDF_ANNOT_FLAG_HIDDEN) != 0) continue;
        if (kena(a.a, jenis, p, r)) return sembunyikan(env, h.page, a.a, namaBaru);
    }
    return nullptr;
}

// Anotasi ke-[indeks] disembunyikan (hapus catatan; lihat sembunyikan).
JNIEXPORT jstring JNICALL
Java_com_larkpdf_engine_NativeMesin_sembunyikanAnotasi(JNIEnv* env, jclass, jlong pegangan, jint halaman, jint indeks, jstring namaBaru) {
    Halaman h(dari(pegangan)->doc, halaman);
    if (h.page == nullptr) return nullptr;
    Anot a(FPDFPage_GetAnnot(h.page, indeks));
    if (a.a == nullptr || !bolehDihapus(FPDFAnnot_GetSubtype(a.a))) return nullptr;
    return sembunyikan(env, h.page, a.a, namaBaru);
}

// /F anotasi bernama [nama] jadi [bendera]: memunculkan lagi anotasi yang disembunyikan
// penghapus (urung), atau menyembunyikannya lagi (ulang).
JNIEXPORT jboolean JNICALL
Java_com_larkpdf_engine_NativeMesin_aturBenderaAnotasi(JNIEnv* env, jclass, jlong pegangan, jint halaman, jstring nama, jint bendera) {
    Halaman h(dari(pegangan)->doc, halaman);
    if (h.page == nullptr) return JNI_FALSE;
    const std::vector<FPDF_WCHAR> dicari = lebar(env, nama);
    for (int i = FPDFPage_GetAnnotCount(h.page) - 1; i >= 0; --i) {
        Anot a(FPDFPage_GetAnnot(h.page, i));
        if (a.a != nullptr && samaNama(a.a, dicari)) return FPDFAnnot_SetFlags(a.a, bendera) ? JNI_TRUE : JNI_FALSE;
    }
    return JNI_FALSE;
}

// Catatan (anotasi teks) di halaman: "indeks|x0|y0|x1|y1|isi" (pecahan halaman).
JNIEXPORT jobjectArray JNICALL
Java_com_larkpdf_engine_NativeMesin_catatan(JNIEnv* env, jclass, jlong pegangan, jint halaman) {
    std::vector<std::string> baris;
    Halaman h(dari(pegangan)->doc, halaman);
    if (h.page == nullptr) return keArray(env, baris);
    const int jumlah = std::min(FPDFPage_GetAnnotCount(h.page), 5000);
    for (int i = 0; i < jumlah; ++i) {
        Anot a(FPDFPage_GetAnnot(h.page, i));
        if (a.a == nullptr || FPDFAnnot_GetSubtype(a.a) != FPDF_ANNOT_TEXT) continue;
        if ((FPDFAnnot_GetFlags(a.a) & FPDF_ANNOT_FLAG_HIDDEN) != 0) continue;
        FS_RECTF r{};
        if (!FPDFAnnot_GetRect(a.a, &r)) continue;
        int x0 = 0, y0 = 0, x1 = 0, y1 = 0;
        FPDF_PageToDevice(h.page, 0, 0, SKALA, SKALA, 0, r.left, r.top, &x0, &y0);
        FPDF_PageToDevice(h.page, 0, 0, SKALA, SKALA, 0, r.right, r.bottom, &x1, &y1);
        std::vector<FPDF_WCHAR> isi = nilaiTeks(a.a, "Contents");
        jstring j = env->NewString(reinterpret_cast<const jchar*>(isi.data()), static_cast<jsize>(isi.size() - 1));
        const std::string teks = keUtf8(env, j);
        env->DeleteLocalRef(j);
        baris.push_back(std::to_string(i) + "|" + rupa(static_cast<float>(std::min(x0, x1)) / SKALA) + "|" +
                        rupa(static_cast<float>(std::min(y0, y1)) / SKALA) + "|" + rupa(static_cast<float>(std::max(x0, x1)) / SKALA) +
                        "|" + rupa(static_cast<float>(std::max(y0, y1)) / SKALA) + "|" + teks);
    }
    return keArray(env, baris);
}

// Ubah isi catatan ke-[indeks]; teks kosong = hapus catatannya.
JNIEXPORT jboolean JNICALL
Java_com_larkpdf_engine_NativeMesin_ubahCatatan(JNIEnv* env, jclass, jlong pegangan, jint halaman, jint indeks, jstring teks) {
    Halaman h(dari(pegangan)->doc, halaman);
    if (h.page == nullptr) return JNI_FALSE;
    Anot a(FPDFPage_GetAnnot(h.page, indeks));
    if (a.a == nullptr || FPDFAnnot_GetSubtype(a.a) != FPDF_ANNOT_TEXT) return JNI_FALSE;
    if (teks == nullptr || env->GetStringLength(teks) == 0) return hapusAnot(h.page, a.a, indeks) ? JNI_TRUE : JNI_FALSE;
    return FPDFAnnot_SetStringValue(a.a, "Contents", lebar(env, teks).data()) ? JNI_TRUE : JNI_FALSE;
}

// --- Formulir ---------------------------------------------------------------

// Isian formulir di halaman, satu teks per isian, kolom dipisah \x1F:
// indeks, jenis (FPDF_FORMFIELD_*), bendera, x0, y0, x1, y1, label, nilai,
// dicentang (0/1), opsi (dipisah \x1E), indeks opsi terpilih (dipisah koma).
JNIEXPORT jobjectArray JNICALL
Java_com_larkpdf_engine_NativeMesin_isian(JNIEnv* env, jclass, jlong pegangan, jint halaman) {
    std::vector<std::string> baris;
    Dokumen* d = dari(pegangan);
    if (d->form == nullptr) return keArray(env, baris);
    HalamanForm h(d, halaman);
    if (h.page == nullptr) return keArray(env, baris);
    const std::string P(1, '\x1F');
    const int jumlah = std::min(FPDFPage_GetAnnotCount(h.page), 5000);
    for (int i = 0; i < jumlah; ++i) {
        Anot a(FPDFPage_GetAnnot(h.page, i));
        if (a.a == nullptr || FPDFAnnot_GetSubtype(a.a) != FPDF_ANNOT_WIDGET) continue;
        if ((FPDFAnnot_GetFlags(a.a) & (FPDF_ANNOT_FLAG_HIDDEN | FPDF_ANNOT_FLAG_INVISIBLE | FPDF_ANNOT_FLAG_NOVIEW)) != 0) continue;
        const int jenis = FPDFAnnot_GetFormFieldType(d->form, a.a);
        if (jenis < FPDF_FORMFIELD_CHECKBOX || jenis > FPDF_FORMFIELD_TEXTFIELD) continue;
        FS_RECTF r{};
        if (!FPDFAnnot_GetRect(a.a, &r)) continue;
        int x0 = 0, y0 = 0, x1 = 0, y1 = 0;
        FPDF_PageToDevice(h.page, 0, 0, SKALA, SKALA, 0, r.left, r.top, &x0, &y0);
        FPDF_PageToDevice(h.page, 0, 0, SKALA, SKALA, 0, r.right, r.bottom, &x1, &y1);
        std::string label = teksPdfium(env, [&](unsigned short* b, unsigned long n) { return FPDFAnnot_GetFormFieldAlternateName(d->form, a.a, b, n); });
        if (label.empty()) label = teksPdfium(env, [&](unsigned short* b, unsigned long n) { return FPDFAnnot_GetFormFieldName(d->form, a.a, b, n); });
        const std::string nilai = teksPdfium(env, [&](unsigned short* b, unsigned long n) { return FPDFAnnot_GetFormFieldValue(d->form, a.a, b, n); });
        const bool centang = (jenis == FPDF_FORMFIELD_CHECKBOX || jenis == FPDF_FORMFIELD_RADIOBUTTON) && FPDFAnnot_IsChecked(d->form, a.a);
        std::string opsi, terpilih;
        if (jenis == FPDF_FORMFIELD_COMBOBOX || jenis == FPDF_FORMFIELD_LISTBOX) {
            const int n = std::min(FPDFAnnot_GetOptionCount(d->form, a.a), 1000);
            for (int k = 0; k < n; ++k) {
                if (k > 0) opsi += '\x1E';
                opsi += teksPdfium(env, [&](unsigned short* b, unsigned long len) { return FPDFAnnot_GetOptionLabel(d->form, a.a, k, b, len); });
                if (FPDFAnnot_IsOptionSelected(d->form, a.a, k)) {
                    if (!terpilih.empty()) terpilih += ',';
                    terpilih += std::to_string(k);
                }
            }
        }
        baris.push_back(std::to_string(i) + P + std::to_string(jenis) + P + std::to_string(FPDFAnnot_GetFormFieldFlags(d->form, a.a)) + P +
                        rupa(static_cast<float>(std::min(x0, x1)) / SKALA) + P + rupa(static_cast<float>(std::min(y0, y1)) / SKALA) + P +
                        rupa(static_cast<float>(std::max(x0, x1)) / SKALA) + P + rupa(static_cast<float>(std::max(y0, y1)) / SKALA) + P +
                        label + P + nilai + P + (centang ? "1" : "0") + P + opsi + P + terpilih);
    }
    return keArray(env, baris);
}

// Ganti isi kolom teks (atau pilihan yang bisa diketik) ke-[indeks].
JNIEXPORT jboolean JNICALL
Java_com_larkpdf_engine_NativeMesin_isiTeks(JNIEnv* env, jclass, jlong pegangan, jint halaman, jint indeks, jstring teks) {
    Dokumen* d = dari(pegangan);
    HalamanForm h(d, halaman);
    Anot a(isianBisaDiubah(d, h.page, indeks));
    if (a.a == nullptr) return JNI_FALSE;
    const int jenis = FPDFAnnot_GetFormFieldType(d->form, a.a);
    const bool bisaKetik = jenis == FPDF_FORMFIELD_TEXTFIELD ||
                           (jenis == FPDF_FORMFIELD_COMBOBOX && (FPDFAnnot_GetFormFieldFlags(d->form, a.a) & FPDF_FORMFLAG_CHOICE_EDIT) != 0);
    if (!bisaKetik || !FORM_SetFocusedAnnot(d->form, a.a)) return JNI_FALSE;
    FORM_SelectAllText(d->form, h.page);
    FORM_ReplaceSelection(d->form, h.page, lebar(env, teks).data());
    // Lepas fokus = nilai disimpan ke kolom dan tampilannya dibuat ulang.
    return FORM_ForceToKillFocus(d->form) ? JNI_TRUE : JNI_FALSE;
}

// Centang/radio ke-[indeks]: diketuk seperti jari di tengah kotaknya.
JNIEXPORT jboolean JNICALL
Java_com_larkpdf_engine_NativeMesin_ketukIsian(JNIEnv*, jclass, jlong pegangan, jint halaman, jint indeks) {
    Dokumen* d = dari(pegangan);
    HalamanForm h(d, halaman);
    Anot a(isianBisaDiubah(d, h.page, indeks));
    if (a.a == nullptr) return JNI_FALSE;
    const int jenis = FPDFAnnot_GetFormFieldType(d->form, a.a);
    FS_RECTF r{};
    if ((jenis != FPDF_FORMFIELD_CHECKBOX && jenis != FPDF_FORMFIELD_RADIOBUTTON) || !FPDFAnnot_GetRect(a.a, &r)) return JNI_FALSE;
    const double x = (r.left + r.right) / 2;
    const double y = (r.top + r.bottom) / 2;
    FORM_OnLButtonDown(d->form, h.page, 0, x, y);
    FORM_OnLButtonUp(d->form, h.page, 0, x, y);
    FORM_ForceToKillFocus(d->form);
    return JNI_TRUE;
}

// Pilihan daftar/menu ke-[indeks]: opsi terpilih = [opsi] (menu: satu saja).
JNIEXPORT jboolean JNICALL
Java_com_larkpdf_engine_NativeMesin_pilihOpsi(JNIEnv* env, jclass, jlong pegangan, jint halaman, jint indeks, jintArray opsi) {
    Dokumen* d = dari(pegangan);
    HalamanForm h(d, halaman);
    Anot a(isianBisaDiubah(d, h.page, indeks));
    if (a.a == nullptr || opsi == nullptr) return JNI_FALSE;
    const int jenis = FPDFAnnot_GetFormFieldType(d->form, a.a);
    if (jenis != FPDF_FORMFIELD_COMBOBOX && jenis != FPDF_FORMFIELD_LISTBOX) return JNI_FALSE;
    const jsize n = env->GetArrayLength(opsi);
    std::vector<jint> dipilih(static_cast<size_t>(n));
    env->GetIntArrayRegion(opsi, 0, n, dipilih.data());
    if (!FORM_SetFocusedAnnot(d->form, a.a)) return JNI_FALSE;
    bool ok = true;
    if (jenis == FPDF_FORMFIELD_COMBOBOX) {
        ok = !dipilih.empty() && FORM_SetIndexSelected(d->form, h.page, dipilih[0], true);
    } else {
        const int jumlah = FPDFAnnot_GetOptionCount(d->form, a.a);
        for (int k = 0; k < jumlah; ++k) {
            const bool pilih = std::find(dipilih.begin(), dipilih.end(), k) != dipilih.end();
            if (pilih != static_cast<bool>(FORM_IsIndexSelected(d->form, h.page, k))) FORM_SetIndexSelected(d->form, h.page, k, pilih);
        }
    }
    FORM_ForceToKillFocus(d->form);
    return ok ? JNI_TRUE : JNI_FALSE;
}

// --- OCR ---------------------------------------------------------------------

// Lapisan teks tak terlihat hasil OCR: kotak [x0, y0, x1, y1] (pecahan halaman,
// kiri-atas) per kata + teksnya. Teks bisa dicari, dipilih, dan disalin, tetapi
// gambar halaman tak berubah. Mengembalikan jumlah kata yang ditambahkan.
JNIEXPORT jint JNICALL
Java_com_larkpdf_engine_NativeMesin_tambahTeksTersembunyi(JNIEnv* env, jclass, jlong pegangan, jint halaman, jfloatArray kotak, jobjectArray kata) {
    Dokumen* d = dari(pegangan);
    if (kotak == nullptr || kata == nullptr) return 0;
    const jsize n = env->GetArrayLength(kata);
    if (n <= 0 || n > 50000 || env->GetArrayLength(kotak) != n * 4) return 0;
    std::vector<float> k(static_cast<size_t>(n) * 4);
    env->GetFloatArrayRegion(kotak, 0, n * 4, k.data());
    // Teks halaman ini berubah: cache halaman teks tak berlaku lagi.
    d->lepasTeks();
    Halaman h(d->doc, halaman);
    if (h.page == nullptr) return 0;
    // Helvetica 1 pt: tinggi glif ~0,93 em (naik 0,718 + turun 0,207).
    constexpr float TINGGI_EM = 0.93f;
    constexpr float TURUN_EM = 0.207f;
    jint ditambah = 0;
    for (jsize i = 0; i < n; ++i) {
        auto* j = static_cast<jstring>(env->GetObjectArrayElement(kata, i));
        const std::vector<FPDF_WCHAR> teks = lebar(env, j);
        if (j != nullptr) env->DeleteLocalRef(j);
        if (teks.size() <= 1) continue;
        const float x0 = k[static_cast<size_t>(i) * 4], y0 = k[static_cast<size_t>(i) * 4 + 1];
        const float x1 = k[static_cast<size_t>(i) * 4 + 2], y1 = k[static_cast<size_t>(i) * 4 + 3];
        if (x1 <= x0 || y1 <= y0) continue;
        FPDF_PAGEOBJECT obj = FPDFPageObj_NewTextObj(d->doc, "Helvetica", 1.0f);
        if (obj == nullptr) continue;
        // Spasi penutup kata (pemisah dengan kata berikutnya) tak ikut direntangkan ke kotak kata.
        std::vector<FPDF_WCHAR> inti = teks;
        while (inti.size() > 2 && inti[inti.size() - 2] == ' ') inti.erase(inti.end() - 2);
        float l = 0, b = 0, r = 0, a = 0;
        if (!FPDFText_SetText(obj, inti.data()) || !FPDFTextObj_SetTextRenderMode(obj, FPDF_TEXTRENDERMODE_INVISIBLE) ||
            !FPDFPageObj_GetBounds(obj, &l, &b, &r, &a) || r - l <= 0.0001f || !FPDFText_SetText(obj, teks.data())) {
            FPDFPageObj_Destroy(obj);
            continue;
        }
        // Arah kata di layar dipetakan ke ruang halaman: halaman yang diputar tetap benar.
        const FS_POINTF kiriBawah = keHalaman(h.page, x0, y1);
        const FS_POINTF kananBawah = keHalaman(h.page, x1, y1);
        const FS_POINTF kiriAtas = keHalaman(h.page, x0, y0);
        const float vx = kananBawah.x - kiriBawah.x, vy = kananBawah.y - kiriBawah.y;
        const float wx = kiriAtas.x - kiriBawah.x, wy = kiriAtas.y - kiriBawah.y;
        const float panjang = std::hypot(vx, vy), tinggi = std::hypot(wx, wy);
        if (panjang < 0.01f || tinggi < 0.01f) {
            FPDFPageObj_Destroy(obj);
            continue;
        }
        const float sx = panjang / (r - l), sy = tinggi / TINGGI_EM;
        const float ux = vx / panjang, uy = vy / panjang, tx = wx / tinggi, ty = wy / tinggi;
        // Garis dasar sedikit di atas sisi bawah kotak (ruang huruf berekor seperti g, p, y).
        const FS_MATRIX m{ux * sx, uy * sx, tx * sy, ty * sy,
                          kiriBawah.x + tx * TURUN_EM * sy - ux * l * sx, kiriBawah.y + ty * TURUN_EM * sy - uy * l * sx};
        FPDFPageObj_TransformF(obj, &m);
        FPDFPage_InsertObject(h.page, obj);
        ++ditambah;
    }
    // Hanya aliran isi baru yang ditulis; isi halaman lama tak disentuh.
    if (ditambah > 0 && !FPDFPage_GenerateContent(h.page)) return 0;
    return ditambah;
}

// Redaksi satu halaman (lihat lark_redaksi.h). [ok, rata, huruf, dibangun, gambar, vektor, anotasi]; null = gagal.
JNIEXPORT jintArray JNICALL
Java_com_larkpdf_engine_NativeMesin_redaksi(JNIEnv* env, jclass, jlong pegangan, jint halaman, jfloatArray kotak, jboolean rata) {
    Dokumen* d = dari(pegangan);
    d->lepasTeks();
    Halaman h(d->doc, halaman);
    if (h.page == nullptr) return nullptr;
    const std::vector<lark::KotakPdf> area = kotakPdf(env, h.page, kotak);
    if (area.empty()) return nullptr;
    const lark::HasilRedaksi r = rata ? lark::ratakanHalaman(d->doc, h.page, area) : lark::redaksiHalaman(d->doc, halaman, h.page, area);
    const jint isi[7] = {r.ok ? 1 : 0, r.rata ? 1 : 0, r.huruf, r.dibangun, r.gambar, r.vektor, r.anotasi};
    jintArray hasil = env->NewIntArray(7);
    if (hasil != nullptr) env->SetIntArrayRegion(hasil, 0, 7, isi);
    return hasil;
}

// Huruf yang masih ada di kotak; dipakai pada berkas hasil redaksi yang dibuka ulang. Negatif = galat.
JNIEXPORT jint JNICALL
Java_com_larkpdf_engine_NativeMesin_sisaRedaksi(JNIEnv* env, jclass, jlong pegangan, jint halaman, jfloatArray kotak) {
    Dokumen* d = dari(pegangan);
    d->lepasTeks();
    Halaman h(d->doc, halaman);
    if (h.page == nullptr) return -GALAT_HALAMAN;
    const std::vector<lark::KotakPdf> area = kotakPdf(env, h.page, kotak);
    return lark::sisaHuruf(h.page, area);
}

// Tulis dokumen penuh tanpa enkripsi (hasil redaksi: tak ada sisa revisi lama).
JNIEXPORT jboolean JNICALL
Java_com_larkpdf_engine_NativeMesin_simpanBersih(JNIEnv*, jclass, jlong pegangan, jint fd) {
    Dokumen* d = dari(pegangan);
    if (d->form != nullptr) FORM_ForceToKillFocus(d->form);
    return simpanKe(d->doc, fd, FPDF_REMOVE_SECURITY) ? JNI_TRUE : JNI_FALSE;
}

// Tanda tangan digital di dokumen: "rentang|subfilter|waktu|docmdp|alasan" per tanda tangan;
// rentang = ByteRange dipisah koma. Pemeriksaan kriptografi dilakukan app.
JNIEXPORT jobjectArray JNICALL
Java_com_larkpdf_engine_NativeMesin_daftarTtd(JNIEnv* env, jclass, jlong pegangan) {
    Dokumen* d = dari(pegangan);
    std::vector<std::string> baris;
    const int n = FPDF_GetSignatureCount(d->doc);
    for (int i = 0; i < n && i < 256; ++i) {
        FPDF_SIGNATURE s = FPDF_GetSignatureObject(d->doc, i);
        if (s == nullptr) continue;
        std::string b;
        const unsigned long jumlah = FPDFSignatureObj_GetByteRange(s, nullptr, 0);
        if (jumlah > 0 && jumlah <= 64) {
            std::vector<int> r(jumlah);
            FPDFSignatureObj_GetByteRange(s, r.data(), jumlah);
            for (unsigned long k = 0; k < jumlah; ++k) b += (k > 0 ? "," : "") + std::to_string(r[k]);
        }
        b += "|";
        const unsigned long panjangSub = FPDFSignatureObj_GetSubFilter(s, nullptr, 0);
        if (panjangSub > 1 && panjangSub < 256) {
            std::string sub(panjangSub, '\0');
            FPDFSignatureObj_GetSubFilter(s, sub.data(), panjangSub);
            b += sub.c_str();
        }
        b += "|";
        const unsigned long panjangWaktu = FPDFSignatureObj_GetTime(s, nullptr, 0);
        if (panjangWaktu > 1 && panjangWaktu < 128) {
            std::string w(panjangWaktu, '\0');
            FPDFSignatureObj_GetTime(s, w.data(), panjangWaktu);
            b += w.c_str();
        }
        b += "|" + std::to_string(FPDFSignatureObj_GetDocMDPPermission(s)) + "|";
        const unsigned long bitaAlasan = FPDFSignatureObj_GetReason(s, nullptr, 0);
        if (bitaAlasan > 2 && bitaAlasan < 4096) {
            std::vector<unsigned short> a(bitaAlasan / 2 + 1, 0);
            FPDFSignatureObj_GetReason(s, a.data(), bitaAlasan);
            std::string alasan = utf8Dari16(a, bitaAlasan);
            for (char& c : alasan) {
                if (c == '\n' || c == '\r') c = ' ';
            }
            b += alasan;
        }
        baris.push_back(b);
    }
    return keArray(env, baris);
}

// --- Sunting teks (lihat lark_sunting.h) ---------------------------------------

// Potongan teks di titik (pecahan halaman): "galat|x0,y0,x1,y1|i1,i2,...|gambar|teks"; null = halaman gagal dimuat.
// gambar 1 = lapisan OCR tak terlihat di atas gambar.
JNIEXPORT jstring JNICALL
Java_com_larkpdf_engine_NativeMesin_potonganTeks(JNIEnv* env, jclass, jlong pegangan, jint halaman, jfloat fx, jfloat fy) {
    Dokumen* d = dari(pegangan);
    Halaman h(d->doc, halaman);
    if (h.page == nullptr) return nullptr;
    const FS_POINTF t = keHalaman(h.page, fx, fy);
    const lark::Potongan p = lark::potonganDi(h.page, t.x, t.y);
    int x0 = 0, y0 = 0, x1 = 0, y1 = 0;
    FPDF_PageToDevice(h.page, 0, 0, SKALA, SKALA, 0, p.kotak.kiri, p.kotak.bawah, &x0, &y0);
    FPDF_PageToDevice(h.page, 0, 0, SKALA, SKALA, 0, p.kotak.kanan, p.kotak.atas, &x1, &y1);
    char kotak[96];
    std::snprintf(kotak, sizeof(kotak), "%.6f,%.6f,%.6f,%.6f", static_cast<double>(std::min(x0, x1)) / SKALA,
                  static_cast<double>(std::min(y0, y1)) / SKALA, static_cast<double>(std::max(x0, x1)) / SKALA,
                  static_cast<double>(std::max(y0, y1)) / SKALA);
    std::string kepala = std::to_string(p.galat) + "|" + kotak + "|";
    for (size_t i = 0; i < p.huruf.size(); ++i) kepala += (i > 0 ? "," : "") + std::to_string(p.huruf[i]);
    kepala += p.gambar ? "|1|" : "|0|";
    std::vector<jchar> semua(kepala.begin(), kepala.end());
    semua.insert(semua.end(), p.teks.begin(), p.teks.end());
    return env->NewString(semua.data(), static_cast<jsize>(semua.size()));
}

// PDF → Word: catatan struktur halaman (lihat lark_word.h). Catatan teks lebih dulu, jadi bila
// halaman luar biasa padat, garis/arsir/vektor di ujung yang dibuang supaya muat di binder.
JNIEXPORT jobjectArray JNICALL
Java_com_larkpdf_engine_NativeMesin_strukturHalaman(JNIEnv* env, jclass, jlong pegangan, jint halaman) {
    constexpr size_t MAKS_HURUF = 300000;  // ±600 KB UTF-16, di bawah batas transaksi binder 1 MB
    Dokumen* d = dari(pegangan);
    Halaman h(d->doc, halaman);
    if (h.page == nullptr) return nullptr;
    const std::vector<std::u16string> catatan = lark::strukturHalaman(d->doc, h.page);
    size_t n = 0, total = 0;
    while (n < catatan.size() && total + catatan[n].size() <= MAKS_HURUF) total += catatan[n++].size();
    jobjectArray hasil = env->NewObjectArray(static_cast<jsize>(n), env->FindClass("java/lang/String"), nullptr);
    for (size_t i = 0; i < n && hasil != nullptr; ++i) {
        jstring j = env->NewString(reinterpret_cast<const jchar*>(catatan[i].data()), static_cast<jsize>(catatan[i].size()));
        env->SetObjectArrayElement(hasil, static_cast<jsize>(i), j);
        env->DeleteLocalRef(j);
    }
    return hasil;
}

// Bandingkan: token bergaya + gambar bersidik mulai token [mulai] (lark_banding.h); null bila
// halaman gagal dimuat.
JNIEXPORT jobjectArray JNICALL
Java_com_larkpdf_engine_NativeMesin_isiBanding(JNIEnv* env, jclass, jlong pegangan, jint halaman, jint mulai) {
    constexpr size_t MAKS_HURUF = 300000;  // ±600 KB UTF-16, di bawah batas transaksi binder 1 MB
    Dokumen* d = dari(pegangan);
    Halaman h(d->doc, halaman);
    if (h.page == nullptr) return nullptr;
    const std::vector<std::u16string> catatan = lark::isiBanding(d->doc, h.page, mulai, MAKS_HURUF);
    jobjectArray hasil = env->NewObjectArray(static_cast<jsize>(catatan.size()), env->FindClass("java/lang/String"), nullptr);
    for (size_t i = 0; i < catatan.size() && hasil != nullptr; ++i) {
        jstring j = env->NewString(reinterpret_cast<const jchar*>(catatan[i].data()), static_cast<jsize>(catatan[i].size()));
        env->SetObjectArrayElement(hasil, static_cast<jsize>(i), j);
        env->DeleteLocalRef(j);
    }
    return hasil;
}

// Gambar objek [indeks] (catatan G) ke kanvas RGBA lebar x tinggi (ByteBuffer langsung).
JNIEXPORT jboolean JNICALL
Java_com_larkpdf_engine_NativeMesin_gambarObjek(JNIEnv* env, jclass, jlong pegangan, jint halaman, jint indeks, jobject kanvas, jint lebar, jint tinggi) {
    if (lebar <= 0 || tinggi <= 0 || lebar > 8192 || tinggi > 8192) return JNI_FALSE;
    auto* piksel = static_cast<uint8_t*>(env->GetDirectBufferAddress(kanvas));
    if (piksel == nullptr || env->GetDirectBufferCapacity(kanvas) < static_cast<jlong>(lebar) * tinggi * 4) return JNI_FALSE;
    Dokumen* d = dari(pegangan);
    Halaman h(d->doc, halaman);
    if (h.page == nullptr) return JNI_FALSE;
    return lark::gambarObjek(d->doc, h.page, indeks, lebar, tinggi, piksel) ? JNI_TRUE : JNI_FALSE;
}

// Ganti teks potongan [huruf] (dari potonganTeks) dengan [baru]. Lihat hasilSunting.
JNIEXPORT jintArray JNICALL
Java_com_larkpdf_engine_NativeMesin_suntingTeks(JNIEnv* env, jclass, jlong pegangan, jint halaman, jintArray huruf, jstring lama, jstring baru) {
    Dokumen* d = dari(pegangan);
    d->lepasTeks();
    const jsize n = huruf != nullptr ? env->GetArrayLength(huruf) : 0;
    if (n <= 0 || n > 4000) return nullptr;
    std::vector<int> potongan(static_cast<size_t>(n));
    env->GetIntArrayRegion(huruf, 0, n, reinterpret_cast<jint*>(potongan.data()));
    lark::HasilSunting h = lark::sunting(d->doc, halaman, potongan, tanpaNul(env, lama), tanpaNul(env, baru), d->idBaru());
    return hasilSunting(env, d, h);
}

// Tambah teks di titik (pecahan; kiri-tengah teks), tegak menurut layar.
JNIEXPORT jintArray JNICALL
Java_com_larkpdf_engine_NativeMesin_tambahTeks(JNIEnv* env, jclass, jlong pegangan, jint halaman, jfloat fx, jfloat fy, jstring teks) {
    Dokumen* d = dari(pegangan);
    d->lepasTeks();
    FS_MATRIX m{1, 0, 0, 1, 0, 0};
    {
        Halaman h(d->doc, halaman);
        if (h.page == nullptr) return nullptr;
        const FS_POINTF o = keHalaman(h.page, fx, fy);
        const FS_POINTF kanan = keHalaman(h.page, fx + 0.01f, fy);
        const FS_POINTF atas = keHalaman(h.page, fx, fy - 0.01f);
        const float vx = kanan.x - o.x, vy = kanan.y - o.y, ux = atas.x - o.x, uy = atas.y - o.y;
        const float pv = std::hypot(vx, vy), pu = std::hypot(ux, uy);
        if (pv < 1e-6f || pu < 1e-6f) return nullptr;
        m = {vx / pv, vy / pv, ux / pu, uy / pu, o.x, o.y};
    }
    lark::HasilSunting h = lark::tambahTeks(d->doc, halaman, m, 0, tanpaNul(env, teks), d->idBaru());
    return hasilSunting(env, d, h);
}

// Urungkan suntingan [id]; catatannya tetap dipegang supaya bisa diulang.
JNIEXPORT jboolean JNICALL
Java_com_larkpdf_engine_NativeMesin_urungSunting(JNIEnv*, jclass, jlong pegangan, jint id) {
    Dokumen* d = dari(pegangan);
    d->lepasTeks();
    for (const std::unique_ptr<lark::Suntingan>& s : d->suntingan) {
        if (s->id == id) return lark::urungkan(d->doc, *s) ? JNI_TRUE : JNI_FALSE;
    }
    return JNI_FALSE;
}

// Ulangi suntingan [id] yang sudah diurungkan.
JNIEXPORT jboolean JNICALL
Java_com_larkpdf_engine_NativeMesin_ulangSunting(JNIEnv*, jclass, jlong pegangan, jint id) {
    Dokumen* d = dari(pegangan);
    d->lepasTeks();
    for (const std::unique_ptr<lark::Suntingan>& s : d->suntingan) {
        if (s->id == id) return lark::ulangi(d->doc, *s) ? JNI_TRUE : JNI_FALSE;
    }
    return JNI_FALSE;
}

// --- Edit gambar (lihat lark_sunting.h) ----------------------------------------

// Gambar di halaman, urut dari bawah ke atas: "indeks|x0,y0,x1,y1,x2,y2|lebarPx,tinggiPx" dengan sudut
// kiri-atas, kanan-atas, kiri-bawah gambar (pecahan). indeks -1 = di dalam form XObject (tak bisa diubah).
// Null = halaman gagal dimuat.
JNIEXPORT jobjectArray JNICALL
Java_com_larkpdf_engine_NativeMesin_daftarGambar(JNIEnv* env, jclass, jlong pegangan, jint halaman) {
    constexpr size_t MAKS_GAMBAR = 4000;
    Dokumen* d = dari(pegangan);
    Halaman h(d->doc, halaman);
    if (h.page == nullptr) return nullptr;
    std::vector<std::string> baris;
    for (const lark::InfoGambar& g : lark::daftarGambar(h.page)) {
        if (baris.size() >= MAKS_GAMBAR) break;
        baris.push_back(std::to_string(g.indeks) + "|" + pecahanGambar(h.page, g.m, 0, 1) + "," + pecahanGambar(h.page, g.m, 1, 1) + "," +
                        pecahanGambar(h.page, g.m, 0, 0) + "|" + std::to_string(g.lebarPx) + "," + std::to_string(g.tinggiPx));
    }
    return keArray(env, baris);
}

// Edit gambar [indeks] (lihat lark::ubahGambar); lama/baru = sudut seperti daftarGambar. Gambar baru:
// JPEG lewat fdJpeg (>= 0), atau piksel BGRA tak terkali alfa lebar x tinggi di bgra. Hasil seperti suntingTeks.
JNIEXPORT jintArray JNICALL
Java_com_larkpdf_engine_NativeMesin_ubahGambar(JNIEnv* env, jclass, jlong pegangan, jint halaman, jint jenis, jint indeks,
                                               jfloatArray lama, jfloatArray baru, jint fdJpeg, jobject bgra, jint lebar, jint tinggi) {
    Dokumen* d = dari(pegangan);
    d->lepasTeks();
    FS_MATRIX mLama{1, 0, 0, 1, 0, 0}, mBaru{1, 0, 0, 1, 0, 0};
    {
        Halaman h(d->doc, halaman);
        if (h.page == nullptr) return nullptr;
        if (jenis != lark::GAMBAR_TAMBAH && !letakDari(env, h.page, lama, mLama)) return nullptr;
        if (jenis != lark::GAMBAR_HAPUS && !letakDari(env, h.page, baru, mBaru)) return nullptr;
    }
    lark::IsiGambar isi;
    Masukan m;
    if (fdJpeg >= 0) {
        struct stat st {};
        if (fstat(fdJpeg, &st) != 0 || st.st_size <= 0 || st.st_size > 64L * 1024 * 1024) return nullptr;
        m.fd = fdJpeg;
        m.akses.m_FileLen = static_cast<unsigned long>(st.st_size);
        m.akses.m_GetBlock = bacaMasukan;
        m.akses.m_Param = &m;
        isi.jpeg = &m.akses;
    } else if (bgra != nullptr) {
        if (lebar <= 0 || tinggi <= 0 || lebar > 8192 || tinggi > 8192) return nullptr;
        const auto* piksel = static_cast<const uint8_t*>(env->GetDirectBufferAddress(bgra));
        if (piksel == nullptr || env->GetDirectBufferCapacity(bgra) < static_cast<jlong>(lebar) * tinggi * 4) return nullptr;
        isi.bgra = piksel;
        isi.lebar = lebar;
        isi.tinggi = tinggi;
    }
    lark::HasilSunting h = lark::ubahGambar(d->doc, halaman, jenis, indeks, mLama, mBaru, &isi, d->idBaru());
    return hasilSunting(env, d, h);
}

// Gambar ke-[indeks] (urutan objek di halaman) sebagai RGBA lebar x tinggi, tegak seperti tersimpan.
JNIEXPORT jboolean JNICALL
Java_com_larkpdf_engine_NativeMesin_pikselGambar(JNIEnv* env, jclass, jlong pegangan, jint halaman, jint indeks, jobject kanvas, jint lebar, jint tinggi) {
    if (lebar <= 0 || tinggi <= 0 || lebar > 8192 || tinggi > 8192) return JNI_FALSE;
    auto* piksel = static_cast<uint8_t*>(env->GetDirectBufferAddress(kanvas));
    if (piksel == nullptr || env->GetDirectBufferCapacity(kanvas) < static_cast<jlong>(lebar) * tinggi * 4) return JNI_FALSE;
    Dokumen* d = dari(pegangan);
    Halaman h(d->doc, halaman);
    if (h.page == nullptr || indeks < 0 || indeks >= FPDFPage_CountObjects(h.page)) return JNI_FALSE;
    FPDF_PAGEOBJECT o = FPDFPage_GetObject(h.page, indeks);
    if (FPDFPageObj_GetType(o) != FPDF_PAGEOBJ_IMAGE) return JNI_FALSE;
    return lark::gambarObjek(d->doc, h.page, o, lebar, tinggi, piksel) ? JNI_TRUE : JNI_FALSE;
}

// JPEG asli gambar ke-[indeks] ke fd (lihat lark::jpegAsli): 1 = tertulis, 0 = bukan JPEG yang bisa disalin, negatif = galat.
JNIEXPORT jint JNICALL
Java_com_larkpdf_engine_NativeMesin_jpegGambar(JNIEnv*, jclass, jlong pegangan, jint halaman, jint indeks, jint fd) {
    Dokumen* d = dari(pegangan);
    Halaman h(d->doc, halaman);
    if (h.page == nullptr) return -GALAT_HALAMAN;
    if (indeks < 0 || indeks >= FPDFPage_CountObjects(h.page)) return 0;
    const std::vector<uint8_t> data = lark::jpegAsli(h.page, FPDFPage_GetObject(h.page, indeks));
    if (data.empty()) return 0;
    size_t tertulis = 0;
    while (tertulis < data.size()) {
        const ssize_t n = write(fd, data.data() + tertulis, data.size() - tertulis);
        if (n < 0 && errno == EINTR) continue;
        if (n <= 0) return -GALAT_SIMPAN;
        tertulis += static_cast<size_t>(n);
    }
    return 1;
}

// Tulis dokumen (beserta perubahannya) ke fd. inkremental: berkas asli + bagian
// perubahan di ujungnya (cepat, tanda tangan digital lama tetap sah).
JNIEXPORT jboolean JNICALL
Java_com_larkpdf_engine_NativeMesin_simpan(JNIEnv*, jclass, jlong pegangan, jint fd, jboolean inkremental) {
    Dokumen* d = dari(pegangan);
    if (d->form != nullptr) FORM_ForceToKillFocus(d->form);
    return simpanKe(d->doc, fd, inkremental ? FPDF_INCREMENTAL : FPDF_NO_INCREMENTAL) ? JNI_TRUE : JNI_FALSE;
}

}  // extern "C"
