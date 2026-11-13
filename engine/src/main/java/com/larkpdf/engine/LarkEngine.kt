package com.larkpdf.engine

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.net.Uri
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.RemoteException
import android.os.SharedMemory
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt

/**
 * Klien Lark Engine di proses app. Semua kerja PDF terjadi di proses mesin
 * terisolasi; app hanya mengirim deskriptor baca-saja dan menerima piksel.
 *
 * Satu klien = satu proses mesin ([layanan]); pembaca dan pengindeks memakai
 * proses berbeda supaya tak saling menunggu dan PDF jahat tak menjatuhkan keduanya.
 * [latar] = kerja yang tak ditunggu pengguna (indeks Cari): proses mesinnya tak dinaikkan ke
 * prioritas CPU depan, jadi layar dan pembaca tetap lancar selagi ia bekerja.
 */
class LarkEngine(
    context: Context,
    private val layanan: Class<out MesinService> = Mesin1Service::class.java,
    private val latar: Boolean = false,
) : Closeable {
    private val app = context.applicationContext
    private val kunci = Mutex()

    @Volatile private var mesin: IMesin? = null
    private var koneksi: ServiceConnection? = null

    /** Membuka PDF dari [uri]. Melempar [GalatMesin] (mis. [Galat.SANDI]). */
    suspend fun buka(uri: Uri, sandi: String? = null): Dokumen = withContext(Dispatchers.IO) {
        val m = sambung()
        val bitaSandi = sandi?.encodeToByteArray()
        try {
            val pfd = app.contentResolver.bukaBerkas(uri)
            var hasil = pfd.use { panggil { m.buka(it, bitaSandi) } }
            if (hasil <= 0 && Galat.dari(hasil) in GALAT_COBA_SALINAN) {
                // Penyedia memberi pipa, atau deskriptornya tak terbaca dari proses
                // terisolasi: salin ke cache privat lalu buka salinannya.
                Log.w(TAG, "buka langsung gagal (${Galat.dari(hasil)}), coba lewat salinan")
                hasil = bukaLewatSalinan(m, uri, bitaSandi)
            }
            if (hasil <= 0) {
                Log.w(TAG, "buka gagal: ${Galat.dari(hasil)} (kode $hasil)")
                throw GalatMesin(Galat.dari(hasil))
            }
            val jumlah = panggil { m.jumlahHalaman(hasil) }
            if (jumlah < 0) throw GalatMesin(Galat.dari(jumlah.toLong()))
            Dokumen(this@LarkEngine, hasil, jumlah)
        } finally {
            bitaSandi?.fill(0)
        }
    }

    private fun bukaLewatSalinan(m: IMesin, uri: Uri, sandi: ByteArray?): Long {
        val folder = File(app.cacheDir, "masuk").apply { mkdirs() }
        val salinan = File(folder, UUID.randomUUID().toString())
        try {
            val masuk = app.contentResolver.bacaBerkas(uri)
            masuk.use { input -> salinan.outputStream().use { input.copyTo(it) } }
            return ParcelFileDescriptor.open(salinan, ParcelFileDescriptor.MODE_READ_ONLY).use {
                panggil { m.buka(it, sandi) }
            }
        } finally {
            // Proses mesin sudah memegang deskriptornya sendiri; berkas boleh dihapus.
            salinan.delete()
        }
    }

    internal suspend fun <T> pakai(blok: (IMesin) -> T): T = withContext(Dispatchers.IO) {
        val m = sambung()
        panggil { blok(m) }
    }

    private inline fun <T> panggil(blok: () -> T): T = try {
        blok()
    } catch (e: RemoteException) {
        // Proses mesin mati (mis. PDF jahat). Sambungan baru dibuat di panggilan berikutnya.
        mesin = null
        throw GalatMesin(Galat.MESIN_MATI)
    }

    private suspend fun sambung(): IMesin = kunci.withLock {
        mesin?.takeIf { it.asBinder().isBinderAlive } ?: hubungkan().also { mesin = it }
    }

    private suspend fun hubungkan(): IMesin = suspendCancellableCoroutine { lanjut ->
        koneksi?.let { app.unbindService(it) }
        val baru = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, service: IBinder) {
                if (lanjut.isActive) lanjut.resume(IMesin.Stub.asInterface(service))
            }

            override fun onServiceDisconnected(name: ComponentName) {
                mesin = null
            }

            override fun onBindingDied(name: ComponentName) {
                mesin = null
            }
        }
        koneksi = baru
        val bendera = if (latar) Context.BIND_AUTO_CREATE or Context.BIND_NOT_FOREGROUND else Context.BIND_AUTO_CREATE
        if (!app.bindService(Intent(app, layanan), baru, bendera)) {
            koneksi = null
            lanjut.resumeWithException(GalatMesin(Galat.MESIN_MATI))
        }
    }

    /**
     * PDF baru dari halaman [dokumen] terbuka, ditulis ke [keluar]. [halaman] menunjuk
     * indeks di [dokumen]. Mengembalikan jumlah halaman; melempar [GalatMesin].
     */
    suspend fun susun(dokumen: List<Dokumen>, halaman: List<HalamanSusun>, keluar: ParcelFileDescriptor): Int =
        withContext(Dispatchers.IO) {
            val daftar = IntArray(halaman.size * 3)
            halaman.forEachIndexed { i, h ->
                daftar[i * 3] = h.sumber
                if (h.sumber == HalamanSusun.KOSONG) {
                    daftar[i * 3 + 1] = (h.lebarPt * 100).roundToInt()
                    daftar[i * 3 + 2] = (h.tinggiPt * 100).roundToInt()
                } else {
                    daftar[i * 3 + 1] = h.halaman
                    daftar[i * 3 + 2] = h.putar
                }
            }
            val m = sambung()
            val hasil = panggil { m.susun(LongArray(dokumen.size) { dokumen[it].id }, daftar, keluar) }
            if (hasil <= 0) throw GalatMesin(Galat.dari(hasil.toLong()))
            hasil
        }

    /** PDF baru dari berkas JPEG [gambar] dengan ukuran halaman [ukuranPt] (poin). */
    suspend fun dariGambar(gambar: List<ParcelFileDescriptor>, ukuranPt: List<Pair<Float, Float>>, keluar: ParcelFileDescriptor): Int =
        withContext(Dispatchers.IO) {
            val ukuran = FloatArray(ukuranPt.size * 2)
            ukuranPt.forEachIndexed { i, (l, t) ->
                ukuran[i * 2] = l
                ukuran[i * 2 + 1] = t
            }
            val m = sambung()
            val hasil = panggil { m.dariGambar(gambar.toTypedArray(), ukuran, keluar) }
            if (hasil <= 0) throw GalatMesin(Galat.dari(hasil.toLong()))
            hasil
        }

    /**
     * Status enkripsi berkas [masuk]: false = tanpa password, true = terenkripsi
     * (dan [sandi] cocok bila perlu). Melempar [GalatMesin] ([Galat.SANDI] = perlu atau salah password).
     */
    suspend fun terenkripsi(masuk: ParcelFileDescriptor, sandi: String?): Boolean = withContext(Dispatchers.IO) {
        val m = sambung()
        val hasil = panggil { m.periksaSandi(masuk, sandi?.encodeToByteArray()) }
        if (hasil < 0) throw GalatMesin(Galat.dari(hasil.toLong()))
        hasil == 1
    }

    /** Tulis versi lebih kecil dari [masuk] ke [keluar]. [tingkat]: 0 tanpa rugi, 1 seimbang, 2 terkecil. */
    suspend fun kompres(masuk: ParcelFileDescriptor, sandi: String?, keluar: ParcelFileDescriptor, tingkat: Int) =
        qpdf { m -> m.kompres(masuk, sandi?.encodeToByteArray(), keluar, tingkat) }

    /**
     * Salinan [masuk] yang dikunci [sandiBaru] (AES-256); [sandiBaru] kosong = terbuka tanpa password.
     * [izin] yang dicabut hanya berlaku bila [sandiPemilik] ada dan berbeda dari [sandiBaru].
     */
    suspend fun kunci(
        masuk: ParcelFileDescriptor,
        sandiLama: String?,
        keluar: ParcelFileDescriptor,
        sandiBaru: String,
        izin: IzinPdf = IzinPdf.SEMUA,
        sandiPemilik: String? = null,
    ) = qpdf { m ->
        m.kunci(masuk, sandiLama?.encodeToByteArray(), keluar, sandiBaru.encodeToByteArray(), sandiPemilik?.encodeToByteArray(), izin.bit)
    }

    /** Salinan [masuk] tanpa password maupun pembatasan. */
    suspend fun hapusSandi(masuk: ParcelFileDescriptor, sandi: String?, keluar: ParcelFileDescriptor) =
        qpdf { m -> m.hapusSandi(masuk, sandi?.encodeToByteArray(), keluar) }

    /** Rapikan hasil redaksi (isian yatim, gambar mini, tag) lalu tulis ulang penuh. */
    suspend fun rapikanRedaksi(masuk: ParcelFileDescriptor, keluar: ParcelFileDescriptor) =
        qpdf { m -> m.rapikanRedaksi(masuk, keluar) }

    /**
     * Siapkan tanda tangan digital: [keluar] = salinan [masuk] + pembaruan inkremental berisi
     * tempat CMS kosong (lihat lark_tandatangan.h). Hasil (awalIsi, akhirIsi): posisi '<' dan
     * setelah '>' isi /Contents. [tampilan] = isi aliran untuk kotak [lebar] x [tinggi] poin.
     */
    suspend fun siapkanTtd(
        masuk: ParcelFileDescriptor,
        keluar: ParcelFileDescriptor,
        halaman: Int,
        kotak: Kotak,
        nama: String,
        waktu: String,
        tampilan: ByteArray,
        lebar: Float,
        tinggi: Float,
        ruang: Int,
    ): Pair<Long, Long> = withContext(Dispatchers.IO) {
        val m = sambung()
        val h = panggil {
            m.siapkanTtd(
                masuk, keluar, halaman, floatArrayOf(kotak.x0, kotak.y0, kotak.x1, kotak.y1),
                nama.encodeToByteArray(), waktu.encodeToByteArray(), tampilan, lebar, tinggi, ruang,
            )
        }
        if (h == null || h.size < 3) throw GalatMesin(Galat.SIMPAN)
        if (h[0] != 0L) throw GalatMesin(Galat.dari(h[0]))
        h[1] to h[2]
    }

    private suspend fun qpdf(blok: (IMesin) -> Int) = withContext(Dispatchers.IO) {
        val m = sambung()
        val hasil = panggil { blok(m) }
        if (hasil != 0) throw GalatMesin(Galat.dari(hasil.toLong()))
    }

    override fun close() {
        koneksi?.let { app.unbindService(it) }
        koneksi = null
        mesin = null
    }

    companion object {
        /** Gambar anotasi (stabilo, catatan) ikut dirender. Sama dengan FPDF_ANNOT. */
        const val RENDER_ANOTASI = 0x01

        private const val TAG = "LarkEngine"
        private val GALAT_COBA_SALINAN = setOf(Galat.TAK_BISA_DICARI, Galat.BERKAS)
    }
}

/**
 * Satu halaman PDF baru: halaman [halaman] dari sumber ke-[sumber], diputar [putar] × 90° searah jarum jam.
 * [sumber] = [KOSONG]: halaman kosong [lebarPt] × [tinggiPt] poin (lihat [kosong]).
 */
data class HalamanSusun(val sumber: Int, val halaman: Int, val putar: Int = 0, val lebarPt: Float = 0f, val tinggiPt: Float = 0f) {
    companion object {
        const val KOSONG = -1

        /** Halaman kosong; diputar seperempat = lebar dan tingginya bertukar. */
        fun kosong(lebarPt: Float, tinggiPt: Float, putar: Int = 0): HalamanSusun =
            if (putar % 2 == 0) HalamanSusun(KOSONG, 0, 0, lebarPt, tinggiPt) else HalamanSusun(KOSONG, 0, 0, tinggiPt, lebarPt)
    }
}

/** Dokumen yang sedang terbuka di proses mesin. */
class Dokumen internal constructor(
    private val engine: LarkEngine,
    internal val id: Long,
    val jumlahHalaman: Int,
) {

    /** [lebar, tinggi] halaman dalam poin PDF. */
    suspend fun ukuranHalaman(halaman: Int): Pair<Float, Float> {
        val u = engine.pakai { it.ukuranHalaman(id, halaman) } ?: throw GalatMesin(Galat.HALAMAN)
        return u[0] to u[1]
    }

    /** Ukuran semua halaman (poin PDF), dalam satu panggilan ke proses mesin. */
    suspend fun ukuranSemua(): List<Pair<Float, Float>> {
        val u = engine.pakai { it.ukuranSemua(id) } ?: throw GalatMesin(Galat.DOKUMEN_TAK_ADA)
        return List(u.size / 2) { u[it * 2] to u[it * 2 + 1] }
    }

    /** Merender satu halaman utuh selebar [lebarPx] piksel. [ukuranPt] menghemat satu panggilan bila sudah diketahui. */
    suspend fun render(halaman: Int, lebarPx: Int, ukuranPt: Pair<Float, Float>? = null): Bitmap {
        val (lebarPt, tinggiPt) = ukuranPt ?: ukuranHalaman(halaman)
        val (lebar, tinggi) = Ukuran.batasi(lebarPx, Ukuran.tinggiUntukLebar(lebarPt, tinggiPt, lebarPx))
        return renderArea(halaman, lebar, tinggi, 0, 0, lebar, tinggi)
    }

    /**
     * Merender sebagian halaman yang diskalakan ke [lebarHalaman] x [tinggiHalaman] piksel:
     * hanya kotak ([x], [y], [lebar], [tinggi]) yang digambar. Dipakai untuk ubin tajam saat zoom.
     */
    suspend fun renderUbin(halaman: Int, lebarHalaman: Int, tinggiHalaman: Int, x: Int, y: Int, lebar: Int, tinggi: Int): Bitmap =
        renderArea(halaman, lebar, tinggi, x, y, lebarHalaman, tinggiHalaman)

    /** Semua kemunculan [kueri] di [halaman]; satu daftar kotak per hasil. */
    suspend fun cari(halaman: Int, kueri: String): List<List<Kotak>> =
        Kotak.kelompokkan(engine.pakai { it.cari(id, halaman, kueri) } ?: FloatArray(0))

    /** Indeks karakter di titik ([fx], [fy]) pecahan halaman, atau -1. */
    suspend fun karakterDi(halaman: Int, fx: Float, fy: Float): Int = engine.pakai { it.karakterDi(id, halaman, fx, fy) }

    /** Kotak teks rentang; [jumlah] < 0 = sampai akhir halaman. */
    suspend fun kotakTeks(halaman: Int, awal: Int, jumlah: Int): List<Kotak> =
        Kotak.dariRata(engine.pakai { it.kotakTeks(id, halaman, awal, jumlah) } ?: FloatArray(0))

    /** Teks rentang; [jumlah] < 0 = sampai akhir halaman. */
    suspend fun teks(halaman: Int, awal: Int = 0, jumlah: Int = -1): String =
        engine.pakai { it.teks(id, halaman, awal, jumlah) } ?: ""

    /** Izin dari pembuat PDF (cetak, salin). */
    suspend fun izin(): IzinPdf = IzinPdf.dari(engine.pakai { it.izin(id) })

    /** Pembuat PDF meminta halaman dibaca dari kanan ke kiri (/Direction /R2L: Arab, Ibrani, manga). */
    suspend fun kananKeKiri(): Boolean = engine.pakai { it.arah(id) } == 1

    /** Daftar isi (outline) dokumen; kosong bila tak ada. */
    suspend fun daftarIsi(): List<ButirIsi> =
        engine.pakai { it.daftarIsi(id) }.orEmpty().mapNotNull { it?.let(ButirIsi::urai) }

    /** Tautan di [halaman]: tautan dalam (lompat halaman) dan tautan luar (alamat web). */
    suspend fun tautan(halaman: Int): List<Tautan> =
        engine.pakai { it.tautan(id, halaman) }.orEmpty().mapNotNull { it?.let(Tautan::urai) }

    suspend fun info(): InfoDokumen? = InfoDokumen.urai(engine.pakai { it.info(id) }.orEmpty())

    /** Stabilo di atas [kotak] teks (pecahan halaman). [nama] = pengenal untuk urung. */
    suspend fun tambahStabilo(halaman: Int, kotak: List<Kotak>, warna: Int, nama: String): Boolean =
        kotak.isNotEmpty() && engine.pakai { it.tambahAnotasi(id, halaman, Anotasi.STABILO, Anotasi.rataKotak(kotak), warna, 0f, null, nama) }

    /** Goresan pena; tiap [garis] = [x0, y0, x1, y1, ...] pecahan halaman, [tebalPt] dalam poin. */
    suspend fun tambahTinta(halaman: Int, garis: List<FloatArray>, warna: Int, tebalPt: Float, nama: String): Boolean =
        garis.isNotEmpty() && engine.pakai { it.tambahAnotasi(id, halaman, Anotasi.TINTA, Anotasi.rataTinta(garis), warna, tebalPt, null, nama) }

    /** Bentuk terisi tertutup; tiap [bentuk] = [x0, y0, x1, y1, ...] pecahan halaman. Jadi stempel vektor. */
    suspend fun tambahIsi(halaman: Int, bentuk: List<FloatArray>, warna: Int, nama: String): Boolean {
        val data = Anotasi.rataIsi(bentuk)
        return data.isNotEmpty() && engine.pakai { it.tambahAnotasi(id, halaman, Anotasi.ISI, data, warna, 0f, null, nama) }
    }

    /** Catatan (ikon) di titik ([fx], [fy]) berisi [teks]. */
    suspend fun tambahCatatan(halaman: Int, fx: Float, fy: Float, teks: String, warna: Int, nama: String): Boolean =
        engine.pakai { it.tambahAnotasi(id, halaman, Anotasi.CATATAN, floatArrayOf(fx, fy), warna, 0f, teks, nama) }

    /**
     * Garis/panah/kotak/elips ([jenis] = [Anotasi.GARIS]..[Anotasi.ELIPS]) dari ([x0], [y0]) ke
     * ([x1], [y1]), pecahan halaman; [tebalPt] dalam poin.
     */
    suspend fun tambahBentuk(halaman: Int, jenis: Int, x0: Float, y0: Float, x1: Float, y1: Float, warna: Int, tebalPt: Float, nama: String): Boolean =
        jenis in Anotasi.GARIS..Anotasi.ELIPS &&
            engine.pakai { it.tambahAnotasi(id, halaman, jenis, floatArrayOf(x0, y0, x1, y1), warna, tebalPt, null, nama) }

    suspend fun hapusAnotasi(halaman: Int, nama: String): Boolean = engine.pakai { it.hapusAnotasi(id, halaman, nama) }

    /**
     * Penghapus: anotasi teratas di titik disembunyikan (bisa dimunculkan lagi lewat
     * [aturBenderaAnotasi], dicabut dengan [hapusAnotasi]); [radius] pecahan lebar halaman.
     * [namaBaru] dipakai bila /NM-nya kosong atau kembar. Null bila tak ada yang kena.
     */
    suspend fun sembunyikanAnotasiDi(halaman: Int, fx: Float, fy: Float, radius: Float, namaBaru: String): Tersembunyi? =
        engine.pakai { it.sembunyikanAnotasiDi(id, halaman, fx, fy, radius, namaBaru) }?.let(Tersembunyi::urai)

    /** Seperti [sembunyikanAnotasiDi], untuk anotasi ke-[indeks] (mis. catatan yang dihapus). */
    suspend fun sembunyikanAnotasi(halaman: Int, indeks: Int, namaBaru: String): Tersembunyi? =
        engine.pakai { it.sembunyikanAnotasi(id, halaman, indeks, namaBaru) }?.let(Tersembunyi::urai)

    /** Ganti bendera /F anotasi bernama [nama]. */
    suspend fun aturBenderaAnotasi(halaman: Int, nama: String, bendera: Int): Boolean =
        engine.pakai { it.aturBenderaAnotasi(id, halaman, nama, bendera) }

    suspend fun catatan(halaman: Int): List<Catatan> =
        engine.pakai { it.catatan(id, halaman) }.orEmpty().mapNotNull { it?.let(Catatan::urai) }

    /** Ubah isi catatan ke-[indeks]; [teks] kosong = hapus catatannya. */
    suspend fun ubahCatatan(halaman: Int, indeks: Int, teks: String): Boolean =
        engine.pakai { it.ubahCatatan(id, halaman, indeks, teks) }

    /**
     * Lapisan teks tak terlihat hasil OCR di [halaman]: satu [Kotak] (pecahan halaman)
     * per kata. Mengembalikan jumlah kata yang ditambahkan.
     */
    suspend fun tambahTeksTersembunyi(halaman: Int, kata: List<Pair<Kotak, String>>): Int {
        if (kata.isEmpty()) return 0
        val kotak = Anotasi.rataKotak(kata.map { it.first })
        return engine.pakai { it.tambahTeksTersembunyi(id, halaman, kotak, kata.map { k -> k.second }.toTypedArray()) }
    }

    /** Isian formulir di [halaman]; kosong bila dokumen tak berformulir. */
    suspend fun isian(halaman: Int): List<Isian> =
        engine.pakai { it.isian(id, halaman) }.orEmpty().mapNotNull { it?.let(Isian::urai) }

    suspend fun isiTeks(halaman: Int, indeks: Int, teks: String): Boolean = engine.pakai { it.isiTeks(id, halaman, indeks, teks) }

    /** Centang/radio: diketuk seperti jari (centang berganti, radio terpilih). */
    suspend fun ketukIsian(halaman: Int, indeks: Int): Boolean = engine.pakai { it.ketukIsian(id, halaman, indeks) }

    /** Menu: satu opsi; daftar: semua opsi di [opsi] terpilih, sisanya tidak. */
    suspend fun pilihOpsi(halaman: Int, indeks: Int, opsi: Collection<Int>): Boolean =
        engine.pakai { it.pilihOpsi(id, halaman, indeks, opsi.toIntArray()) }

    /**
     * Tulis dokumen beserta anotasinya ke [keluar]. [inkremental] = isi asli
     * utuh + perubahan di ujung. Melempar [GalatMesin] bila gagal.
     */
    suspend fun simpan(keluar: ParcelFileDescriptor, inkremental: Boolean) {
        if (!engine.pakai { it.simpan(id, keluar, inkremental) }) throw GalatMesin(Galat.SIMPAN)
    }

    /** Tanda tangan digital di dokumen (belum diperiksa; pemeriksaan di app). */
    suspend fun daftarTtd(): List<TtdPdf> = engine.pakai { it.daftarTtd(id) }.orEmpty().mapNotNull { it?.let(TtdPdf::urai) }

    /** PDF → Word: isi halaman (teks bergaya, gambar, garis); null = halaman gagal dimuat. */
    suspend fun struktur(halaman: Int, ukuranPt: Pair<Float, Float>? = null): StrukturHalaman? {
        val (lebar, tinggi) = ukuranPt ?: ukuranHalaman(halaman)
        val catatan = engine.pakai { it.strukturHalaman(id, halaman) } ?: return null
        return StrukturHalaman.urai(lebar, tinggi, catatan)
    }

    /** Bandingkan: semua token bergaya + gambar bersidik di [halaman]; null = halaman gagal dimuat. */
    suspend fun isiBanding(halaman: Int): IsiBanding? {
        val token = ArrayList<TokenPdf>()
        var gambar = emptyList<GambarSidik>()
        var mulai = 0
        while (true) {
            // Halaman padat dikirim bertahap (batas transaksi binder); tiap tahap pasti maju.
            val catatan = engine.pakai { it.isiBanding(id, halaman, mulai) } ?: return if (mulai == 0) null else IsiBanding(token, gambar)
            val (isi, berikut) = IsiBanding.urai(catatan)
            token += isi.token
            if (mulai == 0) gambar = isi.gambar
            if (berikut <= mulai) break
            mulai = berikut
        }
        return IsiBanding(token, gambar)
    }

    /** Piksel gambar [g] seukuran [GambarPdf.lebarPx] x [GambarPdf.tinggiPx], tegak (belum diputar); null = gagal. */
    suspend fun gambar(halaman: Int, g: GambarPdf): Bitmap? =
        bitmapLewat(g.lebarPx, g.tinggiPx) { m, kanvas -> m.gambarObjek(id, halaman, g.indeks, kanvas, g.lebarPx, g.tinggiPx) }

    /** Bitmap [lebar] x [tinggi] yang pikselnya diisi proses mesin lewat [isi]; null bila gagal. */
    private suspend fun bitmapLewat(lebar: Int, tinggi: Int, isi: (IMesin, SharedMemory) -> Boolean): Bitmap? = withContext(Dispatchers.IO) {
        val kanvas = SharedMemory.create("lark-gambar", lebar * tinggi * 4)
        try {
            if (!engine.pakai { isi(it, kanvas) }) return@withContext null
            val piksel = kanvas.mapReadOnly()
            try {
                Bitmap.createBitmap(lebar, tinggi, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(piksel) }
            } finally {
                SharedMemory.unmap(piksel)
            }
        } finally {
            kanvas.close()
        }
    }

    /** Gambar di [halaman], dari bawah ke atas; null = halaman gagal dimuat. */
    suspend fun daftarGambar(halaman: Int): List<ObjekGambar>? =
        engine.pakai { it.daftarGambar(id, halaman) }?.mapNotNull { it?.let(ObjekGambar::urai) }

    /**
     * Edit gambar [indeks] ([EditGambar]; [indeks] diabaikan untuk TAMBAH). [lama] = sudutnya saat dipilih
     * ([ObjekGambar.sudut]): halaman yang sudah berubah ditolak. [baru] = sudut baru (pecahan). Gambar baru
     * (ganti/tambah): [jpeg] (JPEG utuh, tak dikompres ulang) atau [bgra] (piksel tak terkali alfa [lebar] x [tinggi]).
     * Berhasil = bisa diurung lewat [urungSunting] dengan [HasilEditGambar.id].
     */
    suspend fun editGambar(
        halaman: Int,
        jenis: Int,
        indeks: Int,
        lama: FloatArray?,
        baru: FloatArray?,
        jpeg: ParcelFileDescriptor? = null,
        bgra: ByteArray? = null,
        lebar: Int = 0,
        tinggi: Int = 0,
    ): HasilEditGambar = withContext(Dispatchers.IO) {
        val piksel = bgra?.takeIf { it.isNotEmpty() }?.let { b ->
            SharedMemory.create("lark-gambar-baru", b.size).also { m ->
                val tulis = m.mapReadWrite()
                try {
                    tulis.put(b)
                } finally {
                    SharedMemory.unmap(tulis)
                }
            }
        }
        try {
            engine.pakai { it.ubahGambar(id, halaman, jenis, indeks, lama, baru, jpeg, piksel, lebar, tinggi) }
                ?.let(HasilEditGambar::dari) ?: HasilEditGambar.GAGAL
        } finally {
            piksel?.close()
        }
    }

    /** Piksel gambar [indeks] seukuran [lebar] x [tinggi], tegak seperti tersimpan; null = gagal. */
    suspend fun pikselGambar(halaman: Int, indeks: Int, lebar: Int, tinggi: Int): Bitmap? =
        bitmapLewat(lebar, tinggi) { m, kanvas -> m.pikselGambar(id, halaman, indeks, kanvas, lebar, tinggi) }

    /**
     * JPEG asli gambar [indeks] ke [keluar], apa adanya (tanpa kompres ulang). False = gambarnya bukan JPEG yang
     * bisa disalin begitu saja (transparan, CMYK, bukan DCT): pakai [pikselGambar]. Melempar [GalatMesin].
     */
    suspend fun jpegGambar(halaman: Int, indeks: Int, keluar: ParcelFileDescriptor): Boolean {
        val h = engine.pakai { it.jpegGambar(id, halaman, indeks, keluar) }
        if (h < 0) throw GalatMesin(Galat.dari(h.toLong()))
        return h == 1
    }

    /** Potongan teks (satu baris, satu gaya) di titik pecahan; null = halaman gagal dimuat. */
    suspend fun potonganTeks(halaman: Int, fx: Float, fy: Float): PotonganTeks? =
        engine.pakai { it.potonganTeks(id, halaman, fx, fy) }?.let(PotonganTeks::urai)

    /** Ganti teks [potongan] dengan [baru]; hanya kata yang berubah yang ditulis ulang. */
    suspend fun suntingTeks(halaman: Int, potongan: PotonganTeks, baru: String): HasilSuntingTeks =
        engine.pakai { it.suntingTeks(id, halaman, potongan.huruf, potongan.teks, baru) }?.let(HasilSuntingTeks::dari) ?: HasilSuntingTeks.GAGAL

    /** Tambah teks di titik pecahan (kiri-tengah teks). */
    suspend fun tambahTeks(halaman: Int, fx: Float, fy: Float, teks: String): HasilSuntingTeks =
        engine.pakai { it.tambahTeks(id, halaman, fx, fy, teks) }?.let(HasilSuntingTeks::dari) ?: HasilSuntingTeks.GAGAL

    /** Batalkan suntingan teks [idSunting]. */
    suspend fun urungSunting(idSunting: Int): Boolean = engine.pakai { it.urungSunting(id, idSunting) }

    /** Terapkan lagi suntingan teks [idSunting] yang sudah dibatalkan. */
    suspend fun ulangSunting(idSunting: Int): Boolean = engine.pakai { it.ulangSunting(id, idSunting) }

    /** Redaksi [kotak] (pecahan) di [halaman]; [rata] = paksa diratakan jadi gambar. Null = gagal. */
    suspend fun redaksi(halaman: Int, kotak: List<Kotak>, rata: Boolean = false): HasilRedaksi? =
        engine.pakai { it.redaksi(id, halaman, Anotasi.rataKotak(kotak), rata) }?.let(HasilRedaksi::dari)

    /** Huruf yang masih ada di [kotak]; harus 0 pada hasil redaksi. */
    suspend fun sisaRedaksi(halaman: Int, kotak: List<Kotak>): Int =
        engine.pakai { it.sisaRedaksi(id, halaman, Anotasi.rataKotak(kotak)) }

    /** Tulis penuh tanpa enkripsi (hasil redaksi). */
    suspend fun simpanBersih(keluar: ParcelFileDescriptor) {
        if (!engine.pakai { it.simpanBersih(id, keluar) }) throw GalatMesin(Galat.SIMPAN)
    }

    private suspend fun renderArea(halaman: Int, lebar: Int, tinggi: Int, x: Int, y: Int, lebarHalaman: Int, tinggiHalaman: Int): Bitmap {
        return withContext(Dispatchers.IO) {
            val kanvas = SharedMemory.create("lark-halaman", lebar * tinggi * 4)
            try {
                val hasil = engine.pakai {
                    it.render(id, halaman, kanvas, lebar, tinggi, x, y, lebarHalaman, tinggiHalaman, LarkEngine.RENDER_ANOTASI)
                }
                if (hasil != 0) throw GalatMesin(Galat.dari(hasil.toLong()))
                val piksel = kanvas.mapReadOnly()
                try {
                    Bitmap.createBitmap(lebar, tinggi, Bitmap.Config.ARGB_8888).apply {
                        copyPixelsFromBuffer(piksel)
                    }
                } finally {
                    SharedMemory.unmap(piksel)
                }
            } finally {
                kanvas.close()
            }
        }
    }

    /** Melepas dokumen di proses mesin. Aman dipanggil walau mesin sudah mati. */
    suspend fun tutup() {
        runCatching { engine.pakai { it.tutup(id) } }
    }
}
