#!/usr/bin/env bash
# Uji asap build rilis: pasang varian "cepat" (R8 penuh, sama dengan rilis) ke EMULATOR, buka app,
# dan gagal bila proses com.larkpdf.app crash. Menangkap bug yang tak muncul di build debug:
# registrar ML Kit dibuang R8 (Pindai crash, Okt) dan manifest split :terjemah menimpa base (13 Nov).
#
# Dua keadaan diuji, sama dengan HP pengguna Play:
#   1. base saja        = baru pasang dari Play, modul Terjemah belum diunduh
#   2. base + terjemah  = sesudah Terjemah pertama dipakai
#
# Tak pernah memakai HP sungguhan: tanpa SERIAL, skrip memakai emulator yang sedang jalan atau
# menyalakan AVD sendiri (tanpa jendela) lalu mematikannya lagi.
#
# Pakai:  ./uji-asap.sh                 bangun lalu uji
#         ./uji-asap.sh --tanpa-build   pakai APK yang sudah ada
#         AVD=NamaAvd SERIAL=emulator-5556 ./uji-asap.sh
set -euo pipefail
cd "$(dirname "$0")"

PAKET=com.larkpdf.app
AVD="${AVD:-LarkSedang36}"
TUNGGU_BUKA=8
APK_BASE=app/build/outputs/apk/cepat/app-cepat.apk
APK_TERJEMAH=terjemah/build/outputs/apk/cepat/terjemah-cepat.apk

# SDK dari local.properties (format Windows di-escape: C\:\\Users\\...).
sdk=$(sed -n 's/^sdk\.dir=//p' local.properties | sed 's/\\:/:/g; s/\\\\/\//g')
command -v cygpath >/dev/null && sdk=$(cygpath -u "$sdk")
ADB="$sdk/platform-tools/adb"
EMULATOR="$sdk/emulator/emulator"
[ -x "$ADB" ] || ADB="$ADB.exe"
[ -x "$EMULATOR" ] || EMULATOR="$EMULATOR.exe"

if [ -z "${JAVA_HOME:-}" ]; then
    for j in "/c/Program Files/Android/Android Studio/jbr" "/Applications/Android Studio.app/Contents/jbr/Contents/Home"; do
        [ -d "$j" ] && export JAVA_HOME="$j" && break
    done
fi

if [ "${1:-}" != "--tanpa-build" ]; then
    echo "== Membangun varian cepat (base + terjemah)"
    ./gradlew :app:assembleCepat :terjemah:assembleCepat --console=plain -q
fi
[ -f "$APK_BASE" ] && [ -f "$APK_TERJEMAH" ] || { echo "APK cepat tak ada; jalankan tanpa --tanpa-build"; exit 1; }

dinyalakan=""
if [ -z "${SERIAL:-}" ]; then
    SERIAL=$("$ADB" devices | awk '/^emulator-[0-9]+\tdevice$/ {print $1; exit}')
fi
if [ -z "$SERIAL" ]; then
    echo "== Menyalakan emulator $AVD (tanpa jendela)"
    "$EMULATOR" -avd "$AVD" -no-window -no-audio -no-boot-anim -no-snapshot-save >/dev/null 2>&1 &
    dinyalakan=1
    for _ in $(seq 1 90); do
        SERIAL=$("$ADB" devices | awk '/^emulator-[0-9]+\tdevice$/ {print $1; exit}')
        [ -n "$SERIAL" ] && break
        sleep 2
    done
    [ -n "$SERIAL" ] || { echo "Emulator tak muncul"; exit 1; }
fi
case "$SERIAL" in
    emulator-*) ;;
    *) echo "SERIAL=$SERIAL bukan emulator; uji asap tak dijalankan di HP sungguhan"; exit 1 ;;
esac
adb() { "$ADB" -s "$SERIAL" "$@"; }

matikan() { [ -n "$dinyalakan" ] && adb emu kill >/dev/null 2>&1 || true; }
trap matikan EXIT

echo "== Menunggu $SERIAL selesai boot"
adb wait-for-device
for _ in $(seq 1 120); do
    [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
    sleep 2
done

gagal=0
uji() {
    local nama="$1"; shift
    echo "== $nama"
    adb uninstall "$PAKET" >/dev/null 2>&1 || true
    if [ "$#" -gt 1 ]; then adb install-multiple "$@" >/dev/null; else adb install "$@" >/dev/null; fi
    adb logcat -c
    adb logcat -b crash -c
    adb shell am start -W -n "$PAKET/.MainActivity" >/dev/null
    sleep "$TUNGGU_BUKA"
    local crash
    crash=$(adb logcat -b crash -d | grep -A12 "Process: $PAKET" || true)
    if [ -n "$crash" ] || [ -z "$(adb shell pidof "$PAKET" | tr -d '\r')" ]; then
        echo "   GAGAL: app crash atau tertutup"
        [ -n "$crash" ] && echo "$crash" | sed 's/^/   /'
        gagal=1
    else
        echo "   lolos"
    fi
    adb shell am force-stop "$PAKET"
}

uji "Base saja (modul Terjemah belum diunduh)" "$APK_BASE"
uji "Base + modul Terjemah" "$APK_BASE" "$APK_TERJEMAH"

if [ "$gagal" = 1 ]; then
    echo "UJI ASAP GAGAL"
    exit 1
fi
echo "UJI ASAP LOLOS"
