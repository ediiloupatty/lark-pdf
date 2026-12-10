"""Susun screenshot emulator jadi gambar Play Store 1080x1920 (9:16) berjudul bahasa Inggris.

    py -I branding/play-screenshots/sumber/susun.py

Masukan: ../mentah/<nama>.png (1080x2400 dari emu.py foto).
Keluaran: ../hasil/NN-<nama>.png (HP) + ../hasil/tablet-fitur.png (1920x1080, daftar semua fitur
dari tablet-fitur.html, tanpa screenshot), 24-bit tanpa alfa.
Latar bergantian merah ikon / biru Lark Audio; HP utuh di bawah judul.
"""
import subprocess
import tempfile
from pathlib import Path

from PIL import Image

AKAR = Path(__file__).resolve().parents[1]
MENTAH = AKAR / "mentah"
HASIL = AKAR / "hasil"
FONT = (AKAR.parents[1] / "app/src/main/res/font/plus_jakarta_sans.ttf").as_uri()
RENDER = AKAR.parent / "sumber" / "render.ps1"
EDGE = r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe"

SLIDE = [
    ("beranda", "All your PDFs,\nready to read", "Continue right where you left off"),
    ("baca-sampul", "Fast, smooth\nPDF reading", "Zoom, search and jump to any page"),
    ("alat", "Every PDF tool\nyou need", "Merge, split, compress, redact, OCR"),
    ("anotasi-palet", "Highlight, draw\nand add notes", "Saved right into the file"),
    ("ttd-ketik", "Sign documents\nin seconds", "Draw, type or use a photo"),
    ("berkas", "Every file,\nneatly organized", "Sort, filter by folder, grid or list"),
    ("cari", "Search inside\nall your PDFs", "Find any word in every file"),
    ("formulir", "Fill in forms\non your phone", "Type, tick and save"),
]

LATAR = {
    "merah": "radial-gradient(130% 90% at 15% 0%, #FF7B61 0%, #EF3445 38%, #B8122F 78%, #7A0A24 100%)",
    "biru": "radial-gradient(130% 90% at 15% 0%, #3FE0DA 0%, #18A6DC 34%, #0A57C2 72%, #06306E 100%)",
}

# HP: lebar layar 640 px (1080x2400 diperkecil), bingkai 16 px.
LAYAR_W = 640
LAYAR_H = round(LAYAR_W * 2400 / 1080)
BINGKAI = 16


def html(gambar: Path, judul: str, sub: str, latar: str) -> str:
    judul_html = judul.replace("\n", "<br>")
    return f"""<!doctype html><html><head><meta charset="utf-8"><style>
@font-face {{ font-family: "Jakarta"; src: url("{FONT}"); font-weight: 200 800; }}
html, body {{ margin: 0; width: 1080px; height: 1920px; overflow: hidden; }}
body {{ background: {latar}; font-family: "Jakarta", "Segoe UI", sans-serif; position: relative; }}
.teks {{ position: absolute; left: 0; right: 0; top: 92px; text-align: center; color: #fff; }}
h1 {{ margin: 0; font-weight: 800; font-size: 76px; line-height: 1.04; letter-spacing: -0.02em; }}
p {{ margin: 22px 0 0; font-weight: 500; font-size: 34px; color: rgb(255 255 255 / 0.88); }}
.hp {{ position: absolute; left: {(1080 - LAYAR_W) // 2 - BINGKAI}px; top: {1920 - LAYAR_H - 2 * BINGKAI - 54}px;
       width: {LAYAR_W}px; height: {LAYAR_H}px; padding: {BINGKAI}px; border-radius: 74px; background: #0B0C0F;
       box-shadow: 0 40px 80px rgb(20 0 10 / 0.42), 0 10px 24px rgb(20 0 10 / 0.28), inset 0 0 0 2px rgb(255 255 255 / 0.10); }}
.hp img {{ display: block; width: {LAYAR_W}px; height: {LAYAR_H}px; border-radius: 58px; }}
</style></head><body>
<div class="teks"><h1>{judul_html}</h1><p>{sub}</p></div>
<div class="hp"><img src="{gambar.as_uri()}" alt=""></div>
</body></html>"""


def render(isi: str, nama: str, lebar: int, tinggi: int, keluar: Path, sementara: Path):
    png = sementara / f"{nama}.png"
    if lebar >= 1600:
        # Jendela selebar layar (1920) dipangkas Windows ke area kerja (tinggi - taskbar): baris bawah jadi hitam.
        # Jadi digambar di jendela setengah ukuran dengan skala piksel 2x; hasil tetap lebar x tinggi dan tajam.
        h = sementara / f"{nama}.html"
        h.write_text(isi.replace("</style>", "html { zoom: 0.5; }</style>", 1), encoding="utf-8")
        subprocess.run([EDGE, "--headless=new", "--disable-gpu", "--hide-scrollbars", "--no-first-run",
                        "--allow-file-access-from-files", "--default-background-color=00000000",
                        f"--user-data-dir={sementara / 'profil-edge'}", "--force-device-scale-factor=2",
                        f"--window-size={lebar // 2},{tinggi // 2}", f"--screenshot={png}", h.as_uri()],
                       check=True, capture_output=True, timeout=120)
    else:
        h = sementara / f"{nama}.html"
        h.write_text(isi, encoding="utf-8")
        subprocess.run(["powershell", "-ExecutionPolicy", "Bypass", "-File", str(RENDER), str(h), str(png), str(lebar), str(tinggi)],
                       check=True, capture_output=True)
    gambar = Image.open(png).convert("RGB")
    assert gambar.size == (lebar, tinggi), gambar.size
    gambar.save(keluar, optimize=True)
    print(keluar.name, keluar.stat().st_size // 1024, "KB")


def main():
    HASIL.mkdir(parents=True, exist_ok=True)
    sementara = Path(tempfile.mkdtemp(prefix="susun-"))
    for i, (nama, judul, sub) in enumerate(SLIDE, start=1):
        latar = LATAR["merah" if i % 2 else "biru"]
        render(html(MENTAH / f"{nama}.png", judul, sub, latar), nama, 1080, 1920, HASIL / f"{i:02d}-{nama}.png", sementara)
    # Tablet 7 & 10 inci: satu gambar daftar fitur (font & ikon dirujuk relatif dari folder sumber).
    fitur = (Path(__file__).parent / "tablet-fitur.html").read_text(encoding="utf-8")
    fitur = fitur.replace("{FONT}", FONT).replace("{IKON}", (AKAR.parent / "final" / "play-store-512.png").as_uri())
    render(fitur, "tablet-fitur", 1920, 1080, HASIL / "tablet-fitur.png", sementara)


if __name__ == "__main__":
    main()
