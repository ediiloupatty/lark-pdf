package com.larkpdf.app.data

import android.content.Context
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.UUID

/**
 * PDF dari app lain yang izin bacanya hanya sementara (WhatsApp, Gmail, Telegram, …): disalin ke
 * penyimpanan privat app, jadi tetap bisa dibuka lagi dari Terbaru, widget, dan pintasan setelah
 * app pengirimnya ditutup. Isi yang sama = salinan yang sama (sidik SHA-256), jadi membuka ulang
 * dokumen yang dikirim lagi tetap berlanjut di posisi bacanya. Salinan hidup selama dokumennya ada
 * di Terbaru ([rapikan]); Hapus jejak menghapus semuanya.
 */
class Penerima(private val app: Context) {
    private val folder = File(app.filesDir, "diterima")

    /** Salinan milik app (file:// di folder diterima). */
    fun milik(uri: Uri): Boolean = uri.scheme == "file" && uri.path?.let { File(it).canonicalPath.startsWith(folder.canonicalPath + File.separator) } == true

    /**
     * Salin [uri] lalu kembalikan alamat salinannya. Null = tak disalin (terlalu besar, ruang
     * kurang, atau tak terbaca): dokumen dibuka langsung seperti biasa, hanya untuk sesi ini.
     */
    suspend fun salin(uri: Uri): Uri? = withContext(Dispatchers.IO) {
        val info = InfoBerkas.dari(app, uri)
        val ukuran = info.ukuranBita
        if (ukuran != null && ukuran > BATAS_BITA) return@withContext null
        folder.mkdirs()
        if (folder.usableSpace < (ukuran ?: 0L) + RUANG_SISA) return@withContext null
        val sementara = File(folder, ".masuk-" + UUID.randomUUID())
        try {
            val sidik = MessageDigest.getInstance("SHA-256")
            val masuk = app.contentResolver.openInputStream(uri) ?: return@withContext null
            DigestInputStream(masuk, sidik).use { input ->
                sementara.outputStream().use { keluar ->
                    val buf = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > BATAS_BITA) throw IOException("terlalu besar")
                        keluar.write(buf, 0, n)
                    }
                }
            }
            val kode = sidik.digest().take(16).joinToString("") { "%02x".format(it) }
            val tempat = File(folder, kode)
            tempat.listFiles { f -> f.name.endsWith(".pdf") }?.firstOrNull()?.let { ada ->
                // Dokumen yang sama dikirim lagi: salinan lama dipakai (posisi baca tersambung).
                tempat.setLastModified(System.currentTimeMillis())
                return@withContext Uri.fromFile(ada)
            }
            tempat.mkdirs()
            val tujuan = File(tempat, Keluaran.bersihkan(info.nama) + ".pdf")
            if (!sementara.renameTo(tujuan)) throw IOException("salinan tak bisa dipindah")
            Uri.fromFile(tujuan)
        } catch (e: Exception) {
            Log.w(TAG, "salinan gagal, dibuka langsung", e)
            null
        } finally {
            sementara.delete()
        }
    }

    /**
     * Salinan yang tak ada lagi di Terbaru dibuang (yang baru sejam dibiarkan: mungkin belum
     * tercatat). Bila semuanya melebihi [BATAS_TOTAL], yang paling lama tak dibuka (bukan favorit)
     * ikut dibuang; alamatnya dikembalikan supaya dihapus dari Terbaru.
     */
    suspend fun rapikan(terbaru: List<Entri>): List<String> = withContext(Dispatchers.IO) {
        val isi = folder.listFiles() ?: return@withContext emptyList()
        val sekarang = System.currentTimeMillis()
        val dipakai = terbaru.filter { milik(Uri.parse(it.uri)) }.associateBy { Uri.parse(it.uri).path?.let(::File)?.parentFile?.name }
        for (f in isi) {
            val baru = sekarang - f.lastModified() < JEDA_BARU
            if (f.name.startsWith(".masuk-")) {
                if (!baru) f.delete()
            } else if (f.name !in dipakai && !baru) {
                f.deleteRecursively()
            }
        }
        var total = dipakai.keys.sumOf { nama -> File(folder, nama ?: return@sumOf 0L).walk().filter { it.isFile }.sumOf { it.length() } }
        val dibuang = ArrayList<String>()
        for (e in dipakai.values.filter { !it.favorit }.sortedBy { it.dibuka }) {
            if (total <= BATAS_TOTAL) break
            val dir = Uri.parse(e.uri).path?.let(::File)?.parentFile ?: continue
            total -= dir.walk().filter { it.isFile }.sumOf { it.length() }
            dir.deleteRecursively()
            dibuang += e.uri
        }
        dibuang
    }

    /** Salinan [uri] dibuang sekarang (dihapus dari Terbaru). */
    suspend fun hapus(uri: String) = withContext(Dispatchers.IO) {
        val u = Uri.parse(uri)
        if (milik(u)) u.path?.let(::File)?.parentFile?.deleteRecursively()
    }

    fun hapusSemua() {
        folder.deleteRecursively()
    }

    private companion object {
        const val TAG = "LarkPenerima"

        /** PDF lebih besar dari ini dibuka langsung, tanpa salinan. */
        const val BATAS_BITA = 512L * 1024 * 1024

        /** Ruang yang tetap disisakan untuk sistem. */
        const val RUANG_SISA = 200L * 1024 * 1024

        /** Semua salinan bersama-sama paling banyak segini. */
        const val BATAS_TOTAL = 1024L * 1024 * 1024

        const val JEDA_BARU = 60 * 60_000L
    }
}
