#!/usr/bin/env bash
# Uji arah baca (/ViewerPreferences /Direction) di komputer (Windows + MSYS2 mingw64 g++) dengan PDFium versi yang sama dengan app.
# Pakai: engine/uji-komputer/arah.sh             kasus buatan di memori
#        engine/uji-komputer/arah.sh a.pdf ...   cetak arah tiap berkas
set -euo pipefail
DIR=$(cd "$(dirname "$0")" && pwd)
ALAT="$DIR/alat"
SRC="$DIR/../src/main/cpp"
[ -f "$ALAT/pdfium/bin/pdfium.dll" ] || { echo "jalankan jalankan.sh dulu (unduh PDFium)"; exit 1; }
if [ ! -f "$ALAT/uji_arah.exe" ] || [ "$SRC/lark_arah.h" -nt "$ALAT/uji_arah.exe" ] || [ "$DIR/uji_arah.cpp" -nt "$ALAT/uji_arah.exe" ]; then
    PATH="/c/msys64/mingw64/bin:$PATH" g++ -std=c++17 -O1 -Wall -Wextra -I "$ALAT/pdfium/include" -I "$SRC" \
        "$DIR/uji_arah.cpp" "$ALAT/pdfium/bin/pdfium.dll" -o "$ALAT/uji_arah.exe"
fi
PATH="/c/msys64/mingw64/bin:$ALAT/pdfium/bin:$PATH" "$ALAT/uji_arah.exe" "$@"
