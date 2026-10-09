package com.larkpdf.engine

import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Hitungan ukuran render. Murni, tanpa Android, jadi diuji di JVM. */
object Ukuran {
    /** Batas sisi kanvas di lark_engine.cpp. */
    const val SISI_MAKS = 8192

    /** Batas piksel satu kanvas: 4096 x 4096 (64 MB RGBA). */
    const val PIKSEL_MAKS = 4096 * 4096

    /** Tinggi piksel halaman [lebarPt] x [tinggiPt] (poin PDF) bila dirender selebar [lebarPx]. */
    fun tinggiUntukLebar(lebarPt: Float, tinggiPt: Float, lebarPx: Int): Int {
        require(lebarPt > 0f && tinggiPt > 0f) { "ukuran halaman harus positif" }
        require(lebarPx > 0) { "lebar piksel harus positif" }
        return (lebarPx * tinggiPt / lebarPt).roundToInt().coerceAtLeast(1)
    }

    /**
     * Mengecilkan [lebar] x [tinggi] secara proporsional sampai muat di
     * [SISI_MAKS] per sisi dan [PIKSEL_MAKS] total. Ukuran yang sudah muat tak diubah.
     */
    fun batasi(lebar: Int, tinggi: Int): Pair<Int, Int> {
        require(lebar > 0 && tinggi > 0) { "ukuran harus positif" }
        var skala = 1.0
        skala = minOf(skala, SISI_MAKS.toDouble() / lebar, SISI_MAKS.toDouble() / tinggi)
        val piksel = lebar.toDouble() * tinggi
        if (piksel * skala * skala > PIKSEL_MAKS) skala = sqrt(PIKSEL_MAKS / piksel)
        if (skala >= 1.0) return lebar to tinggi
        val l = (lebar * skala).toInt().coerceAtLeast(1)
        val t = (tinggi * skala).toInt().coerceAtLeast(1)
        return l to t
    }
}
