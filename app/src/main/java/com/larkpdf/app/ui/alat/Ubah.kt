package com.larkpdf.app.ui.alat

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.larkpdf.app.R
import com.larkpdf.app.Wadah
import com.larkpdf.app.data.HasilOcr
import com.larkpdf.app.data.HasilWord
import com.larkpdf.app.data.InfoBerkas
import com.larkpdf.app.data.TahapOcr
import com.larkpdf.app.data.TahapWord
import com.larkpdf.app.data.word.PenulisDocx
import com.larkpdf.app.ui.TombolAksen
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import com.larkpdf.engine.GalatMesin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** PDF ke Word: DOCX yang bisa diedit (paragraf, tabel, gambar), dibuat di perangkat. */
@Composable
fun PdfKeWord(wadah: Wadah, ruangBawah: PaddingValues, uri: String, onKembali: () -> Unit) {
    val context = LocalContext.current
    val lingkup = rememberCoroutineScope()
    var nama by remember { mutableStateOf("") }
    var jumlah by remember { mutableStateOf<Int?>(null) }
    var galat by remember { mutableStateOf<Int?>(null) }
    var tahap by remember { mutableStateOf<TahapWord?>(null) }
    var kerja by remember { mutableStateOf<Job?>(null) }
    var hasil by remember { mutableStateOf<HasilWord?>(null) }
    BackHandler {
        kerja?.cancel()
        onKembali()
    }
    LaunchedEffect(uri) {
        nama = withContext(Dispatchers.IO) { InfoBerkas.dari(context, uri.toUri()).nama }
        try {
            val d = wadah.penyusun.buka(uri)
            jumlah = d.jumlahHalaman
            d.tutup()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            galat = pesanGalat(e)
        }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(bottom = ruangBawah.calculateBottomPadding() + 72.dp)) {
            item {
                KepalaAlat(stringResource(R.string.alat_word), onKembali = {
                    kerja?.cancel()
                    onKembali()
                })
            }
            item {
                val ket = galat?.let { stringResource(it) } ?: jumlah?.let { pluralStringResource(R.plurals.jumlah_halaman, it, it) }
                BarisBerkas(wadah, uri, nama, ket, galat = galat != null)
            }
            val t = tahap
            val h = hasil
            when {
                t != null -> item {
                    Column(Modifier.padding(horizontal = 24.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val (teks, kemajuan) = when (t) {
                            is TahapWord.Halaman -> stringResource(R.string.word_halaman, t.ke, t.jumlah) to (t.ke - 1f) / t.jumlah
                            is TahapWord.Pindaian -> stringResource(R.string.word_pindaian, t.ke) to null
                            is TahapWord.Gambar -> stringResource(R.string.word_gambar, t.ke, t.jumlah) to (t.ke - 1f) / t.jumlah
                        }
                        Text(teks, style = Huruf.baris, color = Lark.warna.teks2)
                        if (kemajuan == null) {
                            LinearProgressIndicator(color = Lark.warna.aksen, trackColor = Lark.warna.garis, modifier = Modifier.fillMaxWidth())
                        } else {
                            LinearProgressIndicator(progress = { kemajuan }, color = Lark.warna.aksen, trackColor = Lark.warna.garis, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
                h != null -> {
                    item { BarisHasil(h.nama, onClick = { bukaDokumen(context, h.uri) }) }
                    item {
                        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { bukaDokumen(context, h.uri) }) { Text(stringResource(R.string.buka), color = Lark.warna.aksenTeks) }
                            TextButton(onClick = { bagikanDokumen(context, h.uri) }) { Text(stringResource(R.string.bagikan), color = Lark.warna.aksenTeks) }
                        }
                    }
                }
            }
        }
        if (tahap == null && hasil == null && jumlah != null) {
            TombolAksen(
                stringResource(R.string.word_ubah),
                ikon = Ikon.word,
                onClick = {
                    kerja = lingkup.launch {
                        try {
                            hasil = wadah.keWord.ubah(uri, tanpaPdf(nama)) { tahap = it }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            val pesan = if (e is GalatMesin) pesanGalat(e) else R.string.word_gagal
                            Toast.makeText(context, pesan, Toast.LENGTH_LONG).show()
                        } finally {
                            tahap = null
                        }
                    }
                },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = ruangBawah.calculateBottomPadding() + 8.dp),
            )
        }
    }
}

/** Buka DOCX hasil dengan app lain (Word, WPS, Google Dokumen…). */
private fun bukaDokumen(context: Context, uri: Uri) {
    val buka = Intent(Intent.ACTION_VIEW).setDataAndType(uriBersama(context, uri), PenulisDocx.MIME).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(buka)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.word_tak_ada_app, Toast.LENGTH_LONG).show()
    }
}

private fun bagikanDokumen(context: Context, uri: Uri) {
    val kirim = Intent(Intent.ACTION_SEND).apply {
        type = PenulisDocx.MIME
        putExtra(Intent.EXTRA_STREAM, uriBersama(context, uri))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(Intent.createChooser(kirim, null))
    } catch (_: ActivityNotFoundException) {
    }
}

/** Android 9: hasil ada di folder app (file://), jadi dibagikan lewat FileProvider sendiri. */
private fun uriBersama(context: Context, uri: Uri): Uri =
    if (uri.scheme == "file") FileProvider.getUriForFile(context, context.packageName + ".berkas", File(requireNotNull(uri.path))) else uri

/** Kenali teks (OCR): PDF hasil pindai jadi bisa dicari, dipilih, dan disalin. Hasilnya PDF baru. */
@Composable
fun KenaliTeks(wadah: Wadah, ruangBawah: PaddingValues, uri: String, onBuka: (Uri) -> Unit, onKembali: () -> Unit) {
    val context = LocalContext.current
    val sumberDaya = LocalResources.current
    val lingkup = rememberCoroutineScope()
    var nama by remember { mutableStateOf("") }
    var jumlah by remember { mutableStateOf<Int?>(null) }
    var galat by remember { mutableStateOf<Int?>(null) }
    var tahap by remember { mutableStateOf<TahapOcr?>(null) }
    var kerja by remember { mutableStateOf<Job?>(null) }
    var hasil by remember { mutableStateOf<HasilOcr?>(null) }
    // Kembali saat berjalan = batalkan; tak ada berkas setengah jadi yang tertinggal.
    BackHandler {
        kerja?.cancel()
        onKembali()
    }
    LaunchedEffect(uri) {
        nama = withContext(Dispatchers.IO) { InfoBerkas.dari(context, Uri.parse(uri)).nama }
        try {
            val d = wadah.penyusun.buka(uri)
            jumlah = d.jumlahHalaman
            d.tutup()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            galat = pesanGalat(e)
        }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(bottom = ruangBawah.calculateBottomPadding() + 72.dp)) {
            item {
                KepalaAlat(stringResource(R.string.alat_ocr), onKembali = {
                    kerja?.cancel()
                    onKembali()
                })
            }
            item {
                val ket = galat?.let { stringResource(it) } ?: jumlah?.let { pluralStringResource(R.plurals.jumlah_halaman, it, it) }
                BarisBerkas(wadah, uri, nama, ket, galat = galat != null)
            }
            val t = tahap
            val h = hasil
            when {
                t != null -> item {
                    Column(Modifier.padding(horizontal = 24.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        when (t) {
                            TahapOcr.Unduh -> {
                                Text(stringResource(R.string.ocr_menyiapkan), style = Huruf.baris, color = Lark.warna.teks2)
                                LinearProgressIndicator(color = Lark.warna.aksen, trackColor = Lark.warna.garis, modifier = Modifier.fillMaxWidth())
                            }
                            is TahapOcr.Halaman -> {
                                Text(stringResource(R.string.ocr_halaman, t.ke, t.jumlah), style = Huruf.baris, color = Lark.warna.teks2)
                                LinearProgressIndicator(
                                    progress = { (t.ke - 1).toFloat() / t.jumlah.coerceAtLeast(1) },
                                    color = Lark.warna.aksen,
                                    trackColor = Lark.warna.garis,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
                h != null -> {
                    item {
                        val teks = if (h.uri != null) pluralStringResource(R.plurals.ocr_dikenali, h.dikenali, h.dikenali) else stringResource(R.string.ocr_sudah_berteks)
                        Text(
                            teks,
                            style = if (h.uri != null) Huruf.judulLembar else Huruf.baris,
                            color = if (h.uri != null) Lark.warna.teks else Lark.warna.teks2,
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                        )
                    }
                    h.uri?.let { u -> item { BarisHasil(sumberDaya.getString(R.string.nama_ocr, tanpaPdf(nama)), onClick = { onBuka(u) }) } }
                }
            }
        }
        if (tahap == null && hasil == null && jumlah != null) {
            TombolAksen(
                stringResource(R.string.kenali_teks),
                ikon = Ikon.ocr,
                onClick = {
                    kerja = lingkup.launch {
                        try {
                            hasil = wadah.pengenal.kenali(uri, sumberDaya.getString(R.string.nama_ocr, tanpaPdf(nama))) { tahap = it }
                            wadah.semuaPdf.muat()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            val pesan = if (e is GalatMesin) pesanGalat(e) else R.string.ocr_tak_tersedia
                            Toast.makeText(context, pesan, Toast.LENGTH_LONG).show()
                        } finally {
                            tahap = null
                        }
                    }
                },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = ruangBawah.calculateBottomPadding() + 8.dp),
            )
        }
    }
}
