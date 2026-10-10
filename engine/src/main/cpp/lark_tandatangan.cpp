// Lark Engine — siapkan tanda tangan digital (lihat lark_tandatangan.h).
#include "lark_tandatangan.h"

#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <map>
#include <set>
#include <utility>
#include <vector>

#include <qpdf/QPDFObjectHandle.hh>
#include <qpdf/QPDFPageDocumentHelper.hh>
#include <qpdf/QPDFPageObjectHelper.hh>

namespace lark {
namespace {

std::string angka(double v) {
    if (std::fabs(v) < 0.00005) return "0";
    char buf[48];
    std::snprintf(buf, sizeof(buf), "%.4f", v);
    std::string s = buf;
    while (!s.empty() && s.back() == '0') s.pop_back();
    if (!s.empty() && s.back() == '.') s.pop_back();
    return s;
}

std::string ref(int num, int gen = 0) {
    return std::to_string(num) + " " + std::to_string(gen) + " R";
}

std::string ref(const QPDFObjectHandle& o) {
    return ref(o.getObjectID(), o.getGeneration());
}

// Kamus sebagai teks PDF; kunci di [ganti] ditimpa/ditambahkan. Rujukan tetap "n g R".
std::string teksKamus(QPDFObjectHandle d, const std::vector<std::pair<std::string, std::string>>& ganti) {
    std::set<std::string> diganti;
    for (const auto& g : ganti) diganti.insert(g.first);
    std::string s = "<<";
    for (const std::string& k : d.getKeys()) {
        if (diganti.count(k)) continue;
        s += " " + QPDFObjectHandle::newName(k).unparse() + " " + d.getKey(k).unparse();
    }
    for (const auto& g : ganti) s += " " + g.first + " " + g.second;
    return s + " >>";
}

// Larik sebagai teks PDF dengan satu rujukan baru di ujung.
std::string teksLarik(QPDFObjectHandle a, const std::string& tambah) {
    std::string s = "[";
    if (a.isArray()) {
        for (const QPDFObjectHandle& x : a.getArrayAsVector()) s += " " + x.unparse();
    }
    return s + " " + tambah + " ]";
}

int hitungKolomTtd(QPDFObjectHandle kolom, int dalam) {
    if (!kolom.isDictionary() || dalam > 32) return 0;
    int n = kolom.getKey("/FT").isNameAndEquals("/Sig") ? 1 : 0;
    QPDFObjectHandle anak = kolom.getKey("/Kids");
    if (anak.isArray()) {
        for (const QPDFObjectHandle& k : anak.getArrayAsVector()) n += hitungKolomTtd(k, dalam + 1);
    }
    return n;
}

// startxref terakhir di ekor berkas; -1 bila tak ada.
long long cariStartxref(const std::string& ekor) {
    const size_t i = ekor.rfind("startxref");
    if (i == std::string::npos) return -1;
    size_t j = i + 9;
    while (j < ekor.size() && (ekor[j] == ' ' || ekor[j] == '\r' || ekor[j] == '\n' || ekor[j] == '\t')) ++j;
    long long v = 0;
    bool ada = false;
    while (j < ekor.size() && ekor[j] >= '0' && ekor[j] <= '9') {
        v = v * 10 + (ekor[j] - '0');
        ada = true;
        ++j;
    }
    return ada ? v : -1;
}

struct Objek {
    int num;
    int gen;
    long long posisi;
};

}  // namespace

SiapTtd siapkanTtd(QPDF& pdf, const std::function<std::string(long long, size_t)>& baca, long long panjang, const PermintaanTtd& p) {
    SiapTtd hasil;
    if (pdf.isEncrypted()) {
        hasil.galat = GALAT_TTD_TERKUNCI;
        return hasil;
    }
    std::vector<QPDFPageObjectHelper> halaman = QPDFPageDocumentHelper(pdf).getAllPages();
    if (p.halaman < 0 || p.halaman >= static_cast<int>(halaman.size())) {
        hasil.galat = GALAT_TTD_HALAMAN;
        return hasil;
    }
    const size_t ukuranEkor = static_cast<size_t>(std::min<long long>(panjang, 2048));
    const long long xrefLama = cariStartxref(baca(panjang - static_cast<long long>(ukuranEkor), ukuranEkor));
    QPDFObjectHandle trailer = pdf.getTrailer();
    QPDFObjectHandle akar = trailer.getKey("/Root");
    if (xrefLama < 0 || !akar.isIndirect() || !trailer.getKey("/Size").isInteger()) {
        hasil.galat = GALAT_TTD_STRUKTUR;
        return hasil;
    }
    // Pembaruan memakai jenis xref yang sama dengan berkas asli (tabel atau aliran).
    const bool xrefAliran = baca(xrefLama, 4) != "xref";
    const int ukuranLama = static_cast<int>(trailer.getKey("/Size").getIntValue());

    QPDFPageObjectHelper hal = halaman[static_cast<size_t>(p.halaman)];
    QPDFObjectHandle objHal = hal.getObjectHandle();
    if (!objHal.isIndirect()) {
        hasil.galat = GALAT_TTD_STRUKTUR;
        return hasil;
    }

    // Kotak layar → ruang halaman (CropBox, /Rotate).
    QPDFObjectHandle kotak = hal.getCropBox(false, false);
    if (!kotak.isRectangle()) kotak = hal.getMediaBox(false);
    const QPDFObjectHandle::Rectangle r = kotak.getArrayAsRectangle();
    const double llx = std::min(r.llx, r.urx), lly = std::min(r.lly, r.ury), urx = std::max(r.llx, r.urx), ury = std::max(r.lly, r.ury);
    const double w = urx - llx, h = ury - lly;
    QPDFObjectHandle putarObj = hal.getAttribute("/Rotate", false);
    int putar = putarObj.isInteger() ? static_cast<int>(putarObj.getIntValue()) : 0;
    putar = ((putar % 360) + 360) % 360;
    // Ukuran halaman di layar (poin).
    const bool miring = putar == 90 || putar == 270;
    const double lebarLayar = miring ? h : w, tinggiLayar = miring ? w : h;
    auto kePdf = [&](double fx, double fy, double& x, double& y) {
        const double dx = fx * lebarLayar, dy = fy * tinggiLayar;
        switch (putar) {
            case 90: x = llx + dy; y = lly + dx; break;
            case 180: x = urx - dx; y = lly + dy; break;
            case 270: x = urx - dy; y = ury - dx; break;
            default: x = llx + dx; y = ury - dy; break;
        }
    };
    double ax = 0, ay = 0, bx = 0, by = 0;
    kePdf(p.fx0, p.fy0, ax, ay);
    kePdf(p.fx1, p.fy1, bx, by);
    const std::string rect = "[" + angka(std::min(ax, bx)) + " " + angka(std::min(ay, by)) + " " + angka(std::max(ax, bx)) + " " +
                             angka(std::max(ay, by)) + "]";
    // Tampilan tetap tegak di layar: BBox diputar sesuai /Rotate.
    const char* matriks = putar == 90 ? "[0 1 -1 0 0 0]" : putar == 180 ? "[-1 0 0 -1 0 0]" : putar == 270 ? "[0 -1 1 0 0 0]" : "[1 0 0 1 0 0]";

    const int nTtd = ukuranLama, nTampilan = ukuranLama + 1, nKolom = ukuranLama + 2;
    int berikut = ukuranLama + 3;

    QPDFObjectHandle acro = akar.getKey("/AcroForm");
    int jumlahTtd = 0;
    if (acro.isDictionary() && acro.getKey("/Fields").isArray()) {
        for (const QPDFObjectHandle& f : acro.getKey("/Fields").getArrayAsVector()) jumlahTtd += hitungKolomTtd(f, 0);
    }
    const std::string namaKolom = QPDFObjectHandle::newUnicodeString("Tanda tangan " + std::to_string(jumlahTtd + 1)).unparse();

    // --- Susun bagian tambahan ---
    std::string& t = hasil.tambahan;
    const std::string akhirAsli = baca(panjang - 1, 1);
    if (akhirAsli != "\n" && akhirAsli != "\r") t += "\n";
    std::vector<Objek> objek;
    auto mulaiObjek = [&](int num, int gen) {
        objek.push_back({num, gen, panjang + static_cast<long long>(t.size())});
        t += std::to_string(num) + " " + std::to_string(gen) + " obj\n";
    };

    // 1. Kamus tanda tangan: /ByteRange diisi setelah posisi /Contents diketahui.
    mulaiObjek(nTtd, 0);
    t += "<< /Type /Sig /Filter /Adobe.PPKLite /SubFilter /ETSI.CAdES.detached /ByteRange [";
    const size_t posByteRange = t.size();
    t += "0000000000 0000000000 0000000000 0000000000] /Contents ";
    hasil.awalIsi = panjang + static_cast<long long>(t.size());
    t += "<" + std::string(static_cast<size_t>(p.ruangIsi) * 2, '0') + ">";
    hasil.akhirIsi = panjang + static_cast<long long>(t.size());
    t += " /M " + QPDFObjectHandle::newString(p.waktu).unparse();
    if (!p.nama.empty()) t += " /Name " + QPDFObjectHandle::newUnicodeString(p.nama).unparse();
    t += " >>\nendobj\n";

    // 2. Tampilan (form XObject, Helvetica WinAnsi).
    mulaiObjek(nTampilan, 0);
    t += "<< /Type /XObject /Subtype /Form /BBox [0 0 " + angka(p.lebar) + " " + angka(p.tinggi) + "] /Matrix " + matriks +
         " /Resources << /Font << /F1 << /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>"
         " /F2 << /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >> >>"
         " /ExtGState << /GS1 << /Type /ExtGState /ca 0.85 >> >> >>"
         " /Length " + std::to_string(p.tampilan.size()) + " >>\nstream\n" + p.tampilan + "\nendstream\nendobj\n";

    // 3. Kolom + widget tanda tangan (satu kamus).
    mulaiObjek(nKolom, 0);
    t += "<< /Type /Annot /Subtype /Widget /FT /Sig /T " + namaKolom + " /V " + ref(nTtd) + " /F 4 /Rect " + rect + " /P " + ref(objHal) +
         " /AP << /N " + ref(nTampilan) + " >> >>\nendobj\n";

    // 4. Halaman: kolom baru ditambahkan ke /Annots (larik tak langsung = perbarui lariknya saja).
    QPDFObjectHandle annots = objHal.getKey("/Annots");
    if (annots.isArray() && annots.isIndirect()) {
        mulaiObjek(annots.getObjectID(), annots.getGeneration());
        t += teksLarik(annots, ref(nKolom)) + "\nendobj\n";
    } else {
        mulaiObjek(objHal.getObjectID(), objHal.getGeneration());
        t += teksKamus(objHal, {{"/Annots", teksLarik(annots, ref(nKolom))}}) + "\nendobj\n";
    }

    // 5. AcroForm: /Fields + /SigFlags 3 (ada tanda tangan, hanya boleh ditambah).
    if (!acro.isDictionary()) {
        mulaiObjek(akar.getObjectID(), akar.getGeneration());
        t += teksKamus(akar, {{"/AcroForm", "<< /Fields [ " + ref(nKolom) + " ] /SigFlags 3 >>"}}) + "\nendobj\n";
    } else {
        QPDFObjectHandle fields = acro.getKey("/Fields");
        std::vector<std::pair<std::string, std::string>> ganti = {{"/SigFlags", "3"}};
        if (fields.isArray() && fields.isIndirect()) {
            mulaiObjek(fields.getObjectID(), fields.getGeneration());
            t += teksLarik(fields, ref(nKolom)) + "\nendobj\n";
        } else {
            ganti.emplace_back("/Fields", teksLarik(fields, ref(nKolom)));
        }
        if (acro.isIndirect()) {
            mulaiObjek(acro.getObjectID(), acro.getGeneration());
            t += teksKamus(acro, ganti) + "\nendobj\n";
        } else {
            mulaiObjek(akar.getObjectID(), akar.getGeneration());
            t += teksKamus(akar, {{"/AcroForm", teksKamus(acro, ganti)}}) + "\nendobj\n";
        }
    }

    // 6. xref + trailer.
    std::string ekorTrailer = " /Root " + ref(akar) + " /Prev " + std::to_string(xrefLama);
    if (trailer.getKey("/Info").isIndirect()) ekorTrailer += " /Info " + ref(trailer.getKey("/Info"));
    if (trailer.getKey("/ID").isArray()) ekorTrailer += " /ID " + trailer.getKey("/ID").unparse();
    if (xrefAliran) {
        const int nXref = berikut++;
        const long long posXref = panjang + static_cast<long long>(t.size());
        objek.push_back({nXref, 0, posXref});
        std::sort(objek.begin(), objek.end(), [](const Objek& a, const Objek& b) { return a.num < b.num; });
        std::string data, indeks;
        for (const Objek& o : objek) {
            indeks += " " + std::to_string(o.num) + " 1";
            data += static_cast<char>(1);
            for (int s = 24; s >= 0; s -= 8) data += static_cast<char>((o.posisi >> s) & 0xFF);
            data += static_cast<char>((o.gen >> 8) & 0xFF);
            data += static_cast<char>(o.gen & 0xFF);
        }
        t += std::to_string(nXref) + " 0 obj\n<< /Type /XRef /Size " + std::to_string(std::max(ukuranLama, berikut)) + " /W [1 4 2] /Index [" +
             indeks + " ]" + ekorTrailer + " /Length " + std::to_string(data.size()) + " >>\nstream\n" + data + "\nendstream\nendobj\n";
        t += "startxref\n" + std::to_string(posXref) + "\n%%EOF\n";
    } else {
        const long long posXref = panjang + static_cast<long long>(t.size());
        std::sort(objek.begin(), objek.end(), [](const Objek& a, const Objek& b) { return a.num < b.num; });
        t += "xref\n";
        for (size_t i = 0; i < objek.size();) {
            size_t j = i;
            while (j + 1 < objek.size() && objek[j + 1].num == objek[j].num + 1) ++j;
            t += std::to_string(objek[i].num) + " " + std::to_string(j - i + 1) + "\n";
            for (size_t k = i; k <= j; ++k) {
                char baris[24];
                std::snprintf(baris, sizeof(baris), "%010lld %05d n\r\n", objek[k].posisi, objek[k].gen);
                t += baris;
            }
            i = j + 1;
        }
        t += "trailer\n<< /Size " + std::to_string(std::max(ukuranLama, berikut)) + ekorTrailer + " >>\nstartxref\n" +
             std::to_string(posXref) + "\n%%EOF\n";
    }

    // 7. /ByteRange: semua bita kecuali isi /Contents.
    const long long total = panjang + static_cast<long long>(t.size());
    char br[48];
    std::snprintf(br, sizeof(br), "%010lld %010lld %010lld %010lld", 0LL, hasil.awalIsi, hasil.akhirIsi, total - hasil.akhirIsi);
    t.replace(posByteRange, 43, br);
    return hasil;
}

}  // namespace lark
