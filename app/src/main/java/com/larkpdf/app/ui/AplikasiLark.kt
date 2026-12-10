package com.larkpdf.app.ui

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.larkpdf.app.Masukan
import com.larkpdf.app.R
import com.larkpdf.app.Wadah
import com.larkpdf.app.data.Entri
import com.larkpdf.app.data.HasilDokumen
import com.larkpdf.app.data.InfoBerkas
import com.larkpdf.app.data.Pengunduh
import com.larkpdf.app.data.Pindaian
import com.larkpdf.app.data.Pintasan
import com.larkpdf.app.data.TahapOcr
import com.larkpdf.app.ui.alat.Alat
import com.larkpdf.app.ui.alat.AturHalaman
import com.larkpdf.app.ui.alat.Gabung
import com.larkpdf.app.ui.alat.HapusSandi
import com.larkpdf.app.ui.alat.Kompres
import com.larkpdf.app.ui.alat.KenaliTeks
import com.larkpdf.app.ui.alat.PdfKeWord
import com.larkpdf.app.ui.alat.KunciPdf
import com.larkpdf.app.ui.alat.LapisanSibuk
import com.larkpdf.app.ui.alat.Pisah
import com.larkpdf.app.ui.alat.capWaktu
import com.larkpdf.app.ui.alat.pesanGalat
import com.larkpdf.app.ui.banding.Bandingkan
import com.larkpdf.app.ui.banding.TinjauBanding
import com.larkpdf.app.ui.beranda.Berkas
import com.larkpdf.app.ui.beranda.Beranda
import com.larkpdf.app.ui.beranda.FolderLayar
import com.larkpdf.app.ui.beranda.Segmen
import com.larkpdf.app.ui.cari.Cari
import com.larkpdf.app.ui.pembaca.ModeAwal
import com.larkpdf.app.ui.pembaca.Pembaca
import com.larkpdf.app.ui.setelan.Lisensi
import com.larkpdf.app.ui.setelan.ProfilLayar
import com.larkpdf.app.ui.setelan.Setelan
import com.larkpdf.app.ui.tema.Lark
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Sub { LISENSI, PROFIL, FOLDER, GABUNG, PISAH, ATUR, KOMPRES, KUNCI, HAPUS_SANDI, OCR, WORD, BANDINGKAN }

/** Tinjau Bandingkan: perubahan [daftar] (indeks hasil), mulai dari posisi [ke]. */
private data class ArgTinjau(val daftar: List<Int>, val ke: Int, val tumpuk: Boolean)

/** Akar app: layar utama (tab) atau Pembaca. */
@Composable
fun AplikasiLark(wadah: Wadah, masuk: MutableStateFlow<Masukan?>) {
    val context = LocalContext.current
    val lingkup = rememberCoroutineScope()
    var tab by rememberSaveable { mutableStateOf(Tab.BERANDA) }
    var sub by rememberSaveable { mutableStateOf<Sub?>(null) }
    // Pilihan di tab File tetap saat kembali dari Pembaca.
    var segmenBerkas by rememberSaveable { mutableStateOf(Segmen.SEMUA) }
    var folderBerkas by rememberSaveable { mutableStateOf<String?>(null) }
    var dibuka by rememberSaveable { mutableStateOf<String?>(null) }
    var sumberPaksa by rememberSaveable { mutableStateOf<String?>(null) }
    var kueriAwal by rememberSaveable { mutableStateOf<String?>(null) }
    var halamanAwal by rememberSaveable { mutableStateOf<Int?>(null) }
    var modeAwal by rememberSaveable { mutableStateOf<String?>(null) }
    // Masukan layar alat (Pisah/Atur halaman: satu PDF; Gabung: beberapa).
    var alatUri by rememberSaveable { mutableStateOf<String?>(null) }
    var gabungUri by rememberSaveable { mutableStateOf<List<String>>(arrayListOf()) }
    // Tinjau Bandingkan tampil layar penuh (tanpa bilah navigasi), di atas layar Bandingkan.
    var tinjau by remember { mutableStateOf<ArgTinjau?>(null) }
    var terakhirDitinjau by remember { mutableStateOf<Int?>(null) }
    val gulirBanding = rememberLazyListState()
    val sesiBanding by wadah.pembanding.sesi.collectAsState()

    fun buka(uri: Uri, simpanIzin: Boolean, sumber: String? = null, kueri: String? = null, halaman: Int? = null, mode: ModeAwal? = null) {
        if (simpanIzin) {
            // Izin tulis ikut disimpan bila diberikan: anotasi bisa disimpan ke berkas aslinya.
            val resolver = context.contentResolver
            runCatching { resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
                .onFailure { runCatching { resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
        }
        sumberPaksa = sumber
        kueriAwal = kueri
        halamanAwal = halaman
        modeAwal = mode?.name
        dibuka = uri.toString()
    }

    // Berkas dari app lain: izin bacanya disimpan bila boleh. Izin sementara yang hanya-baca
    // (WhatsApp, Gmail, Telegram) = berkasnya disalin, supaya bisa dibuka lagi dari Terbaru, widget,
    // dan pintasan. Yang boleh ditulis dibuka di tempat: anotasi tersimpan ke berkas aslinya.
    var menyalin by remember { mutableStateOf(false) }
    suspend fun siapkanDariLuar(uri: Uri): Pair<Uri, String?> {
        val resolver = context.contentResolver
        val baca = Intent.FLAG_GRANT_READ_URI_PERMISSION
        val tetap = runCatching { resolver.takePersistableUriPermission(uri, baca or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
            .recoverCatching { resolver.takePersistableUriPermission(uri, baca) }
            .isSuccess
        if (tetap) return uri to null
        val bisaTulis = context.checkUriPermission(uri, Process.myPid(), Process.myUid(), Intent.FLAG_GRANT_WRITE_URI_PERMISSION) ==
            PackageManager.PERMISSION_GRANTED
        if (bisaTulis) return uri to null
        val sumber = withContext(Dispatchers.IO) { InfoBerkas.dari(context, uri).sumber }
        val salinan = wadah.penerima.salin(uri) ?: return uri to null
        return salinan to sumber
    }

    /** Tanda sibuk baru tampil bila menyalin lebih lama dari sekejap. */
    suspend fun <T> sambilMenyalin(kerja: suspend () -> T): T = coroutineScope {
        val tanda = launch {
            delay(300)
            menyalin = true
        }
        try {
            kerja()
        } finally {
            tanda.cancel()
            menyalin = false
        }
    }

    fun bukaDariLuar(uri: Uri) {
        lingkup.launch {
            val (u, sumber) = sambilMenyalin { siapkanDariLuar(uri) }
            buka(u, simpanIzin = false, sumber = sumber)
        }
    }

    // Bagikan beberapa PDF: disalin semua, lalu dipilih (buka satu atau gabungkan).
    var diterima by remember { mutableStateOf<List<Diterima>?>(null) }
    fun terimaBanyak(daftar: List<Uri>) {
        lingkup.launch {
            diterima = sambilMenyalin {
                daftar.map { u ->
                    val info = withContext(Dispatchers.IO) { InfoBerkas.dari(context, u) }
                    val (salinan, sumber) = siapkanDariLuar(u)
                    Diterima(salinan, info.nama, sumber ?: info.sumber)
                }
            }
        }
    }

    // Tautan ke PDF: diunduh ke Download/Lark PDF lalu dibuka; nama situsnya jadi sumber di Terbaru.
    var unduhan by remember { mutableStateOf<KeadaanUnduh?>(null) }
    var kerjaUnduh by remember { mutableStateOf<Job?>(null) }
    fun unduhTautan(alamat: Uri) {
        kerjaUnduh?.cancel()
        unduhan = KeadaanUnduh.Berjalan(alamat)
        kerjaUnduh = lingkup.launch {
            try {
                val hasil = wadah.pengunduh.unduh(alamat) { d, t ->
                    lingkup.launch {
                        val k = unduhan
                        if (k is KeadaanUnduh.Berjalan && k.alamat == alamat) unduhan = k.copy(diterima = d, total = t)
                    }
                }
                unduhan = null
                launch { wadah.semuaPdf.muat() }
                buka(hasil.uri, simpanIzin = false, sumber = hasil.host.removePrefix("www."))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Pengunduh.GalatUnduh) {
                unduhan = KeadaanUnduh.Gagal(alamat, e.jenis, e.kode)
            } catch (e: Exception) {
                Log.w("LarkUnduh", "unduhan gagal", e)
                unduhan = KeadaanUnduh.Gagal(alamat, Pengunduh.Galat.JARINGAN, 0)
            }
        }
    }
    BackHandler(enabled = unduhan != null) {
        kerjaUnduh?.cancel()
        unduhan = null
    }
    var dialogTautan by rememberSaveable { mutableStateOf(false) }

    // Alat › Redaksi: pilih PDF lalu buka langsung dalam mode redaksi.
    val pilihRedaksi = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) buka(uri, simpanIzin = true, mode = ModeAwal.REDAKSI)
    }
    val pilihTtd = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) buka(uri, simpanIzin = true, mode = ModeAwal.TTD)
    }
    val pilihSunting = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) buka(uri, simpanIzin = true, mode = ModeAwal.SUNTING)
    }
    val pilihSuntingGambar = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) buka(uri, simpanIzin = true, mode = ModeAwal.GAMBAR)
    }
    val pilihBerkas = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) buka(uri, simpanIzin = true)
    }
    val labelPindaian = stringResource(R.string.sumber_pindaian)
    // Hasil pindai dikenali teksnya dulu (bisa dilewati); gagal/tanpa model = disimpan apa adanya.
    var tahapPindai by remember { mutableStateOf<TahapOcr?>(null) }
    var kerjaOcr by remember { mutableStateOf<Job?>(null) }
    val pindaiDokumen = rememberPemindai { hasil ->
        lingkup.launch {
            val nama = Pindaian.namaBaru(context)
            var tersimpan: Uri? = null
            if (wadah.setelan.ocrPindai.first()) {
                tahapPindai = TahapOcr.Unduh
                val kerja = launch {
                    try {
                        tersimpan = wadah.pengenal.kenali(hasil.toString(), nama, batasUnduhMs = BATAS_UNDUH_OCR) { tahapPindai = it }.uri
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("LarkPindai", "OCR pindaian dilewati", e)
                    }
                }
                kerjaOcr = kerja
                kerja.join()
                kerjaOcr = null
                tahapPindai = null
            }
            val akhir = tersimpan ?: runCatching { Pindaian.simpan(context, hasil, nama) }.getOrNull() ?: return@launch
            wadah.semuaPdf.muat()
            buka(akhir, simpanIzin = false, sumber = labelPindaian)
        }
    }
    val pindai: () -> Unit = {
        wadah.pintasan.laporAksi(Pintasan.PINDAI)
        pindaiDokumen()
    }
    BackHandler(enabled = tahapPindai != null) { kerjaOcr?.cancel() }
    val bukaEntri: (Entri) -> Unit = { buka(Uri.parse(it.uri), simpanIzin = false) }
    val bukaUri: (String, String?) -> Unit = { u, sumber -> buka(Uri.parse(u), simpanIzin = false, sumber = sumber) }
    val bukaHasil: (HasilDokumen, String, Int?) -> Unit = { h, kueri, halaman ->
        buka(Uri.parse(h.uri), simpanIzin = false, sumber = h.sumber, kueri = kueri.takeIf { halaman != null }, halaman = halaman)
    }
    LaunchedEffect(Unit) { wadah.semuaPdf.muat() }
    val labelLark = stringResource(R.string.sumber_lark)
    // PDF baru dari alat: langsung dibuka; kembali dari situ = ke tab Alat.
    val bukaHasilAlat: (Uri) -> Unit = { u ->
        sub = null
        lingkup.launch { wadah.semuaPdf.muat() }
        buka(u, simpanIzin = false, sumber = labelLark)
    }
    // PDF bertanda dari Bandingkan: tutup pembaca = kembali ke hasil Bandingkan.
    val bukaHasilBanding: (Uri) -> Unit = { u ->
        lingkup.launch { wadah.semuaPdf.muat() }
        buka(u, simpanIzin = false, sumber = labelLark)
    }

    // Dari luar (widget, pintasan, "Buka dengan"). Dokumen yang sedang dibaca ditinggalkan lewat
    // jalur keluar Pembaca, jadi perubahan yang belum disimpan ditanyakan dulu.
    var fokusCari by remember { mutableStateOf(false) }
    var mintaKeluar by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun jalankan(m: Masukan) {
        when (m) {
            is Masukan.Buka -> if (m.dariLuar) bukaDariLuar(m.uri) else buka(m.uri, simpanIzin = false)
            is Masukan.Terima -> {
                sub = null
                terimaBanyak(m.uri)
            }
            is Masukan.Unduh -> unduhTautan(m.alamat)
            Masukan.Pindai -> {
                sub = null
                pindai()
            }
            Masukan.Cari -> {
                sub = null
                tab = Tab.CARI
                fokusCari = true
            }
            Masukan.BukaBerkas -> pilihBerkas.launch(arrayOf("application/pdf"))
        }
    }
    LaunchedEffect(masuk) {
        masuk.filterNotNull().collect { m ->
            masuk.value = null
            val terbuka = dibuka
            if (terbuka == null) {
                jalankan(m)
            } else if (!(m is Masukan.Buka && m.uri.toString() == terbuka)) {
                // Dokumen yang sama sudah terbuka = tetap di posisinya; lainnya lewat jalur keluar Pembaca.
                mintaKeluar = {
                    mintaKeluar = null
                    dibuka = null
                    jalankan(m)
                }
            }
        }
    }

    // Tanpa transisi: PDF langsung tampil begitu diketuk (permintaan user 9 Okt).
    Box(Modifier.fillMaxSize().background(Lark.warna.latar)) {
        val uri = dibuka
        if (uri != null) {
            // Satu keadaan pembaca per dokumen (mis. pindah ke salinan beranotasi).
            key(uri) {
                Pembaca(
                    wadah, uri, sumberPaksa,
                    onTutup = { dibuka = null },
                    kueriAwal = kueriAwal,
                    halamanAwal = halamanAwal,
                    modeAwal = modeAwal?.let { m -> ModeAwal.entries.firstOrNull { it.name == m } },
                    onBukaSalinan = { u, h ->
                        lingkup.launch { wadah.semuaPdf.muat() }
                        buka(u, simpanIzin = false, sumber = labelLark, halaman = h)
                    },
                    // Ganti nama memberi URI baru: asal di Terbaru sudah ikut pindah, izinnya sudah disimpan GantiNama.
                    onBukaLagi = { u, h -> buka(u, simpanIzin = false, halaman = h) },
                    mintaKeluar = mintaKeluar,
                    onBatalKeluar = { mintaKeluar = null },
                    onAturHalaman = {
                        dibuka = null
                        alatUri = uri
                        tab = Tab.ALAT
                        sub = Sub.ATUR
                    },
                    onKenaliTeks = {
                        dibuka = null
                        alatUri = uri
                        tab = Tab.ALAT
                        sub = Sub.OCR
                    },
                    onKeWord = {
                        dibuka = null
                        alatUri = uri
                        tab = Tab.ALAT
                        sub = Sub.WORD
                    },
                    onBandingkan = {
                        // Dokumen yang sedang dibaca = versi baru; versi lama dipilih di layar Bandingkan.
                        val p = wadah.pembanding
                        if (p.lama.value == uri) p.lama.value = null
                        p.baru.value = uri
                        dibuka = null
                        tab = Tab.ALAT
                        sub = Sub.BANDINGKAN
                    },
                )
            }
        } else if (tinjau != null && sesiBanding != null) {
            val t = tinjau!!
            key(t) {
                TinjauBanding(sesiBanding!!, t.daftar, t.ke, t.tumpuk, onKembali = {
                    terakhirDitinjau = it
                    tinjau = null
                })
            }
        } else {
            LayarUtama(
                wadah = wadah,
                tab = tab,
                sub = sub,
                onTab = {
                    if (it == Tab.CARI) wadah.pintasan.laporAksi(Pintasan.CARI)
                    tab = it
                    sub = null
                },
                onSub = { sub = it },
                onBuka = bukaEntri,
                onBukaUri = bukaUri,
                segmenBerkas = segmenBerkas,
                folderBerkas = folderBerkas,
                onBerkas = { s, f ->
                    segmenBerkas = s
                    folderBerkas = f
                },
                onMintaCari = {
                    tab = Tab.CARI
                    sub = null
                    fokusCari = true
                },
                onBukaHasil = bukaHasil,
                alatUri = alatUri,
                gabungUri = gabungUri,
                onAlat = { s, satu, banyak ->
                    alatUri = satu
                    gabungUri = ArrayList(banyak)
                    sub = s
                },
                onHasilAlat = bukaHasilAlat,
                onBukaBerkas = { pilihBerkas.launch(arrayOf("application/pdf")) },
                onBukaTautan = { dialogTautan = true },
                onPindai = pindai,
                onRedaksi = { pilihRedaksi.launch(arrayOf("application/pdf")) },
                onTtdDigital = { pilihTtd.launch(arrayOf("application/pdf")) },
                onSuntingTeks = { pilihSunting.launch(arrayOf("application/pdf")) },
                onSuntingGambar = { pilihSuntingGambar.launch(arrayOf("application/pdf")) },
                onTinjauBanding = { daftar, ke, tumpuk -> tinjau = ArgTinjau(daftar, ke, tumpuk) },
                onHasilBanding = bukaHasilBanding,
                gulirBanding = gulirBanding,
                terakhirDitinjau = terakhirDitinjau,
                onTerakhirDipakai = { terakhirDitinjau = null },
                fokusCari = fokusCari,
                onFokusCariDipakai = { fokusCari = false },
            )
        }
        tahapPindai?.let { LapisanKenaliPindaian(it, onLewati = { kerjaOcr?.cancel() }) }
        if (menyalin) LapisanSalin()
        unduhan?.let { k ->
            LapisanUnduh(
                k,
                onBatal = {
                    kerjaUnduh?.cancel()
                    unduhan = null
                },
                onCobaLagi = { unduhTautan(k.alamat) },
                onBrowser = {
                    unduhan = null
                    bukaDiBrowser(context, k.alamat)
                },
            )
        }
    }
    diterima?.let { daftar ->
        LembarDiterima(
            daftar,
            onBuka = { d ->
                diterima = null
                buka(d.uri, simpanIzin = false, sumber = d.sumber)
            },
            onGabung = {
                diterima = null
                gabungUri = ArrayList(daftar.map { it.uri.toString() })
                tab = Tab.ALAT
                sub = Sub.GABUNG
            },
            onTutup = { diterima = null },
        )
    }
    if (dialogTautan) {
        DialogTautan(
            onBuka = { alamat ->
                dialogTautan = false
                unduhTautan(alamat)
            },
            onBatal = { dialogTautan = false },
        )
    }
}

/** Model OCR belum terunduh lebih lama dari ini (mis. tanpa internet): simpan pindaian tanpa OCR. */
private const val BATAS_UNDUH_OCR = 20_000L

@Composable
private fun LayarUtama(
    wadah: Wadah,
    tab: Tab,
    sub: Sub?,
    onTab: (Tab) -> Unit,
    onSub: (Sub?) -> Unit,
    onBuka: (Entri) -> Unit,
    onBukaUri: (uri: String, sumber: String?) -> Unit,
    segmenBerkas: Segmen,
    folderBerkas: String?,
    onBerkas: (Segmen, folder: String?) -> Unit,
    onMintaCari: () -> Unit,
    onBukaHasil: (HasilDokumen, String, Int?) -> Unit,
    alatUri: String?,
    gabungUri: List<String>,
    onAlat: (Sub, String?, List<String>) -> Unit,
    onHasilAlat: (Uri) -> Unit,
    onBukaBerkas: () -> Unit,
    onBukaTautan: () -> Unit,
    onPindai: () -> Unit,
    onRedaksi: () -> Unit,
    onTtdDigital: () -> Unit,
    onSuntingTeks: () -> Unit,
    onSuntingGambar: () -> Unit,
    onTinjauBanding: (List<Int>, Int, Boolean) -> Unit,
    onHasilBanding: (Uri) -> Unit,
    gulirBanding: LazyListState,
    terakhirDitinjau: Int?,
    onTerakhirDipakai: () -> Unit,
    fokusCari: Boolean,
    onFokusCariDipakai: () -> Unit,
) {
    val navBawah = with(LocalDensity.current) { WindowInsets.navigationBars.getBottom(this).toDp() }
    val ruangBawah = PaddingValues(bottom = navBawah + 22.dp + 68.dp + 16.dp)
    val context = LocalContext.current
    val sumberDaya = LocalResources.current
    val lingkup = rememberCoroutineScope()
    var membuatGambar by remember { mutableStateOf(false) }
    val pilihGabung = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { hasil ->
        if (hasil.isNotEmpty()) onAlat(Sub.GABUNG, null, hasil.map { it.toString() })
    }
    var sasaranSatu by rememberSaveable { mutableStateOf(Sub.ATUR) }
    val pilihSatu = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { hasil ->
        if (hasil != null) onAlat(sasaranSatu, hasil.toString(), emptyList())
    }
    val pilihGambar = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAKS_GAMBAR)) { hasil ->
        if (hasil.isEmpty()) return@rememberLauncherForActivityResult
        lingkup.launch {
            membuatGambar = true
            try {
                onHasilAlat(wadah.penyusun.dariGambar(hasil, sumberDaya.getString(R.string.nama_gambar, capWaktu())))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, pesanGalat(e), Toast.LENGTH_LONG).show()
            } finally {
                membuatGambar = false
            }
        }
    }
    // Gulir daftar ke bawah = bilah navigasi menyusut; ke atas (atau pindah layar) = penuh lagi.
    // Hanya gulir yang benar-benar terjadi yang dihitung: daftar pendek tak mengubahnya.
    var navKecil by remember { mutableStateOf(false) }
    LaunchedEffect(sub, tab) { navKecil = false }
    val ambang = with(LocalDensity.current) { 24.dp.toPx() }
    val gulirNav = remember(ambang) {
        object : NestedScrollConnection {
            var jumlah = 0f

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (consumed.y == 0f) return Offset.Zero
                if (jumlah * consumed.y < 0) jumlah = 0f
                jumlah += consumed.y
                if (jumlah < -ambang) navKecil = true
                if (jumlah > ambang) navKecil = false
                return Offset.Zero
            }
        }
    }
    Box(Modifier.fillMaxSize().nestedScroll(gulirNav)) {
        Crossfade(targetState = sub to tab, animationSpec = tween(180), label = "tab") { (s, t) ->
            when (s) {
                Sub.LISENSI -> Lisensi(ruangBawah, onKembali = { onSub(null) })
                Sub.PROFIL -> ProfilLayar(ruangBawah, onKembali = { onSub(null) })
                // Folder dipilih = tab File, tersaring ke folder itu.
                Sub.FOLDER -> FolderLayar(wadah, ruangBawah, onFolder = { jalur, _ ->
                    onBerkas(Segmen.SEMUA, jalur)
                    onTab(Tab.BERKAS)
                }, onKembali = { onSub(null) })
                Sub.GABUNG -> Gabung(wadah, ruangBawah, gabungUri, onHasilAlat, onKembali = { onSub(null) })
                Sub.PISAH -> alatUri?.let { Pisah(wadah, ruangBawah, it, onHasilAlat, onKembali = { onSub(null) }) }
                Sub.ATUR -> alatUri?.let { AturHalaman(wadah, ruangBawah, it, onHasilAlat, onKembali = { onSub(null) }) }
                Sub.KOMPRES -> alatUri?.let { Kompres(wadah, ruangBawah, it, onHasilAlat, onKembali = { onSub(null) }) }
                Sub.KUNCI -> alatUri?.let { KunciPdf(wadah, ruangBawah, it, onHasilAlat, onKembali = { onSub(null) }) }
                Sub.HAPUS_SANDI -> alatUri?.let { HapusSandi(wadah, ruangBawah, it, onHasilAlat, onKembali = { onSub(null) }) }
                Sub.OCR -> alatUri?.let { KenaliTeks(wadah, ruangBawah, it, onHasilAlat, onKembali = { onSub(null) }) }
                Sub.WORD -> alatUri?.let { PdfKeWord(wadah, ruangBawah, it, onKembali = { onSub(null) }) }
                Sub.BANDINGKAN -> Bandingkan(
                    wadah, ruangBawah, gulirBanding, terakhirDitinjau, onTerakhirDipakai,
                    onTinjau = onTinjauBanding, onBuka = onHasilBanding, onKembali = { onSub(null) },
                )
                null -> when (t) {
                    Tab.BERANDA -> Beranda(
                        wadah, ruangBawah, onBuka, onBukaBerkas, onBukaTautan, onPindai,
                        onCari = onMintaCari,
                        onBerkas = { s ->
                            onBerkas(s, null)
                            onTab(Tab.BERKAS)
                        },
                        onFolder = { onSub(Sub.FOLDER) },
                        onIsiFolder = { jalur ->
                            onBerkas(Segmen.SEMUA, jalur)
                            onTab(Tab.BERKAS)
                        },
                    )
                    Tab.BERKAS -> Berkas(
                        wadah, ruangBawah,
                        segmen = segmenBerkas,
                        onSegmen = { onBerkas(it, folderBerkas) },
                        folder = folderBerkas,
                        onFolder = { onBerkas(segmenBerkas, it) },
                        onBuka = onBukaUri,
                        onCari = onMintaCari,
                        onGabung = { daftar -> onAlat(Sub.GABUNG, null, daftar) },
                    )
                    Tab.ALAT -> Alat(
                        wadah, ruangBawah, onPindai,
                        onGambar = { pilihGambar.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        onGabung = { pilihGabung.launch(arrayOf("application/pdf")) },
                        onPisah = {
                            sasaranSatu = Sub.PISAH
                            pilihSatu.launch(arrayOf("application/pdf"))
                        },
                        onAturHalaman = {
                            sasaranSatu = Sub.ATUR
                            pilihSatu.launch(arrayOf("application/pdf"))
                        },
                        onKompres = {
                            sasaranSatu = Sub.KOMPRES
                            pilihSatu.launch(arrayOf("application/pdf"))
                        },
                        onKunci = {
                            sasaranSatu = Sub.KUNCI
                            pilihSatu.launch(arrayOf("application/pdf"))
                        },
                        onHapusSandi = {
                            sasaranSatu = Sub.HAPUS_SANDI
                            pilihSatu.launch(arrayOf("application/pdf"))
                        },
                        onKenaliTeks = {
                            sasaranSatu = Sub.OCR
                            pilihSatu.launch(arrayOf("application/pdf"))
                        },
                        onKeWord = {
                            sasaranSatu = Sub.WORD
                            pilihSatu.launch(arrayOf("application/pdf"))
                        },
                        onRedaksi = onRedaksi,
                        onTtdDigital = onTtdDigital,
                        onSuntingTeks = onSuntingTeks,
                        onSuntingGambar = onSuntingGambar,
                        onBandingkan = { onSub(Sub.BANDINGKAN) },
                    )
                    Tab.CARI -> Cari(wadah, ruangBawah, onBukaHasil, fokusAwal = fokusCari, onFokusDipakai = onFokusCariDipakai)
                    Tab.SETELAN -> Setelan(wadah, ruangBawah, onLisensi = { onSub(Sub.LISENSI) }, onProfil = { onSub(Sub.PROFIL) })
                }
            }
        }
        BilahNavigasi(
            aktif = tab,
            onPilih = onTab,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 22.dp),
            kecil = navKecil,
        )
        if (membuatGambar) LapisanSibuk()
    }
}

/** Batas pemilih foto sistem untuk Gambar ke PDF. */
private const val MAKS_GAMBAR = 100
