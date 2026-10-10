// Lark Engine — rapikan hasil redaksi (lihat lark_rapikan.h).
#include "lark_rapikan.h"

#include <set>
#include <vector>

#include <qpdf/QPDFObjectHandle.hh>
#include <qpdf/QPDFPageDocumentHelper.hh>
#include <qpdf/QPDFPageObjectHelper.hh>

namespace lark {
namespace {

// True = isian dipertahankan. Isian terminal hanya bertahan bila widget-nya masih ada di halaman.
bool pertahankan(QPDFObjectHandle isian, const std::set<QPDFObjGen>& anotasi, int dalam) {
    if (!isian.isDictionary() || dalam > 32) return true;
    QPDFObjectHandle anak = isian.getKey("/Kids");
    if (anak.isArray()) {
        std::vector<QPDFObjectHandle> sisa;
        const std::vector<QPDFObjectHandle> semua = anak.getArrayAsVector();
        for (const QPDFObjectHandle& k : semua) {
            if (pertahankan(k, anotasi, dalam + 1)) sisa.push_back(k);
        }
        if (sisa.size() != semua.size()) isian.replaceKey("/Kids", QPDFObjectHandle::newArray(sisa));
        return !sisa.empty();
    }
    const bool widget = isian.getKey("/Subtype").isNameAndEquals("/Widget") || isian.hasKey("/Rect");
    if (!widget) return true;
    return isian.isIndirect() && anotasi.count(isian.getObjGen()) > 0;
}

}  // namespace

void rapikanRedaksi(QPDF& pdf) {
    std::set<QPDFObjGen> anotasi;
    for (QPDFPageObjectHelper& hal : QPDFPageDocumentHelper(pdf).getAllPages()) {
        QPDFObjectHandle h = hal.getObjectHandle();
        h.removeKey("/Thumb");
        h.removeKey("/PieceInfo");
        h.removeKey("/StructParents");
        QPDFObjectHandle annots = h.getKey("/Annots");
        if (!annots.isArray()) continue;
        for (QPDFObjectHandle& a : annots.getArrayAsVector()) {
            if (a.isIndirect()) anotasi.insert(a.getObjGen());
        }
    }
    QPDFObjectHandle akar = pdf.getRoot();
    akar.removeKey("/StructTreeRoot");
    akar.removeKey("/MarkInfo");
    akar.removeKey("/PieceInfo");
    QPDFObjectHandle form = akar.getKey("/AcroForm");
    if (form.isDictionary()) {
        QPDFObjectHandle isian = form.getKey("/Fields");
        if (isian.isArray()) {
            std::vector<QPDFObjectHandle> sisa;
            for (QPDFObjectHandle& f : isian.getArrayAsVector()) {
                if (pertahankan(f, anotasi, 0)) sisa.push_back(f);
            }
            form.replaceKey("/Fields", QPDFObjectHandle::newArray(sisa));
        }
    }
}

}  // namespace lark
