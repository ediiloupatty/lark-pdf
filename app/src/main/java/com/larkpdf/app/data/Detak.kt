package com.larkpdf.app.data

import android.os.SystemClock
import com.larkpdf.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Hitungan perangkat aktif tanpa ID. Selagi app tampil di layar, tiap 60 detik satu detak kecil
 * dikirim ke situs Lark PDF: versi app dan apakah ini awal sesi. Tanpa ID perangkat, isi dokumen,
 * atau data pribadi; Worker-nya (web/src/worker.js) tak menyimpan IP. Bisa dimatikan di Setelan.
 * Build debug tak mengirim apa pun ([BuildConfig.URL_DETAK] kosong).
 */
class Detak(private val setelan: Setelan) {
    /** elapsedRealtime detak terakhir; 0 = belum pernah di proses ini. */
    private var terakhir = 0L

    /** Awal sesi yang gagal terkirim (luring) ikut di detak berikutnya. */
    private var mulaiTertunda = false

    /**
     * Berjalan selama layar terlihat (repeatOnLifecycle STARTED di MainActivity). Layar dibuat ulang
     * (putar layar, ganti tema) tak menambah detak: jedanya dihitung dari detak terakhir.
     */
    suspend fun jalankan() {
        if (BuildConfig.URL_DETAK.isEmpty()) return
        setelan.statistikAnonim.collectLatest { aktif ->
            if (!aktif) return@collectLatest
            while (true) {
                if (terakhir != 0L) {
                    val sisa = terakhir + JEDA_MS - SystemClock.elapsedRealtime()
                    if (sisa > 0) delay(sisa)
                }
                val sekarang = SystemClock.elapsedRealtime()
                val mulai = mulaiTertunda || terakhir == 0L || sekarang - terakhir > SESI_MS
                terakhir = sekarang
                mulaiTertunda = !kirim(mulai) && mulai
            }
        }
    }

    private suspend fun kirim(mulai: Boolean): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val c = (URL(BuildConfig.URL_DETAK).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 10_000
                useCaches = false
                doOutput = true
                // User-Agent bawaan memuat model HP (Dalvik/... Pixel 8); yang dikirim cuma nama app.
                setRequestProperty("User-Agent", "LarkPDF/${BuildConfig.VERSION_NAME}")
                setRequestProperty("Content-Type", "application/json")
            }
            c.outputStream.use { it.write(JSONObject().put("v", BuildConfig.VERSION_NAME).put("m", mulai).toString().toByteArray()) }
            val kode = c.responseCode
            // Aliran ditutup tanpa disconnect(): soketnya dipakai lagi semenit kemudian, tanpa jabat tangan TLS baru.
            (if (kode in 200..299) c.inputStream else c.errorStream)?.close()
            kode in 200..299
        }.getOrDefault(false)
    }

    private companion object {
        /** Sama dengan JEDA_DETIK di web/src/penghitung.js. */
        const val JEDA_MS = 60_000L

        /** App dibuka lagi setelah selama ini tanpa detak = sesi baru. */
        const val SESI_MS = 30 * 60_000L
    }
}
