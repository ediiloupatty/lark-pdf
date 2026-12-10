# Lark PDF Reader: Simple & Fast

`com.larkpdf.app` · Larkon Technologies

Pembaca dan editor PDF Android, 100% gratis, tanpa iklan; mesin PDF sendiri (Lark Engine: PDFium + qpdf). Pemasukan hanya donasi (Play Billing di app, Saweria di beranda situs).

**Status 9 Okt 2026:** tahap Fondasi — PRD, logo (Kilat), situs. Semua fitur masuk v1.0 (produksi Sep 2027). Kerangka Android + Lark Engine inti dibuat 9 Okt (build debug + rilis lolos, uji unit 9/9); UI menunggu mockup.

- Situs live: https://larkpdf.com (Worker aset statis `larkon-pdf`, akun Cloudflare cochaulan; domain dibeli di Rumahweb, nameserver Cloudflare monika/rayden). Alamat lama larkon-pdf.ediloupatty.workers.dev tetap hidup untuk build app lama (diblokir DNS ISP XL).

- PRD (utama): https://claude.ai/code/artifact/aed88718-e2df-4055-90a1-d44e6ca62df6
- Salinan lokal: [`docs/PRD.md`](docs/PRD.md) — versi lama sebelum revisi 9 Okt; acuan tetap PRD utama

## Isi

| Folder | Isi |
| --- | --- |
| `app/` | `:app` (`com.larkpdf.app`). Sementara hanya layar uji mesin; UI sungguhan menunggu mockup disetujui |
| `engine/` | `:engine` Lark Engine: `cpp/lark_engine.cpp` (JNI di atas PDFium), `MesinService` (3 proses `isolatedProcess`), klien `LarkEngine`; `third_party/ambil-pdfium.ps1` + `pdfium.lock` |
| `branding/sumber/` | `buat_logo.py` (generator SVG), `ekspor.ps1` (semua ukuran), `render.ps1` (SVG/HTML → PNG lewat Edge headless) |
| `branding/konsep/` | Tiga konsep logo (`a-kilat`, `b-keluarga`, `c-kaca`) + `pratinjau.html/png` |
| `branding/final/` | Konsep terpilih: ikon Play 512/1024, `android-res/` (adaptive icon 5 density + monokrom), `web/` |
| `web/` | Situs statis ID/EN bergaya app (tema gelap, baris ikon, bilah navigasi kapsul): `build.mjs` → `public/`, teks di `i18n/strings.json`, gaya di `src/site.css`, huruf + screenshot dari app lewat `src/siapkan_aset.py`, gambar OG dari `src/og.html`; deploy lewat `wrangler.jsonc` (wrangler 4.149.0 terkunci di `package.json`). `/api/*` dilayani `src/worker.js`: hitungan perangkat aktif anonim dari app (`data/Detak.kt`, tanpa ID, bisa dimatikan di Setelan) disimpan Durable Object `Hitungan` (`src/penghitung.js`), dibaca Lark Console lewat `/api/admin/ringkasan` |
| `docs/` | PRD dan catatan rilis |

## Perintah

```powershell
# App Android (JDK = JBR Android Studio). Build pertama mengunduh PDFium (SHA-256 dikunci).
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat :engine:testDebugUnitTest :app:assembleDebug
.\gradlew.bat :app:assembleCepat     # rasa rilis (R8) untuk menilai kecepatan di HP, tanda tangan debug
.\gradlew.bat :app:bundleRelease     # AAB untuk Play Console; ikut gerbang periksaTanpaIklan
# Kunci unggah: keystore/lark-pdf-upload.jks + keystore.properties (di luar git, WAJIB dicadangkan)

# Logo: ubah geometri di buat_logo.py, lalu
python -I branding\sumber\buat_logo.py
powershell -ExecutionPolicy Bypass -File branding\sumber\ekspor.ps1 -Kode a-kilat   # a-kilat | b-keluarga | c-kaca

# Situs
cd web
npm install               # sekali: wrangler lokal
py -I src\siapkan_aset.py # bila huruf atau screenshot app berubah
node build.mjs            # tulis ulang public/
npm run preview            # build + pratinjau di http://127.0.0.1:4173/
npm test                  # uji penghitung perangkat aktif (Node 22.13+, node:sqlite)
npm run deploy            # build + wrangler deploy (Worker larkon-pdf: aset statis + /api/*)
npx wrangler secret put ADMIN_TOKEN   # sekali: sama dengan pdfStatsToken di local.properties Lark Console
```

Ganti domain: tambahkan route `custom_domain` di `web/wrangler.jsonc`, ubah `origin` di `web/i18n/strings.json`, lalu `npm run deploy`. Link Saweria: isi `saweriaUrl` di berkas yang sama (kosong = blok Dukung tak tampil).
