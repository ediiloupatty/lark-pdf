package com.larkpdf.app.ui.alat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.larkpdf.app.R
import com.larkpdf.app.Wadah
import com.larkpdf.app.data.Entri
import com.larkpdf.app.ui.SampulHalaman
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import com.larkpdf.engine.Galat
import com.larkpdf.engine.GalatMesin
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Kepala layar alat: kembali + judul (+ subjudul) + aksi di kanan. */
@Composable
fun KepalaAlat(judul: String, onKembali: () -> Unit, sub: String? = null, aksi: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 8.dp, end = 12.dp, top = 8.dp).heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onKembali) {
            Icon(Ikon.kembali, contentDescription = stringResource(R.string.kembali), tint = Lark.warna.teks, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(judul, style = Huruf.judulLayar, color = Lark.warna.teks, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub != null) Text(sub, style = Huruf.kecil, color = Lark.warna.teks2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        aksi()
    }
}

/** PDF masukan alat: sampul kecil, nama, dan keterangan (jumlah halaman, ukuran, atau galat). */
@Composable
fun BarisBerkas(wadah: Wadah, uri: String, nama: String, keterangan: String?, galat: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SampulHalaman(wadah, remember(uri) { Entri(uri, "", "", 0L) }, 38.dp, 50.dp)
        Column(Modifier.weight(1f)) {
            Text(nama, style = Huruf.barisTebal, color = Lark.warna.teks, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (keterangan != null) Text(keterangan, style = Huruf.kecil, color = if (galat) Lark.warna.merah else Lark.warna.teks2)
        }
    }
}

/** Satu pilihan radio (mis. cara pisah, tingkat kompres). */
@Composable
fun PilihanMode(judul: String, dipilih: Boolean, onPilih: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected = dipilih, role = Role.RadioButton, onClick = onPilih),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(selected = dipilih, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = Lark.warna.aksen, unselectedColor = Lark.warna.teks2))
        Text(judul, style = Huruf.baris, color = Lark.warna.teks)
    }
}

/** Menutup layar selagi PDF dibuat; sentuhan ditahan supaya tak memicu aksi lain. */
@Composable
fun LapisanSibuk() {
    Box(
        Modifier
            .fillMaxSize()
            .background(Lark.warna.latar.copy(alpha = 0.82f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            CircularProgressIndicator(color = Lark.warna.aksen)
            Text(stringResource(R.string.membuat_pdf), style = Huruf.baris, color = Lark.warna.teks)
        }
    }
}

/** Pesan untuk galat alat. */
fun pesanGalat(e: Throwable): Int = when ((e as? GalatMesin)?.galat) {
    Galat.SANDI -> R.string.bersandi_buka_dulu
    Galat.BERKAS, Galat.TAK_BISA_DICARI -> R.string.gagal_izin
    Galat.FORMAT -> R.string.gagal_rusak
    else -> R.string.gagal_buat
}

/** Cap waktu untuk nama berkas baru. */
fun capWaktu(): String = SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.ROOT).format(Date())

/** [1, 2, 3, 5] (nomor mulai 1) → "1-3, 5". */
fun ringkasNomor(nomor: List<Int>): String {
    val urut = nomor.sorted()
    val bagian = ArrayList<String>()
    var i = 0
    while (i < urut.size) {
        var j = i
        while (j + 1 < urut.size && urut[j + 1] == urut[j] + 1) j++
        bagian += if (i == j) "${urut[i]}" else "${urut[i]}-${urut[j]}"
        i = j + 1
    }
    return bagian.joinToString(", ")
}

/** Satu PDF hasil yang bisa diketuk untuk dibuka. */
@Composable
fun BarisHasil(nama: String, onClick: () -> Unit) {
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

/** Nama berkas tanpa akhiran .pdf (untuk nama hasil alat). */
fun tanpaPdf(nama: String) = nama.removeSuffix(".pdf").removeSuffix(".PDF")
