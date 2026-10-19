package com.larkpdf.app.data.ttd

import java.nio.charset.Charset
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Isi aliran tampilan tanda tangan digital untuk BBox [0 0 lebar tinggi] (poin,
 * arah layar): coretan tanda tangan di kiri (bila ada), lalu tiga baris teks:
 * label, nama penanda tangan (tebal), dan waktu, di atas latar putih 85%. Font /F1
 * Helvetica, /F2 Helvetica-Bold (WinAnsi), dan /GS1 disediakan mesin di /Resources.
 */
object Tampilan {
    /**
     * [coretan] = goresan dinormalkan 0–1 (y ke bawah) dengan [rasio] lebar/tinggi; [isi] = bentuk
     * tertutup (tanda tangan diketik/dari foto) di kotak yang sama, diisi aturan nonzero. [warna] = ARGB tinta.
     */
    fun buat(
        lebar: Float,
        tinggi: Float,
        label: String,
        nama: String,
        waktu: String,
        coretan: List<FloatArray>?,
        rasio: Float,
        isi: List<FloatArray>? = null,
        warna: Int = WARNA_TINTA,
    ): ByteArray {
        val s = StringBuilder()
        val tepi = min(lebar, tinggi) * 0.08f
        s.append("q 0 0 ${a(lebar)} ${a(tinggi)} re W n\n")
        // Latar putih 85%: tetap terbaca walau ditaruh di atas tulisan halaman.
        s.append("q /GS1 gs 1 g 0 0 ${a(lebar)} ${a(tinggi)} re f Q\n")
        var xTeks = tepi
        if ((!coretan.isNullOrEmpty() || !isi.isNullOrEmpty()) && rasio > 0f) {
            var hC = tinggi - 2 * tepi
            var wC = hC * rasio
            val maks = lebar * 0.42f
            if (wC > maks) {
                hC *= maks / wC
                wC = maks
            }
            val ox = tepi
            val oy = (tinggi - hC) / 2
            val rgb = "${a(((warna shr 16) and 0xFF) / 255f)} ${a(((warna shr 8) and 0xFF) / 255f)} ${a((warna and 0xFF) / 255f)}"
            if (!isi.isNullOrEmpty()) {
                s.append("$rgb rg\n")
                for (g in isi) {
                    if (g.size < 6) continue
                    for (i in 0 until g.size / 2) {
                        s.append(a(ox + g[i * 2] * wC)).append(' ').append(a(oy + (1f - g[i * 2 + 1]) * hC)).append(if (i == 0) " m\n" else " l\n")
                    }
                    s.append("h\n")
                }
                s.append("f\n")
            }
            s.append("$rgb RG ${a(max(0.6f, hC * 0.025f))} w 1 J 1 j\n")
            for (g in coretan.orEmpty()) {
                if (g.size < 4) continue
                for (i in 0 until g.size / 2) {
                    val x = ox + g[i * 2] * wC
                    val y = oy + (1f - g[i * 2 + 1]) * hC
                    s.append(a(x)).append(' ').append(a(y)).append(if (i == 0) " m\n" else " l\n")
                }
                s.append("S\n")
            }
            xTeks = ox + wC + tepi
        }
        val lebarTeks = max(1f, lebar - xTeks - tepi)
        // Tiga baris: label 0,8u, nama 1,15u (tebal), waktu 0,8u; jarak baris 1,2.
        var u = (tinggi - 2 * tepi) / ((0.8f + 1.15f + 0.8f) * 1.2f)
        val terlebar = max(max(lebarTeks(label, 0.8f * u, false), lebarTeks(nama, 1.15f * u, true)), lebarTeks(waktu, 0.8f * u, false))
        if (terlebar > lebarTeks) u *= lebarTeks / terlebar
        val tinggiBlok = (0.8f + 1.15f + 0.8f) * 1.2f * u
        var garisDasar = tinggi / 2 + tinggiBlok / 2 - 0.8f * u
        s.append("BT\n")
        baris(s, "/F1", 0.8f * u, "0.35 g", xTeks, garisDasar, label)
        garisDasar -= 1.15f * u * 1.2f
        baris(s, "/F2", 1.15f * u, "0 g", xTeks, garisDasar, nama)
        garisDasar -= 0.8f * u * 1.25f
        baris(s, "/F1", 0.8f * u, "0.35 g", xTeks, garisDasar, waktu)
        s.append("ET\nQ\n")
        return s.toString().toByteArray(WINANSI)
    }

    private fun baris(s: StringBuilder, font: String, ukuran: Float, warna: String, x: Float, y: Float, teks: String) {
        s.append("$font ${a(ukuran)} Tf $warna 1 0 0 1 ${a(x)} ${a(y)} Tm (").append(lolos(teks)).append(") Tj\n")
    }

    /** Semua huruf [teks] termuat WinAnsi (Helvetica standar PDF); selain itu tertulis "?". */
    fun bisaDitulis(teks: String): Boolean = WINANSI.newEncoder().canEncode(teks)

    /** Lebar teks Helvetica (poin); huruf di luar ASCII dianggap selebar "n". */
    fun lebarTeks(teks: String, ukuran: Float, tebal: Boolean): Float {
        var per1000 = 0
        for (c in teks) per1000 += if (c.code in 32..126) LEBAR[c.code - 32] else 556
        return per1000 / 1000f * ukuran * if (tebal) 1.08f else 1f
    }

    private fun lolos(t: String) = t.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)").replace("\r", " ").replace("\n", " ")

    private fun a(v: Float) = String.format(Locale.ROOT, "%.2f", v).trimEnd('0').trimEnd('.').ifEmpty { "0" }

    private val WINANSI: Charset = Charset.forName("windows-1252")

    /** Biru tua tinta tanda tangan (sama dengan TandaTangan.WARNA_BIRU). */
    private const val WARNA_TINTA = 0xFF1C2A5C.toInt()

    // Lebar AFM Helvetica, karakter 32–126.
    private val LEBAR = intArrayOf(
        278, 278, 355, 556, 556, 889, 667, 191, 333, 333, 389, 584, 278, 333, 278, 278,
        556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 278, 278, 584, 584, 584, 556,
        1015, 667, 667, 722, 722, 667, 611, 778, 722, 278, 500, 667, 556, 833, 722, 778,
        667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 278, 278, 278, 469, 556,
        333, 556, 556, 500, 556, 556, 278, 556, 556, 222, 222, 500, 222, 833, 556, 556,
        556, 556, 333, 500, 278, 556, 500, 722, 500, 500, 500, 334, 260, 334, 584,
    )
}
