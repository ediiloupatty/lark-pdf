package com.larkpdf.app.data

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale

/**
 * Terjemahan dan pengenal bahasa di perangkat (ML Kit). Teks tak pernah
 * dikirim ke server; hanya model bahasa (±30 MB per bahasa) yang diunduh
 * sekali saat bahasa itu pertama dipakai.
 */
class Penerjemah {
    private val pengenal by lazy {
        LanguageIdentification.getClient(LanguageIdentificationOptions.Builder().setConfidenceThreshold(0.4f).build())
    }
    private val kunci = Mutex()
    private var penerjemah: Translator? = null
    private var pasangan: Pair<String, String>? = null

    /** Semua bahasa terjemahan (kode ML Kit, mis. "id", "en"). */
    val semuaBahasa: List<String> by lazy { TranslateLanguage.getAllLanguages() }

    /** Kode bahasa [teks] bila dikenali dan bisa diterjemahkan, selain itu null. */
    suspend fun kenali(teks: String): String? {
        val contoh = teks.take(CONTOH)
        if (contoh.count { it.isLetter() } < 12) return null
        val tag = runCatching { pengenal.identifyLanguage(contoh).tunggu() }.getOrNull() ?: return null
        return if (tag == "und") null else kode(tag)
    }

    /** Kode ML Kit untuk tag BCP-47 ("id-ID", "in" → "id"); null bila tak didukung. */
    fun kode(tag: String): String? {
        val dasar = when (val b = tag.substringBefore('-').substringBefore('_').lowercase(Locale.ROOT)) {
            "in" -> "id"
            "iw" -> "he"
            "ji" -> "yi"
            else -> b
        }
        return dasar.takeIf { it in semuaBahasa }
    }

    /** Model bahasa [kode] sudah ada di perangkat (Inggris selalu ada). */
    suspend fun adaModel(kode: String): Boolean = kode == TranslateLanguage.ENGLISH ||
        runCatching { RemoteModelManager.getInstance().isModelDownloaded(TranslateRemoteModel.Builder(kode).build()).tunggu() }.getOrDefault(false)

    /**
     * Terjemahkan tiap teks [dari] → [ke]. [onUnduh] dipanggil sekali bila model
     * bahasa perlu diunduh dulu. Melempar bila model gagal diunduh atau terjemahan gagal.
     */
    suspend fun terjemahkan(teks: List<String>, dari: String, ke: String, onUnduh: () -> Unit = {}): List<String> {
        if (dari == ke) return teks
        return kunci.withLock {
            val t = siapkan(dari, ke, onUnduh)
            teks.map { if (it.isBlank()) it else t.translate(it).tunggu() }
        }
    }

    private suspend fun siapkan(dari: String, ke: String, onUnduh: () -> Unit): Translator {
        val lama = penerjemah
        if (lama != null && pasangan == dari to ke) return lama
        lama?.close()
        penerjemah = null
        pasangan = null
        val t = Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(dari).setTargetLanguage(ke).build())
        try {
            if (!adaModel(dari) || !adaModel(ke)) onUnduh()
            t.downloadModelIfNeeded(DownloadConditions.Builder().build()).tunggu()
        } catch (e: Throwable) {
            t.close()
            throw e
        }
        penerjemah = t
        pasangan = dari to ke
        return t
    }

    private companion object {
        /** Cukup untuk mengenali bahasa; teks lebih panjang hanya memperlambat. */
        const val CONTOH = 1500
    }
}

/** Nama bahasa dalam bahasa tampilan, huruf awal kapital ("id" → "Indonesia"). */
fun namaBahasa(kode: String, tampil: Locale = Locale.getDefault()): String =
    Locale.forLanguageTag(kode).getDisplayName(tampil).replaceFirstChar { it.titlecase(tampil) }
