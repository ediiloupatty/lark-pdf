package com.larkpdf.app.ui.pembaca

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.larkpdf.app.R
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import com.larkpdf.engine.Isian
import com.larkpdf.engine.JenisIsian

/** Kolom teks formulir yang sedang diisi di [halaman]. */
data class IsianAktif(val halaman: Int, val isian: Isian)

/**
 * Panel isian di atas keyboard: label kolom, teksnya, lalu ▲ ▼ untuk pindah ke
 * kolom sebelumnya/berikutnya (lintas halaman) dan ✓ untuk selesai.
 */
@Composable
fun PanelIsian(
    isian: Isian,
    teks: TextFieldValue,
    onTeks: (TextFieldValue) -> Unit,
    onSebelumnya: () -> Unit,
    onBerikutnya: () -> Unit,
    onSelesai: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fokus = remember { FocusRequester() }
    LaunchedEffect(isian.indeks, isian.kotak) { fokus.requestFocus() }
    val bentuk = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    Column(
        modifier
            .fillMaxWidth()
            .shadow(16.dp, bentuk)
            .background(Lark.warna.permukaan, bentuk)
            .navigationBarsPadding()
            .imePadding()
            .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 8.dp),
    ) {
        Text(
            isian.labelRapi,
            style = Huruf.kecil,
            color = Lark.warna.teks2,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 4.dp, end = 12.dp, bottom = 6.dp),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = teks,
                onValueChange = onTeks,
                singleLine = !isian.banyakBaris,
                maxLines = if (isian.banyakBaris) 4 else 1,
                visualTransformation = if (isian.sandi) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (isian.sandi) KeyboardType.Password else KeyboardType.Text,
                    imeAction = if (isian.banyakBaris) ImeAction.Default else ImeAction.Next,
                ),
                keyboardActions = KeyboardActions(onNext = { onBerikutnya() }),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Lark.warna.aksen, cursorColor = Lark.warna.aksen),
                modifier = Modifier.weight(1f).focusRequester(fokus),
            )
            IconButton(onClick = onSebelumnya) {
                Icon(Ikon.atas, contentDescription = stringResource(R.string.isian_sebelumnya), tint = Lark.warna.teks, modifier = Modifier.size(22.dp))
            }
            IconButton(onClick = onBerikutnya) {
                Icon(Ikon.bawah, contentDescription = stringResource(R.string.isian_berikutnya), tint = Lark.warna.teks, modifier = Modifier.size(22.dp))
            }
            IconButton(onClick = onSelesai) {
                Icon(Ikon.centang, contentDescription = stringResource(R.string.selesai), tint = Lark.warna.aksenTeks, modifier = Modifier.size(22.dp))
            }
        }
    }
}

/** Teks awal panel: kursor di ujung isi kolom. */
fun teksAwal(isian: Isian) = TextFieldValue(isian.nilai, TextRange(isian.nilai.length))

/** Pilih opsi menu/daftar. Satu pilihan: ketuk = selesai. Banyak pilihan: centang lalu Selesai. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LembarOpsi(isian: Isian, onPilih: (Set<Int>) -> Unit, onTutup: () -> Unit) {
    val banyak = isian.banyakPilihan
    val dipilih = remember(isian) { mutableStateListOf<Int>().apply { addAll(isian.terpilih) } }
    ModalBottomSheet(onDismissRequest = onTutup, containerColor = Lark.warna.permukaan, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
        Column(Modifier.padding(bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(isian.labelRapi, style = Huruf.judulLembar, color = Lark.warna.teks, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (banyak) {
                    TextButton(onClick = { onPilih(dipilih.toSet()) }) {
                        Text(stringResource(R.string.selesai), style = Huruf.tombol, color = Lark.warna.aksenTeks)
                    }
                }
            }
            LazyColumn {
                itemsIndexed(isian.opsi) { i, opsi ->
                    val aktif = i in dipilih
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .then(
                                if (banyak) {
                                    Modifier.toggleable(value = aktif, role = Role.Checkbox) { if (it) dipilih.add(i) else dipilih.remove(i) }
                                } else {
                                    Modifier.selectable(selected = aktif, role = Role.RadioButton) { onPilih(setOf(i)) }
                                },
                            )
                            .padding(horizontal = 24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        if (banyak) {
                            Checkbox(
                                checked = aktif,
                                onCheckedChange = null,
                                colors = CheckboxDefaults.colors(checkedColor = Lark.warna.aksen, checkmarkColor = Lark.warna.diatasAksen, uncheckedColor = Lark.warna.teks2),
                            )
                        } else {
                            RadioButton(selected = aktif, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = Lark.warna.aksen, unselectedColor = Lark.warna.teks2))
                        }
                        Text(opsi, style = Huruf.baris, color = Lark.warna.teks, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** Isian yang bisa langsung diubah dengan ketukan (bukan hanya-baca). */
val Isian.bisaDiubah get() = !bacaSaja && (jenis != JenisIsian.MENU && jenis != JenisIsian.DAFTAR || opsi.isNotEmpty())
