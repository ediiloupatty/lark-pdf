#!/usr/bin/env bash
# Uji tanda tangan digital di komputer, ujung ke ujung:
#   1. mesin (lark_tandatangan.cpp + qpdf Windows) menyiapkan pembaruan inkremental,
#   2. app (Pengisi/Cms Kotlin, lewat uji JVM) mengisi CMS dengan kunci uji,
#   3. pyHanko (pip install pyhanko) memvalidasi secara independen.
# Pakai: engine/uji-komputer/ttd.sh masuk.pdf halaman fx0 fy0 fx1 fy1 [ec|rsa] [--longgar]
# Jalankan jalankan.sh sekali dulu (mengunduh PDFium/qpdf ke alat/). Hasil: <masuk>_siap_ttd.pdf
set -euo pipefail
DIR=$(cd "$(dirname "$0")" && pwd)
AKAR=$(cd "$DIR/../.." && pwd)
ALAT="$DIR/alat"
Q="$ALAT/qpdf/qpdf-12.4.2-mingw64"
MASUK=$1; HAL=$2; X0=$3; Y0=$4; X1=$5; Y1=$6; KUNCI=${7:-ec}; LONGGAR=${8:-}
export PATH="/c/msys64/mingw64/bin:$PATH"
export JAVA_HOME="${JAVA_HOME:-C:\Program Files\Android\Android Studio\jbr}"
g++ -std=c++17 -O1 -Wall -I "$Q/include" -I "$DIR/../src/main/cpp" "$DIR/uji_ttd.cpp" "$DIR/../src/main/cpp/lark_tandatangan.cpp" \
    -L "$Q/lib" -lqpdf -o "$ALAT/uji_ttd.exe"
SIAP="${MASUK%.pdf}_siap.pdf"
POS=$("$ALAT/uji_ttd.exe" "$MASUK" "$SIAP" "$HAL" "$X0" "$Y0" "$X1" "$Y1")
export LARK_UJI_TTD="$(cygpath -w "$SIAP");${POS% *};${POS#* };$KUNCI"
(cd "$AKAR" && ./gradlew.bat :app:testDebugUnitTest --tests "com.larkpdf.app.data.ttd.TandaTanganTest.tandatanganiPdfDariMesin" --rerun -q)
python "$DIR/periksa_ttd.py" $LONGGAR "${SIAP%.pdf}_ttd.pdf" "$AKAR/app/src/test/resources/ttd/ec.crt" "$AKAR/app/src/test/resources/ttd/rsa.crt"
