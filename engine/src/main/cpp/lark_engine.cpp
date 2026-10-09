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
#include <cstdint>
#include <memory>
#include <string>

#include <sys/stat.h>
#include <unistd.h>

#include "fpdfview.h"

#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, "LarkMesin", __VA_ARGS__)

namespace {

// Kode galat di luar FPDF_ERR_* (1–8). Dikembalikan negatif; cermin di Galat.kt.
constexpr jint GALAT_TAK_BISA_DICARI = 100;  // deskriptor bukan berkas biasa (mis. pipa)
constexpr jint GALAT_KANVAS = 102;           // ukuran kanvas tak masuk akal
constexpr jint GALAT_HALAMAN = FPDF_ERR_PAGE;

struct Dokumen {
    int fd = -1;
    FPDF_FILEACCESS akses{};
    FPDF_DOCUMENT doc = nullptr;

    ~Dokumen() {
        if (doc != nullptr) FPDF_CloseDocument(doc);
        if (fd >= 0) close(fd);
    }
};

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

}  // extern "C"
