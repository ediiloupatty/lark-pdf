"""Kendali emulator untuk screenshot Play (HANYA emulator, bukan HP pengguna).

    py -I emu.py dump                 # daftar elemen layar: teks / desc / pusat
    py -I emu.py tap "Tools"          # ketuk elemen berteks/desc persis (atau awalan dengan ~Teks)
    py -I emu.py xy 540 1200          # ketuk koordinat
    py -I emu.py geser x1 y1 x2 y2 [ms]
    py -I emu.py jalur x1,y1 x2,y2 ...   # goresan berliku (pena/tanda tangan) lewat motionevent
    py -I emu.py ketik "teks"
    py -I emu.py tombol BACK|HOME|ENTER
    py -I emu.py foto nama            # screencap -> ../mentah/nama.png
"""
import os
import re
import subprocess
import sys
import time
from pathlib import Path

ADB = str(Path(os.environ["LOCALAPPDATA"]) / "Android/Sdk/platform-tools/adb.exe")
SERIAL = "emulator-5554"
MENTAH = Path(__file__).resolve().parents[1] / "mentah"


def adb(*a, keluaran=False):
    r = subprocess.run([ADB, "-s", SERIAL, *a], capture_output=True)
    if keluaran:
        return r.stdout
    return r.stdout.decode("utf-8", "replace")


def simpul():
    adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
    xml = adb("shell", "cat", "/sdcard/ui.xml")
    hasil = []
    for m in re.finditer(r"<node [^>]*?>", xml):
        n = m.group(0)
        teks = re.search(r' text="([^"]*)"', n).group(1)
        desc = re.search(r' content-desc="([^"]*)"', n).group(1)
        b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
        x1, y1, x2, y2 = map(int, b.groups())
        bisa = 'clickable="true"' in n
        if teks or desc:
            hasil.append((teks, desc, (x1 + x2) // 2, (y1 + y2) // 2, bisa))
    return hasil


def cari(label):
    awalan = label.startswith("~")
    label = label.lstrip("~")
    for teks, desc, x, y, _ in simpul():
        for v in (teks, desc):
            if v == label or (awalan and v.startswith(label)):
                return x, y
    raise SystemExit(f"tak ketemu: {label}")


def main():
    cmd, *a = sys.argv[1:]
    if cmd == "dump":
        for teks, desc, x, y, bisa in simpul():
            print(f"{x:5d},{y:5d} {'*' if bisa else ' '} {teks!r} {desc!r}")
    elif cmd == "tap":
        x, y = cari(a[0])
        adb("shell", "input", "tap", str(x), str(y))
        print("tap", a[0], x, y)
    elif cmd == "xy":
        adb("shell", "input", "tap", a[0], a[1])
    elif cmd == "geser":
        adb("shell", "input", "swipe", *a[:4], a[4] if len(a) > 4 else "400")
    elif cmd == "jalur":
        titik = [tuple(map(int, p.split(","))) for p in a]
        adb("shell", "input", "motionevent", "DOWN", str(titik[0][0]), str(titik[0][1]))
        for x, y in titik[1:]:
            adb("shell", "input", "motionevent", "MOVE", str(x), str(y))
        adb("shell", "input", "motionevent", "UP", str(titik[-1][0]), str(titik[-1][1]))
    elif cmd == "ketik":
        adb("shell", "input", "text", a[0].replace(" ", "%s"))
    elif cmd == "tombol":
        adb("shell", "input", "keyevent", "KEYCODE_" + a[0])
    elif cmd == "foto":
        MENTAH.mkdir(parents=True, exist_ok=True)
        time.sleep(0.6)
        png = adb("exec-out", "screencap", "-p", keluaran=True)
        (MENTAH / f"{a[0]}.png").write_bytes(png)
        print("foto", MENTAH / f"{a[0]}.png", len(png))
    else:
        raise SystemExit(__doc__)


if __name__ == "__main__":
    main()
