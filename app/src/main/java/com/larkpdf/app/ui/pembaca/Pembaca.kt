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
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.larkpdf.app.BuildConfig
import com.larkpdf.app.R
import com.larkpdf.app.Wadah
import com.larkpdf.app.data.WarnaHalaman
import com.larkpdf.app.ui.BarisIkon
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import com.larkpdf.engine.Galat
import com.larkpdf.engine.Kotak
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
) {
    val context = LocalContext.current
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

    val keadaan = st.keadaan
    val siap = keadaan as? Keadaan.Siap

    BackHandler {
        when {
            pilihan != null -> pilihan = null
            cariAktif -> {
                cariAktif = false
                kueri = ""
            }
            else -> onTutup()
        }
    }

    val view = LocalView.current
    DisposableEffect(layarMenyala) {
        view.keepScreenOn = layarMenyala
        onDispose { view.keepScreenOn = false }
    }
    // Kepala disembunyikan = layar penuh; bilah sistem muncul sementara dengan usap tepi.
    val layarPenuh = siap != null && !chrome && !cariAktif && pilihan == null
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

            // Seret setelah tekan lama memperluas pilihan, boleh sampai halaman lain.
            LaunchedEffect(st) {
                snapshotFlow { targetPilih }.filterNotNull().collectLatest { t ->
                    val p = pilihan ?: return@collectLatest
                    val idx = st.karakterDi(t.halaman, t.fx, t.fy)
                    if (idx < 0) return@collectLatest
                    val pos = PosTeks(t.halaman, idx)
                    val (awal, akhir) = if (pos >= p.jangkarAwal) p.jangkarAwal to maxOf(pos, p.jangkarAkhir) else pos to p.jangkarAkhir
                    if (awal == p.awal && akhir == p.akhir) return@collectLatest
                    if (akhir.halaman - awal.halaman >= MAKS_HALAMAN_PILIH) return@collectLatest
                    pilihan = p.copy(awal = awal, akhir = akhir, kotak = st.kotakPilihan(awal, akhir))
                }
            }

            DaftarHalaman(
                st, siap, daftar, kamera, warnaHalaman, sorotan, pilihan,
                onKetuk = { titik ->
                    when {
                        pilihan != null -> if (SystemClock.uptimeMillis() - waktuPilih > 600) pilihan = null
                        titik == null -> chrome = !chrome
                        else -> lingkup.launch {
                            // Kelonggaran ±8 dp di sekitar kotak tautan, dalam pecahan lebar halaman.
                            val longgar = 8f * kepadatan / kamera.lebarHalamanPx(titik.halaman).coerceAtLeast(1f)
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
            AnimatedVisibility(chrome && siap.jumlah > 3 && pilihan == null, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.CenterEnd)) {
                Penggeser(daftar, tata)
            }
            AnimatedVisibility(chrome || cariAktif, enter = fadeIn(), exit = fadeOut()) {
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
                } else {
                    val kini by remember(tata) { derivedStateOf { tata.halaman(daftar.firstVisibleItemIndex).first + 1 } }
                    Kepala(st.nama, "$kini / ${siap.jumlah}", onTutup, onMenu = { menu = true }, onPosisi = { dialogLompat = true })
                }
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
            pilihan?.let { p ->
                BilahPilihan(
                    modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 68.dp),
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
                    onBatal = { pilihan = null },
                )
            }
        } else {
            Kepala(st.nama, null, onTutup, onMenu = null)
        }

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
                    aksi()
                }
            },
            onDuaHalaman = { duaHalaman = !duaHalaman },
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
            .padding(bottom = 20.dp)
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
private fun Kepala(nama: String, posisi: String?, onKembali: () -> Unit, onMenu: (() -> Unit)?, onPosisi: (() -> Unit)? = null) {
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
        if (onMenu != null) {
            IconButton(onClick = onMenu) {
                Icon(Ikon.lainnya, contentDescription = stringResource(R.string.menu_dokumen), tint = Lark.warna.teks, modifier = Modifier.size(22.dp))
            }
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
private fun BilahPilihan(modifier: Modifier, onSalin: () -> Unit, onBatal: () -> Unit) {
    Row(
        modifier
            .shadow(12.dp, RoundedCornerShape(24.dp))
            .clip(RoundedCornerShape(24.dp))
            .background(Lark.warna.kapsul)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.clip(RoundedCornerShape(20.dp)).clickable(onClick = onSalin).padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Ikon.salin, contentDescription = null, tint = Lark.warna.aksenTeks, modifier = Modifier.size(20.dp))
            Text(stringResource(R.string.salin), style = Huruf.tombol, color = Lark.warna.teks)
        }
        IconButton(onClick = onBatal) {
            Icon(Ikon.tutup, contentDescription = stringResource(R.string.batal), tint = Lark.warna.teks2, modifier = Modifier.size(18.dp))
        }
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
    onAturHalaman: (() -> Unit)?,
    onCari: () -> Unit,
    onNavigasi: () -> Unit,
    onLompat: () -> Unit,
    onPenanda: (bertanda: Boolean) -> Unit,
    onKunciRotasi: () -> Unit,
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
                BarisIkon(Ikon.bagikan, stringResource(R.string.bagikan), onClick = {
                    lingkup.launch { AksiDokumen.bagikan(context, st.uri, st.nama) }
                    onTutup()
                })
                BarisIkon(Ikon.cetak, stringResource(R.string.cetak), onClick = {
                    AksiDokumen.cetak(context, st.uri, st.nama, jumlah)
                    onTutup()
                })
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

/** Pilihan lintas halaman dibatasi supaya salin tetap cepat. */
private const val MAKS_HALAMAN_PILIH = 30
