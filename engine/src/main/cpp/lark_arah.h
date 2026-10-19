// Lark Engine — arah baca dokumen dari /ViewerPreferences /Direction (PDF 32000 tabel 147).
// Hanya PDFium (tanpa JNI), jadi bisa diuji di komputer.
#pragma once

#include <cstring>

#include "fpdfview.h"

// true = kanan ke kiri (/R2L: Arab, Ibrani, manga). /L2R, tak ada, atau bukan nama = false.
inline bool kananKeKiri(FPDF_DOCUMENT doc) {
    char buf[8] = {};
    // Panjang termasuk NUL; nama lebih panjang dari buf tak disalin (buf tetap kosong).
    const unsigned long n = FPDF_VIEWERREF_GetName(doc, "Direction", buf, sizeof(buf));
    return n == sizeof("R2L") && std::strcmp(buf, "R2L") == 0;
}
