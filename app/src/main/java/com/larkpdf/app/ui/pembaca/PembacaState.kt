package com.larkpdf.app.ui.pembaca

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.larkpdf.app.Wadah
import com.larkpdf.app.data.AksesSemuaFile
import com.larkpdf.app.data.Entri
import com.larkpdf.app.data.InfoBerkas
import com.larkpdf.app.data.Penanda
import com.larkpdf.engine.ButirIsi
import com.larkpdf.engine.Dokumen
import com.larkpdf.engine.Galat
import com.larkpdf.engine.GalatMesin
import com.larkpdf.engine.InfoDokumen
import com.larkpdf.engine.Kotak
import com.larkpdf.engine.Tautan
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
    /** Dibuka dari hasil Cari: mulai di halaman temuan, bukan posisi baca terakhir. */
    halamanPaksa: Int? = null,
) {
    private val lama = wadah.terbaru.cari(uri)
    val halamanAwal = halamanPaksa ?: lama?.halaman ?: 0
    val fyAwal = if (halamanPaksa != null) 0f else lama?.fy ?: 0f
    val zoomAwal = lama?.zoom ?: 1f

    var nama by mutableStateOf(lama?.nama ?: "")
        private set
    var ukuranBita by mutableStateOf<Long?>(null)
        private set
    var keadaan by mutableStateOf<Keadaan>(Keadaan.Memuat)
        private set

    /** Halaman teratas di layar; diisi layar Pembaca. */
    var halamanKini by mutableIntStateOf(halamanAwal)

    /** Sandi dokumen ini tersimpan di Brankas. */
    var sandiDiingat by mutableStateOf(false)
        private set

    /** Daftar isi dokumen; null selagi dimuat. */
    var isi by mutableStateOf<List<ButirIsi>?>(null)
        private set

    private var dokumen: Dokumen? = null
    private var sandiAktif: String? = null
    private var sudahDipulihkan = false
    // Kunci = halaman + lebar: dua halaman berdampingan dirender lebih kecil daripada satu halaman.
    private val cache = object : LruCache<Long, Bitmap>(64 * 1024 * 1024) {
        override fun sizeOf(key: Long, value: Bitmap) = value.byteCount
    }
    private val cacheTeks = LruCache<Int, String>(16)
    private val cacheTautan = LruCache<Int, List<Tautan>>(32)

    /**
     * [sandi] null = coba sandi yang diingat (bila ada). [ingat] dari dialog sandi:
     * true = simpan sandi yang berhasil, false = jangan ingat, null = biarkan apa adanya.
     */
    fun buka(sandi: String?, ingat: Boolean? = null) {
        keadaan = Keadaan.Memuat
        lingkup.launch {
            val info = withContext(Dispatchers.IO) { InfoBerkas.dari(context, Uri.parse(uri)) }
            nama = info.nama
            ukuranBita = info.ukuranBita
            val tersimpan = if (sandi == null) withContext(Dispatchers.IO) { wadah.brankas.ambil(uri) } else null
            val coba = sandi ?: tersimpan
            try {
                val d = wadah.engine.buka(Uri.parse(uri), coba)
                when {
                    sandi == null || ingat == null -> Unit
                    ingat -> withContext(Dispatchers.IO) { wadah.brankas.simpan(uri, sandi) }
                    else -> wadah.lupakanSandi(uri)
                }
                sandiDiingat = withContext(Dispatchers.IO) { wadah.brankas.ada(uri) }
                val ukuran = d.ukuranSemua()
                dokumen = d
                sandiAktif = coba
                keadaan = Keadaan.Siap(d.jumlahHalaman, ukuran)
                if (isi == null) isi = runCatching { d.daftarIsi() }.getOrDefault(emptyList())
                wadah.terbaru.catat(
                    Entri(
                        uri = uri,
                        nama = info.nama,
                        sumber = sumberPaksa ?: lama?.sumber ?: info.sumber,
                        dibuka = System.currentTimeMillis(),
                        halaman = halamanAwal,
                        jumlahHalaman = d.jumlahHalaman,
                        bersandi = coba != null,
                        tetap = bisaDibukaLagi(),
                    ),
                )
            } catch (e: GalatMesin) {
                if (e.galat == Galat.SANDI && tersimpan != null) {
                    // Sandi yang diingat tak cocok lagi (berkas diganti): lupakan, tanya ulang tanpa pesan salah.
                    wadah.lupakanSandi(uri)
                    sandiDiingat = false
                }
                keadaan = if (e.galat == Galat.SANDI) Keadaan.PerluSandi(salah = sandi != null) else Keadaan.Gagal(e.galat)
            }
        }
    }

    /** Gambar halaman [i] selebar [lebar] piksel; null bila dokumen belum siap atau gagal. */
    suspend fun render(i: Int, lebar: Int): Bitmap? {
        val kunci = (i.toLong() shl 32) or lebar.toLong()
        cache.get(kunci)?.let { return it }
        val d = dokumen ?: return null
        val ukuran = (keadaan as? Keadaan.Siap)?.ukuran?.getOrNull(i)
        return try {
            d.render(i, lebar, ukuran).also { cache.put(kunci, it) }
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

    /** Ubin tajam saat zoom: hanya bagian halaman yang terlihat, pada resolusi layar. */
    suspend fun renderUbin(i: Int, lebarHalaman: Int, tinggiHalaman: Int, x: Int, y: Int, lebar: Int, tinggi: Int): Bitmap? {
        val d = dokumen ?: return null
        if (lebar <= 0 || tinggi <= 0) return null
        return runCatching { d.renderUbin(i, lebarHalaman, tinggiHalaman, x, y, lebar, tinggi) }.getOrNull()
    }

    suspend fun cari(i: Int, kueri: String): List<List<Kotak>> =
        dokumen?.let { d -> runCatching { d.cari(i, kueri) }.getOrNull() } ?: emptyList()

    suspend fun karakterDi(i: Int, fx: Float, fy: Float): Int =
        dokumen?.let { d -> runCatching { d.karakterDi(i, fx, fy) }.getOrNull() } ?: -1

    suspend fun kotakTeks(i: Int, awal: Int, jumlah: Int): List<Kotak> =
        dokumen?.let { d -> runCatching { d.kotakTeks(i, awal, jumlah) }.getOrNull() } ?: emptyList()

    /** Teks satu halaman utuh, di-cache: dipakai untuk mencari batas kata saat memilih. */
    suspend fun teksHalaman(i: Int): String {
        cacheTeks.get(i)?.let { return it }
        val d = dokumen ?: return ""
        return runCatching { d.teks(i) }.getOrDefault("").also { cacheTeks.put(i, it) }
    }

    suspend fun teks(i: Int, awal: Int, jumlah: Int): String =
        dokumen?.let { d -> runCatching { d.teks(i, awal, jumlah) }.getOrNull() } ?: ""

    /** Sorotan pilihan [awal]..[akhir] per halaman. */
    suspend fun kotakPilihan(awal: PosTeks, akhir: PosTeks): Map<Int, List<Kotak>> =
        (awal.halaman..akhir.halaman).associateWith { h ->
            val mulai = if (h == awal.halaman) awal.indeks else 0
            kotakTeks(h, mulai, if (h == akhir.halaman) akhir.indeks - mulai + 1 else -1)
        }

    /** Teks pilihan; antarhalaman dipisah baris baru. */
    suspend fun teksPilihan(awal: PosTeks, akhir: PosTeks): String =
        (awal.halaman..akhir.halaman).map { h ->
            val mulai = if (h == awal.halaman) awal.indeks else 0
            teks(h, mulai, if (h == akhir.halaman) akhir.indeks - mulai + 1 else -1).trimEnd()
        }.joinToString("\n")

    /** Tautan di halaman [i], di-cache: diperiksa setiap kali halaman diketuk. */
    suspend fun tautan(i: Int): List<Tautan> {
        cacheTautan.get(i)?.let { return it }
        val d = dokumen ?: return emptyList()
        return runCatching { d.tautan(i) }.getOrNull()?.also { cacheTautan.put(i, it) } ?: emptyList()
    }

    /** Tautan di titik [t]; kotaknya diperlebar sedikit supaya mudah kena jari. */
    suspend fun tautanDi(t: TitikHalaman, kelonggaran: Float): Tautan? = tautan(t.halaman).firstOrNull { l ->
        t.fx >= l.kotak.x0 - kelonggaran && t.fx <= l.kotak.x1 + kelonggaran &&
            t.fy >= l.kotak.y0 - kelonggaran && t.fy <= l.kotak.y1 + kelonggaran
    }

    suspend fun info(): InfoDokumen? = dokumen?.let { d -> runCatching { d.info() }.getOrNull() }

    fun lupakanSandi() {
        wadah.lupakanSandi(uri)
        sandiDiingat = false
    }

    fun simpanPosisi(halaman: Int, fy: Float, zoom: Float) {
        wadah.lingkup.launch { wadah.terbaru.simpanPosisi(uri, halaman, fy, zoom) }
    }

    fun aturPenanda(halaman: Int, nama: String) {
        wadah.lingkup.launch { wadah.terbaru.aturPenanda(uri, Penanda(halaman, nama)) }
    }

    fun hapusPenanda(halaman: Int) {
        wadah.lingkup.launch { wadah.terbaru.hapusPenanda(uri, halaman) }
    }

    fun tutup() {
        val d = dokumen
        dokumen = null
        sandiAktif = null
        cache.evictAll()
        cacheTeks.evictAll()
        cacheTautan.evictAll()
        if (d != null) wadah.lingkup.launch { d.tutup() }
    }

    private fun bisaDibukaLagi(): Boolean {
        val u = Uri.parse(uri)
        if (u.scheme == ContentResolver.SCHEME_FILE) return true
        if (sumberPaksa != null) return true // pindaian milik app sendiri, atau dari Semua PDF
        if (u.authority == "media" && AksesSemuaFile.diizinkan(context)) return true // dari Semua PDF
        return context.contentResolver.persistedUriPermissions.any { it.uri == u && it.isReadPermission }
    }
}
