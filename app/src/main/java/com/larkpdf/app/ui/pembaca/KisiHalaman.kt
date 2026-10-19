package com.larkpdf.app.ui.pembaca

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.larkpdf.app.R
import com.larkpdf.app.data.WarnaHalaman
import com.larkpdf.app.ui.ArahHalaman
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark

/**
 * Semua halaman sekaligus sebagai gambar mini. Halaman yang sedang dibaca berbingkai aksen,
 * halaman bertanda berpita, dan selagi mencari tiap halaman menunjukkan jumlah temuannya.
 * Ketuk = buka halaman itu. Dibuka dari kepala pembaca atau dengan mencubit mengecil.
 */
@Composable
fun KisiHalaman(
    st: PembacaState,
    siap: Keadaan.Siap,
    halamanKini: Int,
    penanda: Set<Int>,
    temuan: Map<Int, Int>,
    warna: WarnaHalaman,
    /** PDF dibaca dari kanan ke kiri: halaman disusun mulai dari kanan, seperti bukunya. */
    kananKeKiri: Boolean,
    onPilih: (Int) -> Unit,
    onKeHalaman: () -> Unit,
    onTutup: () -> Unit,
) {
    BackHandler(onBack = onTutup)
    val grid = rememberLazyGridState(initialFirstVisibleItemIndex = halamanKini.coerceIn(0, maxOf(0, siap.jumlah - 1)))
    val kertas = warnaKertas(warna)
    val saring = remember(warna) { saringWarna(warna) }
    val bawah = with(LocalDensity.current) { WindowInsets.navigationBars.getBottom(this).toDp() } + 24.dp

    // Halaman yang sedang dibaca di tengah layar, bukan di tepi atas.
    LaunchedEffect(grid) {
        withFrameNanos { }
        val info = grid.layoutInfo
        val sel = info.visibleItemsInfo.firstOrNull { it.index == halamanKini } ?: return@LaunchedEffect
        val geser = info.viewportSize.height / 2f - (sel.offset.y + sel.size.height / 2f)
        if (geser > 0f) grid.scrollBy(-geser)
    }

    Column(Modifier.fillMaxSize().background(Lark.warna.latar)) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 56.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onTutup) {
                Icon(Ikon.kembali, contentDescription = stringResource(R.string.kembali), tint = Lark.warna.teks, modifier = Modifier.size(22.dp))
            }
            Text(
                pluralStringResource(R.plurals.jumlah_halaman, siap.jumlah, siap.jumlah),
                style = Huruf.barisTebal,
                color = Lark.warna.teks,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onKeHalaman) {
                Icon(Ikon.keHalaman, contentDescription = stringResource(R.string.ke_halaman), tint = Lark.warna.teks2, modifier = Modifier.size(20.dp))
            }
        }
        // Urutan halaman ikut arah baca PDF, bukan bahasa app (app berbahasa Arab tetap kiri-ke-kanan untuk PDF biasa).
        ArahHalaman(kananKeKiri) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(96.dp),
                state = grid,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bawah),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(siap.jumlah, key = { it }) { i ->
                    val (l, t) = siap.ukuran.getOrElse(i) { 612f to 792f }
                    SelKisi(
                        st = st,
                        i = i,
                        jumlah = siap.jumlah,
                        rasio = (l / t).coerceIn(0.2f, 5f),
                        kini = i == halamanKini,
                        bertanda = i in penanda,
                        temuan = temuan[i] ?: 0,
                        versi = st.versi[i] ?: 0,
                        kertas = kertas,
                        saring = saring,
                        onClick = { onPilih(i) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SelKisi(
    st: PembacaState,
    i: Int,
    jumlah: Int,
    rasio: Float,
    kini: Boolean,
    bertanda: Boolean,
    temuan: Int,
    versi: Int,
    kertas: Color,
    saring: ColorFilter?,
    onClick: () -> Unit,
) {
    // Versi naik saat anotasi halaman berubah: gambar mininya dirender ulang.
    val gambar by produceState<ImageBitmap?>(null, i, versi) { value = st.renderMini(i)?.asImageBitmap() }
    val label = listOfNotNull(
        stringResource(R.string.halaman_dari, i + 1, jumlah),
        if (bertanda) stringResource(R.string.penanda) else null,
        if (temuan > 0) pluralStringResource(R.plurals.jumlah_hasil, temuan, temuan) else null,
    ).joinToString(", ")
    Column(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                selected = kini
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.75f), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .aspectRatio(rasio, matchHeightConstraintsFirst = rasio < 0.75f)
                    .shadow(4.dp, RoundedCornerShape(2.dp))
                    .background(kertas)
                    .then(if (kini) Modifier.border(2.5.dp, Lark.warna.aksen, RoundedCornerShape(2.dp)) else Modifier),
            ) {
                gambar?.let { Image(it, contentDescription = null, contentScale = ContentScale.FillBounds, colorFilter = saring, modifier = Modifier.fillMaxSize()) }
                if (bertanda) {
                    Icon(Ikon.penandaIsi, contentDescription = null, tint = Lark.warna.aksen, modifier = Modifier.align(Alignment.TopEnd).padding(end = 6.dp).size(16.dp))
                }
                if (temuan > 0) {
                    Text(
                        "$temuan",
                        style = Huruf.kecil,
                        color = Lark.warna.diatasAksen,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 6.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Lark.warna.aksen)
                            .padding(horizontal = 7.dp, vertical = 1.dp),
                    )
                }
            }
        }
        Text("${i + 1}", style = Huruf.kecil, color = if (kini) Lark.warna.aksenTeks else Lark.warna.teks2, modifier = Modifier.padding(top = 6.dp))
    }
}
