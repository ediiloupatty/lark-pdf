// Laporan dari app Lark PDF: masalah atau saran yang dikirim pengguna lewat Setelan › Laporkan masalah,
// dan laporan crash yang pengguna setujui untuk dikirim. Hanya terkirim saat pengguna menekan Kirim.
//
// Yang disimpan: isi pesan, email bila diisi (untuk membalas), versi app, merek/model HP, versi Android,
// bahasa, dan untuk crash jejak galatnya. Tanpa IP, ID perangkat, nama berkas, atau isi dokumen.
// Dibuang otomatis setelah 180 hari. Dibaca lewat /api/admin/laporan (Lark Console, /api/admin/).
//
// Berkas ini tanpa impor Cloudflare supaya bisa diuji di Node (test/laporan.test.mjs).

export const JENIS = ["masalah", "saran", "crash"];
export const STATUS = ["baru", "dibaca", "selesai"];
export const SEBAB_CRASH = ["java", "native", "anr"];

/** Batas ukuran badan permintaan. Jejak crash terpanjang yang diterima 32 KB. */
export const BATAS_ISI = 64 * 1024;
const BATAS_PESAN = 4000;
const BATAS_JEJAK = 32_000;
const SIMPAN_HARI = 180;
/** Penjaga spam: lebih dari ini, laporan baru ditolak sampai yang lama dihapus atau kedaluwarsa. */
export const BATAS_TOTAL = 20_000;
const HARI_MS = 86_400_000;
const JAM_MS = 3_600_000;

function teks(v, n) {
  return typeof v === "string" ? v.replace(/\u0000/g, "").trim().slice(0, n) : "";
}

function bulat(v, min, max) {
  return Number.isInteger(v) && v >= min && v <= max ? v : null;
}

/**
 * Isi JSON dari app menjadi laporan yang aman disimpan, atau { galat } bila tak sah.
 * Bidang yang tak dikenal dibuang; teks dipotong ke batasnya.
 */
export function rapikan(isi) {
  if (isi === null || typeof isi !== "object" || Array.isArray(isi)) return { galat: "Isi harus objek JSON" };
  const id = typeof isi.id === "string" && /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(isi.id) ? isi.id.toLowerCase() : null;
  if (!id) return { galat: "id harus UUID" };
  const jenis = JENIS.includes(isi.jenis) ? isi.jenis : null;
  if (!jenis) return { galat: "jenis tidak dikenal" };

  const pesan = teks(isi.pesan, BATAS_PESAN);
  if (jenis !== "crash" && !pesan) return { galat: "pesan kosong" };

  // Email hanya disimpan bila bentuknya email; selain itu dibuang, bukan ditolak.
  const kontakMentah = teks(isi.kontak, 200);
  const kontak = /^[^\s@<>()",;:]{1,64}@[^\s@<>()",;:]{1,180}\.[^\s@<>()",;:]{2,}$/.test(kontakMentah) ? kontakMentah : "";

  const app = isi.app && typeof isi.app === "object" ? isi.app : {};
  const versi = typeof app.versi === "string" && /^\d{1,3}(\.\d{1,3}){1,3}$/.test(app.versi) ? app.versi : "lain";
  const kode = bulat(app.kode, 1, 2_100_000_000);

  const hp = isi.perangkat && typeof isi.perangkat === "object" ? isi.perangkat : {};
  const perangkat = {
    merek: teks(hp.merek, 40),
    model: teks(hp.model, 60),
    android: teks(hp.android, 12),
    sdk: bulat(hp.sdk, 1, 1000),
    bahasa: teks(hp.bahasa, 24),
    abi: teks(hp.abi, 24),
  };

  let crash = null;
  if (jenis === "crash") {
    const c = isi.crash && typeof isi.crash === "object" ? isi.crash : {};
    const jejak = typeof c.jejak === "string" ? c.jejak.replace(/\u0000/g, "").slice(0, BATAS_JEJAK) : "";
    if (!jejak.trim()) return { galat: "jejak crash kosong" };
    crash = {
      sebab: SEBAB_CRASH.includes(c.sebab) ? c.sebab : "java",
      proses: teks(c.proses, 80),
      waktu: bulat(c.waktu, 0, 8_640_000_000_000_000),
      jejak,
    };
  }

  return { laporan: { id, jenis, pesan, kontak, versi, kode, perangkat, crash } };
}

export class KotakLaporan {
  /** [sql] = ctx.storage.sql Durable Object. */
  constructor(sql) {
    this.sql = sql;
    this.jamTerakhir = 0;
    sql.exec(`CREATE TABLE IF NOT EXISTS laporan (
      no INTEGER PRIMARY KEY AUTOINCREMENT,
      id TEXT NOT NULL UNIQUE,
      t INTEGER NOT NULL,
      jenis TEXT NOT NULL,
      status TEXT NOT NULL DEFAULT 'baru',
      pesan TEXT NOT NULL,
      kontak TEXT NOT NULL,
      versi TEXT NOT NULL,
      kode INTEGER,
      perangkat TEXT NOT NULL,
      crash TEXT
    )`);
    sql.exec("CREATE INDEX IF NOT EXISTS laporan_status ON laporan (status, no)");
  }

  /** Buang yang lebih tua dari 180 hari, paling sering sekali per jam. */
  sapu(t) {
    const j = Math.floor(t / JAM_MS);
    if (j === this.jamTerakhir) return;
    this.jamTerakhir = j;
    this.sql.exec("DELETE FROM laporan WHERE t < ?", t - SIMPAN_HARI * HARI_MS);
  }

  /**
   * Simpan laporan dari [rapikan]. Kiriman ulang dengan id yang sama (app mengulang setelah luring)
   * tak menggandakan. Hasil: "baru", "ganda", atau "penuh".
   */
  simpan(l, t) {
    this.sapu(t);
    if (this.sql.exec("SELECT 1 FROM laporan WHERE id = ?", l.id).toArray().length) return "ganda";
    const total = Number(this.sql.exec("SELECT COUNT(*) AS n FROM laporan").toArray()[0].n);
    if (total >= BATAS_TOTAL) return "penuh";
    this.sql.exec(
      "INSERT INTO laporan (id, t, jenis, pesan, kontak, versi, kode, perangkat, crash) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
      l.id,
      t,
      l.jenis,
      l.pesan,
      l.kontak,
      l.versi,
      l.kode,
      JSON.stringify(l.perangkat),
      l.crash ? JSON.stringify(l.crash) : null,
    );
    return "baru";
  }

  /** Daftar terbaru dulu, [batas] per halaman; [sebelum] = no terakhir halaman sebelumnya. */
  daftar({ sebelum = null, batas = 50, status = null } = {}) {
    const n = Math.min(Math.max(bulat(batas, 1, 200) ?? 50, 1), 200);
    const s = STATUS.includes(status) ? status : null;
    const b = bulat(sebelum, 1, Number.MAX_SAFE_INTEGER);
    const baris = this.sql.exec(
      `SELECT no, t, jenis, status, substr(pesan, 1, 160) AS ringkas, kontak, versi, perangkat,
              CASE WHEN crash IS NULL THEN NULL ELSE json_extract(crash, '$.sebab') END AS sebab
       FROM laporan
       WHERE (? IS NULL OR no < ?) AND (? IS NULL OR status = ?)
       ORDER BY no DESC LIMIT ?`,
      b,
      b,
      s,
      s,
      n,
    ).toArray();
    return baris.map((r) => ({
      no: Number(r.no),
      t: Number(r.t),
      jenis: String(r.jenis),
      status: String(r.status),
      ringkas: String(r.ringkas),
      adaKontak: String(r.kontak) !== "",
      versi: String(r.versi),
      perangkat: JSON.parse(String(r.perangkat)),
      sebab: r.sebab == null ? null : String(r.sebab),
    }));
  }

  ambil(no) {
    const r = this.sql.exec("SELECT * FROM laporan WHERE no = ?", no).toArray()[0];
    if (!r) return null;
    return {
      no: Number(r.no),
      id: String(r.id),
      t: Number(r.t),
      jenis: String(r.jenis),
      status: String(r.status),
      pesan: String(r.pesan),
      kontak: String(r.kontak),
      versi: String(r.versi),
      kode: r.kode == null ? null : Number(r.kode),
      perangkat: JSON.parse(String(r.perangkat)),
      crash: r.crash == null ? null : JSON.parse(String(r.crash)),
    };
  }

  /** true bila laporan [no] ada. */
  aturStatus(no, status) {
    if (!STATUS.includes(status)) return false;
    if (!this.sql.exec("SELECT 1 FROM laporan WHERE no = ?", no).toArray().length) return false;
    this.sql.exec("UPDATE laporan SET status = ? WHERE no = ?", status, no);
    return true;
  }

  hapus(no) {
    if (!this.sql.exec("SELECT 1 FROM laporan WHERE no = ?", no).toArray().length) return false;
    this.sql.exec("DELETE FROM laporan WHERE no = ?", no);
    return true;
  }

  hitung() {
    const r = this.sql.exec(
      "SELECT COUNT(*) AS total, SUM(CASE WHEN status = 'baru' THEN 1 ELSE 0 END) AS baru FROM laporan",
    ).toArray()[0];
    return { baru: Number(r.baru ?? 0), total: Number(r.total ?? 0) };
  }
}
