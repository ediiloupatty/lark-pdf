// Generator situs Lark PDF Reader (Larkon Technologies).
//
//   node build.mjs
//
// Membaca i18n/strings.json + src/site.css, lalu menulis public/: beranda,
// privasi, ketentuan, bantuan per bahasa, 404, sitemap.xml, robots.txt,
// _headers. Pola yang sama dengan situs Lark Audio: tanpa dependensi, hanya
// modul bawaan Node, keluaran ikut di-commit supaya `wrangler pages deploy`
// jalan tanpa langkah build.
//
// Semua tautan antarhalaman RELATIF (../privasi/), jadi situs yang sama bisa
// dibuka dari Cloudflare Pages, pratinjau lokal, atau berkas langsung.
// Hanya 404.html yang memakai path absolut, karena Pages menyajikannya di
// kedalaman URL mana pun.

import { readFileSync, writeFileSync, mkdirSync, readdirSync, rmSync, existsSync } from "node:fs";
import { createHash } from "node:crypto";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const ROOT = dirname(fileURLToPath(import.meta.url));
const PUBLIC = join(ROOT, "public");
const data = JSON.parse(readFileSync(join(ROOT, "i18n", "strings.json"), "utf8"));
const { origin, playUrl, saweriaUrl, email, appName, appTagline, company, defaultLocale, locales } = data;
const YEAR = data.updated.slice(0, 4);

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

// --- Halaman: kunci -> slug per bahasa ("" = beranda).
const PAGES = ["home", "privacy", "terms", "help"];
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
                  name: `${appName}: ${appTagline}`,
                  operatingSystem: "Android",
                  applicationCategory: "UtilitiesApplication",
                  description: desc,
                  url: abs,
                  offers: { "@type": "Offer", price: "0", priceCurrency: "IDR" },
                  publisher: { "@type": "Organization", name: company },
              })}</script>`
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
<meta name="color-scheme" content="light">
<meta name="theme-color" content="#dbe9fe">
<link rel="icon" href="${rel}favicon.svg" type="image/svg+xml">
<link rel="icon" href="${rel}favicon-32.png" sizes="32x32" type="image/png">
<link rel="apple-touch-icon" href="${rel}apple-touch-icon.png">
<link rel="preload" href="${rel}fonts/Inter-variable-latin.woff2" as="font" type="font/woff2" crossorigin>
<link rel="stylesheet" href="${rel}assets/${cssName}">
<meta property="og:type" content="website">
<meta property="og:site_name" content="${esc(appName)}">
<meta property="og:title" content="${esc(title)}">
<meta property="og:description" content="${esc(desc)}">
<meta property="og:url" content="${abs}">
<meta property="og:image" content="${origin}/img/og.jpg">
<meta property="og:image:width" content="1200">
<meta property="og:image:height" content="630">
<meta property="og:locale" content="${L.og}">
<meta name="twitter:card" content="summary_large_image">
${jsonLd}
</head>`;
}

// --- Ikon: SVG sebaris (CSP hanya melarang skrip). Ikon fitur berkedalaman:
// gradien + kilap + bayang, bukan glyph datar. Id gradien unik per pemakaian.
let uid = 0;
function grad(stops, x2 = 0, y2 = 1) {
    const id = `g${++uid}`;
    const s = stops.map((c, i) => `<stop offset="${i / (stops.length - 1)}" stop-color="${c}"/>`).join("");
    return { def: `<linearGradient id="${id}" x1="0" y1="0" x2="${x2}" y2="${y2}">${s}</linearGradient>`, url: `url(#${id})` };
}
// Judul bagian boleh memuat \n = patah baris yang disengaja (mengikuti mockup).
const br = (s) => esc(s).replace(/\n/g, " <br>");
const svg = (vb, cls, body, defs = "") =>
    `<svg class="${cls}" viewBox="${vb}" aria-hidden="true" focusable="false">${defs ? `<defs>${defs}</defs>` : ""}${body}</svg>`;

const IKON_FITUR = {
    baca() {
        const a = grad(["#9cccff", "#2f74f0"]), b = grad(["#2b62da", "#163a96"]);
        return svg("0 0 48 48", "ik ik-biru", `
<path d="M3.5 14.5V40c7.2-2.2 14.2-1.6 20.5 2.2 6.3-3.8 13.3-4.4 20.5-2.2V14.5z" fill="${b.url}"/>
<path d="M6.5 10.2c6.4-1.8 12.4-1.2 16.5 2.4v26.2c-4.2-3-10.2-3.6-16.5-2z" fill="${a.url}"/>
<path d="M41.5 10.2c-6.4-1.8-12.4-1.2-16.5 2.4v26.2c4.2-3 10.2-3.6 16.5-2z" fill="${a.url}"/>
<path d="M10.5 17.6c3-.7 6.2-.4 8.8.9M10.5 23.2c3-.7 6.2-.4 8.8.9M28.7 18.5c2.6-1.3 5.8-1.6 8.8-.9M28.7 24.1c2.6-1.3 5.8-1.6 8.8-.9" fill="none" stroke="#fff" stroke-opacity=".85" stroke-width="2.2" stroke-linecap="round"/>
<path d="M6.5 10.2c6.4-1.8 12.4-1.2 16.5 2.4v5.4c-4.2-3-10.2-3.6-16.5-2z" fill="#fff" opacity=".28"/>`, a.def + b.def);
    },
    sunting() {
        const k = grad(["#faf5ff", "#e2cffd"]), p = grad(["#b99bff", "#6d33e6"], 1, 0);
        return svg("0 0 48 48", "ik ik-ungu", `
<rect x="7" y="5" width="27" height="36" rx="5.5" fill="${k.url}" stroke="#c4a8fb" stroke-width="1.2"/>
<path d="M13 14h15M13 20h11M13 26h7" stroke="#a585f5" stroke-width="2.6" stroke-linecap="round"/>
<g transform="rotate(38 33 28)">
<rect x="28.5" y="9" width="9" height="27" rx="2.2" fill="${p.url}"/>
<rect x="28.5" y="6" width="9" height="5.5" rx="2.2" fill="#f0a8f5"/>
<path d="M28.5 36h9L33 44z" fill="#fde7b0"/>
<path d="M31.6 40.8h2.8L33 44z" fill="#4c1d95"/>
<rect x="29.8" y="12.5" width="2.6" height="22" rx="1.3" fill="#fff" opacity=".4"/>
</g>`, k.def + p.def);
    },
    keamanan() {
        const g = grad(["#7cefa9", "#14a44d"]);
        return svg("0 0 48 48", "ik ik-hijau", `
<path d="M24 3.5 40 9.5v12.2c0 10.4-6.6 18.4-16 22.3-9.4-3.9-16-11.9-16-22.3V9.5z" fill="${g.url}"/>
<path d="M24 3.5V44C14.6 40.1 8 32.1 8 21.7V9.5z" fill="#fff" opacity=".16"/>
<path d="M19.6 22v-2.8a4.4 4.4 0 0 1 8.8 0V22" fill="none" stroke="#fff" stroke-width="2.6"/>
<rect x="16.5" y="21.5" width="15" height="11.5" rx="2.6" fill="#fff"/>
<circle cx="24" cy="26.6" r="1.8" fill="#15a24c"/><rect x="23.1" y="27" width="1.8" height="3.4" rx=".9" fill="#15a24c"/>`, g.def);
    },
    alat() {
        const g = grad(["#ffc078", "#f0620f"], 1, 1);
        return svg("0 0 48 48", "ik ik-oranye", `
<g transform="translate(3 3) scale(1.75)">
<path d="M14.7 6.3a1 1 0 0 0 0 1.4l1.6 1.6a1 1 0 0 0 1.4 0l3.77-3.77a6 6 0 0 1-7.94 7.94l-6.91 6.91a2.12 2.12 0 0 1-3-3l6.91-6.91a6 6 0 0 1 7.94-7.94l-3.76 3.76z" fill="${g.url}" stroke="#d9520a" stroke-width=".5" stroke-linejoin="round"/>
<path d="M13.6 2.6a6 6 0 0 1 3.6-.1L13.4 6.3" fill="none" stroke="#fff" stroke-opacity=".55" stroke-width=".9" stroke-linecap="round"/>
<circle cx="4.9" cy="19.1" r="1" fill="#fff" opacity=".85"/>
</g>`, g.def);
    },
    ocr() {
        const g = grad(["#6aa8ff", "#1f5fe0"]), d = grad(["#a9cdff", "#3b82f6"]);
        return svg("0 0 48 48", "ik ik-biru", `
<path d="M6 16v-5a5 5 0 0 1 5-5h5M32 6h5a5 5 0 0 1 5 5v5M42 32v5a5 5 0 0 1-5 5h-5M16 42h-5a5 5 0 0 1-5-5v-5" fill="none" stroke="${g.url}" stroke-width="4.2" stroke-linecap="round"/>
<rect x="13" y="14.5" width="22" height="19" rx="4" fill="${d.url}"/>
<path d="M18 21h12M18 27h8" stroke="#fff" stroke-width="2.6" stroke-linecap="round"/>
<rect x="13" y="14.5" width="22" height="7" rx="4" fill="#fff" opacity=".22"/>`, g.def + d.def);
    },
    terjemah() {
        const g = grad(["#a8b4ff", "#6a3be0"], 1, 1);
        return svg("0 0 48 48", "ik ik-ungu", `
<circle cx="24" cy="24" r="19.5" fill="${g.url}"/>
<g fill="none" stroke="#fff" stroke-opacity=".9" stroke-width="2"><ellipse cx="24" cy="24" rx="8" ry="19.5"/><path d="M4.5 24h39M7.5 14h33M7.5 34h33M24 4.5v39"/></g>
<ellipse cx="17" cy="13" rx="9" ry="5" fill="#fff" opacity=".22" transform="rotate(-25 17 13)"/>`, g.def);
    },
    tts() {
        const g = grad(["#6ee9a0", "#14a14b"]);
        return svg("0 0 48 48", "ik ik-hijau", `
<path d="M5.5 19.5A2.5 2.5 0 0 1 8 17h6.5l10-8.2c1.3-1 3-.1 3 1.5v27.4c0 1.6-1.7 2.5-3 1.5l-10-8.2H8a2.5 2.5 0 0 1-2.5-2.5z" fill="${g.url}"/>
<path d="M5.5 19.5A2.5 2.5 0 0 1 8 17h6.5l10-8.2c1.3-1 3-.1 3 1.5V21h-22z" fill="#fff" opacity=".22"/>
<path d="M33 17.5c1.9 1.8 3 4 3 6.5s-1.1 4.7-3 6.5M37.8 12.5c3.3 3 5 7 5 11.5s-1.7 8.5-5 11.5" fill="none" stroke="#1fb35a" stroke-width="3.2" stroke-linecap="round"/>`, g.def);
    },
    pindai() {
        const g = grad(["#ff8a9a", "#e0193e"]), l = grad(["#ffc0c9", "#b80f33"], 1, 1);
        return svg("0 0 48 48", "ik ik-merah", `
<path d="M17 8.5h14l3 5.5h5a5 5 0 0 1 5 5v18a5 5 0 0 1-5 5H9a5 5 0 0 1-5-5V19a5 5 0 0 1 5-5h5z" fill="${g.url}"/>
<path d="M9 14h30a5 5 0 0 1 5 5v3H4v-3a5 5 0 0 1 5-5z" fill="#fff" opacity=".2"/>
<circle cx="24" cy="27.5" r="9.2" fill="#fff"/><circle cx="24" cy="27.5" r="5.8" fill="${l.url}"/>
<circle cx="22" cy="25.4" r="1.7" fill="#fff" opacity=".85"/><circle cx="37.5" cy="19.5" r="1.8" fill="#fff" opacity=".9"/>`, g.def + l.def);
    },
};

// Ikon kecil kartu "Alat PDF": dokumen bergradien + simbol putih.
function ikonAlat(nama) {
    const g = grad(["#8ec0ff", "#2563eb"]);
    const dok = `<path d="M6.5 2.5h8.2L19.5 7v13a1.5 1.5 0 0 1-1.5 1.5H6.5A1.5 1.5 0 0 1 5 20V4a1.5 1.5 0 0 1 1.5-1.5z" fill="${g.url}"/><path d="M14.7 2.5V6a1 1 0 0 0 1 1h3.8z" fill="#fff" opacity=".45"/>`;
    const isi = {
        pisah: `${dok}<path d="M3 12.5h18" stroke="#16a34a" stroke-width="1.8" stroke-dasharray="2.2 1.6" stroke-linecap="round"/><path d="M8.5 9h5M8.5 16h6" stroke="#fff" stroke-width="1.5" stroke-linecap="round"/>`,
        word: `${dok}<path d="M8 10.5l1.4 6 1.9-4.6 1.9 4.6 1.4-6" fill="none" stroke="#fff" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"/>`,
        atur: `<rect x="8" y="2" width="12" height="15" rx="1.8" fill="#bfdbfe"/>${`<rect x="4" y="6" width="12" height="16" rx="1.8" fill="${g.url}"/>`}<path d="M7 11h6M7 14.5h6M7 18h4" stroke="#fff" stroke-width="1.4" stroke-linecap="round"/>`,
        kunci: `${dok}<path d="M10.4 13v-1.4a1.9 1.9 0 0 1 3.8 0V13" fill="none" stroke="#fff" stroke-width="1.4"/><rect x="9" y="12.6" width="6.6" height="5.4" rx="1.2" fill="#fff"/>`,
    }[nama];
    return svg("0 0 24 24", "ik-alat", isi, g.def);
}

const ICON = {
    play: `<svg class="ik-play" viewBox="0 0 24 24" aria-hidden="true" focusable="false"><path fill="#4285F4" d="M3.61 1.81L13.79 12 3.61 22.19c-.36-.33-.61-.83-.61-1.39V3.2c0-.56.25-1.06.61-1.39z"/><path fill="#34A853" d="M17.22 8.58L13.79 12l3.43 3.42 3.86-2.23c.8-.46.8-1.92 0-2.38l-3.86-2.23z"/><path fill="#EA4335" d="M3.61 1.81l10.18 10.19 3.43-3.42L5.8.44C4.78-.15 3.99.37 3.61 1.81z"/><path fill="#FBBC05" d="M13.79 12L3.61 22.19c.38 1.44 1.17 1.96 2.19 1.37l11.42-6.61L13.79 12z"/></svg>`,
    hati: `<svg class="ik-hati" viewBox="0 0 24 24" aria-hidden="true" focusable="false"><path fill="currentColor" d="M12 20.7s-7.6-4.6-9.7-9.3C.8 8 3 4.2 6.8 4.2c2.2 0 3.7 1.2 5.2 3 1.5-1.8 3-3 5.2-3 3.8 0 6 3.8 4.5 7.2-2.1 4.7-9.7 9.3-9.7 9.3z"/></svg>`,
    perisai: `<svg class="ik-perisai" viewBox="0 0 24 24" aria-hidden="true" focusable="false"><path fill="currentColor" d="M12 2 4.5 4.8v6.1c0 4.9 3.2 9.3 7.5 10.9 4.3-1.6 7.5-6 7.5-10.9V4.8z"/><path d="m8.6 12 2.4 2.4 4.6-4.8" fill="none" stroke="#fff" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
    bintang: `<svg class="ik-label" viewBox="0 0 24 24" aria-hidden="true" focusable="false"><circle cx="12" cy="12" r="9" fill="none" stroke="currentColor" stroke-width="2"/><path d="m8.2 12.2 2.6 2.6 5-5.4" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
    lapis: `<svg class="ik-label" viewBox="0 0 24 24" aria-hidden="true" focusable="false"><circle cx="12" cy="12" r="9" fill="none" stroke="currentColor" stroke-width="2"/><path d="M12 7.5v9M7.5 12h9" stroke="currentColor" stroke-width="2" stroke-linecap="round"/><circle cx="12" cy="12" r="3.2" fill="none" stroke="currentColor" stroke-width="2"/></svg>`,
    cek: `<svg class="ik-cek" viewBox="0 0 24 24" aria-hidden="true" focusable="false"><circle cx="12" cy="12" r="11" fill="currentColor"/><path d="m7.3 12.3 3.1 3.1 6.3-6.6" fill="none" stroke="#fff" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
    kanan: `<svg viewBox="0 0 24 24" aria-hidden="true" focusable="false"><path d="m9.5 6 6 6-6 6" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
    panahKanan: `<svg viewBox="0 0 24 24" aria-hidden="true" focusable="false"><path d="M5 12h14m-6-6 6 6-6 6" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
    alir: `<svg viewBox="0 0 30 12" aria-hidden="true" focusable="false"><path d="M1 6h26m-5-4.5L27 6l-5 4.5" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
    duaArah: `<svg viewBox="0 0 30 12" aria-hidden="true" focusable="false"><path d="M2 6h26M7 1.5 2 6l5 4.5M23 1.5 28 6l-5 4.5" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
    kilat: `<svg viewBox="0 0 24 24" aria-hidden="true" focusable="false"><path fill="currentColor" d="M13.5 2 4.5 13.5h6.5L9.5 22l9-11.5H12z"/></svg>`,
    gir: `<svg viewBox="0 0 24 24" aria-hidden="true" focusable="false"><path fill="currentColor" d="M19.14 12.94c.04-.3.06-.61.06-.94 0-.32-.02-.64-.07-.94l2.03-1.58a.49.49 0 0 0 .12-.61l-1.92-3.32a.49.49 0 0 0-.59-.22l-2.39.96c-.5-.38-1.03-.7-1.62-.94l-.36-2.54a.48.48 0 0 0-.48-.41h-3.84a.47.47 0 0 0-.47.41l-.36 2.54c-.59.24-1.13.57-1.62.94l-2.39-.96a.48.48 0 0 0-.59.22L2.74 8.87c-.12.21-.08.47.12.61l2.03 1.58c-.05.3-.09.63-.09.94s.02.64.07.94l-2.03 1.58a.49.49 0 0 0-.12.61l1.92 3.32c.12.22.37.29.59.22l2.39-.96c.5.38 1.03.7 1.62.94l.36 2.54c.05.24.24.41.48.41h3.84c.24 0 .44-.17.47-.41l.36-2.54c.59-.24 1.13-.56 1.62-.94l2.39.96c.22.08.47 0 .59-.22l1.92-3.32a.49.49 0 0 0-.12-.61zM12 15.6A3.6 3.6 0 1 1 12 8.4a3.6 3.6 0 0 1 0 7.2z"/></svg>`,
    android: `<svg viewBox="0 0 24 24" aria-hidden="true" focusable="false"><path fill="#3ddc84" d="M6.2 9.6a5.8 5.8 0 0 1 11.6 0zM6.2 10.4h11.6v7.3c0 .8-.7 1.5-1.5 1.5h-.9v2.6a1.2 1.2 0 0 1-2.4 0v-2.6h-2v2.6a1.2 1.2 0 0 1-2.4 0v-2.6h-.9c-.8 0-1.5-.7-1.5-1.5zM3.1 11.5a1.2 1.2 0 0 1 2.4 0v4.9a1.2 1.2 0 0 1-2.4 0zM18.5 11.5a1.2 1.2 0 0 1 2.4 0v4.9a1.2 1.2 0 0 1-2.4 0z"/><path d="m8.3 3.6 1.1 1.9M15.7 3.6l-1.1 1.9" stroke="#3ddc84" stroke-width="1" stroke-linecap="round"/><circle cx="9.6" cy="7.4" r=".75" fill="#fff"/><circle cx="14.4" cy="7.4" r=".75" fill="#fff"/></svg>`,
};

// Logo teknologi (lencana "dibangun dengan").
function logoTek(nama) {
    switch (nama) {
        case "kotlin": {
            const g = grad(["#e44857", "#c711e1", "#7f52ff"], 1, 1);
            return svg("0 0 24 24", "ik-tek", `<path d="M2 2h20L12 12l10 10H2z" fill="${g.url}"/>`, g.def);
        }
        case "cpp":
            return svg("0 0 24 24", "ik-tek", `<path d="M12 1.5 21.5 7v10L12 22.5 2.5 17V7z" fill="#00599c"/><path d="M12 1.5 21.5 7 12 12.2 2.5 7z" fill="#659ad2"/><path d="M15.4 9.4a4.3 4.3 0 1 0 0 5.2" fill="none" stroke="#fff" stroke-width="2.1" stroke-linecap="round"/>`);
        case "pdfium":
            return svg("0 0 24 24", "ik-tek", `<rect x="2.5" y="2.5" width="19" height="19" rx="5" fill="#1f2937"/><path d="M8 6.5h5.5L16.5 9.5V17a.8.8 0 0 1-.8.8H8a.8.8 0 0 1-.8-.8V7.3A.8.8 0 0 1 8 6.5z" fill="none" stroke="#fff" stroke-width="1.5"/><path d="M9.6 12.2h4.8M9.6 15h3.2" stroke="#fff" stroke-width="1.4" stroke-linecap="round"/>`);
        case "qpdf":
            return svg("0 0 24 24", "ik-tek", `<circle cx="12" cy="12" r="10" fill="#334155"/><circle cx="11.3" cy="11.3" r="4.2" fill="none" stroke="#fff" stroke-width="1.9"/><path d="m14.3 14.3 3.2 3.2" stroke="#fff" stroke-width="2" stroke-linecap="round"/>`);
        case "mlkit": {
            const g = grad(["#4f8bff", "#1a56db"], 1, 1);
            return svg("0 0 24 24", "ik-tek", `<path d="M2 20 8.2 4h3L5.2 20z" fill="${g.url}"/><path d="M8.6 20 14.8 4h3L11.8 20z" fill="${g.url}"/><path d="M15.2 20 18.5 11.5 22 20z" fill="#2fd0b4"/>`, g.def);
        }
    }
    return "";
}

// Bintang empat sudut untuk hiasan.
const BINTANG = `<svg viewBox="0 0 24 24" aria-hidden="true" focusable="false"><path fill="currentColor" d="M12 0c.9 7.4 4.6 11.1 12 12-7.4.9-11.1 4.6-12 12-.9-7.4-4.6-11.1-12-12C7.4 11.1 11.1 7.4 12 0z"/></svg>`;


// Tanda situs = petir putih di ubin biru (mengikuti mockup beranda). Ikon app,
// favicon, dan gambar OG tetap ikon asli.
function logoTanda(cls) {
    const g = grad(["#4a86ff", "#0b4cf6"], 0.7, 1);
    return svg("0 0 28 28", cls, `<rect x="1" y="1" width="26" height="26" rx="7" fill="${g.url}"/><rect x="1.5" y="1.5" width="25" height="25" rx="6.5" fill="none" stroke="#fff" stroke-opacity=".35"/><path d="M15.6 5.2 8.4 15.3h5l-1.2 7.5 7.6-10.4h-5.1z" fill="#fff"/>`, g.def);
}

// Ikon kartu "Alat PDF" di ubin biru muda.
function ubinAlat(nama) {
    const isi = {
        pisah: `<path d="M8 4.5h6l3.5 3.5v3" fill="none" stroke="#3b82f6" stroke-width="1.6" stroke-linejoin="round"/><path d="M8 4.5v6.5" stroke="#3b82f6" stroke-width="1.6"/><path d="M6 13.2h12" stroke="#22c55e" stroke-width="1.8" stroke-linecap="round"/><path d="M8 15.6v3.9h9.5v-3.9" fill="#bcd5ff" stroke="#3b82f6" stroke-width="1.6" stroke-linejoin="round"/>`,
        word: `<path d="M7 4.5h7l3.5 3.5V17H7z" fill="#bcd5ff" stroke="#2563eb" stroke-width="1.5" stroke-linejoin="round"/><path d="M12.3 8.5v5.4m-2.3-2.3 2.3 2.3 2.3-2.3" fill="none" stroke="#2563eb" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"/><path d="M5.5 19.5h13" stroke="#2563eb" stroke-width="1.8" stroke-linecap="round"/>`,
        atur: `<path d="M9 4h7.5v12H9z" fill="#dbe8ff" stroke="#3b82f6" stroke-width="1.4" stroke-linejoin="round"/><path d="M6.5 7.5H14v12H6.5z" fill="#bcd5ff" stroke="#2563eb" stroke-width="1.5" stroke-linejoin="round"/><path d="M8.6 11h3.4M8.6 14h3.4" stroke="#2563eb" stroke-width="1.3" stroke-linecap="round"/>`,
        kunci: `<path d="M6.5 4.5h7l3.5 3.5v11.5H6.5z" fill="#bcd5ff" stroke="#3b82f6" stroke-width="1.5" stroke-linejoin="round"/><path d="M10.3 12.6v-1.3a1.7 1.7 0 0 1 3.4 0v1.3" fill="none" stroke="#2563eb" stroke-width="1.3"/><rect x="9.3" y="12.4" width="5.4" height="4.2" rx="1" fill="#2563eb"/>`,
    }[nama];
    return `<span class="ubin">${svg("0 0 24 24", "ik-alat", isi)}</span>`;
}

function chrome({ code, page, rel, main, bodyClass }) {
    const t = locales[code].t;
    const home = hrefTo(code, page, code, "home");
    const anchor = page === "home" ? "" : home;
    const langs = Object.keys(locales)
        .map((c) => {
            const cur = c === code ? ' aria-current="true"' : "";
            return `<a href="${hrefTo(code, page, c, page)}" hreflang="${locales[c].htmlLang}" lang="${locales[c].htmlLang}"${cur}>${locales[c].short}</a>`;
        })
        .join("");

    const navLinks = [
        [page === "home" ? "#beranda" : home, t.nav.home, page === "home"],
        [`${anchor}#fitur-utama`, t.nav.features],
        [`${anchor}#teknologi`, t.nav.tech],
        [`${anchor}#tentang`, t.nav.about],
    ]
        .map(([href, label, cur]) => `<a href="${href}"${cur ? ' aria-current="page"' : ""}>${esc(label)}</a>`)
        .join("");

    const footerNav = ["privacy", "terms", "help"]
        .map((p) => `<a href="${hrefTo(code, page, code, p)}">${esc(t.nav[p])}</a>`)
        .join("");

    // Tanpa tautan Saweria, tombol Donasi menuju blok penutup beranda.
    const donasi = saweriaUrl
        ? `<a class="tombol-donasi" href="${esc(saweriaUrl)}" rel="noopener external">${ICON.hati}<span>${esc(t.nav.donate)}</span></a>`
        : `<a class="tombol-donasi" href="${anchor}#tentang">${ICON.hati}<span>${esc(t.nav.donate)}</span></a>`;

    return `
<body class="${bodyClass}">
<a class="lewati" href="#isi">${esc(t.skip)}</a>
<header class="kepala">
  <div class="kepala-dalam wadah">
    <a class="merek" href="${home}">${logoTanda("logo")}<span>${esc(appName)}</span></a>
    <nav class="nav-utama">${navLinks}</nav>
    ${donasi}
  </div>
</header>
<main id="isi">
${main}
</main>
<footer class="kaki wadah">
  <span>© ${YEAR} ${esc(company)}</span>
  <nav>${footerNav}</nav>
  <nav class="bahasa" aria-label="${esc(t.langLabel)}">${langs}</nav>
</footer>
</body>
</html>
`;
}

function homeMain(code, rel) {
    const t = locales[code].t;
    const h = t.home;

    // Sebelum ada playUrl, tombol menuju halaman Play paket ini (aktif begitu app terbit).
    const playHref = playUrl || `https://play.google.com/store/apps/details?id=${data.packageId}`;
    const play = (cls) =>
        `<a class="${cls}" href="${esc(playHref)}" rel="noopener external">${ICON.play}<span>${esc(h.playBtn)}</span></a>`;

    const featureIcons = h.featureIcons
        .map((f) => `<li>${IKON_FITUR[f.icon]()}<span>${esc(f.label)}</span></li>`)
        .join("");
    const featureList = h.featureList.map((f) => `<li>${ICON.cek}<span>${esc(f)}</span></li>`).join("");
    const toolItems = h.toolItems.map((i) => `<li>${ubinAlat(i.icon)}<span>${esc(i.label)}</span></li>`).join("");
    const tek = [["kotlin", "Kotlin"], ["cpp", "C++"], ["pdfium", "PDFium"], ["qpdf", "qpdf"], ["mlkit", "ML Kit"]]
        .map(([k, n]) => `<li>${logoTek(k)}<span>${n}</span></li>`)
        .join("");

    // --- Pahlawan: semua koordinat di bawah = piksel mockup 1024 px (lihat site.css).
    const latarG = grad(["#d4e6fe", "#dfecfe", "#e4effe"]);
    const gelG = grad(["#c3dcfd", "#d3e5fe"], 1, 0.4);
    const pitaBlkG = grad(["#c9dcff", "#8fb5ff", "#a9c6ff"], 1, 0.3);
    const pitaDpnG = grad(["#c4dbff", "#7eaaff", "#4a82ff", "#7aa6ff"], 1, -0.2);
    const kilatG = grad(["#a9c8ff", "#5d93fd"], 0.4, 1);
    const kilatCtaG = grad(["#d5e6ff", "#7fb0ff", "#2f6bff"], 0.5, 1);

    const navHp = [
        ["baca", h.navRead, `<path d="M3.5 5.5c2.8-.9 5.6-.6 8.5 1.4v13c-2.9-2-5.7-2.3-8.5-1.4z" fill="#3b82f6" stroke="#cfe0ff"/><path d="M20.5 5.5c-2.8-.9-5.6-.6-8.5 1.4v13c2.9-2 5.7-2.3 8.5-1.4z" fill="#e8f0ff" stroke="#cfe0ff"/>`],
        ["sunting", h.navEdit, `<path d="M5 19l1-4.2L16.3 4.5a2 2 0 0 1 2.8 2.8L8.8 17.6z" fill="#3b82f6" stroke="#9cc0ff"/><path d="M4 21h8" stroke="#9cc0ff"/>`],
        ["alat", h.navTools, `<rect x="4.5" y="9" width="15" height="11" rx="1.6"/><path d="M4 9h16v-3H4zM12 6v14M12 6c-1-2.6-4.6-3-4.6-.8C7.4 6 9 6 12 6zm0 0c1-2.6 4.6-3 4.6-.8 0 .8-1.6.8-4.6.8z"/>`],
        ["lainnya", h.navMore, `<path d="M8 4v7M5 7.5h6M16 4c0 3-2 4.5-3.5 5M14 6h6M17 6v6c0 2 1 3 3 3M6 14c2 0 3 1 3 3s-1.5 3-3 3M13 15l4 5"/>`],
    ]
        .map(([k, label, d], i) => `<span class="hp-tab${i < 2 ? " biru" : ""}"><svg viewBox="0 0 24 24" aria-hidden="true" focusable="false">${d}</svg>${esc(label)}</span>`)
        .join("");

    const alatTablet = [
        `<rect x="5" y="4" width="14" height="16" rx="2" fill="none" stroke="#e2e8f0" stroke-width="1.6"/><path d="M9 8.5h6M12 8.5v8" stroke="#e2e8f0" stroke-width="1.6" stroke-linecap="round"/>`,
        `<rect x="5" y="4.5" width="14" height="15" rx="2" fill="#2b3550"/><path d="m8 16 2.4-.6 6-6-1.8-1.8-6 6z" fill="#facc15"/><path d="M6.5 18h7" stroke="#facc15" stroke-width="1.6" stroke-linecap="round"/>`,
        `<path d="m5.5 17 3.2-.9 8.6-8.6a2 2 0 0 0-2.8-2.8L5.9 13.3z" fill="#5eead4"/><path d="M14.5 4.7l2.8 2.8" stroke="#0f766e" stroke-width="1.2"/><path d="M4.5 20h8" stroke="#93c5fd" stroke-width="1.8" stroke-linecap="round"/>`,
        `<path d="m5.5 17 3.2-.9 8.6-8.6a2 2 0 0 0-2.8-2.8L5.9 13.3z" fill="url(#tbPena)"/><path d="M4.5 20h8" stroke="#fb7185" stroke-width="1.8" stroke-linecap="round"/>`,
        `<path d="m5.5 18.5 1-4 9.4-9.4 3 3-9.4 9.4z" fill="none" stroke="#f1f5f9" stroke-width="1.6" stroke-linejoin="round"/><path d="M14 7l3 3" stroke="#f1f5f9" stroke-width="1.6"/>`,
        `<rect x="4.5" y="4.5" width="15" height="15" rx="2.5" fill="none" stroke="#f1f5f9" stroke-width="1.6"/><path d="M8 16l8-8M8 11V16h5M16 13V8h-5" fill="none" stroke="#f1f5f9" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"/>`,
    ]
        .map((d, i) => `<span><svg viewBox="0 0 24 24" aria-hidden="true" focusable="false">${i === 3 ? `<defs><linearGradient id="tbPena" x1="0" y1="1" x2="1" y2="0"><stop offset="0" stop-color="#f97316"/><stop offset="1" stop-color="#ec4899"/></linearGradient></defs>` : ""}${d}</svg></span>`)
        .join("");

    const halaman = (cls, n) => `<div class="${cls}">${"<i></i>".repeat(n)}</div>`;

    // Arus kilat di belakang blok penutup: jalur samar dari petir (kiri) ke
    // dokumen (kanan), tiap siklus satu denyut cahaya merambat di atasnya.
    // pathLength=100 supaya panjang denyut sama walau kartu meregang.
    const arus = [
        "M150 120C320 10 640 0 800 110",
        "M150 140C330 250 620 250 800 150",
        "M150 130C380 100 560 170 800 128",
    ]
        .map((d, i) => `<path class="arus-jalur" d="${d}" pathLength="100"/><path class="arus-cahaya a-${i + 1}" d="${d}" pathLength="100"/><path class="arus-inti a-${i + 1}" d="${d}" pathLength="100"/>`)
        .join("");

    return `
<section class="pahlawan-luar" id="beranda">
  <svg class="latar-pahlawan" viewBox="0 0 1024 540" preserveAspectRatio="xMidYMid slice" aria-hidden="true" focusable="false">
    <defs>${latarG.def}${gelG.def}<filter id="lembut" x="-20%" y="-20%" width="140%" height="140%"><feGaussianBlur stdDeviation="14"/></filter><filter id="lembut2" x="-20%" y="-20%" width="140%" height="140%"><feGaussianBlur stdDeviation="5"/></filter></defs>
    <rect width="1024" height="540" fill="${latarG.url}"/>
    <path d="M-40 350C120 330 300 390 470 500L470 560H-40z" fill="${gelG.url}" filter="url(#lembut)"/>
    <path d="M-60 395C140 372 330 420 500 520" fill="none" stroke="#f6faff" stroke-width="46" opacity=".75" filter="url(#lembut)"/>
    <path d="M560 560C740 520 900 450 1080 350" fill="none" stroke="#f6faff" stroke-width="60" opacity=".8" filter="url(#lembut)"/>
    <path d="M600 520C760 490 900 430 1060 330" fill="none" stroke="#ffffff" stroke-width="2" opacity=".7" filter="url(#lembut2)"/>
    <path d="M-60 372C150 350 340 400 520 500" fill="none" stroke="#ffffff" stroke-width="2" opacity=".6" filter="url(#lembut2)"/>
    <path d="M880 40C940 70 990 130 1040 120M900 20C960 60 1000 90 1040 80" fill="none" stroke="#ffffff" stroke-width="10" opacity=".55" filter="url(#lembut2)"/>
  </svg>
  <div class="pahlawan wadah">
    <div class="teks">
      <p class="lencana">${ICON.perisai}<span>${esc(h.badgeText)}</span></p>
      <h1>${esc(appName)}</h1>
      <p class="pembuka">${br(h.heroLead)}</p>
      <div class="aksi">
        ${play("tombol-play")}
        <a class="tombol-bulat" href="#fitur-utama" aria-label="${esc(h.learnMore)}">${ICON.kanan}</a>
      </div>
    </div>
    <div class="panggung-bingkai" aria-hidden="true">
      <div class="panggung">
        <svg class="pita pita-belakang" viewBox="486 70 540 470" aria-hidden="true" focusable="false">
          <defs>${pitaBlkG.def}</defs>
          <path d="M560 374C566 340 572 302 578 280L652 286L656 346C620 353 590 363 560 374z" fill="${pitaBlkG.url}" opacity=".6"/>
          <path d="M506 332C530 312 552 292 578 280L590 288C566 300 540 318 516 338z" fill="${pitaBlkG.url}" opacity=".35"/>
          <path d="M652 286C750 250 870 200 1034 76L1034 124C900 190 780 250 656 322z" fill="${pitaBlkG.url}" opacity=".5"/>
          <path d="M578 280L652 286C750 250 870 200 1034 76" fill="none" stroke="#ffffff" stroke-width="1.6" opacity=".75"/>
        </svg>
        ${svg("0 0 46 57", "kilat-hias", `<path d="M27 0 2 33h17L13 57 44 20H26z" fill="${kilatG.url}"/>`, kilatG.def)}
        <span class="bintang b1">${BINTANG}</span>
        <span class="bintang b2">${BINTANG}</span>
        <span class="bintang b3">${BINTANG}</span>
        <div class="kaca-hero"><span class="kaca-belakang"></span><div class="kaca-depan"><i></i><i></i><i></i><i></i></div></div>
        <div class="hp">
          <span class="hp-sisi"></span>
          <div class="hp-badan">
            <div class="hp-layar">
              <div class="hp-status"><span class="hp-panah">➤</span><span class="hp-pulau"><b></b></span><span class="hp-sinyal"><i></i><i></i><i></i><b></b></span></div>
              <span class="hp-judul-teks">${esc(appName)}</span><svg class="hp-segar" viewBox="0 0 24 24" aria-hidden="true" focusable="false"><path d="M18.5 9A7 7 0 1 0 19 13.5M19 4.5V9h-4.5" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"/><circle cx="12" cy="12" r="2.2" fill="none" stroke="currentColor" stroke-width="1.6"/></svg>
              <div class="hp-dok">
                <span class="hp-bilah"></span>
                <div class="hp-atas">
                  <div class="hp-gambar"><svg viewBox="0 0 80 64" preserveAspectRatio="none" aria-hidden="true" focusable="false"><circle cx="54" cy="20" r="8" fill="#2f6df6"/><path d="M6 60 28 30l14 16 9-9 23 23z" fill="#3b78f2"/></svg></div>
                  ${halaman("hp-garis-kanan", 5)}
                </div>
                ${halaman("hp-garis", 3)}
              </div>
              <div class="hp-tabs">${navHp}</div>
            </div>
          </div>
        </div>
        <div class="lencana-pdf"><span>PDF</span></div>
        <svg class="pita pita-depan" viewBox="486 70 540 470" aria-hidden="true" focusable="false">
          <defs>${pitaDpnG.def}</defs>
          <path d="M965 250C948 278 905 298 850 312C800 324 720 336 640 347C595 353 560 356 540 357Q512 366 526 388C545 386 570 375 600 368C640 362 700 352 760 345C810 339 850 331 880 324C915 315 945 305 968 292z" fill="${pitaDpnG.url}" opacity=".85"/>
          <path d="M965 250C948 278 905 298 850 312C800 324 720 336 640 347C595 353 560 356 540 357" fill="none" stroke="#eef5ff" stroke-width="1.6" opacity=".9"/>
          <path d="M540 357Q512 366 526 388C540 387 552 383 566 377C552 372 544 366 540 357z" fill="#2457ea" opacity=".9"/>
        </svg>
      </div>
    </div>
  </div>
</section>

<section class="ikon-luar" id="fitur">
  <ul class="ikon-baris wadah">${featureIcons}</ul>
</section>

<section class="fitur-utama wadah" id="fitur-utama">
  <div class="fitur-teks">
    <p class="label">${ICON.bintang}<span>${esc(h.featSectionLabel)}</span></p>
    <h2>${br(h.featTitle)}</h2>
    <p class="deskripsi">${br(h.featDesc)}</p>
    <ul class="cek">${featureList}</ul>
  </div>
  <div class="pameran-bingkai" aria-hidden="true">
    <div class="pameran">
      <span class="pecah p1"></span><span class="pecah p2"></span><span class="pecah p3"></span>
      <div class="kartu-terjemah">
        <p class="kartu-judul">${esc(h.translateTitle)}</p>
        <div class="tj-bahasa"><span>Indonesia</span>${ICON.panahKanan}<span>English</span></div>
        <span class="tj-tombol">${esc(h.translateBtn)}</span>
        <div class="tj-hasil"><i></i><i></i><i></i><i></i></div>
      </div>
      <div class="kartu-alat">
        <p class="kartu-judul">${esc(h.toolsTitle)}</p>
        <ul>${toolItems}</ul>
      </div>
      <div class="tablet">
        <div class="tablet-layar">
          <div class="tb-status"><span class="tb-kiri"></span><span class="tb-kanan"></span></div>
          <div class="tb-halaman">
            <i></i><i></i><i></i><i></i><i></i>
            <div class="tb-pilih"><b class="pg pg-a"></b><i></i><i></i><b class="pg pg-b"></b></div>
            <i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i>
          </div>
        </div>
      </div>
      ${halaman("mini m1", 5)}
      ${halaman("mini m2", 5)}
      <div class="tb-alat">${alatTablet}</div>
    </div>
  </div>
</section>

<section class="arsi-luar" id="teknologi">
  <div class="arsi wadah-lebar">
    <div class="arsi-teks">
      <p class="label">${ICON.lapis}<span>${esc(h.techSectionLabel)}</span></p>
      <h2>${br(h.techTitle)}</h2>
      <p class="deskripsi">${br(h.techDesc)}</p>
      <ul class="teknologi">${tek}</ul>
    </div>
    <div class="diagram">
      <ul class="dg-masuk"><li>${esc(h.archInput)}</li><li>${esc(h.archData)}</li><li>${esc(h.archTools)}</li></ul>
      <div class="dg-panah dg-panah-masuk"><span>${ICON.alir}</span><span>${ICON.alir}</span><span>${ICON.alir}</span></div>
      <div class="dg-kotak">
        <p class="dg-judul">${logoTanda("logo")}<span>${esc(appName)}</span></p>
        <div class="dg-inti">
          <div class="dg-node">${ICON.android}<strong>:app</strong><small>${esc(h.archAppDesc)}<br>(Jetpack Compose)</small></div>
          <span class="dg-antar">${ICON.duaArah}</span>
          <div class="dg-node dg-mesin">${ICON.gir}<strong>:engine</strong><small>${esc(h.archEngineDesc)}<br>(${esc(h.archIsolated)})</small></div>
        </div>
      </div>
      <div class="dg-panah dg-panah-luar"><span>${ICON.duaArah}</span><span>${ICON.duaArah}</span><span>${ICON.duaArah}</span></div>
      <ul class="dg-luar"><li>PDFium + qpdf</li><li>ML Kit</li><li>Play Billing <br>(${esc(h.archDonation)})</li></ul>
    </div>
  </div>
</section>

<section class="ajakan-luar" id="tentang">
  <div class="ajakan wadah-lebar">
    <div class="ajakan-latar" aria-hidden="true">
      <span class="aurora au-1"></span><span class="aurora au-2"></span><span class="aurora au-3"></span>
      <span class="kisi"></span>
      <div class="terbang">${"<i><b></b><b></b><b></b></i>".repeat(9)}</div>
      <svg class="arus" viewBox="0 0 1000 250" preserveAspectRatio="none" aria-hidden="true" focusable="false">${arus}</svg>
      <span class="kilasan"></span>
    </div>
    <div class="ajakan-seni" aria-hidden="true">
      <div class="orbit-bungkus"><svg class="orbit" viewBox="0 0 220 132" aria-hidden="true" focusable="false"><ellipse cx="110" cy="66" rx="104" ry="30" fill="none" stroke="#cfe0ff" stroke-width="2.4" opacity=".85"/><ellipse cx="110" cy="66" rx="104" ry="30" fill="none" stroke="#6ea0ff" stroke-width="9" opacity=".18"/><ellipse class="orbit-kilau" cx="110" cy="66" rx="104" ry="30" pathLength="100"/></svg><span class="orbit-pusat"><span class="putar e-blk"><i class="elektron"></i></span><span class="putar e-blk e-2"><i class="elektron"></i></span></span></div>
      <span class="kejut"></span><span class="kejut k-2"></span>
      ${svg("0 0 80 106", "kilat-besar", `<path d="M50 0 4 60h30l-8 46L76 40H44z" fill="${kilatCtaG.url}"/><path d="M50 0 4 60h12L44 14z" fill="#fff" opacity=".55"/><path d="M34 60 26 106 44 76z" fill="#fff" opacity=".18"/>`, kilatCtaG.def)}
      <div class="orbit-bungkus orbit-depan"><span class="orbit-pusat"><span class="putar e-dpn"><i class="elektron"></i></span><span class="putar e-dpn e-2"><i class="elektron"></i></span></span></div>
      <span class="bintang c1">${BINTANG}</span>
      <span class="bintang c2">${BINTANG}</span>
      <span class="bintang c3">${BINTANG}</span>
      <span class="bintang c4">${BINTANG}</span>
    </div>
    <div class="ajakan-teks">
      <div class="ajakan-judul"><h2>${esc(appName)}</h2><span class="pil-versi">${esc(h.versionPill)}</span></div>
      <p>${br(h.footerDesc)}</p>
      <div class="aksi">
        ${play("tombol-play")}
        <a class="tombol-garis" href="${hrefTo(code, "home", code, "help")}"><span>${esc(h.learnMoreBtn)}</span>${ICON.panahKanan}</a>
      </div>
    </div>
    <div class="ajakan-kertas" aria-hidden="true">
      <svg class="orbit orbit-kanan" viewBox="0 0 300 110" aria-hidden="true" focusable="false"><ellipse cx="150" cy="55" rx="144" ry="34" fill="none" stroke="#5f95ff" stroke-width="9" opacity=".25"/><ellipse cx="150" cy="55" rx="144" ry="34" fill="none" stroke="#a9c8ff" stroke-width="2.2" opacity=".9"/><ellipse class="orbit-kilau" cx="150" cy="55" rx="144" ry="34" pathLength="100"/></svg>
      ${halaman("kaca kaca-b", 6)}
      ${halaman("kaca kaca-a", 7)}
      <span class="tag-pdf">PDF</span>
      <svg class="orbit orbit-kanan-depan" viewBox="0 0 300 110" aria-hidden="true" focusable="false"><path d="M6 55A144 34 0 0 0 294 55" fill="none" stroke="#a9c8ff" stroke-width="2.2" opacity=".9"/><path d="M6 55A144 34 0 0 0 294 55" fill="none" stroke="#5f95ff" stroke-width="9" opacity=".25"/></svg>
    </div>
  </div>
</section>`;
}

function docMain(code, page) {
    const t = locales[code].t;
    const d = t[page];
    const contact = email
        ? `<a href="mailto:${esc(email)}">${esc(email)}</a>`
        : esc(t.contactPending);
    const body = d.sections
        .map((s) => `<h2>${esc(s.h)}</h2>\n${s.p.map((p) => `<p>${esc(p)}</p>`).join("\n")}`)
        .join("\n");
    return `<article class="dokumen wadah">
<h1>${esc(d.title)}</h1>
<p class="tanggal">${esc(t.updatedLabel)} ${esc(t.dateFormat)}</p>
${body}
<h2>${esc(t.contactLabel)}</h2>
<p>${contact}</p>
</article>`;
}

let written = 0;
for (const code of Object.keys(locales)) {
    const t = locales[code].t;
    for (const page of PAGES) {
        const rel = relFrom(code, page);
        const abs = urlOf(code, page);
        const meta = page === "home" ? t.home : t[page];
        const title = page === "home" ? meta.title : `${meta.title} — ${appName}`;
        const main = page === "home" ? homeMain(code, rel) : docMain(code, page);
        const html = head({ code, page, title, desc: meta.desc, rel, abs }) +
            chrome({ code, page, rel, main, bodyClass: page === "home" ? "beranda" : "halaman" });
        const dir = join(PUBLIC, ...segments(code, page));
        mkdirSync(dir, { recursive: true });
        writeFileSync(join(dir, "index.html"), html);
        written++;
    }
}

// --- 404: path absolut, bahasa bawaan, tautan ke semua beranda.
{
    const t = locales[defaultLocale].t;
    const homes = Object.keys(locales)
        .map((c) => `<a href="/${locales[c].path ? locales[c].path + "/" : ""}" lang="${locales[c].htmlLang}">${esc(locales[c].t.notFoundBack)}</a>`)
        .join(" · ");
    const html = `<!doctype html>
<html lang="${locales[defaultLocale].htmlLang}">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${esc(t.notFoundTitle)} — ${esc(appName)}</title>
<meta name="robots" content="noindex">
<meta name="color-scheme" content="light">
<link rel="icon" href="/favicon.svg" type="image/svg+xml">
<link rel="stylesheet" href="/assets/${cssName}">
</head>
<body class="halaman">
<main id="isi" class="hilang wadah">
<p class="alis">404</p>
<h1>${esc(t.notFoundTitle)}</h1>
<p class="pembuka">${esc(t.notFoundBody)}</p>
<p>${homes}</p>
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

if (!existsSync(join(PUBLIC, "img", "logo.svg"))) {
    console.warn("peringatan: public/img/logo.svg belum ada — jalankan branding/sumber/ekspor.ps1");
}
console.log(`${written} halaman + 404, CSS ${cssName}`);
