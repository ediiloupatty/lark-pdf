package com.larkpdf.app.ui.alat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.larkpdf.app.R
import com.larkpdf.app.ui.BarisIkon
import com.larkpdf.app.ui.LabelBagian
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark

private class Kelompok(val judul: Int, val alat: List<AlatPdf>)
private class AlatPdf(val ikon: ImageVector, val judul: Int, val aksi: (() -> Unit)? = null)

/** Semua alat. Yang belum dibuat tampil redup (tahap 2–4), tanpa teks "segera". */
@Composable
fun Alat(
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
    val kelompok = listOf(
        Kelompok(R.string.alat_buat, listOf(AlatPdf(Ikon.pindai, R.string.alat_pindai, onPindai), AlatPdf(Ikon.gambar, R.string.alat_gambar, onGambar))),
        Kelompok(
            R.string.alat_atur,
            listOf(
                AlatPdf(Ikon.gabung, R.string.alat_gabung, onGabung),
                AlatPdf(Ikon.pisah, R.string.alat_pisah, onPisah),
                AlatPdf(Ikon.aturHalaman, R.string.alat_atur_halaman, onAturHalaman),
                AlatPdf(Ikon.kompres, R.string.alat_kompres, onKompres),
            ),
        ),
        Kelompok(
            R.string.alat_lindungi,
            listOf(
                AlatPdf(Ikon.gembok, R.string.alat_kunci, onKunci),
                AlatPdf(Ikon.gembokBuka, R.string.alat_hapus_sandi, onHapusSandi),
                AlatPdf(Ikon.redaksi, R.string.alat_redaksi, onRedaksi),
                AlatPdf(Ikon.perisai, R.string.alat_ttd_digital, onTtdDigital),
            ),
        ),
        Kelompok(
            R.string.alat_ubah,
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
            Text(stringResource(R.string.nav_alat), style = Huruf.judulLayar, color = Lark.warna.teks, modifier = Modifier.statusBarsPadding().padding(start = 24.dp, top = 16.dp))
        }
        kelompok.forEach { k ->
            item { LabelBagian(stringResource(k.judul), Modifier.padding(start = 24.dp, top = 26.dp, bottom = 2.dp)) }
            k.alat.forEach { a ->
                item {
                    Box(Modifier.padding(horizontal = 24.dp)) {
                        BarisIkon(
                            a.ikon,
                            stringResource(a.judul),
                            onClick = { a.aksi?.invoke() },
                            aktif = a.aksi != null,
                            warnaIkon = if (a.ikon == Ikon.pindai) Lark.warna.aksen else Lark.warna.teks2,
                            tinggi = 48.dp,
                        )
                    }
                }
            }
        }
    }
}
