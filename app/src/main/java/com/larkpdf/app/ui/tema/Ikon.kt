package com.larkpdf.app.ui.tema

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** Ikon garis dari mockup (kotak 24, garis 1,8). Warna diberi lewat tint. */
object Ikon {
    val beranda = garis("beranda", "M4 10.5L12 4l8 6.5V19a1 1 0 0 1-1 1h-4.5v-6h-5v6H5a1 1 0 0 1-1-1z")
    val alat = garis("alat", kotak(4f, 4f, 6.5f, 6.5f, 1.5f), kotak(13.5f, 4f, 6.5f, 6.5f, 1.5f), kotak(4f, 13.5f, 6.5f, 6.5f, 1.5f), kotak(13.5f, 13.5f, 6.5f, 6.5f, 1.5f))
    val cari = garis("cari", bulat(11f, 11f, 6.5f), "M20 20l-4.2-4.2", tebal = 1.9f)
    val setelan = garis(
        "setelan", bulat(12f, 12f, 3f),
        "M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z",
    )
    private const val SUDUT = "M4 8V5.5A1.5 1.5 0 0 1 5.5 4H8M16 4h2.5A1.5 1.5 0 0 1 20 5.5V8M20 16v2.5a1.5 1.5 0 0 1-1.5 1.5H16M8 20H5.5A1.5 1.5 0 0 1 4 18.5V16"
    val pindai = garis("pindai", SUDUT, "M4 12h16", tebal = 2f)
    private const val KERTAS = "M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8z"
    val berkas = garis("berkas", KERTAS, "M14 3v5h5")
    val bukaBerkas = garis("buka_berkas", KERTAS, "M14 3v5h5", "M12 11v6M9 14h6")
    val halamanKosong = garis("halaman_kosong", kotak(5f, 3f, 14f, 18f, 2f))
    private const val BINTANG = "M12 3.5l2.6 5.3 5.9.9-4.3 4.1 1 5.8L12 16.9l-5.2 2.7 1-5.8-4.3-4.1 5.9-.9z"
    val bintang = garis("bintang", BINTANG)
    val bintangIsi = isi("bintang_isi", BINTANG)
    val folder = garis("folder", "M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z")
    // Ikon berarah ikut dicerminkan saat app berbahasa Arab (kanan-ke-kiri).
    val kembali = garis("kembali", "M15 5l-7 7 7 7", tebal = 2f, cermin = true)
    val lanjut = garis("lanjut", "M9 6l6 6-6 6", tebal = 2f, cermin = true)
    val lainnya = isi("lainnya", bulat(5.5f, 12f, 1.7f), bulat(12f, 12f, 1.7f), bulat(18.5f, 12f, 1.7f))
    val gembok = garis("gembok", kotak(5f, 11f, 14f, 10f, 2f), "M8 11V8a4 4 0 0 1 8 0v3", tebal = 2f)
    val gembokBuka = garis("gembok_buka", kotak(5f, 11f, 14f, 10f, 2f), "M8 11V8a4 4 0 0 1 7.7-1.5", tebal = 2f)
    val hati = isi("hati", "M12 20s-7.5-4.6-7.5-10A4.3 4.3 0 0 1 12 7.4 4.3 4.3 0 0 1 19.5 10c0 5.4-7.5 10-7.5 10z")
    val bagikan = garis("bagikan", bulat(18f, 5.5f, 2.5f), bulat(6f, 12f, 2.5f), bulat(18f, 18.5f, 2.5f), "M8.2 10.8l7.6-4.1M8.2 13.2l7.6 4.1")
    val cetak = garis("cetak", "M7 9V3.5h10V9", kotak(3.5f, 9f, 17f, 8f, 2f), "M7 14h10v6.5H7z")
    val warnaHalaman = garis("warna_halaman", "M20 14.5A8 8 0 1 1 9.5 4a6.5 6.5 0 0 0 10.5 10.5z")
    val tutup = garis("tutup", "M6 6l12 12M18 6L6 18", tebal = 2f)
    val centang = garis("centang", "M5 12.5l4.5 4.5L19 7.5", tebal = 2.2f)
    val atas = garis("atas", "M6 15l6-6 6 6", tebal = 2f)
    val bawah = garis("bawah", "M6 9l6 6 6-6", tebal = 2f)
    val salin = garis("salin", kotak(8f, 8f, 12f, 12f, 2f), "M16 8V6a2 2 0 0 0-2-2H6a2 2 0 0 0-2 2v8a2 2 0 0 0 2 2h2")
    val gambar = garis("gambar", kotak(3.5f, 4.5f, 17f, 15f, 2f), bulat(9f, 10f, 1.8f), "M20.5 16l-5-5-8.5 8.5")
    val gabung = garis("gabung", "M6 4v5a3 3 0 0 0 3 3h6a3 3 0 0 1 3 3v5", "M18 4v5a3 3 0 0 1-3 3", "M3.5 6.5L6 4l2.5 2.5", "M15.5 17.5L18 20l2.5-2.5")
    val pisah = garis("pisah", bulat(6f, 6.5f, 2.5f), bulat(6f, 17.5f, 2.5f), "M8.2 8l11.3 9M8.2 16L19.5 7")
    val aturHalaman = garis("atur_halaman", kotak(3.5f, 4f, 7f, 9f, 1f), kotak(13.5f, 4f, 7f, 9f, 1f), kotak(3.5f, 15.5f, 7f, 4.5f, 1f), kotak(13.5f, 15.5f, 7f, 4.5f, 1f))
    val kompres = garis("kompres", "M8 3.5v5H3.5M16 3.5v5h4.5M8 20.5v-5H3.5M16 20.5v-5h4.5")
    val redaksi = garis("redaksi", "M4 7h16M4 12h5M4 17h16", kotak(11f, 10f, 9f, 4f, 0.5f))
    val editTeks = garis("edit_teks", "M4 6h11M4 11h8M4 16h5", "M13.5 20l.8-3.3 5.2-5.2a1.6 1.6 0 0 1 2.3 2.3l-5.2 5.2z")
    // Bingkai gambar + pena seperti Edit teks.
    val editGambar = garis("edit_gambar", kotak(3f, 4f, 14f, 12f, 2f), bulat(7.5f, 8.5f, 1.4f), "M3.5 14.5l4-4 3.5 3.5", "M13.5 20.5l.8-3.3 5.2-5.2a1.6 1.6 0 0 1 2.3 2.3l-5.2 5.2z")
    // Bingkai gambar + panah melingkar: ganti gambar.
    val gantiGambar = garis("ganti_gambar", kotak(3f, 3f, 13f, 11f, 2f), "M3.5 11.5l3.5-3.5 3 3", "M20.5 13.5a5 5 0 0 1-8.6 4.6", "M11.5 21.5v-3.6h3.6")
    val perisai = garis("perisai", "M12 3l7 3v5.5c0 4.3-3 7.7-7 9.5-4-1.8-7-5.2-7-9.5V6z", "M9 12l2 2 4-4")
    val word = garis("word", KERTAS, "M8.5 11l1.3 5 1.7-4 1.7 4 1.3-5")
    val ocr = garis("ocr", SUDUT, "M9 15.5L12 8l3 7.5M10.2 13h3.6")
    val daftarIsi = garis("daftar_isi", "M9 6.5h11M9 12h11M9 17.5h11", "M4.5 6.5h.1M4.5 12h.1M4.5 17.5h.1", tebal = 2f)
    private const val PITA = "M6.5 4.5A1.5 1.5 0 0 1 8 3h8a1.5 1.5 0 0 1 1.5 1.5V21L12 17l-5.5 4z"
    val penanda = garis("penanda", PITA)
    val penandaIsi = isi("penanda_isi", PITA)
    val keHalaman = garis("ke_halaman", KERTAS, "M14 3v5h5", "M8.5 15h6.5M12.5 12.5L15 15l-2.5 2.5")
    val info = garis("info", bulat(12f, 12f, 8.5f), "M12 11v5.5", "M12 7.8v.1", tebal = 2f)
    val duaHalaman = garis(
        "dua_halaman",
        "M3 5.5A1.5 1.5 0 0 1 4.5 4H11v16H4.5A1.5 1.5 0 0 1 3 18.5z",
        "M13 4h6.5A1.5 1.5 0 0 1 21 5.5v13a1.5 1.5 0 0 1-1.5 1.5H13z",
    )
    // Empat halaman mini: kisi semua halaman.
    val kisi = garis("kisi", kotak(4f, 3.5f, 6.5f, 7.5f, 1.2f), kotak(13.5f, 3.5f, 6.5f, 7.5f, 1.2f), kotak(4f, 13f, 6.5f, 7.5f, 1.2f), kotak(13.5f, 13f, 6.5f, 7.5f, 1.2f))
    // Satu halaman dengan panah geser kiri-kanan: per halaman.
    val perHalaman = garis("per_halaman", kotak(7f, 3.5f, 10f, 17f, 1.5f), "M4 10l-2 2 2 2", "M20 10l2 2-2 2")
    // Buku terbuka + panah ke kiri: arah baca kanan ke kiri (arah dokumen, jadi tak ikut dicerminkan).
    val kananKeKiri = garis(
        "kanan_ke_kiri",
        "M3 4.5A1.5 1.5 0 0 1 4.5 3H11v11H4.5A1.5 1.5 0 0 1 3 12.5z",
        "M13 3h6.5A1.5 1.5 0 0 1 21 4.5v8a1.5 1.5 0 0 1-1.5 1.5H13z",
        "M20 19.5H4.5",
        "M7.5 16.5l-3 3 3 3",
    )
    val seret = garis("seret", "M5 9h14M5 15h14", tebal = 2f)
    val putar = garis("putar", "M20 11a8 8 0 1 0-2.3 5.7", "M20 5v6h-6")
    val hapus = garis("hapus", "M4 7h16", "M9 7V5a1 1 0 0 1 1-1h4a1 1 0 0 1 1 1v2", "M6 7l1 12a2 2 0 0 0 2 2h6a2 2 0 0 0 2-2l1-12", "M10 11v6M14 11v6")
    val ekstrak = garis("ekstrak", "M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h4", "M14 3v5h5v3", "M15 17h6M18 14l3 3-3 3")
    val tambah = garis("tambah", "M12 5v14M5 12h14", tebal = 2f)
    val jam = garis("jam", bulat(12f, 12f, 8.5f), "M12 7.5V12l3 2")
    val urutkan = garis("urutkan", "M4 6.5h16M4 12h11M4 17.5h6", tebal = 2f)
    val daftar = garis("daftar", kotak(4f, 4f, 16f, 4.5f, 1.2f), kotak(4f, 9.75f, 16f, 4.5f, 1.2f), kotak(4f, 15.5f, 16f, 4.5f, 1.2f))
    val layarUtama = garis("layar_utama", kotak(6f, 2.5f, 12f, 19f, 2.5f), "M12 8.5v6M9 11.5h6")
    val kunciRotasi = garis(
        "kunci_rotasi",
        "M20 12a8 8 0 0 1-13.7 5.6M6.3 21v-3.4h3.4",
        "M4 12a8 8 0 0 1 13.7-5.6M17.7 3v3.4h-3.4",
        kotak(9.5f, 11f, 5f, 4.5f, 1f),
        "M10.6 11V9.9a1.4 1.4 0 0 1 2.8 0V11",
    )
    val bandingkan = garis("bandingkan", kotak(3f, 4f, 8f, 16f, 1.5f), kotak(13f, 4f, 8f, 16f, 1.5f), "M5.5 9h3M15.5 9h3M15.5 13h3")
    val tukar = garis("tukar", "M8 19V5M4.5 8.5L8 5l3.5 3.5", "M16 5v14M12.5 15.5L16 19l3.5-3.5", tebal = 2f)
    val tumpuk = garis("tumpuk", kotak(3.5f, 3.5f, 12f, 12f, 2f), kotak(8.5f, 8.5f, 12f, 12f, 2f))
    val tautan = garis("tautan", "M10 14a4 4 0 0 0 5.66 0l3-3a4 4 0 0 0-5.66-5.66l-1 1", "M14 10a4 4 0 0 0-5.66 0l-3 3a4 4 0 0 0 5.66 5.66l1-1")
    val unduh = garis("unduh", "M12 4v11M7.5 10.5L12 15l4.5-4.5", "M5 19.5h14", tebal = 2f)
    val stabilo = garis("stabilo", "M9 15l-3 3v2h5l3-3", "M9 15l7.5-7.5a2.1 2.1 0 0 1 3 3L12 18", "M4 21h16")
    val pena = garis("pena", "M4 20l1.5-5L16 4.5a2.1 2.1 0 0 1 3 3L8.5 18z", "M14 6.5l3 3")
    val catatan = garis("catatan", "M5 4h14a1 1 0 0 1 1 1v10l-5 5H5a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1z", "M15 20v-5h5", "M8 9h8M8 12.5h5")
    val tandaTangan = garis("tanda_tangan", "M3 17c3-1 4.5-9 7-9s-1.5 9 1.5 9 3-4 4.5-4 1 3 3 3", "M3 21h18")
    val penghapus = garis("penghapus", "M8 20h12", "M5.6 13.4l7-7a2 2 0 0 1 2.8 0l3.2 3.2a2 2 0 0 1 0 2.8L12 19H8.6l-3-3a1.8 1.8 0 0 1 0-2.6z", "M9.5 9.5l5 5")
    val urung = garis("urung", "M9 14L4 9l5-5", "M4 9h10.5a5.5 5.5 0 0 1 0 11H11", cermin = true)
    val ulang = garis("ulang", "M15 14l5-5-5-5", "M20 9H9.5a5.5 5.5 0 0 0 0 11H13", cermin = true)
    val bentuk = garis("bentuk", kotak(3.5f, 10f, 10f, 10f, 1.5f), bulat(15.5f, 8.5f, 5f))
    val bentukGaris = garis("bentuk_garis", "M5 19L19 5")
    val bentukPanah = garis("bentuk_panah", "M5 19L19 5", "M11 5h8v8")
    val bentukKotak = garis("bentuk_kotak", kotak(4f, 6f, 16f, 12f, 1f))
    val bentukElips = garis("bentuk_elips", "M3.5 12a8.5 6 0 1 0 17 0a8.5 6 0 1 0-17 0z")
    val area = garis("area", "M4 8V4h4M16 4h4v4M20 16v4h-4M8 20H4v-4", kotak(8.5f, 8.5f, 7f, 7f, 1f))
    val teks = garis("teks", "M5 7V5h14v2", "M12 5v14", "M9 19h6")
    val bacaKeras = garis("baca_keras", "M4 9.5v5h3.5l4.5 4v-13l-4.5 4z", "M15.5 9a4 4 0 0 1 0 6", "M18.2 6.3a7.8 7.8 0 0 1 0 11.4")
    val modeBaca = garis(
        "mode_baca",
        "M12 6.5C10 5 7.2 4.6 3.5 5v13c3.7-.4 6.5 0 8.5 1.5 2-1.5 4.8-1.9 8.5-1.5V5c-3.7-.4-6.5 0-8.5 1.5z",
        "M12 6.5v13",
    )
    val terjemah = garis("terjemah", "M3.5 5.5h9M8 3.5v2", "M5.5 5.5c.6 3.2 2.6 5.6 5.5 7", "M10.5 5.5c-.8 3.6-3.2 6.4-6.5 8", "M12.5 20.5l4-9.5 4 9.5M14 17h5")
    val mainkan = isi("mainkan", "M8 5.2v13.6a.8.8 0 0 0 1.2.7l10.6-6.8a.8.8 0 0 0 0-1.4L9.2 4.5a.8.8 0 0 0-1.2.7z")
    val jeda = isi("jeda", kotak(6.5f, 5f, 4f, 14f, 1.2f), kotak(13.5f, 5f, 4f, 14f, 1.2f))
    val kalimatSebelumnya = garis("kalimat_sebelumnya", "M6.5 6v12", "M18 6.8v10.4a.6.6 0 0 1-.9.5L9.8 12.5a.6.6 0 0 1 0-1l7.3-5.2a.6.6 0 0 1 .9.5z", tebal = 2f)
    val kalimatBerikutnya = garis("kalimat_berikutnya", "M17.5 6v12", "M6 6.8v10.4a.6.6 0 0 0 .9.5l7.3-5.2a.6.6 0 0 0 0-1L6.9 6.3a.6.6 0 0 0-.9.5z", tebal = 2f)
    val situs = garis("situs", bulat(12f, 12f, 8.5f), "M3.5 12h17", "M12 3.5c2.4 2.3 3.5 5.2 3.5 8.5s-1.1 6.2-3.5 8.5c-2.4-2.3-3.5-5.2-3.5-8.5s1.1-6.2 3.5-8.5z")
    val surat = garis("surat", kotak(3f, 5.5f, 18f, 13f, 2.2f), "M4 7.5l8 5.5 8-5.5")
    val linkedin = garis("linkedin", kotak(3.5f, 3.5f, 17f, 17f, 3.5f), "M8 10.5v6", "M8 7.5v.01", "M11.5 16.5v-6", "M11.5 13.2a2.6 2.6 0 0 1 5.2 0v3.3", tebal = 1.9f)
    val kode = garis("kode", "M8.5 7.5L4 12l4.5 4.5", "M15.5 7.5L20 12l-4.5 4.5", "M13.2 5.5l-2.4 13", tebal = 1.9f)
}

private fun garis(nama: String, vararg jalur: String, tebal: Float = 1.8f, cermin: Boolean = false): ImageVector =
    bangun(nama, jalur, isi = false, tebal = tebal, cermin = cermin)

private fun isi(nama: String, vararg jalur: String): ImageVector = bangun(nama, jalur, isi = true, tebal = 0f, cermin = false)

private fun bangun(nama: String, jalur: Array<out String>, isi: Boolean, tebal: Float, cermin: Boolean): ImageVector =
    ImageVector.Builder(name = nama, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f, autoMirror = cermin)
        .apply {
            jalur.forEach { d ->
                addPath(
                    pathData = PathParser().parsePathString(d).toNodes(),
                    fill = if (isi) SolidColor(Color.Black) else null,
                    stroke = if (isi) null else SolidColor(Color.Black),
                    strokeLineWidth = tebal,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }
        .build()

private fun bulat(cx: Float, cy: Float, r: Float) = "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"

private fun kotak(x: Float, y: Float, l: Float, t: Float, r: Float): String {
    val dl = l - 2 * r
    val dt = t - 2 * r
    return "M${x + r} ${y}h${dl}a$r $r 0 0 1 $r ${r}v${dt}a$r $r 0 0 1 ${-r} ${r}h${-dl}a$r $r 0 0 1 ${-r} ${-r}v${-dt}a$r $r 0 0 1 $r ${-r}z"
}
