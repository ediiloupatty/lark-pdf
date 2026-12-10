// Hitungan perangkat aktif Lark PDF, tanpa ID.
//
// Selagi app tampil di layar, tiap perangkat mengirim satu detak per menit. Karena itu
// "aktif sekarang" = jumlah detak dalam 60 detik terakhir, dan jumlah detak dalam satu
// menit kalender = perangkat yang aktif pada menit itu. Yang disimpan hanya hitungan per
// menit dan versi app per jam; tak ada IP, User-Agent, negara, atau penanda perangkat.
//
// Berkas ini tanpa impor Cloudflare supaya bisa diuji di Node (test/penghitung.test.mjs).

/** Sama dengan jeda detak di app (Detak.kt). */
export const JEDA_DETIK = 60;
const MENIT_MS = 60_000;
const JAM_MS = 3_600_000;
const SIMPAN_HARI = 40;
const HARI_TAMPIL = 14;
const MENIT_TAMPIL = 60;
const JAM_VERSI = 7 * 24;

/** Versi app seperti 0.1.0; yang lain (atau kosong) dicatat "lain". */
export function versiSah(v) {
  return typeof v === "string" && /^\d{1,3}(\.\d{1,3}){1,3}$/.test(v) ? v : "lain";
}

/** Selisih zona waktu Console dalam menit (WITA = 480); di luar batas jadi UTC. */
export function zonaSah(teks) {
  const n = Number.parseInt(teks ?? "", 10);
  return Number.isInteger(n) && n >= -720 && n <= 840 ? n : 0;
}

export class Penghitung {
  /** [sql] = ctx.storage.sql Durable Object; [lahir] = waktu objek dibuat (ms). */
  constructor(sql, lahir) {
    this.sql = sql;
    this.lahir = lahir;
    // Detak per detik dalam jendela terakhir, hanya di memori. Objek baru dibuang Cloudflare
    // setelah lama tanpa permintaan, artinya tak ada perangkat aktif, jadi isinya memang kosong.
    this.perDetik = new Map();
    this.jamTerakhir = 0;
    sql.exec("CREATE TABLE IF NOT EXISTS menit (m INTEGER PRIMARY KEY, detak INTEGER NOT NULL, buka INTEGER NOT NULL)");
    sql.exec("CREATE TABLE IF NOT EXISTS versi (j INTEGER NOT NULL, versi TEXT NOT NULL, buka INTEGER NOT NULL, PRIMARY KEY (j, versi))");
  }

  /** Satu detak. [mulai] = detak pertama satu sesi (app dibuka lagi setelah 30 menit lebih). */
  detak(versi, mulai, t) {
    const s = Math.floor(t / 1000);
    this.perDetik.set(s, (this.perDetik.get(s) ?? 0) + 1);
    for (const k of this.perDetik.keys()) if (k < s - JEDA_DETIK) this.perDetik.delete(k);

    this.sql.exec(
      "INSERT INTO menit (m, detak, buka) VALUES (?, 1, ?) ON CONFLICT(m) DO UPDATE SET detak = detak + 1, buka = buka + excluded.buka",
      Math.floor(t / MENIT_MS),
      mulai ? 1 : 0,
    );
    const j = Math.floor(t / JAM_MS);
    if (mulai) {
      this.sql.exec(
        "INSERT INTO versi (j, versi, buka) VALUES (?, ?, 1) ON CONFLICT(j, versi) DO UPDATE SET buka = buka + 1",
        j,
        versiSah(versi),
      );
    }
    // Sekali per jam: buang yang lebih tua dari 40 hari.
    if (j !== this.jamTerakhir) {
      this.jamTerakhir = j;
      this.sql.exec("DELETE FROM menit WHERE m < ?", Math.floor(t / MENIT_MS) - SIMPAN_HARI * 1440);
      this.sql.exec("DELETE FROM versi WHERE j < ?", j - SIMPAN_HARI * 24);
    }
  }

  /** Perangkat aktif dalam 60 detik terakhir. */
  sekarang(t) {
    const s = Math.floor(t / 1000);
    let n = 0;
    // 61 detik (s-60..s): detak yang tiba sedikit lewat 60 detik dari detak sebelumnya tetap terhitung sekali.
    for (const [k, v] of this.perDetik) if (k >= s - JEDA_DETIK) n += v;
    if (t - this.lahir >= JEDA_DETIK * 1000) return n;
    // Objek baru hidup (mis. sesudah deploy): jendelanya belum penuh, pakai menit penuh terakhir.
    const lalu = this.sql.exec("SELECT detak FROM menit WHERE m = ?", Math.floor(t / MENIT_MS) - 1).toArray()[0];
    return Math.max(n, lalu?.detak ?? 0);
  }

  /** Ringkasan untuk Console. Batas hari mengikuti [zona] (menit dari UTC). */
  ringkasan(t, zona = 0) {
    const m = Math.floor(t / MENIT_MS);
    const hariIni = Math.floor((m + zona) / 1440);
    const awal = (hariIni - HARI_TAMPIL + 1) * 1440 - zona;

    const perHari = new Map();
    for (const r of this.sql.exec(
      // CAST: angka JS bisa terikat sebagai REAL, dan pembagian REAL tak membulatkan ke hari.
      "SELECT CAST((m + ?) / 1440 AS INTEGER) AS h, SUM(buka) AS buka, MAX(detak) AS puncak FROM menit WHERE m >= ? GROUP BY h",
      zona,
      awal,
    ).toArray()) {
      perHari.set(Number(r.h), { buka: Number(r.buka), puncak: Number(r.puncak) });
    }
    const hari = [];
    for (let h = hariIni - HARI_TAMPIL + 1; h <= hariIni; h++) {
      const isi = perHari.get(h) ?? { buka: 0, puncak: 0 };
      hari.push({ tanggal: new Date(h * 86_400_000).toISOString().slice(0, 10), ...isi });
    }

    // 60 menit penuh terakhir, tua ke baru; menit yang sedang berjalan belum lengkap.
    const perMenit = new Map();
    for (const r of this.sql.exec("SELECT m, detak FROM menit WHERE m >= ? AND m < ?", m - MENIT_TAMPIL, m).toArray()) {
      perMenit.set(Number(r.m), Number(r.detak));
    }
    const menit = [];
    for (let k = m - MENIT_TAMPIL; k < m; k++) menit.push(perMenit.get(k) ?? 0);

    const versi = this.sql.exec(
      "SELECT versi, SUM(buka) AS buka FROM versi WHERE j > ? GROUP BY versi ORDER BY buka DESC, versi DESC LIMIT 10",
      Math.floor(t / JAM_MS) - JAM_VERSI,
    ).toArray().map((r) => ({ versi: String(r.versi), buka: Number(r.buka) }));

    const sekarang = this.sekarang(t);
    const ini = hari[hari.length - 1];
    return {
      sekarang,
      puncakHariIni: Math.max(ini.puncak, sekarang),
      bukaHariIni: ini.buka,
      hari,
      menit,
      versi,
      jedaDetik: JEDA_DETIK,
      zona,
      waktu: t,
    };
  }
}
