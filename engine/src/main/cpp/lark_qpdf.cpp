// Lark Engine — alat berbasis qpdf: kompres, kunci dengan password (AES-256),
// hapus password. Bekerja langsung pada berkas lewat fd (bukan dokumen PDFium
// yang sedang terbuka), jadi tak perlu antre dengan render. Hasil selalu PDF baru.
#include <jni.h>
#include <android/log.h>

#include <algorithm>
#include <cmath>
#include <csetjmp>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <memory>
#include <set>
#include <string>
#include <vector>

#include <sys/stat.h>
#include <unistd.h>

#include <jpeglib.h>
#include <qpdf/Buffer.hh>
#include <qpdf/Pl_Flate.hh>
#include <qpdf/QPDF.hh>
#include <qpdf/QPDFExc.hh>
#include <qpdf/QPDFObjectHandle.hh>
#include <qpdf/QPDFPageDocumentHelper.hh>
#include <qpdf/QPDFPageObjectHelper.hh>
#include <qpdf/QPDFWriter.hh>

#include "lark_rapikan.h"
#include "lark_tandatangan.h"

#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, "LarkMesin", __VA_ARGS__)

namespace {

// Kode galat, cermin Galat.kt (dikembalikan negatif).
constexpr jint GALAT_FORMAT = 3;
constexpr jint GALAT_SANDI = 4;
constexpr jint GALAT_TAK_BISA_DICARI = 100;
constexpr jint GALAT_SIMPAN = 104;
constexpr jint GALAT_HALAMAN = 6;

// Bit /P yang bisa dicabut saat mengunci, cermin IzinPdf.kt.
constexpr jint IZIN_CETAK = 4;
constexpr jint IZIN_SALIN = 16;

bool tulisSemua(int fd, const char* data, size_t n) {
    while (n > 0) {
        const ssize_t k = write(fd, data, n);
        if (k <= 0) return false;
        data += k;
        n -= static_cast<size_t>(k);
    }
    return true;
}

// Isi byte[] Java sebagai teks (password UTF-8). Dibersihkan pemanggil setelah dipakai.
std::string bita(JNIEnv* env, jbyteArray a) {
    std::string s;
    if (a == nullptr) return s;
    const jsize n = env->GetArrayLength(a);
    s.resize(static_cast<size_t>(n));
    env->GetByteArrayRegion(a, 0, n, reinterpret_cast<jbyte*>(s.data()));
    return s;
}

void bersihkan(std::string& s) {
    std::fill(s.begin(), s.end(), '\0');
}

// Muat PDF dari fd (diduplikasi; fd pemanggil tetap miliknya). qpdf butuh berkas yang bisa dicari.
jint muat(QPDF& pdf, int fd, const std::string* sandi) {
    struct stat st {};
    if (fstat(fd, &st) != 0 || !S_ISREG(st.st_mode)) return GALAT_TAK_BISA_DICARI;
    const int salinan = dup(fd);
    FILE* f = salinan >= 0 ? fdopen(salinan, "rb") : nullptr;
    if (f == nullptr) {
        if (salinan >= 0) close(salinan);
        return GALAT_FORMAT;
    }
    try {
        pdf.setSuppressWarnings(true);
        pdf.processFile("masukan", f, true, sandi != nullptr ? sandi->c_str() : nullptr);
    } catch (QPDFExc& e) {
        if (e.getErrorCode() != qpdf_e_password) LOGW("qpdf muat: %s", e.what());
        return e.getErrorCode() == qpdf_e_password ? GALAT_SANDI : GALAT_FORMAT;
    } catch (std::exception& e) {
        LOGW("qpdf muat: %s", e.what());
        return GALAT_FORMAT;
    }
    return 0;
}

// Tulis hasil ke fd pemanggil (diduplikasi). [atur] mengisi opsi penulis sebelum ditulis.
template <typename F>
jint tulis(QPDF& pdf, int fd, F atur) {
    const int salinan = dup(fd);
    FILE* f = salinan >= 0 ? fdopen(salinan, "wb") : nullptr;
    if (f == nullptr) {
        if (salinan >= 0) close(salinan);
        return GALAT_SIMPAN;
    }
    try {
        QPDFWriter w(pdf);
        w.setOutputFile("keluaran", f, true);
        atur(w);
        w.write();
    } catch (std::exception& e) {
        LOGW("qpdf tulis: %s", e.what());
        return GALAT_SIMPAN;
    }
    return 0;
}

// --- Gambar ------------------------------------------------------------------

// Tingkat kompres: resolusi maksimum gambar (dpi terhadap sisi terpanjang halaman)
// dan mutu JPEG. 0 = tanpa menyentuh gambar (lossless).
struct Tingkat {
    int dpi;
    int mutu;
    bool flateKeJpeg;  // gambar tanpa rugi (Flate) ikut dijadikan JPEG
};
constexpr Tingkat TINGKAT[] = {{0, 0, false}, {150, 72, false}, {100, 55, true}};

// Galat libjpeg tak boleh memanggil exit(): lompat balik ke pemanggil.
struct GalatJpeg {
    jpeg_error_mgr dasar;
    jmp_buf lompat;
};

[[noreturn]] void keluarJpeg(j_common_ptr c) {
    longjmp(reinterpret_cast<GalatJpeg*>(c->err)->lompat, 1);
}

void diamJpeg(j_common_ptr, int) {}
void tanpaPesan(j_common_ptr) {}

void pasangGalat(GalatJpeg& g) {
    jpeg_std_error(&g.dasar);
    g.dasar.error_exit = keluarJpeg;
    g.dasar.emit_message = diamJpeg;
    g.dasar.output_message = tanpaPesan;
}

// JPEG → piksel 8 bit (abu-abu atau RGB). Diperkecil oleh dekoder (1/2 … 1/8) selama
// hasilnya masih ≥ sasaran: cepat dan hemat memori untuk foto besar.
// Hanya data C di bingkai ini (setjmp/longjmp); vektor milik pemanggil.
bool dekode(const unsigned char* data, size_t n, int komponen, int sasaranL, int sasaranT,
            std::vector<unsigned char>& piksel, int& lebar, int& tinggi) {
    jpeg_decompress_struct c;
    GalatJpeg g;
    c.err = &g.dasar;
    pasangGalat(g);
    if (setjmp(g.lompat)) {
        jpeg_destroy_decompress(&c);
        return false;
    }
    jpeg_create_decompress(&c);
    jpeg_mem_src(&c, data, static_cast<unsigned long>(n));
    jpeg_read_header(&c, TRUE);
    if (c.num_components != komponen) {
        jpeg_destroy_decompress(&c);
        return false;
    }
    c.out_color_space = komponen == 1 ? JCS_GRAYSCALE : JCS_RGB;
    unsigned int skala = 1;
    while (skala < 8 &&
           static_cast<int>((c.image_width + skala * 2 - 1) / (skala * 2)) >= sasaranL &&
           static_cast<int>((c.image_height + skala * 2 - 1) / (skala * 2)) >= sasaranT) {
        skala *= 2;
    }
    c.scale_num = 1;
    c.scale_denom = skala;
    jpeg_start_decompress(&c);
    if (c.output_components != komponen) {
        jpeg_destroy_decompress(&c);
        return false;
    }
    lebar = static_cast<int>(c.output_width);
    tinggi = static_cast<int>(c.output_height);
    const size_t baris = static_cast<size_t>(lebar) * static_cast<size_t>(komponen);
    try {
        piksel.resize(baris * static_cast<size_t>(tinggi));
    } catch (...) {
        jpeg_destroy_decompress(&c);
        return false;
    }
    while (c.output_scanline < c.output_height) {
        JSAMPROW b = piksel.data() + baris * c.output_scanline;
        jpeg_read_scanlines(&c, &b, 1);
    }
    jpeg_finish_decompress(&c);
    jpeg_destroy_decompress(&c);
    return true;
}

struct TujuanJpeg {
    unsigned char* buf = nullptr;
    unsigned long ukuran = 0;
};

// Piksel → JPEG (4:2:0, tabel Huffman dioptimalkan).
bool enkode(const unsigned char* piksel, int lebar, int tinggi, int komponen, int mutu, std::string& keluar) {
    jpeg_compress_struct c;
    GalatJpeg g;
    TujuanJpeg t;
    c.err = &g.dasar;
    pasangGalat(g);
    if (setjmp(g.lompat)) {
        jpeg_destroy_compress(&c);
        free(t.buf);
        return false;
    }
    jpeg_create_compress(&c);
    jpeg_mem_dest(&c, &t.buf, &t.ukuran);
    c.image_width = static_cast<JDIMENSION>(lebar);
    c.image_height = static_cast<JDIMENSION>(tinggi);
    c.input_components = komponen;
    c.in_color_space = komponen == 1 ? JCS_GRAYSCALE : JCS_RGB;
    jpeg_set_defaults(&c);
    jpeg_set_quality(&c, mutu, TRUE);
    c.optimize_coding = TRUE;
    jpeg_start_compress(&c, TRUE);
    const size_t baris = static_cast<size_t>(lebar) * static_cast<size_t>(komponen);
    while (c.next_scanline < c.image_height) {
        JSAMPROW b = const_cast<unsigned char*>(piksel + baris * c.next_scanline);
        jpeg_write_scanlines(&c, &b, 1);
    }
    jpeg_finish_compress(&c);
    bool ok = true;
    try {
        keluar.assign(reinterpret_cast<const char*>(t.buf), t.ukuran);
    } catch (...) {
        ok = false;
    }
    jpeg_destroy_compress(&c);
    free(t.buf);
    return ok;
}

// Perkecil dengan rata-rata luas (kotak): tajam dan tanpa artefak gerigi.
void perkecil(const std::vector<unsigned char>& asal, int sl, int st, int n, int tl, int tt, std::vector<unsigned char>& hasil) {
    hasil.assign(static_cast<size_t>(tl) * static_cast<size_t>(tt) * static_cast<size_t>(n), 0);
    std::vector<int> xs(static_cast<size_t>(tl) + 1);
    for (int x = 0; x <= tl; ++x) xs[static_cast<size_t>(x)] = static_cast<int>(static_cast<int64_t>(x) * sl / tl);
    std::vector<uint32_t> jumlah(static_cast<size_t>(tl) * static_cast<size_t>(n));
    for (int ty = 0; ty < tt; ++ty) {
        const int y0 = static_cast<int>(static_cast<int64_t>(ty) * st / tt);
        const int y1 = std::max(y0 + 1, static_cast<int>(static_cast<int64_t>(ty + 1) * st / tt));
        std::fill(jumlah.begin(), jumlah.end(), 0u);
        for (int y = y0; y < y1; ++y) {
            const unsigned char* b = asal.data() + static_cast<size_t>(y) * static_cast<size_t>(sl) * static_cast<size_t>(n);
            for (int tx = 0; tx < tl; ++tx) {
                const int x1 = std::max(xs[static_cast<size_t>(tx)] + 1, xs[static_cast<size_t>(tx) + 1]);
                for (int x = xs[static_cast<size_t>(tx)]; x < x1; ++x) {
                    for (int k = 0; k < n; ++k) jumlah[static_cast<size_t>(tx * n + k)] += b[x * n + k];
                }
            }
        }
        for (int tx = 0; tx < tl; ++tx) {
            const int x0 = xs[static_cast<size_t>(tx)];
            const int x1 = std::max(x0 + 1, xs[static_cast<size_t>(tx) + 1]);
            const uint32_t luas = static_cast<uint32_t>((y1 - y0) * (x1 - x0));
            for (int k = 0; k < n; ++k) {
                hasil[(static_cast<size_t>(ty) * static_cast<size_t>(tl) + static_cast<size_t>(tx)) * static_cast<size_t>(n) + static_cast<size_t>(k)] =
                    static_cast<unsigned char>((jumlah[static_cast<size_t>(tx * n + k)] + luas / 2) / luas);
            }
        }
    }
}

// Jumlah komponen warna yang kita tangani: abu-abu (1) atau RGB (3); 0 = lewati (CMYK, Indexed, ...).
int komponen(QPDFObjectHandle cs) {
    if (cs.isName()) {
        const std::string n = cs.getName();
        return n == "/DeviceGray" ? 1 : n == "/DeviceRGB" ? 3 : 0;
    }
    if (cs.isArray() && cs.getArrayNItems() == 2 && cs.getArrayItem(0).isNameAndEquals("/ICCBased")) {
        QPDFObjectHandle profil = cs.getArrayItem(1);
        if (profil.isStream()) {
            QPDFObjectHandle n = profil.getDict().getKey("/N");
            if (n.isInteger() && (n.getIntValue() == 1 || n.getIntValue() == 3)) return static_cast<int>(n.getIntValue());
        }
    }
    return 0;
}

// Nama filter tunggal; "" = tanpa filter, "?" = berantai/tak dikenal.
std::string filterTunggal(QPDFObjectHandle f) {
    if (f.isNull()) return "";
    if (f.isName()) return f.getName();
    if (f.isArray() && f.getArrayNItems() == 1 && f.getArrayItem(0).isName()) return f.getArrayItem(0).getName();
    return "?";
}

// Gambar 8 bit abu-abu/RGB yang lebih besar dari [maksSisi] diperkecil dan ditulis
// ulang sebagai JPEG; diganti hanya bila hasilnya jelas lebih kecil.
void kecilkan(QPDFObjectHandle gambar, int maksSisi, const Tingkat& t) {
    QPDFObjectHandle d = gambar.getDict();
    QPDFObjectHandle topeng = d.getKey("/ImageMask");
    if (topeng.isBool() && topeng.getBoolValue()) return;
    if (!d.getKey("/Mask").isNull() || d.getKey("/Decode").isArray()) return;
    QPDFObjectHandle bpc = d.getKey("/BitsPerComponent");
    if (!bpc.isInteger() || bpc.getIntValue() != 8) return;
    QPDFObjectHandle wk = d.getKey("/Width");
    QPDFObjectHandle hk = d.getKey("/Height");
    if (!wk.isInteger() || !hk.isInteger()) return;
    const long long w = wk.getIntValue();
    const long long h = hk.getIntValue();
    if (w < 16 || h < 16 || w > 30000 || h > 30000) return;
    const int n = komponen(d.getKey("/ColorSpace"));
    if (n == 0) return;
    const std::string filter = filterTunggal(d.getKey("/Filter"));
    const bool dct = filter == "/DCTDecode";
    const bool flate = filter == "/FlateDecode" || filter.empty();
    if (!dct && !(flate && t.flateKeJpeg)) return;
    if (dct && !d.getKey("/DecodeParms").isNull()) return;  // mis. /ColorTransform khusus

    std::shared_ptr<Buffer> mentah = gambar.getRawStreamData();
    const size_t lama = mentah->getSize();
    const double skala = std::min(1.0, static_cast<double>(maksSisi) / static_cast<double>(std::max(w, h)));
    const int sasaranL = std::max(1, static_cast<int>(std::lround(static_cast<double>(w) * skala)));
    const int sasaranT = std::max(1, static_cast<int>(std::lround(static_cast<double>(h) * skala)));

    std::vector<unsigned char> piksel;
    int pl = 0, pt = 0;
    if (dct) {
        if (!dekode(mentah->getBuffer(), lama, n, sasaranL, sasaranT, piksel, pl, pt)) return;
    } else {
        const size_t perlu = static_cast<size_t>(w) * static_cast<size_t>(h) * static_cast<size_t>(n);
        if (perlu > 150u * 1024u * 1024u) return;
        std::shared_ptr<Buffer> data = gambar.getStreamData(qpdf_dl_generalized);
        if (data->getSize() < perlu) return;
        piksel.assign(data->getBuffer(), data->getBuffer() + perlu);
        pl = static_cast<int>(w);
        pt = static_cast<int>(h);
    }
    std::vector<unsigned char> kecil;
    const std::vector<unsigned char>* akhir = &piksel;
    const int tl = std::min(sasaranL, pl);
    const int tt = std::min(sasaranT, pt);
    if (tl < pl || tt < pt) {
        perkecil(piksel, pl, pt, n, tl, tt, kecil);
        akhir = &kecil;
        pl = tl;
        pt = tt;
    }
    std::string jpeg;
    if (!enkode(akhir->data(), pl, pt, n, t.mutu, jpeg)) return;
    if (jpeg.size() >= lama / 10 * 9) return;  // tak sampai hemat 10%: aslinya dipertahankan
    gambar.replaceStreamData(jpeg, QPDFObjectHandle::newName("/DCTDecode"), QPDFObjectHandle::newNull());
    d.replaceKey("/Width", QPDFObjectHandle::newInteger(pl));
    d.replaceKey("/Height", QPDFObjectHandle::newInteger(pt));
}

}  // namespace

extern "C" {

// 0 = tanpa enkripsi, 1 = terenkripsi (dan sandi cocok/tak perlu), negatif = galat (-4 = perlu sandi).
JNIEXPORT jint JNICALL
Java_com_larkpdf_engine_NativeMesin_periksaSandi(JNIEnv* env, jclass, jint fd, jbyteArray sandi) {
    try {
        std::string s = bita(env, sandi);
        QPDF pdf;
        const jint g = muat(pdf, fd, sandi != nullptr ? &s : nullptr);
        bersihkan(s);
        if (g != 0) return -g;
        return pdf.isEncrypted() ? 1 : 0;
    } catch (...) {
        return -GALAT_FORMAT;
    }
}

// PDF lebih kecil: aliran objek, kompres ulang Flate tingkat 9, dan (tingkat 1–2) gambar
// diperkecil + JPEG. Enkripsi dokumen asli dipertahankan. 0 = berhasil.
JNIEXPORT jint JNICALL
Java_com_larkpdf_engine_NativeMesin_kompres(JNIEnv* env, jclass, jint fdMasuk, jbyteArray sandi, jint fdKeluar, jint tingkat) {
    try {
        std::string s = bita(env, sandi);
        QPDF pdf;
        const jint g = muat(pdf, fdMasuk, sandi != nullptr ? &s : nullptr);
        bersihkan(s);
        if (g != 0) return -g;
        const Tingkat& t = TINGKAT[std::clamp(tingkat, 0, 2)];
        if (t.dpi > 0) {
            std::set<QPDFObjGen> selesai;
            for (QPDFPageObjectHelper& hal : QPDFPageDocumentHelper(pdf).getAllPages()) {
                double sisi = 842;
                QPDFObjectHandle kotak = hal.getMediaBox();
                if (kotak.isRectangle()) {
                    const QPDFObjectHandle::Rectangle r = kotak.getArrayAsRectangle();
                    sisi = std::max(std::abs(r.urx - r.llx), std::abs(r.ury - r.lly));
                }
                const int maks = std::max(256, static_cast<int>(sisi / 72.0 * t.dpi));
                hal.forEachImage(true, [&](QPDFObjectHandle& gambar, QPDFObjectHandle&, std::string const&) {
                    if (!selesai.insert(gambar.getObjGen()).second) return;
                    try {
                        kecilkan(gambar, maks, t);
                    } catch (std::exception& e) {
                        LOGW("kompres gambar dilewati: %s", e.what());
                    }
                });
            }
        }
        Pl_Flate::setCompressionLevel(9);
        return -tulis(pdf, fdKeluar, [](QPDFWriter& w) {
            w.setObjectStreamMode(qpdf_o_generate);
            w.setCompressStreams(true);
            w.setDecodeLevel(qpdf_dl_generalized);
            w.setRecompressFlate(true);
        });
    } catch (std::exception& e) {
        LOGW("kompres: %s", e.what());
        return -GALAT_SIMPAN;
    } catch (...) {
        return -GALAT_SIMPAN;
    }
}

// Kunci AES-256 (R6). [sandiBaru] = password membuka; kosong = siapa pun bisa membuka, tapi
// pembatasan tetap berlaku. [sandiPemilik] null = sama dengan [sandiBaru] (semua izin bagi yang
// tahu password). [izin] = bit /P (PDF 32000 tabel 22) yang diberikan; hanya cetak (4) dan
// salin (16) yang bisa dicabut — ubah, isi formulir, dan aksesibilitas selalu diizinkan.
// [sandiLama] untuk PDF yang sudah berpassword. 0 = berhasil.
JNIEXPORT jint JNICALL
Java_com_larkpdf_engine_NativeMesin_kunci(JNIEnv* env, jclass, jint fdMasuk, jbyteArray sandiLama, jint fdKeluar, jbyteArray sandiBaru,
                                          jbyteArray sandiPemilik, jint izin) {
    try {
        std::string lama = bita(env, sandiLama);
        std::string baru = bita(env, sandiBaru);
        std::string pemilik = sandiPemilik != nullptr ? bita(env, sandiPemilik) : baru;
        QPDF pdf;
        const jint g = muat(pdf, fdMasuk, sandiLama != nullptr ? &lama : nullptr);
        bersihkan(lama);
        // Pemilik wajib ada (tanpa itu pembatasan tak berarti), dan pembatasan hanya berlaku bila
        // password pemilik berbeda dari password membuka.
        const bool terbatas = (izin & IZIN_CETAK) == 0 || (izin & IZIN_SALIN) == 0;
        if (g != 0 || pemilik.empty() || (baru.empty() && !terbatas) || (terbatas && pemilik == baru)) {
            bersihkan(baru);
            bersihkan(pemilik);
            return g != 0 ? -g : -GALAT_SANDI;
        }
        const jint hasil = tulis(pdf, fdKeluar, [&](QPDFWriter& w) {
            w.setR6EncryptionParameters(baru.c_str(), pemilik.c_str(), true, (izin & IZIN_SALIN) != 0, true, true, true, true,
                                        (izin & IZIN_CETAK) != 0 ? qpdf_r3p_full : qpdf_r3p_none, true);
        });
        bersihkan(baru);
        bersihkan(pemilik);
        return -hasil;
    } catch (...) {
        return -GALAT_SIMPAN;
    }
}

// Rapikan hasil redaksi (lihat lark_rapikan.h) lalu tulis ulang penuh: hanya objek yang
// masih dirujuk yang ikut. 0 = berhasil.
JNIEXPORT jint JNICALL
Java_com_larkpdf_engine_NativeMesin_rapikanRedaksi(JNIEnv*, jclass, jint fdMasuk, jint fdKeluar) {
    try {
        QPDF pdf;
        const jint g = muat(pdf, fdMasuk, nullptr);
        if (g != 0) return -g;
        lark::rapikanRedaksi(pdf);
        return -tulis(pdf, fdKeluar, [](QPDFWriter& w) {
            w.setObjectStreamMode(qpdf_o_generate);
            w.setCompressStreams(true);
            w.setPreserveEncryption(false);
        });
    } catch (std::exception& e) {
        LOGW("rapikan redaksi: %s", e.what());
        return -GALAT_SIMPAN;
    } catch (...) {
        return -GALAT_SIMPAN;
    }
}

// Siapkan tanda tangan digital (lihat lark_tandatangan.h): fdKeluar = salinan utuh fdMasuk +
// pembaruan inkremental berisi tempat CMS kosong. [galat, awalIsi, akhirIsi]; galat 0 = berhasil.
JNIEXPORT jlongArray JNICALL
Java_com_larkpdf_engine_NativeMesin_siapkanTtd(JNIEnv* env, jclass, jint fdMasuk, jint fdKeluar, jint halaman, jfloatArray kotak,
                                               jbyteArray nama, jbyteArray waktu, jbyteArray tampilan, jfloat lebar, jfloat tinggi,
                                               jint ruang) {
    auto jawab = [env](jlong galat, jlong awal, jlong akhir) {
        jlongArray r = env->NewLongArray(3);
        const jlong isi[3] = {galat, awal, akhir};
        if (r != nullptr) env->SetLongArrayRegion(r, 0, 3, isi);
        return r;
    };
    try {
        if (kotak == nullptr || env->GetArrayLength(kotak) != 4 || ruang < 1024 || ruang > 1 << 20) return jawab(-GALAT_FORMAT, 0, 0);
        struct stat st {};
        if (fstat(fdMasuk, &st) != 0 || !S_ISREG(st.st_mode) || st.st_size <= 0) return jawab(-GALAT_TAK_BISA_DICARI, 0, 0);
        const long long panjang = st.st_size;
        QPDF pdf;
        const jint g = muat(pdf, fdMasuk, nullptr);
        if (g != 0) return jawab(-g, 0, 0);
        float k[4];
        env->GetFloatArrayRegion(kotak, 0, 4, k);
        lark::PermintaanTtd p;
        p.halaman = halaman;
        p.fx0 = k[0];
        p.fy0 = k[1];
        p.fx1 = k[2];
        p.fy1 = k[3];
        p.nama = bita(env, nama);
        p.waktu = bita(env, waktu);
        p.tampilan = bita(env, tampilan);
        p.lebar = lebar;
        p.tinggi = tinggi;
        p.ruangIsi = ruang;
        auto baca = [fdMasuk](long long posisi, size_t n) {
            std::string s(n, '\0');
            const ssize_t r = posisi < 0 ? -1 : pread(fdMasuk, s.data(), n, static_cast<off_t>(posisi));
            s.resize(r > 0 ? static_cast<size_t>(r) : 0);
            return s;
        };
        const lark::SiapTtd s = lark::siapkanTtd(pdf, baca, panjang, p);
        if (s.galat != 0) {
            const jint kode = s.galat == lark::GALAT_TTD_TERKUNCI ? GALAT_SANDI : s.galat == lark::GALAT_TTD_HALAMAN ? GALAT_HALAMAN : GALAT_FORMAT;
            return jawab(-kode, 0, 0);
        }
        // Berkas asli disalin apa adanya, lalu pembaruan ditambahkan di ujung.
        std::vector<char> buf(1 << 16);
        long long posisi = 0;
        while (posisi < panjang) {
            const size_t n = static_cast<size_t>(std::min<long long>(static_cast<long long>(buf.size()), panjang - posisi));
            const ssize_t r = pread(fdMasuk, buf.data(), n, static_cast<off_t>(posisi));
            if (r <= 0 || !tulisSemua(fdKeluar, buf.data(), static_cast<size_t>(r))) return jawab(-GALAT_SIMPAN, 0, 0);
            posisi += r;
        }
        if (!tulisSemua(fdKeluar, s.tambahan.data(), s.tambahan.size())) return jawab(-GALAT_SIMPAN, 0, 0);
        return jawab(0, s.awalIsi, s.akhirIsi);
    } catch (std::exception& e) {
        LOGW("siapkan ttd: %s", e.what());
        return jawab(-GALAT_FORMAT, 0, 0);
    } catch (...) {
        return jawab(-GALAT_FORMAT, 0, 0);
    }
}

// Hapus password dan pembatasan: salinan tanpa enkripsi. 0 = berhasil.
JNIEXPORT jint JNICALL
Java_com_larkpdf_engine_NativeMesin_hapusSandi(JNIEnv* env, jclass, jint fdMasuk, jbyteArray sandi, jint fdKeluar) {
    try {
        std::string s = bita(env, sandi);
        QPDF pdf;
        const jint g = muat(pdf, fdMasuk, sandi != nullptr ? &s : nullptr);
        bersihkan(s);
        if (g != 0) return -g;
        return -tulis(pdf, fdKeluar, [](QPDFWriter& w) { w.setPreserveEncryption(false); });
    } catch (...) {
        return -GALAT_SIMPAN;
    }
}

}  // extern "C"
