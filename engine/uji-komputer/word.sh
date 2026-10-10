#!/usr/bin/env bash
# Uji struktur PDF → Word di komputer (Windows + MSYS2 mingw64 g++) dengan PDFium versi yang sama dengan app.
# Pakai: engine/uji-komputer/word.sh masuk.pdf keluar.txt [awalanGambar]
set -euo pipefail
DIR=$(cd "$(dirname "$0")" && pwd)
ALAT="$DIR/alat"
SRC="$DIR/../src/main/cpp"
[ -f "$ALAT/pdfium/bin/pdfium.dll" ] || { echo "jalankan jalankan.sh dulu (unduh PDFium)"; exit 1; }
if [ ! -f "$ALAT/uji_word.exe" ] || [ "$SRC/lark_word.cpp" -nt "$ALAT/uji_word.exe" ] || [ "$DIR/uji_word.cpp" -nt "$ALAT/uji_word.exe" ]; then
    PATH="/c/msys64/mingw64/bin:$PATH" g++ -std=c++17 -O1 -Wall -Wextra -I "$ALAT/pdfium/include" -I "$SRC" \
        "$DIR/uji_word.cpp" "$SRC/lark_word.cpp" "$ALAT/pdfium/bin/pdfium.dll" -o "$ALAT/uji_word.exe"
fi
PATH="/c/msys64/mingw64/bin:$PATH" "$ALAT/uji_word.exe" "$@"
