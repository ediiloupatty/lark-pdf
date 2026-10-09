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
<meta name="color-scheme" content="light dark">
<meta name="theme-color" content="#FBFAF8" media="(prefers-color-scheme: light)">
<meta name="theme-color" content="#111214" media="(prefers-color-scheme: dark)">
<link rel="icon" href="${rel}favicon.svg" type="image/svg+xml">
<link rel="icon" href="${rel}favicon-32.png" sizes="32x32" type="image/png">
<link rel="apple-touch-icon" href="${rel}apple-touch-icon.png">
<link rel="preload" href="${rel}fonts/PlusJakartaSans-variable-latin.woff2" as="font" type="font/woff2" crossorigin>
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

function chrome({ code, page, rel, main, bodyClass }) {
    const t = locales[code].t;
    const langs = Object.keys(locales)
        .map((c) => {
            const cur = c === code ? ' aria-current="true"' : "";
            return `<a href="${hrefTo(code, page, c, page)}" hreflang="${locales[c].htmlLang}" lang="${locales[c].htmlLang}"${cur}>${locales[c].short}</a>`;
        })
        .join("");
    const nav = ["privacy", "terms", "help"]
        .map((p) => `<a href="${hrefTo(code, page, code, p)}">${esc(t.nav[p])}</a>`)
        .join("");
    return `
<body class="${bodyClass}">
<a class="lewati" href="#isi">${esc(t.skip)}</a>
<header class="kepala">
  <a class="merek" href="${hrefTo(code, page, code, "home")}"><img src="${rel}favicon.svg" alt="" width="28" height="28"><span>${esc(appName)}</span></a>
  <nav class="bahasa" aria-label="${esc(t.langLabel)}">${langs}</nav>
</header>
<main id="isi">
${main}
</main>
<footer class="kaki">
  <span>© ${YEAR} ${esc(company)}</span>
  <nav>${nav}</nav>
</footer>
</body>
</html>
`;
}

function homeMain(code, rel) {
    const t = locales[code].t;
    const h = t.home;
    const cta = playUrl
        ? `<a class="play" href="${esc(playUrl)}"><img src="${rel}img/badges/${code}.png" alt="${esc(h.playAlt)}" height="56"></a>`
        : `<span class="segera">${esc(h.soon)}</span>`;
    // Donasi luar Play hanya di beranda: halaman yang ditautkan app (privasi,
    // bantuan) tak boleh memuat metode bayar lain (kebijakan pembayaran Play).
    const dukung = saweriaUrl
        ? `
<section class="bagian">
  <h2 class="label">${esc(h.donateLabel)}</h2>
  <p class="besar">${esc(h.donate)} <a href="${esc(saweriaUrl)}" rel="noopener external">${esc(h.donateLink)}</a></p>
</section>`
        : "";
    return `<section class="pahlawan">
  <div class="teks">
    <p class="alis">${esc(h.eyebrow)}</p>
    <h1>${esc(appName)}<span>${esc(appTagline)}</span></h1>
    <p class="pembuka">${esc(h.lead)}</p>
    <div class="aksi">${cta}<a href="${hrefTo(code, "home", code, "privacy")}">${esc(h.privacyLink)}</a></div>
  </div>
  <div class="ikon"><img src="${rel}img/logo.svg" alt="${esc(h.iconAlt)}" width="320" height="320"></div>
</section>
<section class="bagian">
  <h2 class="label">${esc(h.whyLabel)}</h2>
  <ul class="tiga">${h.why.map((w) => `<li><strong>${esc(w.k)}</strong><span>${esc(w.v)}</span></li>`).join("")}</ul>
</section>
<section class="bagian">
  <h2 class="label">${esc(h.featLabel)}</h2>
  <ul class="fitur">${h.feats.map((f) => `<li>${esc(f)}</li>`).join("")}</ul>
</section>
<section class="bagian">
  <h2 class="label">${esc(h.safeLabel)}</h2>
  <p class="besar">${esc(h.safe)}</p>
</section>${dukung}`;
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
    return `<article class="dokumen">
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
<meta name="color-scheme" content="light dark">
<link rel="icon" href="/favicon.svg" type="image/svg+xml">
<link rel="stylesheet" href="/assets/${cssName}">
</head>
<body class="halaman">
<main id="isi" class="hilang">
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

// --- Header keamanan Cloudflare Pages. Situs tanpa JavaScript sama sekali.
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
