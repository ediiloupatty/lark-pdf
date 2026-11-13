package com.larkpdf.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.util.Log
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.LayoutRes
import com.larkpdf.app.LarkApp
import com.larkpdf.app.MainActivity
import com.larkpdf.app.R
import com.larkpdf.app.data.Bahasa
import com.larkpdf.app.data.DokLuar
import com.larkpdf.app.data.Pintasan
import com.larkpdf.app.data.Sampul
import com.larkpdf.app.data.Setelan
import com.larkpdf.app.data.Tema
import com.larkpdf.app.data.bacaTerbaru
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Widget layar utama "Lanjutkan membaca": dokumen terakhir di posisi bacanya (sampul, halaman,
 * kemajuan), lalu Pindai, Cari, Buka berkas, dan dokumen terbaru lain bila widget cukup besar.
 *
 * Satu widget, sembilan bentuk menurut ukurannya. Android 12+: semua bentuk dikirim sekaligus
 * dan peluncur memilih sendiri saat widget diubah ukurannya (tanpa membangunkan app). Android 9–11:
 * bentuk dipilih dari ukuran yang dikabarkan peluncur (tegak dan mendatar).
 *
 * Privasi: sampul PDF berpassword tak pernah tampil di layar utama, walau password-nya diingat.
 */
object Widget {
    /** Dokumen terbanyak yang tampil: satu Lanjutkan + empat baris. */
    const val JUMLAH_DOK = 5

    /** Lebar sampul (px) untuk widget dan ikon pintasan: satu render per dokumen dipakai bersama. */
    const val LEBAR_SAMPUL = 180
    private const val LEBAR_BARIS = 80
    private const val TAG_LOG = "LarkWidget"

    /**
     * Bentuk dan ukuran minimumnya (dp). Peluncur memakai bentuk yang muat dan paling dekat
     * dengan ukuran widget; [pilih] meniru aturan yang sama untuk Android 9–11.
     */
    private enum class Bentuk(val lebar: Float, val tinggi: Float, @LayoutRes val layout: Int, val aksi: Boolean = false, val baris: Int = -1) {
        BARIS(110f, 40f, R.layout.widget_baris),
        BARIS_AKSI(250f, 40f, R.layout.widget_baris, aksi = true),
        SEDANG(180f, 110f, R.layout.widget_sedang),
        SEDANG_AKSI(240f, 110f, R.layout.widget_sedang, aksi = true),
        KOTAK(110f, 170f, R.layout.widget_kotak),
        BESAR(240f, 170f, R.layout.widget_besar, aksi = true, baris = 0),
        BESAR_1(240f, 230f, R.layout.widget_besar, aksi = true, baris = 1),
        BESAR_3(240f, 320f, R.layout.widget_besar, aksi = true, baris = 3),
        BESAR_4(240f, 366f, R.layout.widget_besar, aksi = true, baris = 4),
    }

    /** Warna tema Gelap/Terang yang dipaksa di Setelan. Tema Sistem = warna layout (values / values-night). */
    private class Palet(
        val latar: Int,
        val tombol: Int,
        val kemajuan: Int,
        val teks: Int,
        val teks2: Int,
        val aksenTeks: Int,
        val ikon: Int,
        val garis: Int,
    )

    private val GELAP = Palet(
        R.drawable.widget_latar_gelap, R.drawable.widget_tombol_gelap, R.id.w_kemajuan_gelap,
        0xFFEEF3FA.toInt(), 0xFFA3B0C4.toInt(), 0xFF5AA2FF.toInt(), 0xFFEEF3FA.toInt(), 0x14FFFFFF,
    )
    private val TERANG = Palet(
        R.drawable.widget_latar_terang, R.drawable.widget_tombol_terang, R.id.w_kemajuan_terang,
        0xFF0F1D36.toInt(), 0xFF56627A.toInt(), 0xFF0A57C2.toInt(), 0xFF0F1D36.toInt(), 0x140F1D36,
    )

    private val BARIS_ID = listOf(
        Triple(R.id.r1, R.id.r1_sampul, R.id.r1_nama) to R.id.r1_sub,
        Triple(R.id.r2, R.id.r2_sampul, R.id.r2_nama) to R.id.r2_sub,
        Triple(R.id.r3, R.id.r3_sampul, R.id.r3_nama) to R.id.r3_sub,
        Triple(R.id.r4, R.id.r4_sampul, R.id.r4_nama) to R.id.r4_sub,
    )

    private class Isi(
        val dok: List<DokLuar>,
        /** Sampul siap tempel (sudah dipotong 3:4 dan disudutkan); null = kertas kosong bawaan layout. */
        val sampulUtama: Bitmap?,
        val sampulBaris: List<Bitmap?>,
        val palet: Palet?,
    )

    /**
     * Widget dibangunkan sistem (dipasang, HP menyala ulang, bahasa sistem berganti). Proses yang UI-nya
     * belum pernah dibuka cukup membaca berkas: sampul diambil dari cache, mesin PDF tak dihidupkan.
     */
    fun segarkan(context: Context, hasil: BroadcastReceiver.PendingResult? = null) {
        val app = context.applicationContext as LarkApp
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val wadah = app.wadahJikaAda()
                if (wadah != null) {
                    wadah.perbaruiWidget()
                } else {
                    perbarui(app, DokLuar.dari(bacaTerbaru(app), JUMLAH_DOK), Setelan(app).tema.first()) { uri, lebar ->
                        Sampul.dariCache(app, uri, lebar)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG_LOG, "widget gagal diperbarui", e)
            } finally {
                hasil?.finish()
            }
        }
    }

    /** Tulis ulang semua widget yang terpasang. [sampul] = (uri, lebar px) → halaman pertama. */
    suspend fun perbarui(context: Context, dok: List<DokLuar>, tema: Tema, sampul: suspend (String, Int) -> Bitmap?) {
        val manager = AppWidgetManager.getInstance(context) ?: return
        val ids = manager.getAppWidgetIds(ComponentName(context, WidgetLark::class.java))
        if (ids.isEmpty()) return
        val k = Bahasa.konteks(context)
        val gambar = dok.map { d -> if (d.bersandi) null else runCatching { sampul(d.uri, LEBAR_SAMPUL) }.getOrNull() }
        val isi = Isi(
            dok = dok,
            sampulUtama = dok.firstOrNull()?.let { d -> siapkanSampul(gambar[0], d.bersandi, LEBAR_SAMPUL, sudutDp = 4f, lebarDp = 60f) },
            sampulBaris = dok.drop(1).mapIndexed { i, d -> siapkanSampul(gambar[i + 1], d.bersandi, LEBAR_BARIS, sudutDp = 3f, lebarDp = 24f) },
            palet = when (tema) {
                Tema.SISTEM -> null
                Tema.GELAP -> GELAP
                Tema.TERANG -> TERANG
            },
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Gambar yang sama dipakai semua bentuk: tersimpan sekali dalam satu kiriman.
            val semua = Bentuk.entries.associate { SizeF(it.lebar, it.tinggi) to bangun(k, it, isi) }
            manager.updateAppWidget(ids, RemoteViews(semua))
        } else {
            for (id in ids) {
                val o = manager.getAppWidgetOptions(id)
                val minL = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
                val maksL = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
                val minT = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
                val maksT = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
                // Tegak: lebar terkecil × tinggi terbesar; mendatar: lebar terbesar × tinggi terkecil.
                val tegak = pilih(minL.toFloat(), maksT.toFloat())
                val datar = pilih(maksL.toFloat(), minT.toFloat())
                val views = if (tegak == datar) bangun(k, tegak, isi) else RemoteViews(bangun(k, datar, isi), bangun(k, tegak, isi))
                manager.updateAppWidget(id, views)
            }
        }
    }

    /** Ukuran tak dikabarkan (0) = bentuk bawaan 4×2. */
    private fun pilih(lebar: Float, tinggi: Float): Bentuk {
        if (lebar <= 0f || tinggi <= 0f) return Bentuk.SEDANG_AKSI
        val muat = Bentuk.entries.filter { it.lebar <= lebar && it.tinggi <= tinggi }
        if (muat.isEmpty()) return Bentuk.BARIS
        return muat.minBy { (lebar - it.lebar) * (lebar - it.lebar) + (tinggi - it.tinggi) * (tinggi - it.tinggi) }
    }

    private fun bangun(k: Context, b: Bentuk, isi: Isi): RemoteViews {
        val v = RemoteViews(k.packageName, b.layout)
        val besar = b.layout == R.layout.widget_besar
        val berlabel = b.layout != R.layout.widget_baris
        val utama = isi.dok.firstOrNull()
        v.setOnClickPendingIntent(android.R.id.background, intentApp(k))

        if (utama == null) {
            v.setViewVisibility(R.id.w_isi, View.GONE)
            v.setViewVisibility(R.id.w_kosong, View.VISIBLE)
            // Teks layout diterjemahkan peluncur dengan bahasa sistem: ditulis ulang dengan bahasa app.
            if (besar) {
                v.setTextViewText(R.id.w_kosong, k.getString(R.string.belum_ada_pdf))
            } else {
                v.setTextViewText(R.id.w_kosong_judul, k.getString(R.string.app_name))
                v.setTextViewText(R.id.w_kosong_sub, k.getString(R.string.belum_ada_pdf))
            }
        } else {
            v.setViewVisibility(R.id.w_isi, View.VISIBLE)
            v.setViewVisibility(R.id.w_kosong, View.GONE)
            val nama = namaTampil(utama.nama)
            val sub = halaman(k, utama)
            v.setTextViewText(R.id.w_nama, nama)
            v.setTextViewText(R.id.w_sub, sub)
            v.setViewVisibility(R.id.w_sub, if (sub.isEmpty()) View.GONE else View.VISIBLE)
            val label = k.getString(R.string.lanjutkan)
            if (berlabel) v.setTextViewText(R.id.w_label, label.uppercase(k.resources.configuration.locales[0]))
            if (isi.sampulUtama != null) v.setImageViewBitmap(R.id.w_sampul, isi.sampulUtama) else v.setImageViewResource(R.id.w_sampul, R.drawable.widget_kertas)
            pasangKemajuan(v, utama, isi.palet)
            v.setOnClickPendingIntent(R.id.w_isi, intentBuka(k, utama))
            v.setContentDescription(R.id.w_isi, listOf(label, nama, sub).filter { it.isNotEmpty() }.joinToString(", "))
        }

        if (b.aksi) {
            if (!besar) v.setViewVisibility(R.id.w_aksi, View.VISIBLE)
            v.setOnClickPendingIntent(R.id.w_pindai, intentAksi(k, MainActivity.AKSI_PINDAI, 1))
            v.setOnClickPendingIntent(R.id.w_cari, intentAksi(k, MainActivity.AKSI_CARI, 2))
            v.setContentDescription(R.id.w_pindai, k.getString(R.string.alat_pindai))
            v.setContentDescription(R.id.w_cari, k.getString(R.string.cari_petunjuk))
            if (besar) {
                v.setOnClickPendingIntent(R.id.w_buka, intentAksi(k, MainActivity.AKSI_BUKA_BERKAS, 3))
                v.setContentDescription(R.id.w_buka, k.getString(R.string.buka_berkas))
            }
        }

        if (besar) {
            v.setTextViewText(R.id.w_merek, k.getString(R.string.app_name))
            val lain = isi.dok.drop(1).take(maxOf(0, b.baris))
            v.setViewVisibility(R.id.w_garis, if (lain.isEmpty()) View.GONE else View.VISIBLE)
            BARIS_ID.forEachIndexed { i, (idBaris, idSub) ->
                val (baris, sampul, nama) = idBaris
                val d = lain.getOrNull(i)
                if (d == null) {
                    v.setViewVisibility(baris, View.GONE)
                    return@forEachIndexed
                }
                v.setViewVisibility(baris, View.VISIBLE)
                val n = namaTampil(d.nama)
                val s = halaman(k, d)
                v.setTextViewText(nama, n)
                v.setTextViewText(idSub, s)
                v.setViewVisibility(idSub, if (s.isEmpty()) View.GONE else View.VISIBLE)
                val g = isi.sampulBaris.getOrNull(i)
                if (g != null) v.setImageViewBitmap(sampul, g) else v.setImageViewResource(sampul, R.drawable.widget_kertas)
                v.setOnClickPendingIntent(baris, intentBuka(k, d))
                v.setContentDescription(baris, listOf(n, s).filter { it.isNotEmpty() }.joinToString(", "))
            }
        }

        isi.palet?.let { terapkanPalet(v, b, it) }
        return v
    }

    private fun pasangKemajuan(v: RemoteViews, d: DokLuar, p: Palet?) {
        val tampil = p?.kemajuan ?: R.id.w_kemajuan
        for (id in intArrayOf(R.id.w_kemajuan, R.id.w_kemajuan_gelap, R.id.w_kemajuan_terang)) {
            v.setViewVisibility(id, if (id == tampil && d.jumlahHalaman > 0) View.VISIBLE else View.GONE)
        }
        if (d.jumlahHalaman > 0) {
            val nilai = ((d.halaman + 1) * 1000L / d.jumlahHalaman).toInt().coerceIn(0, 1000)
            v.setProgressBar(tampil, 1000, nilai, false)
        }
    }

    /** Hanya id yang memang ada di layout [b] yang disentuh: id asing membuat widget gagal tampil. */
    private fun terapkanPalet(v: RemoteViews, b: Bentuk, p: Palet) {
        v.setInt(android.R.id.background, "setBackgroundResource", p.latar)
        val teks = mutableListOf(R.id.w_nama)
        val teks2 = mutableListOf(R.id.w_sub)
        val tombol = mutableListOf<Int>()
        when (b.layout) {
            R.layout.widget_besar -> {
                teks += listOf(R.id.w_merek, R.id.r1_nama, R.id.r2_nama, R.id.r3_nama, R.id.r4_nama)
                teks2 += listOf(R.id.w_kosong, R.id.r1_sub, R.id.r2_sub, R.id.r3_sub, R.id.r4_sub)
                tombol += listOf(R.id.w_cari, R.id.w_buka)
                v.setInt(R.id.w_garis, "setBackgroundColor", p.garis)
            }
            else -> {
                teks += R.id.w_kosong_judul
                teks2 += R.id.w_kosong_sub
                // Widget kotak tak punya tombol.
                if (b.layout != R.layout.widget_kotak) tombol += R.id.w_cari
            }
        }
        if (b.layout != R.layout.widget_baris) v.setTextColor(R.id.w_label, p.aksenTeks)
        teks.forEach { v.setTextColor(it, p.teks) }
        teks2.forEach { v.setTextColor(it, p.teks2) }
        tombol.forEach {
            v.setInt(it, "setBackgroundResource", p.tombol)
            v.setInt(it, "setColorFilter", p.ikon)
        }
    }

    private fun namaTampil(nama: String): String = nama.removeSuffix(".pdf").removeSuffix(".PDF").ifBlank { nama }

    private fun halaman(k: Context, d: DokLuar): String =
        if (d.jumlahHalaman > 0) k.getString(R.string.halaman_dari, d.halaman + 1, d.jumlahHalaman) else ""

    /**
     * Sampul 3:4 (bagian atas halaman, seperti Beranda) bersudut membulat, selebar [lebarPx].
     * Berpassword = kertas bergembok; tanpa sampul = null (kertas bawaan layout).
     */
    private fun siapkanSampul(sumber: Bitmap?, bersandi: Boolean, lebarPx: Int, sudutDp: Float, lebarDp: Float): Bitmap? {
        if (sumber == null && !bersandi) return null
        val lebar = lebarPx.toFloat()
        val tinggi = lebar * 4f / 3f
        val hasil = Bitmap.createBitmap(lebarPx, tinggi.toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(hasil)
        val kotak = RectF(0f, 0f, lebar, tinggi)
        val sudut = lebar * sudutDp / lebarDp
        if (bersandi || sumber == null) {
            Pintasan.gambarKertasKosong(c, kotak, sudut, bersandi = true)
            return hasil
        }
        val skala = maxOf(lebar / sumber.width, tinggi / sumber.height)
        val m = Matrix().apply {
            setScale(skala, skala)
            postTranslate((lebar - sumber.width * skala) / 2, 0f)
        }
        val cat = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        cat.shader = BitmapShader(sumber, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(m) }
        c.drawRoundRect(kotak, sudut, sudut, cat)
        return hasil
    }

    private fun intentApp(k: Context): PendingIntent {
        val i = Intent(k, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return PendingIntent.getActivity(k, 0, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun intentAksi(k: Context, aksi: String, kode: Int): PendingIntent =
        PendingIntent.getActivity(k, kode, MainActivity.intentAksi(k, aksi), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    /** Dibedakan oleh URI-nya, jadi tiap dokumen punya PendingIntent sendiri. */
    private fun intentBuka(k: Context, d: DokLuar): PendingIntent =
        PendingIntent.getActivity(k, 10, MainActivity.intentBuka(k, Uri.parse(d.uri)), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
}
