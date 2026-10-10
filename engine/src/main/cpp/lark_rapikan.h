// Lark Engine — rapikan hasil redaksi dengan qpdf (tanpa JNI, bisa diuji di komputer).
#pragma once

#include <qpdf/QPDF.hh>

namespace lark {

// Buang sisa yang masih bisa membawa isi lama setelah PDFium meredaksi halaman:
// isian formulir yang widget-nya sudah tak ada di halaman mana pun (nilainya
// tersimpan di AcroForm), gambar mini halaman (/Thumb), data aplikasi
// (/PieceInfo), dan pohon tag (/StructTreeRoot bisa memuat /Alt dan
// /ActualText). Tulis hasilnya dengan QPDFWriter: hanya objek yang masih
// dirujuk yang ikut, jadi aliran isi lama hilang dari berkas.
void rapikanRedaksi(QPDF& pdf);

}  // namespace lark
