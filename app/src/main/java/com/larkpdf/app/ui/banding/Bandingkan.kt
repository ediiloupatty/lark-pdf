package com.larkpdf.app.ui.banding

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.larkpdf.app.R
import com.larkpdf.app.Wadah
import com.larkpdf.app.data.InfoBerkas
import com.larkpdf.app.data.Keluaran
import com.larkpdf.app.data.TahapOcr
import com.larkpdf.app.data.banding.HasilBanding
import com.larkpdf.app.data.banding.Jenis
import com.larkpdf.app.data.banding.Perubahan
import com.larkpdf.app.data.banding.SesiBanding
import com.larkpdf.app.data.banding.TahapBanding
import com.larkpdf.app.data.banding.Tempat
import com.larkpdf.app.data.banding.TeksBertanda
import com.larkpdf.app.ui.BarisIkon
import com.larkpdf.app.ui.LabelBagian
import com.larkpdf.app.ui.TombolAksen
import com.larkpdf.app.ui.alat.BarisBerkas
import com.larkpdf.app.ui.alat.BarisHasil
import com.larkpdf.app.ui.alat.KepalaAlat
import com.larkpdf.app.ui.alat.LapisanSibuk
import com.larkpdf.app.ui.alat.pesanGalat
import com.larkpdf.app.ui.alat.tanpaPdf
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import com.larkpdf.engine.Dokumen
import com.larkpdf.engine.GalatMesin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

/** Kemajuan di layar Bandingkan: membaca + mencocokkan, atau mengenali teks PDF hasil pindai. */
private sealed interface Kemajuan {
    class Banding(val t: TahapBanding) : Kemajuan
    class Ocr(val t: TahapOcr) : Kemajuan
}

/** PDF di satu slot: [jumlah] null selagi dibuka atau bila gagal ([galat]). */
private class InfoSlot(val nama: String, val jumlah: Int?, val galat: Int?)

/**
 * Bandingkan dua PDF: pilih lama + baru, lalu daftar perubahan (teks, format, gambar) yang bisa
 * disaring per jenis. Ketuk perubahan = tinjau berdampingan; Tumpuk = beda tampilan;
 * Simpan = salinan PDF baru bertanda perubahan.
 */
@Composable
fun Bandingkan(
    wadah: Wadah,
    ruangBawah: PaddingValues,
    gulir: LazyListState,
    /** Perubahan (indeks hasil) yang terakhir ditinjau: daftar digulir ke sana. */
    terakhir: Int?,
    onTerakhirDipakai: () -> Unit,
    onTinjau: (daftar: List<Int>, ke: Int, tumpuk: Boolean) -> Unit,
    onBuka: (Uri) -> Unit,
    onKembali: () -> Unit,
) {
    val context = LocalContext.current
    val r = LocalResources.current
    val lingkup = rememberCoroutineScope()
    val pb = wadah.pembanding
    val uriLama by pb.lama.collectAsState()
    val uriBaru by pb.baru.collectAsState()
    val sesi by pb.sesi.collectAsState()
    val infoLama by infoSlot(wadah, uriLama)
    val infoBaru by infoSlot(wadah, uriBaru)
    var kemajuan by remember { mutableStateOf<Kemajuan?>(null) }
    var kerja by remember { mutableStateOf<Job?>(null) }
    val saring by pb.saring.collectAsState()
    val tampilTepi by pb.tampilTepi.collectAsState()
    var menyimpan by remember { mutableStateOf(false) }
    var tersimpan by remember { mutableStateOf<Pair<Uri, String>?>(null) }
    var untukLama by remember { mutableStateOf(true) }
    val pilih = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (untukLama) pb.lama.value = uri.toString() else pb.baru.value = uri.toString()
    }
    BackHandler {
        kerja?.cancel()
        onKembali()
    }

    val aktif = sesi?.takeIf { it.lama.uri == uriLama && it.baru.uri == uriBaru }
    // Berkas diganti: hasil lama tak berlaku lagi, dokumennya dilepas.
    LaunchedEffect(sesi, uriLama, uriBaru) {
        val s = sesi
        if (s != null && (s.lama.uri != uriLama || s.baru.uri != uriBaru)) {
            pb.tutup(s)
            tersimpan = null
        }
    }

    fun jalankan() {
        val a = uriLama ?: return
        val b = uriBaru ?: return
        kerja = lingkup.launch {
            try {
                pb.bandingkan(a, b) { kemajuan = Kemajuan.Banding(it) }
                tersimpan = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, if (e is GalatMesin) pesanGalat(e) else R.string.banding_gagal, Toast.LENGTH_LONG).show()
            } finally {
                kemajuan = null
            }
        }
    }

    /** PDF hasil pindai: kenali teksnya dulu (PDF baru), pakai hasilnya, lalu bandingkan lagi. */
    fun kenali(lama: Boolean) {
        val uri = (if (lama) uriLama else uriBaru) ?: return
        val nama = (if (lama) infoLama else infoBaru)?.nama.orEmpty()
        kerja = lingkup.launch {
            var hasil: Uri? = null
            try {
                hasil = wadah.pengenal.kenali(uri, r.getString(R.string.nama_ocr, tanpaPdf(nama))) { kemajuan = Kemajuan.Ocr(it) }.uri
                wadah.semuaPdf.muat()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, if (e is GalatMesin) pesanGalat(e) else R.string.ocr_tak_tersedia, Toast.LENGTH_LONG).show()
            } finally {
                kemajuan = null
            }
            val baru = hasil ?: return@launch
            if (lama) pb.lama.value = baru.toString() else pb.baru.value = baru.toString()
            jalankan()
        }
    }

    fun simpan(s: SesiBanding) {
        lingkup.launch {
            menyimpan = true
            try {
                val nama = r.getString(R.string.nama_banding, tanpaPdf(s.baru.nama))
                val teks = TeksBertanda(
                    dihapus = { r.getString(R.string.banding_cat_dihapus, it) },
                    sebelumnya = { r.getString(R.string.banding_cat_sebelumnya, it) },
                    format = { r.getString(R.string.banding_cat_format, uraianFormat(it, r)) },
                    gambar = { r.getString(namaGambar(it)) },
                )
                val uri = pb.simpanBertanda(s, nama, teks)
                wadah.semuaPdf.muat()
                tersimpan = uri to Keluaran.bersihkan(nama) + ".pdf"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, pesanGalat(e), Toast.LENGTH_LONG).show()
            } finally {
                menyimpan = false
            }
        }
    }

    val h = aktif?.hasil
    val semua = h?.perubahan?.indices?.filter { tampilTepi || !h.perubahan[it].tepi }.orEmpty()
    val tampil = semua.filter { saring == null || h!!.perubahan[it].jenis == saring }
    val sibuk = kemajuan != null

    // Baris sebelum daftar perubahan: kepala, dua slot, [beda berkas], ringkasan, [hasil simpan], saringan.
    val bedaBerkas = uriLama != null && uriLama == uriBaru
    val barisSebelumDaftar = 4 + (if (bedaBerkas) 1 else 0) + (if (tersimpan != null) 1 else 0) + 1
    // Kembali dari Tinjau: perubahan terakhir yang dilihat ditunjukkan di daftar.
    LaunchedEffect(terakhir, aktif) {
        val i = terakhir ?: return@LaunchedEffect
        if (aktif == null || i !in tampil) return@LaunchedEffect
        val indeks = barisSebelumDaftar + tampil.indexOf(i)
        snapshotFlow { gulir.layoutInfo.totalItemsCount }.first { it > indeks }
        if (gulir.layoutInfo.visibleItemsInfo.none { it.key == i }) gulir.scrollToItem(indeks, -gulir.layoutInfo.viewportSize.height / 3)
        onTerakhirDipakai()
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = gulir, contentPadding = PaddingValues(bottom = ruangBawah.calculateBottomPadding() + 72.dp)) {
            item {
                KepalaAlat(
                    stringResource(R.string.alat_bandingkan),
                    onKembali = {
                        kerja?.cancel()
                        onKembali()
                    },
                ) {
                    if (aktif != null && !sibuk) {
                        IconButton(onClick = { onTinjau(tampil, 0, true) }) {
                            Icon(Ikon.tumpuk, contentDescription = stringResource(R.string.banding_tumpuk), tint = Lark.warna.teks, modifier = Modifier.size(22.dp))
                        }
                        if (h!!.perubahan.any { !it.tepi }) {
                            IconButton(onClick = { simpan(aktif) }) {
                                Icon(Ikon.unduh, contentDescription = stringResource(R.string.banding_simpan), tint = Lark.warna.teks, modifier = Modifier.size(22.dp))
                            }
                        }
                    }
                }
            }
            item {
                SlotBerkas(wadah, R.string.banding_lama, uriLama, infoLama, aktif = !sibuk, onPilih = {
                    untukLama = true
                    pilih.launch(arrayOf("application/pdf"))
                })
            }
            item {
                SlotBerkas(wadah, R.string.banding_baru, uriBaru, infoBaru, aktif = !sibuk, onPilih = {
                    untukLama = false
                    pilih.launch(arrayOf("application/pdf"))
                }) {
                    if (uriLama != null || uriBaru != null) {
                        IconButton(onClick = {
                            val a = pb.lama.value
                            pb.lama.value = pb.baru.value
                            pb.baru.value = a
                        }, enabled = !sibuk) {
                            Icon(Ikon.tukar, contentDescription = stringResource(R.string.banding_tukar), tint = Lark.warna.teks2, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
            if (bedaBerkas) {
                item {
                    Text(stringResource(R.string.banding_beda_berkas), style = Huruf.kecil, color = Lark.warna.merah, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
                }
            }
            val k = kemajuan
            when {
                k != null -> item { BarisKemajuan(k) }
                aktif != null && h != null -> {
                    item { Ringkasan(h, semua.size, onKenali = ::kenali, onTumpuk = { onTinjau(tampil, 0, true) }) }
                    tersimpan?.let { (uri, nama) -> item { BarisHasil(nama, onClick = { onBuka(uri) }) } }
                    if (!tanpaTeks(h) && semua.isNotEmpty()) {
                        item { SaringJenis(h, semua, saring, onPilih = { pb.saring.value = it }) }
                        itemsIndexed(tampil, key = { _, i -> i }) { posisi, i ->
                            BarisPerubahan(aktif, h.perubahan[i], onClick = { onTinjau(tampil, posisi, false) })
                        }
                    }
                    val tepi = h.perubahan.count { it.tepi }
                    if (!tanpaTeks(h) && tepi > 0) {
                        item {
                            Row(
                                Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(pluralStringResource(R.plurals.banding_tepi, tepi, tepi), style = Huruf.kecil, color = Lark.warna.teks2, modifier = Modifier.weight(1f))
                                TextButton(onClick = { pb.tampilTepi.value = !tampilTepi }) {
                                    Text(stringResource(if (tampilTepi) R.string.banding_sembunyikan else R.string.banding_tampilkan), color = Lark.warna.aksenTeks)
                                }
                            }
                        }
                    }
                }
            }
        }
        val siap = uriLama != null && uriBaru != null && uriLama != uriBaru && infoLama?.jumlah != null && infoBaru?.jumlah != null
        if (siap && !sibuk && aktif == null) {
            TombolAksen(
                stringResource(R.string.alat_bandingkan),
                ikon = Ikon.bandingkan,
                onClick = ::jalankan,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = ruangBawah.calculateBottomPadding() + 8.dp),
            )
        }
        if (menyimpan) LapisanSibuk()
    }
}

/** Salah satu dokumen tak berteks sama sekali (hasil pindai): daftar perubahan tak bermakna. */
private fun tanpaTeks(h: HasilBanding) =
    (h.lama.token.isEmpty() && h.lama.halamanTanpaTeks.isNotEmpty()) || (h.baru.token.isEmpty() && h.baru.halamanTanpaTeks.isNotEmpty())

@Composable
private fun infoSlot(wadah: Wadah, uri: String?): State<InfoSlot?> {
    val context = LocalContext.current
    return produceState<InfoSlot?>(null, uri) {
        if (uri == null) {
            value = null
            return@produceState
        }
        val nama = withContext(Dispatchers.IO) { runCatching { InfoBerkas.dari(context, Uri.parse(uri)).nama }.getOrDefault("") }
        value = InfoSlot(nama, null, null)
        value = try {
            val d = wadah.penyusun.buka(uri)
            val n = d.jumlahHalaman
            d.tutup()
            InfoSlot(nama, n, null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            InfoSlot(nama, null, pesanGalat(e))
        }
    }
}

@Composable
private fun SlotBerkas(
    wadah: Wadah,
    label: Int,
    uri: String?,
    info: InfoSlot?,
    aktif: Boolean,
    onPilih: () -> Unit,
    aksi: @Composable () -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 14.dp).heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LabelBagian(stringResource(label), Modifier.weight(1f))
        aksi()
    }
    if (uri == null) {
        Box(Modifier.padding(horizontal = 24.dp)) {
            BarisIkon(Ikon.tambah, stringResource(R.string.banding_pilih_pdf), onClick = onPilih, aktif = aktif, warnaIkon = Lark.warna.aksen)
        }
    } else {
        Box(Modifier.clickable(enabled = aktif, onClick = onPilih)) {
            val ket = info?.galat?.let { stringResource(it) } ?: info?.jumlah?.let { pluralStringResource(R.plurals.jumlah_halaman, it, it) }
            BarisBerkas(wadah, uri, info?.nama.orEmpty(), ket, galat = info?.galat != null)
        }
    }
}

@Composable
private fun BarisKemajuan(k: Kemajuan) {
    Column(Modifier.padding(horizontal = 24.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val (teks, nilai) = when (k) {
            is Kemajuan.Banding -> when (val t = k.t) {
                is TahapBanding.Baca -> stringResource(R.string.banding_membaca, t.ke, t.jumlah) to t.ke.toFloat() / t.jumlah.coerceAtLeast(1)
                TahapBanding.Cocokkan -> stringResource(R.string.banding_mencocokkan) to null
            }
            is Kemajuan.Ocr -> when (val t = k.t) {
                TahapOcr.Unduh -> stringResource(R.string.ocr_menyiapkan) to null
                is TahapOcr.Halaman -> stringResource(R.string.ocr_halaman, t.ke, t.jumlah) to (t.ke - 1f) / t.jumlah.coerceAtLeast(1)
            }
        }
        Text(teks, style = Huruf.baris, color = Lark.warna.teks2)
        if (nilai == null) {
            LinearProgressIndicator(color = Lark.warna.aksen, trackColor = Lark.warna.garis, modifier = Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(progress = { nilai }, color = Lark.warna.aksen, trackColor = Lark.warna.garis, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** Jumlah perubahan, catatan perubahan menyeluruh, dan halaman tanpa teks (dengan Kenali teks). */
@Composable
private fun Ringkasan(h: HasilBanding, jumlah: Int, onKenali: (lama: Boolean) -> Unit, onTumpuk: () -> Unit) {
    val r = LocalResources.current
    Column(Modifier.padding(start = 24.dp, end = 12.dp, top = 22.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val judul = when {
            tanpaTeks(h) -> null
            jumlah == 0 -> stringResource(R.string.banding_tak_ada)
            else -> pluralStringResource(R.plurals.banding_n_perubahan, jumlah, jumlah)
        }
        if (judul != null) Text(judul, style = Huruf.judulDokumen, color = Lark.warna.teks)
        if (h.seluruhDokumen.isNotEmpty()) {
            Text(
                stringResource(R.string.banding_seluruh, h.seluruhDokumen.sortedBy { it.ordinal }.joinToString(", ") { r.getString(namaAspek(it)) }),
                style = Huruf.kecil,
                color = Lark.warna.teks2,
            )
        }
        for (lama in listOf(true, false)) {
            val n = (if (lama) h.lama else h.baru).halamanTanpaTeks.size
            if (n == 0) continue
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    pluralStringResource(if (lama) R.plurals.banding_tanpa_teks_lama else R.plurals.banding_tanpa_teks_baru, n, n),
                    style = Huruf.kecil,
                    color = Lark.warna.teks2,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { onKenali(lama) }) { Text(stringResource(R.string.kenali_teks), color = Lark.warna.aksenTeks) }
            }
        }
        if (tanpaTeks(h)) {
            TextButton(onClick = onTumpuk, modifier = Modifier.padding(start = 0.dp)) {
                Text(stringResource(R.string.banding_tumpuk), color = Lark.warna.aksenTeks)
            }
        }
    }
}

/** Saring per jenis: Semua + jenis yang ada, masing-masing dengan jumlahnya. */
@Composable
private fun SaringJenis(h: HasilBanding, semua: List<Int>, saring: Jenis?, onPilih: (Jenis?) -> Unit) {
    val gelap = Lark.warna.gelap
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Pil(stringResource(R.string.banding_semua), semua.size, null, saring == null) { onPilih(null) }
        for (j in Jenis.entries) {
            val n = semua.count { h.perubahan[it].jenis == j }
            if (n > 0) Pil(stringResource(namaJenis(j)), n, WarnaBanding.titik(j, gelap), saring == j) { onPilih(j) }
        }
    }
}

@Composable
private fun Pil(teks: String, jumlah: Int, warna: Color?, dipilih: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (dipilih) Lark.warna.pilAktif else Color.Transparent)
            .selectable(selected = dipilih, role = Role.Tab, onClick = onClick)
            .heightIn(min = 40.dp)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        if (warna != null) Box(Modifier.size(8.dp).background(warna, CircleShape))
        Text(teks, style = Huruf.tombol, color = if (dipilih) Lark.warna.aksenTeks else Lark.warna.teks)
        Text("$jumlah", style = Huruf.nilai, color = Lark.warna.teks2)
    }
}

@Composable
private fun BarisPerubahan(s: SesiBanding, p: Perubahan, onClick: () -> Unit) {
    val r = LocalResources.current
    val h = s.hasil
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.padding(top = 7.dp).size(8.dp).background(WarnaBanding.titik(p.jenis, Lark.warna.gelap), CircleShape))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(judulPerubahan(p, r), style = Huruf.barisTebal, color = Lark.warna.teks, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(halamanPerubahan(p, r), style = Huruf.kecil, color = Lark.warna.teks3)
            }
            when (p.jenis) {
                Jenis.GAMBAR -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    p.lama?.takeIf { !it.sisip }?.let { Cuplikan(s.dokLama, h.lama.ukuran, it) }
                    if (p.lama?.sisip == false && p.baru?.sisip == false) {
                        Icon(Ikon.lanjut, contentDescription = null, tint = Lark.warna.teks3, modifier = Modifier.size(16.dp))
                    }
                    p.baru?.takeIf { !it.sisip }?.let { Cuplikan(s.dokBaru, h.baru.ukuran, it) }
                }
                Jenis.FORMAT -> {
                    Text(teksPerubahan(h, p), style = Huruf.nilai, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(uraianFormat(p, r), style = Huruf.kecil, color = WarnaBanding.titik(Jenis.FORMAT, Lark.warna.gelap))
                }
                else -> Text(teksPerubahan(h, p), style = Huruf.nilai, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Potongan halaman di sekitar gambar yang berubah. */
@Composable
private fun Cuplikan(dok: Dokumen, ukuran: List<Pair<Float, Float>>, t: Tempat) {
    val sisi = 64.dp
    val sasaranPx = with(LocalDensity.current) { sisi.roundToPx() } * 2
    val gambar by produceState<ImageBitmap?>(null, dok, t) {
        val (lebarPt, tinggiPt) = ukuran.getOrElse(t.halaman) { 612f to 792f }
        val k = t.fokus
        val skala = sasaranPx / max((k.x1 - k.x0) * lebarPt, (k.y1 - k.y0) * tinggiPt).coerceAtLeast(1f)
        val lh = (lebarPt * skala).roundToInt().coerceIn(1, 8000)
        val th = (tinggiPt * skala).roundToInt().coerceIn(1, 8000)
        val x = (k.x0 * lh).roundToInt().coerceIn(0, lh - 1)
        val y = (k.y0 * th).roundToInt().coerceIn(0, th - 1)
        val w = ((k.x1 - k.x0) * lh).roundToInt().coerceIn(1, lh - x)
        val tg = ((k.y1 - k.y0) * th).roundToInt().coerceIn(1, th - y)
        value = try {
            dok.renderUbin(t.halaman, lh, th, x, y, w, tg).asImageBitmap()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
    Box(Modifier.size(sisi).clip(RoundedCornerShape(4.dp)).background(Color.White)) {
        gambar?.let { Image(it, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
    }
}
