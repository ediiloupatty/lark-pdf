package com.larkpdf.app.data.banding

import com.larkpdf.app.data.word.Tata
import com.larkpdf.engine.IsiBanding
import com.larkpdf.engine.Kotak
import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Gaya teks yang dibandingkan. [font] = nama keluarga yang sudah dibersihkan ("Calibri", "Arial"). */
data class Gaya(val font: String, val ukuran: Float, val warna: Int, val tebal: Boolean, val miring: Boolean)

/**
 * Satu token dokumen, urut baca. [kunci] = bentuk pembanding (NFKC; tanda kutip dan tanda pisah
 * disamakan). [bisaFormat] = gayanya layak dibandingkan (bukan lapisan OCR, bukan teks tegak).
 */
class Token(
    val teks: String,
    val kunci: String,
    val halaman: Int,
    val kotak: List<Kotak>,
    val pisah: Int,
    val gaya: Gaya,
    val bisaFormat: Boolean,
)

class Gambar(val halaman: Int, val kotak: Kotak, val sidik: Long, val rata: Int)

/**
 * Isi satu dokumen untuk Bandingkan. [token] = badan teks urut baca; [kepala] = kepala/kaki
 * halaman yang berulang (judul berjalan, nomor halaman), dibandingkan terpisah per pasangan
 * halaman supaya teks yang mengalir ke halaman lain tak tampak berpindah melewatinya.
 * [ukuran] = lebar x tinggi tiap halaman (poin).
 */
class IsiDokumen(val token: List<Token>, val kepala: List<Token>, val gambar: List<Gambar>, val ukuran: List<Pair<Float, Float>>) {
    val jumlahHalaman get() = ukuran.size

    /** Indeks token badan pertama tiap halaman; [jumlahHalaman] + 1 entri. */
    val awalHalaman: IntArray = awal(token)

    /** Indeks token kepala/kaki pertama tiap halaman. */
    val awalKepala: IntArray = awal(kepala)

    /** Halaman hasil pindaian tanpa lapisan teks: isinya tak bisa dibandingkan. */
    val halamanTanpaTeks: List<Int> = ukuran.indices.filter { h ->
        val huruf = (awalHalaman[h] until awalHalaman[h + 1]).sumOf { i -> token[i].kunci.count { it.isLetterOrDigit() } }
        huruf < HURUF_BERTEKS && gambar.any { it.halaman == h && (it.kotak.x1 - it.kotak.x0) * (it.kotak.y1 - it.kotak.y0) >= 0.4f }
    }

    fun daftar(diKepala: Boolean): List<Token> = if (diKepala) kepala else token

    /** Teks token [r] digabung seperti tampil; dipotong "…" bila lebih dari [maks] huruf. */
    fun teks(r: IntRange, maks: Int = Int.MAX_VALUE, diKepala: Boolean = false): String {
        val daftar = daftar(diKepala)
        val b = StringBuilder()
        for (i in r) {
            val t = daftar[i]
            if (i > r.first && t.pisah > 0) b.append(' ')
            b.append(t.teks)
            if (b.length > maks) return b.substring(0, maks).trimEnd() + "\u2026"
        }
        return b.toString()
    }

    private fun awal(daftar: List<Token>) = IntArray(ukuran.size + 1).also { awal ->
        var i = 0
        for (h in ukuran.indices) {
            awal[h] = i
            while (i < daftar.size && daftar[i].halaman == h) i++
        }
        awal[ukuran.size] = daftar.size
    }

    companion object {
        const val HURUF_BERTEKS = 20

        /** Pita kepala/kaki halaman: sepersepuluh teratas dan terbawah. */
        private const val PITA_TEPI = 0.1f

        /** Dari isi tiap halaman (null = halaman gagal dibaca, dianggap kosong). */
        fun dari(halaman: List<IsiBanding?>, ukuran: List<Pair<Float, Float>>): IsiDokumen {
            val semua = ArrayList<Token>()
            val gambar = ArrayList<Gambar>()
            halaman.forEachIndexed { h, isi ->
                if (isi == null) return@forEachIndexed
                var pertama = true
                for (t in isi.token) {
                    val k = kunci(t.teks)
                    if (k.isEmpty()) continue
                    val gaya = Gaya(Tata.namaFont(t.font, t.teks), t.ukuran, t.warna, t.tebal, t.miring)
                    semua += Token(t.teks, k, h, t.kotak, if (pertama) 2 else t.pisah, gaya, bisaFormat = !t.samar && !t.tegak)
                    pertama = false
                }
                isi.gambar.forEach { gambar += Gambar(h, it.kotak, it.sidik, it.rata) }
            }
            val kepala = kepalaBerulang(semua)
            return IsiDokumen(semua.filterIndexed { i, _ -> !kepala[i] }, semua.filterIndexed { i, _ -> kepala[i] }, gambar, ukuran)
        }

        /**
         * Baris di pita atas/bawah halaman yang (angka diabaikan) muncul di dua halaman atau
         * lebih: judul berjalan, "Halaman 3 dari 10", nomor halaman.
         */
        private fun kepalaBerulang(token: List<Token>): BooleanArray {
            val hasil = BooleanArray(token.size)
            // Baris = token berurutan di halaman yang sama tanpa ganti baris.
            val baris = ArrayList<IntRange>()
            var mulai = 0
            for (i in 1..token.size) {
                if (i == token.size || token[i].pisah == 2 || token[i].halaman != token[mulai].halaman) {
                    baris += mulai until i
                    mulai = i
                }
            }
            val tanda = HashMap<String, MutableSet<Int>>()
            val tandaBaris = arrayOfNulls<String>(baris.size)
            for ((n, r) in baris.withIndex()) {
                val atas = r.all { i -> token[i].kotak.all { it.y1 <= PITA_TEPI } }
                val bawah = r.all { i -> token[i].kotak.all { it.y0 >= 1f - PITA_TEPI } }
                if (!atas && !bawah) continue
                val t = (if (atas) "^" else "_") + r.joinToString(" ") { i -> token[i].kunci.replace(ANGKA, "#") }
                tandaBaris[n] = t
                tanda.getOrPut(t) { HashSet() } += token[r.first].halaman
            }
            for ((n, r) in baris.withIndex()) {
                val t = tandaBaris[n] ?: continue
                if (tanda.getValue(t).size >= 2) for (i in r) hasil[i] = true
            }
            return hasil
        }

        private val ANGKA = Regex("[0-9]+")

        /** Bentuk pembanding: ligatur/lebar penuh diuraikan, tanda kutip dan tanda pisah disamakan. */
        fun kunci(teks: String): String {
            val s = Normalizer.normalize(teks, Normalizer.Form.NFKC)
            val b = StringBuilder(s.length)
            for (c in s) {
                when (c) {
                    '\u2018', '\u2019', '\u201A', '\u201B', '\u2032', '`', '\u00B4' -> b.append('\'')
                    '\u201C', '\u201D', '\u201E', '\u201F', '\u2033' -> b.append('"')
                    '\u2010', '\u2011', '\u2012', '\u2013', '\u2014', '\u2015', '\u2212' -> b.append('-')
                    '\u00AD', '\u200B', '\u200C', '\u200D', '\u2060', '\uFEFF' -> {}
                    else -> b.append(c)
                }
            }
            return b.toString()
        }
    }
}

enum class Jenis { TAMBAH, HAPUS, UBAH, FORMAT, GAMBAR }

enum class Aspek { FONT, UKURAN, TEBAL, MIRING, WARNA }

enum class JenisGambar { TAMBAH, HAPUS, GANTI }

/**
 * Letak perubahan di satu dokumen: [sorot] per halaman (pecahan), [fokus] = bagian yang
 * ditunjukkan saat perubahan dibuka. [sisip] = di dokumen ini hanya ada titik sisip (isinya
 * ditambahkan atau dihapus di dokumen lain).
 */
class Tempat(val halaman: Int, val sorot: Map<Int, List<Kotak>>, val fokus: Kotak, val sisip: Boolean = false)

/**
 * Satu perubahan. [a]/[b] = rentang token di lama/baru (kosong untuk sisi yang tak punya isi);
 * [diKepala] = rentang itu menunjuk token kepala/kaki halaman ([IsiDokumen.kepala]), bukan badan.
 * [urutan] = posisi baca di dokumen baru (untuk mengurutkan). [tepi] = hanya di kepala/kaki
 * halaman (judul berjalan, nomor halaman): disembunyikan dari daftar utama.
 * [halamanUtuhLama]/[halamanUtuhBaru] = halaman yang seluruh isinya dihapus/ditambahkan.
 */
class Perubahan(
    val jenis: Jenis,
    val lama: Tempat?,
    val baru: Tempat?,
    val urutan: Double,
    val a: IntRange = IntRange.EMPTY,
    val b: IntRange = IntRange.EMPTY,
    val diKepala: Boolean = false,
    val aspek: Set<Aspek> = emptySet(),
    val gayaLama: Gaya? = null,
    val gayaBaru: Gaya? = null,
    val gambar: JenisGambar? = null,
    val tepi: Boolean = false,
    val halamanUtuhLama: List<Int> = emptyList(),
    val halamanUtuhBaru: List<Int> = emptyList(),
)

/**
 * Hasil Bandingkan. [pasanganHalaman] = halaman lama/baru yang sejajar, urut baca (null = halaman
 * itu tak punya pasangan: dihapus/ditambahkan). [seluruhDokumen] = aspek format yang berubah di
 * hampir semua teks (mis. font diganti): tak dihitung per tempat. [sama] = jumlah token yang sama.
 */
class HasilBanding(
    val lama: IsiDokumen,
    val baru: IsiDokumen,
    val perubahan: List<Perubahan>,
    val pasanganHalaman: List<Pair<Int?, Int?>>,
    val seluruhDokumen: Set<Aspek>,
    val peta: PetaSelaras,
    val sama: Int,
) {
    fun teksLama(p: Perubahan, maks: Int = Int.MAX_VALUE) = lama.teks(p.a, maks, p.diKepala)

    fun teksBaru(p: Perubahan, maks: Int = Int.MAX_VALUE) = baru.teks(p.b, maks, p.diKepala)
}

object Banding {
    /** Rentang beda [aLo, aHi) di lama dan [bLo, bHi) di baru, di antara token yang sama. */
    internal class Beda(val aLo: Int, val aHi: Int, val bLo: Int, val bHi: Int)

    /** Satu deret token yang dibandingkan: badan dokumen, atau kepala/kaki halaman. */
    private class Deret(val isi: IsiDokumen, val diKepala: Boolean) {
        val token = isi.daftar(diKepala)
    }

    fun hitung(lama: IsiDokumen, baru: IsiDokumen): HasilBanding {
        val kamus = HashMap<String, Int>()
        fun kode(daftar: List<Token>) = IntArray(daftar.size) { kamus.getOrPut(daftar[it].kunci) { kamus.size } }
        val dA = Deret(lama, false)
        val dB = Deret(baru, false)
        val cocok = Selisih.cocokkan(kode(lama.token), kode(baru.token))
        val beda = geserKeBatas(dA, dB, rapikan(dA, dB, bedaDari(cocok, 0, lama.token.size, 0, baru.token.size)))
        // Token yang termasuk perubahan teks: formatnya tak dibandingkan lagi.
        val dalamBeda = BooleanArray(lama.token.size)
        for (d in beda) for (i in d.aLo until d.aHi) dalamBeda[i] = true
        val teks = beda.map { perubahanTeks(dA, dB, it) }
        val seluruh = aspekSeluruhDokumen(lama, baru, cocok, dalamBeda)
        val format = perubahanFormat(dA, dB, cocok, dalamBeda, seluruh)
        val pasangan = pasangkanHalaman(lama, baru, cocok)
        val kepala = perubahanKepala(lama, baru, pasangan, ::kode)
        val gambar = perubahanGambar(lama, baru, pasangan)
        val semua = (teks + format + kepala + gambar).sortedBy { it.urutan }
        return HasilBanding(lama, baru, semua, pasangan, seluruh, PetaSelaras.buat(lama, baru, cocok, pasangan), cocok.jumlah)
    }

    /** Beda di antara pasangan [cocok] (indeks relatif ke [aAwal]/[bAwal]), dalam indeks deret. */
    internal fun bedaDari(cocok: Selisih.Cocok, aAwal: Int, nA: Int, bAwal: Int, nB: Int): List<Beda> {
        val hasil = ArrayList<Beda>()
        var i = 0
        var j = 0
        for (p in 0 until cocok.jumlah) {
            val x = cocok.a[p]
            val y = cocok.b[p]
            if (x > i || y > j) hasil += Beda(aAwal + i, aAwal + x, bAwal + j, bAwal + y)
            i = x + 1
            j = y + 1
        }
        if (i < nA || j < nB) hasil += Beda(aAwal + i, aAwal + nA, bAwal + j, bAwal + nB)
        return hasil
    }

    /**
     * Beda yang hanya dipisah sedikit teks sama digabung, seperti cleanupSemantic diff-match-patch
     * (teks sama yang lebih pendek dari beda di kedua sisinya), atau dua penggantian sebaris yang
     * dipisah satu-dua kata pendek: "12 (dua belas)" → "24 (dua puluh empat)" jadi satu perubahan.
     */
    private fun rapikan(lama: Deret, baru: Deret, beda: List<Beda>): List<Beda> {
        var daftar = beda
        repeat(MAKS_PUTARAN_RAPI) {
            val hasil = ArrayList<Beda>(daftar.size)
            var berubah = false
            for (q in daftar) {
                val p = hasil.lastOrNull()
                if (p != null && layakDigabung(lama, baru, p, q)) {
                    hasil[hasil.lastIndex] = Beda(p.aLo, q.aHi, p.bLo, q.bHi)
                    berubah = true
                } else {
                    hasil += q
                }
            }
            daftar = hasil
            if (!berubah) return daftar
        }
        return daftar
    }

    private fun layakDigabung(lama: Deret, baru: Deret, p: Beda, q: Beda): Boolean {
        val jumlahSama = q.aLo - p.aHi
        if (jumlahSama > MAKS_SAMA_DIGABUNG) return false
        val sama = huruf(lama, p.aHi, q.aLo)
        val kiri = max(huruf(lama, p.aLo, p.aHi), huruf(baru, p.bLo, p.bHi))
        val kanan = max(huruf(lama, q.aLo, q.aHi), huruf(baru, q.bLo, q.bHi))
        if (sama <= kiri && sama <= kanan) return true
        // Dua penggantian dalam satu baris yang dipisah teks pendek.
        val gantiDua = p.aHi > p.aLo && p.bHi > p.bLo && q.aHi > q.aLo && q.bHi > q.bLo
        if (!gantiDua || jumlahSama > MAKS_SAMA_SEBARIS || sama > MAKS_HURUF_SEBARIS) return false
        val halaman = lama.token[p.aLo].halaman
        return (p.aHi..q.aLo).all { lama.token[it].pisah != 2 && lama.token[it].halaman == halaman }
    }

    private fun huruf(d: Deret, lo: Int, hi: Int): Int = (lo until hi).sumOf { d.token[it].kunci.length }

    /**
     * Sisipan/hapusan murni di teks berulang sah di beberapa posisi ("…perlu. [Pasal 8 … perlu.]"
     * sama dengan "…perlu[. Pasal 8 … perlu]."): digeser di dalam teks sama sekitarnya ke batas
     * yang paling wajar, yaitu awal baris/kalimat dan akhir kalimat.
     */
    private fun geserKeBatas(lama: Deret, baru: Deret, beda: List<Beda>): List<Beda> {
        val hasil = ArrayList<Beda>(beda.size)
        for ((n, d) in beda.withIndex()) {
            val sisip = d.aLo == d.aHi && d.bHi > d.bLo
            val hapus = d.bLo == d.bHi && d.aHi > d.aLo
            if (!sisip && !hapus) {
                hasil += d
                continue
            }
            val isi = if (sisip) baru.token else lama.token
            val lo = if (sisip) d.bLo else d.aLo
            val hi = if (sisip) d.bHi else d.aHi
            // Teks sama di kiri/kanan sampai beda tetangga (sama panjang di kedua sisi).
            val kiri = hasil.lastOrNull()
            val kanan = beda.getOrNull(n + 1)
            val samaKiri = min(d.aLo - (kiri?.aHi ?: 0), d.bLo - (kiri?.bHi ?: 0))
            val samaKanan = min((kanan?.aLo ?: lama.token.size) - d.aHi, (kanan?.bLo ?: baru.token.size) - d.bHi)
            var geserKiri = 0
            while (geserKiri < min(samaKiri, MAKS_GESER) && isi[lo - geserKiri - 1].kunci == isi[hi - geserKiri - 1].kunci) geserKiri++
            var geserKanan = 0
            while (geserKanan < min(samaKanan, MAKS_GESER) && isi[lo + geserKanan].kunci == isi[hi + geserKanan].kunci) geserKanan++
            var terbaik = 0
            var skorTerbaik = skorBatas(isi, lo, hi)
            for (s in -geserKiri..geserKanan) {
                val skor = skorBatas(isi, lo + s, hi + s)
                if (skor > skorTerbaik || (skor == skorTerbaik && kotlin.math.abs(s) < kotlin.math.abs(terbaik))) {
                    terbaik = s
                    skorTerbaik = skor
                }
            }
            hasil += Beda(d.aLo + terbaik, d.aHi + terbaik, d.bLo + terbaik, d.bHi + terbaik)
        }
        return hasil
    }

    /** Nilai batas rentang [lo, hi): mulai di awal baris/kalimat, berakhir di akhir kalimat/baris. */
    private fun skorBatas(isi: List<Token>, lo: Int, hi: Int): Int {
        var skor = 0
        if (isi[lo].pisah == 2) skor += 4 else if (isi[lo].pisah == 1) skor += 1
        if (lo > 0 && isi[lo - 1].kunci in AKHIR_KALIMAT) skor += 3
        if (isi[hi - 1].kunci in AKHIR_KALIMAT) skor += 2
        if (hi < isi.size && isi[hi].pisah == 2) skor += 2
        return skor
    }

    private fun perubahanTeks(lama: Deret, baru: Deret, d: Beda, diKepala: Boolean = false): Perubahan {
        val jenis = when {
            d.aLo == d.aHi -> Jenis.TAMBAH
            d.bLo == d.bHi -> Jenis.HAPUS
            else -> Jenis.UBAH
        }
        return Perubahan(
            jenis = jenis,
            lama = if (d.aHi > d.aLo) tempatToken(lama, d.aLo, d.aHi) else sisip(lama, d.aLo),
            baru = if (d.bHi > d.bLo) tempatToken(baru, d.bLo, d.bHi) else sisip(baru, d.bLo),
            urutan = urutanTeks(baru, d.bLo, d.bHi),
            a = d.aLo until d.aHi,
            b = d.bLo until d.bHi,
            diKepala = diKepala,
            tepi = diKepala || nomorDiTepi(lama, d.aLo, d.aHi, baru, d.bLo, d.bHi),
            halamanUtuhLama = if (diKepala) emptyList() else halamanUtuh(lama.isi, d.aLo, d.aHi),
            halamanUtuhBaru = if (diKepala) emptyList() else halamanUtuh(baru.isi, d.bLo, d.bHi),
        )
    }

    /** Urutan baca di badan dokumen baru; kepala/kaki halaman ditaruh di awal/akhir halamannya. */
    private fun urutanTeks(baru: Deret, bLo: Int, bHi: Int): Double {
        if (!baru.diKepala) return if (bHi > bLo) bLo.toDouble() else bLo - 0.25
        val t = baru.token.getOrNull(bLo) ?: baru.token.getOrNull(bLo - 1) ?: return baru.isi.token.size.toDouble()
        val awal = baru.isi.awalHalaman
        return if (t.kotak.first().y0 < 0.5f) awal[t.halaman] - 0.6 else awal[t.halaman + 1] - 0.4
    }

    /** Sorotan token [lo, hi): kotak sebaris digabung per halaman. */
    private fun tempatToken(d: Deret, lo: Int, hi: Int): Tempat {
        val per = LinkedHashMap<Int, MutableList<Kotak>>()
        for (i in lo until hi) {
            val t = d.token[i]
            per.getOrPut(t.halaman) { ArrayList() } += t.kotak
        }
        val sorot = per.mapValues { (h, k) -> gabungKotak(k, d.isi.ukuran.getOrElse(h) { UKURAN_BAWAAN }) }
        val halaman = d.token[lo].halaman
        return Tempat(halaman, sorot, satukan(sorot.getValue(halaman).take(3)))
    }

    /** Titik sisip sebelum token [indeks]: di ujung token sebelumnya, atau di awal token itu. */
    private fun sisip(d: Deret, indeks: Int): Tempat {
        fun lebar(h: Int) = LEBAR_SISIP_PT / d.isi.ukuran.getOrElse(h) { UKURAN_BAWAAN }.first
        val (halaman, kotak) = when {
            indeks > 0 -> {
                val t = d.token[indeks - 1]
                val k = t.kotak.last()
                t.halaman to Kotak(k.x1, k.y0, k.x1 + lebar(t.halaman), k.y1)
            }
            indeks < d.token.size -> {
                val t = d.token[indeks]
                val k = t.kotak.first()
                t.halaman to Kotak(k.x0 - lebar(t.halaman), k.y0, k.x0, k.y1)
            }
            else -> 0 to Kotak(0.08f, 0.08f, 0.08f + lebar(0), 0.1f)
        }
        return Tempat(halaman, mapOf(halaman to listOf(kotak)), kotak, sisip = true)
    }

    /** Kotak token sebaris yang berdekatan digabung jadi satu sorotan. */
    internal fun gabungKotak(kotak: List<Kotak>, ukuran: Pair<Float, Float>): List<Kotak> {
        val hasil = ArrayList<Kotak>()
        for (k in kotak) {
            val i = hasil.lastIndex
            if (i >= 0 && sebaris(hasil[i], k, ukuran)) hasil[i] = satukan(listOf(hasil[i], k)) else hasil += k
        }
        return hasil
    }

    private fun sebaris(p: Kotak, q: Kotak, ukuran: Pair<Float, Float>): Boolean {
        val tumpang = min(p.y1, q.y1) - max(p.y0, q.y0)
        val tinggi = min(p.y1 - p.y0, q.y1 - q.y0)
        if (tinggi <= 0f || tumpang < 0.5f * tinggi) return false
        val celahPt = (q.x0 - p.x1) * ukuran.first
        val tinggiPt = tinggi * ukuran.second
        return celahPt >= -0.5f * tinggiPt && celahPt <= 1.2f * tinggiPt
    }

    internal fun satukan(kotak: List<Kotak>): Kotak =
        Kotak(kotak.minOf { it.x0 }, kotak.minOf { it.y0 }, kotak.maxOf { it.x1 }, kotak.maxOf { it.y1 })

    /** Halaman yang seluruh token badannya ada di [lo, hi). */
    private fun halamanUtuh(isi: IsiDokumen, lo: Int, hi: Int): List<Int> {
        if (hi <= lo) return emptyList()
        val awal = isi.awalHalaman
        return (isi.token[lo].halaman..isi.token[hi - 1].halaman).filter { h -> awal[h] < awal[h + 1] && awal[h] >= lo && awal[h + 1] <= hi }
    }

    /** Nomor halaman di pita atas/bawah yang tak terdeteksi berulang (mis. dokumen satu halaman). */
    private fun nomorDiTepi(lama: Deret, aLo: Int, aHi: Int, baru: Deret, bLo: Int, bHi: Int): Boolean {
        if (aHi - aLo > MAKS_TOKEN_TEPI || bHi - bLo > MAKS_TOKEN_TEPI || (aHi == aLo && bHi == bLo)) return false
        fun tepi(d: Deret, lo: Int, hi: Int) = (lo until hi).all { i ->
            val t = d.token[i]
            NOMOR.matches(t.kunci) && t.kotak.all { it.y1 < BATAS_TEPI || it.y0 > 1f - BATAS_TEPI }
        }
        return tepi(lama, aLo, aHi) && tepi(baru, bLo, bHi)
    }

    /** Kepala/kaki halaman dibandingkan per pasangan halaman (halaman yang ditambah/dihapus sudah terhitung utuh). */
    private fun perubahanKepala(
        lama: IsiDokumen,
        baru: IsiDokumen,
        pasangan: List<Pair<Int?, Int?>>,
        kode: (List<Token>) -> IntArray,
    ): List<Perubahan> {
        val dA = Deret(lama, true)
        val dB = Deret(baru, true)
        val hasil = ArrayList<Perubahan>()
        for ((pa, pb) in pasangan) {
            if (pa == null || pb == null) continue
            val aLo = lama.awalKepala[pa]
            val aHi = lama.awalKepala[pa + 1]
            val bLo = baru.awalKepala[pb]
            val bHi = baru.awalKepala[pb + 1]
            if (aLo == aHi && bLo == bHi) continue
            val cocok = Selisih.cocokkan(kode(lama.kepala.subList(aLo, aHi)), kode(baru.kepala.subList(bLo, bHi)))
            for (d in rapikan(dA, dB, bedaDari(cocok, aLo, aHi - aLo, bLo, bHi - bLo))) hasil += perubahanTeks(dA, dB, d, diKepala = true)
        }
        return hasil
    }

    internal fun bedaGaya(p: Gaya, q: Gaya): Set<Aspek> {
        val hasil = HashSet<Aspek>()
        if (!p.font.equals(q.font, ignoreCase = true)) hasil += Aspek.FONT
        if (abs(p.ukuran - q.ukuran) > max(0.5f, 0.06f * max(p.ukuran, q.ukuran))) hasil += Aspek.UKURAN
        if (p.tebal != q.tebal) hasil += Aspek.TEBAL
        if (p.miring != q.miring) hasil += Aspek.MIRING
        if (jarakWarna(p.warna, q.warna) > BATAS_WARNA) hasil += Aspek.WARNA
        return hasil
    }

    internal fun jarakWarna(p: Int, q: Int): Float {
        val dr = ((p shr 16) and 0xFF) - ((q shr 16) and 0xFF)
        val dg = ((p shr 8) and 0xFF) - ((q shr 8) and 0xFF)
        val db = (p and 0xFF) - (q and 0xFF)
        return sqrt((dr * dr + dg * dg + db * db).toFloat())
    }

    /** Aspek yang berbeda di lebih dari separuh teks yang sama (font diganti, skala cetak): bukan perubahan per tempat. */
    private fun aspekSeluruhDokumen(lama: IsiDokumen, baru: IsiDokumen, cocok: Selisih.Cocok, dalamBeda: BooleanArray): Set<Aspek> {
        val hitung = IntArray(Aspek.entries.size)
        var dibanding = 0
        for (p in 0 until cocok.jumlah) {
            val ta = lama.token[cocok.a[p]]
            val tb = baru.token[cocok.b[p]]
            if (dalamBeda[cocok.a[p]] || !ta.bisaFormat || !tb.bisaFormat) continue
            dibanding++
            for (s in bedaGaya(ta.gaya, tb.gaya)) hitung[s.ordinal]++
        }
        if (dibanding < MIN_TOKEN_SELURUH) return emptySet()
        return Aspek.entries.filter { hitung[it.ordinal] * 2 > dibanding }.toSet()
    }

    /** Teks sama yang gayanya berubah (mis. jadi tebal); token berurutan dengan beda yang sama digabung. */
    private fun perubahanFormat(
        lama: Deret,
        baru: Deret,
        cocok: Selisih.Cocok,
        dalamBeda: BooleanArray,
        seluruh: Set<Aspek>,
    ): List<Perubahan> {
        val hasil = ArrayList<Perubahan>()
        var mulai = -1
        var aspekKini: Set<Aspek> = emptySet()
        fun tutup(akhir: Int) {
            if (mulai < 0) return
            val aLo = cocok.a[mulai]
            val aHi = cocok.a[akhir - 1] + 1
            val bLo = cocok.b[mulai]
            val bHi = cocok.b[akhir - 1] + 1
            hasil += Perubahan(
                jenis = Jenis.FORMAT,
                lama = tempatToken(lama, aLo, aHi),
                baru = tempatToken(baru, bLo, bHi),
                urutan = bLo + 0.1,
                a = aLo until aHi,
                b = bLo until bHi,
                aspek = aspekKini,
                gayaLama = lama.token[aLo].gaya,
                gayaBaru = baru.token[bLo].gaya,
            )
            mulai = -1
        }
        for (p in 0 until cocok.jumlah) {
            val x = cocok.a[p]
            val y = cocok.b[p]
            val ta = lama.token[x]
            val tb = baru.token[y]
            val aspek = if (dalamBeda[x] || !ta.bisaFormat || !tb.bisaFormat) emptySet() else bedaGaya(ta.gaya, tb.gaya) - seluruh
            val sambung = mulai >= 0 && aspek == aspekKini && x == cocok.a[p - 1] + 1 && y == cocok.b[p - 1] + 1 &&
                ta.halaman == lama.token[cocok.a[p - 1]].halaman && tb.halaman == baru.token[cocok.b[p - 1]].halaman
            if (sambung) continue
            tutup(p)
            if (aspek.isNotEmpty()) {
                mulai = p
                aspekKini = aspek
            }
        }
        tutup(cocok.jumlah)
        return hasil
    }

    /**
     * Halaman lama/baru yang sejajar: tiap halaman baru dipasangkan dengan halaman lama tempat
     * teksnya paling banyak berasal, diambil urutan naik terberat; halaman di celah dipasangkan
     * berurutan (pindaian tanpa teks), sisanya halaman yang dihapus/ditambahkan.
     */
    internal fun pasangkanHalaman(lama: IsiDokumen, baru: IsiDokumen, cocok: Selisih.Cocok): List<Pair<Int?, Int?>> {
        val mA = lama.jumlahHalaman
        val mB = baru.jumlahHalaman
        val bobot = HashMap<Long, Int>()
        for (p in 0 until cocok.jumlah) {
            val kunci = (lama.token[cocok.a[p]].halaman.toLong() shl 32) or baru.token[cocok.b[p]].halaman.toLong()
            bobot[kunci] = (bobot[kunci] ?: 0) + 1
        }
        val pilihan = IntArray(mB) { -1 }
        val berat = IntArray(mB)
        for ((k, w) in bobot) {
            val pa = (k ushr 32).toInt()
            val pb = k.toInt()
            val isiA = lama.awalHalaman[pa + 1] - lama.awalHalaman[pa]
            val isiB = baru.awalHalaman[pb + 1] - baru.awalHalaman[pb]
            if (w < MIN_TOKEN_HALAMAN || w < 0.15f * min(isiA, isiB)) continue
            if (w > berat[pb] || (w == berat[pb] && pa < pilihan[pb])) {
                pilihan[pb] = pa
                berat[pb] = w
            }
        }
        // Urutan naik terberat (pilihan lama naik seiring halaman baru).
        val calon = (0 until mB).filter { pilihan[it] >= 0 }
        val terbaik = IntArray(calon.size)
        val sebelum = IntArray(calon.size) { -1 }
        for (i in calon.indices) {
            terbaik[i] = berat[calon[i]]
            for (j in max(0, i - MAKS_JANGKAUAN_HALAMAN) until i) {
                if (pilihan[calon[j]] < pilihan[calon[i]] && terbaik[j] + berat[calon[i]] > terbaik[i]) {
                    terbaik[i] = terbaik[j] + berat[calon[i]]
                    sebelum[i] = j
                }
            }
        }
        val sejajar = ArrayList<Pair<Int, Int>>()
        var i = terbaik.indices.maxByOrNull { terbaik[it] } ?: -1
        while (i >= 0) {
            sejajar += pilihan[calon[i]] to calon[i]
            i = sebelum[i]
        }
        sejajar.reverse()

        val hasil = ArrayList<Pair<Int?, Int?>>()
        fun celah(a: IntRange, b: IntRange) {
            val n = min(a.count(), b.count())
            for (k in 0 until n) hasil += (a.first + k) to (b.first + k)
            for (x in a.drop(n)) hasil += x to null
            for (y in b.drop(n)) hasil += null to y
        }
        var pa = 0
        var pb = 0
        for ((xa, xb) in sejajar) {
            celah(pa until xa, pb until xb)
            hasil += xa to xb
            pa = xa + 1
            pb = xb + 1
        }
        celah(pa until mA, pb until mB)
        return hasil
    }

    /** Gambar per pasangan halaman: sidik mirip = sama; sisanya diganti (bertumpuk), ditambah, atau dihapus. */
    private fun perubahanGambar(lama: IsiDokumen, baru: IsiDokumen, pasangan: List<Pair<Int?, Int?>>): List<Perubahan> {
        val hasil = ArrayList<Perubahan>()
        val perA = lama.gambar.groupBy { it.halaman }
        val perB = baru.gambar.groupBy { it.halaman }
        for ((indeks, p) in pasangan.withIndex()) {
            val (pa, pb) = p
            val ga = pa?.let { perA[it] }.orEmpty()
            val gb = pb?.let { perB[it] }.orEmpty()
            if (ga.isEmpty() && gb.isEmpty()) continue
            val pakaiA = BooleanArray(ga.size)
            val pakaiB = BooleanArray(gb.size)
            val calon = ArrayList<Triple<Int, Int, Float>>()
            for (i in ga.indices) {
                for (j in gb.indices) {
                    val jarak = java.lang.Long.bitCount(ga[i].sidik xor gb[j].sidik)
                    if (jarak <= BATAS_SIDIK && jarakWarna(ga[i].rata, gb[j].rata) <= BATAS_WARNA_GAMBAR) {
                        calon += Triple(i, j, jarak * 4f + jarakPusat(ga[i].kotak, gb[j].kotak) * 100f)
                    }
                }
            }
            for ((i, j, _) in calon.sortedBy { it.third }) {
                if (pakaiA[i] || pakaiB[j]) continue
                pakaiA[i] = true
                pakaiB[j] = true
            }
            val urutanHalaman = urutanDiBaru(baru, pasangan, indeks)
            for (j in gb.indices) {
                if (pakaiB[j]) continue
                val g = gb[j]
                val i = ga.indices.filter { !pakaiA[it] }.maxByOrNull { iou(ga[it].kotak, g.kotak) }?.takeIf { iou(ga[it].kotak, g.kotak) >= BATAS_TUMPANG }
                if (i != null) pakaiA[i] = true
                hasil += Perubahan(
                    jenis = Jenis.GAMBAR,
                    lama = if (i != null) tempatGambar(ga[i]) else pa?.let { Tempat(it, emptyMap(), g.kotak, sisip = true) },
                    baru = tempatGambar(g),
                    urutan = urutanHalaman(g.kotak),
                    gambar = if (i != null) JenisGambar.GANTI else JenisGambar.TAMBAH,
                )
            }
            for (i in ga.indices) {
                if (pakaiA[i]) continue
                val g = ga[i]
                hasil += Perubahan(
                    jenis = Jenis.GAMBAR,
                    lama = tempatGambar(g),
                    baru = pb?.let { Tempat(it, emptyMap(), g.kotak, sisip = true) },
                    urutan = urutanHalaman(g.kotak),
                    gambar = JenisGambar.HAPUS,
                )
            }
        }
        return hasil
    }

    private fun tempatGambar(g: Gambar) = Tempat(g.halaman, mapOf(g.halaman to listOf(g.kotak)), g.kotak)

    /** Urutan baca di dokumen baru untuk kotak di pasangan halaman ke-[indeks]: sebelum token pertama di bawahnya. */
    private fun urutanDiBaru(baru: IsiDokumen, pasangan: List<Pair<Int?, Int?>>, indeks: Int): (Kotak) -> Double {
        val pb = pasangan[indeks].second
        if (pb == null) {
            val berikut = pasangan.drop(indeks + 1).firstNotNullOfOrNull { it.second }
            val posisi = (berikut?.let { baru.awalHalaman[it] } ?: baru.token.size) - 0.5
            return { posisi }
        }
        val lo = baru.awalHalaman[pb]
        val hi = baru.awalHalaman[pb + 1]
        return { k ->
            val i = (lo until hi).firstOrNull { baru.token[it].kotak.first().y0 >= k.y0 } ?: hi
            i - 0.5
        }
    }

    private fun jarakPusat(p: Kotak, q: Kotak): Float {
        val dx = (p.x0 + p.x1 - q.x0 - q.x1) / 2
        val dy = (p.y0 + p.y1 - q.y0 - q.y1) / 2
        return sqrt(dx * dx + dy * dy)
    }

    private fun iou(p: Kotak, q: Kotak): Float {
        val l = max(0f, min(p.x1, q.x1) - max(p.x0, q.x0))
        val t = max(0f, min(p.y1, q.y1) - max(p.y0, q.y0))
        val irisan = l * t
        val gabung = (p.x1 - p.x0) * (p.y1 - p.y0) + (q.x1 - q.x0) * (q.y1 - q.y0) - irisan
        return if (gabung <= 0f) 0f else irisan / gabung
    }

    private const val MAKS_PUTARAN_RAPI = 4
    private const val MAKS_SAMA_DIGABUNG = 3
    private const val MAKS_GESER = 300
    private val AKHIR_KALIMAT = setOf(".", "!", "?", ":", ";", "。")
    private const val MAKS_SAMA_SEBARIS = 2
    private const val MAKS_HURUF_SEBARIS = 8
    private val UKURAN_BAWAAN = 612f to 792f
    private const val LEBAR_SISIP_PT = 2.5f
    private const val MAKS_TOKEN_TEPI = 3
    private const val BATAS_TEPI = 0.1f
    private val NOMOR = Regex("^(\\d{1,4}|[ivxlcdmIVXLCDM]{1,6})$")
    private const val BATAS_WARNA = 64f
    private const val MIN_TOKEN_SELURUH = 30
    private const val MIN_TOKEN_HALAMAN = 3
    private const val MAKS_JANGKAUAN_HALAMAN = 400
    private const val BATAS_SIDIK = 10
    private const val BATAS_WARNA_GAMBAR = 48f
    private const val BATAS_TUMPANG = 0.25f
}

/**
 * Peta posisi lama ↔ baru untuk gulir bersama: tiap halaman menyimpan jangkar (token sama) urut
 * tinggi; posisi dipetakan lewat jangkar terdekat. Halaman tanpa jangkar memakai pasangan halamannya.
 */
class PetaSelaras private constructor(
    private val lamaKeBaru: Array<Jangkar>,
    private val baruKeLama: Array<Jangkar>,
    private val pasanganLama: IntArray,
    private val pasanganBaru: IntArray,
) {
    private class Jangkar(val cy: FloatArray, val halaman: IntArray, val cySeberang: FloatArray)

    /** (halaman, fy) di lama → (halaman, fy) di baru. */
    fun keBaru(halaman: Int, fy: Float): Pair<Int, Float> = petakan(lamaKeBaru, pasanganLama, halaman, fy)

    fun keLama(halaman: Int, fy: Float): Pair<Int, Float> = petakan(baruKeLama, pasanganBaru, halaman, fy)

    private fun petakan(jangkar: Array<Jangkar>, pasangan: IntArray, halaman: Int, fy: Float): Pair<Int, Float> {
        val j = jangkar.getOrNull(halaman)
        if (j == null || j.cy.isEmpty()) {
            if (pasangan.isEmpty()) return 0 to fy
            val h = halaman.coerceIn(0, pasangan.lastIndex)
            // Halaman tanpa pasangan: pakai pasangan terdekat.
            for (d in 0..pasangan.size) {
                pasangan.getOrNull(h - d)?.takeIf { it >= 0 }?.let { return it to if (d == 0) fy else 1f }
                pasangan.getOrNull(h + d)?.takeIf { it >= 0 }?.let { return it to if (d == 0) fy else 0f }
            }
            return 0 to fy
        }
        var lo = 0
        var hi = j.cy.size - 1
        while (lo < hi) {
            val m = (lo + hi) ushr 1
            if (j.cy[m] < fy) lo = m + 1 else hi = m
        }
        val i = if (lo > 0 && abs(j.cy[lo - 1] - fy) < abs(j.cy[lo] - fy)) lo - 1 else lo
        return j.halaman[i] to (j.cySeberang[i] + fy - j.cy[i]).coerceIn(0f, 1f)
    }

    companion object {
        private const val MAKS_JANGKAR = 400

        internal fun buat(lama: IsiDokumen, baru: IsiDokumen, cocok: Selisih.Cocok, pasangan: List<Pair<Int?, Int?>>): PetaSelaras {
            val pasanganLama = IntArray(lama.jumlahHalaman) { -1 }
            val pasanganBaru = IntArray(baru.jumlahHalaman) { -1 }
            for ((a, b) in pasangan) {
                if (a != null && b != null) {
                    pasanganLama[a] = b
                    pasanganBaru[b] = a
                }
            }
            return PetaSelaras(
                jangkar(lama, baru, cocok.a, cocok.b),
                jangkar(baru, lama, cocok.b, cocok.a),
                pasanganLama,
                pasanganBaru,
            )
        }

        private fun jangkar(sini: IsiDokumen, sana: IsiDokumen, iSini: IntArray, iSana: IntArray): Array<Jangkar> {
            val per = Array(sini.jumlahHalaman) { ArrayList<Int>() }
            for (p in iSini.indices) per[sini.token[iSini[p]].halaman] += p
            return Array(sini.jumlahHalaman) { h ->
                val semua = per[h]
                val langkah = max(1, semua.size / MAKS_JANGKAR)
                val dipakai = semua.filterIndexed { k, _ -> k % langkah == 0 }.sortedBy { tengah(sini, iSini[it]) }
                Jangkar(
                    FloatArray(dipakai.size) { tengah(sini, iSini[dipakai[it]]) },
                    IntArray(dipakai.size) { sana.token[iSana[dipakai[it]]].halaman },
                    FloatArray(dipakai.size) { tengah(sana, iSana[dipakai[it]]) },
                )
            }
        }

        private fun tengah(isi: IsiDokumen, i: Int): Float = isi.token[i].kotak.first().let { (it.y0 + it.y1) / 2 }
    }
}
