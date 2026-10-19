package com.larkpdf.app.ui

import android.app.Activity
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.larkpdf.app.R
import com.larkpdf.app.data.TahapOcr
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark

/**
 * Pemindai dokumen ML Kit: deteksi tepi, luruskan, filter, langsung jadi PDF.
 * Kamera dijalankan oleh Google Play services, jadi app tak meminta izin kamera.
 */
@Composable
fun rememberPemindai(onHasil: (Uri) -> Unit): () -> Unit {
    val activity = LocalActivity.current
    val context = LocalContext.current
    val pesanGagal = stringResource(R.string.pindai_gagal)
    val peluncur = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { hasil ->
        if (hasil.resultCode == Activity.RESULT_OK) {
            GmsDocumentScanningResult.fromActivityResultIntent(hasil.data)?.pdf?.uri?.let(onHasil)
        }
    }
    return remember(activity, peluncur) {
        mulai@{
            val a = activity ?: return@mulai
            val opsi = GmsDocumentScannerOptions.Builder()
                .setGalleryImportAllowed(true)
                .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_PDF)
                .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                .build()
            GmsDocumentScanning.getClient(opsi).getStartScanIntent(a)
                .addOnSuccessListener { peluncur.launch(IntentSenderRequest.Builder(it).build()) }
                .addOnFailureListener { Toast.makeText(context, pesanGagal, Toast.LENGTH_LONG).show() }
        }
    }
}

/** Pemindai yang sama untuk satu lembar kertas berisi tanda tangan: hasilnya gambar JPEG, bukan PDF. */
@Composable
fun rememberPemindaiGambar(onHasil: (Uri) -> Unit): () -> Unit {
    val activity = LocalActivity.current
    val context = LocalContext.current
    val pesanGagal = stringResource(R.string.pindai_gagal)
    val peluncur = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { hasil ->
        if (hasil.resultCode == Activity.RESULT_OK) {
            GmsDocumentScanningResult.fromActivityResultIntent(hasil.data)?.pages?.firstOrNull()?.imageUri?.let(onHasil)
        }
    }
    return remember(activity, peluncur) {
        mulai@{
            val a = activity ?: return@mulai
            val opsi = GmsDocumentScannerOptions.Builder()
                .setGalleryImportAllowed(false)
                .setPageLimit(1)
                .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
                .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_BASE)
                .build()
            GmsDocumentScanning.getClient(opsi).getStartScanIntent(a)
                .addOnSuccessListener { peluncur.launch(IntentSenderRequest.Builder(it).build()) }
                .addOnFailureListener { Toast.makeText(context, pesanGagal, Toast.LENGTH_LONG).show() }
        }
    }
}

/** Hasil pindai sedang dikenali teksnya; Lewati = simpan tanpa OCR. */
@Composable
fun LapisanKenaliPindaian(tahap: TahapOcr, onLewati: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Lark.warna.latar)
            .pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(Ikon.ocr, contentDescription = null, tint = Lark.warna.aksen, modifier = Modifier.size(36.dp))
            Text(stringResource(R.string.kenali_teks), style = Huruf.judulLembar, color = Lark.warna.teks)
            when (tahap) {
                TahapOcr.Unduh -> {
                    Text(stringResource(R.string.ocr_menyiapkan), style = Huruf.kecil, color = Lark.warna.teks2)
                    LinearProgressIndicator(color = Lark.warna.aksen, trackColor = Lark.warna.garis, modifier = Modifier.fillMaxWidth())
                }
                is TahapOcr.Halaman -> {
                    Text(stringResource(R.string.ocr_halaman, tahap.ke, tahap.jumlah), style = Huruf.kecil, color = Lark.warna.teks2)
                    LinearProgressIndicator(
                        progress = { (tahap.ke - 1).toFloat() / tahap.jumlah.coerceAtLeast(1) },
                        color = Lark.warna.aksen,
                        trackColor = Lark.warna.garis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            TextButton(onClick = onLewati) { Text(stringResource(R.string.lewati), style = Huruf.tombol, color = Lark.warna.teks2) }
        }
    }
}
