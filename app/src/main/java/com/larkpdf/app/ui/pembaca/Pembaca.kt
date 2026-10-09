package com.larkpdf.app.ui.pembaca

import android.content.ClipData
import android.content.ClipboardManager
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import kotlin.math.max

@Composable
fun Pembaca(wadah: Wadah, uri: String, sumberPaksa: String?, onTutup: () -> Unit) {
    val context = LocalContext.current
    val lingkup = rememberCoroutineScope()
    val st = remember(uri) { PembacaState(wadah, context.applicationContext, uri, sumberPaksa, lingkup).also { it.buka(null) } }
    DisposableEffect(st) { onDispose { st.tutup() } }

    val warnaHalaman by wadah.setelan.warnaHalaman.collectAsState(WarnaHalaman.ASLI)
    var chrome by remember { mutableStateOf(true) }
    var menu by remember { mutableStateOf(false) }

    // Cari di dokumen
    var cariAktif by remember { mutableStateOf(false) }
    var kueri by remember { mutableStateOf("") }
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

    Box(Modifier.fillMaxSize().background(Lark.warna.latar)) {
        if (siap != null) {
            val daftar = remember(st) { LazyListState(firstVisibleItemIndex = st.halamanAwal.coerceIn(0, maxOf(0, siap.jumlah - 1))) }
            val kamera = remember(st, siap) { Kamera(siap.ukuran) }
            LaunchedEffect(daftar) {
                snapshotFlow { daftar.firstVisibleItemIndex }.distinctUntilChanged().collectLatest {
                    delay(600)
                    st.simpanPosisi(it)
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
                val mulai = daftar.firstVisibleItemIndex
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

            // Seret setelah tekan lama memperluas pilihan, satu halaman.
            LaunchedEffect(st) {
                snapshotFlow { targetPilih }.filterNotNull().collectLatest { t ->
                    val p = pilihan ?: return@collectLatest
                    if (t.halaman != p.halaman) return@collectLatest
                    val idx = st.karakterDi(t.halaman, t.fx, t.fy)
                    if (idx < 0) return@collectLatest
                    val (awal, akhir) = if (idx >= p.kataAwal) p.kataAwal to max(idx, p.kataAkhir) else idx to p.kataAkhir
                    if (awal == p.awal && akhir == p.akhir) return@collectLatest
                    pilihan = p.copy(awal = awal, akhir = akhir, kotak = st.kotakTeks(t.halaman, awal, akhir - awal + 1))
                }
            }

            DaftarHalaman(
                st, siap, daftar, kamera, warnaHalaman, sorotan, pilihan,
                onKetuk = {
                    when {
                        pilihan != null -> if (SystemClock.uptimeMillis() - waktuPilih > 600) pilihan = null
                        else -> chrome = !chrome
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
                        pilihan = Pilihan(t.halaman, a, b, a, b, st.kotakTeks(t.halaman, a, b - a + 1))
                    }
                },
                onPilihSeret = { targetPilih = it },
            )
            AnimatedVisibility(chrome && siap.jumlah > 3 && pilihan == null, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.CenterEnd)) {
                Penggeser(daftar, siap.jumlah)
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
                    val kini by remember { derivedStateOf { daftar.firstVisibleItemIndex + 1 } }
                    Kepala(st.nama, "$kini / ${siap.jumlah}", onTutup, onMenu = { menu = true })
                }
            }
            pilihan?.let { p ->
                BilahPilihan(
                    modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 68.dp),
                    onSalin = {
                        lingkup.launch {
                            val teks = st.teks(p.halaman, p.awal, p.akhir - p.awal + 1)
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
            is Keadaan.PerluSandi -> DialogSandi(keadaan.salah, onBuka = { st.buka(it) }, onBatal = onTutup)
            is Keadaan.Gagal -> Gagal(keadaan.galat, onCobaLagi = { st.buka(null) }, modifier = Modifier.align(Alignment.Center))
            else -> Unit
        }
    }

    if (menu && siap != null) {
        LembarDokumen(
            wadah, st, siap.jumlah, warnaHalaman,
            onCari = {
                menu = false
                pilihan = null
                cariAktif = true
                chrome = true
            },
            onTutup = { menu = false },
        )
    }
}

@Composable
private fun Kepala(nama: String, posisi: String?, onKembali: () -> Unit, onMenu: (() -> Unit)?) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Lark.warna.latar.copy(alpha = 0.94f))
            .statusBarsPadding()
            .height(56.dp)
            .padding(start = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onKembali) {
            Icon(Ikon.kembali, contentDescription = stringResource(R.string.kembali), tint = Lark.warna.teks, modifier = Modifier.size(22.dp))
        }
        Text(nama, style = Huruf.barisTebal, color = Lark.warna.teks, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (posisi != null) Text(posisi, style = Huruf.kecil, color = Lark.warna.teks2, modifier = Modifier.padding(horizontal = 8.dp))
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
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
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
private fun DialogSandi(salah: Boolean, onBuka: (String) -> Unit, onBatal: () -> Unit) {
    var sandi by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onBatal,
        containerColor = Lark.warna.permukaan,
        title = { Text(stringResource(R.string.sandi_judul), style = Huruf.judulLembar, color = Lark.warna.teks) },
        text = {
            OutlinedTextField(
                value = sandi,
                onValueChange = { sandi = it },
                label = { Text(stringResource(R.string.sandi_label)) },
                singleLine = true,
                isError = salah,
                supportingText = if (salah) ({ Text(stringResource(R.string.sandi_salah)) }) else null,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            )
        },
        confirmButton = {
            TextButton(onClick = { onBuka(sandi) }, enabled = sandi.isNotEmpty()) {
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
private fun LembarDokumen(wadah: Wadah, st: PembacaState, jumlah: Int, warna: WarnaHalaman, onCari: () -> Unit, onTutup: () -> Unit) {
    val context = LocalContext.current
    val lingkup = rememberCoroutineScope()
    val daftar by wadah.terbaru.daftar.collectAsState()
    val favorit = daftar.firstOrNull { it.uri == st.uri }?.favorit == true
    var pilihWarna by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onTutup, containerColor = Lark.warna.permukaan, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
            if (!pilihWarna) {
                Text(st.nama, style = Huruf.judulLembar, color = Lark.warna.teks, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val ukuran = st.ukuranBita?.let { " · " + Formatter.formatShortFileSize(context, it) } ?: ""
                Text(pluralStringResource(R.plurals.jumlah_halaman, jumlah, jumlah) + ukuran, style = Huruf.kecil, color = Lark.warna.teks2, modifier = Modifier.padding(top = 4.dp, bottom = 14.dp))
                BarisIkon(Ikon.cari, stringResource(R.string.cari_di_dokumen), onClick = onCari)
                BarisIkon(
                    if (favorit) Ikon.bintangIsi else Ikon.bintang,
                    stringResource(if (favorit) R.string.hapus_favorit else R.string.tambah_favorit),
                    onClick = { lingkup.launch { wadah.terbaru.aturFavorit(st.uri, !favorit) } },
                    warnaIkon = if (favorit) Lark.warna.kemajuan else Lark.warna.teks2,
                )
                BarisIkon(Ikon.warnaHalaman, stringResource(R.string.warna_halaman), onClick = { pilihWarna = true }, nilai = stringResource(namaWarna(warna)))
                BarisIkon(Ikon.bagikan, stringResource(R.string.bagikan), onClick = {
                    lingkup.launch { AksiDokumen.bagikan(context, st.uri, st.nama) }
                    onTutup()
                })
                BarisIkon(Ikon.cetak, stringResource(R.string.cetak), onClick = {
                    AksiDokumen.cetak(context, st.uri, st.nama, jumlah)
                    onTutup()
                })
            } else {
                Text(stringResource(R.string.warna_halaman), style = Huruf.judulLembar, color = Lark.warna.teks, modifier = Modifier.padding(bottom = 12.dp))
                WarnaHalaman.entries.forEach { pilihan ->
                    Row(
                        Modifier.fillMaxWidth().height(52.dp).clickable {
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
