// Worker situs Lark PDF. Halaman statis dilayani langsung dari public/ (assets);
// hanya /api/* yang sampai ke sini (run_worker_first di wrangler.jsonc).
//
//   POST /api/detak                 detak anonim dari app: {"v": "0.1.0", "m": true}
//   POST /api/laporan               laporan masalah/saran/crash dari app (lihat laporan.js)
//   GET  /api/admin/ringkasan       untuk Lark Console, Authorization: Bearer <ADMIN_TOKEN>, ?zona=480
//   GET  /api/admin/laporan         daftar laporan, ?status=baru&sebelum=<no>&batas=50
//   GET  /api/admin/laporan/<no>    satu laporan lengkap
//   POST /api/admin/laporan/<no>    {"status": "dibaca" | "selesai" | "baru"}
//   DELETE /api/admin/laporan/<no>
//   GET  /api/admin/                halaman pembaca laporan (token diketik di halaman)
//
// Rahasia: ADMIN_TOKEN (wrangler secret put ADMIN_TOKEN).

import { DurableObject } from "cloudflare:workers";
import { Penghitung, versiSah, zonaSah } from "./penghitung.js";
import { KotakLaporan, rapikan, BATAS_ISI as BATAS_LAPORAN } from "./laporan.js";
import halamanAdmin from "./admin.html";

/** Satu objek untuk seluruh dunia: cukup untuk ribuan detak per detik. */
export class Hitungan extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.penghitung = new Penghitung(ctx.storage.sql, Date.now());
  }

  detak(versi, mulai) {
    this.penghitung.detak(versi, mulai, Date.now());
  }

  ringkasan(zona) {
    return this.penghitung.ringkasan(Date.now(), zona);
  }
}

/** Laporan pengguna, satu objek untuk semua. */
export class Laporan extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.kotak = new KotakLaporan(ctx.storage.sql);
  }

  simpan(laporan) {
    return this.kotak.simpan(laporan, Date.now());
  }

  daftar(opsi) {
    return this.kotak.daftar(opsi);
  }

  ambil(no) {
    return this.kotak.ambil(no);
  }

  aturStatus(no, status) {
    return this.kotak.aturStatus(no, status);
  }

  hapus(no) {
    return this.kotak.hapus(no);
  }

  hitung() {
    return this.kotak.hitung();
  }
}

const BATAS_ISI = 256;

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (url.pathname === "/api/detak") return detak(request, env);
    if (url.pathname === "/api/laporan") return terimaLaporan(request, env);
    if (url.pathname === "/api/admin/ringkasan") return ringkasan(request, env, url);
    if (url.pathname === "/api/admin") return Response.redirect(new URL("/api/admin/", url), 301);
    if (url.pathname === "/api/admin/") return admin(request);
    if (url.pathname === "/api/admin/laporan") return daftarLaporan(request, env, url);
    const satu = url.pathname.match(/^\/api\/admin\/laporan\/(\d{1,12})$/);
    if (satu) return satuLaporan(request, env, Number(satu[1]));
    return json({ error: "Tidak ditemukan" }, 404);
  },
};

async function detak(request, env) {
  if (request.method !== "POST") return json({ error: "Hanya POST" }, 405, { allow: "POST" });
  // Content-Type JSON memaksa preflight CORS yang tak pernah dijawab, jadi halaman web lain
  // tak bisa mengirim detak lewat peramban pengunjungnya.
  if (!(request.headers.get("content-type") ?? "").toLowerCase().startsWith("application/json")) {
    return json({ error: "Harus application/json" }, 415);
  }
  // IP hanya jadi kunci batas sesaat di Cloudflare, tak pernah disimpan. Batasnya longgar
  // karena banyak HP di balik satu IP operator (CGNAT).
  const ip = request.headers.get("cf-connecting-ip");
  if (env.BATAS_DETAK && ip) {
    const { success } = await env.BATAS_DETAK.limit({ key: ip });
    if (!success) return json({ error: "Terlalu sering" }, 429);
  }
  const teks = await request.text();
  if (teks.length > BATAS_ISI) return json({ error: "Isi terlalu besar" }, 413);
  let isi;
  try {
    isi = JSON.parse(teks);
  } catch {
    return json({ error: "JSON tidak valid" }, 400);
  }
  await hitungan(env).detak(versiSah(isi?.v), isi?.m === true);
  return new Response(null, { status: 204, headers: { "cache-control": "no-store" } });
}

async function ringkasan(request, env, url) {
  if (request.method !== "GET") return json({ error: "Hanya GET" }, 405, { allow: "GET" });
  if (!env.ADMIN_TOKEN) return json({ error: "ADMIN_TOKEN belum diatur di Worker" }, 503);
  if (!(await tokenSah(request, env.ADMIN_TOKEN))) return json({ error: "Token tidak valid" }, 401);
  const [isi, laporan] = await Promise.all([
    hitungan(env).ringkasan(zonaSah(url.searchParams.get("zona"))),
    kotakLaporan(env).hitung(),
  ]);
  return json({ ...isi, laporanBaru: laporan.baru });
}

async function terimaLaporan(request, env) {
  if (request.method !== "POST") return json({ error: "Hanya POST" }, 405, { allow: "POST" });
  // Sama dengan detak: JSON memaksa preflight CORS yang tak dijawab, jadi peramban tak bisa mengirim.
  if (!(request.headers.get("content-type") ?? "").toLowerCase().startsWith("application/json")) {
    return json({ error: "Harus application/json" }, 415);
  }
  // IP hanya kunci batas sesaat di Cloudflare, tak disimpan bersama laporan.
  const ip = request.headers.get("cf-connecting-ip");
  if (env.BATAS_LAPOR && ip) {
    const { success } = await env.BATAS_LAPOR.limit({ key: ip });
    if (!success) return json({ error: "Terlalu sering" }, 429);
  }
  const teks = await request.text();
  if (teks.length > BATAS_LAPORAN) return json({ error: "Isi terlalu besar" }, 413);
  let isi;
  try {
    isi = JSON.parse(teks);
  } catch {
    return json({ error: "JSON tidak valid" }, 400);
  }
  const { laporan, galat } = rapikan(isi);
  if (galat) return json({ error: galat }, 400);
  const hasil = await kotakLaporan(env).simpan(laporan);
  if (hasil === "penuh") return json({ error: "Kotak laporan penuh" }, 503);
  // Kiriman ulang (ganda) juga 201: app cukup tahu laporannya sudah sampai.
  return json({ ok: true }, 201);
}

async function daftarLaporan(request, env, url) {
  const tolak = await bolehAdmin(request, env);
  if (tolak) return tolak;
  if (request.method !== "GET") return json({ error: "Hanya GET" }, 405, { allow: "GET" });
  const angka = (k) => {
    const v = url.searchParams.get(k);
    return v === null ? null : Number.parseInt(v, 10);
  };
  const [laporan, hitung] = await Promise.all([
    kotakLaporan(env).daftar({ sebelum: angka("sebelum"), batas: angka("batas") ?? 50, status: url.searchParams.get("status") }),
    kotakLaporan(env).hitung(),
  ]);
  return json({ laporan, ...hitung });
}

async function satuLaporan(request, env, no) {
  const tolak = await bolehAdmin(request, env);
  if (tolak) return tolak;
  const kotak = kotakLaporan(env);
  if (request.method === "GET") {
    const l = await kotak.ambil(no);
    return l ? json(l) : json({ error: "Tidak ditemukan" }, 404);
  }
  if (request.method === "DELETE") {
    return (await kotak.hapus(no)) ? new Response(null, { status: 204 }) : json({ error: "Tidak ditemukan" }, 404);
  }
  if (request.method === "POST") {
    let isi;
    try {
      isi = await request.json();
    } catch {
      return json({ error: "JSON tidak valid" }, 400);
    }
    return (await kotak.aturStatus(no, isi?.status)) ? json({ ok: true }) : json({ error: "Status atau laporan tidak dikenal" }, 400);
  }
  return json({ error: "Metode tidak didukung" }, 405, { allow: "GET, POST, DELETE" });
}

/** null bila token sah; selain itu respons penolakan. */
async function bolehAdmin(request, env) {
  if (!env.ADMIN_TOKEN) return json({ error: "ADMIN_TOKEN belum diatur di Worker" }, 503);
  if (!(await tokenSah(request, env.ADMIN_TOKEN))) return json({ error: "Token tidak valid" }, 401);
  return null;
}

/** Halaman pembaca laporan. Datanya diambil dengan token yang diketik di halaman itu sendiri. */
function admin(request) {
  if (request.method !== "GET") return json({ error: "Hanya GET" }, 405, { allow: "GET" });
  const nonce = btoa(String.fromCharCode(...crypto.getRandomValues(new Uint8Array(16))));
  return new Response(halamanAdmin.replaceAll("{{NONCE}}", nonce), {
    headers: {
      "content-type": "text/html; charset=utf-8",
      "cache-control": "no-store",
      "x-robots-tag": "noindex, nofollow",
      "referrer-policy": "no-referrer",
      "x-content-type-options": "nosniff",
      "x-frame-options": "DENY",
      "content-security-policy": `default-src 'none'; script-src 'nonce-${nonce}'; style-src 'nonce-${nonce}'; font-src 'self'; connect-src 'self'; img-src 'self' data:; base-uri 'none'; form-action 'none'; frame-ancestors 'none'`,
    },
  });
}

function kotakLaporan(env) {
  return env.LAPORAN.get(env.LAPORAN.idFromName("pusat"));
}

function hitungan(env) {
  return env.HITUNGAN.get(env.HITUNGAN.idFromName("pusat"));
}

async function tokenSah(request, kunci) {
  const header = request.headers.get("authorization") ?? "";
  const diberi = new TextEncoder().encode(header.startsWith("Bearer ") ? header.slice(7) : "");
  const benar = new TextEncoder().encode(kunci);
  if (diberi.byteLength !== benar.byteLength) return false;
  return crypto.subtle.timingSafeEqual(diberi, benar);
}

function json(isi, status = 200, tambahan = {}) {
  return new Response(JSON.stringify(isi), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store", ...tambahan },
  });
}
