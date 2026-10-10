#!/usr/bin/env bash
# Uji redaksi di komputer (Windows + MSYS2 mingw64 g++) dengan PDFium dan qpdf versi yang
# sama dengan app. Memeriksa: huruf di area hilang, teks di luar area utuh, hasil lolos qpdf.
# Pakai: engine/uji-komputer/jalankan.sh masuk.pdf awalan-keluaran [rata] hal fx0 fy0 fx1 fy1 ...
# (pecahan dari kiri-atas halaman, seperti di app). Gambar sebelum/sesudah: <awalan>_h<n>_a/b.ppm
set -euo pipefail
DIR=$(cd "$(dirname "$0")" && pwd)
ALAT="$DIR/alat"
SRC="$DIR/../src/main/cpp"
mkdir -p "$ALAT"
unduh() {
    [ -f "$3" ] || curl -sL -o "$3" "$1"
    echo "$2  $3" | sha256sum -c --quiet -
}
unduh "https://github.com/bblanchon/pdfium-binaries/releases/download/chromium%2F8086/pdfium-win-x64.tgz" \
    1fd8af952832dbb0eb16d9249f68fe09e5f5ebf7c3dd9f6066ea2720cc28487d "$ALAT/pdfium-win-x64.tgz"
unduh "https://github.com/qpdf/qpdf/releases/download/v12.4.2/qpdf-12.4.2-mingw64.zip" \
    773d2fa0c7d161e2271430734338e560a07b25d0edf11ceee8e53de435012766 "$ALAT/qpdf-mingw64.zip"
[ -d "$ALAT/pdfium" ] || { mkdir -p "$ALAT/pdfium" && tar -xzf "$ALAT/pdfium-win-x64.tgz" -C "$ALAT/pdfium"; }
[ -d "$ALAT/qpdf" ] || unzip -q "$ALAT/qpdf-mingw64.zip" -d "$ALAT/qpdf"
Q="$ALAT/qpdf/qpdf-12.4.2-mingw64"
g++ -std=c++17 -O1 -Wall -I "$ALAT/pdfium/include" -I "$Q/include" -I "$SRC" \
    "$DIR/uji_redaksi.cpp" "$SRC/lark_redaksi.cpp" "$SRC/lark_rapikan.cpp" \
    "$ALAT/pdfium/bin/pdfium.dll" -L "$Q/lib" -lqpdf -o "$ALAT/uji.exe"
cp -u "$ALAT/pdfium/bin/pdfium.dll" "$Q/bin/qpdf30.dll" "$ALAT/"
PATH="/c/msys64/mingw64/bin:$PATH" "$ALAT/uji.exe" "$@"
