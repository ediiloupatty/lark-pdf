package com.larkpdf.app.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.RemoteException
import android.util.Log
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import com.larkpdf.app.terjemah.ITerjemah
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Terjemahan dan pengenal bahasa di perangkat (ML Kit). Teks tak pernah dikirim ke server; hanya
 * model bahasa (±30 MB per bahasa) yang diunduh sekali saat bahasa itu pertama dipakai.
 *
 * Pengenal bahasa lewat Google Play services. Terjemahan ada di modul on-demand [ModulTerjemah]:
 * diunduh bersama model bahasa pertama, lalu berjalan di proses :terjemah yang dilepas saat diam
 * [LEPAS_MS], jadi model bahasa tak ikut memakan memori selama membaca.
 */
class Penerjemah(context: Context) {
    private val app = context.applicationContext
    private val pengenal by lazy {
        LanguageIdentification.getClient(LanguageIdentificationOptions.Builder().setConfidenceThreshold(0.4f).build())
    }
    private val kunci = Mutex()
    private val lingkup = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile private var layanan: ITerjemah? = null
    private var koneksi: ServiceConnection? = null
    private var lepasNanti: Job? = null
    private var modelPengenalDiminta = false

    /** Semua bahasa terjemahan (kode ML Kit, mis. "id", "en"). */
    val semuaBahasa: List<String> get() = BAHASA

    /** Kode bahasa [teks] bila dikenali dan bisa diterjemahkan, selain itu null. */
    suspend fun kenali(teks: String): String? {
        val contoh = teks.take(CONTOH)
        if (contoh.count { it.isLetter() } < 12) return null
        val hasil = runCatching { pengenal.identifyLanguage(contoh).tunggu() }
        val tag = hasil.getOrElse {
            // Model "langid" belum diunduh Play services (biasanya sudah sejak app dipasang dari Play):
            // minta sekali, lalu coba lagi bila siap dalam beberapa detik.
            Log.i(TAG, "pengenal bahasa belum siap: ${it.message}")
            if (!pastikanModelPengenal()) return null
            runCatching { pengenal.identifyLanguage(contoh).tunggu() }.getOrNull() ?: return null
        }
        return if (tag == "und") null else kode(tag)
    }

    private suspend fun pastikanModelPengenal(): Boolean {
        if (modelPengenalDiminta) return false
        modelPengenalDiminta = true
        return runCatching {
            val klien = ModuleInstall.getClient(app)
            val r = klien.installModules(ModuleInstallRequest.newBuilder().addApi(pengenal).build()).tunggu()
            if (!r.areModulesAlreadyInstalled()) {
                // Unduhan berjalan di Play services; beri waktu singkat sebelum menyerah untuk kali ini.
                repeat(8) {
                    delay(750)
                    if (klien.areModulesAvailable(pengenal).tunggu().areModulesAvailable()) return@runCatching true
                }
                return@runCatching false
            }
            true
        }.getOrDefault(false).also { if (it) modelPengenalDiminta = false }
    }

    /** Kode ML Kit untuk tag BCP-47 ("id-ID", "in" → "id"); null bila tak didukung. */
    fun kode(tag: String): String? {
        val dasar = when (val b = tag.substringBefore('-').substringBefore('_').lowercase(Locale.ROOT)) {
            "in" -> "id"
            "iw" -> "he"
            "ji" -> "yi"
            else -> b
        }
        return dasar.takeIf { it in BAHASA }
    }

    /**
     * Terjemahkan tiap teks [dari] → [ke]. [onUnduh] dipanggil sekali bila modul terjemah atau model
     * bahasa perlu diunduh dulu. Melempar bila unduhan gagal atau terjemahan gagal.
     */
    suspend fun terjemahkan(teks: List<String>, dari: String, ke: String, onUnduh: () -> Unit = {}): List<String> {
        if (dari == ke) return teks
        return kunci.withLock {
            lepasNanti?.cancel()
            try {
                var sudahDikabari = false
                if (!ModulTerjemah.terpasang(app)) {
                    onUnduh()
                    sudahDikabari = true
                    ModulTerjemah.pasang(app)
                }
                val perluModel = panggil { !it.adaModel(dari) || !it.adaModel(ke) }
                if (perluModel && !sudahDikabari) onUnduh()
                panggil { it.siapkan(dari, ke) }
                val hasil = ArrayList<String>(teks.size)
                for (bagian in kelompok(teks)) hasil += panggil { it.terjemahkan(dari, ke, bagian.toTypedArray()) }
                hasil
            } finally {
                lepasNanti = lingkup.launch {
                    delay(LEPAS_MS)
                    kunci.withLock { lepas() }
                }
            }
        }
    }

    /** Panggilan ke proses :terjemah; bila proses itu sempat dihentikan sistem, disambung ulang sekali. */
    private suspend fun <T> panggil(blok: (ITerjemah) -> T): T {
        repeat(2) { coba ->
            val l = sambung()
            try {
                return withContext(Dispatchers.IO) { blok(l) }
            } catch (e: RemoteException) {
                layanan = null
                if (coba == 1) throw IllegalStateException("proses terjemah berhenti", e)
            }
        }
        error("tak tercapai")
    }

    private suspend fun sambung(): ITerjemah {
        layanan?.takeIf { it.asBinder().isBinderAlive }?.let { return it }
        koneksi?.let { runCatching { app.unbindService(it) } }
        koneksi = null
        return suspendCancellableCoroutine { k ->
            val baru = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName, service: IBinder) {
                    val l = ITerjemah.Stub.asInterface(service)
                    layanan = l
                    if (k.isActive) k.resume(l)
                }

                override fun onServiceDisconnected(name: ComponentName) {
                    layanan = null
                }

                override fun onBindingDied(name: ComponentName) {
                    layanan = null
                    if (k.isActive) k.resumeWithException(IllegalStateException("proses terjemah mati"))
                }

                override fun onNullBinding(name: ComponentName) {
                    if (k.isActive) k.resumeWithException(IllegalStateException("layanan terjemah kosong"))
                }
            }
            koneksi = baru
            val niat = Intent().setClassName(app, ModulTerjemah.KELAS_LAYANAN)
            if (!app.bindService(niat, baru, Context.BIND_AUTO_CREATE)) {
                koneksi = null
                runCatching { app.unbindService(baru) }
                k.resumeWithException(IllegalStateException("layanan terjemah tak bisa diikat"))
            }
        }
    }

    /** Proses :terjemah dihentikan; model bahasa ikut lepas dari memori. */
    private fun lepas() {
        koneksi?.let { runCatching { app.unbindService(it) } }
        koneksi = null
        layanan = null
    }

    private companion object {
        const val TAG = "LarkTerjemah"

        /** Cukup untuk mengenali bahasa; teks lebih panjang hanya memperlambat. */
        const val CONTOH = 1500

        /** Proses terjemah dilepas setelah diam selama ini. */
        const val LEPAS_MS = 90_000L

        /** Batas karakter per panggilan binder (transaksi binder maks 1 MB, UTF-16). */
        const val MAKS_KARAKTER = 60_000

        /** TranslateLanguage.getAllLanguages() ML Kit Translate 17.0.3 (diurutkan). Naik versi = cek ulang. */
        val BAHASA = listOf(
            "af", "ar", "be", "bg", "bn", "ca", "cs", "cy", "da", "de", "el", "en", "eo", "es", "et", "fa",
            "fi", "fr", "ga", "gl", "gu", "he", "hi", "hr", "ht", "hu", "id", "is", "it", "ja", "ka", "kn",
            "ko", "lt", "lv", "mk", "mr", "ms", "mt", "nl", "no", "pl", "pt", "ro", "ru", "sk", "sl", "sq",
            "sv", "sw", "ta", "te", "th", "tl", "tr", "uk", "ur", "vi", "zh",
        )

        fun kelompok(teks: List<String>): List<List<String>> {
            val hasil = ArrayList<List<String>>()
            var kini = ArrayList<String>()
            var panjang = 0
            for (t in teks) {
                if (kini.isNotEmpty() && panjang + t.length > MAKS_KARAKTER) {
                    hasil += kini
                    kini = ArrayList()
                    panjang = 0
                }
                kini += t
                panjang += t.length
            }
            if (kini.isNotEmpty()) hasil += kini
            return hasil
        }
    }
}

/** Nama bahasa dalam bahasa tampilan, huruf awal kapital ("id" → "Indonesia"). */
fun namaBahasa(kode: String, tampil: Locale = Locale.getDefault()): String =
    Locale.forLanguageTag(kode).getDisplayName(tampil).replaceFirstChar { it.titlecase(tampil) }
