package com.larkpdf.app.ui.pembaca

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.larkpdf.app.R
import com.larkpdf.app.Wadah
import com.larkpdf.app.data.Alir
import com.larkpdf.app.data.Paragraf
import com.larkpdf.app.data.Setelan
import com.larkpdf.app.data.WarnaHalaman
import com.larkpdf.app.ui.kapital
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Warna mode baca per pilihan Warna halaman. */
private class WarnaBaca(val latar: Color, val teks: Color, val redup: Color)

/**
 * Mode baca: teks halaman dialirkan ulang jadi paragraf selebar layar, dengan
 * ukuran huruf sendiri. Bisa diterjemahkan (di perangkat) dan dibacakan; kalimat
 * yang sedang dibaca disorot. [onTutup] menerima halaman yang sedang terlihat.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModeBaca(
    wadah: Wadah,
    st: PembacaState,
    jumlah: Int,
    halamanAwal: Int,
    warna: WarnaHalaman,
    bk: BacaKeras,
    onTutup: (Int) -> Unit,
) {
    val context = LocalContext.current
    val lingkup = rememberCoroutineScope()
    val penerjemah = wadah.penerjemah
    val ukuran by wadah.setelan.ukuranBaca.collectAsState(Setelan.UKURAN_BACA_BAWAAN)
    val tujuanTersimpan by wadah.setelan.bahasaTerjemah.collectAsState(null)
    val tujuanAwal = remember { tujuanBawaan(penerjemah, context) }
    val tujuan = tujuanTersimpan ?: tujuanAwal
    var terjemah by remember { mutableStateOf(false) }
    var asal by remember { mutableStateOf<String?>(null) }
    var mengunduh by remember { mutableStateOf(false) }
    var lembarBahasa by remember { mutableStateOf(false) }
    val daftar = rememberLazyListState(halamanAwal.coerceIn(0, maxOf(0, jumlah - 1)))

    val w = when (warna) {
        WarnaHalaman.ASLI -> WarnaBaca(Lark.warna.latar, Lark.warna.teks, Lark.warna.teks3)
        WarnaHalaman.MALAM -> WarnaBaca(Color(0xFF000000), Color(0xFFD9D4CE), Color(0xFF8E8780))
        WarnaHalaman.SEPIA -> WarnaBaca(Color(0xFFF4ECD8), Color(0xFF433422), Color(0xFF85705A))
    }
    val gaya = Huruf.baris.copy(fontWeight = FontWeight.Normal, fontSize = ukuran.sp, lineHeight = (ukuran * 1.6f).sp)
    val sorot = Lark.warna.aksen.copy(alpha = 0.34f)

    fun tutup() = onTutup(daftar.firstVisibleItemIndex)
    BackHandler(onBack = ::tutup)

    // Menggulir sendiri = berhenti mengikuti kalimat yang dibaca.
    val diseret by daftar.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(diseret) { if (diseret) bk.ikut = false }
    val halamanBaca = bk.kini?.halaman
    LaunchedEffect(halamanBaca) {
        if (halamanBaca != null && bk.ikut && daftar.layoutInfo.visibleItemsInfo.none { it.index == halamanBaca }) daftar.scrollToItem(halamanBaca)
    }

    // Terjemahan dinyalakan: kenali bahasa dokumen sekali dari halaman yang terlihat.
    LaunchedEffect(terjemah) {
        if (!terjemah || asal != null) return@LaunchedEffect
        val mulai = daftar.firstVisibleItemIndex
        val contoh = StringBuilder()
        var h = mulai
        while (contoh.length < 600 && h < minOf(jumlah, mulai + 5)) contoh.append(st.teksHalaman(h++)).append('\n')
        asal = penerjemah.kenali(contoh.toString())
        if (asal == null) {
            terjemah = false
            Toast.makeText(context, R.string.bahasa_tak_dikenali, Toast.LENGTH_SHORT).show()
        }
    }
    val terjemahDari = asal?.takeIf { terjemah && it != tujuan }

    Box(
        Modifier
            .fillMaxSize()
            .background(w.latar)
            // Ketukan tak tembus ke halaman PDF di bawahnya.
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        val atas = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 64.dp
        val bawah = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 112.dp
        LazyColumn(state = daftar, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = atas, bottom = bawah)) {
            items(jumlah, key = { it }) { h ->
                HalamanAlir(
                    st = st,
                    halaman = h,
                    gaya = gaya,
                    w = w,
                    warnaSorot = sorot,
                    bacaan = bk.kini?.takeIf { it.halaman == h },
                    ikut = bk.ikut,
                    terjemahan = { paragraf ->
                        val dari = terjemahDari ?: return@HalamanAlir null
                        try {
                            penerjemah.terjemahkan(paragraf.map { it.teks }, dari, tujuan) { mengunduh = true }.also { mengunduh = false }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            mengunduh = false
                            if (terjemah) Toast.makeText(context, R.string.gagal_terjemah, Toast.LENGTH_LONG).show()
                            terjemah = false
                            null
                        }
                    },
                    kunciTerjemahan = terjemahDari to tujuan,
                )
            }
        }

        Column(Modifier.fillMaxWidth().background(w.latar.copy(alpha = 0.95f)).statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = ::tutup) {
                    Icon(Ikon.kembali, contentDescription = stringResource(R.string.kembali), tint = w.teks, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.weight(1f))
                TombolHuruf(14, stringResource(R.string.perkecil_huruf), w.teks, aktif = ukuran > Setelan.UKURAN_BACA_MIN) {
                    lingkup.launch { wadah.setelan.aturUkuranBaca(ukuran - 2) }
                }
                TombolHuruf(21, stringResource(R.string.perbesar_huruf), w.teks, aktif = ukuran < Setelan.UKURAN_BACA_MAKS) {
                    lingkup.launch { wadah.setelan.aturUkuranBaca(ukuran + 2) }
                }
                IconButton(onClick = { lembarBahasa = true }) {
                    Icon(Ikon.terjemah, contentDescription = stringResource(R.string.terjemahkan), tint = if (terjemah) Lark.warna.aksen else w.teks, modifier = Modifier.size(22.dp))
                }
                IconButton(onClick = { if (bk.aktif) bk.tutup() else bk.mulai(daftar.firstVisibleItemIndex) }) {
                    Icon(Ikon.bacaKeras, contentDescription = stringResource(R.string.baca_keras), tint = if (bk.aktif) Lark.warna.aksen else w.teks, modifier = Modifier.size(22.dp))
                }
            }
            if (mengunduh && terjemah) {
                Row(Modifier.padding(start = 20.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(color = Lark.warna.aksen, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                    Text(stringResource(R.string.mengunduh_bahasa), style = Huruf.kecil, color = w.redup)
                }
            }
        }

        if (bk.aktif) {
            KapsulBacaKeras(bk, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 26.dp))
        }
    }

    if (lembarBahasa) {
        ModalBottomSheet(onDismissRequest = { lembarBahasa = false }, containerColor = Lark.warna.permukaan, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
            DaftarBahasa(
                penerjemah,
                dipilih = if (terjemah) tujuan else null,
                onPilih = { kode ->
                    lembarBahasa = false
                    terjemah = true
                    lingkup.launch { wadah.setelan.aturBahasaTerjemah(kode) }
                },
                atas = {
                    item {
                        BarisPilih(stringResource(R.string.teks_asli), !terjemah) {
                            lembarBahasa = false
                            terjemah = false
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun TombolHuruf(sp: Int, label: String, warna: Color, aktif: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = aktif, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text("A", style = Huruf.tombol.copy(fontSize = sp.sp), color = if (aktif) warna else warna.copy(alpha = 0.35f))
    }
}

/**
 * Satu halaman teralir. [terjemahan] dipanggil ulang bila [kunciTerjemahan] berubah;
 * null = tampilkan teks asli.
 */
@Composable
private fun HalamanAlir(
    st: PembacaState,
    halaman: Int,
    gaya: androidx.compose.ui.text.TextStyle,
    w: WarnaBaca,
    warnaSorot: Color,
    bacaan: Bacaan?,
    ikut: Boolean,
    terjemahan: suspend (List<Paragraf>) -> List<String>?,
    kunciTerjemahan: Any,
) {
    val paragraf by produceState<List<Paragraf>?>(null, halaman) {
        val mentah = st.teksHalaman(halaman)
        value = withContext(Dispatchers.Default) { Alir.paragraf(mentah) }
    }
    val hasil by produceState<List<String>?>(null, paragraf, kunciTerjemahan) {
        value = null
        val p = paragraf
        if (!p.isNullOrEmpty()) value = terjemahan(p)
    }
    val kepadatan = LocalDensity.current
    val tepiAtas = with(kepadatan) { 140.dp.toPx() }
    val tepiBawah = with(kepadatan) { 200.dp.toPx() }

    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
        Text(
            stringResource(R.string.halaman_n, halaman + 1).kapital(),
            style = Huruf.label,
            color = w.redup,
            modifier = Modifier.padding(top = 28.dp, bottom = 14.dp),
        )
        val p = paragraf
        when {
            p == null -> Spacer(Modifier.height(240.dp))
            p.isEmpty() -> Text(stringResource(R.string.halaman_tanpa_teks), style = Huruf.kecil, color = w.redup)
            else -> p.forEachIndexed { i, par ->
                val tampil = hasil?.getOrNull(i)
                val kalimat = bacaan?.takeIf { it.paragraf == i && tampil == null }?.kalimat?.takeIf { it.akhir <= par.teks.length }
                val isi = when {
                    tampil != null -> AnnotatedString(tampil)
                    kalimat != null -> buildAnnotatedString {
                        append(par.teks)
                        addStyle(SpanStyle(background = warnaSorot), kalimat.awal, kalimat.akhir)
                    }
                    else -> AnnotatedString(par.teks)
                }
                val bawa = remember { BringIntoViewRequester() }
                var tata by remember { mutableStateOf<TextLayoutResult?>(null) }
                if (kalimat != null && ikut) {
                    LaunchedEffect(kalimat, tata) {
                        val t = tata ?: return@LaunchedEffect
                        val r = t.getPathForRange(kalimat.awal, kalimat.akhir).getBounds()
                        // Beri ruang untuk kepala dan kapsul yang menutupi tepi layar.
                        bawa.bringIntoView(Rect(r.left, r.top - tepiAtas, r.right, r.bottom + tepiBawah))
                    }
                }
                Text(
                    isi,
                    style = gaya,
                    color = w.teks,
                    onTextLayout = { tata = it },
                    modifier = Modifier.padding(bottom = (gaya.fontSize.value * 0.9f).dp).bringIntoViewRequester(bawa),
                )
            }
        }
    }
}
