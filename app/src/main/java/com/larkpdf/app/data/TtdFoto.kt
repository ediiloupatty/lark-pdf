package com.larkpdf.app.data

import android.content.Context
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Tanda tangan dari foto/pindaian kertas: gambar dibaca kecil, lalu diolah [Jejak]. */
object TtdFoto {
    /** Kecerahan ternormalisasi foto [uri] (sisi terpanjang ≤ [SISI_MAKS]); null bila tak terbaca. */
    suspend fun baca(context: Context, uri: Uri): Jejak.Medan? = withContext(Dispatchers.Default) {
        runCatching {
            // Orientasi EXIF sudah diterapkan ImageDecoder.
            val gambar = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
                val skala = min(1f, SISI_MAKS / max(info.size.width, info.size.height).toFloat())
                d.setTargetSize(max(1, (info.size.width * skala).roundToInt()), max(1, (info.size.height * skala).roundToInt()))
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
            val w = gambar.width
            val h = gambar.height
            val piksel = IntArray(w * h)
            gambar.getPixels(piksel, 0, w, 0, 0, w, h)
            gambar.recycle()
            // Bagian transparan (PNG) dianggap kertas putih.
            val terang = FloatArray(w * h) { i ->
                val c = piksel[i]
                val a = (c ushr 24) / 255f
                val l = (0.299f * ((c shr 16) and 0xFF) + 0.587f * ((c shr 8) and 0xFF) + 0.114f * (c and 0xFF)) / 255f
                l * a + (1 - a)
            }
            Jejak.normalkanLatar(terang, w, h)
        }.onFailure { Log.w("LarkTtd", "foto tanda tangan tak terbaca", it) }.getOrNull()
    }

    /** Bentuk tanda tangan di [ambang], dinormalkan; null bila tak ada tinta. */
    suspend fun tandaTangan(medan: Jejak.Medan, ambang: Float, warna: Int): TandaTangan? = withContext(Dispatchers.Default) {
        val bersih = Jejak.bersihkan(medan, ambang) ?: return@withContext null
        TandaTangan.dariIsi(Jejak.sederhanakanSemua(Jejak.kontur(bersih, ambang)), warna)
    }

    private const val SISI_MAKS = 1600
}
