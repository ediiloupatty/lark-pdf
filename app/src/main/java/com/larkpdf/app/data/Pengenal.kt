package com.larkpdf.app.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.larkpdf.engine.Kotak
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.Closeable
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt

/** Hasil OCR: [uri] null = tak ada halaman yang dikenali. [berteks] = halaman yang sudah punya teks (dilewati). */
data class HasilOcr(val uri: Uri?, val dikenali: Int, val berteks: Int)

/** Tahap OCR untuk tampilan kemajuan. */
sealed interface TahapOcr {
    data object Unduh : TahapOcr
    data class Halaman(val ke: Int, val jumlah: Int) : TahapOcr
}

/**
 * Kenali teks (OCR) di PDF hasil pindai: tiap halaman tanpa teks dirender,
 * dibaca ML Kit di perangkat (model huruf Latin lewat Play Services), lalu kata-
 * katanya ditaruh sebagai lapisan teks tak terlihat. Hasilnya PDF baru yang bisa
 * dicari, dipilih, dan disalin; gambar halaman tak berubah.
 */
class Pengenal(private val context: Context, private val penyusun: Penyusun) {

    /** [batasUnduhMs] = berhenti (TimeoutCancellationException) bila model belum siap selama itu. */
    suspend fun kenali(uri: String, nama: String, batasUnduhMs: Long? = null, tahap: (TahapOcr) -> Unit): HasilOcr {
        val pengenal = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val d = penyusun.buka(uri)
        try {
            tahap(TahapOcr.Unduh)
            if (batasUnduhMs == null) pastikanModel(pengenal) else withTimeout(batasUnduhMs) { pastikanModel(pengenal) }
            var dikenali = 0
            var berteks = 0
            for (h in 0 until d.jumlahHalaman) {
                tahap(TahapOcr.Halaman(h + 1, d.jumlahHalaman))
                // Halaman digital (sudah berteks) tak perlu dikenali.
                if (d.teks(h).count { it.isLetterOrDigit() } >= HURUF_BERTEKS) {
                    berteks++
                    continue
                }
                val (lebarPt, tinggiPt) = d.ukuranHalaman(h)
                val lebarPx = (lebarPt / 72f * DPI).roundToInt().coerceIn(800, SISI_MAKS)
                val gambar = d.render(h, lebarPx, lebarPt to tinggiPt)
                val kata = try {
                    val teks = pengenal.process(InputImage.fromBitmap(gambar, 0)).tunggu()
                    val l = gambar.width.toFloat()
                    val t = gambar.height.toFloat()
                    teks.textBlocks.flatMap { it.lines }.flatMap { baris -> kataBaris(baris.elements, l, t) }
                } finally {
                    gambar.recycle()
                }
                if (d.tambahTeksTersembunyi(h, kata) > 0) dikenali++
            }
            if (dikenali == 0) return HasilOcr(null, 0, berteks)
            return HasilOcr(Keluaran.tulis(context, nama) { d.simpan(it, inkremental = false) }, dikenali, berteks)
        } finally {
            withContext(NonCancellable) { d.tutup() }
            pengenal.close()
        }
    }

    /**
     * Kata satu baris dengan pemisahnya. Kata yang diikuti celah selebar spasi diakhiri spasi:
     * tanpa itu PDFium bisa menyambung kata bersebelahan ("NaskahVideo") dan cari/pilih/salin
     * kacau. Sebaliknya ML Kit kadang memecah satu kata ("elektron" + "ik", "12." + "750."):
     * pecahan yang rapat disambung tanpa spasi.
     */
    private fun kataBaris(elemen: List<Text.Element>, l: Float, t: Float): List<Pair<Kotak, String>> {
        val ada = elemen.filter { e -> e.boundingBox.let { it != null && it.width() > 0 && it.height() > 0 } && e.text.isNotBlank() }
        return ada.mapIndexed { i, e ->
            val k = e.boundingBox!!
            val isi = e.text.trim()
            val berikut = ada.getOrNull(i + 1)?.boundingBox
            val spasi = berikut != null && berikut.left - k.right > maxOf(k.height(), berikut.height()) * CELAH_SPASI
            Kotak(k.left / l, k.top / t, k.right / l, k.bottom / t) to (if (spasi) "$isi " else isi)
        }
    }

    /** Sesi OCR untuk banyak gambar (PDF → Word): model dipastikan sekali, klien ditutup di akhir. */
    inner class Sesi : Closeable {
        private val klien = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

        /** Melempar TimeoutCancellationException bila model belum siap selama [batasMs]. */
        suspend fun siapkan(batasMs: Long) = withTimeout(batasMs) { pastikanModel(klien) }

        suspend fun baca(gambar: Bitmap): Text = klien.process(InputImage.fromBitmap(gambar, 0)).tunggu()

        override fun close() = klien.close()
    }

    /** Model teks diunduh Play Services saat pertama dipakai; tunggu sampai siap. */
    private suspend fun pastikanModel(pengenal: TextRecognizer) {
        val klien = ModuleInstall.getClient(context)
        if (klien.areModulesAvailable(pengenal).tunggu().areModulesAvailable()) return
        suspendCancellableCoroutine { k ->
            lateinit var pendengar: InstallStatusListener
            fun selesai(galat: Exception?) {
                klien.unregisterListener(pendengar)
                if (!k.isActive) return
                if (galat == null) k.resume(Unit) else k.resumeWithException(galat)
            }
            pendengar = InstallStatusListener { u ->
                when (u.installState) {
                    InstallState.STATE_COMPLETED -> selesai(null)
                    InstallState.STATE_FAILED, InstallState.STATE_CANCELED -> selesai(IllegalStateException("model OCR gagal diunduh (${u.errorCode})"))
                    else -> Unit
                }
            }
            val permintaan = ModuleInstallRequest.newBuilder().addApi(pengenal).setListener(pendengar).build()
            klien.installModules(permintaan)
                .addOnSuccessListener { if (it.areModulesAlreadyInstalled()) selesai(null) }
                .addOnFailureListener { selesai(it) }
            k.invokeOnCancellation { klien.unregisterListener(pendengar) }
        }
    }

    private companion object {
        /** Halaman dengan sebanyak ini huruf/angka dianggap sudah berteks. */
        const val HURUF_BERTEKS = 20

        /** Resolusi render untuk OCR; sisi dibatasi supaya cepat dan hemat memori. */
        const val DPI = 300f
        const val SISI_MAKS = 2200

        /** Celah antarkata (pecahan tinggi kotak kata) yang dianggap spasi. */
        const val CELAH_SPASI = 0.18f
    }
}
