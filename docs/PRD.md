# PRD — PDF Reader Pro: Simple & Fast

9 Okt 2026 · salinan lokal dari dokumen Claude Docs:
https://claude.ai/code/artifact/aed88718-e2df-4055-90a1-d44e6ca62df6
(versi di sana yang utama; grafik dan diagram hanya ada di sana, di sini diganti teks).

## Ringkasan

PDF Reader Pro: Simple & Fast (`com.larkon.pdfreader`) adalah pembaca PDF Android native yang membuka PDF kiriman WhatsApp, email, atau Drive dalam kurang dari 1 detik — tanpa iklan, tanpa akun, tanpa izin internet.

- **Platform:** Android lewat Google Play; ponsel, tablet, layar lipat, Chromebook. iOS di luar cakupan v1.
- **Janji ke pengguna:** buka cepat, baca nyaman, dokumen tetap di HP.
- **Prinsip produk:**
  1. *Cepat* — halaman pertama tampil < 1 detik dari "Buka dengan"; unduhan < 10 MB.
  2. *Sederhana* — dua layar utama (Pustaka, Pembaca); alat muncul saat dibutuhkan.
  3. *Privat* — tanpa izin `INTERNET`, tanpa SDK iklan/analitik; app tidak mengumpulkan data apa pun.
  4. *Aman* — mesin PDF berjalan di proses terisolasi; PDF jahat tak bisa menyentuh data app.
- **Model bisnis (usulan):** membaca gratis selamanya tanpa iklan; Pro sekali bayar membuka alat lanjutan.
- **Sasaran (usulan):** v1.0 pembaca inti siap uji tertutup awal Desember 2026, produksi Januari 2027.

## Riset pasar & pesaing

Pembaca PDF di Play dikuasai app raksasa yang makin berat, penuh iklan, dan mendorong langganan. Celahnya: pembaca yang cepat, jujur soal harga, dan privat.

| App | Pengembang | Unduhan | Rating | Iklan | Beli dalam app |
| --- | --- | --- | --- | --- | --- |
| Adobe Acrobat Reader | Adobe | 500 jt+ | 4,8 | Ya | Ya |
| WPS Office | WPS Software | 500 jt+ | 4,6 | Ya | Ya |
| MobiOffice | MobiSystems | 100 jt+ | 4,7 | Ya | Ya |
| PDF Reader - PDF Editor | Simple Design | 50 jt+ | 4,7 | Ya | Ya |
| Document Reader | Simple Design | 50 jt+ | 4,9 | Ya | Ya |
| ReadEra | READERA | 50 jt+ | 4,9 | Tidak | Tidak |
| Xodo | Apryse | 10 jt+ | 4,7 | Tidak | Ya |
| Foxit PDF Editor | Foxit | 10 jt+ | 4,8 | Tidak | Ya |

Data halaman Play wilayah Indonesia, diambil 9 Okt 2026.

**Keluhan yang berulang di ulasan Play:**

- **Adobe:** pop-up, banner, halaman sambutan, dan ringkasan AI menghalangi membaca; ada yang dipaksa ke halaman daftar berbayar saat membuka dokumen.
- **WPS:** pengguna Indonesia tertagih Rp320.790–Rp365.190 setelah uji coba 3 hari diperpanjang otomatis.
- **Xodo:** fitur lama dipindah ke langganan; catatan tangan seharian jadi berkas 0 byte setelah sinkron cloud gagal.
- **Document Reader:** iklan layar penuh setiap membuka berkas, sebagian langsung membuka situs iklan.
- **ReadEra (pembanding positif):** dipuji karena offline, tanpa iklan, sederhana; Premium sekali bayar diterima tanpa protes.

**Celah yang kita ambil:**

1. Buka langsung ke dokumen — tanpa layar sambutan, akun, atau pop-up.
2. Tanpa iklan dan tanpa langganan; fitur lanjutan sekali bayar.
3. Offline dan tanpa pelacak, dibuktikan lewat izin app yang kosong.
4. Simpan yang tak pernah merusak berkas asli.
5. Merek yang mudah dicari: pencarian "PDF Reader Pro" di Play menampilkan ≥ 10 app berjudul serupa, termasuk PDF Reader Pro dari PDF Technologies (lihat Risiko).

## Pengguna & skenario

Pengguna utama: orang Indonesia yang menerima PDF lewat WhatsApp dan harus membukanya saat itu juga, di HP kelas menengah. Pintu masuk terpenting adalah "Buka dengan", bukan layar pustaka.

| Persona | Dokumen khas | Yang paling dibutuhkan |
| --- | --- | --- |
| Pelajar & mahasiswa | modul, jurnal, e-book | baca lama nyaman, mode malam, stabilo, cari, ingat halaman |
| Pekerja & UMKM | invoice, kontrak, formulir | buka cepat, isi formulir, tanda tangan, bagikan balik ke WhatsApp |
| Pengguna umum | e-statement bank berpassword, tiket, surat instansi | buka cepat, password, cetak, simpan salinan |

**Skenario inti (urut prioritas):**

1. PDF masuk di WhatsApp → ketuk → "Buka dengan PDF Reader" → halaman 1 tampil < 1 detik.
2. E-statement berpassword → isi password sekali → opsional diingat aman di perangkat.
3. Lanjut baca modul kemarin → app kembali ke halaman dan zoom terakhir.
4. Cari satu kata di dokumen 300 halaman → hasil muncul bertahap, lompat antar-hasil.
5. Isi formulir lalu tanda tangan → simpan sebagai salinan → bagikan ke WhatsApp.
6. Buka app tanpa membawa berkas → Terbaru, Favorit, dan Semua PDF langsung tampil.

Di luar cakupan v1: EPUB/Office, akun dan sinkron cloud, edit teks asli PDF, iOS.

## Fitur & prioritas

v1.0 hanya pembaca inti, gratis penuh. Alat edit datang di v1.1, alat berbasis AI/kamera di v2.

| Fitur | Rilis | Paket | Kriteria terima |
| --- | --- | --- | --- |
| Buka dari mana saja | v1.0 | Gratis | "Buka dengan"/Bagikan dari WhatsApp, Gmail, Drive, Files + pemilih berkas sistem; halaman 1 < 1 detik (PDF 5 MB, HP kelas menengah) |
| Terbaru & Favorit | v1.0 | Gratis | Tanpa izin penyimpanan; izin baca berkas dipertahankan; berkas yang hilang ditandai, tak membuat crash |
| Semua PDF di perangkat | v1.0, opsional | Gratis | Hanya setelah user mengaktifkan "Akses semua file"; 1.000 PDF tampil < 300 ms dari indeks |
| Pembaca | v1.0 | Gratis | Gulir kontinu, zoom cubit & ketuk-dua-kali, lompat ke halaman, gulir cepat; ≤ 1% frame tersendat |
| Cari & salin teks | v1.0 | Gratis | Semua hasil disorot + jumlahnya; pilih teks lintas halaman (Android 12+) |
| Tautan & daftar isi | v1.0 | Gratis | Tautan dalam dokumen langsung lompat; tautan luar minta konfirmasi dengan URL utuh |
| PDF berpassword | v1.0 | Gratis | Terbuka dengan password; "ingat" opsional, terenkripsi Keystore (Android 12+) |
| Mode baca | v1.0 | Gratis | Malam (gambar tetap wajar), sepia, layar tetap menyala, layar penuh, kunci orientasi |
| Ingat posisi & penanda | v1.0 | Gratis | Halaman + zoom per dokumen pulih saat dibuka lagi; penanda halaman bernama |
| Bagikan, cetak, info | v1.0 | Gratis | Share sheet, cetak lewat Print sistem, info ukuran/halaman/pembuat |
| Layar besar & input | v1.0 | Gratis | Dua halaman berdampingan di tablet/lipat; keyboard, mouse, stylus; tak terkunci potret |
| Bahasa & aksesibilitas | v1.0 | Gratis | Indonesia + Inggris; semua tombol berlabel TalkBack; huruf sistem 200% tak memotong UI |
| Stabilo, pena, penghapus | v1.1 | Gratis | Tersimpan sebagai anotasi PDF standar, terbaca di Acrobat; urungkan/ulangi |
| Isi formulir | v1.1 | Gratis | Teks, centang, radio, dropdown; simpan sebagai salinan atau timpa |
| Tanda tangan | v1.1 | Pro | Digambar sekali, disimpan terenkripsi, ditempel dan diubah ukuran di halaman |
| Atur halaman | v1.1 | Pro | Putar, hapus, urutkan, ekstrak, gabung, pisah — tanpa menurunkan kualitas |
| Gambar ke PDF & kompres | v1.1 | Pro | Pilih foto lewat Photo Picker tanpa izin; kompres memangkas ≥ 40% PDF hasil pindai |
| 16 bahasa tambahan | v1.1 | Gratis | 18 bahasa, sama dengan Lark Audio |
| Pindai dokumen | v2 | Pro | ML Kit Document Scanner; app tak meminta izin kamera |
| OCR | v2 | Pro | Cari & salin teks di PDF hasil pindai |
| Ringkas AI di perangkat | v2 | Pro | Gemini Nano lewat ML Kit GenAI; hanya HP yang didukung; dokumen tak diunggah |
| Widget & pintasan | v2 | Gratis | Dokumen terakhir di layar utama |

Aturan untuk semua fitur simpan: tulis ke berkas sementara, buka ulang untuk verifikasi, baru ganti berkas tujuan; bila gagal, berkas asli tak tersentuh.

## Teknologi

App native Kotlin + Jetpack Compose, dengan mesin PDF Jetpack `androidx.pdf` buatan Google. v1.0 tanpa kode native sendiri dan tanpa SDK pihak ketiga.

**Kenapa Kotlin native, bukan Flutter atau React Native:** mesin PDF terbaik di Android ada di platform; Flutter/RN harus membungkusnya lewat platform view, menambah ukuran dan waktu buka. Kotlin + Compose juga stack Lark Audio, jadi tema, pola build, uji, dan skrip rilis bisa dipakai ulang.

**Mesin PDF: `androidx.pdf` 1.0.0-beta01 (rilis 26 Agu 2026)**

- Parse dan render terjadi di layanan `PdfDocumentServiceImpl` yang berjalan `isolatedProcess="true"` (dicek langsung di manifest AAR-nya): PDF jahat terkurung tanpa izin dan tanpa akses berkas.
- Memakai PDFium milik platform yang diperbarui lewat Google Play system update, jadi tambalan keamanan datang tanpa rilis app.
- Sudah tersedia: Compose `PdfViewer`, cari, pilih teks, tautan, password, isi formulir, anotasi tinta (`androidx.ink`), dua halaman per baris, keyboard/mouse, OCR via ML Kit.
- Batas: fitur penuh butuh Android 12+ dengan SDK extension 13; Android 9–11 hanya render (backport sejak alpha18). `PdfViewer` dan `EditablePdfViewerFragment` masih bertanda `@ExperimentalPdfApi`.
- Atur halaman (gabung, pisah, putar) belum ada di Jetpack, jadi v1.1 butuh mesin tambahan (lihat Risiko).

> Grafik di dokumen: 78% HP Android di Indonesia bisa memakai fitur PDF penuh. Pangsa September 2026 (StatCounter): Android 16 25,7% · 15 17,9% · 14 13,6% · 13 11,9% · 12 9,1% (jumlah Android 12+ = 78,2%) · 11 9,9% · lainnya 11,8% (Android 10 ke bawah dan versi minor). Android 9–11 hanya render; Android 8 ke bawah tak didukung.

| Alternatif | Kenapa tidak dipakai |
| --- | --- |
| PDFium sendiri lewat JNI | Build, tambalan keamanan, dan 16 KB page size jadi tanggungan kita; disimpan sebagai mesin cadangan/atur halaman |
| MuPDF | Lisensi AGPL: app wajib open-source atau beli lisensi komersial |
| SDK komersial (Nutrient, Apryse, Foxit) | Biaya lisensi tahunan dan ukuran app membengkak |
| pdf.js di WebView | Lambat dan boros memori di HP |

**Stack (versi stabil terbaru per 9 Okt 2026, dicek di Google Maven & Maven Central):**

| Lapisan | Pilihan | Versi |
| --- | --- | --- |
| Bahasa | Kotlin (compiler K2) | 2.4.21 |
| Build | Android Gradle Plugin · Gradle | 9.4.1 · 9.8.1 |
| SDK | compileSdk/targetSdk 37 (Android 17) · minSdk 28 (syarat `androidx.pdf`) | — |
| UI | Jetpack Compose BOM | 2026.09.00 |
| Desain | Material 3, naik ke Expressive saat 1.5 stabil · material3-adaptive | 1.4.0 (1.5.0-beta01) · 1.3.0 |
| Navigasi | Navigation 3 | 1.2.0 |
| PDF | `androidx.pdf` (pdf-compose, pdf-document-service, pdf-ink) · `androidx.ink` | 1.0.0-beta01 · 1.0.0 |
| Data | Room 3 (riwayat, penanda, posisi) · DataStore (setelan) | 3.0.3 · 1.2.1 |
| Async | Kotlin Coroutines + Flow | 1.11.0 |
| Kerja latar | WorkManager (indeks Semua PDF) | 2.12.0 |
| DI | Manual (`AppContainer`), sama dengan Lark Audio | — |
| Ulasan | Play In-App Review (manifestnya tanpa izin tambahan) | 2.0.2 |
| Kinerja | Baseline Profile + Macrobenchmark | 1.5.0 |
| Uji | JUnit + Robolectric, Compose UI test, Roborazzi (tangkapan layar) | Roborazzi 1.76.0 |
| Pembelian (v1.1) | Play Billing Library | 9.1.0 |

**Arsitektur:** satu Activity, Compose, Navigation 3, aliran data satu arah (ViewModel → StateFlow → UI). Empat modul: `:app`, `:core`, `:pdf` (satu-satunya pintu ke `androidx.pdf`, jadi API beta yang berubah hanya menyentuh modul ini), `:baselineprofile`.

> Diagram di dokumen: dua proses. **Proses app** (`com.larkon.pdfreader`): UI Compose → ViewModel + StateFlow → Room 3 + DataStore, dan modul `:pdf`. **Proses terisolasi** (tanpa izin, tanpa akses berkas, tanpa jaringan): `PdfDocumentService` (render, cari, formulir) memakai PDFium platform yang ditambal lewat Google Play system update. Sumber PDF (WhatsApp, Gmail, Drive, Files lewat "Buka dengan") masuk ke UI. Di bawahnya: tanpa izin INTERNET di manifest; build rilis gagal bila izin itu muncul.

Modul `:pdf` hanya mengirim deskriptor berkas baca-saja ke proses terisolasi dan menerima kembali gambar halaman serta teks; bila PDF jahat merusak mesin, yang mati proses itu, bukan app.

## Keamanan & privasi

Setiap PDF diperlakukan sebagai input tak tepercaya: diproses di sandbox, app tanpa jaringan, izin seminimal mungkin, dan penyimpanan tak pernah merusak berkas. PDFium sendiri masih rutin menerima tambalan celah use-after-free, misalnya CVE-2026-10002 (Chromium: High, Mei 2026).

| Ancaman | Penangkal |
| --- | --- |
| PDF jahat menyerang parser | Parse di proses `isolatedProcess` milik `androidx.pdf`; mesin diperbarui lewat Play system update; mesin crash → dokumen dibuka ulang, app tetap hidup |
| Tautan & aksi berbahaya di PDF | URL ditampilkan utuh + konfirmasi; hanya `https`, `http`, `mailto`, `tel`; JavaScript dan aksi Launch diabaikan |
| Lampiran tertanam (mis. APK) | v1.0 tidak membuka lampiran sama sekali |
| Isi dokumen bocor | Tanpa izin `INTERNET`; cache gambar halaman hanya di penyimpanan privat app; tombol "Hapus jejak"; mode privat tanpa riwayat; opsi sembunyikan layar dari Recents/tangkapan layar (`FLAG_SECURE`) |
| Password/tanda tangan dicuri | Default tidak disimpan; bila diingat: AES-GCM dengan kunci Android Keystore (StrongBox bila ada), dikunci biometrik; dikecualikan dari backup |
| Berkas rusak saat simpan | Tulis ke berkas sementara → verifikasi → ganti; asli utuh bila gagal |
| Intent disalahgunakan app lain | Hanya aktivitas pembaca yang diekspor; hanya `content://` + MIME `application/pdf`; `PendingIntent` immutable |
| Pustaka disusupi (rantai pasok) | Dependensi minimum dari Google Maven/Maven Central; Gradle dependency verification (checksum + PGP); versi terkunci di katalog; Play App Signing, kunci unggah di luar repo |
| Izin berlebihan | Tanpa kamera, lokasi, kontak, internet; "Akses semua file" hanya bila user menyalakan Semua PDF, dengan penjelasan satu layar; tanpa izin itu app tetap penuh fungsi |

**Gerbang privasi di build:** build rilis gagal bila manifest gabungan memuat `android.permission.INTERNET`. Ini penting karena Play Billing Library membawa `transport-backend-cct` yang otomatis menambah izin itu (terlihat di laporan manifest Lark Audio).

**Data safety di Play:**

- v1.0: "Tidak ada data yang dikumpulkan" dan "Tidak ada data yang dibagikan".
- v1.1 dengan Pro: Google menyebut pemakaian Billing Library sebagai penanda kategori "Info keuangan" (tipe terdekat: Riwayat pembelian); dideklarasikan apa adanya.
- v2 dengan pindai/OCR/AI: ML Kit mengirim info perangkat, info app, ID, dan metrik kinerja ke Google; dideklarasikan, isi dokumen tetap di perangkat.

**Backup:** `dataExtractionRules` hanya mencadangkan setelan, favorit, dan penanda; password, tanda tangan, dan cache dikecualikan.

## Kinerja & kualitas

"Fast" di judul adalah janji yang diukur: setiap target di bawah punya alat ukur dan jadi gerbang rilis. Perangkat acuan = HP kelas menengah (mis. Samsung Galaxy A-series terbaru).

| Metrik | Target | Alat ukur |
| --- | --- | --- |
| Cold start ke Pustaka | < 500 ms (P50) | Macrobenchmark `StartupTimingMetric` |
| "Buka dengan" → halaman 1 tampil (PDF 5 MB) | < 1 dtk (P50), < 1,5 dtk (P90) | Macrobenchmark + trace kustom |
| Gulir dokumen | ≤ 1% frame tersendat | Macrobenchmark `FrameTimingMetric` |
| Memori, PDF 300 halaman zoom 4× | < 300 MB | Android Studio Profiler |
| Ukuran unduhan | < 10 MB | Play Console › App size |
| Crash (dirasakan pengguna) | < 0,2% (batas buruk Play: 1,09%) | Android vitals |
| ANR (dirasakan pengguna) | < 0,1% (batas buruk Play: 0,47%) | Android vitals |
| Rating | ≥ 4,6 setelah 90 hari | Play Console |

**Pengujian:**

- Unit + Robolectric untuk data dan logika; Compose UI test untuk alur utama.
- Tangkapan layar Roborazzi per bahasa dan tema, gagal bila UI berubah tanpa sengaja.
- Korpus PDF uji: rusak, 1.000+ halaman, berpassword, formulir, hasil pindai, teks Arab/RTL, tautan berbahaya.
- HP fisik: 1 kelas bawah (Android 11), 1 kelas menengah, 1 Pixel, 1 tablet; emulator 16 KB page size.
- Lint dengan `abortOnError` + `MissingTranslation` sebagai error, seperti Lark Audio; Play pre-launch report sebelum tiap rilis.

## Struktur proyek

Proyek tinggal di `D:\lark\pdf`, satu repo untuk app, situs, dan aset merek — pola yang sama dengan `D:\lark\audio`. Hari ini yang sudah dibuat: `branding/`, `web/`, `docs/`, `README.md`; modul Android dibuat setelah PRD disetujui.

```
D:\lark\pdf\
├── app/                     :app — Activity, navigasi, layar
│   └── src/main/java/com/larkon/pdfreader/
│       ├── buka/            penerima "Buka dengan" & Bagikan
│       ├── pustaka/         Terbaru, Favorit, Semua PDF
│       ├── pembaca/         baca, cari, penanda, mode malam
│       ├── setelan/         setelan, Hapus jejak
│       └── ui/              tema Larkon, Plus Jakarta Sans, komponen
├── core/                    :core — model, Room 3, DataStore, repositori berkas
├── pdf/                     :pdf — pembungkus androidx.pdf, satu pintu ke mesin
├── baselineprofile/         :baselineprofile — profil startup & gulir
├── web/                     situs: build.mjs, i18n/, public/
├── branding/                logo master (SVG) + ekspor Android, Play, web
├── store/                   listing Play, grafis fitur, tangkapan layar
├── docs/                    PRD.md (salinan dokumen ini), catatan rilis
├── gradle/libs.versions.toml
├── build.gradle.kts · settings.gradle.kts · gradle.properties
└── README.md
```

Konvensi ikut Lark Audio: nama domain dan komentar berbahasa Indonesia, rahasia di `local.properties`, kunci rilis di `keystore.properties` (keduanya di luar git), build `cepat` (rilis bertanda tangan debug) untuk menilai kecepatan di HP.

## Monetisasi

Usulan: v1.0 gratis penuh tanpa iklan untuk mengumpulkan rating; v1.1 menambah **Pro sekali bayar Rp39.000** (± US$4,99 di negara lain lewat templat harga Play). Tanpa langganan dan tanpa uji coba yang menagih otomatis — dua hal yang paling dikeluhkan di WPS dan Xodo.

- **Gratis selamanya:** semua fitur membaca, stabilo, pena, dan isi formulir (kolom Paket di tabel Fitur).
- **Pro:** tanda tangan, atur halaman, gambar ke PDF, kompres; di v2 pindai, OCR, ringkas AI.
- **Tanpa akun:** Pro melekat ke akun Google Play dan pulih otomatis saat pasang ulang, pola premium tanpa login seperti Lark Audio.
- **Tanpa server:** status pembelian dicek lokal lewat `queryPurchasesAsync`, di-acknowledge dalam 3 hari agar tak di-refund otomatis.
- **Tanpa iklan, kapan pun:** iklan butuh izin internet dan SDK pelacak, bertentangan dengan janji privat.

Pembanding harga: ReadEra Premium sekali bayar di bawah US$15 dan diterima baik oleh pengulasnya.

## Rilis Play Store

Syarat Play yang berlaku per Oktober 2026 semuanya terpenuhi oleh desain ini; yang paling makan waktu adalah uji tertutup 14 hari.

**Kebijakan wajib:**

- [ ] targetSdk ≥ 36 untuk app baru sejak 31 Agu 2026; kita pakai 37.
- [ ] Uji tertutup ≥ 12 penguji, 14 hari berturut-turut, per app, untuk akun personal yang dibuat setelah 13 Nov 2023; lalu ajukan akses produksi (tinjauan ± 1 minggu).
- [ ] Verifikasi developer Android berlaku di Indonesia sejak 30 Sep 2026: pakai akun Play Console Larkon yang sudah terverifikasi; app yang dirilis lewat Play otomatis terdaftar, jadi jangan sebar APK di luar Play.
- [ ] 16 KB page size wajib untuk update mulai 1 Feb 2027; v1.0 aman karena tanpa `.so` sendiri.
- [ ] Play Billing Library ≥ 8 sejak 31 Agu 2026; kita pakai 9.1.0 di v1.1.
- [ ] Bila Semua PDF dipakai: Permissions Declaration Form "Akses semua file" kategori *Document management*, alasan SAF tak cukup, fitur disebut jelas di deskripsi.
- [ ] Data safety, rating konten IARC, audiens target (bukan anak), iklan: tidak, URL kebijakan privasi dari situs.

**Listing & aset:**

- [ ] Judul ≤ 30 karakter tanpa emoji, huruf kapital semua, atau klaim peringkat; deskripsi singkat ≤ 80 karakter.
- [ ] Ikon 512×512 PNG 32-bit ≤ 1 MB; grafis fitur 1024×500.
- [ ] ≥ 4 tangkapan layar ponsel 9:16 (≥ 1080×1920) + ≥ 4 tablet untuk sorotan layar besar.
- [ ] Listing Indonesia + Inggris.

**Jalur rilis:**

1. Internal test (HP sendiri + build `cepat`).
2. Uji tertutup 12+ penguji, 14 hari.
3. Produksi bertahap 10% → 50% → 100%, tiap tahap minimal 2 hari sambil memantau Android vitals.

## Situs web

Situs statis dua bahasa (Indonesia, Inggris) dengan pola situs Lark Audio: `build.mjs` tanpa dependensi menulis HTML per bahasa dari `i18n/strings.json` ke `public/`, lalu `npm run deploy` (`wrangler deploy`) mengunggahnya sebagai Worker aset statis di Cloudflare. Fungsi wajibnya: URL kebijakan privasi untuk Play.

| Halaman | Isi |
| --- | --- |
| `/` | Logo, nama, satu kalimat janji, tiga keunggulan (cepat, privat, tanpa iklan), tombol Google Play berstatus "segera" |
| `/privasi/` | Kebijakan privasi: app tak mengumpulkan data (v1.0), daftar izin dan alasannya |
| `/ketentuan/` | Ketentuan pakai |
| `/bantuan/` | Jadikan pembuka PDF bawaan, buka dari WhatsApp, Akses semua file, PDF berpassword, kontak |
| `/en/…` | Versi Inggris semua halaman |
| `404` | Halaman tak ditemukan |

- **Huruf:** Plus Jakarta Sans, huruf keluarga Larkon, di-host sendiri (tanpa panggilan ke Google Fonts).
- **Tanpa analitik dan cookie,** jadi tanpa banner cookie; konsisten dengan app.
- **Header keamanan** lewat `_headers`: CSP `default-src 'self'`, HSTS, `nosniff`, `Referrer-Policy`, `Permissions-Policy`, `frame-ancestors 'none'`.
- **Gaya:** tanpa kartu berbingkai; ruang kosong, garis tipis, teks minim; terang/gelap ikut sistem.
- **SEO:** `hreflang` timbal balik, JSON-LD `SoftwareApplication`, `sitemap.xml`, gambar OG.
- **Domain:** sementara `workers.dev`; domain sendiri wajib sebelum rilis (lihat status di bawah). URL privasi di Play bisa diganti kapan saja.

Status 9 Okt: **live** di https://larkon-pdf.ediloupatty.workers.dev sebagai Worker aset statis (Cloudflare kini mengarahkan situs statis baru ke Workers, bukan Pages); semua halaman 200, 404 kustom, header keamanan aktif. Masalah: di jaringan XL laptop, DNS ISP membelokkan `*.workers.dev` ke IP lain dan koneksinya timeout, jadi domain sendiri wajib sebelum rilis.

## Logo

Tiga konsep berkedalaman sudah dibuat; rekomendasi **Kilat**: paling terbaca sampai 32 px, langsung berkata "PDF + cepat", dan merahnya membuat orang mengenali kategori app di hasil pencarian.

![Tiga konsep logo](../branding/konsep/pratinjau.png)

| Konsep | Ciri | Kuat | Lemah |
| --- | --- | --- | --- |
| Kilat (rekomendasi) | Halaman bertumpuk, petir amber berkilau, latar merah berpendar | Terbaca sampai 32 px; pesan "cepat" jelas | Merah juga dipakai banyak pesaing |
| Keluarga Lark | Ubin aqua Lark Audio, label PDF koral | Sekeluarga dengan Lark Audio; menonjol di antara ikon merah | Mirip ikon berkas PDF umum |
| Kaca | Halaman kaca di langit fajar, huruf PDF neon | Paling terasa premium | Gelap dan samar di 32–48 px |

**Berkas:**

- Generator: `branding/sumber/buat_logo.py` — geometri bersama; ubah di sini lalu jalankan ulang, jangan sunting SVG hasil.
- Konsep: `branding/konsep/<kode>/` berisi `ikon.svg` (Play), `depan.svg` + `latar.svg` (adaptive icon), `mono.svg` (ikon bertema), plus `pratinjau.html`.
- Ekspor: `branding/sumber/ekspor.ps1 -Kode <kode>` mengisi `branding/final/`: `play-store-512.png` (349 KB, batas Play 1 MB), `play-store-1024.png`, `android-res/` (5 density + monokrom), `web/` (favicon, apple-touch-icon, ikon 192/512). Saat ini berisi Kilat.

**Aturan pakai:**

- Ikon Play berupa persegi penuh; Play membulatkan sudutnya sendiri, jadi tanpa bingkai atau bayangan luar.
- Adaptive icon: halaman ± 60% tinggi ubin, isi penting di dalam lingkaran aman 66 dp.
- Ukuran minimum 24 px; jangan diletakkan di atas foto ramai.

## Roadmap

v1.0 masuk produksi mulai 5 Jan 2027 (usulan jadwal, Oktober 2026 – Mei 2027).

| Tahap | Mulai | Selesai |
| --- | --- | --- |
| Fondasi: PRD, nama, logo, situs | 9 Okt 2026 | 16 Okt 2026 |
| MVP v1.0: pembaca inti | 19 Okt 2026 | 27 Nov 2026 |
| Uji internal dan benchmark | 30 Nov 2026 | 11 Des 2026 |
| Uji tertutup: 12 penguji, 14 hari | 14 Des 2026 | 28 Des 2026 |
| **Produksi bertahap v1.0** | **5 Jan 2027** | — |
| v1.1: alat + Pro | 11 Jan 2027 | 26 Feb 2027 |
| v2: pindai, OCR, ringkas AI | 1 Mar 2027 | 28 Mei 2027 |

Jalur kritisnya: MVP 6 minggu, uji internal 2 minggu, uji tertutup 14 hari, lalu tinjauan akses produksi ± 1 minggu. Tanggal bergeser bila keputusan terbuka (nama, Semua PDF) belum dijawab minggu ini.

## Risiko & keputusan terbuka

Risiko terbesar bukan teknis, melainkan nama: judul yang diawali "PDF Reader Pro" sudah dipakai ≥ 10 app di Play, termasuk app PDF Technologies (`com.pdftechnologies.pdfreaderpro`).

| Risiko | Dampak | Penangkal |
| --- | --- | --- |
| Nama generik, bentrok dengan merek yang sudah ada | Sulit ditemukan di pencarian; rawan keluhan merek | Tambah merek pembeda di judul, mis. "Lark PDF Reader: Simple & Fast" (30 karakter); cek dulu di PDKI; package tetap `com.larkon.pdfreader` |
| Android 9–11 (± 20% HP Indonesia) hanya dapat render | HP lama tanpa cari, salin, dan PDF berpassword | Pesan singkat di app; mesin cadangan PDFium di v1.1 bila data Play Console menunjukkan banyak pengguna HP lama |
| `androidx.pdf` masih beta, sebagian API eksperimental | Update pustaka memaksa ubah kode | Semua akses lewat modul `:pdf`; versi dikunci; uji regresi dengan korpus PDF |
| Deklarasi "Akses semua file" ditolak | Semua PDF tak bisa dirilis | Fitur di balik sakelar; app tetap penuh lewat Terbaru + "Tambah folder" (SAF) |
| Uji tertutup 12 penguji × 14 hari | Produksi mundur | Rekrut penguji mulai sekarang: teman, komunitas, pengguna Lark Audio |
| Billing menambah izin `INTERNET` | Janji "tanpa internet" gugur di v1.1 | Spike: buang izin dengan `tools:node="remove"`, uji beli + 48 jam tanpa crash; bila gagal, deklarasikan apa adanya |
| Mesin atur halaman untuk v1.1 | Butuh pustaka baru | Spike: PDFium vs qpdf vs PdfBox-Android (rilis terakhirnya 2.0.27.0); syarat: lisensi permisif, 16 KB, jalan di proses terisolasi |

**Keputusan yang perlu dijawab:**

- [ ] Judul di Play: tetap "PDF Reader Pro: Simple & Fast" atau dengan merek pembeda (usulan: "Lark PDF Reader: Simple & Fast")?
- [ ] Logo: pilih satu dari tiga konsep di bagian Logo.
- [ ] v1.0 gratis penuh tanpa Pro (usulan), atau Pro sejak awal?
- [ ] Semua PDF ("Akses semua file") ikut v1.0?
- [ ] Domain situs (wajib, karena `*.workers.dev` diblokir ISP): subdomain domain yang sudah ada, mis. `pdf.larkaudio.net`, atau beli domain Larkon baru?
- [ ] Email dukungan publik untuk Play dan situs?
- [ ] Harga Pro Rp39.000 sekali bayar?
- [ ] Akun Play Console: personal (perlu uji tertutup 14 hari) atau organisasi?

## Sumber

Semua dibuka 9 Okt 2026; tautan lengkap ada di dokumen Claude Docs.

- Listing Google Play wilayah Indonesia (8 app pesaing) dan pencarian "PDF Reader Pro".
- Catatan rilis `androidx.pdf` dan manifest AAR `pdf-document-service` 1.0.0-beta01 di Google Maven.
- Versi pustaka: Google Maven (`group-index.xml`) dan Maven Central.
- StatCounter: versi Android di Indonesia, September 2026.
- Kebijakan Play: target API, 16 KB page size, jadwal Billing Library, uji tertutup akun baru, verifikasi developer, Akses semua file, aset listing, metadata.
- Android vitals, deklarasi data (Data safety), pengungkapan data ML Kit.
- CVE-2026-10002 (PDFium).
- Laporan manifest gabungan Lark Audio (`app/build/outputs/logs/manifest-merger-release-report.txt`) untuk asal izin `INTERNET`.
