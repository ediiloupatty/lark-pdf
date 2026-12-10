package com.larkpdf.app

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.net.Uri
import android.os.Build
import android.os.LocaleList
import android.os.Process
import com.larkpdf.app.data.Bahasa
import com.larkpdf.app.data.Brankas
import com.larkpdf.app.data.Detak
import com.larkpdf.app.data.PencatatCrash
import com.larkpdf.app.data.Pelapor
import com.larkpdf.app.data.DokLuar
import com.larkpdf.app.data.Donasi
import com.larkpdf.app.data.IndeksTeks
import com.larkpdf.app.data.KeWord
import com.larkpdf.app.data.RepoTerbaru
import com.larkpdf.app.data.Penerima
import com.larkpdf.app.data.Pengenal
import com.larkpdf.app.data.Pengunduh
import com.larkpdf.app.data.Penerjemah
import com.larkpdf.app.data.Peredaksi
import com.larkpdf.app.data.Pintasan
import com.larkpdf.app.data.ttd.KelolaIdentitas
import com.larkpdf.app.data.ttd.TandaTanganDigital
import com.larkpdf.app.data.Penyusun
import com.larkpdf.app.data.SemuaPdf
import com.larkpdf.app.data.SimpananTtd
import com.larkpdf.app.data.Sampul
import com.larkpdf.app.data.Setelan
import com.larkpdf.app.data.Tema
import com.larkpdf.app.data.banding.Pembanding
import com.larkpdf.app.data.SumberIndeks
import com.larkpdf.app.widget.Widget
import com.google.android.play.core.splitcompat.SplitCompat
import com.larkpdf.engine.LarkEngine
import com.larkpdf.engine.Mesin2Service
import com.larkpdf.engine.Mesin3Service
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Wadah dependensi app (DI manual, sama dengan Lark Audio). Dibuat malas: proses mesin tak pernah menyentuhnya. */
@OptIn(FlowPreview::class)
class Wadah(private val app: Context) {
    /** Lingkup seumur app untuk kerja yang tak boleh ikut batal saat layar ditutup (simpan posisi, tutup dokumen). */
    val lingkup = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val engine = LarkEngine(app)
    val setelan = Setelan(app)
    val terbaru = RepoTerbaru(app)
    val brankas = Brankas(app)
    val sampul = Sampul(app, engine, brankas)
    val semuaPdf = SemuaPdf(app)
    val penyusun = Penyusun(app, engine, brankas)
    val tandaTangan = SimpananTtd(app)
    val pengenal = Pengenal(app, penyusun)
    val keWord = KeWord(app, penyusun, pengenal)
    val peredaksi = Peredaksi(app, engine, brankas)
    val ttdDigital = TandaTanganDigital(app, engine, KelolaIdentitas(app))
    val pintasan = Pintasan(app)
    val penerima = Penerima(app)
    val pengunduh = Pengunduh(app)
    val detak = Detak(setelan)

    /** Laporkan masalah dan tawaran kirim crash. Laporan hanya terkirim bila pengguna menekan Kirim. */
    val pelapor by lazy { Pelapor(app) }

    /** Terjemahan & pengenal bahasa: pustakanya baru dimuat saat pertama dipakai. */
    val penerjemah by lazy { Penerjemah(app) }

    /** Bandingkan: PDF baru dibaca proses mesin ketiga, paralel dengan yang lama di proses mesin app. */
    val pembanding by lazy { Pembanding(app, engine, LarkEngine(app, Mesin3Service::class.java), brankas) }

    /** Isi semua PDF untuk layar Cari, diambil lewat proses mesin kedua. */
    val indeks = IndeksTeks(app, LarkEngine(app, Mesin2Service::class.java, latar = true), brankas)

    /** Naik tiap bahasa app berganti: widget dan pintasan ditulis ulang dengan teks barunya. */
    private val versiBahasa = MutableStateFlow(0)

    init {
        // Yang dibaca: Terbaru yang bisa dibuka lagi (terbaru dulu), lalu Semua PDF bila diizinkan.
        // Posisi baca ikut mengubah Terbaru tiap detik, jadi yang dibandingkan hanya daftar sumbernya.
        lingkup.launch {
            combine(terbaru.daftar, semuaPdf.daftar, brankas.versi) { t, s, v ->
                val hasil = LinkedHashMap<String, SumberIndeks>()
                t.filter { it.tetap }.forEach { hasil[it.uri] = SumberIndeks(it.uri, it.nama, null) }
                s.orEmpty().forEach { hasil.putIfAbsent(it.uri, SumberIndeks(it.uri, it.nama, it.namaFolder)) }
                hasil.values.toList() to v
            }
                .distinctUntilChanged()
                .debounce(1500)
                .collectLatest { indeks.perbarui(it.first) }
        }
        // Widget & pintasan mengikuti Terbaru. Yang dibandingkan hanya isi yang tampil (nama, halaman),
        // jadi menggulir di dalam satu halaman tak menulis ulang widget.
        lingkup.launch {
            combine(
                terbaru.daftar.map { DokLuar.dari(it, Widget.JUMLAH_DOK) }.distinctUntilChanged(),
                setelan.tema,
                versiBahasa,
            ) { d, t, _ -> d to t }
                .debounce(1200)
                .collectLatest { (d, t) -> perbaruiLuar(d, t) }
        }
        // Salinan PDF diterima mengikuti Terbaru: yang keluar dari Terbaru dibuang, totalnya dibatasi.
        lingkup.launch {
            terbaru.daftar
                .map { d -> d.filter { penerima.milik(Uri.parse(it.uri)) } }
                .distinctUntilChanged { a, b -> a.map { it.uri to it.favorit } == b.map { it.uri to it.favorit } }
                .debounce(3000)
                .collectLatest { d -> penerima.rapikan(d).forEach { hapusDariTerbaru(it) } }
        }
    }

    /** Dokumen dikeluarkan dari Terbaru: sandi, sampul, dan salinan diterimanya ikut dibuang. */
    suspend fun hapusDariTerbaru(uri: String) {
        lupakanSandi(uri)
        terbaru.hapus(uri)
        penerima.hapus(uri)
    }

    /**
     * Hapus berkas dari HP (bukan hanya dari Terbaru). MediaStore bisa dihapus langsung dengan izin
     * "Akses semua file"; dokumen dari penyedia lain lewat DocumentsContract. false = penyedia menolak.
     */
    suspend fun hapusBerkas(uri: String): Boolean {
        val u = Uri.parse(uri)
        val terhapus = withContext(Dispatchers.IO) {
            runCatching { app.contentResolver.delete(u, null, null) > 0 }.getOrDefault(false) ||
                runCatching { android.provider.DocumentsContract.deleteDocument(app.contentResolver, u) }.getOrDefault(false)
        }
        if (terhapus) {
            withContext(Dispatchers.IO) { sampul.hapus(uri) }
            hapusDariTerbaru(uri)
        }
        return terhapus
    }

    /**
     * Berkas diganti namanya di tempatnya. Bila URI-nya ikut berubah (penyedia dokumen), sandi yang diingat
     * pindah ke URI baru dan sampul lama dibuang; widget, pintasan, dan indeks Cari mengikuti Terbaru.
     */
    suspend fun namaDiganti(lama: String, baru: String, nama: String) {
        if (baru != lama) {
            withContext(Dispatchers.IO) {
                brankas.ambil(lama)?.let { brankas.simpan(baru, it) }
                brankas.lupa(lama)
                sampul.hapus(lama)
            }
        }
        terbaru.gantiNama(lama, baru, nama)
        lingkup.launch { semuaPdf.muat() }
    }

    /** Bahasa app berganti (pilihan di Setelan, atau bahasa sistem): widget dan pintasan ikut. */
    fun bahasaBerganti() {
        versiBahasa.value++
    }

    private suspend fun perbaruiLuar(dok: List<DokLuar>, tema: Tema) {
        withContext(Dispatchers.IO) {
            Widget.perbarui(app, dok, tema) { uri, lebar -> sampul.ambil(uri, lebar) }
            pintasan.perbarui(dok) { d -> if (d.bersandi) null else sampul.ambil(d.uri, Widget.LEBAR_SAMPUL) }
        }
    }

    /** Dokumen dibuka (sudah tercatat di Terbaru): peluncur mempelajari pintasan yang sering dipakai. */
    fun dokumenDibuka(uri: String) {
        val dok = DokLuar.dari(terbaru.daftar.value, Int.MAX_VALUE).firstOrNull { it.uri == uri } ?: return
        lingkup.launch(Dispatchers.IO) {
            pintasan.laporDibuka(dok, if (dok.bersandi) null else sampul.ambil(uri, Widget.LEBAR_SAMPUL))
        }
    }

    /** Hasil `false` = peluncur tak bisa menyematkan pintasan. */
    suspend fun sematkanKeLayarUtama(uri: String): Boolean {
        val dok = DokLuar.dari(terbaru.daftar.value, Int.MAX_VALUE).firstOrNull { it.uri == uri } ?: return false
        return withContext(Dispatchers.IO) {
            pintasan.sematkan(dok, if (dok.bersandi) null else sampul.ambil(uri, Widget.LEBAR_SAMPUL))
        }
    }

    /** Widget ditulis ulang dari keadaan sekarang (widget dibangunkan sistem selagi proses hidup). */
    suspend fun perbaruiWidget() {
        perbaruiLuar(DokLuar.dari(terbaru.daftar.value, Widget.JUMLAH_DOK), setelan.tema.first())
    }

    /** Baru tersambung ke Play saat lembar Dukung dibuka. */
    val donasi by lazy { Donasi(app) }

    /** Sandi tak diingat lagi: sampul dan teks terindeks dokumen itu ikut dibuang. */
    fun lupakanSandi(uri: String) {
        brankas.lupa(uri)
        lingkup.launch(Dispatchers.IO) { sampul.hapus(uri) }
    }

    /**
     * Hapus jejak: daftar Terbaru, Favorit, izin baca tersimpan, sampul, salinan PDF diterima dan
     * sementara, catatan tautan, dan pintasan dokumen. PDF yang diunduh ke Download tetap ada.
     */
    suspend fun hapusJejak() {
        val daftar = terbaru.daftar.value
        terbaru.hapusSemua()
        withContext(Dispatchers.IO) {
            pintasan.hapusSemua()
            daftar.filter { it.tetap }.forEach { entri ->
                runCatching { app.contentResolver.releasePersistableUriPermission(Uri.parse(entri.uri), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            }
            sampul.hapusSemua()
            brankas.lupaSemua()
            indeks.hapusSemua()
            penerima.hapusSemua()
            pengunduh.hapusCatatan()
            File(app.cacheDir, "masuk").deleteRecursively()
            File(app.cacheDir, "bagikan").deleteRecursively()
        }
    }
}

class LarkApp : Application() {
    private val wadahMalas = lazy { Wadah(this) }
    val wadah by wadahMalas

    /** Null bila UI belum pernah dibuka di proses ini (mis. proses dibangunkan widget). */
    fun wadahJikaAda(): Wadah? = if (wadahMalas.isInitialized()) wadah else null

    private var bahasaTerakhir: LocaleList? = null

    // Android 9–12: teks dari lapisan data (nama berkas hasil, notifikasi) mengikuti bahasa pilihan app.
    // Proses mesin (isolatedProcess) ikut membuat LarkApp tapi dilarang membuka SharedPreferences.
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(if (Process.isIsolated()) base else Bahasa.bungkus(base))
        // Modul on-demand (terjemah) yang baru dipasang langsung terbaca di proses baru, termasuk saat
        // diuji lewat bundletool --local-testing (modul tiruan disalin ke penyimpanan app).
        if (!Process.isIsolated()) SplitCompat.install(this)
    }

    override fun onCreate() {
        super.onCreate()
        if (Process.isIsolated()) return
        PencatatCrash.pasang(this)
        Bahasa.pindahkanKeSistem(this)
        // 13+: konfigurasi app memuat bahasa app; 9–12: yang dikabarkan onConfigurationChanged = bahasa sistem.
        bahasaTerakhir = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) resources.configuration.locales else Resources.getSystem().configuration.locales
    }

    // Bahasa app (Android 13+) atau bahasa sistem berganti selagi proses hidup.
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (Process.isIsolated() || newConfig.locales == bahasaTerakhir) return
        bahasaTerakhir = newConfig.locales
        bahasaBerganti()
    }

    /** Widget dan pintasan ditulis ulang dengan bahasa yang sedang dipakai. */
    fun bahasaBerganti() {
        val w = wadahJikaAda()
        if (w != null) w.bahasaBerganti() else Widget.segarkan(this)
    }
}
