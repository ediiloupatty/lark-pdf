// Generator situs Lark PDF Reader (Larkon Technologies).
//
//   node build.mjs
//
// Membaca i18n/strings.json + src/site.css, lalu menulis public/ untuk tiap bahasa:
// beranda, fitur, bantuan, tentang, privasi, ketentuan; plus 404, sitemap.xml,
// robots.txt, _headers, _redirects; keluaran ikut
// di-commit. Huruf dan screenshot di public/ dibuat src/siapkan_aset.py.
//
// Tata letak mengikuti contoh dari user (Nov 2026): pil navigasi mengambang, hero
// kerumunan doodle + kartu putih, kartu pastel, kaki gelap. Warna dari ikon app (kertas
// putih kebiruan, biru Lark, merah ikon, amber petir), huruf keluarga Lark: Plus
// Jakarta Sans (+ JetBrains Mono untuk nomor), sama dengan Lark Audio dan LarkLaundry. Doodle digambar sendiri di src/gambar.mjs; ikon
// garis = jalur ui/tema/Ikon.kt. Skrip kecil hanya menangani nav yang menyusut saat digulir.
//
// Semua tautan antarhalaman RELATIF (../privasi/), jadi situs yang sama bisa
// dibuka dari Worker, pratinjau lokal, atau berkas langsung. Hanya 404.html yang
// memakai path absolut, karena disajikan di kedalaman URL mana pun.

import { readFileSync, writeFileSync, mkdirSync, readdirSync, rmSync, existsSync } from "node:fs";
import { createHash } from "node:crypto";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { buatGambar, kerumunanSisip, GERAK } from "./src/gambar.mjs";

const ROOT = dirname(fileURLToPath(import.meta.url));
const PUBLIC = join(ROOT, "public");
const data = JSON.parse(readFileSync(join(ROOT, "i18n", "strings.json"), "utf8"));
const { origin, playUrl, saweriaUrl, email, appName, shortName, packageId, company, defaultLocale } = data;

// --- 18 bahasa, sama dengan app. Inggris = bawaan di akar (/), Indonesia di /id/,
// lainnya di /<kode>/ (pola larkaudio.net). en dan id lengkap di strings.json; 16
// bahasa lain di i18n/locales/<kode>.json hanya berisi teks: struktur (ikon, gambar,
// jam contoh) dan teks yang belum diterjemahkan diambil dari Inggris.
const URUTAN = ["en", "id", "ja", "ko", "zh-Hans", "zh-Hant", "de", "fr", "es", "pt-BR", "ru", "it", "pl", "tr", "vi", "th", "hi", "ar"];
const gabung = (dasar, timpa) => {
    if (timpa === undefined) return dasar;
    if (Array.isArray(dasar) && Array.isArray(timpa)) {
        // Daftar objek digabung per indeks; daftar teks/token diganti utuh.
        if (dasar.length && dasar.every((x) => x && typeof x === "object" && !Array.isArray(x)))
            return dasar.map((x, i) => gabung(x, timpa[i]));
        return timpa;
    }
    if (dasar && typeof dasar === "object" && timpa && typeof timpa === "object" && !Array.isArray(dasar)) {
        const hasil = { ...dasar };
        for (const k of Object.keys(timpa)) hasil[k] = gabung(dasar[k], timpa[k]);
        return hasil;
    }
    return timpa;
};
const locales = {};
for (const code of URUTAN) {
    if (data.locales[code]) {
        locales[code] = data.locales[code];
        continue;
    }
    const berkas = join(ROOT, "i18n", "locales", `${code}.json`);
    if (!existsSync(berkas)) throw new Error(`terjemahan belum ada: i18n/locales/${code}.json`);
    const l = JSON.parse(readFileSync(berkas, "utf8"));
    locales[code] = { ...l, path: code.toLowerCase(), htmlLang: code, slugs: data.locales.en.slugs, t: gabung(data.locales.en.t, l.t) };
}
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

// Skrip nav ikut bersidik jari agar pembaruan langsung memakai perilaku terbaru.
const navScript = readFileSync(join(ROOT, "src", "navigasi.js"));
const navName = `navigasi.${createHash("sha256").update(navScript).digest("hex").slice(0, 8)}.js`;
for (const f of readdirSync(join(PUBLIC, "assets"))) {
    if (/^navigasi\.[0-9a-f]{8}\.js$/.test(f) && f !== navName) rmSync(join(PUBLIC, "assets", f));
}
writeFileSync(join(PUBLIC, "assets", navName), navScript);

// --- Doodle SVG (public/img/doodle/), dibuat ulang tiap build dengan benih tetap.
// URL memakai ?v=<sidik isi> karena /img/* di-cache browser sehari: gambar yang
// berubah langsung terlihat tanpa menunggu cache lama habis.
const VERSI = {};
for (const nama of buatGambar(PUBLIC)) {
    VERSI[nama] = createHash("sha256").update(readFileSync(join(PUBLIC, "img", "doodle", `${nama}.svg`))).digest("hex").slice(0, 8);
}
const srcDoodle = (rel, nama) => `${rel}img/doodle/${nama}.svg?v=${VERSI[nama]}`;

// Ikon merek di pil navigasi disisipkan langsung (bukan <img>): ikut tergambar bersama
// teks pada lukisan pertama, jadi saat halaman dimuat ulang tak ada ikon yang menyusul
// muncul. id diberi awalan agar tak bentrok dengan SVG sisip lain di halaman.
const MEREK = readFileSync(join(PUBLIC, "img", "doodle", "merek.svg"), "utf8")
    .trim()
    .replace(' xmlns="http://www.w3.org/2000/svg"', ' width="30" height="30" aria-hidden="true" focusable="false"')
    .replace(/id="([^"]+)"/g, 'id="mk-$1"')
    .replace(/url\(#([^)]+)\)/g, "url(#mk-$1)");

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
    bagikan: garis(bulat(18, 5.5, 2.5), bulat(6, 12, 2.5), bulat(18, 18.5, 2.5), "M8.2 10.8l7.6-4.1M8.2 13.2l7.6 4.1"),
    simpan: garis(kotak(4, 4, 16, 16, 2), "M8 4v5h8V4", "M8 20v-6h8v6"),
    mata: garis("M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12z", bulat(12, 12, 3)),
    peringatan: garis("M12 4l9 15.5H3z", "M12 10v4.5", "M12 17v.1"),
    bawah: garisTebal(2, "M6 9l6 6 6-6"),
    unduh: garis("M12 3v12M7 10l5 5 5-5", "M4 16v4h16v-4"),
};

function ikon(nama, kelas = "") {
    const i = IKON[nama];
    if (!i) throw new Error(`ikon tak dikenal: ${nama}`);
    const cls = ["ik", i.isi ? "ik-isi" : "", kelas].filter(Boolean).join(" ");
    const tebal = i.isi ? "" : ` stroke-width="${i.tebal}"`;
    return `<svg class="${cls}" viewBox="0 0 24 24"${tebal} aria-hidden="true" focusable="false">${i.d.map((d) => `<path d="${d}"/>`).join("")}</svg>`;
}

// --- Potongan tampilan.

const br = (baris) => baris.map(esc).join("<br>");
// Doodle bergerak (GERAK): varian -gerak.svg hanya bila pengguna tak minta gerak dikurangi.
const bisaGerak = (rel, nama, img) =>
    GERAK.includes(nama)
        ? `<picture><source media="(prefers-reduced-motion: no-preference)" srcset="${srcDoodle(rel, `${nama}-gerak`)}" type="image/svg+xml">${img}</picture>`
        : img;
const doodle = (rel, nama, kelas, l, t, alt = "") =>
    bisaGerak(rel, nama, `<img class="${kelas}" src="${srcDoodle(rel, nama)}" width="${l}" height="${t}" alt="${esc(alt)}" loading="lazy" decoding="async">`);
// Ukuran asli tiap doodle (viewBox di src/gambar.mjs), untuk width/height tanpa geser tata letak.
const UKURAN = {
    maskot: [124, 150], stabilo: [196, 146], pegangPdf: [132, 160], bacaTablet: [160, 150], skate: [170, 186],
    gratis: [120, 182], diHp: [132, 156], tanpaIklan: [132, 156], tumpuk: [124, 296], pindai: [190, 180],
    pensil: [130, 220], gembok: [160, 196], word: [150, 164], kompres: [148, 152], bacaKeras: [150, 170], santai: [184, 170],
};
const gambar = (rel, nama, kelas, alt = "") => {
    const [l, t] = UKURAN[nama] ?? [100, 100];
    return doodle(rel, nama, kelas, l, t, alt);
};

// Baris ikon: k = judul, v = keterangan di bawahnya, nilai = teks di kanan.
function baris({ icon, aksen, k, v, nilai, href, lang, saatIni }) {
    const isiBaris = `<span class="ik-bulat">${ikon(icon, aksen ? "aksen" : "")}</span><span class="isi"><span class="judul">${esc(k)}</span>${v ? `<span class="ket">${esc(v)}</span>` : ""}</span>${nilai ? `<span class="nilai">${esc(nilai)}</span>` : ""}`;
    if (saatIni) return `<li><div class="baris" aria-current="true">${isiBaris}${ikon("centang", "panah")}</div></li>`;
    if (!href) return `<li><div class="baris">${isiBaris}</div></li>`;
    const atribut = lang ? ` hreflang="${lang}" lang="${lang}"` : /^(https?|mailto):/.test(href) ? ' rel="noopener external"' : "";
    return `<li><a class="baris" href="${esc(href)}"${atribut}>${isiBaris}${ikon("lanjut", "panah")}</a></li>`;
}

const daftar = (items, bergaris = false) => `<ul class="daftar${bergaris ? " bergaris" : ""}">${items.map(baris).join("")}</ul>`;

const kartuDaftar = (label, isiKartu, tag = "section") => `<${tag} class="kartu kartu-daftar">
<h2 class="label">${esc(label)}</h2>
${isiKartu}
</${tag}>`;

const judulHalaman = (rel, label, judul, pengantar, ilustrasi) => `<section class="judul-hal wadah">
<div>
<p class="label">${esc(label)}</p>
<h1>${esc(judul)}</h1>
<p class="pengantar">${esc(pengantar)}</p>
</div>
${ilustrasi ? gambar(rel, ilustrasi, "judul-gambar") : ""}
</section>`;

// Lencana resmi Google Play (public/img/play-badge-*.png). Sebelum playUrl terisi,
// lencana tampil tanpa tautan, dengan keterangan "Segera tersedia".
function lencana(code, rel) {
    const h = locales[code].t.home;
    const gambarLencana = (alt) => `<img src="${rel}img/play-badge-${code.toLowerCase()}.png" width="404" height="120" alt="${esc(alt)}" decoding="sync">`;
    if (RILIS) return `<a class="lencana-play" href="${esc(playUrl)}" rel="noopener external">${gambarLencana(h.playBtn)}</a>`;
    return `<span class="lencana-segera">${gambarLencana(h.soonAlt)}<small>${esc(h.soon)}</small></span>`;
}

// Arus dokumen di kartu ajakan (acuan: penutup larkaudio.net, sinyal digital yang
// mengalir lalu berubah wujud di satu titik). Di sini teks lepas mengalir dari kiri,
// masuk ke petir mesin Lark, lalu keluar ke kanan sebagai halaman PDF rapi yang
// barisnya tepat di ketinggian baris teks tadi, jadi terbaca sebagai satu arus.
// Gerak = CSS translateX berulang tanpa sambungan (pola berperiode 240 satuan),
// tanpa skrip animasi; gerak dikurangi = gambar diam.
const ARUS = (() => {
    let benih = 11;
    const acak = () => (benih = (benih * 16807) % 2147483647) / 2147483647;
    const BARIS = [55, 75, 95];
    const PERIODE = 240;
    const n = (v) => Number(v.toFixed(1));
    let kata = "";
    for (const y of BARIS) {
        let x = acak() * 18;
        for (;;) {
            const l = 12 + acak() * 42;
            if (x + l > PERIODE - 8) break;
            kata += `<rect x="${n(x)}" y="${n(y - 3 + (acak() - 0.5) * 7)}" width="${n(l)}" height="6" rx="3" fill-opacity="${(0.38 + acak() * 0.34).toFixed(2)}"/>`;
            x += l + 7 + acak() * 12;
        }
    }
    const halaman = (dx, lebar) =>
        `<g transform="translate(${dx} 0)"><rect y="31" width="66" height="88" rx="7" fill="#fff"/><path d="M52 31h7a7 7 0 0 1 7 7v7z" fill="#fcd6d8"/><rect x="9" y="39" width="17" height="7" rx="2" fill="#ef3445"/>${BARIS.map((y, i) => `<rect x="9" y="${y - 2.5}" width="${lebar[i]}" height="5" rx="2.5" fill="${i === 0 ? "#0f1d36" : "#c3cedd"}"/>`).join("")}</g>`;
    const pola = halaman(0, [44, 34, 40]) + halaman(120, [38, 46, 28]);
    const salin = (isi, offset) => offset.map((o) => `<g transform="translate(${o} 0)">${isi}</g>`).join("");
    const tepi = (id, stop) =>
        `<linearGradient id="${id}" gradientUnits="userSpaceOnUse" x1="0" y1="0" x2="1000" y2="0">${stop.map(([o, a]) => `<stop offset="${o}" stop-color="#fff" stop-opacity="${a}"/>`).join("")}</linearGradient>`;
    return `<svg class="ajak-arus" viewBox="0 0 1000 150" preserveAspectRatio="xMidYMid slice" aria-hidden="true" focusable="false">
<defs>${tepi("arus-kiri-g", [[0, 1], [0.4, 1], [0.48, 0]])}${tepi("arus-kanan-g", [[0.52, 0], [0.58, 1], [1, 1]])}<mask id="arus-kiri-m" maskUnits="userSpaceOnUse" x="0" y="0" width="1000" height="150"><rect width="1000" height="150" fill="url(#arus-kiri-g)"/></mask><mask id="arus-kanan-m" maskUnits="userSpaceOnUse" x="0" y="0" width="1000" height="150"><rect width="1000" height="150" fill="url(#arus-kanan-g)"/></mask><radialGradient id="arus-pendar"><stop offset="0" stop-color="#ffe7ad" stop-opacity=".75"/><stop offset=".45" stop-color="#ffc44d" stop-opacity=".25"/><stop offset="1" stop-color="#ffc44d" stop-opacity="0"/></radialGradient></defs>
<g mask="url(#arus-kiri-m)" fill="#fff"><g class="arus-gerak">${salin(kata, [-240, 0, 240, 480])}</g></g>
<g mask="url(#arus-kanan-m)"><g class="arus-gerak">${salin(pola, [140, 380, 620, 860])}</g></g>
<circle class="arus-pendar" cx="500" cy="75" r="70" fill="url(#arus-pendar)"/>
<path class="arus-petir" d="M3 -16L-9 2H0L-3 16L9 -2H0Z" transform="translate(500 75) scale(2.9)" fill="#ffc44d" stroke="#0f1d36" stroke-width="2.4" stroke-linejoin="round" vector-effect="non-scaling-stroke"/>
</svg>`;
})();

// Kartu ajakan di ujung halaman selain beranda.
const penutup = (code, page, rel) => {
    const h = locales[code].t.home;
    const keFitur = page === "features" ? "" : `<a class="tombol-garis" href="${hrefTo(code, page, code, "features")}">${esc(h.allFeatures)}</a>`;
    return `<section class="wadah">
<div class="ajak">
${ARUS}
<h2>${esc(h.ctaTitle)}</h2>
<p>${esc(h.ctaText)}</p>
<div class="aksi">${lencana(code, rel)}${keFitur}</div>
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
<html lang="${L.htmlLang}"${L.dir ? ` dir="${L.dir}"` : ""}>
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${esc(title)}</title>
<meta name="description" content="${esc(desc)}">
<link rel="canonical" href="${abs}">
${alternates}
<link rel="alternate" hreflang="x-default" href="${urlOf(defaultLocale, page)}">
<meta name="color-scheme" content="light">
<meta name="theme-color" content="#f4f7fb">
<link rel="icon" href="${rel}favicon.svg" type="image/svg+xml">
<link rel="icon" href="${rel}favicon-32.png" sizes="32x32" type="image/png">
<link rel="apple-touch-icon" href="${rel}apple-touch-icon.png">
<link rel="preload" href="${rel}fonts/PlusJakartaSans-variable-latin.woff2" as="font" type="font/woff2" crossorigin>${page === "home" ? `
<link rel="expect" href="#kenalan" blocking="render">
<link rel="preload" href="${srcDoodle(rel, "maskot-gerak")}" as="image" media="(prefers-reduced-motion: no-preference)" fetchpriority="high">
<link rel="preload" href="${srcDoodle(rel, "maskot")}" as="image" media="(prefers-reduced-motion: reduce)" fetchpriority="high">
<link rel="preload" href="${rel}img/play-badge-${code.toLowerCase()}.png" as="image" fetchpriority="high">` : ""}
<link rel="stylesheet" href="${rel}assets/${cssName}">
<script src="${rel}assets/${navName}" defer></script>
<meta property="og:type" content="website">
<meta property="og:site_name" content="${esc(appName)}">
<meta property="og:title" content="${esc(title)}">
<meta property="og:description" content="${esc(desc)}">
<meta property="og:url" content="${abs}">
<meta property="og:image" content="${origin}/img/${code === "id" ? "og" : "og-en"}.jpg">
<meta property="og:image:width" content="1200">
<meta property="og:image:height" content="630">
<meta property="og:locale" content="${L.og}">
<meta name="twitter:card" content="summary_large_image">
${jsonLd}
</head>`;
}

// Tujuan tombol Unduh: Google Play bila sudah rilis, selain itu blok ajakan di beranda.
const keUnduh = (code, page) => (RILIS ? playUrl : `${hrefTo(code, page, code, "home")}#unduh`);

// Kepala = pil mengambang di tengah atas: merek, tautan, bahasa, tombol hitam.
function kepala(code, page, rel) {
    const t = locales[code].t;
    const aktif = INDUK[page] ?? page;
    const nav = NAV.filter(([p]) => p !== "home")
        .map(([p, icon]) => `<a class="nav-${p}" href="${hrefTo(code, page, code, p)}" aria-label="${esc(t.tabs[p])}" title="${esc(t.tabs[p])}"${p === aktif ? ' aria-current="page"' : ""}>${ikon(icon, "nav-ikon")}<span class="nav-label"><span>${esc(t.tabs[p])}</span></span></a>`)
        .join("");
    // Pemilih bahasa tanpa JavaScript: <details> dengan daftar 18 bahasa.
    const pilihan = Object.keys(locales)
        .map((c) =>
            c === code
                ? `<li><a aria-current="true" lang="${locales[c].htmlLang}">${esc(locales[c].label)}</a></li>`
                : `<li><a href="${hrefTo(code, page, c, page)}" hreflang="${locales[c].htmlLang}" lang="${locales[c].htmlLang}">${esc(locales[c].label)}</a></li>`,
        )
        .join("");
    const lain = `<details class="pilih-bahasa"><summary aria-label="${esc(t.footerLang)}: ${esc(locales[code].label)}" title="${esc(t.footerLang)}">${ikon("bahasa")}<span class="nav-label"><span>${esc(locales[code].short)}</span></span></summary><ul>${pilihan}</ul></details>`;
    const luar = RILIS ? ' rel="noopener external"' : "";
    return `<header class="kepala">
<nav class="pil-nav" aria-label="${esc(t.menu)}">
<a class="merek" href="${hrefTo(code, page, code, "home")}" aria-label="${esc(shortName)}" title="${esc(shortName)}">${MEREK}<span class="nav-label"><span>${esc(shortName)}</span></span></a>
${nav}${lain}
<a class="tombol-hitam" href="${esc(keUnduh(code, page))}" aria-label="${esc(t.download)}" title="${esc(t.download)}"${luar}>${ikon("unduh", "nav-ikon")}<span class="nav-label"><span>${esc(t.download)}</span></span></a>
</nav>
</header>`;
}

function kaki(code, page) {
    const t = locales[code].t;
    const h = t.home;
    const ke = (p, label) => `<a href="${hrefTo(code, page, code, p)}">${esc(label)}</a>`;
    const bahasa = Object.keys(locales)
        .map((c) => (c === code
            ? `<span aria-current="true">${esc(locales[c].label)}</span>`
            : `<a href="${hrefTo(code, page, c, page)}" hreflang="${locales[c].htmlLang}" lang="${locales[c].htmlLang}">${esc(locales[c].label)}</a>`))
        .join("");
    const unduh = RILIS
        ? `<a class="tombol-putih" href="${esc(playUrl)}" rel="noopener external">${esc(h.playBtn)}</a>`
        : `<span class="tombol-putih redup">${esc(h.soon)}</span>`;
    return `<footer class="kaki">
<div class="kaki-dalam wadah">
<p class="kaki-slogan">${br(h.footerTagline)}</p>
<nav class="kaki-kolom" aria-label="${esc(t.footerSite)}">
<p class="kaki-label">${esc(t.footerSite)}</p>
${NAV.map(([p]) => ke(p, t.tabs[p])).join("\n")}
</nav>
<nav class="kaki-kolom" aria-label="${esc(t.about.legalLabel)}">
<p class="kaki-label">${esc(t.about.legalLabel)}</p>
${ke("privacy", t.privacy.title)}
${ke("terms", t.terms.title)}
</nav>
<div class="kaki-kolom">
<p class="kaki-label">${esc(t.download)}</p>
${unduh}
<a href="mailto:${esc(email)}">${esc(email)}</a>
</div>
</div>
<div class="kaki-bawah wadah">
<span>© ${YEAR} ${esc(company)}</span>
<span class="kaki-bahasa">${bahasa}</span>
</div>
</footer>`;
}

const body = ({ code, page, rel, main }) => `
<body class="hal-${page}">
<a class="lewati" href="#isi">${esc(locales[code].t.skip)}</a>
${kepala(code, page, rel)}
<main id="isi">
${main}
</main>
${kaki(code, page)}
</body>
</html>
`;

// Layar app: screenshot polos.
function layarApp(rel, nama, alt, sizes = "(max-width: 699px) 40vw, 180px") {
    const src = `${rel}img/layar/${nama}`;
    return `<img src="${src}.webp" srcset="${src}.webp 480w, ${src}-2x.webp 960w" sizes="${sizes}" width="480" height="1067" alt="${esc(alt)}" loading="lazy" decoding="async">`;
}

const pesanMock = (x) =>
    `<li class="pesan"><span class="ava">${ikon(x.icon)}</span><div><p class="pesan-kepala"><b>${esc(x.k)}</b>${x.badge ? `<span class="tanda">${esc(x.badge)}</span>` : ""}${x.time ? `<time>${esc(x.time)}</time>` : ""}</p><p>${esc(x.v)}</p></div></li>`;

// Baris teks tiruan dengan blok hitam = area yang disensor (kartu Sensor permanen).
const CONTOH_SENSOR = [
    [[0, 58, 0], [64, 86, 1], [156, 60, 0]],
    [[0, 40, 0], [46, 120, 0], [172, 44, 1]],
    [[0, 96, 0], [102, 54, 1], [162, 52, 0]],
]
    .map((baris, i) =>
        baris
            .map(([x, l, hitam]) => (hitam
                ? `<rect x="${x}" y="${i * 20 + 2}" width="${l}" height="13" rx="2" fill="#0f1d36"/>`
                : `<rect x="${x}" y="${i * 20 + 5}" width="${l}" height="7" rx="3.5" fill="#dae2ed"/>`))
            .join(""),
    )
    .join("");

// Kartu tiruan app: riwayat menyensor satu dokumen (beranda, Sensor permanen).
function mockSensor(h) {
    const m = h.how;
    return `<div class="mock" aria-hidden="true">
<div class="mock-kepala">${ikon("berkas")}<b>${esc(m.file)}</b><span class="mock-meta">${esc(m.pages)}</span><span class="mock-alat"><i>${ikon("redaksi")}</i><i>${ikon("cari")}</i></span></div>
<ul class="mock-isi">
${m.items.map(pesanMock).join("\n")}
<li class="pesan sibuk"><span class="ava">${ikon("simpan")}</span><p>${esc(m.working)}<span class="titik-tiga"><i></i><i></i><i></i></span></p></li>
<li class="subkartu">
<div class="sub-kepala"><b>${esc(m.cardTitle)}</b><span class="cip hitam">${ikon("centang")}${esc(m.chipA)}</span><span class="cip">${ikon("perisai")}${esc(m.chipB)}</span></div>
<p>${esc(m.cardText)}</p>
<svg class="sensor-contoh" viewBox="0 0 228 56">${CONTOH_SENSOR}</svg>
<p class="disimpan">${ikon("centang")}<b>${esc(m.saved)}</b> ${esc(m.savedText)}</p>
</li>
${pesanMock(m.last)}
</ul>
</div>`;
}

// Kartu tiruan app: lembar Periksa tanda tangan dengan perisai berwarna.
function mockTtd(h) {
    const s = h.sign;
    const baris = (r) =>
        `<li class="periksa ${r.status}"><span class="perisai-bulat">${ikon("perisai")}</span><div><p class="pesan-kepala"><b>${esc(r.k)}</b>${r.badge ? `<span class="tanda">${esc(r.badge)}</span>` : ""}</p><p>${esc(r.v)}</p></div></li>`;
    return `<div class="mock" aria-hidden="true">
<div class="mock-kepala">${ikon("berkas")}<b>${esc(s.file)}</b><span class="mock-meta">${esc(s.meta)}</span><span class="mock-alat"><i>${ikon("tandaTangan")}</i></span></div>
<ul class="mock-isi">
${s.rows.map(baris).join("\n")}
</ul>
</div>`;
}

// Kartu Bandingkan + dua status mesin yang berjalan sejajar.
function mockBanding(h) {
    const b = h.cmp;
    const berkas = (nama, label, meta) => `<li class="pesan"><span class="ava">${ikon("berkas")}</span><div><p class="pesan-kepala"><b>${esc(nama)}</b><span class="tanda">${esc(label)}</span></p><p>${esc(meta)}</p></div></li>`;
    const status = (mesin, nama, gambarAva) => `<div class="status"><span class="ava ava-doodle"><img src="${gambarAva}" width="100" height="100" alt=""></span><div><p><b>${esc(mesin)}</b><i>${esc(b.status)}</i></p><p>${esc(nama)}</p></div></div>`;
    return { berkas, status };
}

// Latar hero disisipkan (bukan <img>) agar tiap figur bisa menghindar saat disorot.
const KERUMUNAN = kerumunanSisip();

// Beranda: nilai jual dulu, fitur standar belakangan (analisis 6 Nov 2026).
// Hero (alat kelas Pro tanpa harga Pro) -> alat yang di app lain berbayar (bento) ->
// tampilan -> tiga fitur yang jarang ada: sensor permanen, bandingkan, tanda tangan
// digital -> cari isi semua PDF -> kenapa gratis -> fitur standar satu daftar ->
// untuk siapa -> tanya jawab -> ajakan. Jumlah bahasa sengaja tidak dijual (semua
// pembaca PDF punya); cukup di pemilih bahasa.
function homeMain(code, rel) {
    const h = locales[code].t.home;
    const ke = (p) => hrefTo(code, "home", code, p);
    const meet = h.meetTitle
        .map(([x]) => (UKURAN[x] ? gambar(rel, x, `sisip sisip-${x}`) : `<span>${esc(x)}</span>`))
        .join(" ");
    const b = mockBanding(h);
    const avatar = (n) => srcDoodle(rel, n);
    const faq = RILIS ? h.faq : [...h.faq, h.faqSoon];
    const nomor = (i) => String(i + 1).padStart(2, "0");
    const WARNA_KOTAK = ["biru", "kuning", "hijau", "merah", "kuning", "biru"];

    return `<section class="hero">
${KERUMUNAN}
<div class="hero-kartu">
${bisaGerak(rel, "maskot", `<img class="hero-maskot" src="${srcDoodle(rel, "maskot")}" width="62" height="75" alt="" decoding="sync" fetchpriority="high">`)}
<h1>${br(h.heroTitle)}</h1>
<p class="hero-teks">${esc(h.heroText)}</p>
<div class="hero-aksi">
<a class="tombol-garis" href="#tampilan">${ikon("mata")}${esc(h.heroWatch)}</a>
${lencana(code, rel)}
</div>
<p class="hero-catatan">${esc(h.heroNote)} <a href="#kenapa">${esc(h.heroNoteLink)}</a></p>
</div>
<a class="hero-lagi" href="#kenalan">${esc(h.learnMore)}${ikon("bawah")}</a>
</section>

<section class="kenalan wadah" id="kenalan">
<p class="label-lirih">${esc(h.meetLabel)}</p>
<h2 class="judul-besar">${meet}</h2>
<p class="pengantar">${esc(h.meetText)}</p>
<div class="bento">
${h.box.map((x, i) => `<div class="petak petak-${i + 1} ${WARNA_KOTAK[i]}">${gambar(rel, x.img, "petak-gambar")}<div class="petak-teks"><h3>${esc(x.h)}</h3><p>${esc(x.p)}</p></div></div>`).join("\n")}
</div>
</section>

<section class="tampilan wadah" id="tampilan" aria-label="${esc(h.galleryLabel)}">
<div class="panggung">
<ul>
${h.gallery.map((g) => `<li>${layarApp(rel, g.screen, `${h.screenAlt} ${g.k}`)}</li>`).join("\n")}
</ul>
</div>
</section>

<section class="cara wadah">
${gambar(rel, "bacaTablet", "cara-tablet")}
<div class="cara-teks">
<p class="label">${esc(h.howLabel)}</p>
<h2 class="judul">${br(h.howTitle)}</h2>
<p>${esc(h.howText)}</p>
${gambar(rel, "skate", "cara-skate")}
</div>
${mockSensor(h)}
</section>

<section class="banding wadah">
<p class="label">${esc(h.cmpLabel)}</p>
<h2 class="judul">${br(h.cmpTitle)}</h2>
<div class="banding-tata">
<div class="mock mock-banding" aria-hidden="true">
<div class="mock-kepala">${ikon("bandingkan")}<b>${esc(h.cmp.title)}</b><span class="mock-alat"><i>${ikon("berkas")}</i><i>${ikon("berkas")}</i></span></div>
<ul class="mock-isi">
${b.berkas(h.cmp.fileOld, h.cmp.old, h.cmp.metaOld)}
${b.berkas(h.cmp.fileNew, h.cmp.new, h.cmp.metaNew)}
</ul>
</div>
<svg class="cabang" viewBox="0 0 48 64" aria-hidden="true"><path d="M2 32C20 32 22 12 42 12M2 32C20 32 22 52 42 52M36 7l6 5-6 5M36 47l6 5-6 5"/></svg>
<div class="banding-kanan">
<div aria-hidden="true">
${b.status(h.cmp.engine1, h.cmp.fileOld, avatar("avatar-berkas"))}
${b.status(h.cmp.engine2, h.cmp.fileNew, avatar("avatar-guru"))}
</div>
<p class="keterangan">${esc(h.cmp.caption)}</p>
</div>
</div>
</section>

<section class="ttd wadah">
${mockTtd(h)}
<div class="ttd-teks">
<p class="label">${esc(h.signLabel)}</p>
<h2 class="judul">${br(h.signTitle)}</h2>
<p>${esc(h.signText)}</p>
<ul class="perisai-arti">${h.sign.legend.map((l, i) => `<li class="${["utuh", "berubah", "rusak"][i]}">${ikon("perisai")}${esc(l)}</li>`).join("")}</ul>
</div>
</section>

<section class="cari-bagian wadah">
<div class="cari-teks">
<p class="label">${esc(h.findLabel)}</p>
<h2 class="judul">${br(h.findTitle)}</h2>
<p>${esc(h.findText)}</p>
</div>
<div class="cari-layar">${layarApp(rel, "cari", h.findAlt, "(max-width: 640px) 62vw, 250px")}</div>
</section>

<section class="kenapa wadah" id="kenapa">
<p class="label">${esc(h.whyLabel)}</p>
<div class="tiga">
${h.why.map((w) => `<div>${gambar(rel, w.img, "tiga-gambar")}<h3>${br(w.h)}</h3><p>${esc(w.p)}</p></div>`).join("\n")}
</div>
</section>

<section class="dasar wadah">
<p class="label">${esc(h.basicLabel)}</p>
<h2 class="judul">${esc(h.basicTitle)}</h2>
<ul class="dasar-daftar">
${h.basic.map((x) => `<li>${ikon(x.icon)}<span>${esc(x.k)}</span></li>`).join("\n")}
</ul>
<a class="tautan-panah" href="${ke("features")}">${esc(h.allFeatures)}${ikon("lanjut")}</a>
</section>

<section class="siapa wadah-lebar">
<div class="wadah">
<p class="label">${esc(h.useLabel)}</p>
<h2 class="judul">${esc(h.useTitle)}</h2>
</div>
<ul class="siapa-kartu">
${h.use.map((u) => `<li><img class="siapa-ava" src="${avatar(u.img)}" width="100" height="100" alt="" loading="lazy"><p>${esc(u.p)}</p><p class="siapa-nama"><b>${esc(u.k)}</b><span>${esc(u.v)}</span></p></li>`).join("\n")}
</ul>
</section>

<section class="tanya-bagian wadah">
<div class="tanya-kiri">
<p class="label">${esc(h.faqLabel)}</p>
<h2 class="judul-besar">${br(h.faqTitle)}</h2>
${gambar(rel, "santai", "tanya-gambar")}
</div>
<div class="tanya-kanan">
${faq.map((f, i) => `<details class="tanya"${i === 0 ? " open" : ""}><summary><span class="nomor">${nomor(i)}</span><span class="tanya-q">${esc(f.q)}</span><span class="plus" aria-hidden="true"></span></summary><p>${esc(f.a)}</p></details>`).join("\n")}
<a class="tautan-panah" href="${ke("help")}">${esc(h.faqMore)}${ikon("lanjut")}</a>
</div>
</section>

<section class="wadah" id="unduh">
<div class="ajak">
${ARUS}
<h2>${esc(h.ctaTitle)}</h2>
<p>${esc(h.ctaText)}</p>
<div class="aksi">${lencana(code, rel)}</div>
</div>
</section>`;
}

function featuresMain(code, rel) {
    const f = locales[code].t.features;
    return `${judulHalaman(rel, f.title, f.heading, f.intro, "pensil")}
${RILIS ? "" : `<div class="wadah"><p class="keterangan-prarilis">${esc(f.releaseNote)}</p></div>`}

<div class="wadah kolom">
${f.groups.map((g) => kartuDaftar(g.h, daftar(g.items))).join("\n")}
</div>

${penutup(code, "features", rel)}`;
}

function helpMain(code, rel) {
    const t = locales[code].t;
    const h = t.help;
    const tanya = h.sections
        .map((s, i) => `<details class="tanya"${i === 0 ? " open" : ""}><summary><span class="nomor">${String(i + 1).padStart(2, "0")}</span><span class="tanya-q">${esc(s.h)}</span><span class="plus" aria-hidden="true"></span></summary>${s.p.map((p) => `<p>${esc(p)}</p>`).join("")}</details>`)
        .join("\n");
    const legal = ["privacy", "terms"].map((p) => ({ icon: p === "privacy" ? "perisai" : "berkas", k: t[p].title, href: hrefTo(code, "help", code, p) }));
    return `${judulHalaman(rel, h.title, h.heading, h.intro, "santai")}

<div class="wadah dua-kolom">
<div class="tanya-kanan">
${tanya}
</div>
<div class="tumpuk">
${kartuDaftar(t.contactLabel, daftar([{ icon: "surat", k: h.moreTitle, v: email, href: `mailto:${email}` }]))}
${kartuDaftar(t.about.legalLabel, daftar(legal, true))}
</div>
</div>`;
}

function aboutMain(code, rel) {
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
    return `${judulHalaman(rel, a.title, a.heading, a.intro, "maskot")}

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
<nav aria-label="${esc(t.tocLabel)}">
<p class="label">${esc(t.tocLabel)}</p>
<ol>${daftarIsi}</ol>
</nav>
</aside>
<article class="dokumen">
<a class="kembali" href="${hrefTo(code, page, code, induk)}">${ikon("kembali")}${esc(t.tabs[induk])}</a>
<h1>${esc(d.title)}</h1>
<p class="tanggal">${esc(t.updatedLabel)} ${esc(t.dateFormat)}</p>
${isiDok}
<h2 id="kontak">${esc(t.contactLabel)}</h2>
<p><a href="mailto:${esc(email)}">${esc(email)}</a></p>
</article>
</div>`;
}

const MAIN = { home: homeMain, features: featuresMain, help: helpMain, about: aboutMain, privacy: docMain, terms: docMain };

// Susunan lama (Indonesia di akar, Inggris di /en/) tak boleh ikut terbit: URL-nya
// kini dialihkan lewat _redirects. Build tidak menghapus apa pun; bila foldernya masih
// ada, build berhenti supaya dipindahkan dulu secara manual.
const SISA_LAMA = ["en", "fitur", "bantuan", "tentang", "privasi", "ketentuan"].filter((d) => existsSync(join(PUBLIC, d)));
if (SISA_LAMA.length) throw new Error(`folder susunan lama masih ada di public/: ${SISA_LAMA.join(", ")}; pindahkan dulu`);

let written = 0;
for (const code of Object.keys(locales)) {
    const t = locales[code].t;
    for (const page of PAGES) {
        const rel = relFrom(code, page);
        const abs = urlOf(code, page);
        const meta = t[page];
        const title = page === "home" ? meta.title : `${meta.title} | ${appName}`;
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
    const pulang = [defaultLocale, "id"]
        .map((c, i) => {
            const href = `/${locales[c].path ? locales[c].path + "/" : ""}`;
            const label = esc(locales[c].t.notFoundBack);
            return i === 0
                ? `<a class="tombol-hitam" href="${href}">${label}</a>`
                : `<a class="tombol-garis" href="${href}" hreflang="${locales[c].htmlLang}" lang="${locales[c].htmlLang}">${label}</a>`;
        })
        .join("\n");
    const html = `<!doctype html>
<html lang="${locales[defaultLocale].htmlLang}">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${esc(t.notFoundTitle)} | ${esc(appName)}</title>
<meta name="robots" content="noindex">
<meta name="color-scheme" content="light">
<meta name="theme-color" content="#f4f7fb">
<link rel="icon" href="/favicon.svg" type="image/svg+xml">
<link rel="stylesheet" href="/assets/${cssName}">
</head>
<body class="hal-404">
<header class="kepala">
<nav class="pil-nav">
<a class="merek" href="/">${MEREK}<span>${esc(shortName)}</span></a>
</nav>
</header>
<main id="isi" class="wadah hilang">
<img class="hilang-gambar" src="${srcDoodle("/", "tumpuk")}" width="124" height="296" alt="">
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

// --- URL lama tetap berlaku melalui pengalihan permanen Cloudflare.
// Sampai 6 Nov 2026 Indonesia di akar (/fitur/, /bantuan/, ...) dan Inggris di /en/.
// App lama menautkan /bantuan/ dan /en/help/; Play Console memakai /en/privacy/.
{
    const lama = ["fitur", "bantuan", "tentang", "privasi", "ketentuan"];
    const aturan = [
        "/en / 301",
        "/en/* /:splat 301",
        ...lama.flatMap((slug) => [`/${slug} /id/${slug}/ 301`, `/${slug}/* /id/${slug}/:splat 301`]),
    ];
    writeFileSync(join(PUBLIC, "_redirects"), aturan.join("\n") + "\n");
}

// --- Header keamanan Cloudflare. Hanya skrip nav dari situs sendiri yang diizinkan.
writeFileSync(
    join(PUBLIC, "_headers"),
    `/*
  Strict-Transport-Security: max-age=31536000; includeSubDomains
  X-Content-Type-Options: nosniff
  X-Frame-Options: DENY
  Referrer-Policy: strict-origin-when-cross-origin
  Permissions-Policy: camera=(), microphone=(), geolocation=(), payment=(), usb=(), interest-cohort=()
  Cross-Origin-Opener-Policy: same-origin
  Content-Security-Policy: default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:; font-src 'self'; connect-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'; object-src 'none'

/assets/*
  Cache-Control: public, max-age=31536000, immutable

/fonts/*
  Cache-Control: public, max-age=31536000, immutable

/img/*
  Cache-Control: public, max-age=86400, stale-while-revalidate=604800
`,
);

for (const berkas of [
    "img/logo.svg",
    "img/play-badge-id.png",
    "img/play-badge-en.png",
    "fonts/PlusJakartaSans-variable-latin.woff2",
    "fonts/PlusJakartaSans-variable-latin-ext.woff2",
    "fonts/PlusJakartaSans-variable-vietnamese.woff2",
    "fonts/JetBrainsMono-variable-latin.woff2",
    ...Object.keys(locales).map((c) => `img/play-badge-${c.toLowerCase()}.png`),
    ...data.layar.flatMap((n) => [`img/layar/${n}.webp`, `img/layar/${n}-2x.webp`]),
]) {
    if (!existsSync(join(PUBLIC, berkas))) console.warn(`peringatan: public/${berkas} belum ada — jalankan src/siapkan_aset.py`);
}
console.log(`${written} halaman + 404, CSS ${cssName}`);
