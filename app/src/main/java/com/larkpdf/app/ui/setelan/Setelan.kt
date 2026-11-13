package com.larkpdf.app.ui.setelan

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.larkpdf.app.data.AksesSemuaFile
import com.larkpdf.app.data.Donasi
import com.larkpdf.app.ui.beranda.mintaIzinSemuaFile
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.larkpdf.app.BuildConfig
import com.larkpdf.app.LarkApp
import com.larkpdf.app.R
import com.larkpdf.app.Wadah
import com.larkpdf.app.data.Bahasa
import com.larkpdf.app.data.Tema
import com.larkpdf.app.data.WarnaHalaman
import com.larkpdf.app.ui.GarisTipis
import com.larkpdf.app.ui.LabelBagian
import com.larkpdf.app.ui.mintaKunciLayar
import com.larkpdf.app.ui.BarisNilai
import com.larkpdf.app.ui.pembaca.namaWarna
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import kotlinx.coroutines.launch
import java.util.Locale

private enum class Lembar { TEMA, BAHASA, WARNA, DUKUNG, LAPORAN }

@Composable
fun Setelan(wadah: Wadah, ruangBawah: PaddingValues, onLisensi: () -> Unit) {
    val context = LocalContext.current
    val lingkup = rememberCoroutineScope()
    val tema by wadah.setelan.tema.collectAsState(Tema.GELAP)
    val warna by wadah.setelan.warnaHalaman.collectAsState(WarnaHalaman.ASLI)
    val menyala by wadah.setelan.layarMenyala.collectAsState(true)
    val perHalaman by wadah.setelan.perHalaman.collectAsState(false)
    val ocrPindai by wadah.setelan.ocrPindai.collectAsState(true)
    val statistik by wadah.setelan.statistikAnonim.collectAsState(true)
    val ttdTerkunci by wadah.tandaTangan.terkunci.collectAsState()
    var lembar by remember { mutableStateOf<Lembar?>(null) }
    var tanyaHapus by remember { mutableStateOf(false) }
    var semuaAktif by remember { mutableStateOf(AksesSemuaFile.diizinkan(context)) }
    LifecycleResumeEffect(Unit) {
        semuaAktif = AksesSemuaFile.diizinkan(context)
        lingkup.launch { wadah.semuaPdf.muat() }
        onPauseOrDispose { }
    }
    val mintaBaca = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        semuaAktif = AksesSemuaFile.diizinkan(context)
        lingkup.launch { wadah.semuaPdf.muat() }
    }
    val activity = LocalActivity.current
    val bahasa = remember { Bahasa.pilihan(context) }
    val urlBantuan = stringResource(R.string.url_bantuan)

    LazyColumn(Modifier.fillMaxSize(), contentPadding = ruangBawah) {
        item {
            Column(Modifier.statusBarsPadding().padding(start = 24.dp, end = 24.dp, top = 16.dp)) {
                Text(stringResource(R.string.nav_setelan), style = Huruf.judulLayar, color = Lark.warna.teks)
                Row(
                    Modifier.padding(top = 6.dp).fillMaxWidth().heightIn(min = 56.dp).clickable { lembar = Lembar.DUKUNG },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Icon(Ikon.hati, contentDescription = null, tint = Lark.warna.merah, modifier = Modifier.size(22.dp))
                    Text(stringResource(R.string.dukung_judul), style = Huruf.baris.copy(fontWeight = Huruf.barisTebal.fontWeight), color = Lark.warna.teks, modifier = Modifier.weight(1f))
                    Icon(Ikon.lanjut, contentDescription = null, tint = Lark.warna.teks3, modifier = Modifier.size(16.dp))
                }
                GarisTipis()

                LabelBagian(stringResource(R.string.tampilan), Modifier.padding(top = 18.dp))
                BarisNilai(stringResource(R.string.tema), { lembar = Lembar.TEMA }, stringResource(namaTema(tema)))
                BarisNilai(stringResource(R.string.bahasa), { lembar = Lembar.BAHASA }, Bahasa.NAMA[bahasa] ?: stringResource(R.string.bahasa_sistem))

                LabelBagian(stringResource(R.string.baca), Modifier.padding(top = 18.dp))
                BarisNilai(stringResource(R.string.warna_halaman), { lembar = Lembar.WARNA }, stringResource(namaWarna(warna)))
                BarisNilai(
                    stringResource(R.string.per_halaman),
                    { lingkup.launch { wadah.setelan.aturPerHalaman(!perHalaman) } },
                    stringResource(if (perHalaman) R.string.aktif else R.string.mati),
                    panah = false,
                )
                BarisNilai(
                    stringResource(R.string.layar_menyala),
                    { lingkup.launch { wadah.setelan.aturLayarMenyala(!menyala) } },
                    stringResource(if (menyala) R.string.aktif else R.string.mati),
                    panah = false,
                )

                LabelBagian(stringResource(R.string.dokumen), Modifier.padding(top = 18.dp))
                BarisNilai(stringResource(R.string.semua_pdf), {
                    if (semuaAktif && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        bukaAman(context, AksesSemuaFile.intentSetelan(context))
                    } else {
                        mintaIzinSemuaFile(context, mintaBaca::launch)
                    }
                }, stringResource(if (semuaAktif) R.string.aktif else R.string.mati))
                BarisNilai(
                    stringResource(R.string.ocr_setelah_pindai),
                    { lingkup.launch { wadah.setelan.aturOcrPindai(!ocrPindai) } },
                    stringResource(if (ocrPindai) R.string.aktif else R.string.mati),
                    panah = false,
                )

                LabelBagian(stringResource(R.string.privasi), Modifier.padding(top = 18.dp))
                // Kunci tanda tangan memakai BiometricPrompt dengan PIN/pola (Android 10+).
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val teksBukaKunci = stringResource(R.string.ttd_buka_kunci)
                    BarisNilai(
                        stringResource(R.string.kunci_ttd),
                        {
                            lingkup.launch {
                                val simpanan = wadah.tandaTangan
                                if (ttdTerkunci) {
                                    // Mematikan kunci = membuktikan pemiliknya dulu, lalu ditulis ulang tanpa kunci.
                                    val a = activity ?: return@launch
                                    if (simpanan.jumlah() > 0) {
                                        if (!mintaKunciLayar(a, teksBukaKunci)) return@launch
                                        simpanan.muat()
                                    }
                                    simpanan.aturKunci(false)
                                } else if (!simpanan.aturKunci(true)) {
                                    Toast.makeText(context, R.string.ttd_perlu_kunci_layar, Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        stringResource(if (ttdTerkunci) R.string.aktif else R.string.mati),
                        panah = false,
                    )
                }
                BarisNilai(
                    stringResource(R.string.statistik_anonim),
                    { lingkup.launch { wadah.setelan.aturStatistikAnonim(!statistik) } },
                    stringResource(if (statistik) R.string.aktif else R.string.mati),
                    panah = false,
                )
                Text(
                    stringResource(R.string.statistik_anonim_ket),
                    style = Huruf.kecil,
                    color = Lark.warna.teks3,
                    modifier = Modifier.padding(bottom = 10.dp),
                )
                BarisNilai(stringResource(R.string.hapus_jejak), { tanyaHapus = true }, warnaJudul = Lark.warna.merah, panah = false)

                LabelBagian(stringResource(R.string.lainnya), Modifier.padding(top = 18.dp))
                BarisNilai(stringResource(R.string.laporkan_masalah), { lembar = Lembar.LAPORAN })
                BarisNilai(stringResource(R.string.bantuan), { bukaAman(context, Intent(Intent.ACTION_VIEW, Uri.parse(urlBantuan))) })
                BarisNilai(stringResource(R.string.tentang), onLisensi, BuildConfig.VERSION_NAME)
            }
        }
    }

    when (lembar) {
        Lembar.TEMA -> LembarPilihan(
            judul = stringResource(R.string.tema),
            pilihan = Tema.entries.map { it to stringResource(namaTema(it)) },
            terpilih = tema,
            onPilih = { lingkup.launch { wadah.setelan.aturTema(it) } },
            onTutup = { lembar = null },
        )
        Lembar.BAHASA -> LembarBahasa(
            terpilih = bahasa,
            onPilih = { tag ->
                if (tag != bahasa) {
                    Bahasa.atur(context, tag)
                    // Android 13+ membuat ulang layar dan mengabari app sendiri.
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                        (context.applicationContext as LarkApp).bahasaBerganti()
                        activity?.recreate()
                    }
                }
            },
            onTutup = { lembar = null },
        )
        Lembar.WARNA -> LembarPilihan(
            judul = stringResource(R.string.warna_halaman),
            pilihan = WarnaHalaman.entries.map { it to stringResource(namaWarna(it)) },
            terpilih = warna,
            onPilih = { lingkup.launch { wadah.setelan.aturWarnaHalaman(it) } },
            onTutup = { lembar = null },
        )
        Lembar.DUKUNG -> LembarDukung(wadah, onTutup = { lembar = null })
        Lembar.LAPORAN -> LembarLaporan(wadah.pelapor, onTutup = { lembar = null })
        null -> Unit
    }

    if (tanyaHapus) {
        AlertDialog(
            onDismissRequest = { tanyaHapus = false },
            containerColor = Lark.warna.permukaan,
            text = { Text(stringResource(R.string.hapus_jejak_tanya), style = Huruf.baris, color = Lark.warna.teks) },
            confirmButton = {
                TextButton(onClick = {
                    tanyaHapus = false
                    lingkup.launch { wadah.hapusJejak() }
                }) { Text(stringResource(R.string.hapus_jejak), color = Lark.warna.merah) }
            },
            dismissButton = { TextButton(onClick = { tanyaHapus = false }) { Text(stringResource(R.string.batal), color = Lark.warna.teks2) } },
        )
    }
}

private fun namaTema(tema: Tema) = when (tema) {
    Tema.SISTEM -> R.string.tema_sistem
    Tema.GELAP -> R.string.tema_gelap
    Tema.TERANG -> R.string.tema_terang
}

private fun bukaAman(context: android.content.Context, intent: Intent) {
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> LembarPilihan(judul: String, pilihan: List<Pair<T, String>>, terpilih: T, onPilih: (T) -> Unit, onTutup: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onTutup, containerColor = Lark.warna.permukaan, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
            Text(judul, style = Huruf.judulLembar, color = Lark.warna.teks, modifier = Modifier.padding(bottom = 12.dp))
            pilihan.forEach { (nilai, nama) ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable {
                        onPilih(nilai)
                        onTutup()
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(nama, style = Huruf.baris, color = Lark.warna.teks, modifier = Modifier.weight(1f))
                    if (nilai == terpilih) Icon(Ikon.centang, contentDescription = null, tint = Lark.warna.aksenTeks, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

/**
 * 18 bahasa + ikuti sistem. Nama bahasa ditulis dalam bahasanya sendiri, dengan namanya
 * dalam bahasa app di bawahnya ("Deutsch / Jerman"), jadi terbaca oleh siapa pun.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LembarBahasa(terpilih: String, onPilih: (String) -> Unit, onTutup: () -> Unit) {
    val lokal = LocalConfiguration.current.locales[0] ?: Locale.ROOT
    val pilihan = remember { listOf(Bahasa.SISTEM) + Bahasa.TAG }
    ModalBottomSheet(onDismissRequest = onTutup, containerColor = Lark.warna.permukaan, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
        Text(stringResource(R.string.bahasa), style = Huruf.judulLembar, color = Lark.warna.teks, modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp))
        LazyColumn(contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
            items(pilihan, key = { it }) { tag ->
                val asli = Bahasa.NAMA[tag]
                val terjemahan = if (tag == Bahasa.SISTEM) null else Locale.forLanguageTag(tag).getDisplayName(lokal).replaceFirstChar { it.titlecase(lokal) }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable {
                        onTutup()
                        onPilih(tag)
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                        Text(asli ?: stringResource(R.string.bahasa_sistem), style = Huruf.baris, color = Lark.warna.teks)
                        if (terjemahan != null && !terjemahan.equals(asli, ignoreCase = true)) {
                            Text(terjemahan, style = Huruf.kecil, color = Lark.warna.teks2, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                    if (tag == terpilih) Icon(Ikon.centang, contentDescription = null, tint = Lark.warna.aksenTeks, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

/**
 * Donasi lewat Google Play Billing. Harga diambil dari Play bila produk sudah aktif;
 * sebelum itu harga cadangan tampil dan tombol memberi tahu donasi belum aktif.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LembarDukung(wadah: Wadah, onTutup: () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val donasi = wadah.donasi
    val nominal by donasi.pilihan.collectAsState()
    var dipilih by remember { mutableIntStateOf(1) }
    val pesanBelum = stringResource(R.string.dukung_belum)
    val pesanTerimaKasih = stringResource(R.string.terima_kasih)
    LaunchedEffect(donasi) { donasi.sambung() }
    LaunchedEffect(donasi) {
        donasi.terimaKasih.collect {
            Toast.makeText(context, pesanTerimaKasih, Toast.LENGTH_LONG).show()
            onTutup()
        }
    }
    fun beli(id: String) {
        if (activity == null || !donasi.beli(activity, id)) Toast.makeText(context, pesanBelum, Toast.LENGTH_LONG).show()
    }
    ModalBottomSheet(onDismissRequest = onTutup, containerColor = Lark.warna.permukaan, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 34.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Ikon.hati, contentDescription = null, tint = Lark.warna.merah, modifier = Modifier.size(44.dp))
            Text(stringResource(R.string.dukung_judul), style = Huruf.merek.copy(fontSize = Huruf.judulDokumen.fontSize), color = Lark.warna.teks, modifier = Modifier.padding(top = 14.dp))
            Text(stringResource(R.string.dukung_sub), style = Huruf.nilai, color = Lark.warna.teks2, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
            Column(Modifier.padding(top = 26.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                nominal.chunked(2).forEachIndexed { baris, pasangan ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        pasangan.forEachIndexed { kolom, n ->
                            val indeks = baris * 2 + kolom
                            val aktif = indeks == dipilih
                            Box(
                                Modifier
                                    .weight(1f)
                                    .heightIn(min = 56.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (aktif) Lark.warna.pilAktif else Lark.warna.garis)
                                    .then(if (aktif) Modifier.borderLark(Lark.warna.aksen) else Modifier)
                                    .clickable { dipilih = indeks },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(n.harga, style = Huruf.baris.copy(fontWeight = Huruf.tombol.fontWeight), color = if (aktif) Lark.warna.aksenTeks else Lark.warna.teks)
                            }
                        }
                    }
                }
            }
            BarisNilai(stringResource(R.string.dukung_jumlah_lain), { beli(Donasi.JUMLAH_LAIN) })
            Box(
                Modifier
                    .padding(top = 10.dp)
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(Lark.warna.aksen)
                    .clickable { nominal.getOrNull(dipilih)?.let { beli(it.id) } },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(R.string.dukung_tombol, nominal.getOrNull(dipilih)?.harga.orEmpty()),
                    style = Huruf.baris.copy(fontWeight = Huruf.merek.fontWeight),
                    color = Lark.warna.diatasAksen,
                )
            }
        }
    }
}

private fun Modifier.borderLark(warna: Color) = this.then(
    Modifier.border(BorderStroke(1.5.dp, warna), RoundedCornerShape(16.dp)),
)
