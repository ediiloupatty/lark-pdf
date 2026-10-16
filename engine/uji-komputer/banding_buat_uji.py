"""Membuat pasangan PDF uji Bandingkan (PyMuPDF): versi lama dan baru dengan perubahan yang diketahui.

Pakai: python banding_buat_uji.py folder-keluaran
Hasil: kontrak_lama.pdf, kontrak_baru.pdf (teks mengalir lintas halaman, kepala/kaki halaman,
tabel, gambar, pemenggalan kata), plus kontrak_sama.pdf (salinan lama, harus 0 perubahan).

Perubahan lama → baru (yang harus ditemukan):
  UBAH   "12 (dua belas) bulan" → "24 (dua puluh empat) bulan"
  UBAH   "Rp 1.000.000.000" → "Rp 1.250.000.000"
  UBAH   "Pihak Pertama" → "PIHAK PERTAMA" (sekali, Pasal 2)
  UBAH   sel tabel "Juni 2026" → "Juli 2026"
  TAMBAH satu kalimat di Pasal 3 (mendorong teks ke halaman berikutnya)
  TAMBAH koma setelah "Dengan demikian"
  HAPUS  paragraf kedua Pasal 4
  FORMAT "wajib menjaga kerahasiaan" jadi tebal di Pasal 5
  TAMBAH Pasal 8 baru di akhir
  GAMBAR logo halaman 1 diganti; cap ditambah di halaman terakhir
  (kaki halaman "Halaman x dari n" ikut berubah = perubahan nomor halaman)
"""
import io
import sys
from pathlib import Path

import fitz

LEBAR, TINGGI = fitz.paper_size("a4")
ISI = fitz.Rect(72, 96, LEBAR - 72, TINGGI - 84)

PANJANG = ("Kata-kata panjang seperti per&shy;tang&shy;gung&shy;ja&shy;wab&shy;an, ke&shy;ber&shy;lang&shy;sung&shy;an, "
           "dan pe&shy;nye&shy;leng&shy;ga&shy;ra&shy;an dipenggal di ujung baris bila perlu. ")


def paragraf(teks):
    return f"<p>{teks}</p>"


def kontrak(baru: bool) -> str:
    b = []
    b.append("<h2>PERJANJIAN KERJA SAMA</h2>")
    b.append(paragraf("Perjanjian ini dibuat oleh dan antara PT Lark Nusantara (selanjutnya disebut Pihak Pertama) "
                      "dan CV Kilat Mandiri (selanjutnya disebut Pihak Kedua) pada hari Senin tanggal 6 Juli 2026."))
    b.append("<h3>Pasal 1 Jangka Waktu</h3>")
    waktu = "24 (dua puluh empat) bulan" if baru else "12 (dua belas) bulan"
    b.append(paragraf(f"Perjanjian ini berlaku untuk jangka waktu {waktu} terhitung sejak tanggal ditandatangani "
                      "dan dapat diperpanjang atas kesepakatan tertulis kedua belah pihak. " + PANJANG))
    b.append("<h3>Pasal 2 Nilai Pekerjaan</h3>")
    nilai = "Rp 1.250.000.000" if baru else "Rp 1.000.000.000"
    pihak = "PIHAK PERTAMA" if baru else "Pihak Pertama"
    b.append(paragraf(f"Nilai pekerjaan disepakati sebesar {nilai} termasuk pajak. Pembayaran dilakukan oleh {pihak} "
                      "dalam tiga termin sesuai jadwal berikut."))
    sel = "Juli 2026" if baru else "Juni 2026"
    b.append("<table border='1' cellpadding='4'><tr><th>Termin</th><th>Bagian</th><th>Jadwal</th></tr>"
             f"<tr><td>I</td><td>30%</td><td>Maret 2026</td></tr><tr><td>II</td><td>40%</td><td>{sel}</td></tr>"
             "<tr><td>III</td><td>30%</td><td>Desember 2026</td></tr></table>")
    b.append("<h3>Pasal 3 Pelaksanaan</h3>")
    tambahan = ("Setiap perubahan lingkup pekerjaan wajib dicatat dalam berita acara yang ditandatangani kedua belah pihak "
                "dan menjadi bagian yang tidak terpisahkan dari perjanjian ini. ") if baru else ""
    for i in range(4):
        b.append(paragraf(f"Ayat {i + 1}. Pihak Kedua melaksanakan pekerjaan sesuai spesifikasi teknis yang tercantum dalam "
                          "lampiran dengan mutu yang dapat dipertanggungjawabkan. " + (tambahan if i == 1 else "") + PANJANG))
    b.append("<h3>Pasal 4 Sanksi</h3>")
    b.append(paragraf("Keterlambatan penyelesaian pekerjaan dikenakan denda sebesar satu per mil dari nilai pekerjaan untuk "
                      "setiap hari keterlambatan."))
    if not baru:
        b.append(paragraf("Denda sebagaimana dimaksud pada ayat sebelumnya paling banyak lima persen dari nilai pekerjaan "
                          "dan dipotong langsung dari pembayaran termin berikutnya."))
    koma = "Dengan demikian," if baru else "Dengan demikian"
    b.append(paragraf(f"{koma} kedua belah pihak sepakat untuk menyelesaikan perselisihan secara musyawarah."))
    b.append("<h3>Pasal 5 Kerahasiaan</h3>")
    rahasia = "<b>wajib menjaga kerahasiaan</b>" if baru else "wajib menjaga kerahasiaan"
    b.append(paragraf(f"Masing-masing pihak {rahasia} seluruh informasi yang diperoleh selama pelaksanaan perjanjian ini, "
                      "baik selama maupun sesudah berakhirnya perjanjian. " + PANJANG))
    for p in range(6, 8):
        b.append(f"<h3>Pasal {p} Ketentuan Lain</h3>")
        for i in range(3):
            b.append(paragraf(f"Ketentuan {p}.{i + 1}: hal-hal yang belum diatur dalam perjanjian ini akan diatur kemudian "
                              "dalam addendum yang disepakati bersama dan ditandatangani oleh wakil yang sah. " + PANJANG))
    if baru:
        b.append("<h3>Pasal 8 Keadaan Kahar</h3>")
        for i in range(12):
            b.append(paragraf(f"Ayat {i + 1}. Para pihak dibebaskan dari kewajiban apabila terjadi keadaan kahar seperti "
                              "bencana alam, kebakaran, atau perang yang secara langsung memengaruhi pelaksanaan pekerjaan. " + PANJANG))
    b.append(paragraf("Demikian perjanjian ini dibuat dalam rangkap dua bermeterai cukup dan mempunyai kekuatan hukum yang sama."))
    return "".join(b)


CSS = "body {font-family: sans-serif; font-size: 11pt;} h2 {text-align: center;} p {text-align: justify; hyphens: auto;}"


def gambar(warna1, warna2, pola: int) -> fitz.Pixmap:
    pix = fitz.Pixmap(fitz.csRGB, fitz.IRect(0, 0, 120, 120), False)
    for y in range(120):
        for x in range(120):
            t = ((x // pola) + (y // pola)) % 2
            c = warna1 if t else warna2
            pix.set_pixel(x, y, c)
    return pix


def buat(tujuan: Path, baru: bool):
    story = fitz.Story(html=kontrak(baru), user_css=CSS)
    sementara = io.BytesIO()
    writer = fitz.DocumentWriter(sementara)
    more = True
    while more:
        dev = writer.begin_page(fitz.Rect(0, 0, LEBAR, TINGGI))
        more, _ = story.place(ISI)
        story.draw(dev)
        writer.end_page()
    writer.close()
    doc = fitz.open("pdf", sementara.getvalue())
    n = doc.page_count
    for i, hal in enumerate(doc):
        hal.insert_text((72, 60), "PERJANJIAN KERJA SAMA No. 17/LN/2026", fontsize=8, fontname="helv")
        hal.insert_text((LEBAR - 160, TINGGI - 40), f"Halaman {i + 1} dari {n}", fontsize=8, fontname="helv")
    logo = gambar((200, 30, 30), (255, 255, 255), 12 if not baru else 20)
    doc[0].insert_image(fitz.Rect(LEBAR - 130, 30, LEBAR - 72, 88), pixmap=logo)
    if baru:
        cap = gambar((30, 60, 200), (240, 240, 255), 8)
        doc[-1].insert_image(fitz.Rect(LEBAR - 200, TINGGI - 200, LEBAR - 100, TINGGI - 100), pixmap=cap)
    doc.save(str(tujuan), garbage=3, deflate=True)
    doc.close()


def main():
    folder = Path(sys.argv[1])
    folder.mkdir(parents=True, exist_ok=True)
    buat(folder / "kontrak_lama.pdf", baru=False)
    buat(folder / "kontrak_baru.pdf", baru=True)
    buat(folder / "kontrak_sama.pdf", baru=False)
    for n in ("kontrak_lama.pdf", "kontrak_baru.pdf"):
        d = fitz.open(folder / n)
        print(n, d.page_count, "halaman")


if __name__ == "__main__":
    main()
