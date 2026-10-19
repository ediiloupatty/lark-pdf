package com.larkpdf.app

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.larkpdf.app.data.Bahasa
import com.larkpdf.app.ui.pembaca.BacaKeras
import java.lang.ref.WeakReference

/**
 * Layanan latar depan selama baca keras aktif: proses tetap hidup saat layar
 * mati atau app ditinggal, dengan notifikasi pemutar (juga layar kunci dan
 * tombol headset lewat MediaSession). Logika bacanya tetap di [BacaKeras];
 * layanan ini hanya menampilkan dan meneruskan perintah.
 */
class LayananBaca : Service() {
    private lateinit var sesi: MediaSession
    private lateinit var kunci: PowerManager.WakeLock
    private var bk: BacaKeras? = null

    override fun onBind(intent: Intent?): IBinder? = null

    // Android 9–12: notifikasi memakai bahasa pilihan app (13+ dipasang sistem).
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Bahasa.bungkus(newBase))
    }

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(SALURAN, getString(R.string.baca_keras), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
        )
        sesi = MediaSession(this, "LarkBacaKeras").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    bk?.mainkan()
                }

                override fun onPause() {
                    bk?.jeda()
                }

                override fun onSkipToNext() {
                    bk?.maju()
                }

                override fun onSkipToPrevious() {
                    bk?.mundur()
                }

                override fun onStop() {
                    bk?.tutup()
                }

                override fun onCustomAction(aksi: String, ekstra: Bundle?) {
                    if (aksi == AKSI_TUTUP) bk?.tutup()
                }
            })
            setSessionActivity(bukaApp())
            isActive = true
        }
        // Jeda antarhalaman (ambil teks berikutnya) tak boleh membuat CPU tidur saat layar mati.
        kunci = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LarkPDF:bacaKeras")
            .apply { setReferenceCounted(false) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val baru = pembaca?.get()
        // Dimulai sebagai layanan latar depan: startForeground wajib dipanggil, juga bila langsung berhenti.
        kedepan(baru)
        when (intent?.action) {
            AKSI_ALIH -> baru?.alih()
            AKSI_MAJU -> baru?.maju()
            AKSI_MUNDUR -> baru?.mundur()
            AKSI_TUTUP -> baru?.tutup()
        }
        if (baru == null || !baru.aktif) {
            berhenti()
            return START_NOT_STICKY
        }
        if (bk !== baru) {
            bk?.pengamat = null
            bk = baru
            baru.pengamat = ::perbarui
        }
        perbarui()
        return START_NOT_STICKY
    }

    /** App diusap dari daftar terbaru: berhenti membaca. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        bk?.tutup()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        bk?.pengamat = null
        bk = null
        if (kunci.isHeld) kunci.release()
        sesi.release()
        super.onDestroy()
    }

    private fun kedepan(b: BacaKeras?) {
        val n = notifikasi(b)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(ID, n)
        }
    }

    // Notifikasi MediaStyle bersesi media dikecualikan dari izin POST_NOTIFICATIONS (Android 13+).
    @SuppressLint("NotificationPermission")
    private fun perbarui() {
        val b = bk ?: return
        if (!b.aktif) {
            berhenti()
            return
        }
        val halaman = getString(R.string.halaman_n, b.halamanBaca + 1)
        sesi.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, b.judul)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, halaman)
                .build(),
        )
        sesi.setPlaybackState(
            PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                        PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_STOP,
                )
                .addCustomAction(AKSI_TUTUP, getString(R.string.berhenti_membaca), R.drawable.ic_aksi_tutup)
                .setState(
                    if (b.jalan) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                    PlaybackState.PLAYBACK_POSITION_UNKNOWN,
                    if (b.jalan) b.kecepatan else 0f,
                )
                .build(),
        )
        getSystemService(NotificationManager::class.java).notify(ID, notifikasi(b))
        if (b.jalan) kunci.acquire(BATAS_KUNCI_MS) else if (kunci.isHeld) kunci.release()
    }

    private fun berhenti() {
        bk?.pengamat = null
        bk = null
        if (kunci.isHeld) kunci.release()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun notifikasi(b: BacaKeras?): Notification {
        val jalan = b?.jalan == true
        fun tombol(ikon: Int, label: Int, aksi: String) =
            Notification.Action.Builder(Icon.createWithResource(this, ikon), getString(label), perintah(aksi)).build()
        // Nama dokumen hanya tampil saat layar tak terkunci.
        val umum = Notification.Builder(this, SALURAN)
            .setSmallIcon(R.drawable.ic_notif_baca)
            .setContentTitle(getString(R.string.baca_keras))
            .build()
        return Notification.Builder(this, SALURAN)
            .setSmallIcon(R.drawable.ic_notif_baca)
            .setContentTitle(b?.judul ?: getString(R.string.baca_keras))
            .setContentText(b?.let { getString(R.string.halaman_n, it.halamanBaca + 1) })
            .setContentIntent(bukaApp())
            .setDeleteIntent(perintah(AKSI_TUTUP))
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(umum)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .addAction(tombol(R.drawable.ic_aksi_mundur, R.string.kalimat_sebelumnya, AKSI_MUNDUR))
            .addAction(
                if (jalan) tombol(R.drawable.ic_aksi_jeda, R.string.jeda, AKSI_ALIH) else tombol(R.drawable.ic_aksi_mainkan, R.string.mainkan, AKSI_ALIH),
            )
            .addAction(tombol(R.drawable.ic_aksi_maju, R.string.kalimat_berikutnya, AKSI_MAJU))
            .addAction(tombol(R.drawable.ic_aksi_tutup, R.string.berhenti_membaca, AKSI_TUTUP))
            .setStyle(Notification.MediaStyle().setMediaSession(sesi.sessionToken).setShowActionsInCompactView(0, 1, 2))
            .build()
    }

    private fun perintah(aksi: String): PendingIntent =
        PendingIntent.getService(this, aksi.hashCode(), Intent(this, LayananBaca::class.java).setAction(aksi), PendingIntent.FLAG_IMMUTABLE)

    /** Ketuk notifikasi = kembali ke app (tugas yang sudah ada, bukan jendela baru). */
    private fun bukaApp(): PendingIntent {
        val buka = Intent(this, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return PendingIntent.getActivity(this, 0, buka, PendingIntent.FLAG_IMMUTABLE)
    }

    companion object {
        private const val TAG = "LarkBaca"
        private const val SALURAN = "baca_keras"
        private const val ID = 7
        private const val AKSI_ALIH = "com.larkpdf.app.baca.ALIH"
        private const val AKSI_MAJU = "com.larkpdf.app.baca.MAJU"
        private const val AKSI_MUNDUR = "com.larkpdf.app.baca.MUNDUR"
        private const val AKSI_TUTUP = "com.larkpdf.app.baca.TUTUP"

        /** Kunci CPU paling lama ini per putar; diperbarui tiap halaman. */
        private const val BATAS_KUNCI_MS = 30 * 60 * 1000L

        /** Baca keras yang sedang dilayani; dimiliki layar Pembaca, bukan layanan. Hanya disentuh di thread utama. */
        private var pembaca: WeakReference<BacaKeras>? = null

        /** Mulai melayani [bk]. False bila sistem menolak layanan latar depan (baca keras tetap jalan selama app tampil). */
        fun mulai(context: Context, bk: BacaKeras): Boolean {
            pembaca = WeakReference(bk)
            return try {
                ContextCompat.startForegroundService(context, Intent(context, LayananBaca::class.java))
                true
            } catch (e: Exception) {
                Log.w(TAG, "layanan latar depan ditolak", e)
                false
            }
        }

        /** [bk] berhenti; layanan menutup dirinya sendiri saat mendengar aktif = false. */
        fun lepas(bk: BacaKeras) {
            if (pembaca?.get() === bk) pembaca = null
        }
    }
}
