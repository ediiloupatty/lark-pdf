package com.larkpdf.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.util.Log
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.larkpdf.app.MainActivity
import com.larkpdf.app.R
import java.security.MessageDigest

/**
 * Pintasan app (tekan lama ikon Lark PDF):
 * - statis di res/xml/pintasan.xml: Pindai dan Cari, ada sejak app terpasang;
 * - dinamis: dua dokumen terakhir yang bisa dibuka lagi (bersama dua statis = empat, batas yang disarankan);
 * - disematkan: dokumen yang ditambahkan sendiri ke layar utama.
 * Ketuk pintasan dokumen = lanjut di posisi baca terakhir (posisi diingat Terbaru).
 */
class Pintasan(private val app: Context) {
    /** Daftar terakhir yang dipasang, supaya pembaruan yang sama tak terkena batas laju sistem. */
    @Volatile
    private var terpasang: List<String>? = null

    /** Dipanggil saat Terbaru atau bahasa berubah. [daftar] = dokumen yang bisa dibuka lagi, terbaru dulu. */
    suspend fun perbarui(daftar: List<DokLuar>, gambar: suspend (DokLuar) -> Bitmap?) {
        val k = Bahasa.konteks(app)
        val pilih = daftar.take(JUMLAH_DINAMIS)
        val sidik = pilih.map { "${it.uri}|${it.nama}|${it.bersandi}" } + k.resources.configuration.locales.toLanguageTags()
        if (sidik == terpasang) return
        val info = pilih.mapIndexed { i, d -> bangun(k, d, gambar(d), peringkat = i) }
        runCatching {
            ShortcutManagerCompat.setDynamicShortcuts(app, info)
            // Pintasan yang disematkan ikut berganti nama/gambar bila dokumennya berubah.
            val tersemat = ShortcutManagerCompat.getShortcuts(app, ShortcutManagerCompat.FLAG_MATCH_PINNED).map { it.id }.toSet()
            info.filter { it.id in tersemat }.takeIf { it.isNotEmpty() }?.let { ShortcutManagerCompat.updateShortcuts(app, it) }
        }.onSuccess { terpasang = sidik }.onFailure { Log.w(TAG_LOG, "pintasan dinamis gagal", it) }
    }

    fun bisaSematkan(): Boolean = ShortcutManagerCompat.isRequestPinShortcutSupported(app)

    /** Minta peluncur menyematkan [dok] ke layar utama. False = peluncur tak mendukung. */
    suspend fun sematkan(dok: DokLuar, gambar: Bitmap?): Boolean {
        if (!bisaSematkan()) return false
        val info = bangun(Bahasa.konteks(app), dok, gambar, peringkat = 0)
        // Pintasan lama yang dinonaktifkan Hapus jejak dihidupkan lagi; menyematkan id nonaktif ditolak sistem.
        runCatching { ShortcutManagerCompat.enableShortcuts(app, listOf(info)) }
        return runCatching {
            ShortcutManagerCompat.requestPinShortcut(app, info, null)
        }.getOrElse {
            Log.w(TAG_LOG, "sematkan gagal", it)
            false
        }
    }

    /** Dokumen dibuka lewat jalur mana pun: peluncur belajar urutan pintasan dari sini. */
    fun laporDibuka(dok: DokLuar, gambar: Bitmap?) {
        val id = id(dok.uri)
        runCatching {
            val tersemat = ShortcutManagerCompat.getShortcuts(app, ShortcutManagerCompat.FLAG_MATCH_PINNED).firstOrNull { it.id == id }
            if (tersemat != null && !tersemat.isEnabled) ShortcutManagerCompat.enableShortcuts(app, listOf(bangun(Bahasa.konteks(app), dok, gambar, 0)))
            ShortcutManagerCompat.reportShortcutUsed(app, id)
        }
    }

    /** Pindai/Cari dipakai dari dalam app. */
    fun laporAksi(id: String) {
        runCatching { ShortcutManagerCompat.reportShortcutUsed(app, id) }
    }

    /**
     * Hapus jejak: dokumen tak lagi muncul di menu ikon, dan pintasan yang disematkan dinonaktifkan
     * (izin bacanya sudah dilepas). Membuka dokumen itu lagi dari app menghidupkannya kembali.
     */
    fun hapusSemua() {
        terpasang = null
        runCatching {
            ShortcutManagerCompat.removeAllDynamicShortcuts(app)
            val dok = ShortcutManagerCompat.getShortcuts(app, ShortcutManagerCompat.FLAG_MATCH_PINNED).map { it.id }.filter { it.startsWith(AWALAN) }
            if (dok.isNotEmpty()) ShortcutManagerCompat.disableShortcuts(app, dok, Bahasa.konteks(app).getString(R.string.pintasan_nonaktif))
        }
    }

    private fun bangun(k: Context, dok: DokLuar, gambar: Bitmap?, peringkat: Int): ShortcutInfoCompat {
        val label = dok.nama.removeSuffix(".pdf").removeSuffix(".PDF").ifBlank { dok.nama }
        return ShortcutInfoCompat.Builder(app, id(dok.uri))
            .setShortLabel(label)
            .setLongLabel(label)
            .setDisabledMessage(k.getString(R.string.pintasan_nonaktif))
            .setIcon(IconCompat.createWithAdaptiveBitmap(ikon(gambar, dok.bersandi)))
            .setIntent(MainActivity.intentBuka(app, Uri.parse(dok.uri)))
            .setRank(peringkat)
            .setLongLived(true)
            .build()
    }

    companion object {
        const val PINDAI = "pindai"
        const val CARI = "cari"
        private const val AWALAN = "dok:"
        private const val JUMLAH_DINAMIS = 2
        private const val TAG_LOG = "LarkPintasan"

        /** Id tetap per dokumen: pintasan dinamis dan yang disematkan untuk dokumen yang sama menyatu. */
        fun id(uri: String): String =
            AWALAN + MessageDigest.getInstance("SHA-256").digest(uri.toByteArray()).take(12).joinToString("") { "%02x".format(it) }

        /**
         * Ikon adaptif 108 dp (sisi 216 px): kertas halaman pertama di tengah zona aman 66%, di atas latar
         * hangat. Tanpa sampul (atau PDF berpassword: halamannya tak boleh tampil di layar utama)
         * = kertas bergaris, dengan gembok bila berpassword.
         */
        fun ikon(gambar: Bitmap?, bersandi: Boolean): Bitmap {
            val s = 216
            val hasil = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            val c = Canvas(hasil)
            c.drawColor(Color.rgb(0x0A, 0x57, 0xC2))
            val tinggi = s * 0.52f
            val lebar = tinggi * 0.75f
            val kiri = (s - lebar) / 2
            val atas = (s - tinggi) / 2
            val kertas = RectF(kiri, atas, kiri + lebar, atas + tinggi)
            val sudut = lebar * 0.06f
            val cat = Paint(Paint.ANTI_ALIAS_FLAG)
            cat.color = Color.argb(70, 0, 0, 0)
            c.drawRoundRect(RectF(kertas.left, kertas.top + 4f, kertas.right, kertas.bottom + 4f), sudut, sudut, cat)
            if (gambar != null && !bersandi) {
                val skala = maxOf(lebar / gambar.width, tinggi / gambar.height)
                val m = Matrix().apply {
                    setScale(skala, skala)
                    postTranslate(kiri + (lebar - gambar.width * skala) / 2, atas)
                }
                cat.color = Color.WHITE
                cat.shader = BitmapShader(gambar, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(m) }
                c.drawRoundRect(kertas, sudut, sudut, cat)
                cat.shader = null
            } else {
                gambarKertasKosong(c, kertas, sudut, bersandi)
            }
            return hasil
        }

        /** Kertas bergaris (seperti sampul yang belum dirender di Beranda), dengan gembok bila berpassword. */
        fun gambarKertasKosong(c: Canvas, kertas: RectF, sudut: Float, bersandi: Boolean) {
            val cat = Paint(Paint.ANTI_ALIAS_FLAG)
            cat.color = Color.rgb(0xFA, 0xFB, 0xFD)
            c.drawRoundRect(kertas, sudut, sudut, cat)
            val l = kertas.width()
            val tepi = l / 8
            var y = kertas.top + tepi
            if (bersandi) {
                // Gembok di tengah kertas, tanpa garis isi.
                cat.color = Color.rgb(0x85, 0x91, 0xA6)
                cat.style = Paint.Style.STROKE
                cat.strokeWidth = l * 0.045f
                cat.strokeCap = Paint.Cap.ROUND
                val cx = kertas.centerX()
                val cy = kertas.centerY()
                val badan = RectF(cx - l * 0.2f, cy - l * 0.04f, cx + l * 0.2f, cy + l * 0.24f)
                c.drawRoundRect(badan, l * 0.04f, l * 0.04f, cat)
                c.drawArc(RectF(cx - l * 0.12f, cy - l * 0.24f, cx + l * 0.12f, cy + l * 0.02f), 180f, 180f, false, cat)
                return
            }
            cat.color = Color.rgb(0x0F, 0x1D, 0x36)
            c.drawRect(kertas.left + tepi, y, kertas.left + tepi + l / 2, y + l / 12, cat)
            y += l / 12 + l / 14
            cat.color = Color.rgb(0xDA, 0xE2, 0xED)
            repeat(3) {
                c.drawRect(kertas.left + tepi, y, kertas.right - tepi, y + l / 22, cat)
                y += l / 22 + l / 14
            }
        }

    }
}

/** Dokumen untuk widget dan pintasan: hanya yang bisa dibuka lagi kapan saja (izin bacanya tetap). */
data class DokLuar(
    val uri: String,
    val nama: String,
    val halaman: Int,
    val jumlahHalaman: Int,
    val bersandi: Boolean,
) {
    companion object {
        fun dari(daftar: List<Entri>, jumlah: Int): List<DokLuar> =
            daftar.asSequence().filter { it.tetap }.take(jumlah).map { DokLuar(it.uri, it.nama, it.halaman, it.jumlahHalaman, it.bersandi) }.toList()
    }
}
