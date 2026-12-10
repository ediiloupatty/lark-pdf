package com.larkpdf.app.data

import android.app.Activity
import android.content.Context
import com.google.android.play.core.splitinstall.SplitInstallException
import com.google.android.play.core.splitinstall.SplitInstallManager
import com.google.android.play.core.splitinstall.SplitInstallManagerFactory
import com.google.android.play.core.splitinstall.SplitInstallRequest
import com.google.android.play.core.splitinstall.SplitInstallSessionState
import com.google.android.play.core.splitinstall.SplitInstallStateUpdatedListener
import com.google.android.play.core.splitinstall.model.SplitInstallErrorCode
import com.google.android.play.core.splitinstall.model.SplitInstallSessionStatus
import kotlinx.coroutines.suspendCancellableCoroutine
import java.lang.ref.WeakReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Modul fitur on-demand "terjemah" (ML Kit Translate). Tak ikut unduhan pertama app: Play mengirimnya
 * saat Terjemah pertama dipakai, lalu terjemahan berjalan di proses :terjemah ([KELAS_LAYANAN]).
 */
object ModulTerjemah {
    const val NAMA = "terjemah"
    const val KELAS_LAYANAN = "com.larkpdf.terjemah.LayananTerjemah"

    /** Layar yang sedang tampil: Play bisa meminta konfirmasi unduhan lewat dialognya sendiri. */
    @Volatile
    var aktivitas: WeakReference<Activity>? = null

    fun terpasang(context: Context): Boolean = NAMA in SplitInstallManagerFactory.create(context).installedModules

    /** Unduh dan pasang modul. Melempar bila gagal (mis. tanpa koneksi) atau dibatalkan pengguna. */
    suspend fun pasang(context: Context) {
        val manajer = SplitInstallManagerFactory.create(context.applicationContext)
        if (NAMA in manajer.installedModules) return
        suspendCancellableCoroutine { k ->
            var sesi = 0
            lateinit var pendengar: SplitInstallStateUpdatedListener
            fun selesai(galat: Exception?) {
                manajer.unregisterListener(pendengar)
                if (!k.isActive) return
                if (galat == null) k.resume(Unit) else k.resumeWithException(galat)
            }
            pendengar = SplitInstallStateUpdatedListener { s ->
                if (NAMA !in s.moduleNames() || (sesi != 0 && s.sessionId() != sesi)) return@SplitInstallStateUpdatedListener
                when (s.status()) {
                    SplitInstallSessionStatus.INSTALLED -> selesai(null)
                    SplitInstallSessionStatus.FAILED -> selesai(IllegalStateException("modul terjemah gagal (${s.errorCode()})"))
                    SplitInstallSessionStatus.CANCELED -> selesai(IllegalStateException("modul terjemah dibatalkan"))
                    SplitInstallSessionStatus.REQUIRES_USER_CONFIRMATION -> mintaKonfirmasi(manajer, s) ?: selesai(IllegalStateException("perlu konfirmasi"))
                    else -> Unit
                }
            }
            manajer.registerListener(pendengar)
            manajer.startInstall(SplitInstallRequest.newBuilder().addModule(NAMA).build())
                .addOnSuccessListener { id ->
                    sesi = id
                    // 0 = sudah terpasang, tak ada sesi yang perlu ditunggu.
                    if (id == 0 || NAMA in manajer.installedModules) selesai(null)
                }
                .addOnFailureListener { e ->
                    // Sesi yang sama masih berjalan (mis. lembar ditutup lalu dibuka lagi): ikuti sesi itu.
                    val kode = (e as? SplitInstallException)?.errorCode
                    if (kode == SplitInstallErrorCode.INCOMPATIBLE_WITH_EXISTING_SESSION || kode == SplitInstallErrorCode.ACTIVE_SESSIONS_LIMIT_EXCEEDED) {
                        manajer.sessionStates.addOnSuccessListener { daftar ->
                            val jalan = daftar.firstOrNull { NAMA in it.moduleNames() }
                            if (jalan != null) sesi = jalan.sessionId() else selesai(e)
                        }.addOnFailureListener { selesai(e) }
                    } else {
                        selesai(e)
                    }
                }
            k.invokeOnCancellation { manajer.unregisterListener(pendengar) }
        }
    }

    /** Null bila tak ada layar untuk menampilkan dialog Play. */
    private fun mintaKonfirmasi(manajer: SplitInstallManager, s: SplitInstallSessionState): Unit? {
        val a = aktivitas?.get()?.takeUnless { it.isFinishing } ?: return null
        val tampil = runCatching { manajer.startConfirmationDialogForResult(s, a, KODE_KONFIRMASI) }.getOrDefault(false)
        return if (tampil) Unit else null
    }

    private const val KODE_KONFIRMASI = 4127
}
