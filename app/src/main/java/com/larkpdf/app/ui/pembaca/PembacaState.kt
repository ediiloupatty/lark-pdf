package com.larkpdf.app.ui.pembaca

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.larkpdf.app.Wadah
import com.larkpdf.app.data.Entri
import com.larkpdf.app.data.InfoBerkas
import com.larkpdf.engine.Dokumen
import com.larkpdf.engine.Galat
import com.larkpdf.engine.GalatMesin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Keadaan {
    data object Memuat : Keadaan
    data class PerluSandi(val salah: Boolean) : Keadaan
    data class Gagal(val galat: Galat) : Keadaan
    data class Siap(val jumlah: Int, val ukuran: List<Pair<Float, Float>>) : Keadaan
}

/**
 * Satu dokumen yang sedang dibaca. Hidup selama layar Pembaca tampil; [tutup]
 * melepas dokumen di proses mesin dan membuang cache gambar halaman.
 */
class PembacaState(
    private val wadah: Wadah,
    private val context: Context,
    val uri: String,
    private val sumberPaksa: String?,
    private val lingkup: CoroutineScope,
) {
    private val lama = wadah.terbaru.cari(uri)
    val halamanAwal = lama?.halaman ?: 0

    var nama by mutableStateOf(lama?.nama ?: "")
        private set
    var ukuranBita by mutableStateOf<Long?>(null)
        private set
    var keadaan by mutableStateOf<Keadaan>(Keadaan.Memuat)
        private set

    private var dokumen: Dokumen? = null
    private var sandiAktif: String? = null
    private var sudahDipulihkan = false
    private var lebarCache = 0
    private val cache = object : LruCache<Int, Bitmap>(64 * 1024 * 1024) {
        override fun sizeOf(key: Int, value: Bitmap) = value.byteCount
    }

    fun buka(sandi: String?) {
        keadaan = Keadaan.Memuat
        lingkup.launch {
            val info = withContext(Dispatchers.IO) { InfoBerkas.dari(context, Uri.parse(uri)) }
            nama = info.nama
            ukuranBita = info.ukuranBita
            try {
                val d = wadah.engine.buka(Uri.parse(uri), sandi)
                val ukuran = d.ukuranSemua()
                dokumen = d
                sandiAktif = sandi
                keadaan = Keadaan.Siap(d.jumlahHalaman, ukuran)
                wadah.terbaru.catat(
                    Entri(
                        uri = uri,
                        nama = info.nama,
                        sumber = sumberPaksa ?: lama?.sumber ?: info.sumber,
                        dibuka = System.currentTimeMillis(),
                        halaman = halamanAwal,
                        jumlahHalaman = d.jumlahHalaman,
                        bersandi = sandi != null,
                        tetap = bisaDibukaLagi(),
                    ),
                )
            } catch (e: GalatMesin) {
                keadaan = if (e.galat == Galat.SANDI) Keadaan.PerluSandi(salah = sandi != null) else Keadaan.Gagal(e.galat)
            }
        }
    }

    /** Gambar halaman [i] selebar [lebar] piksel; null bila dokumen belum siap atau gagal. */
    suspend fun render(i: Int, lebar: Int): Bitmap? {
        if (lebar != lebarCache) {
            cache.evictAll()
            lebarCache = lebar
        }
        cache.get(i)?.let { return it }
        val d = dokumen ?: return null
        val ukuran = (keadaan as? Keadaan.Siap)?.ukuran?.getOrNull(i)
        return try {
            d.render(i, lebar, ukuran).also { cache.put(i, it) }
        } catch (e: GalatMesin) {
            // Proses mesin mati (mis. halaman jahat): buka ulang sekali, halaman lain tetap terbaca.
            if (e.galat == Galat.MESIN_MATI && !sudahDipulihkan) {
                sudahDipulihkan = true
                dokumen = null
                buka(sandiAktif)
            }
            null
        }
    }

    fun simpanPosisi(halaman: Int) {
        wadah.lingkup.launch { wadah.terbaru.simpanPosisi(uri, halaman) }
    }

    fun tutup() {
        val d = dokumen
        dokumen = null
        sandiAktif = null
        cache.evictAll()
        if (d != null) wadah.lingkup.launch { d.tutup() }
    }

    private fun bisaDibukaLagi(): Boolean {
        val u = Uri.parse(uri)
        if (u.scheme == ContentResolver.SCHEME_FILE) return true
        if (sumberPaksa != null) return true // pindaian milik app sendiri
        return context.contentResolver.persistedUriPermissions.any { it.uri == u && it.isReadPermission }
    }
}
