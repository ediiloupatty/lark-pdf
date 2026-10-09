package com.larkpdf.engine

/** Kotak di halaman sebagai pecahan 0–1 dari kiri-atas (aman untuk halaman diputar/di-crop). */
data class Kotak(val x0: Float, val y0: Float, val x1: Float, val y1: Float) {
    companion object {
        /** [x0, y0, x1, y1, ...] → daftar kotak. */
        fun dariRata(rata: FloatArray): List<Kotak> =
            List(rata.size / 4) { i -> Kotak(rata[i * 4], rata[i * 4 + 1], rata[i * 4 + 2], rata[i * 4 + 3]) }

        /** [nomorHasil, x0, y0, x1, y1, ...] → satu daftar kotak per hasil, urut nomor. */
        fun kelompokkan(rata: FloatArray): List<List<Kotak>> {
            val hasil = sortedMapOf<Int, MutableList<Kotak>>()
            var i = 0
            while (i + 4 < rata.size) {
                hasil.getOrPut(rata[i].toInt()) { mutableListOf() }
                    .add(Kotak(rata[i + 1], rata[i + 2], rata[i + 3], rata[i + 4]))
                i += 5
            }
            return hasil.values.toList()
        }
    }
}
