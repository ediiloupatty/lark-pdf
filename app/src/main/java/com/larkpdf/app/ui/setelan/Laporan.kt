package com.larkpdf.app.ui.setelan

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.larkpdf.app.R
import com.larkpdf.app.data.Pelapor
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Lark

/** Setelan › Laporkan masalah: masalah atau saran, pesan, email opsional untuk balasan. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LembarLaporan(pelapor: Pelapor, onTutup: () -> Unit) {
    val context = LocalContext.current.applicationContext
    var jenis by rememberSaveable { mutableStateOf(Pelapor.Jenis.MASALAH) }
    var pesan by rememberSaveable { mutableStateOf("") }
    var kontak by rememberSaveable { mutableStateOf("") }
    var mengirim by remember { mutableStateOf(false) }
    val boleh = pesan.isNotBlank() && !mengirim
    val teksTerkirim = stringResource(R.string.laporan_terkirim)
    val teksAntre = stringResource(R.string.laporan_antre)
    val warnaIsian = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = Lark.warna.aksen,
        focusedLabelColor = Lark.warna.aksenTeks,
        cursorColor = Lark.warna.aksen,
    )

    ModalBottomSheet(
        onDismissRequest = onTutup,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Lark.warna.permukaan,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            Modifier
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        ) {
            Text(stringResource(R.string.laporkan_masalah), style = Huruf.judulLembar, color = Lark.warna.teks)

            Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pelapor.Jenis.entries.forEach { j ->
                    val aktif = j == jenis
                    Box(
                        Modifier
                            .heightIn(min = 40.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (aktif) Lark.warna.pilAktif else Lark.warna.garis)
                            .clickable { jenis = j }
                            .padding(horizontal = 18.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            stringResource(if (j == Pelapor.Jenis.MASALAH) R.string.laporan_masalah else R.string.laporan_saran),
                            style = Huruf.baris,
                            color = if (aktif) Lark.warna.aksenTeks else Lark.warna.teks2,
                        )
                    }
                }
            }

            OutlinedTextField(
                value = pesan,
                onValueChange = { pesan = it.take(4000) },
                label = { Text(stringResource(R.string.laporan_pesan)) },
                minLines = 4,
                maxLines = 8,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                colors = warnaIsian,
                modifier = Modifier.padding(top = 16.dp).fillMaxWidth(),
            )
            OutlinedTextField(
                value = kontak,
                onValueChange = { kontak = it.take(200) },
                label = { Text(stringResource(R.string.laporan_email)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done),
                colors = warnaIsian,
                modifier = Modifier.padding(top = 10.dp).fillMaxWidth(),
            )
            Text(
                stringResource(R.string.laporan_ikut),
                style = Huruf.kecil,
                color = Lark.warna.teks3,
                modifier = Modifier.padding(top = 10.dp),
            )

            Box(
                Modifier
                    .padding(top = 18.dp)
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .alpha(if (boleh) 1f else 0.4f)
                    .clip(RoundedCornerShape(26.dp))
                    .background(Lark.warna.aksen)
                    .clickable(enabled = boleh) {
                        mengirim = true
                        pelapor.kirim(jenis, pesan, kontak) { hasil ->
                            Toast.makeText(context, if (hasil == Pelapor.Hasil.TERKIRIM) teksTerkirim else teksAntre, Toast.LENGTH_LONG).show()
                        }
                        onTutup()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.kirim), style = Huruf.tombol, color = Lark.warna.diatasAksen)
            }
        }
    }
}

/** Ditampilkan sekali saat app dibuka lagi sesudah crash: kirim laporannya atau tidak. */
@Composable
fun DialogCrash(pelapor: Pelapor) {
    val crash by pelapor.crash.collectAsState()
    val c = crash ?: return
    val context = LocalContext.current.applicationContext
    val teksTerkirim = stringResource(R.string.laporan_terkirim)
    val teksAntre = stringResource(R.string.laporan_antre)
    AlertDialog(
        onDismissRequest = { pelapor.abaikanCrash() },
        containerColor = Lark.warna.permukaan,
        title = { Text(stringResource(R.string.crash_judul), style = Huruf.judulLembar, color = Lark.warna.teks) },
        text = { Text(stringResource(R.string.crash_isi), style = Huruf.baris, color = Lark.warna.teks2) },
        confirmButton = {
            TextButton(onClick = {
                pelapor.kirimCrash(c) { hasil ->
                    Toast.makeText(context, if (hasil == Pelapor.Hasil.TERKIRIM) teksTerkirim else teksAntre, Toast.LENGTH_LONG).show()
                }
            }) { Text(stringResource(R.string.kirim), color = Lark.warna.aksenTeks) }
        },
        dismissButton = {
            TextButton(onClick = { pelapor.abaikanCrash() }) { Text(stringResource(R.string.jangan), color = Lark.warna.teks2) }
        },
    )
}
