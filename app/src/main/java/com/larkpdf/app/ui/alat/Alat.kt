package com.larkpdf.app.ui.alat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.larkpdf.app.R
import com.larkpdf.app.Wadah
import com.larkpdf.app.ui.GarisTipis
import com.larkpdf.app.ui.LabelBagian
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import kotlinx.coroutines.launch

/** [kolom] = jumlah kotak per baris di tampilan kotak-kotak. */
private class Kelompok(val judul: Int, val kolom: Int, val alat: List<AlatPdf>)
private class AlatPdf(val ikon: ImageVector, val judul: Int, val aksi: (() -> Unit)? = null)

/** Semua alat, sebagai kotak-kotak (bawaan) atau daftar; pilihan tampilan diingat. Yang belum dibuat tampil redup. */
@Composable
fun Alat(
    wadah: Wadah,
    ruangBawah: PaddingValues,
    onPindai: () -> Unit,
    onGambar: () -> Unit,
    onGabung: () -> Unit,
    onPisah: () -> Unit,
    onAturHalaman: () -> Unit,
    onKompres: () -> Unit,
    onKunci: () -> Unit,
    onHapusSandi: () -> Unit,
    onKenaliTeks: () -> Unit,
    onRedaksi: () -> Unit,
    onTtdDigital: () -> Unit,
    onSuntingTeks: () -> Unit,
    onSuntingGambar: () -> Unit,
    onKeWord: () -> Unit,
    onBandingkan: () -> Unit,
) {
    val w = Lark.warna
    val lingkup = rememberCoroutineScope()
    val kisi by wadah.setelan.alatKisi.collectAsState(true)
    val kelompok = listOf(
        Kelompok(R.string.alat_buat, 2, listOf(AlatPdf(Ikon.pindai, R.string.alat_pindai, onPindai), AlatPdf(Ikon.gambar, R.string.alat_gambar, onGambar))),
        Kelompok(
            R.string.alat_atur, 4,
            listOf(
                AlatPdf(Ikon.gabung, R.string.alat_gabung, onGabung),
                AlatPdf(Ikon.pisah, R.string.alat_pisah, onPisah),
                AlatPdf(Ikon.aturHalaman, R.string.alat_atur_halaman, onAturHalaman),
                AlatPdf(Ikon.kompres, R.string.alat_kompres, onKompres),
            ),
        ),
        Kelompok(
            R.string.alat_lindungi, 4,
            listOf(
                AlatPdf(Ikon.gembok, R.string.alat_kunci, onKunci),
                AlatPdf(Ikon.gembokBuka, R.string.alat_hapus_sandi, onHapusSandi),
                AlatPdf(Ikon.redaksi, R.string.alat_redaksi, onRedaksi),
                AlatPdf(Ikon.perisai, R.string.alat_ttd_digital, onTtdDigital),
            ),
        ),
        Kelompok(
            R.string.alat_ubah, 4,
            listOf(
                AlatPdf(Ikon.editTeks, R.string.alat_edit_teks, onSuntingTeks),
                AlatPdf(Ikon.editGambar, R.string.alat_edit_gambar, onSuntingGambar),
                AlatPdf(Ikon.word, R.string.alat_word, onKeWord),
                AlatPdf(Ikon.ocr, R.string.alat_ocr, onKenaliTeks),
                AlatPdf(Ikon.bandingkan, R.string.alat_bandingkan, onBandingkan),
            ),
        ),
    )
    LazyColumn(Modifier.fillMaxSize(), contentPadding = ruangBawah) {
        item {
            Row(Modifier.statusBarsPadding().padding(start = 24.dp, end = 12.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.nav_alat), style = Huruf.judulLayar, color = w.teks, modifier = Modifier.weight(1f))
                IconButton(onClick = { lingkup.launch { wadah.setelan.aturAlatKisi(!kisi) } }) {
                    Icon(
                        if (kisi) Ikon.daftar else Ikon.kisi,
                        contentDescription = stringResource(if (kisi) R.string.tampilan_daftar else R.string.tampilan_kisi),
                        tint = w.teks2,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
        kelompok.forEach { k ->
            if (kisi) {
                item { Text(stringResource(k.judul), style = Huruf.judulLembar, color = w.teks, modifier = Modifier.padding(start = 24.dp, top = 22.dp, bottom = 12.dp)) }
                k.alat.chunked(k.kolom).forEach { baris ->
                    item {
                        Row(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 10.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            baris.forEach { a -> KotakAlat(a, besar = k.kolom <= 2, modifier = Modifier.weight(1f)) }
                            repeat(k.kolom - baris.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            } else {
                item { LabelBagian(stringResource(k.judul), Modifier.padding(start = 24.dp, top = 22.dp, bottom = 8.dp)) }
                item {
                    Column(Modifier.padding(horizontal = 16.dp).clip(RoundedCornerShape(18.dp)).background(w.permukaan)) {
                        k.alat.forEachIndexed { i, a ->
                            if (i > 0) Column(Modifier.padding(start = 56.dp)) { GarisTipis() }
                            BarisAlat(a)
                        }
                    }
                }
            }
        }
    }
}

/** Latar kotak alat: aksen tipis, sedikit lebih tebal di tema gelap supaya tetap tampak. */
@Composable
private fun latarKotak() = Lark.warna.let { it.aksen.copy(alpha = if (it.gelap) 0.13f else 0.07f) }

@Composable
private fun KotakAlat(a: AlatPdf, besar: Boolean, modifier: Modifier = Modifier) {
    val w = Lark.warna
    val aktif = a.aksi != null
    Column(
        modifier
            .heightIn(min = if (besar) 108.dp else 100.dp)
            .alpha(if (aktif) 1f else 0.38f)
            .clip(RoundedCornerShape(18.dp))
            .background(latarKotak())
            .clickable(enabled = aktif) { a.aksi?.invoke() }
            .padding(horizontal = 4.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
    ) {
        Icon(a.ikon, contentDescription = null, tint = w.aksenTeks, modifier = Modifier.size(if (besar) 32.dp else 28.dp))
        // Nama alat panjang di beberapa bahasa: dikecilkan dulu sebelum dipotong.
        BasicText(
            stringResource(a.judul),
            style = Huruf.kecil.copy(
                color = w.teks,
                fontWeight = FontWeight.Medium,
                fontSize = if (besar) 14.sp else 12.sp,
                lineHeight = if (besar) 18.sp else 15.sp,
                textAlign = TextAlign.Center,
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = if (besar) 14.sp else 12.sp),
        )
    }
}

@Composable
private fun BarisAlat(a: AlatPdf) {
    val w = Lark.warna
    val aktif = a.aksi != null
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .alpha(if (aktif) 1f else 0.38f)
            .clickable(enabled = aktif) { a.aksi?.invoke() }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(a.ikon, contentDescription = null, tint = w.aksenTeks, modifier = Modifier.size(22.dp))
        Text(stringResource(a.judul), style = Huruf.baris, color = w.teks, modifier = Modifier.weight(1f))
        Icon(Ikon.lanjut, contentDescription = null, tint = w.teks3, modifier = Modifier.size(16.dp))
    }
}
