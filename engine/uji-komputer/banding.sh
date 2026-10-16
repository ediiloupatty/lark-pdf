#!/usr/bin/env bash
# Uji isi Bandingkan di komputer (Windows + MSYS2 mingw64 g++) dengan PDFium versi yang sama dengan app.
# Pakai: engine/uji-komputer/banding.sh masuk.pdf keluar.txt [batasHuruf]
set -euo pipefail
DIR=$(cd "$(dirname "$0")" && pwd)
ALAT="$DIR/alat"
SRC="$DIR/../src/main/cpp"
[ -f "$ALAT/pdfium/bin/pdfium.dll" ] || { echo "jalankan jalankan.sh dulu (unduh PDFium)"; exit 1; }
EXE="$ALAT/uji_banding.exe"
if [ ! -f "$EXE" ] || [ "$SRC/lark_banding.cpp" -nt "$EXE" ] || [ "$SRC/lark_word.cpp" -nt "$EXE" ] || [ "$DIR/uji_banding.cpp" -nt "$EXE" ]; then
    PATH="/c/msys64/mingw64/bin:$PATH" g++ -std=c++17 -O1 -Wall -Wextra -Werror -I "$ALAT/pdfium/include" -I "$SRC" \
        "$DIR/uji_banding.cpp" "$SRC/lark_banding.cpp" "$SRC/lark_word.cpp" "$ALAT/pdfium/bin/pdfium.dll" -o "$EXE"
fi
PATH="/c/msys64/mingw64/bin:$PATH" "$EXE" "$@"
