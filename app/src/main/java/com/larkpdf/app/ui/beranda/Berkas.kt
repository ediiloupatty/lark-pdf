package com.larkpdf.app.ui.beranda

import android.content.Context
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.larkpdf.app.R
import com.larkpdf.app.Wadah
import com.larkpdf.app.data.BerkasPdf
import com.larkpdf.app.data.Entri
import com.larkpdf.app.ui.SampulHalaman
import com.larkpdf.app.ui.pembaca.AksiDokumen
import com.larkpdf.app.ui.pembaca.klikKanan
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import com.larkpdf.app.ui.waktuSingkat
import kotlinx.coroutines.launch
import java.text.Collator

/** Pilihan di atas daftar File. Terbaru & Favorit dari riwayat buka; Semua & Dipindai dari seluruh HP. */
enum class Segmen(val judul: Int) {
    SEMUA(R.string.banding_semua),
    TERBARU(R.string.terbaru),
    DIPINDAI(R.string.dipindai),
    FAVORIT(R.string.favorit),
}

private enum class Urutan(val judul: Int) {
    TANGGAL(R.string.urut_tanggal),
    NAMA(R.string.urut_nama),
    UKURAN(R.string.urut_ukuran),
}

/** Lencana jenis berkas di pojok sampul. App ini membaca PDF, jadi baru PDF yang muncul di daftar. */
private enum class JenisBerkas(val label: String, val warna: Color) {
    PDF("PDF", Color(0xFFE5484D)),
}

/** Satu baris daftar File. [jalurFolder] null = berkas di luar indeks HP (mis. lampiran yang disalin). [ukuran] −1 = tak diketahui. */
@Immutable
private data class ItemBerkas(
    val uri: String,
    val nama: String,
    val sumber: String,
    val jalurFolder: String?,
    val ukuran: Long,
    val waktu: Long,
    val favorit: Boolean,
    val bersandi: Boolean,
    val pindaian: Boolean,
    val jenis: JenisBerkas = JenisBerkas.PDF,
) {
    val entri: Entri get() = Entri(uri, nama, sumber, waktu, favorit = favorit, bersandi = bersandi)
}

/**
 * Tab File: semua dokumen dengan sampul besar dan lencana jenisnya, bisa diurutkan, disaring per folder,
 * dan dilihat sebagai daftar atau kisi. Tekan lama = mode pilih (bagikan, favorit, gabungkan, hapus).
 */
@Composable
fun Berkas(
    wadah: Wadah,
    ruangBawah: PaddingValues,
    segmen: Segmen,
    onSegmen: (Segmen) -> Unit,
    folder: String?,
    onFolder: (String?) -> Unit,
    onBuka: (uri: String, sumber: String?) -> Unit,
    onCari: () -> Unit,
    onGabung: (List<String>) -> Unit,
) {
    val context = LocalContext.current
    val lingkup = rememberCoroutineScope()
    val w = Lark.warna
    val semua by wadah.semuaPdf.daftar.collectAsState()
    val terbaru by wadah.terbaru.daftar.collectAsState()
    val kisi by wadah.setelan.berkasKisi.collectAsState(false)
    var urutan by rememberSaveable { mutableStateOf(Urutan.TANGGAL) }
    // Urutan memilih dipertahankan (LinkedHashSet): Gabungkan memakai urutan itu.
    var pilihan by remember { mutableStateOf<Set<String>>(emptySet()) }
    var tanyaHapus by remember { mutableStateOf<List<ItemBerkas>?>(null) }
    MuatUlangSaatKembali(wadah.semuaPdf)
    LaunchedEffect(segmen, folder) { pilihan = emptySet() }
    BackHandler(enabled = pilihan.isNotEmpty()) { pilihan = emptySet() }

    val labelPindaian = stringResource(R.string.sumber_pindaian)
    val polaPindaian = stringResource(R.string.nama_pindaian, "\u0000")
    val daftar = remember(semua, terbaru, segmen, folder, urutan, labelPindaian, polaPindaian) {
        susunDaftar(semua, terbaru, segmen, folder, urutan, labelPindaian, polaPindaian)
    }
    val daftarFolder = remember(semua) {
        semua?.groupBy { it.jalurFolder }
            ?.map { (jalur, isi) -> Triple(jalur, isi.first().namaFolder, isi.size) }
            ?.sortedWith(compareByDescending<Triple<String, String, Int>> { it.third }.thenBy { it.second.lowercase() })
    }
    val memilih = pilihan.isNotEmpty()
    val dipilih = remember(daftar, pilihan) { pilihan.mapNotNull { u -> daftar?.firstOrNull { it.uri == u } } }

    fun bagikan(isi: List<ItemBerkas>) {
        lingkup.launch { AksiDokumen.bagikanBanyak(context, isi.map { it.uri to it.nama }) }
    }
    fun aturFavorit(isi: List<ItemBerkas>) {
        val jadi = !isi.all { it.favorit }
        lingkup.launch { isi.forEach { wadah.terbaru.aturFavoritBerkas(it.entri, jadi) } }
    }
    fun ketuk(item: ItemBerkas) {
        if (memilih) {
            pilihan = if (item.uri in pilihan) pilihan - item.uri else pilihan + item.uri
        } else {
            onBuka(item.uri, item.sumber.takeIf { item.jalurFolder != null })
        }
    }
    fun tahan(item: ItemBerkas) {
        pilihan = if (item.uri in pilihan) pilihan - item.uri else pilihan + item.uri
    }

    Box(Modifier.fillMaxSize()) {
        val tepi = if (kisi) 18.dp else 0.dp
        LazyVerticalGrid(
            columns = if (kisi) GridCells.Adaptive(104.dp) else GridCells.Fixed(1),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = tepi, end = tepi, bottom = ruangBawah.calculateBottomPadding() + if (memilih) 76.dp else 0.dp),
            horizontalArrangement = Arrangement.spacedBy(if (kisi) 12.dp else 0.dp),
            verticalArrangement = Arrangement.spacedBy(if (kisi) 18.dp else 0.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, contentType = "kepala") {
                Column(Modifier.statusBarsPadding().padding(start = 24.dp - tepi, end = maxOf(0.dp, 24.dp - tepi), top = 12.dp, bottom = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.nav_berkas), style = Huruf.judulLayar, color = w.teks)
                            if (daftar != null) {
                                Text(pluralStringResource(R.plurals.jumlah_dokumen, daftar.size, daftar.size), style = Huruf.kecil, color = w.teks2)
                            }
                        }
                        IconButton(onClick = onCari) {
                            Icon(Ikon.cari, contentDescription = stringResource(R.string.nav_cari), tint = w.teks, modifier = Modifier.size(22.dp))
                        }
                    }
                    PilihanSegmen(segmen, onSegmen, Modifier.padding(top = 16.dp))
                    Row(Modifier.padding(top = 12.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box {
                                var menu by remember { mutableStateOf(false) }
                                Pil(Ikon.urutkan, stringResource(urutan.judul), aktif = false, onClick = { menu = true })
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    Urutan.entries.forEach { u ->
                                        DropdownMenuItem(
                                            text = { Text(stringResource(u.judul)) },
                                            trailingIcon = if (u == urutan) {
                                                { Icon(Ikon.centang, contentDescription = null, tint = w.aksenTeks, modifier = Modifier.size(18.dp)) }
                                            } else {
                                                null
                                            },
                                            onClick = {
                                                urutan = u
                                                menu = false
                                            },
                                        )
                                    }
                                }
                            }
                            if (daftarFolder != null && daftarFolder.size > 1) {
                                Box(Modifier.weight(1f, fill = false)) {
                                    var menu by remember { mutableStateOf(false) }
                                    val nama = folder?.let { j -> daftarFolder.firstOrNull { it.first == j }?.second }
                                    Pil(Ikon.folder, nama ?: stringResource(R.string.folder), aktif = folder != null, onClick = { menu = true })
                                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.semua_folder)) },
                                            onClick = {
                                                onFolder(null)
                                                menu = false
                                            },
                                        )
                                        daftarFolder.forEach { (jalur, namaFolder, jumlah) ->
                                            DropdownMenuItem(
                                                text = { Text(namaFolder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                                trailingIcon = { Text(jumlah.toString(), style = Huruf.kecil, color = w.teks2) },
                                                onClick = {
                                                    onFolder(jalur)
                                                    menu = false
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        IconButton(onClick = { lingkup.launch { wadah.setelan.aturBerkasKisi(!kisi) } }) {
                            Icon(
                                if (kisi) Ikon.daftar else Ikon.kisi,
                                contentDescription = stringResource(if (kisi) R.string.tampilan_daftar else R.string.tampilan_kisi),
                                tint = w.teks2,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }
            when {
                daftar == null -> item(span = { GridItemSpan(maxLineSpan) }, contentType = "izin") { IzinSemuaFile(wadah.semuaPdf) }
                daftar.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }, contentType = "kosong") {
                    Text(stringResource(R.string.belum_ada_pdf), style = Huruf.baris, color = w.teks2, modifier = Modifier.padding(start = 24.dp - tepi, top = 16.dp))
                }
                else -> items(daftar, key = { it.uri }, contentType = { if (kisi) "sel" else "baris" }) { item ->
                    val terpilih = item.uri in pilihan
                    if (kisi) {
                        SelKisi(wadah, item, memilih, terpilih, onKetuk = { ketuk(item) }, onTahan = { tahan(item) })
                    } else {
                        BarisBerkas(
                            wadah, item, memilih, terpilih,
                            onKetuk = { ketuk(item) },
                            onTahan = { tahan(item) },
                            onBagikan = { bagikan(listOf(item)) },
                            onFavorit = { aturFavorit(listOf(item)) },
                            onHapus = { tanyaHapus = listOf(item) },
                            onHapusTerbaru = if (segmen == Segmen.TERBARU) {
                                { lingkup.launch { wadah.hapusDariTerbaru(item.uri) } }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
        }

        // Jumlah terakhir tetap tampil selagi bilah memudar keluar.
        val jumlahTampil = remember { mutableIntStateOf(1) }
        if (dipilih.isNotEmpty()) jumlahTampil.intValue = dipilih.size
        AnimatedVisibility(
            memilih,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = ruangBawah.calculateBottomPadding() - 6.dp),
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
        ) {
            BilahPilihan(
                jumlah = jumlahTampil.intValue,
                semuaFavorit = dipilih.isNotEmpty() && dipilih.all { it.favorit },
                onBagikan = { bagikan(dipilih) },
                onFavorit = { aturFavorit(dipilih) },
                onGabung = {
                    onGabung(dipilih.map { it.uri })
                    pilihan = emptySet()
                },
                onHapus = { tanyaHapus = dipilih },
                onPilihSemua = { daftar?.let { d -> pilihan = pilihan + d.map { it.uri } } },
                onHapusTerbaru = if (segmen == Segmen.TERBARU) {
                    {
                        val isi = dipilih.map { it.uri }
                        pilihan = emptySet()
                        lingkup.launch { isi.forEach { wadah.hapusDariTerbaru(it) } }
                    }
                } else {
                    null
                },
                onBatal = { pilihan = emptySet() },
            )
        }
    }

    tanyaHapus?.let { hapus ->
        AlertDialog(
            onDismissRequest = { tanyaHapus = null },
            containerColor = w.permukaan,
            text = { Text(pluralStringResource(R.plurals.hapus_berkas_tanya, hapus.size, hapus.size), style = Huruf.baris, color = w.teks) },
            confirmButton = {
                TextButton(onClick = {
                    tanyaHapus = null
                    lingkup.launch {
                        val gagal = hapus.count { !wadah.hapusBerkas(it.uri) }
                        pilihan = pilihan - hapus.map { it.uri }.toSet()
                        wadah.semuaPdf.muat()
                        if (gagal > 0) Toast.makeText(context, R.string.hapus_berkas_gagal, Toast.LENGTH_LONG).show()
                    }
                }) { Text(stringResource(R.string.hapus_halaman), color = w.merah) }
            },
            dismissButton = { TextButton(onClick = { tanyaHapus = null }) { Text(stringResource(R.string.batal), color = w.teks2) } },
        )
    }
}

private fun susunDaftar(
    semua: List<BerkasPdf>?,
    terbaru: List<Entri>,
    segmen: Segmen,
    folder: String?,
    urutan: Urutan,
    labelPindaian: String,
    polaPindaian: String,
): List<ItemBerkas>? {
    // Nama pindaian = pola "Pindaian %s" dalam bahasa app saat memindai; sumbernya "Pindaian" bila pernah dibuka dari situ.
    val bagian = polaPindaian.split('\u0000')
    val awal = bagian.getOrElse(0) { "" }
    val akhir = bagian.getOrElse(1) { "" }
    fun pindaian(nama: String, sumber: String) = sumber == labelPindaian ||
        ((awal.isNotBlank() || akhir.isNotBlank()) && nama.length > awal.length + akhir.length && nama.startsWith(awal) && nama.endsWith(akhir))

    val petaTerbaru = terbaru.associateBy { it.uri }
    val dariHp = semua?.map { b ->
        val e = petaTerbaru[b.uri]
        ItemBerkas(b.uri, b.nama, b.namaFolder, b.jalurFolder, b.ukuran, b.diubah, e?.favorit == true, e?.bersandi == true, pindaian(b.nama, e?.sumber.orEmpty()))
    }
    val petaHp = dariHp?.associateBy { it.uri }.orEmpty()
    fun dariEntri(e: Entri): ItemBerkas {
        val waktu = if (e.dibuka > 0) e.dibuka else petaHp[e.uri]?.waktu ?: 0L
        return petaHp[e.uri]?.copy(waktu = waktu, favorit = e.favorit, bersandi = e.bersandi)
            ?: ItemBerkas(e.uri, e.nama, e.sumber, null, -1L, waktu, e.favorit, e.bersandi, pindaian(e.nama, e.sumber))
    }
    val dasar = when (segmen) {
        Segmen.SEMUA -> dariHp ?: return null
        Segmen.TERBARU -> terbaru.filter { it.dibuka > 0 }.map(::dariEntri)
        Segmen.DIPINDAI -> (dariHp ?: return null).filter { it.pindaian } +
            terbaru.filter { it.dibuka > 0 && it.uri !in petaHp }.map(::dariEntri).filter { it.pindaian }
        Segmen.FAVORIT -> terbaru.filter { it.favorit }.map(::dariEntri)
    }
    val tersaring = if (folder == null) dasar else dasar.filter { it.jalurFolder == folder }
    return when (urutan) {
        Urutan.TANGGAL -> tersaring.sortedByDescending { it.waktu }
        Urutan.NAMA -> Collator.getInstance().let { c -> tersaring.sortedWith { a, b -> c.compare(a.nama, b.nama) } }
        Urutan.UKURAN -> tersaring.sortedByDescending { it.ukuran }
    }
}

@Composable
private fun PilihanSegmen(aktif: Segmen, onPilih: (Segmen) -> Unit, modifier: Modifier = Modifier) {
    val w = Lark.warna
    Row(
        modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(50))
            .background(w.teks.copy(alpha = 0.06f))
            .padding(4.dp),
    ) {
        Segmen.entries.forEach { s ->
            val dipilih = s == aktif
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(if (dipilih) w.aksen else Color.Transparent)
                    .selectable(selected = dipilih, role = Role.Tab, onClick = { onPilih(s) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(s.judul),
                    style = Huruf.tombol.copy(fontSize = 13.sp),
                    color = if (dipilih) w.diatasAksen else w.teks2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun Pil(ikon: ImageVector, teks: String, aktif: Boolean, onClick: () -> Unit) {
    val w = Lark.warna
    val bentuk = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .heightIn(min = 40.dp)
            .clip(bentuk)
            .background(if (aktif) w.pilAktif else w.permukaan)
            .border(1.dp, if (aktif) Color.Transparent else w.garis, bentuk)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(ikon, contentDescription = null, tint = if (aktif) w.aksenTeks else w.teks2, modifier = Modifier.size(18.dp))
        Text(
            teks,
            style = Huruf.nilai.copy(fontWeight = FontWeight.Medium),
            color = if (aktif) w.aksenTeks else w.teks,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 150.dp),
        )
    }
}

/** "7 Des 2026 · 4,2 MB"; bagian yang tak diketahui dilewati. */
private fun keterangan(context: Context, item: ItemBerkas): String = listOfNotNull(
    item.waktu.takeIf { it > 0 }?.let { waktuSingkat(context, it) },
    item.ukuran.takeIf { it >= 0 }?.let { Formatter.formatShortFileSize(context, it) },
).joinToString(" · ")

@Composable
private fun SampulBerlencana(wadah: Wadah, item: ItemBerkas, lebar: Dp, tinggi: Dp, bayangan: Dp) {
    val besar = lebar > 80.dp
    Box {
        SampulHalaman(wadah, item.entri, lebar, tinggi, bayangan = bayangan)
        Text(
            item.jenis.label,
            style = TextStyle(fontFamily = Huruf.keluarga, fontWeight = FontWeight.ExtraBold, fontSize = if (besar) 10.sp else 8.sp, letterSpacing = 0.3.sp),
            color = Color.White,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 4.dp, bottom = 4.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(item.jenis.warna)
                .padding(horizontal = if (besar) 6.dp else 4.dp, vertical = if (besar) 2.dp else 1.dp),
        )
    }
}

@Composable
private fun TandaPilih(dipilih: Boolean, bulat: Boolean, modifier: Modifier = Modifier) {
    val w = Lark.warna
    val bentuk = if (bulat) CircleShape else RoundedCornerShape(6.dp)
    Box(
        modifier
            .size(22.dp)
            .clip(bentuk)
            .background(if (dipilih) w.aksen else if (bulat) w.permukaan.copy(alpha = 0.85f) else Color.Transparent)
            .border(2.dp, if (dipilih) w.aksen else w.teks3, bentuk),
        contentAlignment = Alignment.Center,
    ) {
        if (dipilih) Icon(Ikon.centang, contentDescription = null, tint = w.diatasAksen, modifier = Modifier.size(15.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BarisBerkas(
    wadah: Wadah,
    item: ItemBerkas,
    memilih: Boolean,
    dipilih: Boolean,
    onKetuk: () -> Unit,
    onTahan: () -> Unit,
    onBagikan: () -> Unit,
    onFavorit: () -> Unit,
    onHapus: () -> Unit,
    /** Hanya di segmen Terbaru: keluarkan dari riwayat, berkasnya tetap. */
    onHapusTerbaru: (() -> Unit)?,
) {
    val context = LocalContext.current
    val w = Lark.warna
    val haptik = LocalHapticFeedback.current
    Row(
        Modifier
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (dipilih) w.pilAktif else Color.Transparent)
            // Tetikus: klik kanan = sama dengan tekan lama.
            .klikKanan { onTahan() }
            .combinedClickable(
                onClick = onKetuk,
                onLongClick = {
                    haptik.performHapticFeedback(HapticFeedbackType.LongPress)
                    onTahan()
                },
            )
            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        AnimatedVisibility(memilih) { TandaPilih(dipilih, bulat = false) }
        SampulBerlencana(wadah, item, 54.dp, 72.dp, bayangan = 4.dp)
        Column(Modifier.weight(1f)) {
            Text(item.nama, style = Huruf.barisTebal, color = w.teks, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (item.favorit) Icon(Ikon.bintangIsi, contentDescription = stringResource(R.string.favorit), tint = w.kemajuan, modifier = Modifier.size(14.dp))
                if (item.bersandi) Icon(Ikon.gembok, contentDescription = stringResource(R.string.bersandi), tint = w.teks2, modifier = Modifier.size(13.dp))
                Text(keterangan(context, item), style = Huruf.kecil, color = w.teks2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (!memilih) {
            Box {
                var menu by remember { mutableStateOf(false) }
                IconButton(onClick = { menu = true }) {
                    Icon(Ikon.lainnya, contentDescription = stringResource(R.string.lainnya), tint = w.teks2, modifier = Modifier.size(20.dp))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.bagikan)) },
                        leadingIcon = { Icon(Ikon.bagikan, contentDescription = null, modifier = Modifier.size(20.dp)) },
                        onClick = {
                            menu = false
                            onBagikan()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(if (item.favorit) R.string.hapus_favorit else R.string.tambah_favorit)) },
                        leadingIcon = { Icon(if (item.favorit) Ikon.bintangIsi else Ikon.bintang, contentDescription = null, modifier = Modifier.size(20.dp)) },
                        onClick = {
                            menu = false
                            onFavorit()
                        },
                    )
                    if (onHapusTerbaru != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.hapus_dari_terbaru)) },
                            leadingIcon = { Icon(Ikon.jam, contentDescription = null, modifier = Modifier.size(20.dp)) },
                            onClick = {
                                menu = false
                                onHapusTerbaru()
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.hapus_halaman), color = w.merah) },
                        leadingIcon = { Icon(Ikon.hapus, contentDescription = null, tint = w.merah, modifier = Modifier.size(20.dp)) },
                        onClick = {
                            menu = false
                            onHapus()
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SelKisi(wadah: Wadah, item: ItemBerkas, memilih: Boolean, dipilih: Boolean, onKetuk: () -> Unit, onTahan: () -> Unit) {
    val context = LocalContext.current
    val w = Lark.warna
    val haptik = LocalHapticFeedback.current
    Column(
        Modifier
            .klikKanan { onTahan() }
            .combinedClickable(
                onClick = onKetuk,
                onLongClick = {
                    haptik.performHapticFeedback(HapticFeedbackType.LongPress)
                    onTahan()
                },
            ),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val lebar = maxWidth
            Box(
                if (dipilih) Modifier.border(2.5.dp, w.aksen, RoundedCornerShape(6.dp)).padding(3.dp) else Modifier,
            ) {
                SampulBerlencana(wadah, item, if (dipilih) lebar - 6.dp else lebar, (if (dipilih) lebar - 6.dp else lebar) * 1.3f, bayangan = 8.dp)
            }
            if (memilih) TandaPilih(dipilih, bulat = true, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp))
            if (item.favorit && !memilih) {
                Icon(Ikon.bintangIsi, contentDescription = stringResource(R.string.favorit), tint = w.kemajuan, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(16.dp))
            }
        }
        Text(
            item.nama,
            style = Huruf.kecil.copy(fontWeight = FontWeight.SemiBold),
            color = w.teks,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(keterangan(context, item), style = Huruf.kecil.copy(fontSize = 12.sp), color = w.teks3, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun BilahPilihan(
    jumlah: Int,
    semuaFavorit: Boolean,
    onBagikan: () -> Unit,
    onFavorit: () -> Unit,
    onGabung: () -> Unit,
    onHapus: () -> Unit,
    onPilihSemua: () -> Unit,
    onHapusTerbaru: (() -> Unit)?,
    onBatal: () -> Unit,
) {
    val w = Lark.warna
    val bentuk = RoundedCornerShape(30.dp)
    Row(
        Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .height(60.dp)
            .shadow(14.dp, bentuk, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(bentuk)
            .background(w.kapsul.copy(alpha = 1f))
            .padding(start = 22.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(pluralStringResource(R.plurals.n_dipilih, jumlah, jumlah), style = Huruf.barisTebal, color = w.teks, maxLines = 1, modifier = Modifier.weight(1f))
        IconButton(onClick = onBagikan) {
            Icon(Ikon.bagikan, contentDescription = stringResource(R.string.bagikan), tint = w.teks, modifier = Modifier.size(22.dp))
        }
        IconButton(onClick = onFavorit) {
            Icon(
                if (semuaFavorit) Ikon.bintangIsi else Ikon.bintang,
                contentDescription = stringResource(if (semuaFavorit) R.string.hapus_favorit else R.string.tambah_favorit),
                tint = if (semuaFavorit) w.kemajuan else w.teks,
                modifier = Modifier.size(22.dp),
            )
        }
        IconButton(onClick = onGabung, enabled = jumlah >= 2) {
            Icon(Ikon.gabung, contentDescription = stringResource(R.string.alat_gabung), tint = w.teks, modifier = Modifier.size(22.dp).alpha(if (jumlah >= 2) 1f else 0.35f))
        }
        IconButton(onClick = onHapus) {
            Icon(Ikon.hapus, contentDescription = stringResource(R.string.hapus_halaman), tint = w.merah, modifier = Modifier.size(22.dp))
        }
        Box {
            var menu by remember { mutableStateOf(false) }
            IconButton(onClick = { menu = true }) {
                Icon(Ikon.lainnya, contentDescription = stringResource(R.string.lainnya), tint = w.teks, modifier = Modifier.size(20.dp))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.pilih_semua)) },
                    onClick = {
                        menu = false
                        onPilihSemua()
                    },
                )
                if (onHapusTerbaru != null) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.hapus_dari_terbaru)) },
                        onClick = {
                            menu = false
                            onHapusTerbaru()
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.batal)) },
                    onClick = {
                        menu = false
                        onBatal()
                    },
                )
            }
        }
    }
}
