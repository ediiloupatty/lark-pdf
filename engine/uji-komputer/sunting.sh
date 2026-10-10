#!/usr/bin/env bash
# Uji sunting teks di komputer (Windows + MSYS2 mingw64 g++) dengan PDFium versi yang sama dengan app.
# Pakai: engine/uji-komputer/sunting.sh masuk.pdf awalan-keluaran halaman fx fy "teks baru" [tambah|urung]
set -euo pipefail
DIR=$(cd "$(dirname "$0")" && pwd)
ALAT="$DIR/alat"
SRC="$DIR/../src/main/cpp"
[ -f "$ALAT/pdfium/bin/pdfium.dll" ] || { echo "jalankan jalankan.sh dulu (unduh PDFium)"; exit 1; }
if [ ! -f "$ALAT/uji_sunting.exe" ] || [ "$SRC/lark_sunting.cpp" -nt "$ALAT/uji_sunting.exe" ] || [ "$DIR/uji_sunting.cpp" -nt "$ALAT/uji_sunting.exe" ]; then
    PATH="/c/msys64/mingw64/bin:$PATH" g++ -std=c++17 -O1 -Wall -Wextra -I "$ALAT/pdfium/include" -I "$SRC" \
        "$DIR/uji_sunting.cpp" "$SRC/lark_sunting.cpp" "$ALAT/pdfium/bin/pdfium.dll" -o "$ALAT/uji_sunting.exe"
fi
PATH="/c/msys64/mingw64/bin:$PATH" "$ALAT/uji_sunting.exe" "$@"
