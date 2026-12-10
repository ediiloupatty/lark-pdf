// Ilustrasi doodle situs Lark PDF: garis tinta biru malam tebal, isi putih, aksen warna
// ikon app (biru lembar, merah latar, amber petir).
// Tokohnya orang: mahasiswa, pelajar berseragam, pekerja kantor berkemeja, guru,
// yang sibuk dengan PDF (mencetak, membawa map, membaca di HP, menandai).
// Semua digambar di sini (tanpa aset pihak lain) lalu ditulis ke public/img/doodle/.
//
//   import { buatGambar, kerumunanSisip } from "./src/gambar.mjs";  buatGambar(PUBLIC)
//
// SVG hanya memakai atribut presentasi (tanpa <style>), jadi lolos CSP situs.
// Acak memakai benih tetap: hasil build selalu sama.

import { mkdirSync, rmSync, writeFileSync } from "node:fs";
import { join } from "node:path";

const TINTA = "#0f1d36";
const PUTIH = "#ffffff";
const LATAR = "#e3ebf6";
// Warna ikon app.
const BIRU = "#1a73d9";
const BIRU_MUDA = "#cfe3fb";
const MERAH = "#ef3445";
const AMBER = "#ffb21f";
const S = 3; // tebal garis

const n = (v) => Number(v.toFixed(2));

// --- Primitif
const P = (d, isi = PUTIH, sw = S) =>
    `<path d="${d}" fill="${isi}"${sw ? ` stroke="${TINTA}" stroke-width="${sw}" stroke-linejoin="round" stroke-linecap="round"` : ""}/>`;
const G = (d, sw = S) =>
    `<path d="${d}" fill="none" stroke="${TINTA}" stroke-width="${sw}" stroke-linejoin="round" stroke-linecap="round"/>`;
// Garis putih untuk detail di atas bidang hitam.
const GP = (d, sw = 2.4) =>
    `<path d="${d}" fill="none" stroke="${PUTIH}" stroke-width="${sw}" stroke-linejoin="round" stroke-linecap="round"/>`;
const C = (cx, cy, r, isi = PUTIH, sw = S) =>
    `<circle cx="${n(cx)}" cy="${n(cy)}" r="${n(r)}" fill="${isi}"${sw ? ` stroke="${TINTA}" stroke-width="${sw}"` : ""}/>`;
const E = (cx, cy, rx, ry, isi = PUTIH, sw = S, putar = 0) =>
    `<ellipse cx="${n(cx)}" cy="${n(cy)}" rx="${n(rx)}" ry="${n(ry)}" fill="${isi}"${sw ? ` stroke="${TINTA}" stroke-width="${sw}"` : ""}${putar ? ` transform="rotate(${putar} ${n(cx)} ${n(cy)})"` : ""}/>`;
const titik = (cx, cy, r = 3.3) => C(cx, cy, r, TINTA, 0);
const kilau = (cx, cy, r = 1.1) => C(cx, cy, r, PUTIH, 0);
// Pipa: garis tinta lebar lalu garis putih di atasnya = tungkai bergaris tepi.
const T = (d, w = 7) =>
    G(d, w + 2 * S) + `<path d="${d}" fill="none" stroke="${PUTIH}" stroke-width="${w}" stroke-linejoin="round" stroke-linecap="round"/>`;
const TH = (d, w = 7) => G(d, w + 2 * S) + `<path d="${d}" fill="none" stroke="${TINTA}" stroke-width="${w}" stroke-linecap="round"/>`;
const grup = (isi, t) => `<g transform="${t}">${isi}</g>`;
const cermin = (isi) => isi + grup(isi, "scale(-1 1)");
const kotak = (x, y, l, t, r) =>
    `M${n(x + r)} ${n(y)}H${n(x + l - r)}A${r} ${r} 0 0 1 ${n(x + l)} ${n(y + r)}V${n(y + t - r)}A${r} ${r} 0 0 1 ${n(x + l - r)} ${n(y + t)}H${n(x + r)}A${r} ${r} 0 0 1 ${n(x)} ${n(y + t - r)}V${n(y + r)}A${r} ${r} 0 0 1 ${n(x + r)} ${n(y)}Z`;
const teks = (x, y, isi, uk = 8, warna = PUTIH) =>
    `<text x="${n(x)}" y="${n(y)}" fill="${warna}" font-family="Plus Jakarta Sans,Arial,sans-serif" font-size="${uk}" font-weight="700" text-anchor="middle">${isi}</text>`;

// --- Wajah (titik pusat 0,0; mata di y = 0)
function wajah(jenis = "titik", { j = 12, mulut = "senyum", hidung = false } = {}) {
    let s = "";
    if (jenis === "titik") s += titik(-j, 0) + titik(j, 0) + kilau(-j + 1, -1.2) + kilau(j + 1, -1.2);
    else if (jenis === "tidur") s += G(`M${-j - 4.5} 0q4.5 3.8 9 0`, 2.6) + G(`M${j - 4.5} 0q4.5 3.8 9 0`, 2.6);
    else if (jenis === "senang") s += G(`M${-j - 4.5} 1.5q4.5 -5 9 0`, 2.6) + G(`M${j - 4.5} 1.5q4.5 -5 9 0`, 2.6);
    else if (jenis === "besar") s += C(-j, 0, 4.4, TINTA, 0) + C(j, 0, 4.4, TINTA, 0) + kilau(-j + 1.4, -1.6, 1.5) + kilau(j + 1.4, -1.6, 1.5);
    if (hidung) s += P("M-3 6h6l-3 3.2z", TINTA, 1.4);
    const y = hidung ? 10 : 9;
    if (mulut === "senyum") s += G(`M-4.5 ${y}q4.5 4 9 0`, 2.4);
    else if (mulut === "w") s += G(`M-5.5 ${y}q2.75 3.4 5.5 0q2.75 3.4 5.5 0`, 2.4);
    else if (mulut === "o") s += C(0, y + 2, 2.6, TINTA, 0);
    else if (mulut === "tawa") s += P(`M-5 ${y}h10q0 7 -5 7q-5 0 -5 -7z`, TINTA, 1.6);
    return s;
}

// --- Benda berwajah (maskot halaman, HP)
const KEPALA = {
    halaman: (o) =>
        P("M-22 -36H13L28 -21V30A6 6 0 0 1 22 36H-22A6 6 0 0 1 -28 30V-30A6 6 0 0 1 -22 -36Z") +
        P("M13 -36V-25A4 4 0 0 0 17 -21H28") +
        G("M-18 -25h17M-18 -18h11", 2.2) +
        grup(wajah(o.wajah ?? "titik", { mulut: o.mulut ?? "senyum", j: 11 }), "translate(0 6)"),
    hp: (o) =>
        P(kotak(-24, -36, 48, 70, 10)) +
        P(kotak(-18, -26, 36, 50, 5), "none", 2.2) +
        titik(0, -31, 2) +
        grup(wajah(o.wajah ?? "titik", { mulut: o.mulut ?? "senyum", j: 9 }), "translate(0 -4)"),
};

// --- Orang: muka bulat (pusat 0,0, jari-jari 27, mata di y 4)
const keriting = () => {
    let s = P("M-26 -4C-26 -30 26 -30 26 -4C16 -12 -16 -12 -26 -4Z", TINTA, 0);
    for (let i = 0; i <= 8; i++) {
        const a = Math.PI * (1 + i / 8);
        s += C(Math.cos(a) * 25, Math.sin(a) * 24 - 2, 10.5, TINTA, 0);
    }
    return s;
};
const DEPAN_HALUS = "M-27.5 2C-30 -26 -12 -36 2 -35C18 -34 30 -22 27.5 2C24 -12 14 -19 0 -19C-14 -19 -24 -12 -27.5 2Z";
const RAMBUT = {
    pendek: { d: P("M-27.5 2C-31 -22 -16 -36 2 -35C20 -34 31 -22 27.5 2C26 -8 22 -14 16 -16C10 -11 -2 -11 -8 -15C-14 -13 -22 -8 -27.5 2Z", TINTA) },
    samping: { d: P("M-27.5 4C-32 -24 -12 -37 4 -35C22 -33 32 -20 27.5 4C27 -8 24 -15 19 -18C8 -19 -8 -14 -18 -6C-22 -3 -25 0 -27.5 4Z", TINTA) },
    jambul: { d: P("M-27.5 0C-31 -22 -22 -34 -8 -38C-2 -48 20 -48 24 -36C31 -28 31 -12 27.5 0C25 -10 18 -15 8 -15C-4 -15 -18 -11 -27.5 0Z", TINTA) },
    cepak: { d: P("M-26.5 -4C-27 -26 -12 -33 0 -33C12 -33 27 -26 26.5 -4C20 -12 10 -14 0 -14C-10 -14 -20 -12 -26.5 -4Z", TINTA) },
    bob: {
        b: P("M-32 -2C-35 -30 -18 -40 0 -40C18 -40 35 -30 32 -2L33 24Q24 31 18 24H-18Q-24 31 -33 24Z", TINTA),
        d: P("M-26 -4C-27 -24 -14 -32 0 -32C14 -32 27 -24 26 -4C20 -9 13 -10 6 -9L0 -12L-6 -9C-13 -10 -20 -9 -26 -4Z", TINTA),
        tutup: true,
    },
    panjang: {
        b: P("M-31 -4C-35 -32 -16 -41 0 -41C16 -41 35 -32 31 -4C33 16 37 38 30 54Q0 60 -30 54C-37 38 -33 16 -31 -4Z", TINTA),
        d: P("M-27 2C-30 -24 -12 -34 4 -33C20 -32 30 -20 27 2C24 -8 20 -14 14 -16C4 -12 -10 -14 -18 -10C-23 -7 -26 -3 -27 2Z", TINTA),
        tutup: true,
    },
    kuncir: {
        b: P("M16 -28C40 -34 48 -8 38 14C34 22 27 19 29 11C33 -2 30 -14 14 -20Z", TINTA) + C(19, -25, 4, PUTIH, 2.4),
        d: P(DEPAN_HALUS, TINTA),
    },
    cepol: { b: C(0, -36, 11, TINTA), d: P(DEPAN_HALUS, TINTA) },
    keriting: { d: keriting(), tutup: true },
    topi: {
        d:
            P("M-27.5 2C-30 -10 -28 -14 -24 -12H24C28 -14 30 -10 27.5 2C24 -6 16 -8 0 -8C-16 -8 -24 -6 -27.5 2Z", TINTA) +
            P("M-27 -8C-28 -34 28 -34 27 -8C18 -13 -18 -13 -27 -8Z", TINTA) +
            P("M-24 -10C-32 -12 -42 -8 -46 -3C-38 0 -30 -2 -22 -6Z", TINTA),
    },
};

function kepalaOrang(o = {}) {
    const { rambut = "pendek", hijab = null, wajah: w = "titik", mulut = "senyum", kacamata = false, jenggot = false, headset = false, toga = false } = o;
    let s = "";
    if (hijab) {
        s += P("M0 -40C-26 -40 -38 -20 -37 4C-36 24 -30 36 -44 56Q0 70 44 56C30 36 36 24 37 4C38 -20 26 -40 0 -40Z", hijab === "hitam" ? TINTA : PUTIH);
        if (hijab === "putih") s += G("M-26 38Q0 52 26 38", 2.2);
        s += E(0, 4, 21.5, 24.5);
    } else {
        const r = RAMBUT[rambut];
        if (r.b) s += r.b;
        if (!r.tutup) s += cermin(C(-26, 6, 6.5));
        s += C(0, 0, 27) + r.d;
    }
    if (jenggot) s += P("M-26 6C-25 32 25 32 26 6C20 16 10 19 0 19C-10 19 -20 16 -26 6Z", TINTA, 0);
    s += grup(wajah(w, { j: 10, mulut }), "translate(0 4)");
    if (kacamata) s += C(-10, 4, 7.5, "none", 2.4) + C(10, 4, 7.5, "none", 2.4) + G("M-2.5 3.5q2.5 -2 5 0", 2.2);
    if (headset) s += T("M-30 4C-33 -42 33 -42 30 4", 3.4) + cermin(P(kotak(-38, -7, 11, 22, 4)) + P(kotak(-35, -2, 5, 12, 2), TINTA, 0));
    if (toga)
        s +=
            P("M-21 -25Q0 -31 21 -25V-16Q0 -22 -21 -16Z", TINTA) +
            P("M0 -47L40 -34L0 -21L-40 -34Z", TINTA) +
            G("M0 -34L30 -30V-12", 2) +
            C(30, -10, 3.2, TINTA, 0) +
            C(0, -34, 2.2, PUTIH, 0);
    return s;
}

// --- Baju setengah badan untuk kerumunan (leher di y 32, tertutup kepala)
const BAHU = "M-48 132C-48 66 -32 32 0 32C32 32 48 66 48 132Z";
const kerah = P("M-15 33L0 48L-4 57L-19 41Z") + P("M15 33L0 48L4 57L19 41Z");
const kancing = titik(0, 64, 2.2) + titik(0, 78, 2.2);
const saku = (x) => G(`M${x} 62h13v11q-6.5 3 -13 0z`, 2.2);
const bergaris = (id) =>
    `<clipPath id="b${id}"><path d="${BAHU}"/></clipPath>` +
    P(BAHU) +
    `<g clip-path="url(#b${id})">${[58, 74, 90, 106].map((y) => `<rect x="-60" y="${y}" width="120" height="6" fill="${BIRU}"/>`).join("")}</g>` +
    G(BAHU) +
    G("M-16 35Q0 47 16 35", 2.6);
const batik = (id) => {
    let cincin = "";
    let biji = "";
    for (let y = 44, b = 0; y < 134; y += 13, b++) {
        for (let x = -50 + (b % 2) * 6.5; x < 52; x += 13) {
            cincin += `M${n(x - 3.8)} ${y}a3.8 3.8 0 1 0 7.6 0a3.8 3.8 0 1 0 -7.6 0`;
            biji += `M${n(x - 1.4)} ${y}a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0`;
        }
    }
    return (
        `<clipPath id="bt${id}"><path d="${BAHU}"/></clipPath>` +
        P(BAHU) +
        `<g clip-path="url(#bt${id})"><path d="${cincin}" fill="none" stroke="${TINTA}" stroke-width="1.7"/><path d="${biji}" fill="${TINTA}"/></g>` +
        G(BAHU) +
        kerah
    );
};
const BAJU = {
    kemeja: () => P(BAHU) + kerah + kancing + saku(16),
    dasi: () => P(BAHU) + kerah + P("M-4.5 47h9l3.5 30 -8 9 -8 -9z", TINTA, 1.8),
    seragam: () =>
        P(BAHU) +
        kerah +
        kancing +
        saku(-29) +
        P("M-22.5 63l4.5 1.6v4q0 3.2 -4.5 4.8q-4.5 -1.6 -4.5 -4.8v-4z", TINTA, 0) +
        P(kotak(16, 62, 15, 6, 1.5), TINTA, 0),
    batik,
    hoodieHitam: () => P(BAHU, BIRU) + GP("M-25 37Q0 60 25 37", 2.6) + GP("M-7 50v15M7 50v15", 2.2),
    hoodiePutih: () => P(BAHU) + G("M-25 37Q0 60 25 37", 2.6) + G("M-7 50v15M7 50v15", 2.2) + titik(-7, 67, 2.4) + titik(7, 67, 2.4),
    jas: () => P(BAHU, TINTA) + P("M-15 32L0 72L15 32Z") + GP("M-15 34L-5 66M15 34L5 66", 2) + C(-29, 74, 4.5, PUTIH, 0),
    bergaris,
    sweater: () => P(BAHU, MERAH) + GP("M-17 36Q0 48 17 36", 2.6),
    kaos: () => P(BAHU, BIRU_MUDA) + G("M-16 35Q0 47 16 35", 2.6),
};
const GELAP = new Set(["hoodieHitam", "jas", "sweater"]);
const lanyard = (gelap) =>
    (gelap ? GP : G)("M-15 35L0 62L15 35", 2) + P(kotak(-8, 60, 16, 21, 2.5), PUTIH, 2.2) + P(kotak(-4, 64, 8, 6, 1), TINTA, 0) + G("M-4 75h8", 1.8);
const ransel = () => cermin(P("M-37 46Q-31 37 -24 35L-20 104H-31Z", TINTA, 0));

// --- Barang bawaan (koordinat badan, digambar di atas kepala)
const tgn = (x, y) => C(x, y, 6);
// Selembar PDF: sudut terlipat, dua tiga baris teks, label hitam "PDF".
const lembarPdf = (x, y, l, t, uk = 8) => {
    const d = `M${x + 3} ${y}H${x + l - 9}L${x + l} ${y + 9}V${y + t - 3}Q${x + l} ${y + t} ${x + l - 3} ${y + t}H${x + 3}Q${x} ${y + t} ${x} ${y + t - 3}V${y + 3}Q${x} ${y} ${x + 3} ${y}Z`;
    const tinggiLabel = uk + 4;
    let baris = "";
    for (let k = 10, i = 0; y + k < y + t - tinggiLabel - 5; k += 6, i++) baris += `M${x + 5} ${y + k}h${l - (i === 0 ? 18 : 12 + (i % 2) * 6)}`;
    return (
        P(d) +
        P(`M${x + l - 9} ${y}V${y + 6}Q${x + l - 9} ${y + 9} ${x + l - 6} ${y + 9}H${x + l}Z`, PUTIH, 2.2) +
        (baris ? G(baris, 2) : "") +
        P(kotak(x + 4, y + t - tinggiLabel - 4, l - 8, tinggiLabel, 2.5), MERAH, 0) +
        teks(x + l / 2, y + t - 4 - tinggiLabel / 2 + uk * 0.36, "PDF", uk)
    );
};
// Lembar kertas kecil bergaris (x, y = pojok kiri atas).
const kertas = (x, y, l = 30, t = 38, putar = 0) => {
    const garis = [];
    for (let i = 0; i < Math.floor((t - 12) / 6); i++) garis.push(`M${x + 6} ${y + 9 + i * 6}h${l - 12 - (i % 2) * 6}`);
    return grup(P(kotak(x, y, l, t, 3)) + G(garis.join(""), 2), `rotate(${putar} ${x + l / 2} ${y + t / 2})`);
};
const layarHp = (l, t) =>
    P(kotak(-l / 2, -t / 2, l, t, 5), TINTA) +
    P(kotak(-l / 2 + 3.5, -t / 2 + 5, l - 7, t - 12, 2), PUTIH, 0) +
    P(kotak(-l / 2 + 6.5, -t / 2 + 8, l - 13, 6, 1.5), BIRU, 0) +
    G(`M${-l / 2 + 6.5} ${-t / 2 + 19}h${l - 13}M${-l / 2 + 6.5} ${-t / 2 + 24}h${l - 17}`, 1.6);
const printer = (x, y, s = 1) =>
    grup(
        P(kotak(-14, -14, 28, 24, 2)) +
            G("M-9 -8h18M-9 -3h13", 2) +
            P(kotak(-30, 0, 60, 28, 6)) +
            G("M-20 8h40", 2.8) +
            titik(20, 19, 2.6) +
            P("M-20 28H20L16 34H-16Z", TINTA, 2),
        `translate(${x} ${y}) scale(${s})`,
    );
const BAWAAN = {
    pdf: () => grup(lembarPdf(-17, 38, 34, 44), "rotate(-5 0 60)") + tgn(-19, 62) + tgn(19, 58),
    kertasAngkat: () => T("M34 64Q48 40 44 14", 8) + grup(lembarPdf(-13, -30, 26, 34, 7), "translate(46 -2) rotate(10)") + tgn(44, 12),
    hpAngkat: () => T("M-34 64Q-48 40 -42 18", 8) + grup(layarHp(20, 34), "translate(-44 4) rotate(-12)") + tgn(-42, 18),
    hpDada: () => grup(layarHp(24, 40), "translate(0 58) rotate(-6)") + tgn(-13, 66) + tgn(13, 62),
    tumpukan: () => kertas(-21, 46, 42, 32, -8) + kertas(-19, 42, 40, 32, 5) + kertas(-20, 38, 40, 34, -2) + tgn(-23, 64) + tgn(23, 60),
    map: () => P(kotak(-16, 36, 30, 22, 2)) + P("M-25 44H-9L-5 49H25V82H-25Z", AMBER) + P(kotak(-11, 60, 22, 9, 2), PUTIH, 0) + tgn(-26, 68) + tgn(26, 64),
    printer: () => printer(0, 46) + tgn(-31, 62) + tgn(31, 62),
    laptop: () =>
        P(kotak(-28, 38, 56, 36, 4), TINTA) +
        P(kotak(-23, 42, 46, 27, 2), PUTIH, 0) +
        P("M-7 46H3L7 50V64H-7Z", PUTIH, 1.8) +
        P(kotak(-5, 57, 10, 4, 1), TINTA, 0) +
        P("M-34 74H34L30 81H-30Z") +
        tgn(-33, 77) +
        tgn(33, 77),
    klip: () =>
        P(kotak(-17, 38, 34, 46, 4)) +
        P(kotak(-8, 34, 16, 8, 2.5), TINTA) +
        G("M-10 53l3 3 5 -6M-10 66l3 3 5 -6", 2.2) +
        G("M2 52h8M2 65h8M-10 77h20", 2) +
        tgn(-18, 70) +
        tgn(18, 58),
    stabilo: () =>
        T("M-34 64Q-48 40 -42 18", 8) +
        grup(P(kotak(-5, -14, 10, 30, 3), AMBER) + P("M-4 -14H4L2.5 -20H-2.5Z", TINTA, 1.6) + P(kotak(-5, 8, 10, 8, 2), TINTA), "translate(-43 2) rotate(-16)") +
        tgn(-42, 16),
    buku: () => P(kotak(-22, 40, 44, 40, 3), BIRU) + P(kotak(-14, 48, 28, 12, 2), PUTIH, 0) + G("M-9 52h18M-9 56h12", 1.6) + tgn(-23, 62) + tgn(23, 58),
};

// --- PRNG benih tetap (mulberry32)
function acak(benih) {
    let a = benih >>> 0;
    return () => {
        a = (a + 0x6d2b79f5) >>> 0;
        let t = a;
        t = Math.imul(t ^ (t >>> 15), t | 1);
        t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
        return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
    };
}

const svg = (vb, isi, label = "") =>
    `<svg xmlns="http://www.w3.org/2000/svg" viewBox="${vb}"${label ? ` role="img" aria-label="${label}"` : ""}>${isi}</svg>\n`;

// --- Kerumunan untuk latar hero
function kerumunan(sisip = false) {
    const r = acak(20261106);
    const pilih = (a) => a[Math.floor(r() * a.length)];
    const daftarRambut = ["pendek", "bob", "samping", "panjang", "kuncir", "jambul", "cepol", "keriting", "cepak", "topi", "pendek", "panjang"];
    const daftarBaju = ["kemeja", "kemeja", "dasi", "dasi", "seragam", "seragam", "batik", "hoodieHitam", "hoodiePutih", "jas", "bergaris", "sweater", "kaos"];
    const daftarBawaan = ["pdf", "pdf", "pdf", "kertasAngkat", "hpAngkat", "hpDada", "hpDada", "tumpukan", "map", "map", "printer", "laptop", "klip", "stabilo", "buku", null];
    const priaBisa = new Set(["pendek", "samping", "jambul", "cepak", "keriting"]);
    const varian = [];
    for (let i = 0; i < 44; i++) {
        const hijab = i % 5 === 2 ? (r() < 0.5 ? "hitam" : "putih") : null;
        const rambut = daftarRambut[i % daftarRambut.length];
        const baju = pilih(daftarBaju);
        const bawa = pilih(daftarBawaan);
        const o = {
            rambut,
            hijab,
            wajah: pilih(["titik", "titik", "titik", "senang", "besar"]),
            mulut: pilih(["senyum", "senyum", "senyum", "tawa", "o"]),
            kacamata: r() < 0.22,
            headset: !hijab && r() < 0.07,
            toga: !hijab && rambut !== "topi" && rambut !== "cepol" && r() < 0.08,
            jenggot: !hijab && priaBisa.has(rambut) && r() < 0.18,
        };
        let tambahan = "";
        if (!["hoodieHitam", "hoodiePutih"].includes(baju) && r() < 0.2) tambahan += lanyard(GELAP.has(baju));
        else if (["kaos", "bergaris", "hoodiePutih", "seragam"].includes(baju) && r() < 0.35) tambahan += ransel();
        varian.push(`<g id="k${i}">${BAJU[baju](i)}${tambahan}<g transform="scale(1.1)">${kepalaOrang(o)}</g>${bawa ? BAWAAN[bawa]() : ""}</g>`);
    }
    const L = 1600;
    const TG = 1000;
    const jarakX = 112;
    const jarakY = 90;
    // Versi sisip (inline di HTML beranda) butuh id berawalan agar tak bentrok.
    const pre = sisip ? "kr-" : "";
    const defs = varian
        .join("")
        .replace(/id="([a-z]+\d+)"/g, `id="${pre}$1"`)
        .replace(/url\(#([a-z]+\d+)\)/g, `url(#${pre}$1)`);
    // Petak sentuh 3x3 per figur (tak ikut bergeser), dipakai CSS untuk arah menghindar.
    const ZONA = [0, 1, 2]
        .flatMap((rb) => [0, 1, 2].map((kl) => `<rect class="z${rb * 3 + kl}" x="${n(-jarakX / 2 + (kl * jarakX) / 3)}" y="${-50 + rb * 30}" width="37.4" height="30"/>`))
        .join("");
    let isi = "";
    let baris = 0;
    for (let y = -30; y < TG + 60; y += jarakY, baris++) {
        const sel = [];
        for (let x = -50 + (baris % 2) * (jarakX / 2); x < L + 60; x += jarakX) {
            sel.push({ bx: x, by: y, x: x + (r() - 0.5) * 20, y: y + (r() - 0.5) * 14, s: 0.88 + r() * 0.16, rot: (r() - 0.5) * 10, v: Math.floor(r() * varian.length) });
        }
        // Urut kiri ke kanan: tetangga di HTML = tetangga di layar (dipakai efek menyibak).
        sel.sort((a, b) => a.bx - b.bx);
        for (const c of sel) {
            if (!sisip) {
                isi += `<use href="#k${c.v}" transform="translate(${n(c.x)} ${n(c.y)}) rotate(${n(c.rot)}) scale(${n(c.s)})"/>`;
                continue;
            }
            isi +=
                `<g class="o" transform="translate(${n(c.bx)} ${c.by})">${ZONA}` +
                `<g class="f" fill-opacity="1"><use href="#kr-k${c.v}" transform="translate(${n(c.x - c.bx)} ${n(c.y - c.by)}) rotate(${n(c.rot)}) scale(${n(c.s)})"/></g></g>`;
        }
    }
    const alas = `<rect width="${L}" height="${TG}" fill="${LATAR}"/>`;
    if (sisip)
        return `<svg class="hero-pola kr" viewBox="0 0 ${L} ${TG}" preserveAspectRatio="xMidYMid slice" aria-hidden="true" focusable="false"><defs>${defs}</defs>${alas}<g fill-opacity="0">${isi}</g></svg>`;
    return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${L} ${TG}" preserveAspectRatio="xMidYMid slice"><defs>${defs}</defs>${alas}${isi}</svg>\n`;
}

// Latar hero versi sisip: tiap figur menghindar dari kursor (CSS murni, lihat .kr di site.css).
export const kerumunanSisip = () => kerumunan(true);

// Merek di pil navigasi: tanda ikon app tanpa ubin latar (ubin merah terlihat kotak di
// pil): lembar biru miring di belakang, kertas putih berlipat, baris teks biru, petir
// amber berpendar. Jalur sama dengan branding/sumber buat_logo.kilat(), dipotong ke
// halaman saja dan diberi kedalaman (bayangan, kilau) agar tidak datar.
const merek = () => {
    const HAL = "M350 248H576L708 380V730A34 34 0 0 1 674 764H350A34 34 0 0 1 316 730V282A34 34 0 0 1 350 248Z";
    const PETIR = "M506 444L603.2 444L527.6 589.8L608.6 589.8L446.6 822L484.4 665.4L403.4 665.4Z";
    const defs =
        `<linearGradient id="kertas" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#ffffff"/><stop offset=".55" stop-color="#f4f6fa"/><stop offset="1" stop-color="#d9e0ea"/></linearGradient>` +
        `<linearGradient id="lipat" x1="0" y1="1" x2="1" y2="0"><stop offset="0" stop-color="#bfc9d7"/><stop offset=".6" stop-color="#e8edf3"/><stop offset="1" stop-color="#ffffff"/></linearGradient>` +
        `<linearGradient id="lembar" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#4febdf"/><stop offset=".5" stop-color="#18a6dc"/><stop offset="1" stop-color="#0a57c2"/></linearGradient>` +
        `<linearGradient id="baris" gradientUnits="userSpaceOnUse" x1="368" y1="0" x2="604" y2="0"><stop offset="0" stop-color="#1fd3d0"/><stop offset="1" stop-color="#0b63cc"/></linearGradient>` +
        `<linearGradient id="kilat" x1=".2" y1="0" x2=".55" y2="1"><stop offset="0" stop-color="#fff6b8"/><stop offset=".28" stop-color="#ffd449"/><stop offset=".68" stop-color="#ff9c19"/><stop offset="1" stop-color="#ff6200"/></linearGradient>` +
        `<linearGradient id="kilau" x1="0" y1="0" x2=".4" y2="1"><stop offset="0" stop-color="#ffffff" stop-opacity=".75"/><stop offset=".45" stop-color="#fff3c0" stop-opacity=".18"/><stop offset=".7" stop-color="#fff3c0" stop-opacity="0"/></linearGradient>` +
        `<filter id="bayang" x="-40%" y="-40%" width="180%" height="190%"><feDropShadow dx="0" dy="22" stdDeviation="22" flood-color="#0a2a5c" flood-opacity=".38"/></filter>` +
        `<filter id="bayangPetir" x="-50%" y="-50%" width="200%" height="200%"><feDropShadow dx="0" dy="14" stdDeviation="12" flood-color="#7a2600" flood-opacity=".45"/></filter>` +
        `<filter id="pendar" x="-80%" y="-80%" width="260%" height="260%"><feGaussianBlur stdDeviation="26"/></filter>` +
        `<clipPath id="potong"><path d="${HAL}"/></clipPath>`;
    const isi =
        `<g transform="translate(30 -14) rotate(9 512 572)"><path d="${HAL}" fill="url(#lembar)" filter="url(#bayang)"/></g>` +
        `<path d="${HAL}" fill="url(#kertas)" filter="url(#bayang)"/>` +
        `<path d="${HAL}" fill="none" stroke="#0a2a5c" stroke-opacity=".14" stroke-width="5"/>` +
        `<g clip-path="url(#potong)" fill="url(#baris)"><rect x="368" y="314" width="150" height="30" rx="15"/><rect x="368" y="366" width="176" height="22" rx="11"/><rect x="368" y="414" width="236" height="22" rx="11"/></g>` +
        `<path d="M576 248V358Q576 380 598 380H708Z" fill="url(#lipat)"/>` +
        `<path d="${PETIR}" fill="#ffb21f" opacity=".7" filter="url(#pendar)"/>` +
        `<path d="${PETIR}" fill="url(#kilat)" stroke="url(#kilat)" stroke-width="20" stroke-linejoin="round" filter="url(#bayangPetir)"/>` +
        `<path d="${PETIR}" transform="translate(506 633) scale(.8) translate(-506 -633)" fill="url(#kilau)"/>` +
        `<path d="${PETIR}" fill="none" stroke="#b94800" stroke-opacity=".4" stroke-width="3" stroke-linejoin="round"/>`;
    return svg("222 214 640 640", `<defs>${defs}</defs>${isi}`);
};

// --- Tungkai & badan kecil untuk figur utuh
const kaki = (x1, y1, x2, y2, arah = 1) => T(`M${x1} ${y1}L${x2} ${y2}`, 7) + E(x2 + 3 * arah, y2 + 2, 8, 4.6);
const tangan = (d, x, y) => T(d, 7) + C(x, y, 5.2);
const BADAN_KECIL = "M-21 24C-30 48 -29 72 -19 80Q0 87 19 80C29 72 30 48 21 24Z";
const kemejaKecil = P(BADAN_KECIL) + G("M-10 26L0 37L10 26", 2.4) + titik(0, 48, 2.1) + titik(0, 60, 2.1);
const hoodieKecil = P(BADAN_KECIL, TINTA) + GP("M-14 28Q0 44 14 28", 2.4);
const tanah = (x1, x2, y) => G(`M${x1} ${y}H${x2}`, 2.6);
const petir = (x, y, s = 1) => grup(P("M3 -16L-9 2H0L-3 16L9 -2H0Z", AMBER, 2), `translate(${x} ${y}) scale(${s})`);
const orang = (o, t = "") => (t ? grup(kepalaOrang(o), t) : kepalaOrang(o));

// Gerak kecil SMIL di dalam SVG, hanya di varian <nama>-gerak.svg. Halaman memilih
// varian itu lewat <picture media="(prefers-reduced-motion: no-preference)">, jadi
// pengguna yang minta gerak dikurangi tetap mendapat gambar diam.
export const GERAK = ["maskot", "santai"];
// Lambaian sesekali: tiga ayunan cepat lalu diam, berulang tiap 5 detik.
const lambai = (isi, cx, cy, gerak) =>
    gerak
        ? `<g>${isi}<animateTransform attributeName="transform" type="rotate" values="0 ${cx} ${cy};-22 ${cx} ${cy};6 ${cx} ${cy};-18 ${cx} ${cy};0 ${cx} ${cy};0 ${cx} ${cy}" keyTimes="0;.07;.14;.21;.3;1" calcMode="spline" keySplines=".4 0 .6 1;.4 0 .6 1;.4 0 .6 1;.4 0 .6 1;0 0 1 1" dur="5s" repeatCount="indefinite"/></g>`
        : isi;
// Uap cangkir naik lalu memudar.
const uap = (isi, gerak) =>
    gerak
        ? `<g>${isi}<animate attributeName="opacity" values="0;1;1;0" keyTimes="0;.3;.6;1" dur="2.8s" repeatCount="indefinite"/><animateTransform attributeName="transform" type="translate" values="0 4;0 -5" dur="2.8s" repeatCount="indefinite"/></g>`
        : isi;

const FIGUR = {
    // Kartu hero: halaman berjalan sambil melambai, membawa petir.
    maskot: (gerak = false) =>
        svg(
            "-62 -66 124 150",
            kaki(-10, 34, -14, 62, -1) +
                kaki(10, 34, 15, 62) +
                tangan("M-27 4Q-42 10 -44 24", -44, 26) +
                KEPALA.halaman({ wajah: "senang", mulut: "tawa" }) +
                lambai(tangan("M27 0Q44 -8 46 -30", 46, -32), 27, 0, gerak) +
                petir(-46, 14, 0.9) +
                tanah(-40, 40, 70),
        ),

    // Judul: pelajar berseragam memanggul stabilo raksasa.
    stabilo: () =>
        svg(
            "-96 -66 196 146",
            kaki(-8, 50, -12, 66, -1) +
                kaki(8, 50, 13, 66) +
                P("M-21 0C-30 18 -30 44 -21 54H21C30 44 30 18 21 0Z") +
                G("M-9 2L0 13L9 2", 2.4) +
                titik(0, 24, 2.1) +
                titik(0, 36, 2.1) +
                grup(
                    P(kotak(-70, -11, 112, 22, 6), AMBER) +
                        P(kotak(30, -11, 26, 22, 5), BIRU) +
                        P("M-70 -7L-86 -3V3L-70 7Z") +
                        P("M-86 -3L-92 -1V1L-86 3Z", TINTA, 1.6) +
                        G("M-56 -11v22", 2.4),
                    "translate(4 18) rotate(-22)",
                ) +
                orang({ rambut: "kuncir", wajah: "senang", mulut: "tawa" }, "translate(-2 -27) scale(0.86)") +
                tangan("M-20 8Q-34 18 -28 30", -28, 30) +
                tangan("M19 4Q32 -4 40 2", 40, 3),
        ),

    // Judul: mahasiswi duduk memegang selembar PDF, printer di sampingnya.
    pegangPdf: () =>
        svg(
            "-62 -60 132 160",
            P("M-26 22C-42 54 -38 86 -20 92H20C38 86 42 54 26 22Z") +
                G("M-11 24L0 36L11 24", 2.4) +
                orang({ rambut: "panjang", wajah: "titik" }, "translate(0 -6)") +
                grup(lembarPdf(-17, 36, 34, 42), "rotate(-6 0 57)") +
                cermin(E(-17, 58, 7, 6)) +
                cermin(E(-14, 92, 9, 5)) +
                printer(50, 66, 0.62),
        ),

    // Cara kerja: anak kuliah berkerudung hoodie membaca tablet di pangkuan.
    bacaTablet: () =>
        svg(
            "-76 -66 160 150",
            E(0, 10, 46, 54) +
                G("M-22 0Q0 20 22 0", 2.6) +
                G("M-6 8v14M6 8v14", 2.2) +
                orang({ rambut: "keriting", wajah: "titik" }, "translate(0 -26)") +
                grup(P(kotak(-30, -14, 60, 40, 5)) + P(kotak(-25, -9, 50, 30, 2), "none", 2) + petir(0, 6, 0.55), "translate(0 34) rotate(-8)") +
                P("M-42 22C-56 34 -40 48 -26 44Z") +
                P("M42 18C58 30 44 46 28 42Z") +
                C(-26, 44, 5.5) +
                C(29, 42, 5.5) +
                E(-20, 62, 14, 6) +
                E(20, 62, 14, 6) +
                tanah(-72, 72, 70),
        ),

    // Pelajar bertopi di papan luncur, kertas beterbangan.
    skate: () =>
        svg(
            "-80 -62 170 186",
            kaki(-10, 74, -20, 94, -1) +
                kaki(10, 74, 22, 94) +
                tangan("M-18 34Q-38 34 -52 22", -52, 22) +
                hoodieKecil +
                orang({ rambut: "topi", wajah: "senang", mulut: "tawa" }) +
                tangan("M18 34Q36 30 50 12", 50, 10) +
                kertas(56, -34, 24, 30, 18) +
                P(kotak(-46, 98, 92, 10, 5)) +
                C(-30, 114, 6) +
                C(30, 114, 6),
        ),

    // Tiga kolom.
    gratis: () =>
        svg(
            "-60 -80 120 182",
            kaki(-9, 76, -13, 94, -1) +
                kaki(9, 76, 13, 94) +
                kemejaKecil +
                orang({ hijab: "putih", wajah: "senang" }) +
                grup(P("M0 14C-20 2 -22 -14 -12 -18C-6 -20 -2 -16 0 -12C2 -16 6 -20 12 -18C22 -14 20 2 0 14Z", MERAH), "translate(0 50) scale(1.15)") +
                tangan("M-22 36Q-30 50 -16 52", -16, 52) +
                tangan("M22 36Q30 50 16 52", 16, 52) +
                tanah(-44, 44, 100),
        ),
    diHp: () =>
        svg(
            "-66 -56 132 156",
            kaki(-10, 76, -14, 94, -1) +
                kaki(10, 76, 14, 94) +
                kemejaKecil +
                orang({ rambut: "samping", kacamata: true }) +
                grup(P(kotak(-20, -34, 40, 68, 8)) + P(kotak(-14, -24, 28, 44, 3), "none", 2) + titik(0, -29, 1.8) + P(kotak(-7, -4, 14, 11, 2), TINTA, 0) + G("M-4 -4v-4a4 4 0 0 1 8 0v4", 2.4), "translate(0 56) rotate(6)") +
                tangan("M-20 34Q-34 52 -16 64", -16, 64) +
                tangan("M20 34Q36 50 18 66", 18, 66) +
                tanah(-50, 50, 100),
        ),
    tanpaIklan: () =>
        svg(
            "-66 -56 132 156",
            kaki(-10, 76, -14, 94, -1) +
                kaki(10, 76, 14, 94) +
                hoodieKecil +
                orang({ rambut: "cepol", wajah: "senang" }) +
                grup(
                    P("M0 -2C-12 -8 -26 -8 -36 -4V26C-26 22 -12 22 0 28Z") +
                        P("M0 -2C12 -8 26 -8 36 -4V26C26 22 12 22 0 28Z") +
                        G("M-30 4q12 -3 24 1M-30 11q12 -3 24 1M6 5q12 -4 24 -1M6 12q12 -4 24 -1", 2),
                    "translate(0 52)",
                ) +
                C(-34, 60, 5.2) +
                C(34, 60, 5.2) +
                tanah(-50, 50, 100),
        ),

    // Bento.
    tumpuk: () => {
        const satu = (y, rot, w) => grup(KEPALA.halaman({ wajah: w }), `translate(0 ${y}) rotate(${rot})`);
        return svg(
            "-62 -150 124 296",
            kaki(-10, 116, -14, 140, -1) +
                kaki(10, 116, 14, 140) +
                satu(84, 3, "titik") +
                satu(14, -4, "senang") +
                satu(-56, 4, "besar") +
                satu(-114, -3, "tidur") +
                tangan("M-28 84Q-44 64 -30 44", -30, 44) +
                tangan("M28 84Q44 64 30 44", 30, 44),
        );
    },
    pindai: () =>
        svg(
            "-90 -70 190 180",
            kaki(-12, 44, -16, 78, -1) +
                kaki(12, 44, 22, 76) +
                G("M-20 -54l-12 -12M-6 -60v-14M10 -58l8 -12", 2.6) +
                tangan("M-26 -4Q-44 10 -40 32", -40, 34) +
                KEPALA.hp({ wajah: "besar", mulut: "tawa" }) +
                tangan("M26 -6Q46 -12 54 6", 54, 8) +
                kertas(50, -2, 32, 42, 12),
        ),
    pensil: () =>
        svg(
            "-60 -110 130 220",
            kaki(-8, 70, -14, 98, -1) +
                kaki(8, 70, 16, 98) +
                tangan("M-16 0Q-36 6 -40 28", -40, 30) +
                P("M-16 -56H16V70H-16Z") +
                P("M-16 -56L0 -96L16 -56Z") +
                P("M-5 -82L0 -96L5 -82Z", TINTA, 2) +
                P(kotak(-16, 58, 32, 18, 3), TINTA) +
                G("M-5 -56V60M5 -56V60", 2) +
                grup(wajah("titik", { j: 9, mulut: "senyum" }), "translate(0 -18)") +
                tangan("M16 0Q34 -6 40 -26", 40, -28) +
                G("M48 -34l10 -6M50 -24l12 -1", 2.4),
        ),
    gembok: () =>
        svg(
            "-70 -92 160 196",
            kaki(-12, 46, -18, 76, -1) +
                kaki(12, 46, 20, 76) +
                T("M-20 -18V-40A20 20 0 0 1 20 -40V-18", 9) +
                P(kotak(-34, -22, 68, 70, 12)) +
                grup(wajah("besar", { mulut: "senyum", j: 12 }), "translate(0 4)") +
                tangan("M-34 18Q-50 24 -50 40", -50, 42) +
                tangan("M34 14Q52 4 58 -16", 58, -18) +
                grup(C(0, 0, 13, TINTA) + C(0, 0, 5, PUTIH, 0) + P("M10 -4H60V4H52V14H46V4H40V12H34V4H10Z", TINTA, 2), "translate(54 -30) rotate(-38)"),
        ),
    word: () =>
        svg(
            "-74 -66 150 164",
            T("M-10 34Q-22 50 -40 50", 7) +
                E(-44, 52, 8, 4.6) +
                T("M10 34Q18 56 10 74", 7) +
                E(14, 76, 8, 4.6) +
                tangan("M-26 -4Q-46 -14 -50 -32", -50, -34) +
                KEPALA.halaman({ wajah: "titik", mulut: "tawa" }) +
                G("M-15 -3l5 17 5 -12 5 12 5 -17", 3.4) +
                tangan("M26 2Q44 14 54 2", 54, 0) +
                G("M-58 18h-12M-56 28h-8M-60 8h-6", 2.4),
        ),
    // Kompres: halaman gepeng menahan pelat pengepres di atas kepalanya.
    kompres: () =>
        svg(
            "-74 -62 148 152",
            tanah(-60, 60, 80) +
                kaki(-12, 54, -16, 76, -1) +
                kaki(12, 54, 16, 76) +
                T("M0 -2V-40", 8) +
                P(kotak(-28, -54, 56, 13, 6.5), AMBER) +
                P(kotak(-48, -2, 96, 13, 5), BIRU) +
                P(kotak(-38, 14, 76, 42, 7)) +
                G("M-28 23h22M-28 30h13", 2.2) +
                grup(wajah("tidur", { mulut: "w", j: 12 }), "translate(4 38)") +
                tangan("M-36 34Q-54 26 -46 6", -46, 4) +
                tangan("M36 34Q54 26 46 6", 46, 4) +
                G("M-60 36h-10M-58 46h-7M60 36h10M58 46h7", 2.4),
        ),

    // Baca keras: pemuda berheadset mendengarkan PDF dibacakan.
    bacaKeras: () => {
        const not = (x, y, s = 1) => grup(E(0, 0, 6, 4.5, TINTA, 0, -20) + G("M5 -1V-22l8 4", 2.6), `translate(${x} ${y}) scale(${s})`);
        return svg(
            "-74 -76 150 170",
            P("M-30 22C-44 52 -40 80 -22 84H22C40 80 44 52 30 22Z", BIRU) +
                GP("M-14 28Q0 40 14 28", 2.6) +
                orang({ rambut: "jambul", wajah: "tidur", headset: true }, "translate(0 4)") +
                cermin(E(-18, 84, 10, 5)) +
                not(-52, -30) +
                not(50, -44, 0.85) +
                not(56, 6, 0.7),
        );
    },

    // Tanya jawab: bapak berkacamata santai memegang cangkir.
    santai: (gerak = false) =>
        svg(
            "-92 -72 184 170",
            P("M-70 90C-84 40 -60 14 -30 18H30C60 14 84 40 70 90Z") +
                G("M-14 20L0 34L14 20", 2.6) +
                orang({ rambut: "pendek", wajah: "tidur", jenggot: true }, "translate(0 -12)") +
                G("M50 34Q62 62 50 88", 2.6) +
                grup(P("M-10 -14H12V4A8 8 0 0 1 4 12H-2A8 8 0 0 1 -10 4Z") + G("M12 -8q8 0 8 6t-8 6", 2.8) + uap(G("M-4 -22q-3 -4 0 -8M4 -22q-3 -4 0 -8", 2.2), gerak), "translate(16 52)") +
                T("M-52 40Q-36 74 2 62", 11) +
                C(4, 60, 7.5) +
                tanah(-86, 86, 92),
        ),
};

// Avatar kartu "untuk siapa": kepala dan bahu di dalam lingkaran.
function avatar(o, baju) {
    return svg(
        "-50 -50 100 100",
        `<clipPath id="a"><circle r="48"/></clipPath><circle r="48" fill="${LATAR}"/><g clip-path="url(#a)"><g transform="translate(0 4) scale(0.74)">${BAJU[baju](1)}<g transform="scale(1.1)">${kepalaOrang(o)}</g></g></g>`,
    );
}
const AVATAR = {
    "avatar-mahasiswa": () => avatar({ hijab: "putih", wajah: "senang" }, "jas"),
    "avatar-kantor": () => avatar({ rambut: "samping" }, "dasi"),
    "avatar-guru": () => avatar({ rambut: "cepol", kacamata: true }, "batik"),
    "avatar-berkas": () => avatar({ rambut: "keriting", mulut: "tawa" }, "kemeja"),
};

export function buatGambar(PUBLIC) {
    const dir = join(PUBLIC, "img", "doodle");
    // Folder ini sepenuhnya hasil build: bersihkan dulu agar gambar lama tak ikut terbit.
    rmSync(dir, { recursive: true, force: true });
    mkdirSync(dir, { recursive: true });
    const tulis = (nama, isi) => writeFileSync(join(dir, `${nama}.svg`), isi);
    tulis("kerumunan", kerumunan());
    tulis("merek", merek());
    for (const [nama, f] of Object.entries(FIGUR)) tulis(nama, f());
    for (const nama of GERAK) tulis(`${nama}-gerak`, FIGUR[nama](true));
    for (const [nama, f] of Object.entries(AVATAR)) tulis(nama, f());
    return [...Object.keys(FIGUR), ...GERAK.map((n) => `${n}-gerak`), "kerumunan", "merek", ...Object.keys(AVATAR)];
}
