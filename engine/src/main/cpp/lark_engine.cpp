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
#include <climits>
#include <cstdio>
#include <cstdint>
#include <memory>
#include <string>
#include <unordered_set>
#include <vector>

#include <sys/stat.h>
#include <unistd.h>

#include "fpdf_doc.h"
#include "fpdf_edit.h"
#include "fpdf_ppo.h"
#include "fpdf_save.h"
#include "fpdf_text.h"
#include "fpdfview.h"

#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, "LarkMesin", __VA_ARGS__)

namespace {

// Kode galat di luar FPDF_ERR_* (1–8). Dikembalikan negatif; cermin di Galat.kt.
constexpr jint GALAT_TAK_BISA_DICARI = 100;  // deskriptor bukan berkas biasa (mis. pipa)
constexpr jint GALAT_KANVAS = 102;           // ukuran kanvas tak masuk akal
constexpr jint GALAT_HALAMAN = FPDF_ERR_PAGE;
constexpr jint GALAT_SIMPAN = 104;           // PDF baru gagal dibuat/ditulis
constexpr jint GALAT_FORMAT_GAMBAR = 105;    // gambar bukan JPEG yang terbaca

struct Dokumen {
    int fd = -1;
    FPDF_FILEACCESS akses{};
    FPDF_DOCUMENT doc = nullptr;

    // Halaman teks terakhir di-cache: seret pilihan teks memanggil berkali-kali di halaman yang sama.
    int halamanTeks = -1;
    FPDF_PAGE halamanTeksPage = nullptr;
    FPDF_TEXTPAGE teks = nullptr;

    void lepasTeks() {
        if (teks != nullptr) FPDFText_ClosePage(teks);
        if (halamanTeksPage != nullptr) FPDF_ClosePage(halamanTeksPage);
        teks = nullptr;
        halamanTeksPage = nullptr;
        halamanTeks = -1;
    }

    ~Dokumen() {
        lepasTeks();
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

bool simpanKe(FPDF_DOCUMENT doc, int fd) {
    Penulis p;
    p.version = 1;
    p.WriteBlock = tulisBlok;
    p.fd = fd;
    return FPDF_SaveAsCopy(doc, &p, FPDF_NO_INCREMENTAL) && !p.gagal;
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

    FPDF_PAGE page = FPDF_LoadPage(dari(pegangan)->doc, halaman);
    if (page == nullptr) return -GALAT_HALAMAN;

    FPDF_BITMAP bitmap = FPDFBitmap_CreateEx(lebar, tinggi, FPDFBitmap_BGRA, piksel, lebar * 4);
    if (bitmap == nullptr) {
        FPDF_ClosePage(page);
        return -GALAT_KANVAS;
    }
    FPDFBitmap_FillRect(bitmap, 0, 0, lebar, tinggi, 0xFFFFFFFF);
    // REVERSE_BYTE_ORDER: keluaran RGBA, sama dengan tata letak Bitmap.Config.ARGB_8888.
    FPDF_RenderPageBitmap(bitmap, page, -x, -y, lebarHalaman, tinggiHalaman, 0,
                          flags | FPDF_REVERSE_BYTE_ORDER);
    FPDFBitmap_Destroy(bitmap);
    FPDF_ClosePage(page);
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

// PDF baru dari halaman dokumen-dokumen terbuka, ditulis ke fdKeluar.
// daftar = [indeksSumber, halaman, putar (kelipatan 90 derajat searah jarum jam)] berulang.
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

}  // extern "C"
