// node --test test/  (Node 22.13+: node:sqlite tanpa flag)
import { test } from "node:test";
import assert from "node:assert/strict";
import { DatabaseSync } from "node:sqlite";
import { KotakLaporan, rapikan, BATAS_TOTAL } from "../src/laporan.js";

function sqlPalsu() {
  const db = new DatabaseSync(":memory:");
  return {
    exec(kueri, ...nilai) {
      const st = db.prepare(kueri);
      const baris = /^\s*select/i.test(kueri) ? st.all(...nilai) : (st.run(...nilai), []);
      return { toArray: () => baris };
    },
  };
}

const T0 = Date.UTC(2026, 10, 13, 12, 0, 0);
const HARI = 86_400_000;
let urut = 0;
const uuid = () => `00000000-0000-4000-8000-${String(++urut).padStart(12, "0")}`;

function isi(tambahan = {}) {
  return {
    id: uuid(),
    jenis: "masalah",
    pesan: "Halaman 3 kosong saat dibuka",
    kontak: "",
    app: { versi: "1.1.0", kode: 3 },
    perangkat: { merek: "Google", model: "Pixel 8", android: "16", sdk: 36, bahasa: "id-ID", abi: "arm64-v8a" },
    ...tambahan,
  };
}

test("rapikan menerima laporan sah dan membuang bidang asing", () => {
  const { laporan, galat } = rapikan({ ...isi(), ip: "1.2.3.4", namaBerkas: "rahasia.pdf" });
  assert.equal(galat, undefined);
  assert.equal(laporan.jenis, "masalah");
  assert.equal(laporan.versi, "1.1.0");
  assert.equal(laporan.perangkat.model, "Pixel 8");
  assert.equal("ip" in laporan, false);
  assert.equal("namaBerkas" in laporan, false);
});

test("rapikan menolak isi tak sah", () => {
  assert.ok(rapikan(null).galat);
  assert.ok(rapikan([]).galat);
  assert.ok(rapikan(isi({ id: "bukan-uuid" })).galat);
  assert.ok(rapikan(isi({ jenis: "lain" })).galat);
  assert.ok(rapikan(isi({ pesan: "   " })).galat, "masalah tanpa pesan");
  assert.ok(rapikan(isi({ jenis: "crash", pesan: "", crash: { jejak: "" } })).galat, "crash tanpa jejak");
});

test("crash boleh tanpa pesan; sebab tak dikenal jadi java; jejak dipotong 32 KB", () => {
  const { laporan } = rapikan(isi({ jenis: "crash", pesan: "", crash: { sebab: "aneh", proses: "com.larkpdf.app", waktu: T0, jejak: "x".repeat(40_000) } }));
  assert.equal(laporan.crash.sebab, "java");
  assert.equal(laporan.crash.jejak.length, 32_000);
  assert.equal(laporan.pesan, "");
});

test("email hanya disimpan bila bentuknya email; teks dipotong", () => {
  assert.equal(rapikan(isi({ kontak: "nama@contoh.com" })).laporan.kontak, "nama@contoh.com");
  assert.equal(rapikan(isi({ kontak: "bukan email" })).laporan.kontak, "");
  assert.equal(rapikan(isi({ kontak: "<script>@x.y" })).laporan.kontak, "");
  assert.equal(rapikan(isi({ pesan: "a".repeat(5000) })).laporan.pesan.length, 4000);
  assert.equal(rapikan(isi({ app: { versi: "1.0.0-beta", kode: -1 } })).laporan.versi, "lain");
  assert.equal(rapikan(isi({ app: { versi: "1.0.0", kode: -1 } })).laporan.kode, null);
});

test("kiriman ulang dengan id sama tak menggandakan", () => {
  const k = new KotakLaporan(sqlPalsu());
  const { laporan } = rapikan(isi());
  assert.equal(k.simpan(laporan, T0), "baru");
  assert.equal(k.simpan(laporan, T0 + 1000), "ganda");
  assert.deepEqual(k.hitung(), { baru: 1, total: 1 });
});

test("daftar terbaru dulu, saring status, halaman berikutnya lewat sebelum", () => {
  const k = new KotakLaporan(sqlPalsu());
  for (let i = 0; i < 5; i++) k.simpan(rapikan(isi({ pesan: `laporan ${i}` })).laporan, T0 + i);
  const semua = k.daftar({ batas: 3 });
  assert.deepEqual(semua.map((l) => l.ringkas), ["laporan 4", "laporan 3", "laporan 2"]);
  const lanjut = k.daftar({ batas: 3, sebelum: semua[2].no });
  assert.deepEqual(lanjut.map((l) => l.ringkas), ["laporan 1", "laporan 0"]);

  assert.equal(k.aturStatus(semua[0].no, "selesai"), true);
  assert.equal(k.aturStatus(semua[0].no, "aneh"), false);
  assert.equal(k.aturStatus(9999, "selesai"), false);
  assert.equal(k.daftar({ status: "baru" }).length, 4);
  assert.deepEqual(k.daftar({ status: "selesai" }).map((l) => l.ringkas), ["laporan 4"]);
  assert.deepEqual(k.hitung(), { baru: 4, total: 5 });
});

test("ambil memuat isi lengkap termasuk jejak crash; hapus membuang", () => {
  const k = new KotakLaporan(sqlPalsu());
  const l = rapikan(isi({ jenis: "crash", pesan: "", kontak: "a@b.co", crash: { sebab: "native", proses: "com.larkpdf.app", waktu: T0, jejak: "SIGSEGV" } })).laporan;
  k.simpan(l, T0);
  const [ringkas] = k.daftar();
  assert.equal(ringkas.sebab, "native");
  assert.equal(ringkas.adaKontak, true);
  const penuh = k.ambil(ringkas.no);
  assert.equal(penuh.crash.jejak, "SIGSEGV");
  assert.equal(penuh.kontak, "a@b.co");
  assert.equal(k.hapus(ringkas.no), true);
  assert.equal(k.ambil(ringkas.no), null);
  assert.equal(k.hapus(ringkas.no), false);
});

test("laporan lebih tua dari 180 hari dibuang", () => {
  const k = new KotakLaporan(sqlPalsu());
  k.simpan(rapikan(isi({ pesan: "lama" })).laporan, T0);
  k.simpan(rapikan(isi({ pesan: "baru" })).laporan, T0 + 181 * HARI);
  assert.deepEqual(k.daftar().map((l) => l.ringkas), ["baru"]);
});

test("kotak penuh menolak laporan baru", () => {
  const sql = sqlPalsu();
  const k = new KotakLaporan(sql);
  // Isi langsung lewat SQL agar cepat.
  for (let i = 0; i < BATAS_TOTAL; i++) {
    sql.exec(
      "INSERT INTO laporan (id, t, jenis, pesan, kontak, versi, kode, perangkat) VALUES (?, ?, 'saran', 'x', '', '1.0.0', 1, '{}')",
      `id-${i}`,
      T0,
    );
  }
  assert.equal(k.simpan(rapikan(isi()).laporan, T0), "penuh");
});
