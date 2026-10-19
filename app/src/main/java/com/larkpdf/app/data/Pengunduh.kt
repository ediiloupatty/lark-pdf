package com.larkpdf.app.data

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.AtomicFile
import android.util.Log
import com.larkpdf.app.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.util.UUID
import javax.net.ssl.SSLException

/**
 * PDF dari tautan (dibuka dengan Lark dari app lain, atau ditempel di Beranda). Hanya HTTPS:
 * tautan http dicoba lewat https dulu. Hasilnya disimpan di Download/Lark PDF seperti berkas
 * buatan app. Tautan yang sama diunduh ulang hanya bila isinya berubah (ETag/Last-Modified),
 * jadi membuka lagi PDF yang sama tak menghabiskan kuota.
 */
class Pengunduh(private val app: Context) {
    enum class Galat { TAK_AMAN, BUKAN_PDF, TERLALU_BESAR, JARINGAN, SERVER, PENUH }

    class GalatUnduh(val jenis: Galat, val kode: Int = 0, sebab: Throwable? = null) : Exception(jenis.name, sebab)

    /** [uri] = berkas di Download/Lark PDF; [host] = asal tautan (jadi "sumber" di Terbaru). */
    class Hasil(val uri: Uri, val host: String)

    private val catatan = AtomicFile(File(app.filesDir, "unduhan.json"))
    private val kunci = Mutex()

    /** [kemajuan] (diterima, total atau null) dipanggil dari utas latar. */
    suspend fun unduh(alamat: Uri, kemajuan: (Long, Long?) -> Unit): Hasil = coroutineScope {
        val sambungan = arrayOfNulls<HttpURLConnection>(1)
        val kerja = async(Dispatchers.IO) { unduhSekarang(alamat, sambungan, kemajuan) }
        try {
            kerja.await()
        } catch (e: CancellationException) {
            // Baca soket tak bisa diinterupsi: putuskan sambungannya supaya kerja latar berhenti.
            sambungan[0]?.disconnect()
            throw e
        }
    }

    private suspend fun unduhSekarang(alamat: Uri, sambungan: Array<HttpURLConnection?>, kemajuan: (Long, Long?) -> Unit): Hasil {
        val asli = alamat.toString()
        var url = URL(if (alamat.scheme.equals("http", ignoreCase = true)) "https" + asli.substring(4) else asli)
        if (!url.protocol.equals("https", ignoreCase = true)) throw GalatUnduh(Galat.TAK_AMAN)
        val lama = kunci.withLock { bacaCatatan() }.optJSONObject(asli)
        val uriLama = lama?.optString("uri")?.takeIf { it.isNotEmpty() && masihAda(Uri.parse(it)) }
        var lompatan = 0
        while (true) {
            val c = (url.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android ${Build.VERSION.RELEASE}) LarkPDF/${BuildConfig.VERSION_NAME}")
                setRequestProperty("Accept", "application/pdf,*/*;q=0.5")
                // Tanpa gzip: Content-Length = ukuran sebenarnya, jadi kemajuan akurat (PDF sudah terkompresi).
                setRequestProperty("Accept-Encoding", "identity")
                if (uriLama != null && lama != null) {
                    lama.optString("etag").takeIf { it.isNotEmpty() }?.let { setRequestProperty("If-None-Match", it) }
                    lama.optString("ubah").takeIf { it.isNotEmpty() }?.let { setRequestProperty("If-Modified-Since", it) }
                }
            }
            sambungan[0] = c
            try {
                val kode = try {
                    c.responseCode
                } catch (e: SSLException) {
                    throw GalatUnduh(Galat.TAK_AMAN, sebab = e)
                } catch (e: IOException) {
                    // http:// yang diarahkan ke https gagal = situsnya tak punya https.
                    throw GalatUnduh(if (asli.startsWith("http:", ignoreCase = true) && lompatan == 0) Galat.TAK_AMAN else Galat.JARINGAN, sebab = e)
                }
                // Pengalihan diikuti sendiri: yang turun ke http ditolak.
                if (kode in 300..399 && kode != HttpURLConnection.HTTP_NOT_MODIFIED) {
                    val ke = c.getHeaderField("Location") ?: throw GalatUnduh(Galat.SERVER, kode)
                    url = URL(url, ke)
                    if (!url.protocol.equals("https", ignoreCase = true)) throw GalatUnduh(Galat.TAK_AMAN)
                    if (++lompatan > MAKS_LOMPATAN) throw GalatUnduh(Galat.SERVER, kode)
                    continue
                }
                if (kode == HttpURLConnection.HTTP_NOT_MODIFIED && uriLama != null) return Hasil(Uri.parse(uriLama), url.host)
                if (kode !in 200..299) throw GalatUnduh(Galat.SERVER, kode)
                val total = c.contentLengthLong.takeIf { it >= 0 }
                if (total != null && total > BATAS_BITA) throw GalatUnduh(Galat.TERLALU_BESAR)
                val folder = File(app.cacheDir, "unduh").apply { mkdirs() }
                if (folder.usableSpace < (total ?: 0L) + RUANG_SISA) throw GalatUnduh(Galat.PENUH)
                val sementara = File(folder, UUID.randomUUID().toString())
                try {
                    terima(c, sementara, total, kemajuan)
                    val nama = namaBerkas(c.getHeaderField("Content-Disposition"), url)
                    val tujuan = Keluaran.tulis(app, nama) { pfd ->
                        sementara.inputStream().use { input -> ParcelFileDescriptor.AutoCloseOutputStream(pfd.dup()).use { input.copyTo(it) } }
                    }
                    kunci.withLock {
                        val semua = bacaCatatan()
                        semua.put(
                            asli,
                            JSONObject()
                                .put("uri", tujuan.toString())
                                .put("etag", c.getHeaderField("ETag").orEmpty())
                                .put("ubah", c.getHeaderField("Last-Modified").orEmpty()),
                        )
                        // Catatan kecil saja: 200 tautan terakhir.
                        while (semua.length() > MAKS_CATATAN) semua.remove(semua.keys().next())
                        tulisCatatan(semua)
                    }
                    return Hasil(tujuan, url.host)
                } finally {
                    sementara.delete()
                }
            } finally {
                c.disconnect()
            }
        }
    }

    private suspend fun terima(c: HttpURLConnection, ke: File, total: Long?, kemajuan: (Long, Long?) -> Unit) {
        c.inputStream.use { input ->
            ke.outputStream().use { keluar ->
                val buf = ByteArray(64 * 1024)
                val awal = ByteArray(1024)
                var nAwal = 0
                var diterima = 0L
                var lapor = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = try {
                        input.read(buf)
                    } catch (e: IOException) {
                        throw GalatUnduh(Galat.JARINGAN, sebab = e)
                    }
                    if (n < 0) break
                    if (nAwal < awal.size) {
                        val k = minOf(n, awal.size - nAwal)
                        System.arraycopy(buf, 0, awal, nAwal, k)
                        nAwal += k
                        // Tanda "%PDF-" boleh muncul di 1024 bita pertama (ISO 32000).
                        if (nAwal == awal.size && !adaTanda(awal, nAwal)) throw GalatUnduh(Galat.BUKAN_PDF)
                    }
                    diterima += n
                    if (diterima > BATAS_BITA) throw GalatUnduh(Galat.TERLALU_BESAR)
                    keluar.write(buf, 0, n)
                    if (diterima - lapor >= 128 * 1024) {
                        lapor = diterima
                        kemajuan(diterima, total)
                    }
                }
                if (!adaTanda(awal, nAwal)) throw GalatUnduh(Galat.BUKAN_PDF)
                kemajuan(diterima, total ?: diterima)
            }
        }
    }

    private fun adaTanda(b: ByteArray, n: Int): Boolean {
        for (i in 0..n - 5) {
            if (b[i] == '%'.code.toByte() && b[i + 1] == 'P'.code.toByte() && b[i + 2] == 'D'.code.toByte() &&
                b[i + 3] == 'F'.code.toByte() && b[i + 4] == '-'.code.toByte()
            ) {
                return true
            }
        }
        return false
    }

    private fun masihAda(u: Uri): Boolean = runCatching {
        app.contentResolver.query(u, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { it.moveToFirst() } ?: (u.scheme == "file" && File(u.path!!).exists())
    }.getOrDefault(false)

    private fun bacaCatatan(): JSONObject = runCatching { JSONObject(String(catatan.readFully())) }.getOrElse { JSONObject() }

    private fun tulisCatatan(o: JSONObject) {
        val keluar = catatan.startWrite()
        try {
            keluar.write(o.toString().toByteArray())
            catatan.finishWrite(keluar)
        } catch (e: Exception) {
            catatan.failWrite(keluar)
            Log.w(TAG, "catatan unduhan tak tersimpan", e)
        }
    }

    fun hapusCatatan() {
        catatan.delete()
        File(app.cacheDir, "unduh").deleteRecursively()
    }

    companion object {
        private const val TAG = "LarkUnduh"
        private const val BATAS_BITA = 512L * 1024 * 1024
        private const val RUANG_SISA = 200L * 1024 * 1024
        private const val MAKS_LOMPATAN = 8
        private const val MAKS_CATATAN = 200

        /** Teks yang ditempel jadi alamat http(s) utuh ("contoh.id/a.pdf" → https://…); null bila bukan tautan. */
        fun rapikanAlamat(teks: String): String? {
            var t = teks.trim()
            if (t.isEmpty() || t.any { it.isWhitespace() }) return null
            if (!Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(t)) t = "https://$t"
            val u = runCatching { java.net.URI(t) }.getOrNull() ?: return null
            if (u.scheme?.lowercase() !in setOf("https", "http")) return null
            val host = u.host ?: return null
            if ('.' !in host.trim('.')) return null
            return t
        }

        /**
         * Nama berkas tanpa ".pdf": dari Content-Disposition (filename* RFC 5987 lebih dulu), lalu
         * bagian terakhir alamat, lalu nama situsnya.
         */
        fun namaBerkas(disposisi: String?, url: URL): String {
            val d = disposisi.orEmpty()
            val bintang = Regex("filename\\*\\s*=\\s*([^']*)'[^']*'([^;]+)", RegexOption.IGNORE_CASE).find(d)
            val dariHeader = if (bintang != null) {
                runCatching { URLDecoder.decode(bintang.groupValues[2].trim().replace("+", "%2B"), bintang.groupValues[1].ifBlank { "UTF-8" }) }.getOrNull()
            } else {
                Regex("filename\\s*=\\s*(\"([^\"]*)\"|[^;]+)", RegexOption.IGNORE_CASE).find(d)?.let { m ->
                    m.groupValues[2].ifEmpty { m.groupValues[1] }.trim()
                }
            }
            val dariAlamat = url.path.substringAfterLast('/').takeIf { it.isNotBlank() }?.let {
                runCatching { URLDecoder.decode(it.replace("+", "%2B"), "UTF-8") }.getOrDefault(it)
            }
            val nama = listOfNotNull(dariHeader, dariAlamat).map { it.substringAfterLast('/').substringAfterLast('\\').trim() }
                .firstOrNull { it.isNotBlank() } ?: url.host
            return nama.removeSuffix(".pdf").removeSuffix(".PDF").ifBlank { url.host }
        }
    }
}
