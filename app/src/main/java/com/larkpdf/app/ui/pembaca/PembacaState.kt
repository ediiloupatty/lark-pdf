package com.larkpdf.app.ui.pembaca

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import com.larkpdf.app.Wadah
import com.larkpdf.app.data.Memori
import com.larkpdf.app.data.AksesSemuaFile
import com.larkpdf.app.data.Entri
import com.larkpdf.app.data.GambarMasuk
import com.larkpdf.app.data.InfoBerkas
import com.larkpdf.app.data.Keluaran
import com.larkpdf.app.data.Penanda
import com.larkpdf.app.data.ttd.HasilTtd
import com.larkpdf.engine.Anotasi
import com.larkpdf.engine.ButirIsi
import com.larkpdf.engine.Catatan
import com.larkpdf.engine.Dokumen
import com.larkpdf.engine.Galat
import com.larkpdf.engine.HasilEditGambar
import com.larkpdf.engine.HasilSuntingTeks
import com.larkpdf.engine.GalatMesin
import com.larkpdf.engine.InfoDokumen
import com.larkpdf.engine.Isian
import com.larkpdf.engine.IzinPdf
import com.larkpdf.engine.JenisIsian
import com.larkpdf.engine.Kotak
import com.larkpdf.engine.ObjekGambar
import com.larkpdf.engine.PotonganTeks
import com.larkpdf.engine.Tautan
import com.larkpdf.engine.Tersembunyi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

sealed interface Keadaan {
    data object Memuat : Keadaan
    data class PerluSandi(val salah: Boolean) : Keadaan
    data class Gagal(val galat: Galat) : Keadaan
    data class Siap(val jumlah: Int, val ukuran: List<Pair<Float, Float>>) : Keadaan
}

/** Hasil Simpan anotasi: ke berkas aslinya, atau ke salinan baru bila berkas asli tak bisa ditulis. */
sealed interface HasilSimpan {
    data object DiTempat : HasilSimpan
    data class Salinan(val uri: Uri) : HasilSimpan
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

    /** Izin dari pembuat PDF: cetak dan salin dihormati seperti pembaca lain. */
    var izin by mutableStateOf(IzinPdf.SEMUA)
        private set

    /** Pembuat PDF meminta dibaca dari kanan ke kiri (/Direction /R2L). */
    private var kananKeKiriPdf by mutableStateOf(false)

    /** Pilihan sendiri untuk dokumen ini (tersimpan di Terbaru); null = ikut PDF. */
    private var arahPaksa by mutableStateOf(lama?.kananKeKiri)

    /** Halaman dibaca dari kanan ke kiri: dua halaman tampil 3 | 2, halaman berikut digeser masuk dari kiri. */
    val kananKeKiri: Boolean get() = arahPaksa ?: kananKeKiriPdf

    fun aturKananKeKiri(nilai: Boolean) {
        // Sama dengan PDF-nya = tak perlu diingat (ikut PDF lagi).
        arahPaksa = nilai.takeIf { it != kananKeKiriPdf }
        val simpan = arahPaksa
        lingkup.launch { wadah.terbaru.aturArah(uri, simpan) }
    }

    private var dokumen: Dokumen? = null
    private var sandiAktif: String? = null
    private var sudahDipulihkan = false
    // Kunci = halaman + lebar: dua halaman berdampingan dirender lebih kecil daripada satu halaman.
    private val cache = object : LruCache<Long, Bitmap>(Memori.bita(context, 64 * 1024 * 1024)) {
        override fun sizeOf(key: Long, value: Bitmap) = value.byteCount
    }
    private val cacheMini = object : LruCache<Int, Bitmap>(Memori.bita(context, 16 * 1024 * 1024)) {
        override fun sizeOf(key: Int, value: Bitmap) = value.byteCount
    }
    private val cacheTeks = LruCache<Int, String>(16)

    // App ditinggal dan sistem butuh memori: sisakan halaman yang terakhir dilihat (kembali tanpa kedip),
    // sisanya dirender ulang saat dibutuhkan.
    private val pemantauMemori = Memori.saatDiLatar(context) {
        cache.trimToSize(cache.maxSize() / 3)
        cacheMini.evictAll()
    }
    private val cacheTautan = LruCache<Int, List<Tautan>>(32)
    private val cacheCatatan = LruCache<Int, List<Catatan>>(32)
    private val cacheIsian = LruCache<Int, List<Isian>>(32)

    // Kursor tetikus (teks/tautan) dan Edit gambar: dibaca tanpa menunggu proses mesin.
    private val cacheBaris = LruCache<Int, List<Kotak>>(32)
    private val cacheGambar = LruCache<Int, List<ObjekGambar>>(32)
    private val dimuat = HashSet<Int>()
    private val dimuatGambar = HashSet<Int>()

    /** Ada anotasi yang belum ditulis ke berkas. */
    var berubah by mutableStateOf(false)
        private set

    /** Versi gambar per halaman: naik tiap anotasinya berubah, jadi halaman itu dirender ulang. */
    val versi = mutableStateMapOf<Int, Int>()

    /** Perubahan sejak dibuka, terbaru di ujung: untuk urung; yang diurungkan pindah ke [ulangan]. */
    private val riwayat = ArrayDeque<Kelompok>()
    private val ulangan = ArrayDeque<Kelompok>()

    /** Anotasi yang kini disembunyikan penghapus (halaman, /NM): dicabut sebelum disimpan. */
    private val tersembunyi = HashSet<Pair<Int, String>>()
    var bisaUrung by mutableStateOf(false)
        private set
    var bisaUlang by mutableStateOf(false)
        private set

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
                if (versi.isNotEmpty()) {
                    // Dibuka ulang (mesin sempat mati): anotasi yang belum disimpan ikut hilang.
                    cache.evictAll()
                    cacheMini.evictAll()
                    cacheCatatan.evictAll()
                    cacheIsian.evictAll()
                    cacheBaris.evictAll()
                    cacheGambar.evictAll()
                    versi.keys.toList().forEach { versi[it] = (versi[it] ?: 0) + 1 }
                }
                berubah = false
                riwayat.clear()
                ulangan.clear()
                tersembunyi.clear()
                perbaruiRiwayat()
                izin = runCatching { d.izin() }.getOrDefault(IzinPdf.SEMUA)
                kananKeKiriPdf = runCatching { d.kananKeKiri() }.getOrDefault(false)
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
                wadah.dokumenDibuka(uri)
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

    /** Gambar halaman [i] selebar [lebar] yang sudah ada di cache, tanpa merender. */
    fun dariCache(i: Int, lebar: Int): Bitmap? = cache.get((i.toLong() shl 32) or lebar.toLong())

    /** Gambar mini untuk kisi halaman; cache sendiri supaya tak mengusir gambar halaman yang sedang dibaca. */
    suspend fun renderMini(i: Int): Bitmap? {
        cacheMini.get(i)?.let { return it }
        val d = dokumen ?: return null
        val ukuran = (keadaan as? Keadaan.Siap)?.ukuran?.getOrNull(i)
        return runCatching { d.render(i, LEBAR_MINI, ukuran) }.getOrNull()?.also { cacheMini.put(i, it) }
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

    /**
     * Apa yang ada di bawah kursor tetikus, dari cache saja (tanpa menunggu mesin): null = isi halaman
     * [t] belum dimuat; [muatUntukKursor] memuatnya sekali.
     */
    fun diBawahKursor(t: TitikHalaman): DiBawahKursor? {
        val baris = cacheBaris.get(t.halaman) ?: return null
        val tautan = cacheTautan.get(t.halaman) ?: return null
        fun di(k: Kotak) = t.fx >= k.x0 && t.fx <= k.x1 && t.fy >= k.y0 && t.fy <= k.y1
        return when {
            tautan.any { di(it.kotak) } || cacheIsian.get(t.halaman)?.any { it.bisaDiubah && di(it.kotak) } == true ||
                cacheCatatan.get(t.halaman)?.any { di(it.kotak) } == true -> DiBawahKursor.TAUTAN
            baris.any(::di) -> DiBawahKursor.TEKS
            else -> DiBawahKursor.KOSONG
        }
    }

    /** Baris teks, tautan, isian, dan catatan [halaman] untuk kursor; sekali per halaman sampai halamannya berubah. */
    suspend fun muatUntukKursor(halaman: Int) {
        if (!dimuat.add(halaman)) return
        try {
            if (cacheBaris.get(halaman) == null) cacheBaris.put(halaman, kotakTeks(halaman, 0, -1))
            tautan(halaman)
            isian(halaman)
            catatan(halaman)
        } finally {
            dimuat.remove(halaman)
        }
    }

    /** Titik [t] ada di atas teks menurut cache baris; null = belum dimuat. */
    fun diAtasTeks(t: TitikHalaman): Boolean? =
        cacheBaris.get(t.halaman)?.any { t.fx >= it.x0 && t.fx <= it.x1 && t.fy >= it.y0 && t.fy <= it.y1 }

    suspend fun info(): InfoDokumen? = dokumen?.let { d -> runCatching { d.info() }.getOrNull() }

    // --- Anotasi ---

    private fun berubahDi(halaman: Int) {
        cache.snapshot().keys.filter { (it ushr 32).toInt() == halaman }.forEach { cache.remove(it) }
        cacheMini.remove(halaman)
        cacheTeks.remove(halaman)
        cacheCatatan.remove(halaman)
        cacheIsian.remove(halaman)
        cacheBaris.remove(halaman)
        cacheGambar.remove(halaman)
        versi[halaman] = (versi[halaman] ?: 0) + 1
        berubah = true
    }

    /** Satu perubahan yang bisa diurung dan diulang. */
    private sealed interface Langkah {
        val halaman: Int
    }

    /** Anotasi buatan app bernama [nama] (/NM); [buat] membuatnya lagi saat diulang. */
    private class Ditambah(override val halaman: Int, val nama: String, val buat: suspend (Dokumen, String) -> Boolean) : Langkah

    /** Anotasi yang dihapus: disembunyikan sampai Simpan, jadi bisa dimunculkan lagi. */
    private class Disembunyikan(override val halaman: Int, val t: Tersembunyi) : Langkah

    /** Suntingan teks [id] di mesin. */
    private class Disunting(override val halaman: Int, val id: Int) : Langkah

    /**
     * Langkah yang diurung sekaligus: stabilo lintas halaman, tanda tangan (isi + goresan),
     * atau satu sapuan penghapus ([sapuan] = jari yang menyapu; 0 = bukan penghapus).
     */
    private class Kelompok(val langkah: MutableList<Langkah>, val sapuan: Long = 0)

    private fun perbaruiRiwayat() {
        bisaUrung = riwayat.isNotEmpty()
        bisaUlang = ulangan.isNotEmpty()
    }

    /** Perubahan baru: masuk riwayat, dan yang tadi diurungkan tak bisa diulang lagi. */
    private fun catat(k: Kelompok) {
        if (k.langkah.isEmpty()) return
        riwayat.addLast(k)
        if (riwayat.size > MAKS_RIWAYAT) riwayat.removeFirst()
        ulangan.clear()
        perbaruiRiwayat()
    }

    /** Anotasi baru lewat [aksi] (diberi /NM baru); null bila gagal. Belum masuk riwayat. */
    private suspend fun buat(halaman: Int, aksi: suspend (Dokumen, String) -> Boolean): Ditambah? {
        val d = dokumen ?: return null
        val nama = "lark-" + UUID.randomUUID()
        if (!runCatching { aksi(d, nama) }.getOrDefault(false)) return null
        berubahDi(halaman)
        return Ditambah(halaman, nama, aksi)
    }

    private suspend fun tambah(halaman: Int, aksi: suspend (Dokumen, String) -> Boolean): Boolean {
        val l = buat(halaman, aksi) ?: return false
        catat(Kelompok(mutableListOf(l)))
        return true
    }

    /** Stabilo di atas teks pilihan (bisa lintas halaman; diurung sekaligus). */
    suspend fun tambahStabilo(kotak: Map<Int, List<Kotak>>, warna: Int): Boolean {
        val langkah = mutableListOf<Langkah>()
        for ((h, k) in kotak) {
            if (k.isNotEmpty()) buat(h) { d, nama -> d.tambahStabilo(h, k, warna, nama) }?.let(langkah::add)
        }
        catat(Kelompok(langkah))
        return langkah.isNotEmpty()
    }

    suspend fun tambahTinta(halaman: Int, garis: List<FloatArray>, warna: Int, tebalPt: Float): Boolean =
        tambah(halaman) { d, nama -> d.tambahTinta(halaman, garis, warna, tebalPt, nama) }

    /**
     * Tanda tangan: [bentuk] terisi (diketik/dari foto) dan [garis] (digambar), pecahan halaman,
     * jadi satu langkah urung. Hasil: (bentuk berhasil, garis berhasil); bagian yang kosong = berhasil.
     */
    suspend fun tambahTtd(halaman: Int, bentuk: List<FloatArray>, garis: List<FloatArray>, warna: Int, tebalPt: Float): Pair<Boolean, Boolean> {
        val isi = if (bentuk.isEmpty()) null else buat(halaman) { d, nama -> d.tambahIsi(halaman, bentuk, warna, nama) }
        val tinta = if (garis.isEmpty()) null else buat(halaman) { d, nama -> d.tambahTinta(halaman, garis, warna, tebalPt, nama) }
        catat(Kelompok(listOfNotNull<Langkah>(isi, tinta).toMutableList()))
        return (bentuk.isEmpty() || isi != null) to (garis.isEmpty() || tinta != null)
    }

    /** Garis/panah/kotak/elips ([jenis] lihat Anotasi) dari ([x0], [y0]) ke ([x1], [y1]), pecahan halaman. */
    suspend fun tambahBentuk(halaman: Int, jenis: Int, x0: Float, y0: Float, x1: Float, y1: Float, warna: Int, tebalPt: Float): Boolean =
        tambah(halaman) { d, nama -> d.tambahBentuk(halaman, jenis, x0, y0, x1, y1, warna, tebalPt, nama) }

    suspend fun tambahCatatan(halaman: Int, fx: Float, fy: Float, teks: String): Boolean =
        tambah(halaman) { d, nama -> d.tambahCatatan(halaman, fx, fy, teks, WARNA_CATATAN, nama) }

    /** Batalkan langkah terakhir: anotasi, penghapusan, atau suntingan teks. */
    suspend fun urungkan() {
        val d = dokumen ?: return
        val k = riwayat.removeLastOrNull() ?: return
        var ok = true
        for (l in k.langkah.asReversed()) {
            ok = urungSatu(d, l) && ok
            berubahDi(l.halaman)
        }
        // Yang tak terbalik utuh tak boleh diulang di atas keadaan yang tak dikenal.
        if (ok) ulangan.addLast(k) else ulangan.clear()
        perbaruiRiwayat()
    }

    /** Terapkan lagi langkah yang terakhir diurungkan. */
    suspend fun ulangi() {
        val d = dokumen ?: return
        val k = ulangan.removeLastOrNull() ?: return
        var ok = true
        for (l in k.langkah) {
            ok = ulangSatu(d, l) && ok
            berubahDi(l.halaman)
        }
        // Bagian yang berhasil tetap bisa diurungkan.
        riwayat.addLast(k)
        if (!ok) ulangan.clear()
        perbaruiRiwayat()
    }

    private suspend fun urungSatu(d: Dokumen, l: Langkah): Boolean = runCatching {
        when (l) {
            is Ditambah -> d.hapusAnotasi(l.halaman, l.nama)
            is Disembunyikan -> d.aturBenderaAnotasi(l.halaman, l.t.nama, l.t.bendera).also { if (it) tersembunyi -= l.halaman to l.t.nama }
            is Disunting -> d.urungSunting(l.id)
        }
    }.getOrDefault(false)

    private suspend fun ulangSatu(d: Dokumen, l: Langkah): Boolean = runCatching {
        when (l) {
            is Ditambah -> l.buat(d, l.nama)
            is Disembunyikan ->
                d.aturBenderaAnotasi(l.halaman, l.t.nama, l.t.bendera or Anotasi.BENDERA_TERSEMBUNYI).also { if (it) tersembunyi += l.halaman to l.t.nama }
            is Disunting -> d.ulangSunting(l.id)
        }
    }.getOrDefault(false)

    /** Anotasi disembunyikan penghapus; satu [sapuan] jari = satu langkah urung. */
    private fun catatTersembunyi(halaman: Int, t: Tersembunyi, sapuan: Long) {
        tersembunyi += halaman to t.nama
        berubahDi(halaman)
        val l = Disembunyikan(halaman, t)
        val akhir = riwayat.lastOrNull()
        if (akhir != null && sapuan != 0L && akhir.sapuan == sapuan) {
            akhir.langkah += l
            ulangan.clear()
            perbaruiRiwayat()
        } else {
            catat(Kelompok(mutableListOf(l), sapuan))
        }
    }

    /**
     * Anotasi yang disembunyikan penghapus dicabut sebelum ditulis: yang dihapus tak boleh
     * tertinggal (walau tersembunyi) di berkas. Sesudahnya penghapusan itu tak bisa diurung.
     * Yang gagal dicabut tetap dicatat dan dicoba lagi di Simpan berikutnya.
     */
    private suspend fun cabutTersembunyi(d: Dokumen) {
        if (tersembunyi.isEmpty()) return
        val dicabut = tersembunyi.filter { (h, nama) -> runCatching { d.hapusAnotasi(h, nama) }.getOrDefault(false) }.toSet()
        if (dicabut.isEmpty()) return
        tersembunyi -= dicabut
        dicabut.forEach { (h, _) -> berubahDi(h) }
        for (k in riwayat) {
            k.langkah.removeAll { l ->
                (l is Disembunyikan && (l.halaman to l.t.nama) in dicabut) || (l is Ditambah && (l.halaman to l.nama) in dicabut)
            }
        }
        riwayat.removeAll { it.langkah.isEmpty() }
        perbaruiRiwayat()
    }

    // --- Sunting teks ---

    suspend fun potonganTeks(halaman: Int, fx: Float, fy: Float): PotonganTeks? =
        dokumen?.let { d -> runCatching { d.potonganTeks(halaman, fx, fy) }.getOrNull() }

    /** Ganti teks [potongan]; berhasil = bisa diurungkan seperti anotasi. Null = mesin gagal. */
    suspend fun suntingTeks(halaman: Int, potongan: PotonganTeks, baru: String): HasilSuntingTeks? =
        ubahTeks(halaman) { it.suntingTeks(halaman, potongan, baru) }

    suspend fun tambahTeks(halaman: Int, fx: Float, fy: Float, teks: String): HasilSuntingTeks? =
        ubahTeks(halaman) { it.tambahTeks(halaman, fx, fy, teks) }

    private suspend fun ubahTeks(halaman: Int, aksi: suspend (Dokumen) -> HasilSuntingTeks): HasilSuntingTeks? {
        val d = dokumen ?: return null
        val h = runCatching { aksi(d) }.getOrNull() ?: return null
        if (h.galat == null && h.id != 0) {
            catat(Kelompok(mutableListOf(Disunting(halaman, h.id))))
            berubahDi(halaman)
        }
        return h
    }

    // --- Edit gambar ---

    /** Gambar di [halaman], dari bawah ke atas (di-cache sampai halamannya berubah). */
    suspend fun gambar(halaman: Int): List<ObjekGambar> {
        cacheGambar.get(halaman)?.let { return it }
        val d = dokumen ?: return emptyList()
        return runCatching { d.daftarGambar(halaman) }.getOrNull()?.also { cacheGambar.put(halaman, it) } ?: emptyList()
    }

    /** Gambar dari cache saja (kursor tetikus); null = belum dimuat ([muatGambar]). */
    fun gambarTersimpan(halaman: Int): List<ObjekGambar>? = cacheGambar.get(halaman)

    suspend fun muatGambar(halaman: Int) {
        if (cacheGambar.get(halaman) != null || !dimuatGambar.add(halaman)) return
        try {
            gambar(halaman)
        } finally {
            dimuatGambar.remove(halaman)
        }
    }

    /** Gambar teratas di titik [t]; [r] = lebar/tinggi halaman. */
    suspend fun gambarDi(t: TitikHalaman, r: Float): ObjekGambar? =
        gambar(t.halaman).lastOrNull { Letak.dari(it.sudut).berisi(Offset(t.fx, t.fy), r) }

    /**
     * Edit gambar ([jenis] = EditGambar.*): [g] = gambar terpilih (null untuk TAMBAH), [baru] = letak baru,
     * [masuk] = gambar pengganti/tambahan. Berhasil = bisa diurung seperti suntingan teks. Null = mesin gagal.
     */
    suspend fun editGambar(halaman: Int, jenis: Int, g: ObjekGambar?, baru: Letak?, masuk: GambarMasuk? = null): HasilEditGambar? {
        val d = dokumen ?: return null
        val h = runCatching {
            withContext(Dispatchers.IO) { masuk?.bukaJpeg() }.use { jpeg ->
                d.editGambar(halaman, jenis, g?.indeks ?: -1, g?.sudut, baru?.sudut(), jpeg, masuk?.bgra, masuk?.lebar ?: 0, masuk?.tinggi ?: 0)
            }
        }.onFailure { Log.w(TAG, "edit gambar gagal", it) }.getOrNull() ?: return null
        if (h.galat == null && h.id != 0) {
            catat(Kelompok(mutableListOf(Disunting(halaman, h.id))))
            berubahDi(halaman)
        }
        return h
    }

    /** Pratinjau gambar [g] (sisi terpanjang ≤ [sisi] px) untuk digeser di layar. */
    suspend fun pratinjauGambar(halaman: Int, g: ObjekGambar, sisi: Int): Bitmap? {
        val d = dokumen ?: return null
        val (l, t) = ukuranGambar(g, sisi)
        return runCatching { d.pikselGambar(halaman, g.indeks, l, t) }.getOrNull()
    }

    /**
     * Simpan gambar [g] ke Download/Lark PDF sebagai [nama]: JPEG asli apa adanya bila bisa (mutu tak
     * turun), selain itu PNG seukuran aslinya (sisi maks. [SISI_SIMPAN] px). Melempar bila gagal.
     */
    suspend fun simpanGambar(halaman: Int, g: ObjekGambar, nama: String): Uri {
        val d = dokumen ?: throw GalatMesin(Galat.DOKUMEN_TAK_ADA)
        // Jenis berkasnya baru jelas setelah mesin mencoba: JPEG asli lewat berkas sementara dulu.
        val sementara = File(File(context.cacheDir, "gambar").apply { mkdirs() }, UUID.randomUUID().toString() + ".jpg")
        try {
            val mode = ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE or ParcelFileDescriptor.MODE_WRITE_ONLY
            val jpeg = withContext(Dispatchers.IO) { ParcelFileDescriptor.open(sementara, mode) }.use { d.jpegGambar(halaman, g.indeks, it) }
            if (jpeg) {
                return Keluaran.tulis(context, nama, "jpg", "image/jpeg") { keluar ->
                    FileOutputStream(keluar.fileDescriptor).use { out -> sementara.inputStream().use { it.copyTo(out) } }
                }
            }
            val (l, t) = ukuranGambar(g, SISI_SIMPAN)
            val bitmap = d.pikselGambar(halaman, g.indeks, l, t) ?: throw GalatMesin(Galat.HALAMAN)
            try {
                return Keluaran.tulis(context, nama, "png", "image/png") { keluar ->
                    FileOutputStream(keluar.fileDescriptor).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
                }
            } finally {
                bitmap.recycle()
            }
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { sementara.delete() }
        }
    }

    /**
     * Penghapus: anotasi di titik dihapus (bisa diurungkan). [radius] pecahan lebar halaman;
     * [sapuan] = pengenal jari: yang terhapus dalam satu sapuan diurung sekaligus.
     */
    suspend fun hapusDi(halaman: Int, fx: Float, fy: Float, radius: Float, sapuan: Long): Boolean {
        val d = dokumen ?: return false
        val t = runCatching { d.sembunyikanAnotasiDi(halaman, fx, fy, radius, "lark-" + UUID.randomUUID()) }.getOrNull() ?: return false
        catatTersembunyi(halaman, t, sapuan)
        return true
    }

    /** Hapus catatan ke-[indeks] (bisa diurungkan). */
    suspend fun hapusCatatan(halaman: Int, indeks: Int): Boolean {
        val d = dokumen ?: return false
        val t = runCatching { d.sembunyikanAnotasi(halaman, indeks, "lark-" + UUID.randomUUID()) }.getOrNull() ?: return false
        catatTersembunyi(halaman, t, 0L)
        return true
    }

    suspend fun catatan(halaman: Int): List<Catatan> {
        cacheCatatan.get(halaman)?.let { return it }
        val d = dokumen ?: return emptyList()
        return runCatching { d.catatan(halaman) }.getOrNull()?.also { cacheCatatan.put(halaman, it) } ?: emptyList()
    }

    /** Catatan teratas di titik [t]; kotaknya diperlebar [kelonggaran] supaya mudah kena jari. */
    suspend fun catatanDi(t: TitikHalaman, kelonggaran: Float): Catatan? = catatan(t.halaman).lastOrNull { c ->
        t.fx >= c.kotak.x0 - kelonggaran && t.fx <= c.kotak.x1 + kelonggaran &&
            t.fy >= c.kotak.y0 - kelonggaran && t.fy <= c.kotak.y1 + kelonggaran
    }

    /** Ubah isi catatan (hapus lewat [hapusCatatan]). */
    suspend fun ubahCatatan(halaman: Int, indeks: Int, teks: String): Boolean {
        val d = dokumen ?: return false
        val ok = runCatching { d.ubahCatatan(halaman, indeks, teks) }.getOrDefault(false)
        if (ok) berubahDi(halaman)
        return ok
    }

    // --- Formulir ---

    /** Isian formulir di [halaman], di-cache: diperiksa setiap kali halaman diketuk. */
    suspend fun isian(halaman: Int): List<Isian> {
        cacheIsian.get(halaman)?.let { return it }
        val d = dokumen ?: return emptyList()
        return runCatching { d.isian(halaman) }.getOrNull()?.also { cacheIsian.put(halaman, it) } ?: emptyList()
    }

    /** Isian teratas di titik [t]; kotaknya diperlebar [kelonggaran]. */
    suspend fun isianDi(t: TitikHalaman, kelonggaran: Float): Isian? = isian(t.halaman).lastOrNull { i ->
        t.fx >= i.kotak.x0 - kelonggaran && t.fx <= i.kotak.x1 + kelonggaran &&
            t.fy >= i.kotak.y0 - kelonggaran && t.fy <= i.kotak.y1 + kelonggaran
    }

    private suspend fun ubahIsian(halaman: Int, aksi: suspend (Dokumen) -> Boolean): Boolean {
        val d = dokumen ?: return false
        val ok = runCatching { aksi(d) }.getOrDefault(false)
        if (ok) berubahDi(halaman)
        return ok
    }

    suspend fun isiTeks(halaman: Int, isian: Isian, teks: String): Boolean =
        teks == isian.nilai || ubahIsian(halaman) { it.isiTeks(halaman, isian.indeks, teks) }

    suspend fun ketukIsian(halaman: Int, isian: Isian): Boolean = ubahIsian(halaman) { it.ketukIsian(halaman, isian.indeks) }

    suspend fun pilihOpsi(halaman: Int, isian: Isian, opsi: Set<Int>): Boolean =
        opsi == isian.terpilih || ubahIsian(halaman) { it.pilihOpsi(halaman, isian.indeks, opsi) }

    /**
     * Kolom teks berikutnya/sebelumnya dari kolom ke-[indeks] di [halaman], urut
     * baca (atas ke bawah, kiri ke kanan), boleh pindah halaman. Null bila habis.
     */
    suspend fun isianTeksLain(halaman: Int, indeks: Int, maju: Boolean): IsianAktif? {
        val jumlah = (keadaan as? Keadaan.Siap)?.jumlah ?: return null
        fun urut(daftar: List<Isian>) = daftar
            .filter { it.jenis == JenisIsian.TEKS && !it.bacaSaja }
            .sortedWith(compareBy({ (it.kotak.y0 * 200).toInt() }, { it.kotak.x0 }))
        val kini = urut(isian(halaman))
        val pos = kini.indexOfFirst { it.indeks == indeks }
        kini.getOrNull(if (maju) pos + 1 else pos - 1)?.takeIf { pos >= 0 }?.let { return IsianAktif(halaman, it) }
        var h = if (maju) halaman + 1 else halaman - 1
        while (h in 0 until jumlah) {
            val lain = urut(isian(h))
            if (lain.isNotEmpty()) return IsianAktif(h, if (maju) lain.first() else lain.last())
            h += if (maju) 1 else -1
        }
        return null
    }

    /**
     * Tulis anotasi ke berkas asli. Hasil ditulis dulu ke berkas sementara dan
     * diperiksa bisa dibuka; baru kemudian menimpa aslinya. Berkas yang tak bisa
     * ditulis (mis. lampiran dari app lain) disimpan sebagai salinan [namaSalinan]
     * di Download/Lark PDF. Melempar GalatMesin bila gagal.
     */
    suspend fun simpan(namaSalinan: String): HasilSimpan {
        val d = dokumen ?: throw GalatMesin(Galat.DOKUMEN_TAK_ADA)
        val folder = File(context.cacheDir, "simpan").apply { mkdirs() }
        val sementara = File(folder, UUID.randomUUID().toString() + ".pdf")
        try {
            cabutTersembunyi(d)
            val inkremental = tulisSementara(d, sementara)
            val hasil = if (timpaAsli(sementara, inkremental)) {
                wadah.sampul.hapus(uri)
                ukuranBita = sementara.length()
                HasilSimpan.DiTempat
            } else {
                HasilSimpan.Salinan(Keluaran.tulis(context, namaSalinan) { d.simpan(it, inkremental = false) })
            }
            berubah = false
            return hasil
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { sementara.delete() }
        }
    }

    /** Inkremental dulu (cepat, isi asli utuh); bila hasilnya tak terbuka, tulis ulang penuh. */
    private suspend fun tulisSementara(d: Dokumen, berkas: File): Boolean {
        for (inkremental in listOf(true, false)) {
            val ok = runCatching {
                withContext(Dispatchers.IO) {
                    ParcelFileDescriptor.open(berkas, ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE or ParcelFileDescriptor.MODE_WRITE_ONLY)
                }.use { d.simpan(it, inkremental) }
                val cek = wadah.engine.buka(Uri.fromFile(berkas), sandiAktif)
                val jumlah = cek.jumlahHalaman
                cek.tutup()
                jumlah == d.jumlahHalaman
            }.onFailure { Log.w(TAG, "simpan ${if (inkremental) "inkremental" else "penuh"} gagal", it) }.getOrDefault(false)
            if (ok) return inkremental
        }
        throw GalatMesin(Galat.SIMPAN)
    }

    /**
     * Salin hasil ke berkas asli. Tanpa mode potong ("wt") hanya hasil inkremental
     * yang aman: isinya diawali isi asli dan selalu lebih panjang, jadi tak ada sisa di ujung.
     */
    private suspend fun timpaAsli(hasil: File, inkremental: Boolean): Boolean = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val u = Uri.parse(uri)
        // Salinan PDF dari WhatsApp/Gmail milik app: hasil anotasinya jadi salinan di Download/Lark PDF
        // (terlihat dan bisa dibagikan), salinan diterimanya tetap seperti yang dikirim.
        if (wadah.penerima.milik(u)) return@withContext false
        val keluar = runCatching { resolver.openOutputStream(u, "wt") }.getOrNull()
            ?: if (inkremental) runCatching { resolver.openOutputStream(u, "w") }.getOrNull() else null
        if (keluar == null) return@withContext false
        keluar.use { out -> hasil.inputStream().use { it.copyTo(out) } }
        true
    }

    /** Tanda tangan digital di dokumen ini, sudah diperiksa; kosong bila tak ada. */
    suspend fun periksaTtd(): List<HasilTtd> {
        val d = dokumen ?: return emptyList()
        val daftar = runCatching { d.daftarTtd() }.getOrDefault(emptyList())
        return if (daftar.isEmpty()) emptyList() else wadah.ttdDigital.periksa(uri, daftar)
    }

    /** Redaksi [area] dari berkas [sumber] (berkas ini atau salinan tersimpannya) ke PDF baru [nama]. */
    suspend fun redaksi(sumber: String, area: Map<Int, List<Kotak>>, nama: String) =
        wadah.peredaksi.redaksi(sumber, sandiAktif, area, nama)

    /** Berkas ini diganti namanya di tempat (URI tetap). */
    fun namaDiganti(baru: String) {
        nama = baru
    }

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
        context.applicationContext.unregisterComponentCallbacks(pemantauMemori)
        val d = dokumen
        dokumen = null
        sandiAktif = null
        cache.evictAll()
        cacheMini.evictAll()
        cacheTeks.evictAll()
        cacheTautan.evictAll()
        if (d != null) wadah.lingkup.launch { d.tutup() }
    }

    private companion object {
        const val TAG = "LarkPembaca"
        const val MAKS_RIWAYAT = 200

        /** Lebar gambar mini kisi halaman (px): tajam untuk sel ±100 dp di layar 2,6×. */
        const val LEBAR_MINI = 256

        /** Simpan gambar sebagai PNG: sisi terpanjang paling besar segini (pindaian A4 300 dpi utuh, ±50 MB piksel). */
        const val SISI_SIMPAN = 3600

        /** Kuning seperti catatan tempel. */
        const val WARNA_CATATAN = 0xFFFFC44D.toInt()
    }

    private fun bisaDibukaLagi(): Boolean {
        val u = Uri.parse(uri)
        if (u.scheme == ContentResolver.SCHEME_FILE) return true
        if (sumberPaksa != null) return true // pindaian milik app sendiri, atau dari Semua PDF
        if (u.authority == "media" && AksesSemuaFile.diizinkan(context)) return true // dari Semua PDF
        return context.contentResolver.persistedUriPermissions.any { it.uri == u && it.isReadPermission }
    }
}
