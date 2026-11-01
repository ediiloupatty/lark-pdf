// node --test test/  (Node 22.13+: node:sqlite tanpa flag)
// SQLite Node meniru ctx.storage.sql Durable Object: exec(kueri, ...nilai).toArray().
import { test } from "node:test";
import assert from "node:assert/strict";
import { DatabaseSync } from "node:sqlite";
import { Penghitung, versiSah, zonaSah } from "../src/penghitung.js";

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

// 1 Nov 2026 10:00:00 UTC, tepat di awal menit.
const T0 = Date.UTC(2026, 10, 1, 10, 0, 0);

test("aktif sekarang = detak dalam 60 detik terakhir", () => {
  const p = new Penghitung(sqlPalsu(), T0 - 3_600_000);
  // Tiga perangkat, masing-masing tiap 60 detik selama 3 menit.
  for (let menit = 0; menit < 3; menit++) {
    for (const geser of [1_000, 20_000, 45_000]) p.detak("0.1.0", menit === 0, T0 + menit * 60_000 + geser);
  }
  assert.equal(p.sekarang(T0 + 2 * 60_000 + 50_000), 3);
  // Satu perangkat berhenti: detak terakhirnya (t+2:01) lewat dari jendela.
  assert.equal(p.sekarang(T0 + 3 * 60_000 + 5_000), 2);
  assert.equal(p.sekarang(T0 + 10 * 60_000), 0);
});

test("detak yang terlambat sedikit tak hilang; ganda hanya sesaat", () => {
  const p = new Penghitung(sqlPalsu(), T0 - 3_600_000);
  p.detak("0.1.0", true, T0);
  p.detak("0.1.0", false, T0 + 60_400); // jeda 60 dtk + waktu kirim
  assert.equal(p.sekarang(T0 + 60_400), 2); // keduanya dalam jendela 61 detik selama ~1 detik
  assert.equal(p.sekarang(T0 + 61_500), 1);
  assert.equal(p.sekarang(T0 + 120_000), 1);
});

test("objek baru memakai menit penuh terakhir sampai jendelanya penuh", () => {
  const sql = sqlPalsu();
  const lama = new Penghitung(sql, T0 - 3_600_000);
  for (let i = 0; i < 4; i++) lama.detak("0.1.0", false, T0 + i * 10_000);
  // Deploy: objek dibuat ulang dengan memori kosong, tabel tetap.
  const baru = new Penghitung(sql, T0 + 60_500);
  assert.equal(baru.sekarang(T0 + 61_000), 4);
  assert.equal(baru.sekarang(T0 + 121_000), 0);
});

test("ringkasan: sesi, puncak per hari mengikuti zona, 60 menit, versi", () => {
  const p = new Penghitung(sqlPalsu(), T0 - 3_600_000);
  // 15:30 UTC 31 Okt = 23:30 WITA 31 Okt; 16:30 UTC 31 Okt = 00:30 WITA 1 Nov.
  p.detak("0.1.0", true, Date.UTC(2026, 9, 31, 15, 30));
  p.detak("0.1.0", true, Date.UTC(2026, 9, 31, 16, 30));
  p.detak("0.2.0", true, Date.UTC(2026, 9, 31, 16, 30, 10));
  p.detak("0.2.0", false, T0 - 60_000);
  p.detak("0.2.0", false, T0 - 50_000);

  const wita = p.ringkasan(T0, 480);
  assert.equal(wita.hari.length, 14);
  assert.deepEqual(wita.hari.at(-1), { tanggal: "2026-11-01", buka: 2, puncak: 2 });
  assert.deepEqual(wita.hari.at(-2), { tanggal: "2026-10-31", buka: 1, puncak: 1 });
  assert.equal(wita.bukaHariIni, 2);
  assert.equal(wita.sekarang, 2);
  assert.equal(wita.menit.length, 60);
  assert.equal(wita.menit.at(-1), 2); // menit 09:59 UTC
  assert.deepEqual(wita.versi, [
    { versi: "0.1.0", buka: 2 },
    { versi: "0.2.0", buka: 1 },
  ]);

  const utc = p.ringkasan(T0, 0);
  assert.equal(utc.hari.at(-1).tanggal, "2026-11-01");
  assert.equal(utc.bukaHariIni, 0);
  assert.equal(utc.hari.at(-2).buka, 3);
});

test("data lebih tua dari 40 hari dibuang", () => {
  const sql = sqlPalsu();
  const p = new Penghitung(sql, T0 - 3_600_000);
  p.detak("0.1.0", true, T0 - 41 * 86_400_000);
  p.detak("0.1.0", true, T0);
  const sisa = sql.exec("SELECT COUNT(*) AS n FROM menit").toArray()[0].n;
  assert.equal(Number(sisa), 1);
});

test("versi dan zona yang aneh dinormalkan", () => {
  assert.equal(versiSah("0.1.0"), "0.1.0");
  assert.equal(versiSah("1.2.3.4"), "1.2.3.4");
  assert.equal(versiSah("<script>"), "lain");
  assert.equal(versiSah(42), "lain");
  assert.equal(zonaSah("480"), 480);
  assert.equal(zonaSah("-300"), -300);
  assert.equal(zonaSah("9999"), 0);
  assert.equal(zonaSah(null), 0);
});
