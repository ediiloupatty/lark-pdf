package com.larkpdf.app.ui.banding

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.larkpdf.app.R
import com.larkpdf.app.data.banding.HasilBanding
import com.larkpdf.app.data.banding.Jenis
import com.larkpdf.app.data.banding.SesiBanding
import com.larkpdf.app.data.banding.Tempat
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import com.larkpdf.engine.Kotak
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.max

/** Satu sorotan milik perubahan ke-[posisi] di daftar yang sedang ditinjau. */
private class SorotDaftar(val posisi: Int, val kotak: Kotak, val warna: Color, val bentuk: BentukSorot)

/**
 * Tinjau Bandingkan: lama di atas dan baru di bawah (berdampingan saat layar mendatar), sorotan
 * tiap perubahan, ‹ › untuk berpindah. Gulir bersama menjaga kedua panel di teks yang sama.
 * Tumpuk = kedua halaman ditumpuk: beda tata letak, gambar, dan hasil pindai ikut terlihat.
 */
@Composable
fun TinjauBanding(sesi: SesiBanding, daftar: List<Int>, awal: Int, tumpukAwal: Boolean, onKembali: (terakhir: Int?) -> Unit) {
    val r = LocalResources.current
    val h = sesi.hasil
    var ke by rememberSaveable { mutableIntStateOf(awal.coerceIn(0, max(0, daftar.lastIndex))) }
    var tumpuk by rememberSaveable { mutableStateOf(tumpukAwal) }
    var bersama by rememberSaveable { mutableStateOf(true) }
    val sumberA = remember(sesi) { SumberDokumen(sesi.dokLama, h.lama.ukuran) }
    val sumberB = remember(sesi) { SumberDokumen(sesi.dokBaru, h.baru.ukuran) }
    val sumberT = remember(sesi) { SumberTumpuk(sesi) }
    val kameraA = remember(sesi) { KameraPanel(sumberA) }
    val kameraB = remember(sesi) { KameraPanel(sumberB) }
    val kameraT = remember(sesi) { KameraPanel(sumberT) }
    val sorotA = remember(sesi, daftar) { kelompokSorot(h, daftar, lama = true) }
    val sorotB = remember(sesi, daftar) { kelompokSorot(h, daftar, lama = false) }
    val p = daftar.getOrNull(ke)?.let { h.perubahan[it] }
    val kembali = { onKembali(daftar.getOrNull(ke)) }
    BackHandler(onBack = kembali)

    LaunchedEffect(ke, tumpuk) {
        if (tumpuk || p == null) return@LaunchedEffect
        snapshotFlow { kameraA.siap && kameraB.siap }.first { it }
        coroutineScope {
            launch { fokusSisi(kameraA, p.lama, p.baru) { hal, fy -> h.peta.keLama(hal, fy) } }
            launch { fokusSisi(kameraB, p.baru, p.lama) { hal, fy -> h.peta.keBaru(hal, fy) } }
        }
    }
    // Masuk Tumpuk: langsung ke pasangan halaman perubahan yang sedang dilihat.
    LaunchedEffect(tumpuk) {
        if (!tumpuk) return@LaunchedEffect
        snapshotFlow { kameraT.siap }.first { it }
        val tujuan = p?.let { q ->
            h.pasanganHalaman.indexOfFirst { it.second != null && it.second == q.baru?.halaman }
                .takeIf { it >= 0 } ?: h.pasanganHalaman.indexOfFirst { it.first != null && it.first == q.lama?.halaman }
        } ?: -1
        if (tujuan >= 0) kameraT.lompat(tujuan)
    }

    fun ikutiDari(sini: KameraPanel, sana: KameraPanel, petakan: (Int, Float) -> Pair<Int, Float>) {
        if (!bersama) return
        val (hal, fy) = sini.tengah()
        val (hs, fs) = petakan(hal, fy)
        sana.aturTengah(hs, fs)
    }

    Column(Modifier.fillMaxSize().background(Lark.warna.latar)) {
        // Kepala
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(start = 8.dp, end = 8.dp, top = 4.dp).heightIn(min = 56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = kembali) {
                Icon(Ikon.kembali, contentDescription = stringResource(R.string.kembali), tint = Lark.warna.teks, modifier = Modifier.size(22.dp))
            }
            Column(Modifier.weight(1f)) {
                val judul = when {
                    tumpuk -> stringResource(R.string.banding_tumpuk)
                    p != null -> stringResource(R.string.banding_ke, ke + 1, daftar.size)
                    else -> stringResource(R.string.alat_bandingkan)
                }
                Text(judul, style = Huruf.judulLembar, color = Lark.warna.teks, maxLines = 1)
                if (!tumpuk && p != null) {
                    Text(
                        judulPerubahan(p, r) + " · " + halamanPerubahan(p, r),
                        style = Huruf.kecil,
                        color = WarnaBanding.titik(p.jenis, Lark.warna.gelap),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (!tumpuk) {
                IconButton(onClick = { bersama = !bersama }) {
                    Icon(
                        Ikon.tautan,
                        contentDescription = stringResource(R.string.banding_gulir_bersama),
                        tint = if (bersama) Lark.warna.aksenTeks else Lark.warna.teks3,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            IconButton(onClick = { tumpuk = !tumpuk }) {
                Icon(
                    if (tumpuk) Ikon.bandingkan else Ikon.tumpuk,
                    contentDescription = stringResource(if (tumpuk) R.string.banding_berdampingan else R.string.banding_tumpuk),
                    tint = Lark.warna.teks,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        // Panel
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val mendatar = maxWidth > maxHeight
            val lamaHal by remember(kameraA) { derivedStateOf { kameraA.tengah().first } }
            val baruHal by remember(kameraB) { derivedStateOf { kameraB.tengah().first } }
            val labelA = stringResource(R.string.banding_lama) + " · ${lamaHal + 1}/${sumberA.jumlah}"
            val labelB = stringResource(R.string.banding_baru) + " · ${baruHal + 1}/${sumberB.jumlah}"
            val panelA = @Composable { m: Modifier ->
                PanelHalaman(
                    sumberA, kameraA,
                    sorot = { hal -> sorotan(sorotA, hal, ke) },
                    modifier = m,
                    label = labelA,
                    onDigeser = { ikutiDari(kameraA, kameraB) { hal, fy -> h.peta.keBaru(hal, fy) } },
                )
            }
            val panelB = @Composable { m: Modifier ->
                PanelHalaman(
                    sumberB, kameraB,
                    sorot = { hal -> sorotan(sorotB, hal, ke) },
                    modifier = m,
                    label = labelB,
                    onDigeser = { ikutiDari(kameraB, kameraA) { hal, fy -> h.peta.keLama(hal, fy) } },
                )
            }
            when {
                tumpuk -> {
                    val tumpukHal by remember(kameraT) { derivedStateOf { kameraT.tengah().first } }
                    val (pa, pb) = if (sumberT.jumlah > 0) sumberT.pasangan(tumpukHal.coerceIn(0, sumberT.jumlah - 1)) else null to null
                    val label = listOfNotNull(
                        pa?.let { stringResource(R.string.banding_lama) + " ${it + 1}" },
                        pb?.let { stringResource(R.string.banding_baru) + " ${it + 1}" },
                    ).joinToString(" · ")
                    PanelHalaman(sumberT, kameraT, sorot = { emptyList() }, modifier = Modifier.fillMaxSize(), label = label)
                }
                mendatar -> Row(Modifier.fillMaxSize()) {
                    panelA(Modifier.weight(1f).fillMaxHeight())
                    Box(Modifier.width(1.dp).fillMaxHeight().background(Lark.warna.garis))
                    panelB(Modifier.weight(1f).fillMaxHeight())
                }
                else -> Column(Modifier.fillMaxSize()) {
                    panelA(Modifier.weight(1f).fillMaxWidth())
                    Box(Modifier.height(1.dp).fillMaxWidth().background(Lark.warna.garis))
                    panelB(Modifier.weight(1f).fillMaxWidth())
                }
            }
        }

        // Kaki: perubahan aktif + pindah, atau halaman tumpuk + keterangan warna.
        if (tumpuk) {
            val tumpukHal by remember(kameraT) { derivedStateOf { kameraT.tengah().first } }
            BilahPindah(
                sebelumnya = R.string.banding_halaman_sebelumnya,
                berikutnya = R.string.banding_halaman_berikutnya,
                bisaSebelumnya = tumpukHal > 0,
                bisaBerikutnya = tumpukHal < sumberT.jumlah - 1,
                onSebelumnya = { kameraT.lompat(tumpukHal - 1) },
                onBerikutnya = { kameraT.lompat(tumpukHal + 1) },
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.halaman_dari, tumpukHal + 1, sumberT.jumlah), style = Huruf.barisTebal, color = Lark.warna.teks)
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                        Keterangan(WarnaBanding.LAMA_SAJA, stringResource(R.string.banding_lama))
                        Keterangan(WarnaBanding.BARU_SAJA, stringResource(R.string.banding_baru))
                    }
                }
            }
        } else if (p != null) {
            BilahPindah(
                sebelumnya = R.string.banding_sebelumnya,
                berikutnya = R.string.banding_berikutnya,
                bisaSebelumnya = ke > 0,
                bisaBerikutnya = ke < daftar.lastIndex,
                onSebelumnya = { ke-- },
                onBerikutnya = { ke++ },
            ) {
                Column(Modifier.fillMaxWidth()) {
                    when (p.jenis) {
                        Jenis.GAMBAR -> Text(judulPerubahan(p, r), style = Huruf.baris, color = Lark.warna.teks)
                        Jenis.FORMAT -> {
                            Text(teksPerubahan(h, p, 160), style = Huruf.nilai, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(uraianFormat(p, r), style = Huruf.kecil, color = WarnaBanding.titik(Jenis.FORMAT, Lark.warna.gelap), maxLines = 1)
                        }
                        else -> Text(teksPerubahan(h, p, 160), style = Huruf.nilai, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        } else {
            Box(Modifier.navigationBarsPadding())
        }
    }
}

/** Bilah bawah ‹ isi ›; geser mendatar di isinya juga berpindah. */
@Composable
private fun BilahPindah(
    sebelumnya: Int,
    berikutnya: Int,
    bisaSebelumnya: Boolean,
    bisaBerikutnya: Boolean,
    onSebelumnya: () -> Unit,
    onBerikutnya: () -> Unit,
    isi: @Composable () -> Unit,
) {
    val ambang = with(LocalDensity.current) { 64.dp.toPx() }
    Row(
        Modifier
            .fillMaxWidth()
            .background(Lark.warna.permukaan)
            .navigationBarsPadding()
            .heightIn(min = 72.dp)
            .padding(horizontal = 4.dp, vertical = 6.dp)
            .pointerInput(bisaSebelumnya, bisaBerikutnya) {
                var jumlah = 0f
                detectHorizontalDragGestures(
                    onDragStart = { jumlah = 0f },
                    onDragEnd = {
                        if (jumlah < -ambang && bisaBerikutnya) onBerikutnya()
                        if (jumlah > ambang && bisaSebelumnya) onSebelumnya()
                    },
                ) { _, d -> jumlah += d }
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onSebelumnya, enabled = bisaSebelumnya, modifier = Modifier.alpha(if (bisaSebelumnya) 1f else 0.3f)) {
            Icon(Ikon.kembali, contentDescription = stringResource(sebelumnya), tint = Lark.warna.teks, modifier = Modifier.size(22.dp))
        }
        Box(Modifier.weight(1f).padding(horizontal = 4.dp)) { isi() }
        IconButton(onClick = onBerikutnya, enabled = bisaBerikutnya, modifier = Modifier.alpha(if (bisaBerikutnya) 1f else 0.3f)) {
            Icon(Ikon.lanjut, contentDescription = stringResource(berikutnya), tint = Lark.warna.teks, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun Keterangan(warna: Color, teks: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(10.dp).background(warna, CircleShape))
        Text(teks, style = Huruf.kecil, color = Lark.warna.teks2)
    }
}

/** Fokus satu panel ke tempatnya; tanpa tempat (halaman tak ada di dokumen ini) = posisi padanannya. */
private suspend fun fokusSisi(kamera: KameraPanel, sini: Tempat?, sana: Tempat?, petakan: (Int, Float) -> Pair<Int, Float>) {
    when {
        sini != null -> kamera.fokus(sini.halaman, sini.fokus)
        sana != null -> {
            val (hal, fy) = petakan(sana.halaman, (sana.fokus.y0 + sana.fokus.y1) / 2)
            kamera.fokus(hal, Kotak(0f, fy, 1f, fy))
        }
    }
}

/** Sorotan semua perubahan di daftar, per halaman satu sisi. */
private fun kelompokSorot(h: HasilBanding, daftar: List<Int>, lama: Boolean): Map<Int, List<SorotDaftar>> {
    val hasil = HashMap<Int, MutableList<SorotDaftar>>()
    for ((posisi, i) in daftar.withIndex()) {
        val p = h.perubahan[i]
        val t = (if (lama) p.lama else p.baru) ?: continue
        val warna = WarnaBanding.sorot(p.jenis)
        val bentuk = when {
            p.jenis == Jenis.GAMBAR -> if (t.sisip) BentukSorot.BINGKAI_PUTUS else BentukSorot.BINGKAI
            t.sisip -> BentukSorot.SISIP
            else -> BentukSorot.ISI
        }
        val sorot = if (t.sorot.isEmpty()) mapOf(t.halaman to listOf(t.fokus)) else t.sorot
        for ((hal, kotak) in sorot) {
            val daftarHal = hasil.getOrPut(hal) { ArrayList() }
            kotak.forEach { daftarHal += SorotDaftar(posisi, it, warna, bentuk) }
        }
    }
    return hasil
}

/** Sorotan halaman [hal]; yang aktif digambar terakhir supaya di atas. */
private fun sorotan(peta: Map<Int, List<SorotDaftar>>, hal: Int, aktif: Int): List<Sorotan> =
    peta[hal].orEmpty()
        .sortedBy { if (it.posisi == aktif) 1 else 0 }
        .map { Sorotan(it.kotak, it.warna, it.posisi == aktif, it.bentuk) }
