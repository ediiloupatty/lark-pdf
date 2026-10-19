package com.larkpdf.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import com.larkpdf.engine.Dokumen
import com.larkpdf.engine.HalamanSusun
import com.larkpdf.engine.IzinPdf
import com.larkpdf.engine.LarkEngine
import com.larkpdf.engine.bacaBerkas
import com.larkpdf.engine.bukaBerkas
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/** Hasil kompres: [uri] null = tak bisa lebih kecil (hasilnya dibuang). Ukuran dalam bita. */
data class HasilKompres(val uri: Uri?, val lama: Long, val baru: Long)

/** Password pemilik untuk PDF berizin terbatas: 192 bit acak (32 karakter), tak disimpan di mana pun. */
internal fun sandiAcak(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(24).also { SecureRandom().nextBytes(it) })

/**
 * Alat atur PDF: gabung, pisah, atur halaman (putar/hapus/urutkan/ekstrak/sisip), gambar ke PDF,
 * kompres, kunci dengan password, hapus password.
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

    /** Satu PDF baru per rentang (indeks halaman 0-based, inklusif) bernama [nama] pada indeks yang sama. */
    suspend fun pisah(uri: String, rentang: List<IntRange>, nama: List<String>): List<Uri> = denganDokumen(listOf(uri)) { dok ->
        rentang.mapIndexed { i, r -> simpan(dok, r.map { HalamanSusun(0, it) }, nama[i]) }
    }

    /** Gambar (foto, tangkapan layar) jadi PDF; satu gambar = satu halaman, urutan dipertahankan. */
    suspend fun dariGambar(gambar: List<Uri>, nama: String): Uri = denganJpeg(gambar) { jpeg, ukuran ->
        Keluaran.tulis(context, nama) { tulisGambar(jpeg, ukuran, it) }
    }

    /** Gambar jadi PDF sementara yang langsung dibuka, untuk disisipkan ke PDF lain. */
    suspend fun bukaGambar(gambar: List<Uri>): Dokumen = denganJpeg(gambar) { jpeg, ukuran ->
        val berkas = File(File(context.cacheDir, "gambar").apply { mkdirs() }, UUID.randomUUID().toString() + ".pdf")
        try {
            withContext(Dispatchers.IO) {
                val mode = ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE or ParcelFileDescriptor.MODE_WRITE_ONLY
                ParcelFileDescriptor.open(berkas, mode).use { tulisGambar(jpeg, ukuran, it) }
            }
            // Proses mesin memegang deskriptornya sendiri; berkasnya boleh langsung dihapus.
            engine.buka(Uri.fromFile(berkas))
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { berkas.delete() }
        }
    }

    /**
     * PDF di [uri] terkunci password? Melempar GalatMesin SANDI bila perlu password
     * dan [sandi] (atau yang diingat) tak cocok.
     */
    suspend fun terenkripsi(uri: String, sandi: String? = null): Boolean =
        denganBerkas(uri) { engine.terenkripsi(it, sandi ?: ingatan(uri)) }

    /** [tingkat]: 0 tanpa mengurangi kualitas, 1 seimbang, 2 ukuran terkecil. */
    suspend fun kompres(uri: String, tingkat: Int, nama: String): HasilKompres = denganBerkas(uri) { masuk ->
        val lama = masuk.statSize
        val sandi = ingatan(uri)
        val hasil = Keluaran.tulis(context, nama) { engine.kompres(masuk, sandi, it, tingkat) }
        val baru = ukuran(hasil)
        // Kurang dari 2% lebih kecil: tak ada gunanya menyimpan salinan kedua.
        if (lama > 0 && baru >= lama * 98 / 100) {
            hapus(hasil)
            HasilKompres(null, lama, baru)
        } else {
            HasilKompres(hasil, lama, baru)
        }
    }

    /**
     * Salinan terkunci AES-256; [sandiBaru] diingat supaya pemilik langsung bisa membuka.
     * [sandiBaru] kosong = terbuka tanpa password, tapi [izin] tetap dibatasi. Izin dibatasi =
     * password pemilik acak yang tak disimpan: pembatasan dicabut lewat Hapus password.
     */
    suspend fun kunci(uri: String, sandiLama: String?, sandiBaru: String, izin: IzinPdf, nama: String): Uri = denganBerkas(uri) { masuk ->
        val lama = sandiLama ?: ingatan(uri)
        val pemilik = if (izin.terbatas) sandiAcak() else null
        Keluaran.tulis(context, nama) { engine.kunci(masuk, lama, it, sandiBaru, izin, pemilik) }.also { hasil ->
            if (sandiBaru.isNotEmpty()) withContext(Dispatchers.IO) { brankas.simpan(hasil.toString(), sandiBaru) }
        }
    }

    /** Salinan tanpa password maupun pembatasan. */
    suspend fun hapusSandi(uri: String, sandi: String?, nama: String): Uri = denganBerkas(uri) { masuk ->
        val s = sandi ?: ingatan(uri)
        Keluaran.tulis(context, nama) { engine.hapusSandi(masuk, s, it) }
    }

    private suspend fun ingatan(uri: String): String? = withContext(Dispatchers.IO) { brankas.ambil(uri) }

    private suspend fun tulisGambar(jpeg: List<File>, ukuran: List<Pair<Float, Float>>, keluar: ParcelFileDescriptor) {
        val pfd = jpeg.map { ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY) }
        try {
            engine.dariGambar(pfd, ukuran, keluar)
        } finally {
            pfd.forEach { runCatching { it.close() } }
        }
    }

    /** Gambar → JPEG sementara di cache (lihat [jpeg]) selama [blok] berjalan. */
    private suspend fun <T> denganJpeg(gambar: List<Uri>, blok: suspend (List<File>, List<Pair<Float, Float>>) -> T): T {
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
            return blok(sementara, ukuran)
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { sementara.forEach { it.delete() } }
        }
    }

    /** Deskriptor berkas biasa untuk qpdf; penyedia yang memberi pipa disalin dulu ke cache. */
    private suspend fun <T> denganBerkas(uri: String, blok: suspend (ParcelFileDescriptor) -> T): T = withContext(Dispatchers.IO) {
        val u = Uri.parse(uri)
        val berkas = context.contentResolver.bukaBerkas(u)
        berkas.use {
            if (runCatching { OsConstants.S_ISREG(Os.fstat(it.fileDescriptor).st_mode) }.getOrDefault(false)) return@withContext blok(it)
        }
        val salinan = File(File(context.cacheDir, "masuk").apply { mkdirs() }, UUID.randomUUID().toString())
        try {
            val masuk = context.contentResolver.bacaBerkas(u)
            masuk.use { input -> salinan.outputStream().use { input.copyTo(it) } }
            ParcelFileDescriptor.open(salinan, ParcelFileDescriptor.MODE_READ_ONLY).use { blok(it) }
        } finally {
            withContext(NonCancellable) { salinan.delete() }
        }
    }

    private suspend fun ukuran(uri: Uri): Long = withContext(Dispatchers.IO) {
        runCatching { context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } }.getOrNull() ?: 0L
    }

    private suspend fun hapus(uri: Uri) = withContext(Dispatchers.IO) {
        runCatching {
            if (uri.scheme == "file") File(requireNotNull(uri.path)).delete() else context.contentResolver.delete(uri, null, null)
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
