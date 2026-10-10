package com.larkpdf.app.ui.pembaca

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.larkpdf.app.LayananBaca
import com.larkpdf.app.R
import com.larkpdf.app.data.Alir
import com.larkpdf.app.data.Kalimat
import com.larkpdf.app.data.Penerjemah
import com.larkpdf.app.data.Setelan
import com.larkpdf.app.data.namaBahasa
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import com.larkpdf.engine.Kotak
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.text.DecimalFormat
import java.util.Locale
import kotlin.coroutines.resume

/** Kalimat yang sedang dibacakan. [kotak] = sorotannya di halaman. */
data class Bacaan(val halaman: Int, val paragraf: Int, val kalimat: Kalimat, val kotak: List<Kotak>)

enum class GalatSuara { TAK_ADA_MESIN, TANPA_TEKS }

/** Satu kalimat siap diucapkan: [awal]/[jumlah] = rentang karakter di halaman. */
private class Ucapan(val paragraf: Int, val kalimat: Kalimat, val teks: String, val awal: Int, val jumlah: Int)

/**
 * Baca keras dengan mesin suara sistem (TextToSpeech): kalimat demi kalimat dari
 * satu halaman, lalu berlanjut ke halaman berikutnya. Kalimat satu halaman
 * diantrekan sekaligus supaya tak ada jeda; sorotan pindah saat kalimat mulai
 * diucapkan. Bahasa suara mengikuti bahasa dokumen (dikenali di perangkat).
 */
@Stable
class BacaKeras(
    context: Context,
    private val st: PembacaState,
    private val setelan: Setelan,
    private val penerjemah: Penerjemah,
    private val lingkup: CoroutineScope,
) {
    private val app = context.applicationContext
    private val audio = app.getSystemService(AudioManager::class.java)
    private val atribut = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    // Perubahan keadaan diteruskan ke LayananBaca (notifikasi pemutar) lewat [pengamat],
    // bukan snapshotFlow: saat app di latar tak ada bingkai Compose yang berjalan.
    private val aktifState = mutableStateOf(false)
    private val jalanState = mutableStateOf(false)
    private val kiniState = mutableStateOf<Bacaan?>(null)

    /** Kapsul baca keras tampil. */
    var aktif: Boolean
        get() = aktifState.value
        private set(v) {
            if (aktifState.value != v) {
                aktifState.value = v
                kabari()
            }
        }

    /** Sedang bersuara (bukan dijeda). */
    var jalan: Boolean
        get() = jalanState.value
        private set(v) {
            if (jalanState.value != v) {
                jalanState.value = v
                kabari()
            }
        }

    var kini: Bacaan?
        get() = kiniState.value
        private set(v) {
            val lama = kiniState.value
            kiniState.value = v
            if (lama?.halaman != v?.halaman) kabari()
        }

    var kecepatan by mutableFloatStateOf(1f)
        private set

    /** Judul untuk notifikasi pemutar. */
    val judul: String get() = st.nama

    /** Halaman yang sedang (atau akan) dibacakan. */
    val halamanBaca: Int get() = kini?.halaman ?: halaman

    /** Dipanggil LayananBaca tiap aktif/jalan/halaman/kecepatan berubah. */
    var pengamat: (() -> Unit)? = null

    /** Layanan latar depan berjalan: baca keras boleh lanjut saat app di latar atau layar mati. */
    var dilayani = false
        private set

    /** Galat untuk ditampilkan sekali; layar mengosongkannya setelah tampil. */
    var galat by mutableStateOf<GalatSuara?>(null)

    /** Nama bahasa dokumen yang suaranya tak terpasang (memakai suara bawaan). */
    var suaraKurang by mutableStateOf<String?>(null)

    /** Layar mengikuti kalimat yang dibaca; mati bila pengguna menggulir sendiri. */
    var ikut by mutableStateOf(true)

    private var tts: TextToSpeech? = null
    private var mesinSiap: CompletableDeferred<Boolean>? = null
    private var tugas: Job? = null
    private var bahasa: Locale? = null
    private var kecepatanDimuat = false

    // Tempat lanjut: halaman + urutan kalimat di halaman itu.
    private var halaman = 0
    private var urutan = 0

    // Ucapan lama (sebelum stop) diabaikan lewat nomor generasi di id-nya.
    private var generasi = 0
    private var lanjutan: CancellableContinuation<Boolean>? = null
    private var akhirHalaman = -1
    private val cache = object : LinkedHashMap<Int, List<Ucapan>>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, List<Ucapan>>?) = size > 8
    }

    private var fokus: AudioFocusRequest? = null
    private val bising = object : BroadcastReceiver() {
        // Headset dicabut: jeda, jangan tiba-tiba bersuara lewat speaker.
        override fun onReceive(c: Context?, i: Intent?) = jeda()
    }

    private val jumlahHalaman get() = (st.keadaan as? Keadaan.Siap)?.jumlah ?: 0

    fun mulai(dari: Int) {
        aktif = true
        dilayani = LayananBaca.mulai(app, this)
        tugas?.cancel()
        tugas = null
        halaman = dari.coerceIn(0, maxOf(0, jumlahHalaman - 1))
        urutan = 0
        mainkan()
    }

    fun mainkan() {
        if (tugas?.isActive == true) return
        jalan = true
        ikut = true
        tugas = lingkup.launch { jalankan() }
    }

    fun jeda() {
        jalan = false
        tugas?.cancel()
        tugas = null
        lepasFokus()
    }

    fun alih() = if (jalan) jeda() else mainkan()

    fun maju() = geser(1)

    fun mundur() = geser(-1)

    fun tutup() {
        jeda()
        kini = null
        aktif = false
        dilayani = false
        LayananBaca.lepas(this)
    }

    /** Layar Pembaca ditutup: mesin suara dilepas. */
    fun lepas() {
        tutup()
        tts?.shutdown()
        tts = null
        mesinSiap = null
    }

    fun aturKecepatan(kali: Float) {
        kecepatan = kali
        kecepatanDimuat = true
        kabari()
        lingkup.launch { setelan.aturKecepatanBaca(kali) }
        if (jalan) {
            tugas?.cancel()
            tugas = lingkup.launch { jalankan() }
        }
    }

    /** Kecepatan berikutnya untuk tombol kecepatan (berputar). */
    fun kecepatanBerikutnya(): Float = KECEPATAN.firstOrNull { it > kecepatan + 0.01f } ?: KECEPATAN.first()

    private fun kabari() {
        pengamat?.invoke()
    }

    private fun geser(arah: Int) {
        val lanjut = jalan
        tugas?.cancel()
        tugas = lingkup.launch {
            tts?.stop()
            var h = halaman
            var u = urutan + arah
            while (h in 0 until jumlahHalaman) {
                val daftar = ucapan(h)
                if (u in daftar.indices) break
                if (arah > 0) {
                    h++
                    u = 0
                } else {
                    h--
                    if (h >= 0) u = ucapan(h).lastIndex
                }
            }
            if (h in 0 until jumlahHalaman) {
                halaman = h
                urutan = u
            }
            ikut = true
            tampilkan(halaman, urutan)
            if (lanjut) jalankan()
        }
    }

    private suspend fun jalankan() {
        val t = mesin()
        if (t == null) {
            jalan = false
            aktif = false
            galat = GalatSuara.TAK_ADA_MESIN
            return
        }
        if (!kecepatanDimuat) {
            kecepatan = setelan.kecepatanBaca.first()
            kecepatanDimuat = true
        }
        if (bahasa == null) {
            bahasa = pilihBahasa(t)
            cache.clear()
        }
        if (!mintaFokus()) {
            jalan = false
            return
        }
        t.setSpeechRate(kecepatan)
        var adaTeks = false
        var tamat = true
        while (true) {
            val daftar = ucapan(halaman)
            if (urutan < daftar.size) {
                adaTeks = true
                if (!ucapkan(t, halaman, daftar, urutan)) {
                    tamat = false
                    break
                }
            }
            if (halaman + 1 >= jumlahHalaman) break
            halaman++
            urutan = 0
        }
        jalan = false
        lepasFokus()
        if (!tamat) return // mesin suara galat: Putar lagi melanjutkan kalimat yang sama
        // Akhir dokumen: Putar lagi mulai dari awal.
        kini = null
        halaman = 0
        urutan = 0
        if (!adaTeks) {
            aktif = false
            galat = GalatSuara.TANPA_TEKS
        }
    }

    /** Antrekan kalimat [mulai].. halaman [h]; selesai saat kalimat terakhir halaman itu selesai. */
    private suspend fun ucapkan(t: TextToSpeech, h: Int, daftar: List<Ucapan>, mulai: Int): Boolean =
        suspendCancellableCoroutine { k ->
            val gen = ++generasi
            lanjutan = k
            akhirHalaman = daftar.lastIndex
            // Dibatalkan dari thread utama (jeda/geser): langsung diam, sisa antrean diabaikan.
            k.invokeOnCancellation {
                if (generasi == gen) generasi++
                t.stop()
            }
            val param = Bundle()
            for (i in mulai until daftar.size) {
                val mode = if (i == mulai) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                if (t.speak(daftar[i].teks, mode, param, "$gen:$h:$i") != TextToSpeech.SUCCESS) {
                    if (k.isActive) k.resume(false)
                    break
                }
            }
        }

    private val pendengar = object : UtteranceProgressListener() {
        override fun onStart(id: String) = peristiwa(id, MULAI)

        override fun onDone(id: String) = peristiwa(id, SELESAI)

        @Deprecated("Deprecated in Java")
        override fun onError(id: String) = peristiwa(id, GAGAL)

        override fun onError(id: String, kode: Int) = peristiwa(id, GAGAL)
    }

    /** Dipanggil di thread mesin suara; diteruskan ke thread utama. */
    private fun peristiwa(id: String, jenis: Int) {
        val b = id.split(':')
        if (b.size != 3) return
        val gen = b[0].toIntOrNull() ?: return
        val h = b[1].toIntOrNull() ?: return
        val u = b[2].toIntOrNull() ?: return
        lingkup.launch {
            if (gen != generasi) return@launch
            when (jenis) {
                MULAI -> {
                    halaman = h
                    urutan = u
                    tampilkan(h, u)
                }
                SELESAI -> if (u == akhirHalaman) lanjutan?.takeIf { it.isActive }?.resume(true)
                else -> lanjutan?.takeIf { it.isActive }?.resume(false)
            }
        }
    }

    private suspend fun tampilkan(h: Int, u: Int) {
        val x = ucapan(h).getOrNull(u) ?: return
        val kotak = st.kotakTeks(h, x.awal, x.jumlah)
        if (halaman == h && urutan == u) kini = Bacaan(h, x.paragraf, x.kalimat, kotak)
    }

    private suspend fun ucapan(h: Int): List<Ucapan> {
        if (h !in 0 until jumlahHalaman) return emptyList()
        cache[h]?.let { return it }
        val mentah = st.teksHalaman(h)
        val loc = bahasa ?: Locale.getDefault()
        val hasil = withContext(Dispatchers.Default) {
            Alir.paragraf(mentah).flatMapIndexed { p, par ->
                Alir.kalimat(par.teks, loc).map { k ->
                    val (a, n) = par.diHalaman(k.awal, k.akhir)
                    Ucapan(p, k, par.teks.substring(k.awal, k.akhir), a, n)
                }
            }
        }
        cache[h] = hasil
        return hasil
    }

    private suspend fun mesin(): TextToSpeech? {
        mesinSiap?.let { return if (it.await()) tts else null }
        val siap = CompletableDeferred<Boolean>()
        mesinSiap = siap
        // Gagal tersambung bisa dilaporkan langsung di dalam konstruktor; berhasil selalu menyusul.
        val pegangan = arrayOfNulls<TextToSpeech>(1)
        val baru = TextToSpeech(app) { status ->
            val ok = status == TextToSpeech.SUCCESS
            if (ok) {
                pegangan[0]?.setAudioAttributes(atribut)
                pegangan[0]?.setOnUtteranceProgressListener(pendengar)
            }
            siap.complete(ok)
        }
        pegangan[0] = baru
        tts = baru
        if (siap.await()) return baru
        if (tts === baru) {
            baru.shutdown()
            tts = null
            mesinSiap = null
        }
        return null
    }

    /** Bahasa suara = bahasa dokumen bila suaranya terpasang; selain itu suara bawaan sistem. */
    private suspend fun pilihBahasa(t: TextToSpeech): Locale {
        val contoh = StringBuilder()
        var h = halaman
        while (contoh.length < 600 && h < minOf(jumlahHalaman, halaman + 5)) contoh.append(st.teksHalaman(h++)).append('\n')
        val kode = penerjemah.kenali(contoh.toString()) ?: return Locale.getDefault()
        val loc = Locale.forLanguageTag(kode)
        if (t.isLanguageAvailable(loc) >= TextToSpeech.LANG_AVAILABLE) t.language = loc else suaraKurang = namaBahasa(kode)
        return loc
    }

    private fun mintaFokus(): Boolean {
        if (fokus != null) return true
        val minta = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(atribut)
            .setOnAudioFocusChangeListener { f ->
                if (f == AudioManager.AUDIOFOCUS_LOSS || f == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) jeda()
            }
            .build()
        if (audio?.requestAudioFocus(minta) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
        fokus = minta
        ContextCompat.registerReceiver(app, bising, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
        return true
    }

    private fun lepasFokus() {
        val f = fokus ?: return
        fokus = null
        audio?.abandonAudioFocusRequest(f)
        runCatching { app.unregisterReceiver(bising) }
    }

    private companion object {
        const val MULAI = 0
        const val SELESAI = 1
        const val GAGAL = 2
        val KECEPATAN = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)
    }
}

/** Kapsul pengganti kapsul alat selama baca keras: tutup · mundur · putar/jeda · maju · kecepatan. */
@Composable
fun KapsulBacaKeras(bk: BacaKeras, modifier: Modifier = Modifier) {
    val bentuk = RoundedCornerShape(30.dp)
    Row(
        modifier
            .shadow(18.dp, bentuk)
            .clip(bentuk)
            .background(Lark.warna.kapsul)
            .border(1.dp, Lark.warna.garis, bentuk)
            .height(60.dp)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        IconButton(onClick = bk::tutup) {
            Icon(Ikon.tutup, contentDescription = stringResource(R.string.berhenti_membaca), tint = Lark.warna.teks2, modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = bk::mundur) {
            Icon(Ikon.kalimatSebelumnya, contentDescription = stringResource(R.string.kalimat_sebelumnya), tint = Lark.warna.teks, modifier = Modifier.size(22.dp))
        }
        val label = stringResource(if (bk.jalan) R.string.jeda else R.string.mainkan)
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(Lark.warna.aksen)
                .clickable(onClickLabel = label, onClick = bk::alih),
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (bk.jalan) Ikon.jeda else Ikon.mainkan, contentDescription = label, tint = Lark.warna.diatasAksen, modifier = Modifier.size(22.dp))
        }
        IconButton(onClick = bk::maju) {
            Icon(Ikon.kalimatBerikutnya, contentDescription = stringResource(R.string.kalimat_berikutnya), tint = Lark.warna.teks, modifier = Modifier.size(22.dp))
        }
        Text(
            DecimalFormat("0.##").format(bk.kecepatan) + "×",
            style = Huruf.tombol,
            color = Lark.warna.teks,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = stringResource(R.string.kecepatan_baca)) { bk.aturKecepatan(bk.kecepatanBerikutnya()) }
                .padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}
