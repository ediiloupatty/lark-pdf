#!/usr/bin/env bash
# Uji edit gambar di komputer (Windows + MSYS2 mingw64 g++) dengan PDFium versi yang sama dengan app.
# Pakai: engine/uji-komputer/gambar.sh buat keluar.pdf foto.jpg
#        engine/uji-komputer/gambar.sh periksa masuk.pdf foto.jpg awalan-keluaran
set -euo pipefail
DIR=$(cd "$(dirname "$0")" && pwd)
ALAT="$DIR/alat"
SRC="$DIR/../src/main/cpp"
[ -f "$ALAT/pdfium/bin/pdfium.dll" ] || { echo "jalankan jalankan.sh dulu (unduh PDFium)"; exit 1; }
if [ ! -f "$ALAT/uji_gambar.exe" ] || [ "$SRC/lark_sunting.cpp" -nt "$ALAT/uji_gambar.exe" ] || [ "$DIR/uji_gambar.cpp" -nt "$ALAT/uji_gambar.exe" ]; then
    PATH="/c/msys64/mingw64/bin:$PATH" g++ -std=c++17 -O1 -Wall -Wextra -I "$ALAT/pdfium/include" -I "$SRC" \
        "$DIR/uji_gambar.cpp" "$SRC/lark_sunting.cpp" "$ALAT/pdfium/bin/pdfium.dll" -o "$ALAT/uji_gambar.exe"
fi
PATH="/c/msys64/mingw64/bin:$ALAT/pdfium/bin:$PATH" "$ALAT/uji_gambar.exe" "$@"
