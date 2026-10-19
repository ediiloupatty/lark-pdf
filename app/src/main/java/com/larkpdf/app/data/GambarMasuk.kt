package com.larkpdf.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.ExifInterface
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.larkpdf.engine.bacaBerkas
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/** Kepala JPEG: penanda SOF (0xC0 baseline, 0xC2 progresif, …), jumlah komponen warna, ukuran piksel. */
internal data class InfoJpeg(val sof: Int, val komponen: Int, val lebar: Int, val tinggi: Int)

/**
 * Gambar dari Photo Picker yang siap ditaruh di PDF (ganti/tambah gambar). Foto JPEG disalin apa
 * adanya bila bisa (tanpa kompres ulang, mutu tak turun); selain itu dibuat JPEG baru, atau piksel
 * BGRA bila gambarnya transparan (logo PNG tetap tanpa latar). [lebar] x [tinggi] = ukuran tampilnya,
 * orientasi EXIF sudah diterapkan. [close] membuang berkas sementaranya.
 */
class GambarMasuk private constructor(val lebar: Int, val tinggi: Int, private val jpeg: File?, val bgra: ByteArray?) : Closeable {

    /** Deskriptor baca JPEG-nya (null = gambar piksel); ditutup pemanggil. */
    fun bukaJpeg(): ParcelFileDescriptor? = jpeg?.let { ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY) }

    override fun close() {
        jpeg?.delete()
    }

    companion object {
        /** JPEG yang disalin apa adanya paling besar segini (sisi px / bita); lebih dari itu diperkecil. */
        private const val SISI_ASLI_MAKS = 6000
        private const val BITA_ASLI_MAKS = 30L * 1024 * 1024

        /** Sisi terpanjang gambar yang dikompres ulang (sama dengan Gambar ke PDF) dan gambar transparan. */
        private const val SISI_JPEG = 3000
        private const val SISI_PIKSEL = 1600
        private const val MUTU_JPEG = 90

        suspend fun siapkan(context: Context, uri: Uri): GambarMasuk = withContext(Dispatchers.IO) {
            val folder = File(context.cacheDir, "gambar").apply { mkdirs() }
            val resolver = context.contentResolver
            val jenis = resolver.getType(uri)
            if (jenis == "image/jpeg" || jenis == "image/jpg") salinApaAdanya(context, uri, folder)?.let { return@withContext it }

            val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val sisi = max(info.size.width, info.size.height)
                if (sisi > SISI_JPEG) {
                    val f = SISI_JPEG.toFloat() / sisi
                    decoder.setTargetSize((info.size.width * f).roundToInt().coerceAtLeast(1), (info.size.height * f).roundToInt().coerceAtLeast(1))
                }
            }
            try {
                if (transparan(bitmap)) {
                    // Piksel tak terkali alfa (getPixels), urutan bita B, G, R, A seperti FPDFBitmap_BGRA.
                    val sisi = max(bitmap.width, bitmap.height)
                    val kecil = if (sisi <= SISI_PIKSEL) {
                        bitmap
                    } else {
                        val f = SISI_PIKSEL.toFloat() / sisi
                        Bitmap.createScaledBitmap(bitmap, (bitmap.width * f).roundToInt().coerceAtLeast(1), (bitmap.height * f).roundToInt().coerceAtLeast(1), true)
                    }
                    try {
                        val w = kecil.width
                        val h = kecil.height
                        val baris = IntArray(w)
                        val bgra = ByteArray(w * h * 4)
                        for (y in 0 until h) {
                            kecil.getPixels(baris, 0, w, 0, y, w, 1)
                            var k = y * w * 4
                            for (p in baris) {
                                bgra[k++] = p.toByte()
                                bgra[k++] = (p ushr 8).toByte()
                                bgra[k++] = (p ushr 16).toByte()
                                bgra[k++] = (p ushr 24).toByte()
                            }
                        }
                        GambarMasuk(w, h, null, bgra)
                    } finally {
                        if (kecil !== bitmap) kecil.recycle()
                    }
                } else {
                    val berkas = File(folder, UUID.randomUUID().toString() + ".jpg")
                    berkas.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, MUTU_JPEG, it) }
                    GambarMasuk(bitmap.width, bitmap.height, berkas, null)
                }
            } finally {
                bitmap.recycle()
            }
        }

        /**
         * Foto JPEG disalin utuh bila PDF menampilkannya sama persis: baseline/progresif, abu-abu atau
         * RGB (CMYK dan Adobe terbalik di banyak penampil), tanpa putaran EXIF (PDF tak membaca EXIF).
         */
        private fun salinApaAdanya(context: Context, uri: Uri, folder: File): GambarMasuk? {
            val resolver = context.contentResolver
            val info = runCatching { resolver.bacaBerkas(uri).use(::infoJpeg) }.getOrNull() ?: return null
            if (info.sof !in setOf(0xC0, 0xC1, 0xC2) || info.komponen !in setOf(1, 3)) return null
            if (max(info.lebar, info.tinggi) > SISI_ASLI_MAKS || info.lebar <= 0 || info.tinggi <= 0) return null
            val orientasi = runCatching {
                resolver.bacaBerkas(uri).use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
            if (orientasi != ExifInterface.ORIENTATION_NORMAL && orientasi != ExifInterface.ORIENTATION_UNDEFINED) return null
            val berkas = File(folder, UUID.randomUUID().toString() + ".jpg")
            val ok = runCatching {
                resolver.bacaBerkas(uri).use { masuk -> berkas.outputStream().use { masuk.copyTo(it) } }
                berkas.length() in 1..BITA_ASLI_MAKS
            }.getOrDefault(false)
            if (!ok) {
                berkas.delete()
                return null
            }
            return GambarMasuk(info.lebar, info.tinggi, berkas, null)
        }

        /** Ada piksel yang tak sepenuhnya buram. */
        private fun transparan(b: Bitmap): Boolean {
            if (!b.hasAlpha()) return false
            val baris = IntArray(b.width)
            for (y in 0 until b.height) {
                b.getPixels(baris, 0, b.width, 0, y, b.width, 1)
                if (baris.any { (it ushr 24) != 0xFF }) return true
            }
            return false
        }

        /** Penanda SOF pertama di kepala JPEG; null bila bukan JPEG atau rusak. */
        internal fun infoJpeg(masuk: InputStream): InfoJpeg? = try {
            cariSof(masuk)
        } catch (_: IOException) {
            null
        }

        private fun cariSof(masuk: InputStream): InfoJpeg? {
            fun bita(): Int = masuk.read().also { if (it < 0) throw EOFException() }
            if (bita() != 0xFF || bita() != 0xD8) return null
            while (true) {
                var m = bita()
                if (m != 0xFF) return null
                while (m == 0xFF) m = bita() // isian 0xFF di antara segmen
                // Penanda tanpa panjang: RSTn, TEM. Gambar (SOS) atau akhir sebelum SOF = rusak.
                if (m in 0xD0..0xD7 || m == 0x01) continue
                if (m == 0xD9 || m == 0xDA) return null
                val panjang = (bita() shl 8) or bita()
                if (panjang < 2) return null
                // SOF0–SOF15 kecuali DHT (C4), JPG (C8), DAC (CC).
                if (m in 0xC0..0xCF && m != 0xC4 && m != 0xC8 && m != 0xCC) {
                    bita() // presisi
                    val tinggi = (bita() shl 8) or bita()
                    val lebar = (bita() shl 8) or bita()
                    return InfoJpeg(m, bita(), lebar, tinggi)
                }
                var lewati = (panjang - 2).toLong()
                while (lewati > 0) {
                    val n = masuk.skip(lewati)
                    if (n > 0) {
                        lewati -= n
                    } else {
                        bita()
                        lewati--
                    }
                }
            }
        }
    }
}
