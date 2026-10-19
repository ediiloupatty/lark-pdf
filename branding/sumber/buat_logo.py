"""Generator logo PDF Reader (Larkon Technologies).

    python -I branding/sumber/buat_logo.py

Menulis tiga konsep ke branding/konsep/<kode>/:
  ikon.svg   komposisi penuh 1024 (ikon Play, sumber semua PNG)
  depan.svg  lapisan depan adaptive icon, latar transparan
  latar.svg  lapisan latar adaptive icon
  mono.svg   siluet satu warna untuk ikon bertema Android 13+
Lalu branding/konsep/pratinjau.html untuk menilai ketiganya berdampingan.

Geometri bersama ada di bagian atas. Ubah di sini lalu jalankan ulang;
jangan sunting SVG hasil dengan tangan.
"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "konsep"

S = 1024
CX = CY = 512

# Halaman muat di zona aman ikon adaptif: lingkaran 66 dp = r 313 di kanvas
# 108 dp -> 1024. Sudut halaman jatuh di r <= 330 (masih di dalam 72 dp).
PW, PH = 392, 516
X0 = CX - PW / 2
Y0 = CY - PH / 2 - 6
X1, Y1 = X0 + PW, Y0 + PH
R = 34    # sudut halaman
F = 132   # lipatan sudut kanan atas
RF = 22   # pembulatan sudut dalam lipatan


def f(v: float) -> str:
    return f"{v:.1f}".rstrip("0").rstrip(".")


def page_d() -> str:
    return (
        f"M{f(X0 + R)} {f(Y0)}H{f(X1 - F)}L{f(X1)} {f(Y0 + F)}V{f(Y1 - R)}"
        f"A{R} {R} 0 0 1 {f(X1 - R)} {f(Y1)}H{f(X0 + R)}"
        f"A{R} {R} 0 0 1 {f(X0)} {f(Y1 - R)}V{f(Y0 + R)}"
        f"A{R} {R} 0 0 1 {f(X0 + R)} {f(Y0)}Z"
    )


def flap_d(dx: float = 0, dy: float = 0) -> str:
    """Sudut terlipat: cermin segitiga yang terpotong, di bawah-kiri garis lipat."""
    a = (X1 - F + dx, Y0 + dy)
    return (
        f"M{f(a[0])} {f(a[1])}V{f(Y0 + F - RF + dy)}"
        f"Q{f(X1 - F + dx)} {f(Y0 + F + dy)} {f(X1 - F + RF + dx)} {f(Y0 + F + dy)}"
        f"H{f(X1 + dx)}Z"
    )


def lines(rows) -> str:
    """Baris teks di halaman: (y relatif Y0, lebar, tebal)."""
    out = []
    for y, w, h in rows:
        out.append(
            f'<rect x="{f(X0 + 52)}" y="{f(Y0 + y)}" width="{w}" height="{h}" rx="{h / 2}"/>'
        )
    return "".join(out)


# Petir dalam satuan 0..100 x 0..140, diskalakan ke kanvas.
BOLT = [(52, 0), (88, 0), (60, 54), (90, 54), (30, 140), (44, 82), (14, 82)]


def bolt_d(scale: float, tx: float, ty: float) -> str:
    pts = [(tx + x * scale, ty + y * scale) for x, y in BOLT]
    return "M" + "L".join(f"{f(x)} {f(y)}" for x, y in pts) + "Z"


def pdf_d(x: float, top: float, h: float) -> str:
    """Huruf P-D-F sebagai garis bertutup bulat; lebar total 204 * h / 70."""
    u = h / 70
    p, d, fx = x, x + 76 * u, x + 160 * u
    return (
        f"M{f(p)} {f(top + h)}V{f(top)}H{f(p + 28 * u)}"
        f"A{f(19 * u)} {f(19 * u)} 0 0 1 {f(p + 28 * u)} {f(top + 38 * u)}H{f(p)}"
        f"M{f(d)} {f(top)}V{f(top + h)}H{f(d + 18 * u)}"
        f"A{f(35 * u)} {f(35 * u)} 0 0 0 {f(d + 18 * u)} {f(top)}Z"
        f"M{f(fx)} {f(top + h)}V{f(top)}H{f(fx + 44 * u)}"
        f"M{f(fx)} {f(top + 35 * u)}H{f(fx + 34 * u)}"
    )


def pdf_width(h: float) -> float:
    return 204 * h / 70


GRAIN = (
    '<filter id="grain" x="0" y="0" width="100%" height="100%">'
    '<feTurbulence type="fractalNoise" baseFrequency="0.85" numOctaves="2" seed="7"/>'
    '<feColorMatrix values="0 0 0 0 1  0 0 0 0 1  0 0 0 0 1  0 0 0 0.55 0"/>'
    "</filter>"
)


# Ikon Play menampilkan seluruh kanvas (sudut dibulatkan Play); launcher hanya
# menampilkan 72 dp tengah dari 108 dp, jadi lapisan adaptif diperkecil supaya
# halaman ~60% tinggi ubin di keduanya.
K_PLAY = 1.15
K_ADAPTIF = 0.80


def skala(isi: str, k: float) -> str:
    return f'<g transform="translate({CX} {CY}) scale({k}) translate({-CX} {-CY})">{isi}</g>'


def lembar_belakang(sudut: float, dx: float, dy: float, isi: str, bayangan: str) -> str:
    """Lembar kedua di belakang halaman utama: tumpukan dokumen = kesan volume."""
    return (
        f'<g transform="translate({dx} {dy}) rotate({sudut} {CX} {CY + 60})">'
        f'<path d="{page_d()}" fill="{isi}" filter="url(#{bayangan})"/></g>'
    )


def svg(body: str, defs: str) -> str:
    return (
        f'<svg xmlns="http://www.w3.org/2000/svg" width="{S}" height="{S}" '
        f'viewBox="0 0 {S} {S}"><defs>{defs}</defs>{body}</svg>\n'
    )


# ---------------------------------------------------------------- konsep A
def kilat():
    """Kilat: halaman putih + petir amber berkilau di latar merah PDF.

    Aksen biru Lark Audio (#4FEBDF -> #0A57C2) di lembar belakang dan baris teks
    (pilihan user 19 Okt 2026, varian D): satu keluarga dengan ikon Lark Audio.
    """
    bs = 2.7
    btx, bty = CX - 6 - 52 * bs, Y0 + 196
    bolt = bolt_d(bs, btx, bty)
    # Bevel: petir yang sama diperkecil di sekitar pusatnya, diisi kilau putih.
    bcx, bcy = btx + 52 * bs, bty + 70 * bs
    bevel = f'<path d="{bolt}" transform="translate({bcx} {bcy}) scale(0.8) translate({-bcx} {-bcy})" fill="url(#bevel)"/>'
    defs = (
        '<radialGradient id="bg" cx="0.26" cy="0.18" r="1.08">'
        '<stop offset="0" stop-color="#FF7B61"/><stop offset="0.36" stop-color="#EF3445"/>'
        '<stop offset="0.72" stop-color="#B8122F"/><stop offset="1" stop-color="#690720"/>'
        "</radialGradient>"
        '<radialGradient id="halo" cx="0.5" cy="0.47" r="0.44">'
        '<stop offset="0" stop-color="#FFE3D6" stop-opacity="0.42"/>'
        '<stop offset="1" stop-color="#FFE3D6" stop-opacity="0"/></radialGradient>'
        '<linearGradient id="paper" x1="0" y1="0" x2="1" y2="1">'
        '<stop offset="0" stop-color="#FFFFFF"/><stop offset="0.55" stop-color="#F4F6FA"/>'
        '<stop offset="1" stop-color="#D9E0EA"/></linearGradient>'
        '<linearGradient id="flap" x1="0" y1="1" x2="1" y2="0">'
        '<stop offset="0" stop-color="#BFC9D7"/><stop offset="0.6" stop-color="#E8EDF3"/>'
        '<stop offset="1" stop-color="#FFFFFF"/></linearGradient>'
        '<linearGradient id="bolt" x1="0.2" y1="0" x2="0.55" y2="1">'
        '<stop offset="0" stop-color="#FFF6B8"/><stop offset="0.28" stop-color="#FFD449"/>'
        '<stop offset="0.68" stop-color="#FF9C19"/><stop offset="1" stop-color="#FF6200"/>'
        "</linearGradient>"
        '<linearGradient id="paper2" x1="0" y1="0" x2="1" y2="1">'
        '<stop offset="0" stop-color="#4FEBDF"/><stop offset="0.5" stop-color="#18A6DC"/>'
        '<stop offset="1" stop-color="#0A57C2"/></linearGradient>'
        # Satu gradien melintang untuk semua baris teks (koordinat halaman, bukan per baris).
        f'<linearGradient id="garis" gradientUnits="userSpaceOnUse" x1="{f(X0 + 52)}" y1="0" x2="{f(X0 + 52 + 236)}" y2="0">'
        '<stop offset="0" stop-color="#1FD3D0"/><stop offset="1" stop-color="#0B63CC"/></linearGradient>'
        '<linearGradient id="bevel" x1="0" y1="0" x2="0.4" y2="1">'
        '<stop offset="0" stop-color="#FFFFFF" stop-opacity="0.75"/>'
        '<stop offset="0.45" stop-color="#FFF3C0" stop-opacity="0.18"/>'
        '<stop offset="0.7" stop-color="#FFF3C0" stop-opacity="0"/></linearGradient>'
        '<radialGradient id="amber" cx="0.5" cy="0.5" r="0.5">'
        '<stop offset="0" stop-color="#FFC24A" stop-opacity="0.55"/>'
        '<stop offset="1" stop-color="#FFC24A" stop-opacity="0"/></radialGradient>'
        '<filter id="pageShadow" x="-40%" y="-40%" width="180%" height="190%">'
        '<feDropShadow dx="0" dy="30" stdDeviation="30" flood-color="#45040F" flood-opacity="0.55"/>'
        '<feDropShadow dx="0" dy="6" stdDeviation="6" flood-color="#45040F" flood-opacity="0.3"/>'
        "</filter>"
        '<filter id="backShadow" x="-40%" y="-40%" width="180%" height="190%">'
        '<feDropShadow dx="0" dy="18" stdDeviation="22" flood-color="#45040F" flood-opacity="0.35"/></filter>'
        '<filter id="soft" x="-50%" y="-50%" width="200%" height="200%"><feGaussianBlur stdDeviation="12"/></filter>'
        '<filter id="glow" x="-80%" y="-80%" width="260%" height="260%"><feGaussianBlur stdDeviation="30"/></filter>'
        '<filter id="boltShadow" x="-50%" y="-50%" width="200%" height="200%">'
        '<feDropShadow dx="0" dy="18" stdDeviation="14" flood-color="#7A2600" flood-opacity="0.5"/></filter>'
        f'<clipPath id="pageClip"><path d="{page_d()}"/></clipPath>'
        + GRAIN
    )
    latar = (
        f'<rect width="{S}" height="{S}" fill="url(#bg)"/>'
        f'<rect width="{S}" height="{S}" fill="url(#halo)"/>'
        f'<rect width="{S}" height="{S}" filter="url(#grain)" opacity="0.07"/>'
    )
    depan = (
        lembar_belakang(9, 30, -14, "url(#paper2)", "backShadow")
        + f'<path d="{page_d()}" fill="url(#paper)" filter="url(#pageShadow)"/>'
        '<g clip-path="url(#pageClip)">'
        f'<path d="{flap_d(-12, 14)}" fill="#3A0612" opacity="0.32" filter="url(#soft)"/>'
        f'<g fill="url(#garis)">{lines([(66, 150, 30), (118, 176, 22), (166, 236, 22)])}</g>'
        f'<ellipse cx="{f(bcx)}" cy="{f(bcy + 30)}" rx="230" ry="250" fill="url(#amber)"/>'
        "</g>"
        f'<path d="{flap_d()}" fill="url(#flap)"/>'
        f'<path d="{bolt}" fill="#FFB21F" opacity="0.75" filter="url(#glow)"/>'
        f'<path d="{bolt}" fill="url(#bolt)" stroke="url(#bolt)" stroke-width="20" '
        'stroke-linejoin="round" filter="url(#boltShadow)"/>'
        + bevel
        + f'<path d="{bolt}" fill="none" stroke="#B94800" stroke-opacity="0.4" '
        'stroke-width="3" stroke-linejoin="round"/>'
    )
    mono = (
        '<mask id="m"><rect width="1024" height="1024" fill="#fff"/>'
        f'<path d="{bolt}" fill="#000" stroke="#000" stroke-width="44" stroke-linejoin="round"/></mask>'
        f'<path d="{page_d()}" fill="#fff" mask="url(#m)"/>'
        f'<path d="{bolt}" fill="#fff" stroke="#fff" stroke-width="18" stroke-linejoin="round"/>'
    )
    return defs, latar, depan, mono


# ---------------------------------------------------------------- konsep B
def keluarga():
    """Keluarga Lark: ubin aqua Lark Audio + halaman berkilau + label PDF koral."""
    bx, by, bw, bh = X0 - 44, Y1 - 176, 292, 124
    th = 64
    tx = bx + (bw - pdf_width(th)) / 2
    ty = by + (bh - th) / 2
    defs = (
        '<linearGradient id="bg" gradientUnits="userSpaceOnUse" x1="0" y1="0" x2="1024" y2="1024">'
        '<stop offset="0" stop-color="#21E8DA"/><stop offset="0.25" stop-color="#14C4DA"/>'
        '<stop offset="0.5" stop-color="#0E98DB"/><stop offset="0.75" stop-color="#0870D0"/>'
        '<stop offset="1" stop-color="#0560C7"/></linearGradient>'
        '<radialGradient id="light" cx="0.2" cy="0.12" r="0.75">'
        '<stop offset="0" stop-color="#FFFFFF" stop-opacity="0.38"/>'
        '<stop offset="1" stop-color="#FFFFFF" stop-opacity="0"/></radialGradient>'
        '<radialGradient id="shade" cx="0.95" cy="1" r="0.8">'
        '<stop offset="0" stop-color="#021A52" stop-opacity="0.55"/>'
        '<stop offset="1" stop-color="#021A52" stop-opacity="0"/></radialGradient>'
        '<linearGradient id="paper" x1="0" y1="0" x2="1" y2="1">'
        '<stop offset="0" stop-color="#FFFFFF"/><stop offset="0.55" stop-color="#F2F7FB"/>'
        '<stop offset="1" stop-color="#D3E2EE"/></linearGradient>'
        '<linearGradient id="flap" x1="0" y1="1" x2="1" y2="0">'
        '<stop offset="0" stop-color="#B5C8D8"/><stop offset="0.6" stop-color="#E4EEF5"/>'
        '<stop offset="1" stop-color="#FFFFFF"/></linearGradient>'
        '<linearGradient id="badge" x1="0" y1="0" x2="0.35" y2="1">'
        '<stop offset="0" stop-color="#FF8A70"/><stop offset="0.5" stop-color="#F23B4C"/>'
        '<stop offset="1" stop-color="#C11B3A"/></linearGradient>'
        '<linearGradient id="gloss" x1="0" y1="0" x2="0" y2="1">'
        '<stop offset="0" stop-color="#FFFFFF" stop-opacity="0.55"/>'
        '<stop offset="0.5" stop-color="#FFFFFF" stop-opacity="0.08"/>'
        '<stop offset="0.51" stop-color="#FFFFFF" stop-opacity="0"/></linearGradient>'
        '<filter id="pageShadow" x="-40%" y="-40%" width="180%" height="190%">'
        '<feDropShadow dx="0" dy="30" stdDeviation="30" flood-color="#012A66" flood-opacity="0.55"/>'
        '<feDropShadow dx="0" dy="6" stdDeviation="6" flood-color="#012A66" flood-opacity="0.3"/>'
        "</filter>"
        '<filter id="soft" x="-50%" y="-50%" width="200%" height="200%"><feGaussianBlur stdDeviation="12"/></filter>'
        '<linearGradient id="paper2" x1="0" y1="0" x2="1" y2="1">'
        '<stop offset="0" stop-color="#E6FBFF"/><stop offset="1" stop-color="#9FD3EC"/></linearGradient>'
        '<filter id="backShadow" x="-40%" y="-40%" width="180%" height="190%">'
        '<feDropShadow dx="0" dy="18" stdDeviation="22" flood-color="#012A66" flood-opacity="0.35"/></filter>'
        '<filter id="badgeShadow" x="-40%" y="-60%" width="180%" height="240%">'
        '<feDropShadow dx="0" dy="18" stdDeviation="16" flood-color="#5A0A1F" flood-opacity="0.5"/></filter>'
        f'<clipPath id="pageClip"><path d="{page_d()}"/></clipPath>'
        + GRAIN
    )
    latar = (
        f'<rect width="{S}" height="{S}" fill="url(#bg)"/>'
        f'<rect width="{S}" height="{S}" fill="url(#light)"/>'
        f'<rect width="{S}" height="{S}" fill="url(#shade)"/>'
        f'<rect width="{S}" height="{S}" filter="url(#grain)" opacity="0.06"/>'
    )
    depan = (
        lembar_belakang(-8, -30, -12, "url(#paper2)", "backShadow")
        + f'<path d="{page_d()}" fill="url(#paper)" filter="url(#pageShadow)"/>'
        '<g clip-path="url(#pageClip)">'
        f'<path d="{flap_d(-12, 14)}" fill="#03234F" opacity="0.3" filter="url(#soft)"/>'
        '<g fill="#C9D8E5">'
        + lines([(66, 150, 30), (118, 176, 22), (172, 288, 22), (222, 250, 22), (272, 270, 22)])
        + "</g></g>"
        f'<path d="{flap_d()}" fill="url(#flap)"/>'
        f'<rect x="{f(bx)}" y="{f(by)}" width="{bw}" height="{bh}" rx="30" fill="url(#badge)" '
        'filter="url(#badgeShadow)"/>'
        f'<rect x="{f(bx)}" y="{f(by)}" width="{bw}" height="{bh}" rx="30" fill="url(#gloss)"/>'
        f'<rect x="{f(bx + 1.5)}" y="{f(by + 1.5)}" width="{bw - 3}" height="{bh - 3}" rx="28.5" '
        'fill="none" stroke="#FFFFFF" stroke-opacity="0.35" stroke-width="3"/>'
        f'<path d="{pdf_d(tx, ty, th)}" fill="none" stroke="#FFFFFF" stroke-width="22" '
        'stroke-linecap="round" stroke-linejoin="round"/>'
    )
    mono = (
        '<mask id="m"><rect width="1024" height="1024" fill="#fff"/>'
        f'<rect x="{f(bx - 18)}" y="{f(by - 18)}" width="{bw + 36}" height="{bh + 36}" rx="44" fill="#000"/></mask>'
        f'<path d="{page_d()}" fill="#fff" mask="url(#m)"/>'
        f'<path d="{pdf_d(tx, ty, th)}" fill="none" stroke="#fff" stroke-width="24" '
        'stroke-linecap="round" stroke-linejoin="round"/>'
    )
    return defs, latar, depan, mono


# ---------------------------------------------------------------- konsep C
def kaca():
    """Kaca: halaman kaca buram di langit fajar, huruf PDF neon."""
    th = 100
    tx = CX - pdf_width(th) / 2 - 8
    ty = CY + 2
    letters = pdf_d(tx, ty, th)
    defs = (
        '<radialGradient id="bg" cx="0.5" cy="0.5" r="0.75">'
        '<stop offset="0" stop-color="#1A1440"/><stop offset="1" stop-color="#060A1C"/></radialGradient>'
        '<radialGradient id="b1" cx="0.5" cy="0.5" r="0.5">'
        '<stop offset="0" stop-color="#FF4D6D" stop-opacity="0.95"/>'
        '<stop offset="1" stop-color="#FF4D6D" stop-opacity="0"/></radialGradient>'
        '<radialGradient id="b2" cx="0.5" cy="0.5" r="0.5">'
        '<stop offset="0" stop-color="#6F5BFF" stop-opacity="0.9"/>'
        '<stop offset="1" stop-color="#6F5BFF" stop-opacity="0"/></radialGradient>'
        '<radialGradient id="b3" cx="0.5" cy="0.5" r="0.5">'
        '<stop offset="0" stop-color="#FFB547" stop-opacity="0.75"/>'
        '<stop offset="1" stop-color="#FFB547" stop-opacity="0"/></radialGradient>'
        '<linearGradient id="glass" x1="0" y1="0" x2="1" y2="1">'
        '<stop offset="0" stop-color="#FFFFFF" stop-opacity="0.34"/>'
        '<stop offset="0.5" stop-color="#FFFFFF" stop-opacity="0.14"/>'
        '<stop offset="1" stop-color="#FFFFFF" stop-opacity="0.08"/></linearGradient>'
        '<linearGradient id="rim" x1="0" y1="0" x2="1" y2="1">'
        '<stop offset="0" stop-color="#FFFFFF" stop-opacity="0.95"/>'
        '<stop offset="0.45" stop-color="#FFFFFF" stop-opacity="0.25"/>'
        '<stop offset="1" stop-color="#FFFFFF" stop-opacity="0.55"/></linearGradient>'
        '<linearGradient id="flap" x1="0" y1="1" x2="1" y2="0">'
        '<stop offset="0" stop-color="#FFFFFF" stop-opacity="0.25"/>'
        '<stop offset="1" stop-color="#FFFFFF" stop-opacity="0.7"/></linearGradient>'
        '<linearGradient id="neon" gradientUnits="userSpaceOnUse" '
        f'x1="{f(tx)}" y1="0" x2="{f(tx + pdf_width(th))}" y2="0">'
        '<stop offset="0" stop-color="#FF5A7A"/><stop offset="0.55" stop-color="#FF8A4C"/>'
        '<stop offset="1" stop-color="#FFC24B"/></linearGradient>'
        '<filter id="aurora" x="-50%" y="-50%" width="200%" height="200%"><feGaussianBlur stdDeviation="40"/></filter>'
        '<filter id="pageShadow" x="-40%" y="-40%" width="180%" height="190%">'
        '<feDropShadow dx="0" dy="34" stdDeviation="34" flood-color="#000000" flood-opacity="0.45"/></filter>'
        '<linearGradient id="glass2" x1="0" y1="0" x2="1" y2="1">'
        '<stop offset="0" stop-color="#FFFFFF" stop-opacity="0.22"/>'
        '<stop offset="1" stop-color="#FFFFFF" stop-opacity="0.04"/></linearGradient>'
        '<filter id="backShadow" x="-40%" y="-40%" width="180%" height="190%">'
        '<feDropShadow dx="0" dy="24" stdDeviation="28" flood-color="#000000" flood-opacity="0.3"/></filter>'
        '<filter id="neonGlow" x="-40%" y="-80%" width="180%" height="260%"><feGaussianBlur stdDeviation="16"/></filter>'
        '<filter id="neonWide" x="-60%" y="-120%" width="220%" height="340%"><feGaussianBlur stdDeviation="40"/></filter>'
        f'<clipPath id="pageClip"><path d="{page_d()}"/></clipPath>'
        + GRAIN
    )
    latar = (
        f'<rect width="{S}" height="{S}" fill="url(#bg)"/>'
        '<g filter="url(#aurora)">'
        '<ellipse cx="300" cy="320" rx="420" ry="360" fill="url(#b1)"/>'
        '<ellipse cx="780" cy="760" rx="480" ry="420" fill="url(#b2)"/>'
        '<ellipse cx="800" cy="230" rx="300" ry="260" fill="url(#b3)"/>'
        "</g>"
        f'<rect width="{S}" height="{S}" filter="url(#grain)" opacity="0.08"/>'
    )
    depan = (
        lembar_belakang(9, 30, -14, "url(#glass2)", "backShadow")
        + f'<g transform="translate(30 -14) rotate(9 {CX} {CY + 60})"><path d="{page_d()}" fill="none" '
        'stroke="#FFFFFF" stroke-opacity="0.35" stroke-width="3"/></g>'
        + f'<path d="{page_d()}" fill="#0B1030" fill-opacity="0.35" filter="url(#pageShadow)"/>'
        f'<path d="{page_d()}" fill="url(#glass)"/>'
        '<g clip-path="url(#pageClip)">'
        f'<path d="M{f(X0)} {f(Y0)}L{f(X0 + 300)} {f(Y0)}L{f(X0)} {f(Y0 + 360)}Z" fill="#FFFFFF" opacity="0.16"/>'
        f'<g fill="#FFFFFF" opacity="0.42">{lines([(66, 150, 26), (116, 176, 18)])}</g>'
        "</g>"
        f'<path d="{page_d()}" fill="none" stroke="url(#rim)" stroke-width="5"/>'
        f'<path d="{flap_d()}" fill="url(#flap)"/>'
        f'<path d="{flap_d()}" fill="none" stroke="#FFFFFF" stroke-opacity="0.8" stroke-width="3"/>'
        f'<path d="{letters}" fill="none" stroke="url(#neon)" stroke-width="34" stroke-linecap="round" '
        'stroke-linejoin="round" opacity="0.75" filter="url(#neonWide)"/>'
        f'<path d="{letters}" fill="none" stroke="url(#neon)" stroke-width="30" stroke-linecap="round" '
        'stroke-linejoin="round" filter="url(#neonGlow)"/>'
        f'<path d="{letters}" fill="none" stroke="url(#neon)" stroke-width="26" stroke-linecap="round" '
        'stroke-linejoin="round"/>'
        f'<path d="{letters}" fill="none" stroke="#FFF4E8" stroke-opacity="0.9" stroke-width="8" '
        'stroke-linecap="round" stroke-linejoin="round"/>'
    )
    mono = (
        '<mask id="m"><rect width="1024" height="1024" fill="#fff"/>'
        f'<path d="{letters}" fill="none" stroke="#000" stroke-width="30" stroke-linecap="round" stroke-linejoin="round"/></mask>'
        f'<path d="{page_d()}" fill="#fff" mask="url(#m)"/>'
    )
    return defs, latar, depan, mono


KONSEP = {
    "a-kilat": ("Kilat", "Petir amber di halaman putih, merah khas PDF, aksen biru Lark Audio", kilat),
    "b-keluarga": ("Keluarga Lark", "Ubin aqua Lark Audio, label PDF koral", keluarga),
    "c-kaca": ("Kaca", "Halaman kaca di langit fajar, huruf PDF neon", kaca),
}


def tulis():
    for kode, (_, _, fn) in KONSEP.items():
        d = OUT / kode
        d.mkdir(parents=True, exist_ok=True)
        defs, latar, depan, mono = fn()
        (d / "ikon.svg").write_text(svg(latar + skala(depan, K_PLAY), defs), encoding="utf-8")
        (d / "latar.svg").write_text(svg(latar, defs), encoding="utf-8")
        (d / "depan.svg").write_text(svg(skala(depan, K_ADAPTIF), defs), encoding="utf-8")
        (d / "mono.svg").write_text(svg(skala(mono, K_ADAPTIF), ""), encoding="utf-8")
    tulis_pratinjau()


def tulis_pratinjau():
    kolom = []
    for kode, (nama, ket, _) in KONSEP.items():
        kolom.append(f"""
  <section>
    <div class="besar"><img src="{kode}/ikon.svg" alt=""></div>
    <div class="baris">
      <img class="bulat" src="{kode}/ikon.svg" alt="">
      <img class="tetes" src="{kode}/ikon.svg" alt="">
      <span class="mono"><img src="{kode}/mono.svg" alt=""></span>
    </div>
    <div class="kecil terang">
      <img src="{kode}/ikon.svg" style="width:72px"><img src="{kode}/ikon.svg" style="width:48px"><img src="{kode}/ikon.svg" style="width:32px">
    </div>
    <div class="kecil gelap">
      <img src="{kode}/ikon.svg" style="width:72px"><img src="{kode}/ikon.svg" style="width:48px"><img src="{kode}/ikon.svg" style="width:32px">
    </div>
    <h2>{nama}</h2>
    <p>{ket}</p>
  </section>""")
    html = f"""<!doctype html>
<html lang="id"><head><meta charset="utf-8"><title>Logo PDF Reader — konsep</title>
<style>
  body {{ margin: 0; padding: 48px 56px; background: #F4F1EC; font-family: "Segoe UI", system-ui, sans-serif; color: #15171C; }}
  main {{ display: grid; grid-template-columns: repeat(3, 1fr); gap: 56px; }}
  section {{ display: flex; flex-direction: column; align-items: center; gap: 22px; }}
  .besar img {{ width: 300px; height: 300px; border-radius: 22%; display: block;
               box-shadow: 0 24px 48px rgba(20,20,40,.18), 0 4px 10px rgba(20,20,40,.12); }}
  .baris {{ display: flex; gap: 22px; align-items: center; }}
  .bulat {{ width: 112px; height: 112px; border-radius: 50%; }}
  .tetes {{ width: 112px; height: 112px; border-radius: 50% 50% 50% 16%; }}
  .mono {{ width: 112px; height: 112px; border-radius: 50%; background: #233047; overflow: hidden; position: relative; }}
  /* Launcher hanya menampilkan 72 dp tengah dari kanvas 108 dp: perbesar 1,5x. */
  .mono img {{ position: absolute; width: 168px; height: 168px; left: -28px; top: -28px; opacity: .92; }}
  .kecil {{ display: flex; gap: 18px; align-items: center; padding: 14px 22px; border-radius: 18px; }}
  .kecil img {{ border-radius: 22%; }}
  .terang {{ background: #FFFFFF; }}
  .gelap {{ background: #101317; }}
  h2 {{ margin: 6px 0 0; font-size: 22px; font-weight: 650; }}
  p {{ margin: 0; font-size: 15px; color: #5A5F6B; }}
</style></head>
<body><main>{"".join(kolom)}
</main></body></html>
"""
    (OUT / "pratinjau.html").write_text(html, encoding="utf-8")


if __name__ == "__main__":
    tulis()
    print("selesai:", ", ".join(KONSEP))
