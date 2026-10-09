package com.larkpdf.app.ui.alat

import android.net.Uri
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.larkpdf.app.R
import com.larkpdf.app.Wadah
import com.larkpdf.app.data.HasilKompres
import com.larkpdf.app.data.InfoBerkas
import com.larkpdf.app.ui.TombolAksen
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import com.larkpdf.engine.Galat
import com.larkpdf.engine.GalatMesin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val TINGKAT_KOMPRES = listOf(R.string.kompres_tanpa_rugi, R.string.kompres_seimbang, R.string.kompres_terkecil)

/** Kompres: tiga tingkat; hasil PDF baru, aslinya utuh. Ukuran sebelum → sesudah ditampilkan. */
@Composable
fun Kompres(wadah: Wadah, ruangBawah: PaddingValues, uri: String, onBuka: (Uri) -> Unit, onKembali: () -> Unit) {
    val context = LocalContext.current
    val sumberDaya = LocalResources.current
    val lingkup = rememberCoroutineScope()
    var info by remember { mutableStateOf<InfoBerkas?>(null) }
    var tingkat by rememberSaveable { mutableIntStateOf(1) }
    var sibuk by remember { mutableStateOf(false) }
    var hasil by remember { mutableStateOf<HasilKompres?>(null) }
    BackHandler(enabled = !sibuk, onBack = onKembali)
    LaunchedEffect(uri) { info = withContext(Dispatchers.IO) { InfoBerkas.dari(context, Uri.parse(uri)) } }
    val nama = info?.nama.orEmpty()

    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(bottom = ruangBawah.calculateBottomPadding() + 72.dp)) {
            item { KepalaAlat(stringResource(R.string.alat_kompres), onKembali) }
            item { BarisBerkas(wadah, uri, nama, info?.ukuranBita?.let { Formatter.formatShortFileSize(context, it) }) }
            val h = hasil
            if (h == null) {
                item {
                    Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                        TINGKAT_KOMPRES.forEachIndexed { i, judul -> PilihanMode(stringResource(judul), tingkat == i) { tingkat = i } }
                    }
                }
            } else {
                item {
                    Column(Modifier.padding(horizontal = 24.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val lama = Formatter.formatShortFileSize(context, h.lama)
                        if (h.uri != null) {
                            val hemat = if (h.lama > 0) ((1 - h.baru.toDouble() / h.lama) * 100).roundToInt() else 0
                            Text("$lama → ${Formatter.formatShortFileSize(context, h.baru)}", style = Huruf.judulLembar, color = Lark.warna.teks)
                            Text(stringResource(R.string.kompres_hemat, hemat), style = Huruf.kecil, color = Lark.warna.aksenTeks)
                        } else {
                            Text(stringResource(R.string.kompres_tak_bisa), style = Huruf.baris, color = Lark.warna.teks2)
                        }
                    }
                }
                h.uri?.let { u -> item { BarisHasil(sumberDaya.getString(R.string.nama_kompres, tanpaPdf(nama)), onClick = { onBuka(u) }) } }
            }
        }
        if (hasil == null && info != null) {
            TombolAksen(
                stringResource(R.string.alat_kompres),
                ikon = Ikon.kompres,
                onClick = {
                    lingkup.launch {
                        sibuk = true
                        try {
                            hasil = wadah.penyusun.kompres(uri, tingkat, sumberDaya.getString(R.string.nama_kompres, tanpaPdf(nama)))
                            wadah.semuaPdf.muat()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Toast.makeText(context, pesanGalat(e), Toast.LENGTH_LONG).show()
                        } finally {
                            sibuk = false
                        }
                    }
                },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = ruangBawah.calculateBottomPadding() + 8.dp),
            )
        }
        if (sibuk) LapisanSibuk()
    }
}

/** Kunci dengan password (AES-256): PDF baru yang hanya terbuka dengan password itu. */
@Composable
fun KunciPdf(wadah: Wadah, ruangBawah: PaddingValues, uri: String, onHasil: (Uri) -> Unit, onKembali: () -> Unit) {
    val context = LocalContext.current
    val sumberDaya = LocalResources.current
    val lingkup = rememberCoroutineScope()
    var info by remember { mutableStateOf<InfoBerkas?>(null) }
    // null = sedang diperiksa; true = PDF sudah berpassword dan sandinya belum diketahui.
    var perluSandiLama by remember { mutableStateOf<Boolean?>(null) }
    var sandiLama by remember { mutableStateOf("") }
    var lamaSalah by remember { mutableStateOf(false) }
    var sandi by remember { mutableStateOf("") }
    var ulangi by remember { mutableStateOf("") }
    var sibuk by remember { mutableStateOf(false) }
    BackHandler(enabled = !sibuk, onBack = onKembali)
    LaunchedEffect(uri) {
        info = withContext(Dispatchers.IO) { InfoBerkas.dari(context, Uri.parse(uri)) }
        perluSandiLama = try {
            wadah.penyusun.terenkripsi(uri)
            false
        } catch (e: GalatMesin) {
            e.galat == Galat.SANDI
        }
    }
    val nama = info?.nama.orEmpty()
    val beda = ulangi.isNotEmpty() && ulangi != sandi
    val siap = perluSandiLama != null && sandi.isNotEmpty() && ulangi == sandi && (perluSandiLama == false || sandiLama.isNotEmpty())

    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(bottom = ruangBawah.calculateBottomPadding() + 72.dp)) {
            item { KepalaAlat(stringResource(R.string.alat_kunci), onKembali) }
            item { BarisBerkas(wadah, uri, nama, info?.ukuranBita?.let { Formatter.formatShortFileSize(context, it) }) }
            item {
                Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (perluSandiLama == true) {
                        KolomSandi(sandiLama, { sandiLama = it; lamaSalah = false }, stringResource(R.string.sandi_sekarang), if (lamaSalah) stringResource(R.string.sandi_salah) else null)
                    }
                    KolomSandi(sandi, { sandi = it }, stringResource(R.string.sandi_baru), null)
                    KolomSandi(ulangi, { ulangi = it }, stringResource(R.string.ulangi_sandi), if (beda) stringResource(R.string.sandi_beda) else null)
                }
            }
        }
        if (siap) {
            TombolAksen(
                stringResource(R.string.kunci),
                ikon = Ikon.gembok,
                onClick = {
                    lingkup.launch {
                        sibuk = true
                        try {
                            val lama = sandiLama.takeIf { perluSandiLama == true }
                            onHasil(wadah.penyusun.kunci(uri, lama, sandi, sumberDaya.getString(R.string.nama_terkunci, tanpaPdf(nama))))
                            wadah.semuaPdf.muat()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            if ((e as? GalatMesin)?.galat == Galat.SANDI) lamaSalah = true
                            else Toast.makeText(context, pesanGalat(e), Toast.LENGTH_LONG).show()
                        } finally {
                            sibuk = false
                        }
                    }
                },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = ruangBawah.calculateBottomPadding() + 8.dp),
            )
        }
        if (sibuk) LapisanSibuk()
    }
}

/** Hapus password dan pembatasan: PDF baru yang terbuka tanpa password. */
@Composable
fun HapusSandi(wadah: Wadah, ruangBawah: PaddingValues, uri: String, onHasil: (Uri) -> Unit, onKembali: () -> Unit) {
    val context = LocalContext.current
    val sumberDaya = LocalResources.current
    val lingkup = rememberCoroutineScope()
    var info by remember { mutableStateOf<InfoBerkas?>(null) }
    // null = diperiksa; TANPA = tak berpassword; BISA = password diingat/tak perlu; PERLU = minta password.
    var status by remember { mutableStateOf<StatusSandi?>(null) }
    var sandi by remember { mutableStateOf("") }
    var salah by remember { mutableStateOf(false) }
    var sibuk by remember { mutableStateOf(false) }
    BackHandler(enabled = !sibuk, onBack = onKembali)
    LaunchedEffect(uri) {
        info = withContext(Dispatchers.IO) { InfoBerkas.dari(context, Uri.parse(uri)) }
        status = try {
            if (wadah.penyusun.terenkripsi(uri)) StatusSandi.BISA else StatusSandi.TANPA
        } catch (e: GalatMesin) {
            if (e.galat == Galat.SANDI) StatusSandi.PERLU else StatusSandi.GAGAL
        }
    }
    val nama = info?.nama.orEmpty()

    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(bottom = ruangBawah.calculateBottomPadding() + 72.dp)) {
            item { KepalaAlat(stringResource(R.string.alat_hapus_sandi), onKembali) }
            item { BarisBerkas(wadah, uri, nama, info?.ukuranBita?.let { Formatter.formatShortFileSize(context, it) }) }
            item {
                Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                    when (status) {
                        StatusSandi.TANPA -> Text(stringResource(R.string.tak_berpassword), style = Huruf.baris, color = Lark.warna.teks2)
                        StatusSandi.GAGAL -> Text(stringResource(R.string.gagal_rusak), style = Huruf.baris, color = Lark.warna.merah)
                        StatusSandi.PERLU -> KolomSandi(sandi, { sandi = it; salah = false }, stringResource(R.string.sandi_label), if (salah) stringResource(R.string.sandi_salah) else null)
                        else -> Unit
                    }
                }
            }
        }
        if (status == StatusSandi.BISA || (status == StatusSandi.PERLU && sandi.isNotEmpty())) {
            TombolAksen(
                stringResource(R.string.alat_hapus_sandi),
                ikon = Ikon.gembokBuka,
                onClick = {
                    lingkup.launch {
                        sibuk = true
                        try {
                            val s = sandi.takeIf { status == StatusSandi.PERLU }
                            onHasil(wadah.penyusun.hapusSandi(uri, s, sumberDaya.getString(R.string.nama_tanpa_sandi, tanpaPdf(nama))))
                            wadah.semuaPdf.muat()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            if ((e as? GalatMesin)?.galat == Galat.SANDI) salah = true
                            else Toast.makeText(context, pesanGalat(e), Toast.LENGTH_LONG).show()
                        } finally {
                            sibuk = false
                        }
                    }
                },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = ruangBawah.calculateBottomPadding() + 8.dp),
            )
        }
        if (sibuk) LapisanSibuk()
    }
}

private enum class StatusSandi { TANPA, BISA, PERLU, GAGAL }

@Composable
private fun KolomSandi(nilai: String, onUbah: (String) -> Unit, label: String, galat: String?) {
    OutlinedTextField(
        value = nilai,
        onValueChange = onUbah,
        label = { Text(label) },
        singleLine = true,
        isError = galat != null,
        supportingText = if (galat != null) ({ Text(galat) }) else null,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Lark.warna.aksen, cursorColor = Lark.warna.aksen),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Satu PDF hasil yang bisa diketuk untuk dibuka. */
@Composable
private fun BarisHasil(nama: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onClick).padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(Ikon.berkas, contentDescription = null, tint = Lark.warna.teks2, modifier = Modifier.size(20.dp))
        Text(nama, style = Huruf.baris, color = Lark.warna.teks, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Icon(Ikon.lanjut, contentDescription = null, tint = Lark.warna.teks3, modifier = Modifier.size(18.dp))
    }
}

private fun tanpaPdf(nama: String) = nama.removeSuffix(".pdf").removeSuffix(".PDF")
