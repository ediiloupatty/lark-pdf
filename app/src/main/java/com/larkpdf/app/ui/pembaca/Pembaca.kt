package com.larkpdf.app.ui.pembaca

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.text.format.Formatter
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.larkpdf.app.BuildConfig
import com.larkpdf.app.R
import com.larkpdf.app.Wadah
import com.larkpdf.app.data.TandaTangan
import com.larkpdf.app.data.WarnaHalaman
import com.larkpdf.app.data.ttd.HasilTtd
import com.larkpdf.app.data.ttd.InfoIdentitas
import com.larkpdf.app.ui.BarisIkon
import com.larkpdf.app.ui.alat.LapisanSibuk
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import com.larkpdf.engine.Galat
import com.larkpdf.engine.GalatSunting
import com.larkpdf.engine.GalatMesin
import com.larkpdf.engine.Isian
import com.larkpdf.engine.JenisIsian
import com.larkpdf.engine.Kotak
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

@Composable
fun Pembaca(
    wadah: Wadah,
    uri: String,
    sumberPaksa: String?,
    onTutup: () -> Unit,
    kueriAwal: String? = null,
    halamanAwal: Int? = null,
    onAturHalaman: (() -> Unit)? = null,
    onKenaliTeks: (() -> Unit)? = null,
    onKeWord: (() -> Unit)? = null,
    onBandingkan: (() -> Unit)? = null,
    /** Dibuka dari Alat (Redaksi / Tanda tangan digital / Edit teks): langsung dalam mode itu. */
    modeAwal: ModeAwal? = null,
    /** Anotasi tersimpan sebagai salinan (berkas asli tak bisa ditulis): buka salinannya di halaman ini. */
    onBukaSalinan: (Uri, Int) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val sumberDaya = LocalResources.current
    val lingkup = rememberCoroutineScope()
    val kepadatan = LocalDensity.current.density
    val st = remember(uri) { PembacaState(wadah, context.applicationContext, uri, sumberPaksa, lingkup, halamanAwal).also { it.buka(null) } }
    DisposableEffect(st) { onDispose { st.tutup() } }

    val warnaHalaman by wadah.setelan.warnaHalaman.collectAsState(WarnaHalaman.ASLI)
    val layarMenyala by wadah.setelan.layarMenyala.collectAsState(true)
    val semuaEntri by wadah.terbaru.daftar.collectAsState()
    val penanda = semuaEntri.firstOrNull { it.uri == uri }?.penanda.orEmpty()
    var chrome by remember { mutableStateOf(true) }
    var menu by remember { mutableStateOf(false) }

    // Navigasi
    var lembarNavigasi by remember { mutableStateOf(false) }
    var lembarInfo by remember { mutableStateOf(false) }
    var dialogLompat by remember { mutableStateOf(false) }
    var dialogPenanda by remember { mutableStateOf<Int?>(null) }
    var tautanLuar by remember { mutableStateOf<String?>(null) }
    var kembaliKe by remember { mutableStateOf<Pair<Int, Float>?>(null) }
    var kunciRotasi by remember { mutableStateOf(false) }
    var duaHalaman by remember { mutableStateOf(true) }
    // Dua halaman berdampingan di layar lebar (tablet, HP lipat terbuka), bukan HP biasa yang dimiringkan.
    val jendela = LocalWindowInfo.current.containerSize
    val (lebarDp, tinggiDp) = with(LocalDensity.current) { jendela.width.toDp().value to jendela.height.toDp().value }
    val layarLebar = minOf(lebarDp, tinggiDp) >= 600f && lebarDp >= tinggiDp * 0.8f
    var aksiLompat by remember { mutableStateOf<(suspend (Int, Float) -> Unit)?>(null) }

    // Cari di dokumen
    // Dari hasil Cari: kata yang sama langsung disorot, mulai dari halaman temuan.
    var cariAktif by remember { mutableStateOf(!kueriAwal.isNullOrBlank()) }
    var kueri by remember { mutableStateOf(kueriAwal.orEmpty()) }
    var kueriJalan by remember { mutableStateOf("") }
    val hasilCari = remember { mutableStateListOf<HasilCari>() }
    var hasilAktif by remember { mutableIntStateOf(-1) }
    var mencari by remember { mutableStateOf(false) }

    // Pilih & salin teks
    var pilihan by remember { mutableStateOf<Pilihan?>(null) }
    var targetPilih by remember { mutableStateOf<TitikHalaman?>(null) }
    var waktuPilih by remember { mutableLongStateOf(0L) }

    // Anotasi
    var alat by remember { mutableStateOf<Alat?>(null) }
    var menghapus by remember { mutableStateOf(false) }
    val iStabilo by wadah.setelan.warnaStabilo.collectAsState(0)
    val iPena by wadah.setelan.warnaPena.collectAsState(0)
    val warnaStabilo = PALET_STABILO[iStabilo.coerceIn(0, PALET_STABILO.lastIndex)].warna
    val warnaPena = PALET_PENA[iPena.coerceIn(0, PALET_PENA.lastIndex)].warna
    val tertunda = remember { mutableStateListOf<Tertunda>() }
    var ubahCatatan by remember { mutableStateOf<UbahCatatan?>(null) }
    var ttd by remember { mutableStateOf<TandaTangan?>(null) }
    var tempatTtd by remember { mutableStateOf<TempatTtd?>(null) }
    var lembarTtd by remember { mutableStateOf(false) }
    var dialogKeluar by remember { mutableStateOf<(() -> Unit)?>(null) }
    var menyimpan by remember { mutableStateOf(false) }
    val sibukHapus = remember { AtomicBoolean(false) }

    // Formulir
    var isianAktif by remember { mutableStateOf<IsianAktif?>(null) }
    var teksIsian by remember { mutableStateOf(TextFieldValue("")) }
    var lembarOpsi by remember { mutableStateOf<IsianAktif?>(null) }
    var aksiTunjukkan by remember { mutableStateOf<(suspend (Int, Kotak) -> Unit)?>(null) }
    // Redaksi: tanda dikumpulkan dulu (bisa dihapus/diurung), baru diterapkan ke PDF baru.
    var redaksi by remember { mutableStateOf(modeAwal == ModeAwal.REDAKSI) }
    var caraRedaksi by remember { mutableStateOf(CaraRedaksi.KOTAK) }
    val tanda = remember { mutableStateListOf<TandaRedaksi>() }
    val petaTanda by remember { derivedStateOf { tanda.groupBy({ it.halaman }, { it.kotak }) } }
    var tanyaRedaksi by remember { mutableStateOf(false) }
    var tanyaBuangTanda by remember { mutableStateOf(false) }
    var meredaksi by remember { mutableStateOf(false) }

    fun tambahTanda(peta: Map<Int, List<Kotak>>) {
        for ((h, daftarKotak) in peta) {
            daftarKotak.forEach { k -> if (tanda.none { it.halaman == h && it.kotak == k }) tanda += TandaRedaksi(h, k) }
        }
    }

    fun keluarRedaksi() {
        if (tanda.isEmpty()) redaksi = false else tanyaBuangTanda = true
    }

    // Edit teks: ketuk teks = ubah, ketuk tempat kosong = tambah. Perubahan masuk ke dokumen
    // seperti anotasi (bisa diurungkan, ditulis ke berkas lewat Simpan).
    var suntingTeks by remember { mutableStateOf(modeAwal == ModeAwal.SUNTING) }
    var suntingAktif by remember { mutableStateOf<SuntingAktif?>(null) }
    var teksSunting by remember { mutableStateOf(TextFieldValue("")) }
    var menyunting by remember { mutableStateOf(false) }
    // Peringatan sekali per dokumen: teks dari gambar (OCR) ditutup lalu ditulis ulang;
    // PDF bertanda tangan digital jadi tak sah bila teksnya diubah.
    var tanyaGambar by remember { mutableStateOf<SuntingAktif?>(null) }
    var gambarDisetujui by remember { mutableStateOf(false) }
    var ttdDisetujui by remember { mutableStateOf(false) }

    fun keluarSunting() {
        suntingAktif = null
        suntingTeks = false
    }

    // Tanda tangan digital: pilih identitas → seret kotak tempatnya → konfirmasi → PDF baru.
    var lembarIdentitas by remember { mutableStateOf(modeAwal == ModeAwal.TTD) }
    var ttdDigital by remember { mutableStateOf<InfoIdentitas?>(null) }
    var kotakTtd by remember { mutableStateOf<Pair<Int, Kotak>?>(null) }
    var adaCoretan by remember { mutableStateOf(false) }
    var menandatangani by remember { mutableStateOf(false) }

    val mode = when {
        ttdDigital != null -> ModeSentuh.KOTAK
        redaksi && caraRedaksi == CaraRedaksi.KOTAK -> ModeSentuh.KOTAK
        redaksi -> ModeSentuh.STABILO
        alat == Alat.STABILO && !menghapus -> ModeSentuh.STABILO
        alat == Alat.PENA && !menghapus -> ModeSentuh.PENA
        menghapus && (alat == Alat.STABILO || alat == Alat.PENA) -> ModeSentuh.HAPUS
        else -> ModeSentuh.BACA
    }

    // Baca keras, mode baca, terjemah
    val bacaKeras = remember(st) { BacaKeras(context, st, wadah.setelan, wadah.penerjemah, lingkup) }
    DisposableEffect(bacaKeras) { onDispose { bacaKeras.lepas() } }
    // Biasanya LayananBaca menjaga baca keras tetap jalan di latar. Bila sistem menolaknya,
    // app di latar bisa dibekukan: jeda saja.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { if (!bacaKeras.dilayani) bacaKeras.jeda() }
    var modeBaca by remember { mutableStateOf(false) }
    var teksTerjemah by remember { mutableStateOf<String?>(null) }
    val tujuanTersimpan by wadah.setelan.bahasaTerjemah.collectAsState(null)
    // Tanda tangan digital di PDF ini: diperiksa sekali setelah dibuka (dan setelah disimpan ulang).
    var hasilTtd by remember { mutableStateOf<List<HasilTtd>>(emptyList()) }
    var lembarPeriksaTtd by remember { mutableStateOf(false) }
    LaunchedEffect(st.keadaan is Keadaan.Siap, st.ukuranBita) {
        if (st.keadaan is Keadaan.Siap) hasilTtd = runCatching { st.periksaTtd() }.getOrDefault(emptyList())
    }

    LaunchedEffect(bacaKeras.galat) {
        val g = bacaKeras.galat ?: return@LaunchedEffect
        Toast.makeText(context, if (g == GalatSuara.TAK_ADA_MESIN) R.string.suara_tak_ada else R.string.tanpa_teks_baca, Toast.LENGTH_LONG).show()
        bacaKeras.galat = null
    }
    LaunchedEffect(bacaKeras.suaraKurang) {
        val b = bacaKeras.suaraKurang ?: return@LaunchedEffect
        Toast.makeText(context, sumberDaya.getString(R.string.suara_kurang, b), Toast.LENGTH_LONG).show()
        bacaKeras.suaraKurang = null
    }

    val keadaan = st.keadaan
    val siap = keadaan as? Keadaan.Siap

    /**
     * Ganti kolom teks yang sedang diisi ([baru] null = tutup panel). Isi kolom lama
     * ditulis ke dokumen di belakang; Job-nya ditunggu sebelum menyimpan berkas.
     */
    fun gantiIsian(baru: IsianAktif?): Job? {
        val lama = isianAktif
        val teks = teksIsian.text
        isianAktif = baru
        if (baru != null) {
            teksIsian = teksAwal(baru.isian)
            lingkup.launch { aksiTunjukkan?.invoke(baru.halaman, baru.isian.kotak) }
        }
        return lama?.let { lingkup.launch { st.isiTeks(it.halaman, it.isian, teks) } }
    }

    fun pindahIsian(maju: Boolean) {
        val a = isianAktif ?: return
        lingkup.launch {
            val lain = st.isianTeksLain(a.halaman, a.isian.indeks, maju)
            // Kolom pertama + ▲ = tetap; kolom terakhir + ▼ = selesai.
            if (lain != null || maju) gantiIsian(lain)
        }
    }

    /** Ketuk kolom formulir: teks = panel isian, centang/radio = langsung, menu/daftar = lembar opsi. */
    fun pakaiIsian(halaman: Int, isian: Isian) {
        when (isian.jenis) {
            JenisIsian.TEKS -> gantiIsian(IsianAktif(halaman, isian))
            JenisIsian.CENTANG, JenisIsian.RADIO -> {
                gantiIsian(null)
                lingkup.launch { st.ketukIsian(halaman, isian) }
            }
            JenisIsian.MENU, JenisIsian.DAFTAR -> {
                gantiIsian(null)
                lembarOpsi = IsianAktif(halaman, isian)
            }
        }
    }

    fun mulaiSunting(t: TitikHalaman) {
        lingkup.launch {
            val p = st.potonganTeks(t.halaman, t.fx, t.fy)
            val aktif = when {
                p == null -> null.also { Toast.makeText(context, R.string.sunting_galat, Toast.LENGTH_SHORT).show() }
                p.galat == null -> SuntingAktif(t.halaman, p, t.fx, t.fy)
                p.galat == GalatSunting.TAK_ADA -> SuntingAktif(t.halaman, null, t.fx, t.fy)
                else -> null.also { Toast.makeText(context, R.string.sunting_galat_tak_bisa, Toast.LENGTH_SHORT).show() }
            } ?: return@launch
            if (aktif.potongan?.gambar == true && !gambarDisetujui) {
                tanyaGambar = aktif
                return@launch
            }
            suntingAktif = aktif
            teksSunting = aktif.teksAwal()
            aksiTunjukkan?.invoke(aktif.halaman, aktif.kotak)
        }
    }

    fun terapkanSunting() {
        val a = suntingAktif ?: return
        if (menyunting) return
        val teks = teksSunting.text.trim()
        if (a.potongan == null && teks.isEmpty()) {
            suntingAktif = null
            return
        }
        lingkup.launch {
            menyunting = true
            try {
                val h = if (a.potongan != null) st.suntingTeks(a.halaman, a.potongan, teks) else st.tambahTeks(a.halaman, a.fx, a.fy, teks)
                val pesan = if (h == null) sumberDaya.getString(R.string.sunting_galat) else pesanSunting(sumberDaya, h)
                if (pesan != null) Toast.makeText(context, pesan, Toast.LENGTH_LONG).show()
                else if (suntingAktif === a) suntingAktif = null
            } finally {
                menyunting = false
            }
        }
    }

    // Meninggalkan dokumen dengan anotasi belum disimpan: tanya dulu.
    fun keluar(aksi: () -> Unit) {
        val tulis = gantiIsian(null)
        lingkup.launch {
            tulis?.join()
            if (st.berubah) dialogKeluar = aksi else aksi()
        }
    }

    /** Simpan ke berkas; [lalu] menerima URI berkas yang memuat perubahan (asli atau salinan). */
    fun simpan(lalu: ((String) -> Unit)?) {
        if (menyimpan) return
        val tulis = gantiIsian(null)
        val namaSalinan = sumberDaya.getString(R.string.nama_beranotasi, st.nama.removeSuffix(".pdf").removeSuffix(".PDF"))
        lingkup.launch {
            menyimpan = true
            try {
                tulis?.join()
                when (val hasil = st.simpan(namaSalinan)) {
                    HasilSimpan.DiTempat -> {
                        Toast.makeText(context, R.string.tersimpan, Toast.LENGTH_SHORT).show()
                        lalu?.invoke(st.uri)
                    }
                    is HasilSimpan.Salinan -> {
                        Toast.makeText(context, R.string.disimpan_salinan, Toast.LENGTH_LONG).show()
                        if (lalu != null) lalu(hasil.uri.toString()) else onBukaSalinan(hasil.uri, st.halamanKini)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, R.string.gagal_simpan, Toast.LENGTH_LONG).show()
            } finally {
                menyimpan = false
            }
        }
    }

    fun pilihAlat(a: Alat) {
        pilihan = null
        tempatTtd = null
        menghapus = false
        if (alat == a) {
            alat = null
            return
        }
        alat = a
        chrome = true
        if (a == Alat.TTD) {
            lingkup.launch {
                val tersimpan = wadah.tandaTangan.muat()
                if (tersimpan == null) lembarTtd = true else ttd = tersimpan
            }
        }
    }

    BackHandler {
        when {
            suntingAktif != null -> suntingAktif = null
            isianAktif != null -> gantiIsian(null)
            pilihan != null -> pilihan = null
            alat != null -> {
                alat = null
                tempatTtd = null
                menghapus = false
            }
            cariAktif -> {
                cariAktif = false
                kueri = ""
            }
            ttdDigital != null -> ttdDigital = null
            suntingTeks -> keluarSunting()
            redaksi -> keluarRedaksi()
            bacaKeras.aktif -> bacaKeras.tutup()
            else -> keluar(onTutup)
        }
    }

    val view = LocalView.current
    DisposableEffect(layarMenyala) {
        view.keepScreenOn = layarMenyala
        onDispose { view.keepScreenOn = false }
    }
    // Kepala disembunyikan = layar penuh; bilah sistem muncul sementara dengan usap tepi.
    val layarPenuh = siap != null && !chrome && !cariAktif && pilihan == null && alat == null && isianAktif == null && !modeBaca && !redaksi && ttdDigital == null && !suntingTeks
    DisposableEffect(layarPenuh) {
        val kendali = context.cariActivity()?.window?.let { WindowCompat.getInsetsController(it, view) }
        if (kendali != null) {
            kendali.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (layarPenuh) kendali.hide(WindowInsetsCompat.Type.systemBars()) else kendali.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { kendali?.show(WindowInsetsCompat.Type.systemBars()) }
    }
    DisposableEffect(kunciRotasi) {
        val activity = context.cariActivity()
        activity?.requestedOrientation = if (kunciRotasi) ActivityInfo.SCREEN_ORIENTATION_LOCKED else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        onDispose { activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }

    Box(Modifier.fillMaxSize().background(Lark.warna.latar)) {
        if (siap != null) {
            val ganda = layarLebar && duaHalaman
            val tata = remember(siap, ganda) { Tata(siap.ukuran, ganda) }
            val daftar = remember(st) { LazyListState(firstVisibleItemIndex = tata.baris(st.halamanAwal.coerceIn(0, maxOf(0, siap.jumlah - 1)))) }
            val kamera = remember(st, tata) { Kamera(tata, st.zoomAwal) }
            var tataTerpasang by remember(st) { mutableStateOf(tata) }
            var dipulihkan by remember(st) { mutableStateOf(false) }
            LaunchedEffect(tata) {
                // Susunan berganti (layar diputar/dibuka): halaman yang sedang dibaca tetap di atas.
                if (tataTerpasang !== tata) {
                    daftar.scrollToItem(tata.baris(st.halamanKini))
                    tataTerpasang = tata
                }
            }
            LaunchedEffect(daftar, kamera) {
                // Pulihkan posisi di dalam halaman setelah tata letak pertama terukur.
                withFrameNanos { }
                if (!dipulihkan) {
                    dipulihkan = true
                    if (st.fyAwal > 0.001f) kamera.lompat(daftar, st.halamanAwal, st.fyAwal)
                }
                snapshotFlow { Triple(daftar.firstVisibleItemIndex, daftar.firstVisibleItemScrollOffset, kamera.zoom) }
                    .distinctUntilChanged()
                    .collectLatest {
                        delay(600)
                        val (h, fy) = kamera.posisi(daftar)
                        st.simpanPosisi(h, fy, kamera.zoom)
                    }
            }
            LaunchedEffect(kamera) {
                aksiLompat = { h, fy ->
                    kembaliKe = kamera.posisi(daftar)
                    kamera.lompat(daftar, h, fy)
                }
                aksiTunjukkan = { h, k -> kamera.tunjukkan(daftar, h, k) }
            }
            // Tautan halaman teratas disiapkan lebih dulu supaya ketukan langsung terjawab.
            LaunchedEffect(daftar, tata) {
                snapshotFlow { daftar.firstVisibleItemIndex }.distinctUntilChanged().collectLatest { b ->
                    val r = tata.halaman(b)
                    st.halamanKini = r.first
                    r.forEach { st.tautan(it) }
                }
            }

            // Cari bertahap: halaman demi halaman, hasil muncul sambil berjalan.
            LaunchedEffect(kueri, cariAktif) {
                if (!cariAktif) {
                    kueriJalan = ""
                    return@LaunchedEffect
                }
                delay(350)
                kueriJalan = kueri.trim()
            }
            LaunchedEffect(kueriJalan) {
                hasilCari.clear()
                hasilAktif = -1
                if (kueriJalan.isEmpty()) return@LaunchedEffect
                mencari = true
                val mulai = kamera.halamanAtas(daftar)
                for (i in 0 until siap.jumlah) {
                    st.cari(i, kueriJalan).forEach { hasilCari.add(HasilCari(i, it)) }
                    if (hasilAktif < 0) {
                        val pertama = hasilCari.indexOfFirst { it.halaman >= mulai }
                        if (pertama >= 0) hasilAktif = pertama
                    }
                }
                if (hasilAktif < 0 && hasilCari.isNotEmpty()) hasilAktif = 0
                mencari = false
            }
            LaunchedEffect(hasilAktif) {
                hasilCari.getOrNull(hasilAktif)?.let { kamera.tunjukkan(daftar, it.halaman, it.kotak.first()) }
            }
            val sorotan by remember {
                derivedStateOf {
                    val aktif = hasilAktif
                    val peta = HashMap<Int, MutableList<Pair<Kotak, Boolean>>>()
                    hasilCari.forEachIndexed { n, h ->
                        val daftarKotak = peta.getOrPut(h.halaman) { mutableListOf() }
                        h.kotak.forEach { daftarKotak.add(it to (n == aktif)) }
                    }
                    peta as Map<Int, List<Pair<Kotak, Boolean>>>
                }
            }

            // Kalimat yang dibacakan disorot dan diikuti, sampai pengguna menggulir sendiri.
            val bacaan = bacaKeras.kini
            val sorotanSemua = remember(sorotan, bacaan) {
                if (bacaan == null || bacaan.kotak.isEmpty()) {
                    sorotan
                } else {
                    sorotan + (bacaan.halaman to sorotan[bacaan.halaman].orEmpty() + bacaan.kotak.map { it to true })
                }
            }
            val diseret by daftar.interactionSource.collectIsDraggedAsState()
            LaunchedEffect(diseret) { if (diseret) bacaKeras.ikut = false }
            LaunchedEffect(kamera) {
                snapshotFlow { bacaKeras.kini }.filterNotNull().collectLatest { b ->
                    if (bacaKeras.ikut && !modeBaca && b.kotak.isNotEmpty()) kamera.ikuti(daftar, b.halaman, b.kotak.first())
                }
            }

            // Seret memperluas pilihan, boleh sampai halaman lain. Null = titik tak mengenai teks.
            suspend fun perluas(p: Pilihan, t: TitikHalaman): Pilihan? {
                var idx = st.karakterDi(t.halaman, t.fx, t.fy)
                if (idx < 0) return null
                // Jari yang bergeser sedikit ke atas/bawah tak boleh memindah ujung pilihan ke baris
                // lain: baris baru dipakai hanya bila jari sudah benar-benar di baris itu.
                val ujung = if (PosTeks(t.halaman, idx) >= p.jangkarAwal) p.akhir else p.awal
                if (ujung.halaman == t.halaman && idx != ujung.indeks) {
                    val lama = st.kotakTeks(t.halaman, ujung.indeks, 1).firstOrNull()
                    val baru = st.kotakTeks(t.halaman, idx, 1).firstOrNull()
                    if (lama != null && baru != null && !sebaris(lama, baru)) {
                        val tengah = (lama.y0 + lama.y1) / 2
                        if (abs(t.fy - tengah) < (lama.y1 - lama.y0) * 0.9f) {
                            val tetap = st.karakterDi(t.halaman, t.fx, tengah)
                            if (tetap >= 0) idx = tetap
                        }
                    }
                }
                val pos = PosTeks(t.halaman, idx)
                val (awal, akhir) = if (pos >= p.jangkarAwal) p.jangkarAwal to maxOf(pos, p.jangkarAkhir) else pos to p.jangkarAkhir
                if (awal == p.awal && akhir == p.akhir) return p
                if (akhir.halaman - awal.halaman >= MAKS_HALAMAN_PILIH) return null
                return p.copy(awal = awal, akhir = akhir, kotak = st.kotakPilihan(awal, akhir))
            }
            LaunchedEffect(st) {
                snapshotFlow { targetPilih }.filterNotNull().collectLatest { t ->
                    val p = pilihan ?: return@collectLatest
                    perluas(p, t)?.let { if (it !== p) pilihan = it }
                }
            }

            fun stabilo(p: Pilihan) {
                val warna = warnaStabilo
                val sorot = p.kotak.filterValues { it.isNotEmpty() }.map { (h, k) -> SorotTertunda(h, k, warna) }
                tertunda += sorot
                lingkup.launch {
                    if (st.tambahStabilo(p.kotak, warna.toArgb())) {
                        sorot.forEach { it.versi = st.versi[it.halaman] ?: 0 }
                    } else {
                        tertunda.removeAll(sorot)
                    }
                }
            }

            // Tanda tangan baru: ditaruh di tengah layar, selebar 40% halaman.
            LaunchedEffect(alat, ttd, tempatTtd == null) {
                val t = ttd
                if (alat != Alat.TTD || t == null || tempatTtd != null) return@LaunchedEffect
                val tengah = kamera.titik(daftar, androidx.compose.ui.geometry.Offset(kamera.lebarViewport / 2f, kamera.tinggiViewport / 2f))
                val h = tengah?.halaman ?: kamera.halamanAtas(daftar)
                val lebar = 0.4f
                val tinggiF = lebar * tata.rasio(h) / t.rasio
                tempatTtd = TempatTtd(h, 0.5f - lebar / 2, ((tengah?.fy ?: 0.3f) - tinggiF / 2).coerceIn(0f, (1f - tinggiF).coerceAtLeast(0f)), lebar)
            }

            fun tempelTtd() {
                val t = ttd ?: return
                val p = tempatTtd ?: return
                val tinggiF = p.lebar * tata.rasio(p.halaman) / t.rasio
                val garis = t.garis.map { g -> FloatArray(g.size) { i -> if (i % 2 == 0) p.x + g[i] * p.lebar else p.y + g[i] * tinggiF } }
                val lebarPt = siap.ukuran.getOrNull(p.halaman)?.first ?: 612f
                val tebal = (p.lebar * lebarPt * TEBAL_TTD_RELATIF).coerceIn(0.6f, 4f)
                val goresan = garis.map { g ->
                    Goresan(p.halaman, WARNA_TTD, tebal).also { gr -> for (i in 0 until g.size / 2) gr.titik += androidx.compose.ui.geometry.Offset(g[i * 2], g[i * 2 + 1]) }
                }
                tertunda += goresan
                tempatTtd = null
                alat = null
                lingkup.launch {
                    if (st.tambahTinta(p.halaman, garis.map { haluskan(it, 1) }, WARNA_TTD.toArgb(), tebal)) {
                        goresan.forEach { it.versi = st.versi[p.halaman] ?: 0 }
                    } else {
                        tertunda.removeAll(goresan)
                    }
                }
            }

            DaftarHalaman(
                st, siap, daftar, kamera, warnaHalaman, sorotanSemua, pilihan,
                mode = mode,
                warnaPilih = when {
                    mode != ModeSentuh.STABILO -> WARNA_PILIHAN
                    redaksi -> WARNA_PILIH_REDAKSI
                    else -> warnaStabilo
                },
                tertunda = tertunda,
                warnaGores = warnaPena,
                onGores = { g ->
                    if (g.titik.size >= 2) {
                        tertunda += g
                        val xy = FloatArray(g.titik.size * 2) { i -> if (i % 2 == 0) g.titik[i / 2].x else g.titik[i / 2].y }
                        lingkup.launch {
                            if (st.tambahTinta(g.halaman, listOf(haluskan(xy)), g.warna.toArgb(), g.tebalPt)) {
                                g.versi = st.versi[g.halaman] ?: 0
                            } else {
                                tertunda.remove(g)
                            }
                        }
                    }
                },
                onHapusDi = { t, radius ->
                    if (sibukHapus.compareAndSet(false, true)) {
                        lingkup.launch {
                            try {
                                st.hapusDi(t.halaman, t.fx, t.fy, radius)
                            } finally {
                                sibukHapus.set(false)
                            }
                        }
                    }
                },
                onStabiloSelesai = {
                    lingkup.launch {
                        val p0 = pilihan ?: return@launch
                        val p = targetPilih?.let { perluas(p0, it) } ?: p0
                        pilihan = null
                        targetPilih = null
                        if (redaksi) tambahTanda(p.kotak) else stabilo(p)
                    }
                },
                onStabiloBatal = {
                    pilihan = null
                    targetPilih = null
                },
                onTergambar = { h, v -> tertunda.removeAll { it.halaman == h && it.versi <= v } },
                fokus = isianAktif?.let { it.halaman to it.isian.kotak } ?: suntingAktif?.let { it.halaman to it.kotak },
                tandaRedaksi = if (redaksi) petaTanda else emptyMap(),
                onKotak = { h, k -> if (ttdDigital != null) kotakTtd = h to k else tanda += TandaRedaksi(h, k) },
                gayaKotakTtd = ttdDigital != null,
                onKetuk = { titik ->
                    // Kelonggaran ±8 dp di sekitar kotak tautan/catatan, dalam pecahan lebar halaman.
                    val longgar = titik?.let { 8f * kepadatan / kamera.lebarHalamanPx(it.halaman).coerceAtLeast(1f) } ?: 0f
                    when {
                        // Edit teks: ketuk teks lain = pindah ke situ; ketuk di luar halaman = tutup panel.
                        suntingTeks -> if (titik == null) suntingAktif = null else if (!menyunting) mulaiSunting(titik)
                        pilihan != null -> if (SystemClock.uptimeMillis() - waktuPilih > 600) pilihan = null
                        // Ketuk tanda redaksi = buang tanda itu.
                        redaksi -> if (titik != null) {
                            val i = tanda.indexOfLast {
                                it.halaman == titik.halaman && titik.fx in it.kotak.x0..it.kotak.x1 && titik.fy in it.kotak.y0..it.kotak.y1
                            }
                            if (i >= 0) tanda.removeAt(i)
                        }
                        alat == Alat.CATATAN -> if (titik != null) {
                            lingkup.launch {
                                val c = st.catatanDi(titik, longgar)
                                ubahCatatan = if (c != null) UbahCatatan(titik.halaman, 0f, 0f, c.indeks, c.teks) else UbahCatatan(titik.halaman, titik.fx, titik.fy, null, "")
                            }
                        }
                        alat == Alat.TTD -> {
                            // Ketuk halaman = pindahkan tanda tangan ke situ.
                            val t = ttd
                            val p = tempatTtd
                            if (titik != null && t != null && p != null) {
                                val tinggiF = p.lebar * tata.rasio(titik.halaman) / t.rasio
                                tempatTtd = p.copy(
                                    halaman = titik.halaman,
                                    x = (titik.fx - p.lebar / 2).coerceIn(0f, (1f - p.lebar).coerceAtLeast(0f)),
                                    y = (titik.fy - tinggiF / 2).coerceIn(0f, (1f - tinggiF).coerceAtLeast(0f)),
                                )
                            }
                        }
                        alat != null -> Unit
                        titik == null -> if (isianAktif != null) gantiIsian(null) else chrome = !chrome
                        else -> lingkup.launch {
                            // Formulir lebih dulu: kolom yang bisa diisi menang atas tautan/catatan di bawahnya.
                            val f = st.isianDi(titik, longgar / 2)
                            if (f != null && f.bisaDiubah) {
                                pakaiIsian(titik.halaman, f)
                                return@launch
                            }
                            if (isianAktif != null) {
                                gantiIsian(null)
                                return@launch
                            }
                            val c = st.catatanDi(titik, longgar)
                            if (c != null) {
                                ubahCatatan = UbahCatatan(titik.halaman, 0f, 0f, c.indeks, c.teks)
                                return@launch
                            }
                            val t = st.tautanDi(titik, longgar)
                            when {
                                t == null -> chrome = !chrome
                                t.alamat != null -> tautanLuar = t.alamat
                                else -> aksiLompat?.invoke(t.halaman, t.fy)
                            }
                        }
                    }
                },
                onPilihMulai = { t ->
                    targetPilih = null
                    if (suntingTeks) return@DaftarHalaman
                    lingkup.launch {
                        val idx = st.karakterDi(t.halaman, t.fx, t.fy)
                        if (idx < 0) return@launch
                        val teks = st.teksHalaman(t.halaman)
                        var a = idx
                        var b = idx
                        while (a > 0 && teks.getOrNull(a - 1)?.isLetterOrDigit() == true) a--
                        while (b < teks.length - 1 && teks.getOrNull(b + 1)?.isLetterOrDigit() == true) b++
                        waktuPilih = SystemClock.uptimeMillis()
                        val awal = PosTeks(t.halaman, a)
                        val akhir = PosTeks(t.halaman, b)
                        pilihan = Pilihan(awal, akhir, awal, akhir, mapOf(t.halaman to st.kotakTeks(t.halaman, a, b - a + 1)))
                    }
                },
                onPilihSeret = { targetPilih = it },
            )
            AnimatedVisibility(chrome && siap.jumlah > 3 && pilihan == null && mode == ModeSentuh.BACA && isianAktif == null, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.CenterEnd)) {
                Penggeser(daftar, tata)
            }
            AnimatedVisibility(chrome || cariAktif || redaksi || ttdDigital != null || suntingTeks, enter = fadeIn(), exit = fadeOut()) {
                if (cariAktif) {
                    KepalaCari(
                        kueri = kueri,
                        onKueri = { kueri = it },
                        onKirim = { kueriJalan = kueri.trim() },
                        posisi = when {
                            kueriJalan.isEmpty() -> null
                            hasilCari.isEmpty() && mencari -> "…"
                            hasilCari.isEmpty() -> "0"
                            else -> "${hasilAktif + 1} / ${hasilCari.size}" + if (mencari) "…" else ""
                        },
                        onSebelumnya = { if (hasilCari.isNotEmpty()) hasilAktif = (hasilAktif - 1 + hasilCari.size) % hasilCari.size },
                        onBerikutnya = { if (hasilCari.isNotEmpty()) hasilAktif = (hasilAktif + 1) % hasilCari.size },
                        onTutup = {
                            cariAktif = false
                            kueri = ""
                        },
                    )
                } else if (ttdDigital != null) {
                    KepalaTtd(ttdDigital?.nama.orEmpty(), onTutup = { ttdDigital = null })
                } else if (suntingTeks) {
                    KepalaSunting(st.berubah, onTutup = ::keluarSunting, onSimpan = { simpan(null) })
                } else if (redaksi) {
                    KepalaRedaksi(tanda.size, onTutup = ::keluarRedaksi, onTerapkan = { tanyaRedaksi = true })
                } else {
                    val kini by remember(tata) { derivedStateOf { tata.halaman(daftar.firstVisibleItemIndex).first + 1 } }
                    Kepala(
                        st.nama, "$kini / ${siap.jumlah}",
                        onKembali = { keluar(onTutup) },
                        onPosisi = { dialogLompat = true },
                        onSimpan = if (st.berubah) ({ simpan(null) }) else null,
                        ttd = hasilTtd,
                        onTtd = { lembarPeriksaTtd = true },
                    )
                }
            }
            val tandaTangan = ttd
            val tempat = tempatTtd
            if (alat == Alat.TTD && tandaTangan != null && tempat != null) {
                kamera.kotakHalaman(daftar, tempat.halaman)?.let { kotak ->
                    HantuTtd(tandaTangan, tempat, kotak, tata.rasio(tempat.halaman), onUbah = { tempatTtd = it })
                }
            }
            AnimatedVisibility(
                (chrome || alat != null || redaksi || ttdDigital != null || suntingTeks) && !cariAktif && (pilihan == null || alat != null || redaksi) &&
                    isianAktif == null && suntingAktif == null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                Column(
                    Modifier.navigationBarsPadding().padding(bottom = 26.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    when (alat) {
                        Alat.STABILO, Alat.PENA -> {
                            val stab = alat == Alat.STABILO
                            PaletAlat(
                                palet = if (stab) PALET_STABILO else PALET_PENA,
                                dipilih = if (stab) iStabilo else iPena,
                                onWarna = { i ->
                                    menghapus = false
                                    lingkup.launch { if (stab) wadah.setelan.aturWarnaStabilo(i) else wadah.setelan.aturWarnaPena(i) }
                                },
                                menghapus = menghapus,
                                onPenghapus = { menghapus = !menghapus },
                                petunjuk = null,
                                bisaUrung = st.bisaUrung,
                                onUrung = { lingkup.launch { st.urungkan() } },
                            )
                        }
                        Alat.CATATAN -> PaletAlat(
                            palet = null, dipilih = 0, onWarna = {}, menghapus = false, onPenghapus = null,
                            petunjuk = stringResource(R.string.ketuk_halaman),
                            bisaUrung = st.bisaUrung,
                            onUrung = { lingkup.launch { st.urungkan() } },
                        )
                        Alat.TTD -> if (tempatTtd != null) {
                            PaletTtd(
                                onBatal = {
                                    tempatTtd = null
                                    alat = null
                                },
                                onGambarUlang = { lembarTtd = true },
                                onTempel = ::tempelTtd,
                            )
                        }
                        null -> Unit
                    }
                    when {
                        ttdDigital != null -> PaletAlat(
                            palet = null, dipilih = 0, onWarna = {}, menghapus = false, onPenghapus = null,
                            petunjuk = stringResource(R.string.ttd_petunjuk),
                            bisaUrung = false,
                            onUrung = {},
                        )
                        suntingTeks -> PaletAlat(
                            palet = null, dipilih = 0, onWarna = {}, menghapus = false, onPenghapus = null,
                            petunjuk = stringResource(R.string.sunting_petunjuk),
                            bisaUrung = st.bisaUrung,
                            onUrung = { lingkup.launch { st.urungkan() } },
                        )
                        redaksi -> KapsulRedaksi(
                            caraRedaksi,
                            onCara = {
                                caraRedaksi = it
                                pilihan = null
                            },
                            bisaUrung = tanda.isNotEmpty(),
                            onUrung = { tanda.removeLastOrNull() },
                            onCari = {
                                pilihan = null
                                cariAktif = true
                            },
                        )
                        bacaKeras.aktif -> KapsulBacaKeras(bacaKeras)
                        else -> KapsulAlat(alat, onAlat = ::pilihAlat, onMenu = { menu = true })
                    }
                }
            }
            suntingAktif?.let { a ->
                PanelSunting(
                    aktif = a,
                    teks = teksSunting,
                    onTeks = { teksSunting = it },
                    sibuk = menyunting,
                    onTerapkan = ::terapkanSunting,
                    onBatal = { suntingAktif = null },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
            isianAktif?.let { a ->
                PanelIsian(
                    isian = a.isian,
                    teks = teksIsian,
                    onTeks = { teksIsian = it },
                    onSebelumnya = { pindahIsian(false) },
                    onBerikutnya = { pindahIsian(true) },
                    onSelesai = { gantiIsian(null) },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
            kembaliKe?.let { (h, fy) ->
                AnimatedVisibility(chrome, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter)) {
                    ChipKembali(
                        halaman = h,
                        onClick = {
                            kembaliKe = null
                            lingkup.launch { kamera.lompat(daftar, h, fy) }
                        },
                        onTutup = { kembaliKe = null },
                    )
                }
            }
            // Cari dalam mode redaksi: semua temuan bisa ditandai sekaligus.
            if (redaksi && cariAktif && hasilCari.isNotEmpty() && !mencari) {
                ChipRedaksiSemua(
                    hasilCari.size,
                    onClick = {
                        tambahTanda(hasilCari.groupBy({ it.halaman }, { it.kotak }).mapValues { (_, k) -> k.flatten() })
                        cariAktif = false
                        kueri = ""
                    },
                    modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 68.dp),
                )
            }
            pilihan?.takeIf { mode != ModeSentuh.STABILO }?.let { p ->
                BilahPilihan(
                    modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 68.dp),
                    onStabilo = {
                        stabilo(p)
                        pilihan = null
                    },
                    onSalin = {
                        lingkup.launch {
                            val teks = st.teksPilihan(p.awal, p.akhir)
                            context.getSystemService(ClipboardManager::class.java)
                                ?.setPrimaryClip(ClipData.newPlainText(st.nama, teks))
                            // Android 13+ menampilkan konfirmasinya sendiri.
                            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                                Toast.makeText(context, R.string.disalin, Toast.LENGTH_SHORT).show()
                            }
                            pilihan = null
                        }
                    },
                    onTerjemah = {
                        lingkup.launch {
                            teksTerjemah = st.teksPilihan(p.awal, p.akhir)
                            pilihan = null
                        }
                    },
                    onBatal = { pilihan = null },
                )
            }
            if (modeBaca) {
                ModeBaca(wadah, st, siap.jumlah, st.halamanKini, warnaHalaman, bacaKeras, onTutup = { h ->
                    modeBaca = false
                    lingkup.launch { kamera.lompat(daftar, h) }
                })
            }
        } else {
            Kepala(st.nama, null, onKembali = onTutup)
        }
        if (menyimpan || meredaksi || menandatangani) LapisanSibuk()

        when (keadaan) {
            is Keadaan.PerluSandi -> DialogSandi(keadaan.salah, onBuka = { sandi, ingat -> st.buka(sandi, ingat) }, onBatal = onTutup)
            is Keadaan.Gagal -> Gagal(keadaan.galat, onCobaLagi = { st.buka(null) }, modifier = Modifier.align(Alignment.Center))
            else -> Unit
        }
    }

    if (menu && siap != null) {
        val kini = st.halamanKini
        LembarDokumen(
            wadah, st, siap.jumlah, warnaHalaman,
            bertanda = penanda.any { it.halaman == kini },
            kunciRotasi = kunciRotasi,
            duaHalaman = duaHalaman.takeIf { layarLebar },
            onAturHalaman = onAturHalaman?.let { aksi ->
                {
                    menu = false
                    keluar(aksi)
                }
            },
            onTtdDigital = {
                menu = false
                pilihan = null
                alat = null
                tempatTtd = null
                menghapus = false
                cariAktif = false
                redaksi = false
                keluarSunting()
                if (bacaKeras.aktif) bacaKeras.tutup()
                lembarIdentitas = true
            },
            onRedaksi = {
                menu = false
                pilihan = null
                alat = null
                tempatTtd = null
                menghapus = false
                cariAktif = false
                keluarSunting()
                if (bacaKeras.aktif) bacaKeras.tutup()
                redaksi = true
                chrome = true
            },
            onSuntingTeks = {
                menu = false
                pilihan = null
                alat = null
                tempatTtd = null
                menghapus = false
                cariAktif = false
                redaksi = false
                gantiIsian(null)
                if (bacaKeras.aktif) bacaKeras.tutup()
                suntingTeks = true
                chrome = true
            },
            onKenaliTeks = onKenaliTeks?.let { aksi ->
                {
                    menu = false
                    keluar(aksi)
                }
            },
            onKeWord = onKeWord?.let { aksi ->
                {
                    menu = false
                    keluar(aksi)
                }
            },
            onBandingkan = onBandingkan?.let { aksi ->
                {
                    menu = false
                    keluar(aksi)
                }
            },
            onDuaHalaman = { duaHalaman = !duaHalaman },
            onModeBaca = {
                menu = false
                pilihan = null
                alat = null
                tempatTtd = null
                cariAktif = false
                modeBaca = true
            },
            onBacaKeras = {
                menu = false
                pilihan = null
                alat = null
                tempatTtd = null
                menghapus = false
                chrome = true
                bacaKeras.mulai(st.halamanKini)
            },
            onCari = {
                menu = false
                pilihan = null
                cariAktif = true
                chrome = true
            },
            onNavigasi = {
                menu = false
                lembarNavigasi = true
            },
            onLompat = {
                menu = false
                dialogLompat = true
            },
            onPenanda = { bertanda ->
                menu = false
                if (bertanda) st.hapusPenanda(kini) else dialogPenanda = kini
            },
            onKunciRotasi = { kunciRotasi = !kunciRotasi },
            onBagikan = {
                menu = false
                if (st.berubah) {
                    simpan { u -> lingkup.launch { AksiDokumen.bagikan(context, u, st.nama) } }
                } else {
                    lingkup.launch { AksiDokumen.bagikan(context, st.uri, st.nama) }
                }
            },
            onCetak = {
                menu = false
                if (st.berubah) simpan { u -> AksiDokumen.cetak(context, u, st.nama, siap.jumlah) } else AksiDokumen.cetak(context, st.uri, st.nama, siap.jumlah)
            },
            onInfo = {
                menu = false
                lembarInfo = true
            },
            onTutup = { menu = false },
        )
    }
    if (siap != null) {
        if (lembarNavigasi) {
            LembarNavigasi(
                isi = st.isi.orEmpty(),
                penanda = penanda,
                halamanKini = st.halamanKini,
                onPilih = { h, fy ->
                    lembarNavigasi = false
                    lingkup.launch { aksiLompat?.invoke(h, fy) }
                },
                onHapusPenanda = st::hapusPenanda,
                onTutup = { lembarNavigasi = false },
            )
        }
        if (dialogLompat) {
            DialogLompat(siap.jumlah, onLompat = { h ->
                dialogLompat = false
                lingkup.launch { aksiLompat?.invoke(h, -1f) }
            }, onBatal = { dialogLompat = false })
        }
        dialogPenanda?.let { h ->
            val bawaan = penanda.firstOrNull { it.halaman == h }?.nama
                ?: st.isi.orEmpty().firstOrNull { it.halaman == h }?.judul?.takeIf { it.isNotBlank() }
                ?: stringResource(R.string.penanda_bawaan, h + 1)
            DialogPenanda(bawaan, onSimpan = { nama ->
                st.aturPenanda(h, nama)
                dialogPenanda = null
            }, onBatal = { dialogPenanda = null })
        }
        if (lembarInfo) LembarInfo(st, siap.jumlah, siap.ukuran.firstOrNull(), onTutup = { lembarInfo = false })
    }
    teksTerjemah?.let { t ->
        val tujuanAwal = remember { tujuanBawaan(wadah.penerjemah, context) }
        LembarTerjemah(
            t,
            wadah.penerjemah,
            tujuan = tujuanTersimpan ?: tujuanAwal,
            onTujuan = { kode -> lingkup.launch { wadah.setelan.aturBahasaTerjemah(kode) } },
            onTutup = { teksTerjemah = null },
        )
    }
    lembarOpsi?.let { a ->
        LembarOpsi(
            a.isian,
            onPilih = { opsi ->
                lembarOpsi = null
                lingkup.launch { st.pilihOpsi(a.halaman, a.isian, opsi) }
            },
            onTutup = { lembarOpsi = null },
        )
    }
    ubahCatatan?.let { u ->
        DialogCatatan(
            teksAwal = u.teks,
            bisaHapus = u.indeks != null,
            onSimpan = { teks ->
                ubahCatatan = null
                lingkup.launch {
                    if (u.indeks == null) st.tambahCatatan(u.halaman, u.fx, u.fy, teks) else st.ubahCatatan(u.halaman, u.indeks, teks)
                }
            },
            onHapus = {
                ubahCatatan = null
                if (u.indeks != null) lingkup.launch { st.ubahCatatan(u.halaman, u.indeks, "") }
            },
            onBatal = { ubahCatatan = null },
        )
    }
    if (lembarTtd) {
        LembarTandaTangan(
            onSimpan = { baru ->
                lembarTtd = false
                ttd = baru
                tempatTtd = null
                lingkup.launch { runCatching { wadah.tandaTangan.simpan(baru) } }
            },
            onTutup = {
                lembarTtd = false
                if (ttd == null) alat = null
            },
        )
    }
    if (lembarPeriksaTtd && hasilTtd.isNotEmpty()) {
        LembarPeriksaTtd(hasilTtd, onTutup = { lembarPeriksaTtd = false })
    }
    if (lembarIdentitas) {
        LembarIdentitas(
            wadah,
            onPilih = { info ->
                lembarIdentitas = false
                ttdDigital = info
                chrome = true
                lingkup.launch { adaCoretan = wadah.tandaTangan.muat() != null }
            },
            onTutup = { lembarIdentitas = false },
        )
    }
    val infoTtd = ttdDigital
    val tempatKotakTtd = kotakTtd
    if (infoTtd != null && tempatKotakTtd != null) {
        DialogTandatangani(
            infoTtd.nama,
            adaCoretan,
            onTandatangani = { sertakan ->
                kotakTtd = null
                val (h, k) = tempatKotakTtd
                val ukuran = siap?.ukuran?.getOrNull(h)
                val nama = sumberDaya.getString(R.string.nama_ditandatangani, st.nama.removeSuffix(".pdf").removeSuffix(".PDF"))
                val label = sumberDaya.getString(R.string.ttd_label_tampilan)
                fun jalankan(sumber: String) {
                    if (ukuran == null) return
                    lingkup.launch {
                        menandatangani = true
                        try {
                            val coretan = if (sertakan) wadah.tandaTangan.muat() else null
                            val hasil = wadah.ttdDigital.tandatangani(
                                sumber, h, k, ukuran, infoTtd.identitas, coretan?.garis, coretan?.rasio ?: 0f, label, nama,
                            )
                            ttdDigital = null
                            Toast.makeText(context, R.string.ttd_selesai, Toast.LENGTH_SHORT).show()
                            onBukaSalinan(hasil, h)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: GalatMesin) {
                            Toast.makeText(context, if (e.galat == Galat.SANDI) R.string.ttd_berpassword else R.string.ttd_gagal, Toast.LENGTH_LONG).show()
                        } catch (e: Exception) {
                            Log.w("LarkTtd", "tanda tangan gagal", e)
                            Toast.makeText(context, R.string.ttd_gagal, Toast.LENGTH_LONG).show()
                        } finally {
                            menandatangani = false
                        }
                    }
                }
                if (st.berubah) simpan(::jalankan) else jalankan(st.uri)
            },
            onBatal = { kotakTtd = null },
        )
    }
    // Mode Edit teks di PDF bertanda tangan digital: tanya dulu (tanda tangan jadi tak sah).
    if (suntingTeks && hasilTtd.isNotEmpty() && !ttdDisetujui) {
        DialogSunting(
            judul = R.string.sunting_ttd_judul,
            isi = R.string.sunting_ttd_isi,
            onLanjut = { ttdDisetujui = true },
            onBatal = ::keluarSunting,
        )
    }
    tanyaGambar?.let { a ->
        DialogSunting(
            judul = R.string.sunting_gambar_judul,
            isi = R.string.sunting_gambar_isi,
            onLanjut = {
                gambarDisetujui = true
                tanyaGambar = null
                suntingAktif = a
                teksSunting = a.teksAwal()
                lingkup.launch { aksiTunjukkan?.invoke(a.halaman, a.kotak) }
            },
            onBatal = { tanyaGambar = null },
        )
    }
    if (tanyaRedaksi) {
        DialogTerapkanRedaksi(
            onRedaksi = {
                tanyaRedaksi = false
                val area = tanda.groupBy({ it.halaman }, { it.kotak })
                val nama = sumberDaya.getString(R.string.nama_redaksi, st.nama.removeSuffix(".pdf").removeSuffix(".PDF"))
                // Redaksi membaca berkas di penyimpanan: anotasi yang belum disimpan ditulis dulu.
                fun jalankan(sumber: String) {
                    lingkup.launch {
                        meredaksi = true
                        try {
                            val hasil = st.redaksi(sumber, area, nama)
                            tanda.clear()
                            redaksi = false
                            Toast.makeText(context, R.string.redaksi_selesai, Toast.LENGTH_SHORT).show()
                            onBukaSalinan(hasil.uri, st.halamanKini)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Toast.makeText(context, R.string.redaksi_gagal, Toast.LENGTH_LONG).show()
                        } finally {
                            meredaksi = false
                        }
                    }
                }
                if (st.berubah) simpan(::jalankan) else jalankan(st.uri)
            },
            onBatal = { tanyaRedaksi = false },
        )
    }
    if (tanyaBuangTanda) {
        DialogBuangTanda(
            onBuang = {
                tanyaBuangTanda = false
                tanda.clear()
                redaksi = false
            },
            onBatal = { tanyaBuangTanda = false },
        )
    }
    dialogKeluar?.let { aksi ->
        DialogSimpanPerubahan(
            onSimpan = {
                dialogKeluar = null
                simpan { aksi() }
            },
            onBuang = {
                dialogKeluar = null
                aksi()
            },
            onBatal = { dialogKeluar = null },
        )
    }
    tautanLuar?.let { alamat ->
        DialogTautan(alamat, onBuka = {
            tautanLuar = null
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(alamat)).addCategory(Intent.CATEGORY_BROWSABLE))
            } catch (_: ActivityNotFoundException) {
            }
        }, onBatal = { tautanLuar = null })
    }
}

private tailrec fun Context.cariActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.cariActivity()
    else -> null
}

/** Setelah lompat lewat tautan atau daftar isi: satu ketukan kembali ke tempat semula. */
@Composable
private fun ChipKembali(halaman: Int, onClick: () -> Unit, onTutup: () -> Unit) {
    Row(
        Modifier
            .navigationBarsPadding()
            .padding(bottom = 104.dp)
            .shadow(12.dp, RoundedCornerShape(24.dp))
            .clip(RoundedCornerShape(24.dp))
            .background(Lark.warna.kapsul)
            .padding(start = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Ikon.kembali, contentDescription = null, tint = Lark.warna.aksenTeks, modifier = Modifier.size(18.dp))
            Text(stringResource(R.string.kembali_ke_halaman, halaman + 1), style = Huruf.tombol, color = Lark.warna.teks)
        }
        IconButton(onClick = onTutup) {
            Icon(Ikon.tutup, contentDescription = stringResource(R.string.batal), tint = Lark.warna.teks2, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun Kepala(
    nama: String,
    posisi: String?,
    onKembali: () -> Unit,
    onPosisi: (() -> Unit)? = null,
    onSimpan: (() -> Unit)? = null,
    ttd: List<HasilTtd> = emptyList(),
    onTtd: () -> Unit = {},
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Lark.warna.latar.copy(alpha = 0.94f))
            .statusBarsPadding()
            .heightIn(min = 56.dp)
            .padding(start = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onKembali) {
            Icon(Ikon.kembali, contentDescription = stringResource(R.string.kembali), tint = Lark.warna.teks, modifier = Modifier.size(22.dp))
        }
        Text(nama, style = Huruf.barisTebal, color = Lark.warna.teks, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (ttd.isNotEmpty()) {
            IconButton(onClick = onTtd) {
                Icon(Ikon.perisai, contentDescription = stringResource(R.string.alat_ttd_digital), tint = warnaSemuaTtd(ttd), modifier = Modifier.size(20.dp))
            }
        }
        if (posisi != null) {
            Text(
                posisi,
                style = Huruf.kecil,
                color = Lark.warna.teks2,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = onPosisi != null, onClickLabel = stringResource(R.string.ke_halaman)) { onPosisi?.invoke() }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }
        if (onSimpan != null) {
            TextButton(onClick = onSimpan) { Text(stringResource(R.string.simpan), style = Huruf.tombol, color = Lark.warna.aksenTeks) }
        }
    }
}

@Composable
private fun KepalaCari(
    kueri: String,
    onKueri: (String) -> Unit,
    onKirim: () -> Unit,
    posisi: String?,
    onSebelumnya: () -> Unit,
    onBerikutnya: () -> Unit,
    onTutup: () -> Unit,
) {
    val fokus = remember { FocusRequester() }
    LaunchedEffect(Unit) { fokus.requestFocus() }
    Column(Modifier.fillMaxWidth().background(Lark.warna.latar.copy(alpha = 0.96f)).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onTutup) {
                Icon(Ikon.kembali, contentDescription = stringResource(R.string.tutup_cari), tint = Lark.warna.teks, modifier = Modifier.size(22.dp))
            }
            BasicTextField(
                value = kueri,
                onValueChange = onKueri,
                singleLine = true,
                textStyle = Huruf.baris.copy(color = Lark.warna.teks),
                cursorBrush = SolidColor(Lark.warna.aksen),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onKirim() }),
                modifier = Modifier.weight(1f).focusRequester(fokus),
                decorationBox = { isi ->
                    if (kueri.isEmpty()) Text(stringResource(R.string.cari_di_dokumen), style = Huruf.baris, color = Lark.warna.teks3)
                    isi()
                },
            )
            if (posisi != null) Text(posisi, style = Huruf.kecil, color = Lark.warna.teks2, modifier = Modifier.padding(horizontal = 6.dp))
            IconButton(onClick = onSebelumnya) {
                Icon(Ikon.atas, contentDescription = stringResource(R.string.sebelumnya), tint = Lark.warna.teks, modifier = Modifier.size(22.dp))
            }
            IconButton(onClick = onBerikutnya) {
                Icon(Ikon.bawah, contentDescription = stringResource(R.string.berikutnya), tint = Lark.warna.teks, modifier = Modifier.size(22.dp))
            }
        }
        HorizontalDivider(thickness = 1.5.dp, color = Lark.warna.aksen, modifier = Modifier.padding(horizontal = 16.dp))
    }
}

@Composable
private fun BilahPilihan(modifier: Modifier, onStabilo: () -> Unit, onSalin: () -> Unit, onTerjemah: () -> Unit, onBatal: () -> Unit) {
    Row(
        modifier
            .shadow(12.dp, RoundedCornerShape(24.dp))
            .clip(RoundedCornerShape(24.dp))
            .background(Lark.warna.kapsul)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TombolPilihan(Ikon.stabilo, stringResource(R.string.stabilo), onStabilo)
        TombolPilihan(Ikon.salin, stringResource(R.string.salin), onSalin)
        TombolPilihan(Ikon.terjemah, stringResource(R.string.terjemah), onTerjemah)
        IconButton(onClick = onBatal) {
            Icon(Ikon.tutup, contentDescription = stringResource(R.string.batal), tint = Lark.warna.teks2, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun TombolPilihan(ikon: ImageVector, teks: String, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick).padding(horizontal = 11.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Icon(ikon, contentDescription = null, tint = Lark.warna.aksenTeks, modifier = Modifier.size(20.dp))
        Text(teks, style = Huruf.tombol, color = Lark.warna.teks)
    }
}

@Composable
private fun DialogSandi(salah: Boolean, onBuka: (String, Boolean) -> Unit, onBatal: () -> Unit) {
    var sandi by remember { mutableStateOf("") }
    var ingat by rememberSaveable { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onBatal,
        containerColor = Lark.warna.permukaan,
        title = { Text(stringResource(R.string.sandi_judul), style = Huruf.judulLembar, color = Lark.warna.teks) },
        text = {
            Column {
                OutlinedTextField(
                    value = sandi,
                    onValueChange = { sandi = it },
                    label = { Text(stringResource(R.string.sandi_label)) },
                    singleLine = true,
                    isError = salah,
                    supportingText = if (salah) ({ Text(stringResource(R.string.sandi_salah)) }) else null,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (sandi.isNotEmpty()) onBuka(sandi, ingat) }),
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .toggleable(value = ingat, role = Role.Checkbox, onValueChange = { ingat = it }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = ingat,
                        onCheckedChange = null,
                        colors = CheckboxDefaults.colors(checkedColor = Lark.warna.aksen, checkmarkColor = Lark.warna.diatasAksen, uncheckedColor = Lark.warna.teks2),
                        modifier = Modifier.padding(12.dp),
                    )
                    Text(stringResource(R.string.ingat_sandi), style = Huruf.baris, color = Lark.warna.teks)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onBuka(sandi, ingat) }, enabled = sandi.isNotEmpty()) {
                Text(stringResource(R.string.buka), color = Lark.warna.aksenTeks)
            }
        },
        dismissButton = {
            TextButton(onClick = onBatal) { Text(stringResource(R.string.batal), color = Lark.warna.teks2) }
        },
    )
}

@Composable
private fun Gagal(galat: Galat, onCobaLagi: () -> Unit, modifier: Modifier) {
    val alasan = when (galat) {
        Galat.FORMAT -> R.string.gagal_rusak
        Galat.BERKAS, Galat.TAK_BISA_DICARI -> R.string.gagal_izin
        Galat.MESIN_MATI -> R.string.gagal_mesin
        else -> null
    }
    Column(modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.gagal_buka), style = Huruf.judulLembar, color = Lark.warna.teks)
        if (alasan != null) Text(stringResource(alasan), style = Huruf.kecil, color = Lark.warna.teks2)
        if (BuildConfig.DEBUG) Text(galat.name, style = Huruf.kecil, color = Lark.warna.teks3)
        TextButton(onClick = onCobaLagi) { Text(stringResource(R.string.coba_lagi), color = Lark.warna.aksenTeks) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LembarDokumen(
    wadah: Wadah,
    st: PembacaState,
    jumlah: Int,
    warna: WarnaHalaman,
    bertanda: Boolean,
    kunciRotasi: Boolean,
    duaHalaman: Boolean?,
    onDuaHalaman: () -> Unit,
    onModeBaca: () -> Unit,
    onBacaKeras: () -> Unit,
    onAturHalaman: (() -> Unit)?,
    onKenaliTeks: (() -> Unit)?,
    onKeWord: (() -> Unit)?,
    onBandingkan: (() -> Unit)?,
    onRedaksi: () -> Unit,
    onSuntingTeks: () -> Unit,
    onTtdDigital: () -> Unit,
    onCari: () -> Unit,
    onNavigasi: () -> Unit,
    onLompat: () -> Unit,
    onPenanda: (bertanda: Boolean) -> Unit,
    onKunciRotasi: () -> Unit,
    onBagikan: () -> Unit,
    onCetak: () -> Unit,
    onInfo: () -> Unit,
    onTutup: () -> Unit,
) {
    val context = LocalContext.current
    val lingkup = rememberCoroutineScope()
    val daftar by wadah.terbaru.daftar.collectAsState()
    val favorit = daftar.firstOrNull { it.uri == st.uri }?.favorit == true
    var pilihWarna by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onTutup, containerColor = Lark.warna.permukaan, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp).verticalScroll(rememberScrollState())) {
            if (!pilihWarna) {
                Text(st.nama, style = Huruf.judulLembar, color = Lark.warna.teks, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val ukuran = st.ukuranBita?.let { " · " + Formatter.formatShortFileSize(context, it) } ?: ""
                Text(pluralStringResource(R.plurals.jumlah_halaman, jumlah, jumlah) + ukuran, style = Huruf.kecil, color = Lark.warna.teks2, modifier = Modifier.padding(top = 4.dp, bottom = 14.dp))
                BarisIkon(Ikon.cari, stringResource(R.string.cari_di_dokumen), onClick = onCari)
                BarisIkon(Ikon.modeBaca, stringResource(R.string.mode_baca), onClick = onModeBaca)
                BarisIkon(Ikon.bacaKeras, stringResource(R.string.baca_keras), onClick = onBacaKeras)
                BarisIkon(Ikon.daftarIsi, stringResource(R.string.daftar_isi), onClick = onNavigasi)
                BarisIkon(Ikon.keHalaman, stringResource(R.string.ke_halaman), onClick = onLompat)
                BarisIkon(
                    if (bertanda) Ikon.penandaIsi else Ikon.penanda,
                    stringResource(if (bertanda) R.string.hapus_penanda else R.string.tandai_halaman),
                    onClick = { onPenanda(bertanda) },
                    warnaIkon = if (bertanda) Lark.warna.aksen else Lark.warna.teks2,
                )
                BarisIkon(
                    if (favorit) Ikon.bintangIsi else Ikon.bintang,
                    stringResource(if (favorit) R.string.hapus_favorit else R.string.tambah_favorit),
                    onClick = { lingkup.launch { wadah.terbaru.aturFavorit(st.uri, !favorit) } },
                    warnaIkon = if (favorit) Lark.warna.kemajuan else Lark.warna.teks2,
                )
                BarisIkon(Ikon.warnaHalaman, stringResource(R.string.warna_halaman), onClick = { pilihWarna = true }, nilai = stringResource(namaWarna(warna)))
                BarisIkon(
                    Ikon.kunciRotasi,
                    stringResource(R.string.kunci_rotasi),
                    onClick = onKunciRotasi,
                    nilai = stringResource(if (kunciRotasi) R.string.aktif else R.string.mati),
                    warnaIkon = if (kunciRotasi) Lark.warna.aksen else Lark.warna.teks2,
                )
                if (duaHalaman != null) {
                    BarisIkon(
                        Ikon.duaHalaman,
                        stringResource(R.string.dua_halaman),
                        onClick = onDuaHalaman,
                        nilai = stringResource(if (duaHalaman) R.string.aktif else R.string.mati),
                        warnaIkon = if (duaHalaman) Lark.warna.aksen else Lark.warna.teks2,
                    )
                }
                if (onAturHalaman != null) BarisIkon(Ikon.aturHalaman, stringResource(R.string.alat_atur_halaman), onClick = onAturHalaman)
                if (onKenaliTeks != null) BarisIkon(Ikon.ocr, stringResource(R.string.alat_ocr), onClick = onKenaliTeks)
                if (onKeWord != null) BarisIkon(Ikon.word, stringResource(R.string.alat_word), onClick = onKeWord)
                if (onBandingkan != null) BarisIkon(Ikon.bandingkan, stringResource(R.string.alat_bandingkan), onClick = onBandingkan)
                BarisIkon(Ikon.editTeks, stringResource(R.string.alat_edit_teks), onClick = onSuntingTeks)
                BarisIkon(Ikon.redaksi, stringResource(R.string.alat_redaksi), onClick = onRedaksi)
                BarisIkon(Ikon.perisai, stringResource(R.string.alat_ttd_digital), onClick = onTtdDigital)
                BarisIkon(Ikon.bagikan, stringResource(R.string.bagikan), onClick = onBagikan)
                BarisIkon(Ikon.cetak, stringResource(R.string.cetak), onClick = onCetak)
                BarisIkon(Ikon.info, stringResource(R.string.info_dokumen), onClick = onInfo)
                if (st.sandiDiingat) {
                    BarisIkon(Ikon.gembok, stringResource(R.string.lupakan_sandi), onClick = {
                        st.lupakanSandi()
                        onTutup()
                    })
                }
            } else {
                Text(stringResource(R.string.warna_halaman), style = Huruf.judulLembar, color = Lark.warna.teks, modifier = Modifier.padding(bottom = 12.dp))
                WarnaHalaman.entries.forEach { pilihan ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable {
                            lingkup.launch { wadah.setelan.aturWarnaHalaman(pilihan) }
                            pilihWarna = false
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(namaWarna(pilihan)), style = Huruf.baris, color = Lark.warna.teks, modifier = Modifier.weight(1f))
                        if (pilihan == warna) Icon(Ikon.centang, contentDescription = null, tint = Lark.warna.aksenTeks, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

fun namaWarna(warna: WarnaHalaman) = when (warna) {
    WarnaHalaman.ASLI -> R.string.warna_asli
    WarnaHalaman.MALAM -> R.string.warna_malam
    WarnaHalaman.SEPIA -> R.string.warna_sepia
}

/** Dua kotak huruf di baris yang sama: tumpang tindih tegak lebih dari separuh tinggi. */
private fun sebaris(a: Kotak, b: Kotak): Boolean {
    val tumpang = minOf(a.y1, b.y1) - maxOf(a.y0, b.y0)
    return tumpang > minOf(a.y1 - a.y0, b.y1 - b.y0) * 0.5f
}

/** Catatan yang sedang ditulis/diubah. [indeks] null = catatan baru di ([fx], [fy]). */
private data class UbahCatatan(val halaman: Int, val fx: Float, val fy: Float, val indeks: Int?, val teks: String)

/** Pilihan lintas halaman dibatasi supaya salin tetap cepat. */
private const val MAKS_HALAMAN_PILIH = 30
