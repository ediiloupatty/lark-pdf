package com.larkpdf.app.ui.pembaca

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.larkpdf.app.R
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import com.larkpdf.engine.GalatSunting
import com.larkpdf.engine.HasilSuntingTeks
import com.larkpdf.engine.Kotak
import com.larkpdf.engine.PotonganTeks

/**
 * Teks yang sedang diubah di [halaman]: [potongan] null = teks baru di titik ([fx], [fy]).
 */
class SuntingAktif(val halaman: Int, val potongan: PotonganTeks?, val fx: Float, val fy: Float) {
    /** Kotak yang disorot selama mengetik. */
    val kotak: Kotak get() = potongan?.kotak ?: Kotak(fx, fy - 0.008f, (fx + 0.2f).coerceAtMost(1f), fy + 0.008f)

    fun teksAwal(): TextFieldValue {
        val t = potongan?.teks.orEmpty()
        return TextFieldValue(t, TextRange(t.length))
    }
}

/** Kepala mode Edit teks / Edit gambar ([judul]): selesai dan simpan. */
@Composable
fun KepalaSunting(@StringRes judul: Int, bisaSimpan: Boolean, onTutup: () -> Unit, onSimpan: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Lark.warna.latar.copy(alpha = 0.94f))
            .statusBarsPadding()
            .heightIn(min = 56.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onTutup) {
            Icon(Ikon.tutup, contentDescription = stringResource(R.string.selesai), tint = Lark.warna.teks, modifier = Modifier.size(20.dp))
        }
        Text(stringResource(judul), style = Huruf.barisTebal, color = Lark.warna.teks, modifier = Modifier.weight(1f))
        TextButton(onClick = onSimpan, enabled = bisaSimpan) {
            Text(stringResource(R.string.simpan), style = Huruf.tombol, color = if (bisaSimpan) Lark.warna.aksenTeks else Lark.warna.teks3)
        }
    }
}

/** Panel ketik di atas keyboard: teks potongan (atau kosong untuk teks baru), ✕ batal, ✓ terapkan. */
@Composable
fun PanelSunting(
    aktif: SuntingAktif,
    teks: TextFieldValue,
    onTeks: (TextFieldValue) -> Unit,
    sibuk: Boolean,
    onTerapkan: () -> Unit,
    onBatal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fokus = remember { FocusRequester() }
    LaunchedEffect(aktif) { fokus.requestFocus() }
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
            stringResource(if (aktif.potongan == null) R.string.sunting_tambah else R.string.sunting_ubah),
            style = Huruf.kecil,
            color = Lark.warna.teks2,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = teks,
                onValueChange = { if (!sibuk) onTeks(it.copy(text = it.text.replace('\n', ' '))) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (!sibuk) onTerapkan() }),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Lark.warna.aksen, cursorColor = Lark.warna.aksen),
                modifier = Modifier.weight(1f).focusRequester(fokus),
            )
            IconButton(onClick = onBatal, enabled = !sibuk) {
                Icon(Ikon.tutup, contentDescription = stringResource(R.string.batal), tint = Lark.warna.teks2, modifier = Modifier.size(20.dp))
            }
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                if (sibuk) {
                    CircularProgressIndicator(color = Lark.warna.aksen, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                } else {
                    IconButton(onClick = onTerapkan) {
                        Icon(Ikon.centang, contentDescription = stringResource(R.string.terapkan), tint = Lark.warna.aksenTeks, modifier = Modifier.size(22.dp))
                    }
                }
            }
        }
    }
}

/** Peringatan sebelum mengubah teks (teks dari gambar, PDF bertanda tangan digital). */
@Composable
fun DialogSunting(@StringRes judul: Int, @StringRes isi: Int, onLanjut: () -> Unit, onBatal: () -> Unit) {
    AlertDialog(
        onDismissRequest = onBatal,
        containerColor = Lark.warna.permukaan,
        title = { Text(stringResource(judul), style = Huruf.judulLembar, color = Lark.warna.teks) },
        text = { Text(stringResource(isi), style = Huruf.baris, color = Lark.warna.teks2) },
        confirmButton = {
            TextButton(onClick = onLanjut) { Text(stringResource(R.string.lanjutkan), color = Lark.warna.aksenTeks) }
        },
        dismissButton = {
            TextButton(onClick = onBatal) { Text(stringResource(R.string.batal), color = Lark.warna.teks2) }
        },
    )
}

/** Pesan untuk suntingan yang gagal; null = berhasil. */
fun pesanSunting(r: Resources, h: HasilSuntingTeks): String? = when (h.galat) {
    null -> null
    GalatSunting.HURUF -> r.getString(R.string.sunting_galat_huruf, String(Character.toChars(h.huruf.coerceIn(0x20, Character.MAX_CODE_POINT))))
    GalatSunting.TAK_AMAN -> r.getString(R.string.sunting_galat_tak_aman)
    GalatSunting.TAK_BISA, GalatSunting.TAK_ADA -> r.getString(R.string.sunting_galat_tak_bisa)
    // FORMAT hanya untuk gambar baru (Edit gambar); tak muncul di suntingan teks.
    GalatSunting.GAGAL, GalatSunting.FORMAT -> r.getString(R.string.sunting_galat)
}
