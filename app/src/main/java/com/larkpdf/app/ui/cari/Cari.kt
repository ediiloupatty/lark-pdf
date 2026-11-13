package com.larkpdf.app.ui.cari

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.larkpdf.app.R
import com.larkpdf.app.Wadah
import com.larkpdf.app.data.Entri
import com.larkpdf.app.data.HasilDokumen
import com.larkpdf.app.data.IndeksTeks
import com.larkpdf.app.data.Temuan
import com.larkpdf.app.ui.SampulHalaman
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import kotlinx.coroutines.delay

/** Cari nama dan ISI semua PDF (Terbaru + Semua PDF), dikelompokkan per dokumen dengan potongan teks + halaman. */
@Composable
fun Cari(
    wadah: Wadah,
    ruangBawah: PaddingValues,
    onBuka: (HasilDokumen, String, Int?) -> Unit,
    /** Dibuka dari widget atau pintasan: kolom cari langsung aktif dengan papan ketik terbuka. */
    fokusAwal: Boolean = false,
    onFokusDipakai: () -> Unit = {},
) {
    var kueri by rememberSaveable { mutableStateOf("") }
    val peminta = remember { FocusRequester() }
    val papanKetik = LocalSoftwareKeyboardController.current
    var hasil by remember { mutableStateOf<List<HasilDokumen>>(emptyList()) }
    val dibentang = remember { mutableStateListOf<String>() }
    val kemajuan by wadah.indeks.kemajuan.collectAsState()

    // Dicari ulang juga saat indeks bertambah, jadi hasil ikut lengkap selagi PDF dibaca.
    LaunchedEffect(kueri, kemajuan?.selesai) {
        if (kueri.isBlank()) {
            hasil = emptyList()
            return@LaunchedEffect
        }
        delay(220)
        hasil = wadah.indeks.cari(kueri)
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = ruangBawah) {
        item {
            Column(Modifier.statusBarsPadding().padding(start = 24.dp, end = 24.dp, top = 16.dp)) {
                Text(stringResource(R.string.nav_cari), style = Huruf.judulLayar, color = Lark.warna.teks)
                Row(Modifier.padding(top = 16.dp).fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Ikon.cari, contentDescription = null, tint = Lark.warna.teks2, modifier = Modifier.size(20.dp))
                    BasicTextField(
                        value = kueri,
                        onValueChange = {
                            kueri = it
                            dibentang.clear()
                        },
                        singleLine = true,
                        textStyle = Huruf.baris.copy(color = Lark.warna.teks),
                        cursorBrush = SolidColor(Lark.warna.aksen),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        modifier = Modifier.weight(1f).focusRequester(peminta),
                        decorationBox = { isi ->
                            if (kueri.isEmpty()) Text(stringResource(R.string.cari_petunjuk), style = Huruf.baris, color = Lark.warna.teks3)
                            isi()
                        },
                    )
                    // Di dalam item yang sama dengan kolomnya: peminta fokus sudah terpasang saat dipanggil.
                    LaunchedEffect(fokusAwal) {
                        if (!fokusAwal) return@LaunchedEffect
                        onFokusDipakai()
                        runCatching { peminta.requestFocus() }
                        papanKetik?.show()
                    }
                    if (kueri.isNotEmpty()) {
                        IconButton(onClick = { kueri = "" }, modifier = Modifier.size(32.dp)) {
                            Icon(Ikon.tutup, contentDescription = stringResource(R.string.hapus), tint = Lark.warna.teks2, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                HorizontalDivider(thickness = 1.5.dp, color = Lark.warna.aksen)
                val ringkas = buildList {
                    if (kueri.isNotBlank()) {
                        val jumlah = hasil.sumOf { maxOf(1, it.temuan.size) }
                        add(pluralStringResource(R.plurals.jumlah_hasil, jumlah, jumlah))
                        if (hasil.isNotEmpty()) add(pluralStringResource(R.plurals.jumlah_dokumen, hasil.size, hasil.size))
                    }
                    kemajuan?.let { add(stringResource(R.string.indeks_kemajuan, it.selesai, it.total)) }
                }
                if (ringkas.isNotEmpty()) {
                    Text(ringkas.joinToString(" · "), style = Huruf.kecil, color = Lark.warna.teks2, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                }
            }
        }
        itemsIndexed(hasil, key = { _, h -> h.uri }) { n, h ->
            Column(Modifier.padding(horizontal = 24.dp)) {
                if (n > 0) HorizontalDivider(thickness = 1.dp, color = Lark.warna.garis, modifier = Modifier.padding(vertical = 6.dp))
                HasilSatuDokumen(
                    wadah, h,
                    bentang = h.uri in dibentang,
                    onBentang = { dibentang += h.uri },
                    onBuka = { halaman -> onBuka(h, kueri.trim(), halaman) },
                )
            }
        }
    }
}

@Composable
private fun HasilSatuDokumen(wadah: Wadah, h: HasilDokumen, bentang: Boolean, onBentang: () -> Unit, onBuka: (Int?) -> Unit) {
    val entri = remember(h.uri, h.nama) { Entri(h.uri, h.nama, h.sumber.orEmpty(), 0L) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { onBuka(h.temuan.firstOrNull()?.halaman) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SampulHalaman(wadah, entri, 28.dp, 37.dp)
        Text(h.nama, style = Huruf.barisTebal, color = Lark.warna.teks, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (h.temuan.isNotEmpty()) Text(h.temuan.size.toString(), style = Huruf.kecil, color = Lark.warna.teks2)
    }
    val tampil = if (bentang) h.temuan else h.temuan.take(TEMUAN_AWAL)
    tampil.forEach { t -> BarisTemuan(t, onClick = { onBuka(t.halaman) }) }
    val sisa = h.temuan.size - tampil.size
    if (sisa > 0) {
        Text(
            pluralStringResource(R.plurals.temuan_lagi, sisa, sisa),
            style = Huruf.kecil.copy(fontWeight = FontWeight.SemiBold),
            color = Lark.warna.aksenTeks,
            modifier = Modifier.fillMaxWidth().clickable(onClick = onBentang).padding(start = 42.dp, top = 4.dp, bottom = 8.dp),
        )
    }
}

private val AMBER = Color(0xFFFFC44D)

@Composable
private fun BarisTemuan(t: Temuan, onClick: () -> Unit) {
    val w = Lark.warna
    // Sorotan amber seperti stabilo di situs; aksen biru dipakai untuk aksi.
    val sorot = SpanStyle(background = AMBER.copy(alpha = if (w.gelap) 0.24f else 0.55f), color = if (w.gelap) Color(0xFFFFE3A3) else w.teks)
    val teks = remember(t.potongan, sorot) { potongan(t.potongan, sorot) }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 42.dp, top = 6.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            stringResource(R.string.hlm_singkat, t.halaman + 1),
            style = Huruf.kecil.copy(fontSize = 12.sp),
            color = w.teks3,
            modifier = Modifier.widthIn(min = 46.dp).padding(top = 2.dp),
        )
        Text(
            teks,
            style = Huruf.nilai.copy(lineHeight = 20.sp),
            color = w.teks.copy(alpha = 0.8f),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Potongan dari indeks → teks dengan kecocokan disorot. */
private fun potongan(asli: String, sorot: SpanStyle): AnnotatedString = buildAnnotatedString {
    // Kata frasa yang berurutan disorot sebagai satu blok.
    val mentah = asli.replace("${IndeksTeks.TANDA_AKHIR} ${IndeksTeks.TANDA_AWAL}", " ")
    var i = 0
    while (i < mentah.length) {
        val awal = mentah.indexOf(IndeksTeks.TANDA_AWAL, i)
        if (awal < 0) {
            append(mentah.substring(i))
            break
        }
        append(mentah.substring(i, awal))
        val akhir = mentah.indexOf(IndeksTeks.TANDA_AKHIR, awal + 1).let { if (it < 0) mentah.length else it }
        withStyle(sorot) { append(mentah.substring(awal + 1, akhir)) }
        i = akhir + 1
    }
}

private const val TEMUAN_AWAL = 3
