package com.larkpdf.app.data.word

import com.larkpdf.engine.PotongTeks
import com.larkpdf.engine.StrukturHalaman
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** Kepala/kaki bagian: paragraf (bisa berisi [NomorHalaman]) dan jarak tepinya dari tepi kertas. */
data class Tepian(val paragraf: List<Paragraf>, val jarak: Float)

/** Penomoran halaman bagian: mulai dari [awal], format Word ("decimal", "lowerRoman", "upperRoman"). */
data class Penomoran(val awal: Int, val format: String)

/**
 * Kepala dan kaki halaman (judul berjalan, nomor halaman, lisensi): blok baris di tepi atas/bawah
 * yang polanya berulang di halaman-halaman bagian. Dijadikan kepala/kaki Word sungguhan; angka yang
 * naik satu per halaman jadi nomor halaman otomatis. Selain lebih rapi untuk diedit, baris itu tak
 * lagi ikut aliran teks: tanpa ini selisih kecil pembungkusan baris mendorongnya ke halaman baru.
 */
internal object CariTepian {
    class Hasil(
        val halaman: List<StrukturHalaman>,
        private val kepala: Pilihan?,
        private val kaki: Pilihan?,
        val nomor: Penomoran?,
    ) {
        fun kepala(m: Margin) = kepala?.tepian(m)
        fun kaki(m: Margin) = kaki?.tepian(m)

        /** Isi halaman mulai di bawah kepala dan berakhir di atas kaki. */
        fun batasi(m: Margin, tinggi: Float): Margin = m.copy(
            atas = kepala?.let { max(m.atas, it.bawahnya + 2f) } ?: m.atas,
            bawah = kaki?.let { max(m.bawah, tinggi - it.atasnya + 2f) } ?: m.bawah,
        )
    }

    class Baris(val span: List<PotongTeks>) {
        val x0 = span.minOf { it.x0 }
        val x1 = span.maxOf { it.x1 }
        val y0 = span.minOf { it.y0 }
        val y1 = span.maxOf { it.y1 }
        val utama = span.maxBy { it.teks.length }
        val teks = span.joinToString(" ") { it.teks.trim() }.replace(Regex("\\s+"), " ").trim()
        val pola = teks.replace(ANGKA, "#")
        val angka = ANGKA.findAll(teks).map { it.value.toIntOrNull() ?: -1 }.toList()
    }

    /** Baris-baris kepala/kaki terpilih (dari halaman contoh) dan token angka yang jadi nomor halaman. */
    class Pilihan(
        private val baris: List<Baris>,
        private val nomorDi: Pair<Int, Int>?,
        private val lebar: Float,
        private val tinggi: Float,
        private val bawah: Boolean,
    ) {
        val atasnya get() = baris.minOf { it.y0 }
        val bawahnya get() = baris.maxOf { it.y1 }

        fun tepian(m: Margin): Tepian {
            val b = baris.sortedBy { it.y0 }
            val paragraf = b.mapIndexed { i, l ->
                val gaya = Lari(
                    teks = "",
                    font = Tata.namaFont(l.utama.font, l.utama.teks),
                    ukuran = ((l.utama.ukuran * 2).roundToInt() / 2f).coerceAtLeast(1f),
                    tebal = l.utama.tebal,
                    miring = l.utama.miring,
                    warna = l.utama.warna.takeIf { w -> ((w shr 16) and 0xFF) >= 16 || ((w shr 8) and 0xFF) >= 16 || (w and 0xFF) >= 16 } ?: 0,
                )
                val asli = baris.indexOf(l)
                val isi = ArrayList<Isi>()
                if (nomorDi != null && nomorDi.first == asli) {
                    val m0 = ANGKA.findAll(l.teks).toList()[nomorDi.second]
                    l.teks.substring(0, m0.range.first).takeIf { it.isNotEmpty() }?.let { isi += gaya.copy(teks = it) }
                    isi += NomorHalaman(gaya)
                    l.teks.substring(m0.range.last + 1).takeIf { it.isNotEmpty() }?.let { isi += gaya.copy(teks = it) }
                } else {
                    isi += gaya.copy(teks = l.teks)
                }
                val tengah = (l.x0 + l.x1) / 2
                val kananIsi = lebar - m.kanan
                val rata = when {
                    abs(tengah - lebar / 2) <= 0.04f * lebar || abs(tengah - (m.kiri + kananIsi) / 2) <= 0.02f * lebar -> Rata.TENGAH
                    l.x1 >= kananIsi - 0.04f * lebar && l.x0 > 0.35f * lebar -> Rata.KANAN
                    else -> Rata.KIRI
                }
                val jarak = if (i > 0) l.utama.dasar - b[i - 1].utama.dasar else null
                Paragraf(
                    isi, rata,
                    kiri = if (rata == Rata.KIRI) (l.x0 - m.kiri).coerceAtLeast(0f) else 0f,
                    kanan = if (rata == Rata.KANAN) (kananIsi - l.x1).coerceAtMost(0f) else 0f,
                    jarakBaris = jarak?.takeIf { it > 0f && it < 3f * l.utama.ukuran },
                )
            }
            val jarak = if (bawah) tinggi - b.maxOf { it.y1 } else b.minOf { it.y0 }
            return Tepian(paragraf, jarak.coerceAtLeast(0f))
        }
    }

    private val ANGKA = Regex("\\d{1,4}")
    private val ROMAWI = Regex("^[-–—\\s]*([ivxlcdm]{1,7}|[IVXLCDM]{1,7})[-–—\\s]*$")

    fun cari(halaman: List<StrukturHalaman>): Hasil {
        val bawah = halaman.map { blok(it, bawah = true) }
        val atas = halaman.map { blok(it, bawah = false) }
        val kaki = pilih(halaman, bawah, true)
        val kepala = pilih(halaman, atas, false)
        val baru = halaman.mapIndexed { i, s ->
            val buang = HashSet<PotongTeks>()
            kaki?.let { (_, n, hal) -> if (i in hal) bawah[i].take(n).forEach { buang += it.span } }
            kepala?.let { (_, n, hal) -> if (i in hal) atas[i].take(n).forEach { buang += it.span } }
            if (buang.isEmpty()) s else s.copy(teks = s.teks.filter { it !in buang })
        }
        return Hasil(baru, kepala?.first?.first, kaki?.first?.first, kaki?.first?.second ?: kepala?.first?.second)
    }

    /** Baris di tepi bawah (atau atas) halaman, dari tepi ke dalam, yang terpisah jelas dari isi. */
    private fun blok(s: StrukturHalaman, bawah: Boolean): List<Baris> {
        val teks = s.teks.filter { !it.tegak && it.teks.isNotBlank() }
        val baris = ArrayList<MutableList<PotongTeks>>()
        for (t in teks.sortedBy { it.dasar }) {
            val b = baris.lastOrNull()
            if (b != null && abs(b.first().dasar - t.dasar) <= 0.3f * max(b.first().ukuran, t.ukuran)) b += t else baris += mutableListOf(t)
        }
        val urut = baris.map { Baris(it.sortedBy { t -> t.x0 }) }.let { if (bawah) it.reversed() else it }
        val hasil = ArrayList<Baris>()
        for (b in urut) {
            val diTepi = if (bawah) b.y0 >= 0.8f * s.tinggi else b.y1 <= 0.2f * s.tinggi
            val lalu = hasil.lastOrNull()
            val rapat = lalu == null || (if (bawah) lalu.y0 - b.y1 else b.y0 - lalu.y1) <= 0.8f * lalu.utama.ukuran
            if (!diTepi || !rapat || hasil.size >= 6) break
            hasil += b
        }
        // Blok harus terpisah dari isi halaman; kalau tidak, kurangi barisnya.
        while (hasil.isNotEmpty()) {
            val dalam = urut.getOrNull(hasil.size) ?: return emptyList()
            val ujung = hasil.last()
            val celah = if (bawah) ujung.y0 - dalam.y1 else dalam.y0 - ujung.y1
            if (celah >= 0.6f * ujung.utama.ukuran) break
            hasil.removeAt(hasil.size - 1)
        }
        return hasil
    }

    /** ((pilihan, penomoran), jumlah baris, halaman yang cocok), atau null. */
    private fun pilih(halaman: List<StrukturHalaman>, blok: List<List<Baris>>, bawah: Boolean): Triple<Pair<Pilihan, Penomoran?>, Int, Set<Int>>? {
        val maks = blok.maxOfOrNull { it.size } ?: 0
        for (n in maks downTo 1) {
            val pola = blok.withIndex().filter { it.value.size >= n }.groupBy { b -> b.value.take(n).joinToString("\n") { it.pola } }
            val grup = pola.values.maxByOrNull { it.size } ?: continue
            val satuHalaman = halaman.size == 1 && n == 1
            if (!satuHalaman && (grup.size < 2 || grup.size * 2 < halaman.size)) continue
            val contoh = grup.first()
            // Token angka yang naik satu per halaman = nomor halaman.
            var nomorDi: Pair<Int, Int>? = null
            var awal = 0
            loop@ for (l in 0 until n) for (t in contoh.value[l].angka.indices) {
                val geser = grup.map { it.value[l].angka.getOrNull(t)?.minus(it.index) }
                if (geser.all { it != null && it == geser.first() } && (grup.size >= 2 || satuHalaman)) {
                    nomorDi = l to t
                    awal = geser.first()!!
                    break@loop
                }
            }
            if (satuHalaman) {
                // Satu halaman: hanya baris nomor halaman yang pasti kaki/kepala.
                val b = contoh.value[0]
                val romawi = ROMAWI.matchEntire(b.teks)
                if (romawi == null && !(b.angka.size == 1 && b.teks.length <= 12)) return null
                if (romawi != null) {
                    val r = romawi.groupValues[1]
                    val v = nilaiRomawi(r) ?: return null
                    return Triple(Pilihan(listOf(b), null, halaman[0].lebar, halaman[0].tinggi, bawah) to Penomoran(v, if (r[0].isLowerCase()) "lowerRoman" else "upperRoman"), 1, setOf(0))
                }
            }
            val nomor = nomorDi?.let { if (awal >= 1) Penomoran(awal, "decimal") else null }
            val s = halaman[contoh.index]
            val pilihan = Pilihan(contoh.value.take(n), nomorDi.takeIf { nomor != null }, s.lebar, s.tinggi, bawah)
            return Triple(pilihan to nomor, n, grup.map { it.index }.toSet())
        }
        return null
    }

    private fun nilaiRomawi(r: String): Int? {
        val nilai = mapOf('i' to 1, 'v' to 5, 'x' to 10, 'l' to 50, 'c' to 100, 'd' to 500, 'm' to 1000)
        val a = r.lowercase().map { nilai[it] ?: return null }
        var n = 0
        for (i in a.indices) n += if (i + 1 < a.size && a[i] < a[i + 1]) -a[i] else a[i]
        return n.takeIf { it in 1..3999 }
    }
}
