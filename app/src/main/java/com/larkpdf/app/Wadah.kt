package com.larkpdf.app

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.larkpdf.app.data.Donasi
import com.larkpdf.app.data.RepoTerbaru
import com.larkpdf.app.data.SemuaPdf
import com.larkpdf.app.data.Sampul
import com.larkpdf.app.data.Setelan
import com.larkpdf.engine.LarkEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import java.io.File

/** Wadah dependensi app (DI manual, sama dengan Lark Audio). Dibuat malas: proses mesin tak pernah menyentuhnya. */
class Wadah(private val app: Context) {
    /** Lingkup seumur app untuk kerja yang tak boleh ikut batal saat layar ditutup (simpan posisi, tutup dokumen). */
    val lingkup = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val engine = LarkEngine(app)
    val setelan = Setelan(app)
    val terbaru = RepoTerbaru(app)
    val sampul = Sampul(app, engine)
    val semuaPdf = SemuaPdf(app)

    /** Baru tersambung ke Play saat lembar Dukung dibuka. */
    val donasi by lazy { Donasi(app) }

    /** Hapus jejak: daftar Terbaru, Favorit, izin baca tersimpan, sampul, dan salinan sementara. */
    suspend fun hapusJejak() {
        val daftar = terbaru.daftar.value
        terbaru.hapusSemua()
        withContext(Dispatchers.IO) {
            daftar.filter { it.tetap }.forEach { entri ->
                runCatching { app.contentResolver.releasePersistableUriPermission(Uri.parse(entri.uri), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            }
            sampul.hapusSemua()
            File(app.cacheDir, "masuk").deleteRecursively()
            File(app.cacheDir, "bagikan").deleteRecursively()
        }
    }
}

class LarkApp : Application() {
    val wadah by lazy { Wadah(this) }
}
