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
<meta name="theme-color" content="#f5f7fb" media="(prefers-color-scheme: light)">
<meta name="theme-color" content="#0b0f1a" media="(prefers-color-scheme: dark)">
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
    const h = t.home;
    const langs = Object.keys(locales)
        .map((c) => {
            const cur = c === code ? ' aria-current="true"' : "";
            return `<a href="${hrefTo(code, page, c, page)}" hreflang="${locales[c].htmlLang}" lang="${locales[c].htmlLang}"${cur}>${locales[c].short}</a>`;
        })
        .join("");

    // Nav links untuk halaman beranda
    const navLinks = page === "home" ? `
      <a href="#fitur" aria-current="true">${esc(t.nav.home || "Beranda")}</a>
      <a href="#fitur-utama">${esc(t.nav.features || "Fitur")}</a>
      <a href="#teknologi">${esc(t.nav.tech || "Teknologi")}</a>
      <a href="#tentang">${esc(t.nav.about || "Tentang")}</a>
    ` : "";

    const footerNav = ["privacy", "terms", "help"]
        .map((p) => `<a href="${hrefTo(code, page, code, p)}">${esc(t.nav[p])}</a>`)
        .join("");

    // Donasi tombol
    const donasiBtn = `<a class="tombol-donasi" href="${saweriaUrl ? esc(saweriaUrl) : '#tentang'}" ${saweriaUrl ? 'rel="noopener external"' : ''}><span class="donasi-hati">♥</span> ${esc(t.nav.donate || "Donasi")}</a>`;

    return `
<body class="${bodyClass}">
<a class="lewati" href="#isi">${esc(t.skip)}</a>
<header class="kepala">
  <div class="kepala-dalam wadah">
    <a class="merek" href="${hrefTo(code, page, code, "home")}"><img src="${rel}favicon.svg" alt="" width="28" height="28"><span>${esc(appName)}</span></a>
    <nav class="nav-utama">${navLinks}</nav>
    <div class="nav-kanan">
      <nav class="bahasa" aria-label="${esc(t.langLabel)}">${langs}</nav>
      ${donasiBtn}
    </div>
  </div>
</header>
<main id="isi">
${main}
</main>
<footer class="kaki wadah">
  <span>© ${YEAR} ${esc(company)}</span>
  <nav>${footerNav}</nav>
</footer>
</body>
</html>
`;
}

function homeMain(code, rel) {
    const t = locales[code].t;
    const h = t.home;
    const playStoreSvg = `<svg class="play-svg" viewBox="0 0 24 24" width="18" height="18"><path fill="#4285F4" d="M3.61 1.81L13.79 12 3.61 22.19c-.36-.33-.61-.83-.61-1.39V3.2c0-.56.25-1.06.61-1.39z"/><path fill="#34A853" d="M17.22 8.58L13.79 12l3.43 3.42 3.86-2.23c.8-.46.8-1.92 0-2.38l-3.86-2.23z"/><path fill="#EA4335" d="M3.61 1.81l10.18 10.19 3.43-3.42L5.8.44C4.78-.15 3.99.37 3.61 1.81z"/><path fill="#FBBC05" d="M13.79 12L3.61 22.19c.38 1.44 1.17 1.96 2.19 1.37l11.42-6.61L13.79 12z"/></svg>`;
    const cta = `<a class="tombol-play" href="${playUrl ? esc(playUrl) : '#'}">${playStoreSvg}<span>${esc(h.playBtn || "Download di Play Store")}</span></a>`;

    // Fitur icons
    const featureIcons = (h.featureIcons || [
        { emoji: "📖", label: "Baca" },
        { emoji: "✏️", label: "Sunting" },
        { emoji: "🛡️", label: "Keamanan" },
        { emoji: "🔧", label: "Alat" },
        { emoji: "🔍", label: "OCR" },
        { emoji: "🌐", label: "Terjemah" },
        { emoji: "🔊", label: "TTS" },
        { emoji: "📷", label: "Pindai" }
    ]).map(f => `<div class="ikon-item"><div class="ikon-bulat">${f.emoji}</div><span>${esc(f.label)}</span></div>`).join("");

    // Daftar fitur
    const featureList = (h.featureList || [
        "Render halaman, mode baca, navigasi lengkap",
        "Sunting teks, anotasi, dan isi formulir",
        "Redaksi & lindungi PDF dengan enkripsi",
        "Konversi PDF ke Word, pisah & gabung file",
        "OCR & terjemahan on-device",
        "Baca keras (TTS) dan pindai dokumen"
    ]).map(f => `<li>${esc(f)}</li>`).join("");

    // Alat items
    const toolItems = (h.toolItems || [
        { emoji: "✂️", label: "Pisah PDF" },
        { emoji: "📄", label: "Ubah ke Word" },
        { emoji: "📑", label: "Atur Halaman" },
        { emoji: "🔒", label: "Lindungi PDF" }
    ]).map(i => `<div class="alat-item"><span class="alat-emoji">${i.emoji}</span>${esc(i.label)}</div>`).join("");

    return `
<!-- === Hero === -->
<section class="pahlawan-luar" id="beranda">
  <div class="pahlawan wadah">
    <div class="teks">
      <div class="lencana-gratis">${esc(h.badgeText || "100% Gratis • Tanpa Iklan")}</div>
      <h1>${esc(appName)}</h1>
      <p class="pembuka">${esc(h.heroLead || h.lead)}</p>
      <div class="aksi">
        ${cta}
        <a class="tombol-sekunder" href="#fitur-utama" aria-label="${esc(h.learnMore || "Pelajari lebih lanjut")}">
          <svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round"><polyline points="9 18 15 12 9 6"></polyline></svg>
        </a>
      </div>
    </div>
    <div class="mockup-area">
      <!-- Floating backdrop sheets -->
      <div class="floating-sheet sheet-1">
        <div class="sheet-lines"><div class="sl"></div><div class="sl"></div><div class="sl"></div></div>
      </div>
      <div class="floating-sheet sheet-2">
        <div class="sheet-lines"><div class="sl"></div><div class="sl"></div><div class="sl"></div></div>
      </div>
      <!-- 3D Red PDF Badge -->
      <div class="pdf-badge">PDF</div>
      <!-- Sparkle stars -->
      <div class="sparkle s1">✦</div>
      <div class="sparkle s2">✦</div>
      <div class="sparkle s3">✧</div>
      <!-- Glow ribbon around base -->
      <div class="glow-ribbon"></div>
      <!-- Smartphone -->
      <div class="mockup-hp">
        <div class="hp-bezel">
          <div class="hp-notch"></div>
        </div>
        <div class="hp-layar">
          <div class="hp-status-bar">
            <span>9:41</span>
            <div class="hp-status-icons">
              <svg viewBox="0 0 24 24" width="12" height="12" fill="currentColor"><path d="M12 3c-4.97 0-9 4.03-9 9 0 2.12.74 4.07 1.97 5.61L12 22l7.03-4.39C20.26 16.07 21 14.12 21 12c0-4.97-4.03-9-9-9z"/></svg>
              <svg viewBox="0 0 24 24" width="12" height="12" fill="currentColor"><rect x="2" y="7" width="18" height="10" rx="2"/><line x1="22" y1="11" x2="22" y2="13" stroke="currentColor" stroke-width="2"/></svg>
            </div>
          </div>
          <div class="hp-header">
            <div class="hp-header-left">
              <img class="hp-logo" src="${rel}favicon.svg" alt="" width="20" height="20">
              <span>${esc(appName)}</span>
            </div>
            <span class="hp-gear">⚙️</span>
          </div>
          <div class="hp-content">
            <!-- Simulated PDF Document Card -->
            <div class="hp-doc-preview">
              <div class="hp-doc-image">
                <svg viewBox="0 0 100 60" width="100%" height="100%" preserveAspectRatio="none">
                  <defs>
                    <linearGradient id="skyGrad" x1="0" y1="0" x2="0" y2="1">
                      <stop offset="0%" stop-color="#93c5fd"/>
                      <stop offset="100%" stop-color="#3b82f6"/>
                    </linearGradient>
                  </defs>
                  <rect width="100" height="60" fill="url(#skyGrad)" rx="6"/>
                  <circle cx="75" cy="20" r="8" fill="#ffffff" opacity="0.85"/>
                  <polygon points="10,60 40,25 65,60" fill="#ffffff" opacity="0.9"/>
                  <polygon points="45,60 70,35 95,60" fill="#ffffff" opacity="0.75"/>
                </svg>
              </div>
              <div class="hp-doc-lines">
                <div class="hp-line line-full"></div>
                <div class="hp-line line-long"></div>
                <!-- Selection highlight box -->
                <div class="hp-selection">
                  <div class="hp-sel-handle tl"></div>
                  <div class="hp-sel-handle br"></div>
                  <div class="hp-line line-selected"></div>
                </div>
                <div class="hp-line line-med"></div>
                <div class="hp-line line-full"></div>
                <div class="hp-line line-short"></div>
              </div>
            </div>
          </div>
          <div class="hp-navbar">
            <div class="hp-nav-item aktif"><span class="hp-nav-ico">📖</span><span>${esc(h.navRead || "Baca")}</span></div>
            <div class="hp-nav-item"><span class="hp-nav-ico">✏️</span><span>${esc(h.navEdit || "Sunting")}</span></div>
            <div class="hp-nav-item"><span class="hp-nav-ico">🧰</span><span>${esc(h.navTools || "Alat")}</span></div>
            <div class="hp-nav-item"><span class="hp-nav-ico">⊞</span><span>${esc(h.navMore || "Lainnya")}</span></div>
          </div>
        </div>
      </div>
    </div>
  </div>
</section>

<!-- === Baris Ikon Fitur === -->
<section class="fitur-ikon-luar" id="fitur">
  <div class="fitur-ikon wadah">${featureIcons}</div>
</section>

<!-- === Fitur Utama === -->
<section class="fitur-utama-luar" id="fitur-utama">
  <div class="fitur-utama wadah">
    <div class="fitur-utama-kiri">
      <div class="bagian-label">
        <svg viewBox="0 0 24 24" width="14" height="14" fill="currentColor"><path d="M12 2l3.09 6.26L22 9.27l-5 4.87 1.18 6.88L12 17.77l-6.18 3.25L7 14.14 2 9.27l6.91-1.01L12 2z"/></svg>
        ${esc(h.featSectionLabel || "Fitur Utama")}
      </div>
      <h2>${esc(h.featTitle || "Semua yang Anda Butuhkan dalam Satu Aplikasi")}</h2>
      <p class="deskripsi">${esc(h.featDesc || "Baca, sunting, kelola, dan amankan dokumen PDF dengan mudah dan efisien.")}</p>
      <ul class="daftar-fitur">${featureList}</ul>
    </div>
    <div class="alat-preview">
      <!-- Tablet preview with annotation toolbar -->
      <div class="tablet-mockup">
        <div class="tablet-screen">
          <div class="tablet-doc">
            <div class="td-line full"></div>
            <div class="td-line long"></div>
            <div class="td-selection"></div>
            <div class="td-line med"></div>
            <div class="td-line full"></div>
          </div>
          <!-- Floating Annotation Toolbar -->
          <div class="annotation-toolbar">
            <span class="at-tool active" title="Pen">🖊️</span>
            <span class="at-tool" title="Highlighter">🖍️</span>
            <span class="at-tool" title="Palette">🎨</span>
            <span class="at-tool" title="Eraser">🧹</span>
            <span class="at-tool" title="Edit">✏️</span>
          </div>
        </div>
      </div>
      <!-- Right stacked cards -->
      <div class="alat-cards-stack">
        <div class="kartu-alat">
          <h3>${esc(h.toolsTitle || "Alat PDF")}</h3>
          <div class="alat-grid">${toolItems}</div>
        </div>
        <div class="kartu-terjemah">
          <h3>${esc(h.translateTitle || "Terjemah")}</h3>
          <div class="terjemah-row">
            <span class="terjemah-pill">Indonesia <small>▾</small></span>
            <span class="terjemah-arrow">↔</span>
            <span class="terjemah-pill">English <small>▾</small></span>
          </div>
          <div class="tombol-terjemah">${esc(h.translateBtn || "Terjemahkan")}</div>
          <div class="terjemah-preview-lines">
            <div class="tp-line"></div>
            <div class="tp-line short"></div>
          </div>
        </div>
      </div>
    </div>
  </div>
</section>

<!-- === Arsitektur & Teknologi === -->
<section class="arsi-luar" id="teknologi">
  <div class="arsi-dalam wadah">
    <div class="arsi-keterangan">
      <div class="bagian-label">
        <svg viewBox="0 0 24 24" width="14" height="14" fill="currentColor"><path d="M13 2L3 14h9l-1 8 10-12h-9l1-8z"/></svg>
        ${esc(h.techSectionLabel || "Arsitektur & Teknologi")}
      </div>
      <h2>${esc(h.techTitle || "Mesin PDF Andal dengan Teknologi Modern")}</h2>
      <p class="deskripsi">${esc(h.techDesc || "Ditenagai oleh Lark Engine, mesin PDF native buatan sendiri yang aman, stabil, dan cepat.")}</p>
      <div class="tech-badges">
        <span class="tech-badge"><span class="dot dot-kotlin"></span>Kotlin</span>
        <span class="tech-badge"><span class="dot dot-cpp"></span>C++</span>
        <span class="tech-badge"><span class="dot dot-pdfium"></span>PDFium</span>
        <span class="tech-badge"><span class="dot dot-qpdf"></span>qpdf</span>
        <span class="tech-badge"><span class="dot dot-mlkit"></span>ML Kit</span>
      </div>
    </div>
    <div class="arsi-diagram">
      <div class="arsi-header">
        <img src="${rel}favicon.svg" alt="" width="22" height="22">
        <span>${esc(appName)}</span>
      </div>
      <div class="arsi-flow">
        <!-- Input Column -->
        <div class="arsi-col-inputs">
          <div class="arsi-pill-node">${esc(h.archInput || "UI & Fitur")}</div>
          <div class="arsi-pill-node">Data Layer</div>
          <div class="arsi-pill-node">Tools & AI</div>
        </div>
        <!-- Input arrows -->
        <div class="arsi-arrows-in">
          <span class="panah">→</span>
          <span class="panah">→</span>
          <span class="panah">→</span>
        </div>
        <!-- Center Box: Lark PDF Reader container -->
        <div class="arsi-center-box">
          <div class="arsi-center-label">
            <img src="${rel}favicon.svg" alt="" width="16" height="16">
            <span>${esc(appName)}</span>
          </div>
          <div class="arsi-core-row">
            <div class="arsi-node node-app">
              <span class="arsi-app-robot">🤖</span>
              <strong>:app</strong>
              <small>${esc(h.archAppDesc || "Aplikasi Android")}</small>
              <span class="arsi-badge-sub">(Jetpack Compose)</span>
            </div>
            <div class="arsi-bidir-arrow">⟷</div>
            <div class="arsi-node node-engine">
              <span class="arsi-engine-gear">⚙️</span>
              <strong>:engine</strong>
              <small>${esc(h.archEngineDesc || "Lark Engine")}</small>
              <span class="arsi-badge-sub">(${esc(h.archIsolated || "Proses Terisolasi")})</span>
            </div>
          </div>
        </div>
        <!-- Output arrows -->
        <div class="arsi-arrows-out">
          <span class="panah">⟷</span>
          <span class="panah">⟷</span>
          <span class="panah">⟷</span>
        </div>
        <!-- Outputs Column -->
        <div class="arsi-col-ext">
          <div class="arsi-ext-pill">PDFium + qpdf</div>
          <div class="arsi-ext-pill">ML Kit</div>
          <div class="arsi-ext-pill">Play Billing<br><small>(${esc(h.archDonation || "Donasi")})</small></div>
        </div>
      </div>
    </div>
  </div>
</section>

<!-- === Footer CTA Banner === -->
<section class="footer-cta-luar" id="tentang">
  <div class="footer-cta wadah">
    <!-- Glowing Left Lightning Logo -->
    <div class="footer-cta-lightning">
      <div class="f-spark s-top">✦</div>
      <div class="f-spark s-bot">✦</div>
      <div class="lightning-glow-ring">
        <svg viewBox="0 0 64 64" width="60" height="60" fill="none">
          <path d="M36 4L12 36h20l-4 24 24-32H32l4-24z" fill="url(#boltGrad)" filter="drop-shadow(0 0 12px rgba(96,165,250,0.8))"/>
          <defs>
            <linearGradient id="boltGrad" x1="12" y1="4" x2="52" y2="60">
              <stop offset="0%" stop-color="#93c5fd"/>
              <stop offset="100%" stop-color="#3b82f6"/>
            </linearGradient>
          </defs>
        </svg>
      </div>
    </div>
    <!-- Center Content -->
    <div class="footer-cta-teks">
      <div class="footer-title-row">
        <h2>${esc(appName)}</h2>
        <span class="footer-versi">v1.0 Target: September 2027</span>
      </div>
      <p>${esc(h.footerDesc || "Proyek open-source dari Larkon Technologies, untuk produktivitas yang lebih baik.")}</p>
      <div class="footer-cta-btns">
        <a class="btn-footer-primary" href="${playUrl ? esc(playUrl) : '#'}">
          ${playStoreSvg}
          <span>${esc(h.playBtn || "Download di Play Store")}</span>
        </a>
        <a class="btn-footer-secondary" href="${hrefTo(code, "home", code, "help")}">
          <span>${esc(h.learnMoreBtn || "Pelajari Lebih Lanjut")}</span>
          <svg viewBox="0 0 24 24" width="16" height="16" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round"><line x1="5" y1="12" x2="19" y2="12"></line><polyline points="12 5 19 12 12 19"></polyline></svg>
        </a>
      </div>
    </div>
    <!-- Right 3D Glass Document Artwork -->
    <div class="footer-glass-docs">
      <div class="glass-sheet gs-back"></div>
      <div class="glass-sheet gs-front">
        <div class="gs-lines">
          <div class="gsl"></div>
          <div class="gsl"></div>
          <div class="gsl"></div>
          <div class="gsl"></div>
        </div>
        <div class="gs-pdf-tag">PDF</div>
      </div>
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
<meta name="color-scheme" content="light dark">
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
