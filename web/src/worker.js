// Worker situs Lark PDF. Halaman statis dilayani langsung dari public/ (assets);
// hanya /api/* yang sampai ke sini (run_worker_first di wrangler.jsonc).
//
//   POST /api/detak            detak anonim dari app: {"v": "0.1.0", "m": true}
//   GET  /api/admin/ringkasan  untuk Lark Console, Authorization: Bearer <ADMIN_TOKEN>, ?zona=480
//
// Rahasia: ADMIN_TOKEN (wrangler secret put ADMIN_TOKEN).

import { DurableObject } from "cloudflare:workers";
import { Penghitung, versiSah, zonaSah } from "./penghitung.js";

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

const BATAS_ISI = 256;

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (url.pathname === "/api/detak") return detak(request, env);
    if (url.pathname === "/api/admin/ringkasan") return ringkasan(request, env, url);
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
  return json(await hitungan(env).ringkasan(zonaSah(url.searchParams.get("zona"))));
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
