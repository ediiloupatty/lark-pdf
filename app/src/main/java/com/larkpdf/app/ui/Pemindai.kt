package com.larkpdf.app.ui

import android.app.Activity
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.larkpdf.app.R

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
