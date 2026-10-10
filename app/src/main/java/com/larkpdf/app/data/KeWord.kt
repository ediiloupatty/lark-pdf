package com.larkpdf.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import com.google.mlkit.vision.text.Text
import com.larkpdf.app.data.word.KunciGambar
import com.larkpdf.app.data.word.PenulisDocx
import com.larkpdf.app.data.word.Tata
import com.larkpdf.app.data.word.VEKTOR
import com.larkpdf.engine.Dokumen
import com.larkpdf.engine.GambarPdf
import com.larkpdf.engine.PotongTeks
import com.larkpdf.engine.StrukturHalaman
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/** Hasil PDF → Word: [dikenali] = halaman pindaian yang teksnya dibaca OCR. */
data class HasilWord(val uri: Uri, val nama: String, val dikenali: Int)

/** Tahap PDF → Word untuk tampilan kemajuan. */
sealed interface TahapWord {
    data class Halaman(val ke: Int, val jumlah: Int) : TahapWord
    data class Pindaian(val ke: Int) : TahapWord
    data class Gambar(val ke: Int, val jumlah: Int) : TahapWord
}

/**
 * PDF → Word di perangkat: isi tiap halaman dibaca mesin (teks bergaya, gambar, garis), halaman
 * hasil pindaian dibaca OCR, lalu disusun jadi paragraf/tabel/gambar ([Tata]) dan ditulis sebagai
 * DOCX di Download/Lark PDF. Dokumen tak pernah keluar dari perangkat.
 */
class KeWord(private val context: Context, private val penyusun: Penyusun, private val pengenal: Pengenal) {

    suspend fun ubah(uri: String, nama: String, tahap: (TahapWord) -> Unit): HasilWord {
        val d = penyusun.buka(uri)
        var ocr: Pengenal.Sesi? = null
        try {
            val ukuran = d.ukuranSemua()
            val halaman = ArrayList<StrukturHalaman>(ukuran.size)
            var ocrSiap: Boolean? = null
            var dikenali = 0
            for ((h, u) in ukuran.withIndex()) {
                tahap(TahapWord.Halaman(h + 1, ukuran.size))
                var s = d.struktur(h, u) ?: StrukturHalaman(u.first, u.second, emptyList(), emptyList(), emptyList(), emptyList())
                if (pindaian(s)) {
                    if (ocrSiap == null) {
                        val baru = pengenal.Sesi()
                        ocr = baru
                        ocrSiap = try {
                            baru.siapkan(BATAS_UNDUH_OCR)
                            true
                        } catch (e: CancellationException) {
                            if (e !is TimeoutCancellationException) throw e
                            false
                        } catch (_: Exception) {
                            false
                        }
                    }
                    val sesi = ocr
                    if (ocrSiap == true && sesi != null) {
                        tahap(TahapWord.Pindaian(h + 1))
                        s = bacaPindaian(d, h, s, sesi)
                        dikenali++
                    }
                }
                halaman += s
            }
            val bagian = Tata.susun(halaman)
            val gambar = bagian.flatMap { it.gambar.entries }
            val namaBerkas = Keluaran.bersihkan(nama) + ".docx"
            val hasil = Keluaran.tulis(context, nama, "docx", PenulisDocx.MIME) { pfd ->
                PenulisDocx(FileOutputStream(pfd.fileDescriptor)).use { w ->
                    gambar.forEachIndexed { i, (k, g) ->
                        tahap(TahapWord.Gambar(i + 1, gambar.size))
                        val bmp = if (k.indeks >= VEKTOR) wilayah(d, k, g) else d.gambar(k.halaman, g)
                        if (bmp != null) {
                            val (data, png) = withContext(Dispatchers.Default) { kodekan(bmp, g, vektor = k.indeks >= VEKTOR) }
                            withContext(Dispatchers.IO) { w.gambar(k, data, png) }
                        }
                    }
                    withContext(Dispatchers.IO) { w.selesai(bagian, nama) }
                }
            }
            return HasilWord(hasil, namaBerkas, dikenali)
        } finally {
            withContext(NonCancellable) {
                d.tutup()
                ocr?.close()
            }
        }
    }

    /** Halaman tanpa teks yang tertutup gambar besar = hasil pindaian (belum ber-OCR). */
    private fun pindaian(s: StrukturHalaman): Boolean {
        val huruf = s.teks.sumOf { t -> t.teks.count { it.isLetterOrDigit() } }
        return huruf < HURUF_BERTEKS && s.gambar.any { (it.x1 - it.x0) * (it.y1 - it.y0) >= 0.4f * s.lebar * s.tinggi }
    }

    /** Teks halaman pindaian dari OCR; gambar pindaiannya tak ikut (diganti teks). */
    private suspend fun bacaPindaian(d: Dokumen, h: Int, s: StrukturHalaman, sesi: Pengenal.Sesi): StrukturHalaman {
        val lebarPx = (s.lebar / 72f * DPI_OCR).roundToInt().coerceIn(800, SISI_OCR)
        val gambar = d.render(h, lebarPx, s.lebar to s.tinggi)
        val teks = try {
            sesi.baca(gambar)
        } finally {
            gambar.recycle()
        }
        val skala = s.lebar / lebarPx
        return s.copy(
            teks = potongOcr(teks, skala),
            gambar = s.gambar.filter { (it.x1 - it.x0) * (it.y1 - it.y0) < 0.4f * s.lebar * s.tinggi },
        )
    }

    /** Baris OCR → potongan teks (poin). Celah lebar di dalam baris (kolom, tab) memisah potongan. */
    private fun potongOcr(teks: Text, skala: Float): List<PotongTeks> {
        val hasil = ArrayList<PotongTeks>()
        for (baris in teks.textBlocks.flatMap { it.lines }) {
            val el = baris.elements.filter { e -> e.boundingBox.let { it != null && it.width() > 0 && it.height() > 0 } && e.text.isNotBlank() }
            if (el.isEmpty()) continue
            val tinggi = el.map { it.boundingBox!!.height() }.sorted()[el.size / 2].toFloat()
            var awal = 0
            for (i in 1..el.size) {
                val putus = i == el.size || el[i].boundingBox!!.left - el[i - 1].boundingBox!!.right > 1.5f * tinggi
                if (!putus) continue
                val bagian = el.subList(awal, i)
                awal = i
                val x0 = bagian.minOf { it.boundingBox!!.left } * skala
                val x1 = bagian.maxOf { it.boundingBox!!.right } * skala
                val y0 = bagian.minOf { it.boundingBox!!.top } * skala
                val y1 = bagian.maxOf { it.boundingBox!!.bottom } * skala
                val isi = StringBuilder()
                bagian.forEachIndexed { j, e ->
                    if (j > 0 && e.boundingBox!!.left - bagian[j - 1].boundingBox!!.right > CELAH_SPASI * tinggi) isi.append(' ')
                    isi.append(e.text.trim())
                }
                val ukuran = max(4f, (y1 - y0) / 1.1f)
                hasil += PotongTeks(x0, y0, x1, y1, y1 - 0.2f * (y1 - y0), ukuran, null, 0, false, false, false, false, isi.toString())
            }
        }
        return hasil
    }

    /** Wilayah vektor (rumus, grafik) dirender dari halaman pada resolusi [GambarPdf.lebarPx]. */
    private suspend fun wilayah(d: Dokumen, k: KunciGambar, g: GambarPdf): Bitmap? {
        val (lebar, tinggi) = d.ukuranHalaman(k.halaman)
        val skala = g.lebarPx / (g.x1 - g.x0)
        return runCatching {
            d.renderUbin(
                k.halaman, (lebar * skala).roundToInt(), (tinggi * skala).roundToInt(),
                (g.x0 * skala).roundToInt(), (g.y0 * skala).roundToInt(), g.lebarPx, g.tinggiPx,
            )
        }.getOrNull()
    }

    /** Gambar → PNG (transparan, kecil, atau vektor) atau JPEG; diputar/dibalik seperti tampil di PDF. */
    private fun kodekan(asli: Bitmap, g: GambarPdf, vektor: Boolean): Pair<ByteArray, Boolean> {
        val bmp = if (g.putar != 0 || g.cermin) {
            val m = Matrix().apply {
                if (g.cermin) postScale(1f, -1f)
                postRotate(g.putar.toFloat())
            }
            Bitmap.createBitmap(asli, 0, 0, asli.width, asli.height, m, true).also { asli.recycle() }
        } else {
            asli
        }
        try {
            val png = vektor || bmp.width.toLong() * bmp.height <= PIKSEL_PNG || transparan(bmp)
            val keluar = ByteArrayOutputStream()
            bmp.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, MUTU_JPEG, keluar)
            return keluar.toByteArray() to png
        } finally {
            bmp.recycle()
        }
    }

    private fun transparan(b: Bitmap): Boolean {
        val baris = IntArray(b.width)
        for (y in 0 until b.height) {
            b.getPixels(baris, 0, b.width, 0, y, b.width, 1)
            if (baris.any { (it ushr 24) < 250 }) return true
        }
        return false
    }

    private companion object {
        const val HURUF_BERTEKS = 20
        const val DPI_OCR = 300f
        const val SISI_OCR = 2200
        const val CELAH_SPASI = 0.18f
        const val BATAS_UNDUH_OCR = 20_000L
        const val PIKSEL_PNG = 160_000L
        const val MUTU_JPEG = 88
    }
}
