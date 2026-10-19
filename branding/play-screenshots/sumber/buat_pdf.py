"""PDF contoh (fiktif, berbahasa Inggris) untuk screenshot Play Store.

    py -I branding/play-screenshots/sumber/buat_pdf.py

HTML -> PDF lewat Edge headless (A4, tanpa header/footer), lalu formulir isian
ditambahkan dengan PyMuPDF. Hasil: branding/play-screenshots/pdf/*.pdf
"""
import subprocess
import tempfile
from pathlib import Path

import fitz  # PyMuPDF

AKAR = Path(__file__).resolve().parents[1]
HTML = AKAR / "sumber" / "html"
PDF = AKAR / "pdf"
FONT = (AKAR.parents[1] / "app/src/main/res/font/plus_jakarta_sans.ttf").as_uri()
EDGE = r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe"

DASAR = f"""
@font-face {{ font-family: "Jakarta"; src: url("{FONT}"); font-weight: 200 800; }}
@page {{ size: A4; margin: 0; }}
* {{ box-sizing: border-box; }}
html, body {{ margin: 0; -webkit-print-color-adjust: exact; print-color-adjust: exact; }}
.hal {{ width: 210mm; height: 297mm; position: relative; overflow: hidden; page-break-after: always; }}
.hal:last-child {{ page-break-after: auto; }}
h1, h2, h3, .sans {{ font-family: "Jakarta", "Segoe UI", sans-serif; }}
body {{ font-family: Georgia, "Times New Roman", serif; color: #1D1F24; }}
"""


def halaman(judul: str, css: str, isi: str) -> str:
    return f"<!doctype html><html lang='en'><head><meta charset='utf-8'><title>{judul}</title><style>{DASAR}{css}</style></head><body>{isi}</body></html>"


# ------------------------------------------------------------ panduan lapangan
def laut_svg(w=210, h=150):
    """Ilustrasi laut: langit senja, pulau, ombak berlapis, terumbu."""
    return f"""<svg viewBox="0 0 {w} {h}" preserveAspectRatio="xMidYMid slice" xmlns="http://www.w3.org/2000/svg" style="width:100%;height:100%;display:block">
<defs>
<linearGradient id="langit" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#FF9A6B"/><stop offset=".45" stop-color="#FFC58A"/><stop offset="1" stop-color="#FFE7C2"/></linearGradient>
<linearGradient id="laut" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#1FB5C9"/><stop offset=".5" stop-color="#0B6FB8"/><stop offset="1" stop-color="#062F6B"/></linearGradient>
<radialGradient id="mentari" cx=".5" cy=".5" r=".5"><stop offset="0" stop-color="#FFF6D8"/><stop offset=".6" stop-color="#FFD27A"/><stop offset="1" stop-color="#FFB45C" stop-opacity="0"/></radialGradient>
</defs>
<rect width="{w}" height="{h}" fill="url(#langit)"/>
<circle cx="{w*0.68}" cy="{h*0.36}" r="{h*0.2}" fill="url(#mentari)"/>
<path d="M0 {h*0.5} Q{w*0.12} {h*0.36} {w*0.22} {h*0.42} Q{w*0.3} {h*0.3} {w*0.4} {h*0.46} L{w*0.4} {h*0.52} L0 {h*0.52}Z" fill="#2E5B4F"/>
<path d="M{w*0.78} {h*0.5} Q{w*0.86} {h*0.4} {w*0.94} {h*0.47} Q{w*0.98} {h*0.44} {w} {h*0.46} L{w} {h*0.52} L{w*0.78} {h*0.52}Z" fill="#3D6E5E"/>
<rect y="{h*0.5}" width="{w}" height="{h*0.5}" fill="url(#laut)"/>
<path d="M0 {h*0.56} Q{w*0.25} {h*0.53} {w*0.5} {h*0.57} T{w} {h*0.56} V{h} H0Z" fill="#0E86C2" opacity=".55"/>
<path d="M0 {h*0.66} Q{w*0.3} {h*0.61} {w*0.55} {h*0.67} T{w} {h*0.65} V{h} H0Z" fill="#0A5FA6" opacity=".7"/>
<path d="M0 {h*0.8} Q{w*0.2} {h*0.74} {w*0.45} {h*0.8} T{w} {h*0.78} V{h} H0Z" fill="#073F7D"/>
<g fill="#FF7A59"><path d="M{w*0.12} {h} q2 -16 6 -22 q-1 9 3 14 q2 -12 6 -15 q-2 12 1 23Z"/><path d="M{w*0.7} {h} q3 -14 8 -19 q-2 8 2 12 q3 -10 7 -12 q-3 10 -1 19Z" fill="#FFB347"/></g>
<g fill="#FFD166"><ellipse cx="{w*0.35}" cy="{h*0.86}" rx="5" ry="2.4"/><path d="M{w*0.35+5} {h*0.86} l3 -2.2 v4.4Z"/><ellipse cx="{w*0.42}" cy="{h*0.9}" rx="4" ry="1.9"/><path d="M{w*0.42+4} {h*0.9} l2.6 -1.8 v3.6Z"/></g>
</svg>"""


def panduan():
    css = """
    .sampul { background: #062F6B; color: #fff; }
    .sampul .gambar { position: absolute; inset: 0; }
    .sampul .judul { position: absolute; left: 18mm; right: 18mm; top: 20mm; }
    .sampul .seri { font: 600 10pt "Jakarta"; letter-spacing: .18em; text-transform: uppercase; color: #FFF3E4; }
    .sampul h1 { font-size: 46pt; line-height: .98; margin: 6mm 0 0; font-weight: 800; color: #10233F; letter-spacing: -.02em; }
    .sampul .kaki { position: absolute; left: 18mm; right: 18mm; bottom: 16mm; display: flex; justify-content: space-between; font: 500 11pt "Jakarta"; color: #DDF3FF; }
    .isi { padding: 20mm 18mm; }
    .isi h2 { font-size: 24pt; margin: 0 0 2mm; color: #0B4F96; letter-spacing: -.01em; }
    .isi .sub { font: 500 11pt "Jakarta"; color: #5B6577; margin: 0 0 8mm; }
    .kolom { columns: 2; column-gap: 9mm; font-size: 10.6pt; line-height: 1.55; text-align: justify; hyphens: auto; }
    .kolom p { margin: 0 0 3.5mm; }
    .kolom p:first-child::first-letter { float: left; font: 800 34pt/0.9 "Jakarta"; color: #E8483F; padding: 1mm 2mm 0 0; }
    .ilus { height: 70mm; border-radius: 4mm; overflow: hidden; margin: 6mm 0; }
    .fakta { break-inside: avoid; background: #EAF5FB; border-radius: 3mm; padding: 4mm 5mm; margin: 2mm 0 4mm; font: 400 9.6pt/1.5 "Jakarta"; color: #12385F; }
    .fakta b { display: block; font-weight: 700; margin-bottom: 1mm; color: #0B4F96; }
    table { width: 100%; border-collapse: collapse; font: 400 10pt "Jakarta"; margin-top: 4mm; }
    th { text-align: left; font-weight: 700; color: #0B4F96; border-bottom: 1.4pt solid #0B4F96; padding: 2mm 1mm; }
    td { border-bottom: .5pt solid #CBD8E4; padding: 2.2mm 1mm; }
    .no { position: absolute; bottom: 10mm; right: 18mm; font: 500 9pt "Jakarta"; color: #8A93A3; }
    """
    teks1 = [
        "The Banda Sea sits at the heart of the Coral Triangle, a stretch of ocean that holds more kinds of reef-building coral than anywhere else on Earth. Its islands rise steeply from water more than four kilometres deep, so the open sea and the reef are often only a few strokes apart.",
        "For centuries these islands were the only source of nutmeg and mace, and the old spice forts still look over the harbours. Today most visitors come for what lies below the surface: walls of hard coral, schooling fish, and some of the clearest water in Indonesia.",
        "The best months for diving are April to May and October to November, when the trade winds fall away and the sea turns glassy. Between June and August the southeast monsoon brings cooler water and upwelling, which in turn brings hammerhead sharks to the deeper pinnacles.",
        "Reefs here recovered quickly after past bleaching events, thanks to strong currents that carry larvae between islands. Local villages manage many sites under sasi, a customary rule that closes an area to fishing for a season so stocks can recover.",
        "Bring reef-safe sunscreen, a light wetsuit and a dry bag for boat transfers. Mobile signal is patchy away from the main town, so download maps and guides before you leave. Fresh water is limited on the smaller islands; refill bottles at your guesthouse.",
        "Above all, look but do not touch. A single fin kick can break coral that took decades to grow. Keep a little distance, move slowly, and the reef will come to you.",
    ]
    teks2 = [
        "Start the day early at Lava Flow, where coral has grown over the 1988 eruption of Gunung Api in only a few decades. Plate corals the size of dining tables cover the slope, and turtles rest in the shallows.",
        "Sharks and rays follow the currents around the outer islands. Most dives here are gentle drifts; your guide will drop a surface marker so the boat can follow. Stay close to the group and watch your air.",
        "In the afternoon, snorkel the house reef or walk up to the fort for the sunset. Evenings are quiet: grilled fish, a cup of spiced coffee, and a sky full of stars.",
    ]
    isi = f"""
    <section class="hal sampul"><div class="gambar">{laut_svg()}</div>
      <div class="judul"><div class="seri">Field Guide · No. 12</div><h1>The Banda<br>Sea</h1></div>
      <div class="kaki"><span>Reefs, islands &amp; the old spice route</span><span>2026 Edition</span></div></section>
    <section class="hal isi"><h2>Welcome to the Coral Triangle</h2><p class="sub">Where the reef meets the deep sea</p>
      <div class="kolom">{"".join(f"<p>{t}</p>" for t in teks1[:3])}
        <div class="fakta"><b>At a glance</b>Water 27–29 °C · Visibility 20–40 m · Best months Apr–May, Oct–Nov · Currency IDR</div>
        {"".join(f"<p>{t}</p>" for t in teks1[3:])}</div>
      <div class="ilus">{laut_svg(210, 70)}</div><div class="no">2</div></section>
    <section class="hal isi"><h2>Ten dive sites worth the trip</h2><p class="sub">From easy reef slopes to deep pinnacles</p>
      <table><tr><th>Site</th><th>Depth</th><th>Level</th><th>Highlights</th></tr>
      <tr><td>Lava Flow</td><td>5–30 m</td><td>Easy</td><td>Table corals, turtles</td></tr>
      <tr><td>Batu Kapal</td><td>10–40 m</td><td>Advanced</td><td>Hammerheads, tuna</td></tr>
      <tr><td>Sonegat</td><td>5–25 m</td><td>Easy</td><td>Soft corals, frogfish</td></tr>
      <tr><td>Hatta Wall</td><td>8–45 m</td><td>Intermediate</td><td>Sea fans, Napoleon wrasse</td></tr>
      <tr><td>Skaru</td><td>12–35 m</td><td>Advanced</td><td>Grey reef sharks</td></tr>
      <tr><td>Keraka</td><td>3–20 m</td><td>Easy</td><td>Mandarinfish at dusk</td></tr>
      <tr><td>Ai Island</td><td>6–30 m</td><td>Intermediate</td><td>Schooling barracuda</td></tr></table>
      <div class="kolom" style="margin-top:8mm">{"".join(f"<p>{t}</p>" for t in teks2)}</div><div class="no">3</div></section>
    <section class="hal isi"><h2>Respect the reef</h2><p class="sub">Five simple rules</p>
      <div class="kolom"><p>Keep your fins off the reef and your hands to yourself. Never feed fish. Take nothing but photos, and leave nothing but bubbles. Choose operators who use mooring buoys instead of anchors. Carry your rubbish back to the main island, where it can be sorted and shipped out.</p>
      <p>Thank you for travelling gently. The people of Banda have looked after these waters for generations, and every careful visitor helps them keep doing so.</p></div>
      <div class="ilus" style="height:110mm">{laut_svg(210, 110)}</div><div class="no">4</div></section>
    """
    return halaman("The Banda Sea – Field Guide", css, isi)


# ------------------------------------------------------------ laporan tahunan
def laporan():
    css = """
    .sampul { background: #FBF7F4; }
    .sampul .blok { position: absolute; right: -30mm; top: -20mm; width: 170mm; height: 170mm; border-radius: 50%;
                    background: radial-gradient(circle at 35% 35%, #FF8A6B, #E8343F 55%, #9E1030); }
    .sampul .blok2 { position: absolute; right: 60mm; top: 110mm; width: 70mm; height: 70mm; border-radius: 50%;
                     background: radial-gradient(circle at 35% 35%, #5FEFE2, #18A6DC 55%, #0A57C2); }
    .sampul .teks { position: absolute; left: 20mm; bottom: 30mm; }
    .sampul .teks .ket { font: 600 11pt "Jakarta"; letter-spacing: .16em; text-transform: uppercase; color: #E8343F; }
    .sampul h1 { font-size: 50pt; font-weight: 800; line-height: .95; margin: 5mm 0; letter-spacing: -.03em; }
    .sampul .org { font: 500 13pt "Jakarta"; color: #5A5F6B; }
    .isi { padding: 20mm; }
    .isi h2 { font-size: 22pt; margin: 0 0 6mm; letter-spacing: -.01em; }
    .angka { display: grid; grid-template-columns: repeat(3, 1fr); gap: 6mm; margin: 0 0 10mm; }
    .angka div { border-top: 2pt solid #1D1F24; padding-top: 3mm; font: 400 9.5pt "Jakarta"; color: #5A5F6B; }
    .angka b { display: block; font: 800 26pt "Jakarta"; color: #1D1F24; letter-spacing: -.02em; }
    .angka .naik { color: #0A8F6A; font-weight: 600; }
    p { font-size: 11pt; line-height: 1.6; margin: 0 0 4mm; max-width: 160mm; }
    .grafik { margin: 6mm 0 8mm; }
    .no { position: absolute; bottom: 10mm; right: 20mm; font: 500 9pt "Jakarta"; color: #8A93A3; }
    """
    batang = [(2021, 1.9), (2022, 2.6), (2023, 3.4), (2024, 4.1), (2025, 5.3), (2026, 6.8)]
    maks = 7.0
    bars = []
    for i, (th, v) in enumerate(batang):
        x = 14 + i * 27
        hh = v / maks * 70
        warna = "url(#gb)" if th == 2026 else "#D9DDE5"
        bars.append(f'<rect x="{x}" y="{82 - hh}" width="17" height="{hh}" rx="2" fill="{warna}"/>'
                    f'<text x="{x + 8.5}" y="90" text-anchor="middle" font-size="4.2" fill="#5A5F6B" font-family="Jakarta">{th}</text>'
                    f'<text x="{x + 8.5}" y="{80 - hh}" text-anchor="middle" font-size="4.2" font-weight="700" fill="#1D1F24" font-family="Jakarta">{v}</text>')
    grafik = ('<svg viewBox="0 0 175 94" style="width:100%" xmlns="http://www.w3.org/2000/svg"><defs>'
              '<linearGradient id="gb" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#FF7B61"/><stop offset="1" stop-color="#C8162F"/></linearGradient></defs>'
              '<line x1="10" y1="82" x2="175" y2="82" stroke="#1D1F24" stroke-width=".4"/>' + "".join(bars) + "</svg>")
    isi = f"""
    <section class="hal sampul"><div class="blok"></div><div class="blok2"></div>
      <div class="teks"><div class="ket">Annual Report</div><h1>Growing<br>together<br>2026</h1><div class="org">Northlight Studio · Fictional company</div></div></section>
    <section class="hal isi"><h2>The year in numbers</h2>
      <div class="angka"><div><b>6.8 M</b>Revenue (USD) <span class="naik">+28%</span></div><div><b>142</b>Team members <span class="naik">+31</span></div><div><b>4.8</b>Average customer rating</div></div>
      <p>This was our strongest year so far. Revenue grew 28 percent to 6.8 million dollars, driven by the launch of our design tools for small teams and steady growth in renewals. We opened a second studio in Lisbon and welcomed 31 new colleagues.</p>
      <p>We kept our promise to ship faster without cutting corners. The average time from idea to release fell from nine weeks to five, and customer-reported bugs dropped by a third. Most of all, we listened: two of our three most-used features this year came straight from customer interviews.</p>
      <div class="grafik">{grafik}</div>
      <p>Looking ahead, we will invest in accessibility, offline support and better tools for teams that work across time zones. We will also keep publishing our salary bands and our carbon footprint every year.</p><div class="no">2</div></section>
    <section class="hal isi"><h2>Letter from the founders</h2>
      <p>Dear friends, when we started Northlight in a rented room above a bakery, we hoped to build tools that people would enjoy using every day. Six years later, more than forty thousand teams rely on our work. Thank you for trusting us with it.</p>
      <p>We know growth brings new responsibilities. We will keep our prices fair, our products simple, and our support human. And we will keep saying no to the features that make software louder instead of better.</p>
      <p>With gratitude,<br>Maya Lindqvist and Daniel Okafor</p><div class="no">3</div></section>
    """
    return halaman("Annual Report 2026", css, isi)


# ------------------------------------------------------------ kontrak sewa
def kontrak():
    css = """
    .isi { padding: 22mm 24mm; font-size: 11pt; line-height: 1.6; }
    h1 { font-size: 22pt; margin: 0 0 1mm; letter-spacing: -.01em; }
    .sub { font: 500 10.5pt "Jakarta"; color: #5A5F6B; margin-bottom: 8mm; }
    h3 { font-size: 11.5pt; margin: 5mm 0 1.5mm; }
    p { margin: 0 0 2.5mm; text-align: justify; }
    .pihak { display: grid; grid-template-columns: 1fr 1fr; gap: 8mm; margin: 4mm 0 6mm; font: 400 10pt/1.5 "Jakarta"; }
    .pihak b { display: block; font-weight: 700; color: #C8162F; letter-spacing: .08em; font-size: 8.5pt; text-transform: uppercase; }
    .ttd { display: grid; grid-template-columns: 1fr 1fr; gap: 14mm; margin-top: 26mm; }
    .ttd div { border-top: .8pt solid #1D1F24; padding-top: 2mm; font: 400 9.5pt "Jakarta"; color: #5A5F6B; }
    .no { position: absolute; bottom: 10mm; right: 24mm; font: 500 9pt "Jakarta"; color: #8A93A3; }
    """
    pasal = [
        ("1. Property", "The Landlord agrees to rent to the Tenant the apartment at 14 Harbour Lane, Unit 3B, including the kitchen appliances, one parking space and storage locker no. 7."),
        ("2. Term", "The lease begins on 1 November 2026 and ends on 31 October 2027. The Tenant may renew for another twelve months by giving written notice at least sixty days before the end date."),
        ("3. Rent", "Monthly rent is USD 1,450, due on the first day of each month by bank transfer. A late fee of USD 40 applies if rent is more than five days late."),
        ("4. Deposit", "The Tenant pays a security deposit of USD 1,450. The Landlord returns the deposit within thirty days after the lease ends, minus the cost of repairing damage beyond normal wear."),
        ("5. Utilities", "The Tenant pays electricity, internet and gas. The Landlord pays water, building insurance and common-area maintenance."),
        ("6. Maintenance", "The Tenant keeps the apartment clean and reports any damage promptly. The Landlord handles repairs to plumbing, heating and electrical systems within a reasonable time."),
        ("7. Pets and smoking", "One small pet is allowed with the Landlord's written approval. Smoking is not permitted anywhere inside the building."),
        ("8. Entry", "The Landlord may enter the apartment for inspections or repairs after giving at least twenty-four hours' notice, except in an emergency."),
        ("9. Alterations", "The Tenant may hang pictures and shelves but needs written approval before painting, replacing fixtures or making any structural change."),
        ("10. Ending the lease", "Either party may end the lease early by giving sixty days' written notice and paying one month's rent as a break fee. The apartment must be returned clean and empty."),
        ("11. Entire agreement", "This document is the whole agreement between the parties. Any change must be made in writing and signed by both the Landlord and the Tenant."),
    ]
    isi = f"""
    <section class="hal isi"><h1>Residential Lease Agreement</h1><div class="sub">Sample document · Not a real contract</div>
      <div class="pihak"><div><b>Landlord</b>Harbour Lane Properties<br>22 Quay Street, Port Ellis</div><div><b>Tenant</b>Alex Morgan<br>alex.morgan@example.com</div></div>
      {"".join(f"<h3>{j}</h3><p>{t}</p>" for j, t in pasal[:5])}<div class="no">1</div></section>
    <section class="hal isi">{"".join(f"<h3>{j}</h3><p>{t}</p>" for j, t in pasal[5:])}
      <h3>12. Signatures</h3><p>By signing below, both parties agree to the terms of this lease. Signed in Port Ellis on 20 October 2026.</p>
      <div class="ttd"><div>Landlord signature &amp; date</div><div>Tenant signature &amp; date</div></div><div class="no">2</div></section>
    """
    return halaman("Residential Lease Agreement", css, isi)


# ------------------------------------------------------------ pengisi daftar
def pengisi(judul: str, sub: str, warna: str, warna2: str, baris: list[str]) -> str:
    css = f"""
    .sampul {{ background: linear-gradient(150deg, {warna}, {warna2}); color: #fff; }}
    .sampul .t {{ position: absolute; left: 20mm; right: 20mm; top: 34mm; }}
    .sampul h1 {{ font-size: 40pt; font-weight: 800; line-height: 1; margin: 0 0 6mm; letter-spacing: -.02em; }}
    .sampul .s {{ font: 500 13pt "Jakarta"; opacity: .9; }}
    .sampul .garis {{ position: absolute; left: 20mm; right: 20mm; bottom: 30mm; }}
    .sampul .garis div {{ height: 3mm; border-radius: 2mm; background: rgba(255,255,255,.35); margin-top: 5mm; }}
    .isi {{ padding: 22mm; font-size: 11pt; line-height: 1.6; }}
    """
    isi = (f'<section class="hal sampul"><div class="t"><h1>{judul}</h1><div class="s">{sub}</div></div>'
           '<div class="garis"><div style="width:80%"></div><div style="width:62%"></div><div style="width:70%"></div></div></section>'
           f'<section class="hal isi">{"".join(f"<p>{b}</p>" for b in baris)}</section>')
    return halaman(judul, css, isi)


PENGISI = {
    "Thesis Draft - Ocean Sensors": ("Low-cost Ocean Sensors", "Thesis draft · Chapter 1–3", "#0B6FB8", "#062F6B",
                                     ["Chapter 1 introduces a low-cost buoy that measures water temperature, turbidity and wave height.", "Chapter 2 reviews related work.", "Chapter 3 describes the hardware and the data pipeline."]),
    "Invoice INV-2048": ("Invoice INV-2048", "Northlight Studio · Due 30 Nov 2026", "#2B2F3A", "#14161C",
                         ["Design system workshop, 2 days: USD 2,400.", "Icon set, 48 icons: USD 960.", "Total due: USD 3,360."]),
    "Flight Itinerary": ("Flight Itinerary", "Jakarta → Ambon → Banda Neira", "#FF8A5B", "#E8343F",
                         ["Flight 1: Jakarta to Ambon, 06:10–11:35.", "Flight 2: Ambon to Banda Neira, 08:00–08:50.", "Baggage allowance: 20 kg."]),
    "Weekend Recipes": ("Weekend Recipes", "Twelve easy dishes for slow mornings", "#2E8B57", "#1E5C3C",
                        ["Coconut pancakes with palm sugar syrup.", "Grilled fish with lime and chilli.", "Spiced coffee with cinnamon and clove."]),
    "Team Handbook": ("Team Handbook", "How we work · Version 3", "#6B4FD8", "#3B2A8F",
                      ["We write things down.", "We review each other's work kindly.", "We ship small changes often."]),
}


# ------------------------------------------------------------ formulir isian
def formulir(tujuan: Path):
    doc = fitz.open()
    hal = doc.new_page(width=595, height=842)
    merah, biru, abu = (0.91, 0.2, 0.25), (0.04, 0.34, 0.76), (0.36, 0.38, 0.42)
    hal.draw_rect(fitz.Rect(0, 0, 595, 120), color=None, fill=(0.04, 0.34, 0.76))
    hal.insert_text((48, 66), "Volunteer Sign-up", fontsize=28, fontname="hebo", color=(1, 1, 1))
    hal.insert_text((48, 92), "Beach Clean-up Day · Saturday 15 November 2026", fontsize=12, fontname="helv", color=(0.86, 0.95, 1))
    y = 160

    def label(teks, yy):
        hal.insert_text((48, yy), teks.upper(), fontsize=8.5, fontname="hebo", color=abu)

    def isian(nama, rect, nilai=""):
        w = fitz.Widget()
        w.field_name = nama
        w.field_type = fitz.PDF_WIDGET_TYPE_TEXT
        w.rect = rect
        w.field_value = nilai
        w.text_fontsize = 12
        w.border_color = (0.8, 0.83, 0.88)
        w.border_width = 1
        w.fill_color = (0.97, 0.98, 1)
        hal.add_widget(w)

    for nama, judul in [("full_name", "Full name"), ("email", "Email"), ("phone", "Phone")]:
        label(judul, y)
        isian(nama, fitz.Rect(48, y + 8, 547, y + 36))
        y += 62
    label("Date of birth", y)
    isian("birth_date", fitz.Rect(48, y + 8, 290, y + 36))
    hal.insert_text((306, y), "T-SHIRT SIZE", fontsize=8.5, fontname="hebo", color=abu)
    w = fitz.Widget()
    w.field_name = "shirt"
    w.field_type = fitz.PDF_WIDGET_TYPE_COMBOBOX
    w.choice_values = ["S", "M", "L", "XL"]
    w.field_value = "M"
    w.rect = fitz.Rect(306, y + 8, 547, y + 36)
    w.text_fontsize = 12
    w.border_color = (0.8, 0.83, 0.88)
    w.fill_color = (0.97, 0.98, 1)
    hal.add_widget(w)
    y += 70
    label("I can help with", y)
    y += 16
    for i, teks in enumerate(["Collecting litter", "Sorting recyclables", "First aid", "Photography"]):
        cb = fitz.Widget()
        cb.field_name = f"help_{i}"
        cb.field_type = fitz.PDF_WIDGET_TYPE_CHECKBOX
        cb.rect = fitz.Rect(48, y, 64, y + 16)
        # Bingkai digambar di halaman juga: penampil yang tak melukis tampilan kotak centang tetap menunjukkannya.
        hal.draw_rect(cb.rect, color=biru, width=1.2, fill=(1, 1, 1))
        cb.border_color = biru
        cb.field_value = False
        hal.add_widget(cb)
        hal.insert_text((74, y + 12.5), teks, fontsize=12, fontname="helv", color=(0.11, 0.12, 0.14))
        y += 28
    y += 14
    label("Notes for the organisers", y)
    w = fitz.Widget()
    w.field_name = "notes"
    w.field_type = fitz.PDF_WIDGET_TYPE_TEXT
    w.field_flags = fitz.PDF_TX_FIELD_IS_MULTILINE
    w.rect = fitz.Rect(48, y + 8, 547, y + 98)
    w.text_fontsize = 12
    w.border_color = (0.8, 0.83, 0.88)
    w.fill_color = (0.97, 0.98, 1)
    hal.add_widget(w)
    hal.insert_text((48, 800), "Sample form · Fictional event", fontsize=9, fontname="helv", color=merah)
    doc.save(tujuan)


def cetak(html: Path, pdf: Path):
    profil = tempfile.mkdtemp(prefix="edge-pdf-")
    subprocess.run([EDGE, "--headless=new", "--disable-gpu", "--no-first-run", "--allow-file-access-from-files",
                    f"--user-data-dir={profil}", "--no-pdf-header-footer", f"--print-to-pdf={pdf}", html.as_uri()],
                   check=True, capture_output=True, timeout=120)


def main():
    HTML.mkdir(parents=True, exist_ok=True)
    PDF.mkdir(parents=True, exist_ok=True)
    dokumen = {
        "The Banda Sea - Field Guide": panduan(),
        "Annual Report 2026": laporan(),
        "Residential Lease Agreement": kontrak(),
    }
    for nama, (j, s, w1, w2, b) in PENGISI.items():
        dokumen[nama] = pengisi(j, s, w1, w2, b)
    for nama, isi in dokumen.items():
        h = HTML / f"{nama}.html"
        h.write_text(isi, encoding="utf-8")
        cetak(h, PDF / f"{nama}.pdf")
        print("pdf", nama, fitz.open(PDF / f"{nama}.pdf").page_count, "hal")
    formulir(PDF / "Volunteer Sign-up Form.pdf")
    print("pdf Volunteer Sign-up Form (formulir)")


if __name__ == "__main__":
    main()
