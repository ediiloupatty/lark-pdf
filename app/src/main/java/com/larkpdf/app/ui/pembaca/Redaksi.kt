package com.larkpdf.app.ui.pembaca

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.larkpdf.app.R
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import com.larkpdf.engine.Kotak

/** Pembaca dibuka dari tab Alat langsung dalam mode ini. */
enum class ModeAwal { REDAKSI, TTD, SUNTING, GAMBAR }

/** Cara menandai: seret kotak bebas, atau seret di atas teks. */
enum class CaraRedaksi { KOTAK, TEKS }

/** Satu area yang akan diredaksi (pecahan halaman). */
data class TandaRedaksi(val halaman: Int, val kotak: Kotak)

/** Pilihan teks yang diseret dalam mode redaksi. */
val WARNA_PILIH_REDAKSI = Color.Black.copy(alpha = 0.45f)

@Composable
fun KepalaRedaksi(jumlah: Int, onTutup: () -> Unit, onTerapkan: () -> Unit) {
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
            Icon(Ikon.tutup, contentDescription = stringResource(R.string.batal), tint = Lark.warna.teks, modifier = Modifier.size(20.dp))
        }
        Text(stringResource(R.string.alat_redaksi), style = Huruf.barisTebal, color = Lark.warna.teks, modifier = Modifier.weight(1f))
        TextButton(onClick = onTerapkan, enabled = jumlah > 0) {
            Text(
                stringResource(R.string.terapkan),
                style = Huruf.tombol,
                color = if (jumlah > 0) Lark.warna.merah else Lark.warna.teks3,
            )
        }
    }
}

/** Kapsul bawah mode redaksi: Area · Teks | Cari · Urungkan. */
@Composable
fun KapsulRedaksi(cara: CaraRedaksi, onCara: (CaraRedaksi) -> Unit, bisaUrung: Boolean, onUrung: () -> Unit, onCari: () -> Unit, modifier: Modifier = Modifier) {
    val bentuk = RoundedCornerShape(30.dp)
    Row(
        modifier
            .shadow(18.dp, bentuk)
            .clip(bentuk)
            .background(Lark.warna.kapsul)
            .border(1.dp, Lark.warna.garis, bentuk)
            .height(60.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        TombolCara(Ikon.area, R.string.redaksi_area, cara == CaraRedaksi.KOTAK) { onCara(CaraRedaksi.KOTAK) }
        TombolCara(Ikon.teks, R.string.redaksi_teks, cara == CaraRedaksi.TEKS) { onCara(CaraRedaksi.TEKS) }
        Box(Modifier.padding(horizontal = 4.dp).size(1.dp, 26.dp).background(Lark.warna.garis))
        IconButton(onClick = onCari) {
            Icon(Ikon.cari, contentDescription = stringResource(R.string.cari_di_dokumen), tint = Lark.warna.teks, modifier = Modifier.size(22.dp))
        }
        IconButton(onClick = onUrung, enabled = bisaUrung) {
            Icon(
                Ikon.urung,
                contentDescription = stringResource(R.string.urungkan),
                tint = if (bisaUrung) Lark.warna.teks else Lark.warna.teks3,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun TombolCara(ikon: ImageVector, @StringRes nama: Int, aktif: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(if (aktif) Lark.warna.merah.copy(alpha = 0.18f) else Color.Transparent)
            .selectable(selected = aktif, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(ikon, contentDescription = stringResource(nama), tint = if (aktif) Lark.warna.merah else Lark.warna.teks, modifier = Modifier.size(22.dp))
    }
}

/** Hasil cari dalam mode redaksi: tandai semua sekaligus. */
@Composable
fun ChipRedaksiSemua(jumlah: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .shadow(12.dp, RoundedCornerShape(24.dp))
            .clip(RoundedCornerShape(24.dp))
            .background(Lark.warna.kapsul)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Ikon.redaksi, contentDescription = null, tint = Lark.warna.merah, modifier = Modifier.size(20.dp))
        Text(stringResource(R.string.redaksi_semua, jumlah), style = Huruf.tombol, color = Lark.warna.teks)
    }
}

@Composable
fun DialogTerapkanRedaksi(onRedaksi: () -> Unit, onBatal: () -> Unit) {
    AlertDialog(
        onDismissRequest = onBatal,
        containerColor = Lark.warna.permukaan,
        title = { Text(stringResource(R.string.redaksi_tanya_judul), style = Huruf.judulLembar, color = Lark.warna.teks) },
        text = { Text(stringResource(R.string.redaksi_tanya_isi), style = Huruf.baris, color = Lark.warna.teks2) },
        confirmButton = {
            TextButton(onClick = onRedaksi) { Text(stringResource(R.string.alat_redaksi), color = Lark.warna.merah) }
        },
        dismissButton = {
            TextButton(onClick = onBatal) { Text(stringResource(R.string.batal), color = Lark.warna.teks2) }
        },
    )
}

@Composable
fun DialogBuangTanda(onBuang: () -> Unit, onBatal: () -> Unit) {
    AlertDialog(
        onDismissRequest = onBatal,
        containerColor = Lark.warna.permukaan,
        title = { Text(stringResource(R.string.redaksi_buang_judul), style = Huruf.judulLembar, color = Lark.warna.teks) },
        confirmButton = {
            TextButton(onClick = onBuang) { Text(stringResource(R.string.buang), color = Lark.warna.merah) }
        },
        dismissButton = {
            TextButton(onClick = onBatal) { Text(stringResource(R.string.batal), color = Lark.warna.teks2) }
        },
    )
}
