// Generator situs Lark PDF Reader (Larkon Technologies).
//
//   node build.mjs
//
// Membaca i18n/strings.json + src/site.css, lalu menulis public/ untuk tiap bahasa:
// beranda, fitur, bantuan, tentang, privasi, ketentuan; plus 404, sitemap.xml,
// robots.txt, _headers. Tanpa dependensi, hanya modul bawaan Node; keluaran ikut
// di-commit. Huruf dan screenshot di public/ dibuat src/siapkan_aset.py.
//
// Tata letak situs web biasa (kepala + navigasi di atas, kisi kartu, kaki berkolom);
// unsur UI-nya dari app: ikon = jalur ui/tema/Ikon.kt, baris ikon, label bagian,
// pil, navigasi kapsul. Situs tanpa JavaScript.
//
// Semua tautan antarhalaman RELATIF (../privasi/), jadi situs yang sama bisa
// dibuka dari Worker, pratinjau lokal, atau berkas langsung. Hanya 404.html yang
// memakai path absolut, karena disajikan di kedalaman URL mana pun.

import { readFileSync, writeFileSync, mkdirSync, readdirSync, rmSync, existsSync } from "node:fs";
import { createHash } from "node:crypto";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const ROOT = dirname(fileURLToPath(import.meta.url));
const PUBLIC = join(ROOT, "public");
const data = JSON.parse(readFileSync(join(ROOT, "i18n", "strings.json"), "utf8"));
const { origin, playUrl, saweriaUrl, email, appName, shortName, packageId, company, defaultLocale, locales } = data;
const YEAR = data.updated.slice(0, 4);
const RILIS = Boolean(playUrl);

const esc = (s) =>
    String(s).replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;");

// --- CSS bersidik jari: isi baru = nama baru, aman di-cache selamanya.
const css = readFileSync(join(ROOT, "src", "site.css"));
const cssName = `site.${createHash("sha256").update(css).digest("hex").slice(0, 8)}.css`;
mkdirSync(join(PUBLIC, "assets"), { recursive: true });
for (const f of readdirSync(join(PUBLIC, "assets"))) {
    if (/^site\.[0-9a-f]{8}\.css$/.test(f) && f !== cssName) rmSync(join(PUBLIC, "assets", f));
}
writeFileSync(join(PUBLIC, "assets", cssName), css);

// --- Halaman: kunci -> slug per bahasa ("" = beranda). NAV = isi navigasi
// [halaman, ikon]; halaman tanpa tempat di NAV menyorot INDUK-nya.
const PAGES = ["home", "features", "help", "about", "privacy", "terms"];
const NAV = [["home", "beranda"], ["features", "alat"], ["help", "bantuan"], ["about", "info"]];
const INDUK = { privacy: "about", terms: "about" };

const slugOf = (code, page) => (page === "home" ? "" : locales[code].slugs[page]);
const segments = (code, page) => [locales[code].path, slugOf(code, page)].filter(Boolean);
const urlOf = (code, page) => {
    const seg = segments(code, page);
    return `${origin}/${seg.length ? seg.join("/") + "/" : ""}`;
};
// Tautan relatif dari halaman (code, page) ke halaman lain.
const relFrom = (code, page) => "../".repeat(segments(code, page).length) || "./";
const hrefTo = (fromCode, fromPage, toCode, toPage) => {
    const seg = segments(toCode, toPage);
    return relFrom(fromCode, fromPage) + (seg.length ? seg.join("/") + "/" : "");
};

// --- Ikon: jalur sama dengan ui/tema/Ikon.kt (kotak 24, garis 1,8, ujung bulat).
const angka = (v) => Number(v.toFixed(3));
const bulat = (cx, cy, r) => `M${angka(cx - r)} ${cy}a${r} ${r} 0 1 0 ${angka(2 * r)} 0a${r} ${r} 0 1 0 ${angka(-2 * r)} 0z`;
function kotak(x, y, l, t, r) {
    const dl = angka(l - 2 * r);
    const dt = angka(t - 2 * r);
    return `M${angka(x + r)} ${y}h${dl}a${r} ${r} 0 0 1 ${r} ${r}v${dt}a${r} ${r} 0 0 1 ${-r} ${r}h${-dl}a${r} ${r} 0 0 1 ${-r} ${-r}v${-dt}a${r} ${r} 0 0 1 ${r} ${-r}z`;
}
const garis = (...d) => ({ d, tebal: 1.8 });
const garisTebal = (tebal, ...d) => ({ d, tebal });
const isi = (...d) => ({ d, isi: true });

const SUDUT = "M4 8V5.5A1.5 1.5 0 0 1 5.5 4H8M16 4h2.5A1.5 1.5 0 0 1 20 5.5V8M20 16v2.5a1.5 1.5 0 0 1-1.5 1.5H16M8 20H5.5A1.5 1.5 0 0 1 4 18.5V16";
const KERTAS = "M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8z";
const PITA = "M6.5 4.5A1.5 1.5 0 0 1 8 3h8a1.5 1.5 0 0 1 1.5 1.5V21L12 17l-5.5 4z";

const IKON = {
    beranda: garis("M4 10.5L12 4l8 6.5V19a1 1 0 0 1-1 1h-4.5v-6h-5v6H5a1 1 0 0 1-1-1z"),
    alat: garis(kotak(4, 4, 6.5, 6.5, 1.5), kotak(13.5, 4, 6.5, 6.5, 1.5), kotak(4, 13.5, 6.5, 6.5, 1.5), kotak(13.5, 13.5, 6.5, 6.5, 1.5)),
    cari: garisTebal(1.9, bulat(11, 11, 6.5), "M20 20l-4.2-4.2"),
    pindai: garisTebal(2, SUDUT, "M4 12h16"),
    berkas: garis(KERTAS, "M14 3v5h5"),
    folder: garis("M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"),
    kembali: garisTebal(2, "M15 5l-7 7 7 7"),
    lanjut: garisTebal(2, "M9 6l6 6-6 6"),
    gembok: garisTebal(2, kotak(5, 11, 14, 10, 2), "M8 11V8a4 4 0 0 1 8 0v3"),
    hati: isi("M12 20s-7.5-4.6-7.5-10A4.3 4.3 0 0 1 12 7.4 4.3 4.3 0 0 1 19.5 10c0 5.4-7.5 10-7.5 10z"),
    warnaHalaman: garis("M20 14.5A8 8 0 1 1 9.5 4a6.5 6.5 0 0 0 10.5 10.5z"),
    centang: garisTebal(2.2, "M5 12.5l4.5 4.5L19 7.5"),
    gabung: garis("M6 4v5a3 3 0 0 0 3 3h6a3 3 0 0 1 3 3v5", "M18 4v5a3 3 0 0 1-3 3", "M3.5 6.5L6 4l2.5 2.5", "M15.5 17.5L18 20l2.5-2.5"),
    aturHalaman: garis(kotak(3.5, 4, 7, 9, 1), kotak(13.5, 4, 7, 9, 1), kotak(3.5, 15.5, 7, 4.5, 1), kotak(13.5, 15.5, 7, 4.5, 1)),
    kompres: garis("M8 3.5v5H3.5M16 3.5v5h4.5M8 20.5v-5H3.5M16 20.5v-5h4.5"),
    redaksi: garis("M4 7h16M4 12h5M4 17h16", kotak(11, 10, 9, 4, 0.5)),
    editTeks: garis("M4 6h11M4 11h8M4 16h5", "M13.5 20l.8-3.3 5.2-5.2a1.6 1.6 0 0 1 2.3 2.3l-5.2 5.2z"),
    editGambar: garis(kotak(3, 4, 14, 12, 2), bulat(7.5, 8.5, 1.4), "M3.5 14.5l4-4 3.5 3.5", "M13.5 20.5l.8-3.3 5.2-5.2a1.6 1.6 0 0 1 2.3 2.3l-5.2 5.2z"),
    perisai: garis("M12 3l7 3v5.5c0 4.3-3 7.7-7 9.5-4-1.8-7-5.2-7-9.5V6z", "M9 12l2 2 4-4"),
    word: garis(KERTAS, "M8.5 11l1.3 5 1.7-4 1.7 4 1.3-5"),
    ocr: garis(SUDUT, "M9 15.5L12 8l3 7.5M10.2 13h3.6"),
    daftarIsi: garisTebal(2, "M9 6.5h11M9 12h11M9 17.5h11", "M4.5 6.5h.1M4.5 12h.1M4.5 17.5h.1"),
    penanda: garis(PITA),
    info: garisTebal(2, bulat(12, 12, 8.5), "M12 11v5.5", "M12 7.8v.1"),
    kananKeKiri: garis(
        "M3 4.5A1.5 1.5 0 0 1 4.5 3H11v11H4.5A1.5 1.5 0 0 1 3 12.5z",
        "M13 3h6.5A1.5 1.5 0 0 1 21 4.5v8a1.5 1.5 0 0 1-1.5 1.5H13z",
        "M20 19.5H4.5",
        "M7.5 16.5l-3 3 3 3",
    ),
    layarUtama: garis(kotak(6, 2.5, 12, 19, 2.5), "M12 8.5v6M9 11.5h6"),
    bandingkan: garis(kotak(3, 4, 8, 16, 1.5), kotak(13, 4, 8, 16, 1.5), "M5.5 9h3M15.5 9h3M15.5 13h3"),
    stabilo: garis("M9 15l-3 3v2h5l3-3", "M9 15l7.5-7.5a2.1 2.1 0 0 1 3 3L12 18", "M4 21h16"),
    pena: garis("M4 20l1.5-5L16 4.5a2.1 2.1 0 0 1 3 3L8.5 18z", "M14 6.5l3 3"),
    catatan: garis("M5 4h14a1 1 0 0 1 1 1v10l-5 5H5a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1z", "M15 20v-5h5", "M8 9h8M8 12.5h5"),
    tandaTangan: garis("M3 17c3-1 4.5-9 7-9s-1.5 9 1.5 9 3-4 4.5-4 1 3 3 3", "M3 21h18"),
    urung: garis("M9 14L4 9l5-5", "M4 9h10.5a5.5 5.5 0 0 1 0 11H11"),
    bacaKeras: garis("M4 9.5v5h3.5l4.5 4v-13l-4.5 4z", "M15.5 9a4 4 0 0 1 0 6", "M18.2 6.3a7.8 7.8 0 0 1 0 11.4"),
    modeBaca: garis("M12 6.5C10 5 7.2 4.6 3.5 5v13c3.7-.4 6.5 0 8.5 1.5 2-1.5 4.8-1.9 8.5-1.5V5c-3.7-.4-6.5 0-8.5 1.5z", "M12 6.5v13"),
    terjemah: garis("M3.5 5.5h9M8 3.5v2", "M5.5 5.5c.6 3.2 2.6 5.6 5.5 7", "M10.5 5.5c-.8 3.6-3.2 6.4-6.5 8", "M12.5 20.5l4-9.5 4 9.5M14 17h5"),
    setelan: garis(
        bulat(12, 12, 3),
        "M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z",
    ),
    // Tambahan khusus situs, digambar dengan aturan yang sama.
    bantuan: garis(bulat(12, 12, 8.5), "M9.6 9.6a2.5 2.5 0 0 1 4.9.7c0 1.7-2.5 2.2-2.5 3.7", "M12 17v.1"),
    larangan: garis(bulat(12, 12, 8.5), "M6 6l12 12"),
    orang: garis(bulat(12, 8, 3.5), "M5 20c.8-3.6 3.6-6 7-6s6.2 2.4 7 6"),
    bahasa: garis(bulat(12, 12, 8.5), "M3.5 12h17", "M12 3.5c2.4 2.3 3.6 5.1 3.6 8.5s-1.2 6.2-3.6 8.5c-2.4-2.3-3.6-5.1-3.6-8.5s1.2-6.2 3.6-8.5z"),
    hp: garis(kotak(6.5, 2.5, 11, 19, 2.5), "M10.5 18.5h3"),
    papanKetik: garis(kotak(2.5, 6, 19, 12, 2), "M6.5 10h.1M10 10h.1M13.5 10h.1M17 10h.1M7.5 14h9"),
    surat: garis(kotak(3, 5.5, 18, 13, 2), "M3.5 7.5l8.5 6 8.5-6"),
    formulir: garis(kotak(4, 4, 16, 16, 3), "M8 12.5l3 3 5-6"),
};

function ikon(nama, kelas = "") {
    const i = IKON[nama];
    if (!i) throw new Error(`ikon tak dikenal: ${nama}`);
    const cls = ["ik", i.isi ? "ik-isi" : "", kelas].filter(Boolean).join(" ");
    const tebal = i.isi ? "" : ` stroke-width="${i.tebal}"`;
    return `<svg class="${cls}" viewBox="0 0 24 24"${tebal} aria-hidden="true" focusable="false">${i.d.map((d) => `<path d="${d}"/>`).join("")}</svg>`;
}

const LOGO_PLAY = `<svg class="logo-play" viewBox="0 0 24 24" aria-hidden="true" focusable="false"><path fill="#4285F4" d="M3.61 1.81L13.79 12 3.61 22.19c-.36-.33-.61-.83-.61-1.39V3.2c0-.56.25-1.06.61-1.39z"/><path fill="#34A853" d="M17.22 8.58L13.79 12l3.43 3.42 3.86-2.23c.8-.46.8-1.92 0-2.38l-3.86-2.23z"/><path fill="#EA4335" d="M3.61 1.81l10.18 10.19 3.43-3.42L5.8.44C4.78-.15 3.99.37 3.61 1.81z"/><path fill="#FBBC05" d="M13.79 12L3.61 22.19c.38 1.44 1.17 1.96 2.19 1.37l11.42-6.61L13.79 12z"/></svg>`;

// --- Potongan tampilan.

// Baris ikon app: k = judul, v = keterangan di bawahnya, nilai = teks di kanan.
function baris({ icon, aksen, k, v, nilai, href, lang, saatIni }) {
    const isiBaris = `${ikon(icon, aksen ? "aksen" : "")}<span class="isi"><span class="judul">${esc(k)}</span>${v ? `<span class="ket">${esc(v)}</span>` : ""}</span>${nilai ? `<span class="nilai">${esc(nilai)}</span>` : ""}`;
    if (saatIni) return `<li><div class="baris" aria-current="true">${isiBaris}${ikon("centang", "panah aksen")}</div></li>`;
    if (!href) return `<li><div class="baris">${isiBaris}</div></li>`;
    const atribut = lang ? ` hreflang="${lang}" lang="${lang}"` : /^(https?|mailto):/.test(href) ? ' rel="noopener external"' : "";
    return `<li><a class="baris" href="${esc(href)}"${atribut}>${isiBaris}${ikon("lanjut", "panah")}</a></li>`;
}

const daftar = (items, bergaris = false) => `<ul class="daftar${bergaris ? " bergaris" : ""}">${items.map(baris).join("")}</ul>`;

// Kartu berisi label bagian + baris ikon, seperti layar Alat dan Setelan.
const kartuDaftar = (label, isiKartu, tag = "section") => `<${tag} class="kartu kartu-daftar">
<h2 class="label">${esc(label)}</h2>
${isiKartu}
</${tag}>`;

const kepalaBagian = (label, judul) => `<div class="kepala-bagian">
<p class="label aksen">${esc(label)}</p>
<h2>${esc(judul)}</h2>
</div>`;

const judulHalaman = (label, judul, pengantar) => `<section class="judul-hal wadah">
<p class="label aksen">${esc(label)}</p>
<h1>${esc(judul)}</h1>
<p class="pengantar">${esc(pengantar)}</p>
</section>`;

const kartuFitur = (f, tingkat = "h3") =>
    `<li class="kartu kartu-fitur"><span class="ubin">${ikon(f.icon)}</span><${tingkat}>${esc(f.k)}</${tingkat}><p>${esc(f.v)}</p></li>`;

// Pil bahasa lain untuk halaman yang sama.
const pilBahasa = (code, page) =>
    Object.keys(locales)
        .filter((c) => c !== code)
        .map((c) => `<a class="pil" href="${hrefTo(code, page, c, page)}" hreflang="${locales[c].htmlLang}" lang="${locales[c].htmlLang}" aria-label="${esc(locales[c].label)}">${ikon("bahasa")}${locales[c].short}</a>`)
        .join("");

// Tombol unduh bila app sudah di Play; sebelum itu ajakan ke Fitur + keterangan "segera".
function ajakan(code, page) {
    const h = locales[code].t.home;
    if (RILIS) return `<a class="tombol" href="${esc(playUrl)}" rel="noopener external">${LOGO_PLAY}<span>${esc(h.playBtn)}</span></a>`;
    const keFitur = page === "features" ? "" : `<a class="tombol" href="${hrefTo(code, page, code, "features")}">${ikon("alat")}<span>${esc(h.seeFeatures)}</span></a>`;
    return `${keFitur}<span class="segera">${LOGO_PLAY}${esc(h.soon)}</span>`;
}

// Kartu ajakan di ujung halaman.
const penutup = (code, page, rel) => {
    const h = locales[code].t.home;
    return `<section class="wadah">
<div class="kartu penutup">
<img src="${rel}img/logo.svg" width="88" height="88" alt="">
<div class="penutup-teks">
<h2>${esc(h.ctaTitle)}</h2>
<p>${esc(h.ctaText)}</p>
</div>
<div class="aksi">${ajakan(code, page)}</div>
</div>
</section>`;
};

function head({ code, page, title, desc, rel, abs }) {
    const L = locales[code];
    const alternates = Object.keys(locales)
        .map((c) => `<link rel="alternate" hreflang="${locales[c].htmlLang}" href="${urlOf(c, page)}">`)
        .join("\n");
    const jsonLd =
        page === "home"
            ? `<script type="application/ld+json">${JSON.stringify({
                  "@context": "https://schema.org",
                  "@type": "SoftwareApplication",
                  name: `${appName}: ${L.t.home.tagline}`,
                  operatingSystem: "Android",
                  applicationCategory: "UtilitiesApplication",
                  description: desc,
                  url: abs,
                  offers: { "@type": "Offer", price: "0", priceCurrency: "IDR" },
                  publisher: { "@type": "Organization", name: company },
              }).replace(/</g, "\\u003c")}</script>`
            : "";
    return `<!doctype html>
<html lang="${L.htmlLang}">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${esc(title)}</title>
<meta name="description" content="${esc(desc)}">
<link rel="canonical" href="${abs}">
${alternates}
<link rel="alternate" hreflang="x-default" href="${urlOf(defaultLocale, page)}">
<meta name="color-scheme" content="dark">
<meta name="theme-color" content="#0f0e11">
<link rel="icon" href="${rel}favicon.svg" type="image/svg+xml">
<link rel="icon" href="${rel}favicon-32.png" sizes="32x32" type="image/png">
<link rel="apple-touch-icon" href="${rel}apple-touch-icon.png">
<link rel="preload" href="${rel}fonts/PlusJakartaSans-latin.woff" as="font" type="font/woff" crossorigin>
<link rel="stylesheet" href="${rel}assets/${cssName}">
<meta property="og:type" content="website">
<meta property="og:site_name" content="${esc(appName)}">
<meta property="og:title" content="${esc(title)}">
<meta property="og:description" content="${esc(desc)}">
<meta property="og:url" content="${abs}">
<meta property="og:image" content="${origin}/img/${code === defaultLocale ? "og" : `og-${code}`}.jpg">
<meta property="og:image:width" content="1200">
<meta property="og:image:height" content="630">
<meta property="og:locale" content="${L.og}">
<meta name="twitter:card" content="summary_large_image">
${jsonLd}
</head>`;
}

function kepala(code, page, rel) {
    const t = locales[code].t;
    const aktif = INDUK[page] ?? page;
    const nav = NAV.map(([p, ik]) => `<a href="${hrefTo(code, page, code, p)}"${p === aktif ? ' aria-current="page"' : ""}>${ikon(ik)}<span>${esc(t.tabs[p])}</span></a>`).join("");
    const unduh = RILIS ? `<a class="tombol tombol-kecil" href="${esc(playUrl)}" rel="noopener external">${LOGO_PLAY}<span>${esc(t.download)}</span></a>` : "";
    return `<header class="kepala">
<div class="kepala-dalam wadah">
<a class="merek" href="${hrefTo(code, page, code, "home")}"><img src="${rel}img/logo.svg" width="32" height="32" alt=""><span>${esc(shortName)}</span></a>
<nav class="nav" aria-label="${esc(t.menu)}">${nav}</nav>
<div class="kepala-kanan">${pilBahasa(code, page)}${unduh}</div>
</div>
</header>`;
}

function kaki(code, page, rel) {
    const t = locales[code].t;
    const ke = (p, label) => `<a href="${hrefTo(code, page, code, p)}">${esc(label)}</a>`;
    const bahasa = Object.keys(locales)
        .map((c) => (c === code
            ? `<span aria-current="true">${esc(locales[c].label)}</span>`
            : `<a href="${hrefTo(code, page, c, page)}" hreflang="${locales[c].htmlLang}" lang="${locales[c].htmlLang}">${esc(locales[c].label)}</a>`))
        .join("\n");
    return `<footer class="kaki">
<div class="kaki-dalam wadah">
<div class="kaki-merek">
<a class="merek" href="${hrefTo(code, page, code, "home")}"><img src="${rel}img/logo.svg" width="32" height="32" alt=""><span>${esc(shortName)}</span></a>
<p>${esc(t.footerDesc)}</p>
</div>
<nav class="kaki-kolom" aria-label="${esc(t.footerSite)}">
<p class="label">${esc(t.footerSite)}</p>
${NAV.map(([p]) => ke(p, t.tabs[p])).join("\n")}
</nav>
<nav class="kaki-kolom" aria-label="${esc(t.about.legalLabel)}">
<p class="label">${esc(t.about.legalLabel)}</p>
${ke("privacy", t.privacy.title)}
${ke("terms", t.terms.title)}
<a href="mailto:${esc(email)}">${esc(email)}</a>
</nav>
<div class="kaki-kolom">
<p class="label">${esc(t.footerLang)}</p>
${bahasa}
</div>
</div>
<div class="wadah"><div class="kaki-bawah">© ${YEAR} ${esc(company)}</div></div>
</footer>`;
}

const body = ({ code, page, rel, main }) => `
<body>
<a class="lewati" href="#isi">${esc(locales[code].t.skip)}</a>
${kepala(code, page, rel)}
<main id="isi">
${main}
</main>
${kaki(code, page, rel)}
</body>
</html>
`;

function homeMain(code, rel) {
    const h = locales[code].t.home;
    const layar = data.layar
        .map((nama, i) => `<figure><img src="${rel}img/layar/${nama}.webp" width="480" height="1067" alt="${esc(`${h.screenAlt} ${h.screens[i]}`)}" loading="lazy" decoding="async"><figcaption>${esc(h.screens[i])}</figcaption></figure>`)
        .join("\n");
    const fakta = h.facts
        .map((f) => `<li class="kartu"><span class="ubin">${ikon(f.icon)}</span><span><span class="label">${esc(f.k)}</span><strong>${esc(f.v)}</strong></span></li>`)
        .join("\n");
    return `<section class="pahlawan wadah">
<div>
<p class="label aksen">${esc(h.eyebrow)}</p>
<h1>${esc(appName)}</h1>
<p class="slogan">${esc(h.tagline)}</p>
<p class="pembuka">${esc(h.lead)}</p>
<div class="aksi">${ajakan(code, "home")}</div>
<ul class="ciri">${h.ticks.map((x) => `<li>${ikon("centang")}${esc(x)}</li>`).join("")}</ul>
</div>
<div class="pamer">
<img class="belakang" src="${rel}img/layar/${data.layar[1]}.webp" width="480" height="1067" alt="${esc(`${h.screenAlt} ${h.screens[1]}`)}">
<img class="depan" src="${rel}img/layar/${data.layar[0]}.webp" width="480" height="1067" alt="${esc(`${h.screenAlt} ${h.screens[0]}`)}" fetchpriority="high">
</div>
</section>

<section class="bagian wadah">
${kepalaBagian(h.factsLabel, h.factsTitle)}
<ul class="fakta">
${fakta}
</ul>
</section>

<section class="bagian wadah">
${kepalaBagian(h.screensLabel, h.screensTitle)}
<div class="layar" role="region" aria-label="${esc(h.screensTitle)}" tabindex="0">
${layar}
</div>
</section>

<section class="bagian wadah">
${kepalaBagian(h.featLabel, h.featTitle)}
<ul class="kisi">
${h.feats.map((f) => kartuFitur(f)).join("\n")}
</ul>
<a class="tautan-panah" href="${hrefTo(code, "home", code, "features")}">${esc(h.allFeatures)}${ikon("lanjut")}</a>
</section>

<section class="bagian wadah">
${kepalaBagian(h.safeLabel, h.safeHeading)}
<ul class="kisi dua">
${h.safeCards.map((f) => kartuFitur(f)).join("\n")}
</ul>
<a class="tautan-panah" href="${hrefTo(code, "home", code, "privacy")}">${esc(h.privacyLink)}${ikon("lanjut")}</a>
</section>

${penutup(code, "home", rel)}`;
}

function featuresMain(code, rel) {
    const f = locales[code].t.features;
    return `${judulHalaman(f.title, f.heading, f.intro)}

<div class="wadah kolom">
${f.groups.map((g) => kartuDaftar(g.h, daftar(g.items))).join("\n")}
</div>

${penutup(code, "features", rel)}`;
}

function helpMain(code) {
    const t = locales[code].t;
    const h = t.help;
    const tanya = h.sections
        .map((s) => `<details class="tanya"><summary>${esc(s.h)}${ikon("lanjut", "panah")}</summary>${s.p.map((p) => `<p>${esc(p)}</p>`).join("")}</details>`)
        .join("\n");
    const legal = ["privacy", "terms"].map((p) => ({ icon: p === "privacy" ? "perisai" : "berkas", k: t[p].title, href: hrefTo(code, "help", code, p) }));
    return `${judulHalaman(h.title, h.heading, h.intro)}

<div class="wadah dua-kolom">
${kartuDaftar(h.faqLabel, tanya)}
<div class="tumpuk">
${kartuDaftar(t.contactLabel, daftar([{ icon: "surat", k: h.moreTitle, v: email, href: `mailto:${email}` }]))}
${kartuDaftar(t.about.legalLabel, daftar(legal, true))}
</div>
</div>`;
}

function aboutMain(code) {
    const t = locales[code].t;
    const a = t.about;
    const aplikasi = [
        { icon: "info", k: a.status, nilai: RILIS ? a.statusLive : a.statusSoon, href: RILIS ? playUrl : undefined },
        { icon: "berkas", k: a.package, nilai: packageId },
        { icon: "hp", k: a.android, nilai: a.androidValue },
        { icon: "setelan", k: a.engine, nilai: a.engineValue },
        { icon: "orang", k: a.maker, nilai: company },
    ];
    const dukung = { icon: "hati", aksen: true, k: a.supportTitle, v: saweriaUrl ? a.supportLive : a.supportSoon, href: saweriaUrl || undefined };
    const legal = ["privacy", "terms"].map((p) => ({ icon: p === "privacy" ? "perisai" : "berkas", k: t[p].title, href: hrefTo(code, "about", code, p) }));
    const bahasa = Object.keys(locales).map((c) =>
        c === code
            ? { icon: "bahasa", k: locales[c].label, saatIni: true }
            : { icon: "bahasa", k: locales[c].label, href: hrefTo(code, "about", c, "about"), lang: locales[c].htmlLang },
    );
    return `${judulHalaman(a.title, a.heading, a.intro)}

<div class="wadah kolom">
${kartuDaftar(a.appLabel, daftar(aplikasi, true))}
${kartuDaftar(a.supportLabel, daftar([dukung]))}
${kartuDaftar(a.legalLabel, daftar(legal, true))}
${kartuDaftar(t.contactLabel, daftar([{ icon: "surat", k: a.emailLabel, v: email, href: `mailto:${email}` }]))}
${kartuDaftar(a.langLabel, daftar(bahasa, true))}
</div>`;
}

function docMain(code, page) {
    const t = locales[code].t;
    const d = t[page];
    const induk = INDUK[page];
    const isiDok = d.sections
        .map((s, i) => `<h2 id="b${i + 1}">${esc(s.h)}</h2>\n${s.p.map((p) => `<p>${esc(p)}</p>`).join("\n")}`)
        .join("\n");
    const daftarIsi = [...d.sections.map((s, i) => [`#b${i + 1}`, s.h]), ["#kontak", t.contactLabel]]
        .map(([href, label]) => `<li><a href="${href}">${esc(label)}</a></li>`)
        .join("");
    return `<div class="wadah dok-tata">
<aside class="dok-isi">
<nav class="kartu kartu-daftar" aria-label="${esc(t.tocLabel)}">
<p class="label">${esc(t.tocLabel)}</p>
<ol>${daftarIsi}</ol>
</nav>
</aside>
<article class="dokumen">
<a class="pil" href="${hrefTo(code, page, code, induk)}">${ikon("kembali")}${esc(t.tabs[induk])}</a>
<h1>${esc(d.title)}</h1>
<p class="tanggal">${esc(t.updatedLabel)} ${esc(t.dateFormat)}</p>
${isiDok}
<h2 id="kontak">${esc(t.contactLabel)}</h2>
<p><a href="mailto:${esc(email)}">${esc(email)}</a></p>
</article>
</div>`;
}

const MAIN = { home: homeMain, features: featuresMain, help: helpMain, about: aboutMain, privacy: docMain, terms: docMain };

let written = 0;
for (const code of Object.keys(locales)) {
    const t = locales[code].t;
    for (const page of PAGES) {
        const rel = relFrom(code, page);
        const abs = urlOf(code, page);
        const meta = t[page];
        const title = page === "home" ? meta.title : `${meta.title} — ${appName}`;
        const main = page === "privacy" || page === "terms" ? docMain(code, page) : MAIN[page](code, rel);
        const html = head({ code, page, title, desc: meta.desc, rel, abs }) + body({ code, page, rel, main });
        const dir = join(PUBLIC, ...segments(code, page));
        mkdirSync(dir, { recursive: true });
        writeFileSync(join(dir, "index.html"), html);
        written++;
    }
}

// --- 404: path absolut, bahasa bawaan, tautan ke semua beranda.
{
    const t = locales[defaultLocale].t;
    const pulang = Object.keys(locales)
        .map((c, i) => {
            const href = `/${locales[c].path ? locales[c].path + "/" : ""}`;
            const label = esc(locales[c].t.notFoundBack);
            return i === 0
                ? `<a class="tombol" href="${href}">${ikon("beranda")}<span>${label}</span></a>`
                : `<a class="pil" href="${href}" hreflang="${locales[c].htmlLang}" lang="${locales[c].htmlLang}">${label}</a>`;
        })
        .join("\n");
    const html = `<!doctype html>
<html lang="${locales[defaultLocale].htmlLang}">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${esc(t.notFoundTitle)} — ${esc(appName)}</title>
<meta name="robots" content="noindex">
<meta name="color-scheme" content="dark">
<meta name="theme-color" content="#0f0e11">
<link rel="icon" href="/favicon.svg" type="image/svg+xml">
<link rel="stylesheet" href="/assets/${cssName}">
</head>
<body>
<header class="kepala">
<div class="kepala-dalam wadah">
<a class="merek" href="/"><img src="/img/logo.svg" width="32" height="32" alt=""><span>${esc(shortName)}</span></a>
</div>
</header>
<main id="isi" class="wadah hilang">
<p class="angka">404</p>
<h1>${esc(t.notFoundTitle)}</h1>
<p class="pengantar">${esc(t.notFoundBody)}</p>
<div class="aksi">
${pulang}
</div>
</main>
</body>
</html>
`;
    writeFileSync(join(PUBLIC, "404.html"), html);
}

// --- sitemap dengan alternatif hreflang.
{
    const urls = [];
    for (const code of Object.keys(locales)) {
        for (const page of PAGES) {
            const alts = Object.keys(locales)
                .map((c) => `    <xhtml:link rel="alternate" hreflang="${locales[c].htmlLang}" href="${urlOf(c, page)}"/>`)
                .join("\n");
            urls.push(`  <url>\n    <loc>${urlOf(code, page)}</loc>\n    <lastmod>${data.updated}</lastmod>\n${alts}\n  </url>`);
        }
    }
    writeFileSync(
        join(PUBLIC, "sitemap.xml"),
        `<?xml version="1.0" encoding="UTF-8"?>\n<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9" xmlns:xhtml="http://www.w3.org/1999/xhtml">\n${urls.join("\n")}\n</urlset>\n`,
    );
    writeFileSync(join(PUBLIC, "robots.txt"), `User-agent: *\nAllow: /\n\nSitemap: ${origin}/sitemap.xml\n`);
}

// --- Header keamanan Cloudflare. Situs tanpa JavaScript sama sekali,
// kecuali JSON-LD yang aman (schema.org).
writeFileSync(
    join(PUBLIC, "_headers"),
    `/*
  Strict-Transport-Security: max-age=31536000; includeSubDomains
  X-Content-Type-Options: nosniff
  X-Frame-Options: DENY
  Referrer-Policy: strict-origin-when-cross-origin
  Permissions-Policy: camera=(), microphone=(), geolocation=(), payment=(), usb=(), interest-cohort=()
  Cross-Origin-Opener-Policy: same-origin
  Content-Security-Policy: default-src 'self'; script-src 'none'; style-src 'self'; img-src 'self' data:; font-src 'self'; connect-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'; object-src 'none'

/assets/*
  Cache-Control: public, max-age=31536000, immutable

/fonts/*
  Cache-Control: public, max-age=31536000, immutable

/img/*
  Cache-Control: public, max-age=86400, stale-while-revalidate=604800
`,
);

for (const berkas of ["img/logo.svg", "fonts/PlusJakartaSans-latin.woff", ...data.layar.map((n) => `img/layar/${n}.webp`)]) {
    if (!existsSync(join(PUBLIC, berkas))) console.warn(`peringatan: public/${berkas} belum ada — jalankan src/siapkan_aset.py`);
}
console.log(`${written} halaman + 404, CSS ${cssName}`);
