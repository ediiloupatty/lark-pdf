# Aset situs yang diambil dari app: screenshot layar app (WebP 480 px).
# Huruf situs = huruf keluarga Lark (Plus Jakarta Sans variabel + JetBrains Mono, OFL),
# disalin apa adanya dari situs Lark Audio (D:/lark/audio/site/public/fonts) ke
# public/fonts/ beserta lisensinya; huruf() lama (WOFF dari TTF app) tidak dipakai lagi.
#
#   py -I web\src\siapkan_aset.py
#
# Hasil di public/ ikut di-commit; jalankan ulang hanya bila sumbernya berubah.
# WOFF (zlib), bukan WOFF2: modul brotli tak terpasang dan selisihnya ~10 KB.

from pathlib import Path
import shutil

from fontTools import subset
from PIL import Image

WEB = Path(__file__).resolve().parent.parent
REPO = WEB.parent
PUBLIC = WEB / "public"

# Latin dasar + Latin-1 + tanda baca umum: cukup untuk teks ID dan EN.
UNICODE = "U+0000-00FF,U+0131,U+0152-0153,U+02C6,U+02DA,U+02DC,U+2000-206F,U+20AC,U+2122,U+2190-2193,U+2212"

# Urutan = urutan tampil di beranda (lihat "layar" di i18n/strings.json).
LAYAR = ["beranda", "baca-sampul", "anotasi-palet", "ttd-ketik", "cari", "alat"]
LEBAR_LAYAR = 480


def huruf():
    sumber = REPO / "app/src/main/res/font/plus_jakarta_sans.ttf"
    tujuan = PUBLIC / "fonts/PlusJakartaSans-latin.woff"
    tujuan.parent.mkdir(parents=True, exist_ok=True)
    opsi = subset.Options()
    opsi.flavor = "woff"
    opsi.layout_features = ["*"]
    # Semua catatan nama ikut, termasuk hak cipta dan lisensi OFL di metadata huruf.
    opsi.name_IDs = ["*"]
    opsi.name_languages = ["*"]
    font = subset.load_font(str(sumber), opsi)
    pemotong = subset.Subsetter(opsi)
    pemotong.populate(unicodes=subset.parse_unicodes(UNICODE))
    pemotong.subset(font)
    subset.save_font(font, str(tujuan), opsi)
    shutil.copyfile(REPO / "app/src/main/assets/lisensi/PlusJakartaSans-OFL.txt", PUBLIC / "fonts/PlusJakartaSans-LICENSE.txt")
    print(f"{tujuan.name}: {tujuan.stat().st_size // 1024} KB")


def layar():
    folder = PUBLIC / "img/layar"
    folder.mkdir(parents=True, exist_ok=True)
    # Dua ukuran per layar: 480 px (nama.webp) dan 960 px (nama-2x.webp) untuk srcset.
    for lama in folder.glob("*.webp"):
        if lama.stem.removesuffix("-2x") not in LAYAR:
            lama.unlink()
    for nama in LAYAR:
        gambar = Image.open(REPO / f"branding/play-screenshots/mentah/{nama}.png").convert("RGB")
        for lebar, akhiran, mutu in ((LEBAR_LAYAR, "", 82), (LEBAR_LAYAR * 2, "-2x", 76)):
            tinggi = round(gambar.height * lebar / gambar.width)
            tujuan = folder / f"{nama}{akhiran}.webp"
            gambar.resize((lebar, tinggi), Image.LANCZOS).save(tujuan, "WEBP", quality=mutu, method=6)
            print(f"{tujuan.name}: {lebar}x{tinggi}, {tujuan.stat().st_size // 1024} KB")


if __name__ == "__main__":
    layar()
