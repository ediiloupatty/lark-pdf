package com.larkpdf.terjemah

import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.common.sdkinternal.MlKitContext
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.larkpdf.app.terjemah.ITerjemah

/**
 * Terjemahan di perangkat (ML Kit) untuk app, lewat [ITerjemah]. Hidup di proses :terjemah selama
 * app terikat; app melepasnya sesudah diam sebentar, jadi model bahasa tak menetap di memori.
 */
class LayananTerjemah : Service() {
    private val kunci = Any()
    private var penerjemah: Translator? = null
    private var pasangan: Pair<String, String>? = null

    override fun onCreate() {
        super.onCreate()
        // MlKitInitProvider hanya jalan di proses utama. Di sini ML Kit disiapkan sendiri, setelah kelas
        // modul ini termuat, jadi registrar terjemahannya ikut ditemukan.
        MlKitContext.initializeIfNeeded(applicationContext)
    }

    private val pengikat = object : ITerjemah.Stub() {
        override fun adaModel(kode: String): Boolean = kode == TranslateLanguage.ENGLISH ||
            runCatching { tunggu(RemoteModelManager.getInstance().isModelDownloaded(TranslateRemoteModel.Builder(kode).build())) }
                .getOrDefault(false)

        override fun siapkan(dari: String, ke: String) {
            jaga { synchronized(kunci) { siapkanPasangan(dari, ke) } }
        }

        override fun terjemahkan(dari: String, ke: String, teks: Array<String>): Array<String> = jaga {
            synchronized(kunci) {
                val t = siapkanPasangan(dari, ke)
                Array(teks.size) { i -> if (teks[i].isBlank()) teks[i] else tunggu(t.translate(teks[i])) }
            }
        }
    }

    override fun onBind(intent: Intent): IBinder = pengikat

    override fun onDestroy() {
        synchronized(kunci) {
            penerjemah?.close()
            penerjemah = null
            pasangan = null
        }
        super.onDestroy()
    }

    private fun siapkanPasangan(dari: String, ke: String): Translator {
        val lama = penerjemah
        if (lama != null && pasangan == dari to ke) return lama
        lama?.close()
        penerjemah = null
        pasangan = null
        val t = Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(dari).setTargetLanguage(ke).build())
        try {
            tunggu(t.downloadModelIfNeeded(DownloadConditions.Builder().build()))
        } catch (e: Throwable) {
            t.close()
            throw e
        }
        penerjemah = t
        pasangan = dari to ke
        return t
    }

    private fun <T> tunggu(tugas: Task<T>): T = Tasks.await(tugas)

    /** Hanya beberapa jenis galat yang bisa menyeberang binder; sisanya dibungkus IllegalStateException. */
    private inline fun <T> jaga(blok: () -> T): T = try {
        blok()
    } catch (e: Exception) {
        val akar = e.cause ?: e
        throw IllegalStateException("${akar.javaClass.simpleName}: ${akar.message}")
    }
}
