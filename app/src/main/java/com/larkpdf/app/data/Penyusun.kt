package com.larkpdf.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.larkpdf.engine.Dokumen
import com.larkpdf.engine.HalamanSusun
import com.larkpdf.engine.LarkEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Alat atur PDF: gabung, pisah, atur halaman (putar/hapus/urutkan/ekstrak), gambar ke PDF.
 * Semua kerja PDF terjadi di proses mesin; hasil selalu PDF BARU di Download/Lark PDF,
 * berkas asli tak pernah diubah.
 */
class Penyusun(private val context: Context, private val engine: LarkEngine, private val brankas: Brankas) {

    /** Membuka PDF memakai sandi yang diingat (bila ada). Melempar GalatMesin. */
    suspend fun buka(uri: String): Dokumen = engine.buka(Uri.parse(uri), withContext(Dispatchers.IO) { brankas.ambil(uri) })

    /** PDF baru berisi [halaman] dari [dokumen] yang sudah terbuka. */
    suspend fun simpan(dokumen: List<Dokumen>, halaman: List<HalamanSusun>, nama: String): Uri =
        Keluaran.tulis(context, nama) { engine.susun(dokumen, halaman, it) }

    /** Semua halaman [uri] berurutan jadi satu PDF. */
    suspend fun gabung(uri: List<String>, nama: String): Uri = denganDokumen(uri) { dok ->
        val halaman = dok.flatMapIndexed { s, d -> List(d.jumlahHalaman) { HalamanSusun(s, it) } }
        simpan(dok, halaman, nama)
    }

    /** Satu PDF baru per rentang (indeks halaman 0-based, inklusif). */
    suspend fun pisah(uri: String, rentang: List<IntRange>, nama: (IntRange) -> String): List<Uri> = denganDokumen(listOf(uri)) { dok ->
        rentang.map { r -> simpan(dok, r.map { HalamanSusun(0, it) }, nama(r)) }
    }

    /** Gambar (foto, tangkapan layar) jadi PDF; satu gambar = satu halaman, urutan dipertahankan. */
    suspend fun dariGambar(gambar: List<Uri>, nama: String): Uri {
        val folder = File(context.cacheDir, "gambar").apply { mkdirs() }
        val sementara = ArrayList<File>()
        try {
            val ukuran = withContext(Dispatchers.IO) {
                gambar.map { u ->
                    val berkas = File(folder, UUID.randomUUID().toString() + ".jpg")
                    sementara += berkas
                    jpeg(u, berkas)
                }
            }
            return Keluaran.tulis(context, nama) { keluar ->
                val pfd = sementara.map { ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY) }
                try {
                    engine.dariGambar(pfd, ukuran, keluar)
                } finally {
                    pfd.forEach { runCatching { it.close() } }
                }
            }
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { sementara.forEach { it.delete() } }
        }
    }

    private suspend fun <T> denganDokumen(uri: List<String>, blok: suspend (List<Dokumen>) -> T): T {
        val dok = ArrayList<Dokumen>()
        try {
            uri.forEach { dok += buka(it) }
            return blok(dok)
        } finally {
            withContext(NonCancellable) { dok.forEach { it.tutup() } }
        }
    }

    /**
     * Gambar → JPEG (orientasi EXIF diterapkan, sisi terpanjang maks. [SISI_MAKS] px).
     * Ukuran halaman: lebar A4 untuk gambar tegak, tinggi A4 untuk gambar mendatar.
     */
    private fun jpeg(sumber: Uri, tujuan: File): Pair<Float, Float> {
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, sumber)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val sisi = max(info.size.width, info.size.height)
            if (sisi > SISI_MAKS) {
                val f = SISI_MAKS.toFloat() / sisi
                decoder.setTargetSize((info.size.width * f).roundToInt().coerceAtLeast(1), (info.size.height * f).roundToInt().coerceAtLeast(1))
            }
        }
        try {
            // JPEG tak punya transparansi: latar putih, bukan hitam.
            val padat = if (bitmap.hasAlpha()) {
                Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888).also {
                    android.graphics.Canvas(it).apply {
                        drawColor(android.graphics.Color.WHITE)
                        drawBitmap(bitmap, 0f, 0f, null)
                    }
                }
            } else {
                bitmap
            }
            tujuan.outputStream().use { padat.compress(Bitmap.CompressFormat.JPEG, MUTU_JPEG, it) }
            if (padat !== bitmap) padat.recycle()
            val l = bitmap.width.toFloat()
            val t = bitmap.height.toFloat()
            return if (t >= l) A4_PENDEK to A4_PENDEK * t / l else A4_PENDEK * l / t to A4_PENDEK
        } finally {
            bitmap.recycle()
        }
    }

    private companion object {
        const val SISI_MAKS = 3000
        const val MUTU_JPEG = 88
        const val A4_PENDEK = 595f
    }
}
