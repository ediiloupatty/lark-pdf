package com.larkpdf.app

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.KeyboardShortcutGroup
import android.view.Menu
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.IntentCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.larkpdf.app.data.Bahasa
import com.larkpdf.app.data.ModulTerjemah
import com.larkpdf.app.ui.setelan.DialogCrash
import com.larkpdf.app.data.Tema
import com.larkpdf.app.ui.AplikasiLark
import com.larkpdf.app.ui.pembaca.PintasanPembaca
import com.larkpdf.app.ui.tema.LarkTema
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.lang.ref.WeakReference

/** Yang diminta dari luar app: "Buka dengan", Bagikan, tautan, widget, atau pintasan di ikon. */
sealed interface Masukan {
    /**
     * [dariLuar] = berkas dari app lain: izin bacanya disimpan bila boleh, atau berkasnya disalin
     * (izin sementara) supaya bisa dibuka lagi nanti. False = dokumen yang sudah dipegang app.
     */
    data class Buka(val uri: Uri, val dariLuar: Boolean) : Masukan

    /** Beberapa PDF sekaligus dari Bagikan. */
    data class Terima(val uri: List<Uri>) : Masukan

    /** Tautan https ke PDF. */
    data class Unduh(val alamat: Uri) : Masukan
    data object Pindai : Masukan
    data object Cari : Masukan
    data object BukaBerkas : Masukan
}

class MainActivity : ComponentActivity() {
    private val masuk = MutableStateFlow<Masukan?>(null)

    // Android 9–12: bahasa pilihan di Setelan dipasang di sini (13+ dipasang sistem).
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Bahasa.bungkus(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val wadah = (application as LarkApp).wadah
        if (savedInstanceState == null) terima(intent)
        // Hitungan perangkat aktif anonim: hanya selagi app terlihat di layar.
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { wadah.detak.jalankan() } }
        // Crash sejak dibuka terakhir ditawarkan untuk dikirim; laporan yang tertunda luring dikirim.
        lifecycleScope.launch { wadah.pelapor.mulai() }
        setContent {
            val tema by wadah.setelan.tema.collectAsState(Tema.GELAP)
            val gelap = when (tema) {
                Tema.SISTEM -> isSystemInDarkTheme()
                Tema.GELAP -> true
                Tema.TERANG -> false
            }
            DisposableEffect(gelap) {
                val gaya = if (gelap) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = gaya, navigationBarStyle = gaya)
                onDispose {}
            }
            LarkTema(gelap) {
                AplikasiLark(wadah, masuk)
                DialogCrash(wadah.pelapor)
            }
        }
    }

    // Unduhan modul Terjemah yang besar bisa meminta konfirmasi lewat dialog Play di layar ini.
    override fun onResume() {
        super.onResume()
        ModulTerjemah.aktivitas = WeakReference(this)
    }

    override fun onPause() {
        if (ModulTerjemah.aktivitas?.get() === this) ModulTerjemah.aktivitas = null
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        terima(intent)
    }

    // Daftar pintasan papan ketik sistem (Meta + /, Ctrl + / di pembaca): pintasan pembaca selagi PDF terbuka.
    override fun onProvideKeyboardShortcuts(data: MutableList<KeyboardShortcutGroup>, menu: Menu?, deviceId: Int) {
        super.onProvideKeyboardShortcuts(data, menu, deviceId)
        if (PintasanPembaca.aktif) data += PintasanPembaca.kelompok(this)
    }

    private fun terima(intent: Intent?) {
        masuk.value = when (intent?.action) {
            // "Buka dengan" dari WhatsApp, Gmail, Drive, Files; tautan https ke PDF.
            Intent.ACTION_VIEW -> intent.data?.let { u ->
                when (u.scheme?.lowercase()) {
                    ContentResolver.SCHEME_CONTENT -> Masukan.Buka(u, dariLuar = true)
                    "https", "http" -> Masukan.Unduh(u)
                    else -> null
                }
            }
            // Bagikan dari app lain: satu PDF dibuka, beberapa dipilih dulu.
            Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE -> berkasBagikan(intent).let { daftar ->
                when (daftar.size) {
                    0 -> null
                    1 -> Masukan.Buka(daftar[0], dariLuar = true)
                    else -> Masukan.Terima(daftar)
                }
            }
            // Widget dan pintasan: dokumen yang izin bacanya sudah dipegang app.
            AKSI_BUKA -> intent.data?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT || (it.scheme == ContentResolver.SCHEME_FILE && bolehDibuka(it)) }
                ?.let { Masukan.Buka(it, dariLuar = false) }
            AKSI_PINDAI -> Masukan.Pindai
            AKSI_CARI -> Masukan.Cari
            AKSI_BUKA_BERKAS -> Masukan.BukaBerkas
            else -> null
        } ?: return
    }

    /** EXTRA_STREAM (satu atau daftar), atau ClipData bila pengirim hanya mengisi itu. Hanya content://. */
    private fun berkasBagikan(intent: Intent): List<Uri> {
        val daftar = if (intent.action == Intent.ACTION_SEND_MULTIPLE) {
            IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        } else {
            listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
        }.ifEmpty {
            val klip = intent.clipData
            if (klip == null) emptyList() else (0 until klip.itemCount).mapNotNull { klip.getItemAt(it).uri }
        }
        return daftar.filter { it.scheme == ContentResolver.SCHEME_CONTENT }.distinct().take(MAKS_BAGIKAN)
    }

    /**
     * file:// dari widget/pintasan (Semua PDF, salinan diterima). Activity ini terbuka untuk app lain,
     * jadi berkas privat app selain salinan diterima tak pernah dibuka lewat jalur ini.
     */
    private fun bolehDibuka(u: Uri): Boolean {
        val jalur = runCatching { File(u.path ?: return false).canonicalPath }.getOrNull() ?: return false
        val privat = runCatching { File(applicationInfo.dataDir).canonicalPath }.getOrNull() ?: return false
        val diterima = File(filesDir, "diterima").canonicalPath + File.separator
        return !jalur.startsWith(privat + File.separator) || jalur.startsWith(diterima)
    }

    companion object {
        /** Gabung menerima paling banyak segini juga. */
        private const val MAKS_BAGIKAN = 50

        // Sama dengan res/xml/pintasan.xml.
        const val AKSI_BUKA = "com.larkpdf.app.aksi.BUKA"
        const val AKSI_PINDAI = "com.larkpdf.app.aksi.PINDAI"
        const val AKSI_CARI = "com.larkpdf.app.aksi.CARI"
        const val AKSI_BUKA_BERKAS = "com.larkpdf.app.aksi.BUKA_BERKAS"

        /**
         * Activity yang sudah berjalan menerima intent lewat onNewIntent (tanpa tumpukan layar ganda);
         * dokumen yang sedang dibaca ditanya dulu bila ada perubahan belum disimpan.
         */
        fun intentAksi(context: Context, aksi: String): Intent =
            Intent(context, MainActivity::class.java)
                .setAction(aksi)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        fun intentBuka(context: Context, uri: Uri): Intent = intentAksi(context, AKSI_BUKA).setData(uri)
    }
}
