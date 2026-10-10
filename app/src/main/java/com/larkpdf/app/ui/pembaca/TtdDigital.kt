package com.larkpdf.app.ui.pembaca

import android.content.ActivityNotFoundException
import android.security.KeyChain
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.larkpdf.app.R
import com.larkpdf.app.Wadah
import com.larkpdf.app.data.ttd.HasilTtd
import com.larkpdf.app.data.ttd.Identitas
import com.larkpdf.app.data.ttd.InfoIdentitas
import com.larkpdf.app.data.ttd.StatusTtd
import com.larkpdf.app.ui.BarisIkon
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat

/** Pilih identitas penanda tangan: sertifikat Lark, sertifikat di HP, pasang .p12, atau buat sertifikat Lark. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LembarIdentitas(wadah: Wadah, onPilih: (InfoIdentitas) -> Unit, onTutup: () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val lingkup = rememberCoroutineScope()
    val kelola = wadah.ttdDigital.identitas
    var versi by remember { mutableIntStateOf(0) }
    val lark by produceState<List<InfoIdentitas>?>(null, versi) { value = runCatching { kelola.daftarLark() }.getOrDefault(emptyList()) }
    val terakhir by wadah.setelan.identitasTtd.collectAsState(null)
    val sistem by produceState<InfoIdentitas?>(null, terakhir) {
        value = (Identitas.urai(terakhir) as? Identitas.Sistem)?.let { kelola.info(it) }
    }
    var buatBaru by remember { mutableStateOf(false) }
    val tanggal = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }

    fun pilih(info: InfoIdentitas) {
        lingkup.launch { wadah.setelan.aturIdentitasTtd(info.identitas.kode) }
        onPilih(info)
    }

    val pasang = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        lingkup.launch {
            val isi = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull() }
            if (isi == null) return@launch
            // Pemasang sertifikat sistem menanyakan password .p12 dan nama; lalu pilih lewat "Sertifikat di HP".
            try {
                context.startActivity(KeyChain.createInstallIntent().putExtra(KeyChain.EXTRA_PKCS12, isi))
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(context, R.string.ttd_gagal, Toast.LENGTH_SHORT).show()
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onTutup, containerColor = Lark.warna.permukaan, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp).verticalScroll(rememberScrollState())) {
            Text(stringResource(R.string.alat_ttd_digital), style = Huruf.judulLembar, color = Lark.warna.teks, modifier = Modifier.padding(bottom = 8.dp))
            lark.orEmpty().forEach { i ->
                BarisIdentitas(i, stringResource(R.string.ttd_sertifikat_lark) + " · " + stringResource(R.string.ttd_berlaku_sampai, tanggal.format(i.berlakuSampai))) { pilih(i) }
            }
            sistem?.let { i -> BarisIdentitas(i, i.penerbit) { pilih(i) } }
            BarisIkon(Ikon.perisai, stringResource(R.string.ttd_sertifikat_hp), onClick = {
                val a = activity ?: return@BarisIkon
                KeyChain.choosePrivateKeyAlias(a, { alias ->
                    if (alias == null) return@choosePrivateKeyAlias
                    lingkup.launch {
                        val info = kelola.info(Identitas.Sistem(alias))
                        if (info != null) pilih(info) else Toast.makeText(context, R.string.ttd_kunci_ditolak, Toast.LENGTH_SHORT).show()
                    }
                }, arrayOf("RSA", "EC"), null, null, null)
            })
            BarisIkon(Ikon.bukaBerkas, stringResource(R.string.ttd_pasang_p12), onClick = {
                pasang.launch(arrayOf("application/x-pkcs12", "application/pkcs12", "application/octet-stream"))
            })
            BarisIkon(Ikon.tambah, stringResource(R.string.ttd_buat_lark), onClick = { buatBaru = true })
        }
    }
    if (buatBaru) {
        DialogNamaSertifikat(
            onBuat = { nama ->
                buatBaru = false
                lingkup.launch {
                    try {
                        val info = kelola.buatLark(nama)
                        versi++
                        pilih(info)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Toast.makeText(context, R.string.ttd_gagal, Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onBatal = { buatBaru = false },
        )
    }
}

@Composable
private fun BarisIdentitas(info: InfoIdentitas, keterangan: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(Ikon.tandaTangan, contentDescription = null, tint = Lark.warna.aksen, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f)) {
            Text(info.nama, style = Huruf.barisTebal, color = Lark.warna.teks, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(keterangan, style = Huruf.kecil, color = Lark.warna.teks2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun DialogNamaSertifikat(onBuat: (String) -> Unit, onBatal: () -> Unit) {
    var nama by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onBatal,
        containerColor = Lark.warna.permukaan,
        title = { Text(stringResource(R.string.ttd_buat_lark), style = Huruf.judulLembar, color = Lark.warna.teks) },
        text = {
            OutlinedTextField(
                value = nama,
                onValueChange = { nama = it.take(64) },
                label = { Text(stringResource(R.string.ttd_nama_label)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            )
        },
        confirmButton = {
            TextButton(onClick = { onBuat(nama.trim()) }, enabled = nama.isNotBlank()) { Text(stringResource(R.string.buat), color = Lark.warna.aksenTeks) }
        },
        dismissButton = { TextButton(onClick = onBatal) { Text(stringResource(R.string.batal), color = Lark.warna.teks2) } },
    )
}

/** Kepala selama menempatkan tanda tangan digital. */
@Composable
fun KepalaTtd(nama: String, onTutup: () -> Unit) {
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
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.alat_ttd_digital), style = Huruf.barisTebal, color = Lark.warna.teks)
            Text(nama, style = Huruf.kecil, color = Lark.warna.teks2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun DialogTandatangani(nama: String, adaCoretan: Boolean, onTandatangani: (Boolean) -> Unit, onBatal: () -> Unit) {
    var coretan by remember { mutableStateOf(adaCoretan) }
    AlertDialog(
        onDismissRequest = onBatal,
        containerColor = Lark.warna.permukaan,
        title = { Text(stringResource(R.string.ttd_tanya_judul, nama), style = Huruf.judulLembar, color = Lark.warna.teks) },
        text = {
            Column {
                Text(stringResource(R.string.ttd_tanya_isi), style = Huruf.baris, color = Lark.warna.teks2)
                if (adaCoretan) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .toggleable(value = coretan, role = Role.Checkbox, onValueChange = { coretan = it }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = coretan,
                            onCheckedChange = null,
                            colors = CheckboxDefaults.colors(checkedColor = Lark.warna.aksen, checkmarkColor = Lark.warna.diatasAksen, uncheckedColor = Lark.warna.teks2),
                            modifier = Modifier.padding(12.dp),
                        )
                        Text(stringResource(R.string.ttd_sertakan_coretan), style = Huruf.baris, color = Lark.warna.teks)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onTandatangani(coretan) }) { Text(stringResource(R.string.tandatangani), color = Lark.warna.aksenTeks) } },
        dismissButton = { TextButton(onClick = onBatal) { Text(stringResource(R.string.batal), color = Lark.warna.teks2) } },
    )
}

private val HIJAU_GELAP = Color(0xFF3FB950)
private val HIJAU_TERANG = Color(0xFF1A7F37)

/** Warna satu tanda tangan: hijau = utuh + penerbit tepercaya, amber = sah tapi perlu perhatian, merah = rusak. */
@Composable
fun warnaTtd(h: HasilTtd): Color = when (h.status) {
    StatusTtd.RUSAK -> Lark.warna.merah
    StatusTtd.TAK_DIDUKUNG -> Lark.warna.teks3
    StatusTtd.ADA_PERUBAHAN -> Lark.warna.kemajuan
    StatusTtd.UTUH -> if (h.dikenal && h.sertifikatBerlaku) (if (Lark.warna.gelap) HIJAU_GELAP else HIJAU_TERANG) else Lark.warna.kemajuan
}

/** Warna ikon di kepala: yang terburuk di antara semua tanda tangan. */
@Composable
fun warnaSemuaTtd(semua: List<HasilTtd>): Color {
    val urut = listOf(StatusTtd.RUSAK, StatusTtd.ADA_PERUBAHAN, StatusTtd.TAK_DIDUKUNG)
    val terburuk = semua.minByOrNull { h -> urut.indexOf(h.status).let { if (it < 0) urut.size + if (h.dikenal) 1 else 0 else it } }
    return terburuk?.let { warnaTtd(it) } ?: Lark.warna.teks2
}

/** Rincian tanda tangan di PDF yang sedang dibaca. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LembarPeriksaTtd(hasil: List<HasilTtd>, onTutup: () -> Unit) {
    val format = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    ModalBottomSheet(onDismissRequest = onTutup, containerColor = Lark.warna.permukaan, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp).verticalScroll(rememberScrollState())) {
            Text(stringResource(R.string.alat_ttd_digital), style = Huruf.judulLembar, color = Lark.warna.teks, modifier = Modifier.padding(bottom = 8.dp))
            hasil.forEach { h ->
                val warna = warnaTtd(h)
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Icon(Ikon.perisai, contentDescription = null, tint = warna, modifier = Modifier.padding(top = 2.dp).size(22.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(h.nama ?: stringResource(R.string.ttd_tanpa_nama), style = Huruf.barisTebal, color = Lark.warna.teks)
                        val status = when (h.status) {
                            StatusTtd.UTUH -> R.string.ttd_status_utuh
                            StatusTtd.ADA_PERUBAHAN -> R.string.ttd_status_ada_perubahan
                            StatusTtd.RUSAK -> R.string.ttd_status_rusak
                            StatusTtd.TAK_DIDUKUNG -> R.string.ttd_status_tak_didukung
                        }
                        Text(stringResource(status), style = Huruf.kecil, color = warna)
                        if (h.status == StatusTtd.UTUH || h.status == StatusTtd.ADA_PERUBAHAN) {
                            val penerbit = when {
                                h.buatanSendiri -> stringResource(R.string.ttd_buatan_sendiri)
                                h.dikenal -> stringResource(R.string.ttd_penerbit_dikenal, h.penerbit.orEmpty())
                                else -> stringResource(R.string.ttd_penerbit_tak_dikenal, h.penerbit.orEmpty())
                            }
                            Text(penerbit, style = Huruf.kecil, color = Lark.warna.teks2)
                            if (!h.sertifikatBerlaku) Text(stringResource(R.string.ttd_sertifikat_tak_berlaku), style = Huruf.kecil, color = Lark.warna.merah)
                        }
                        h.waktu?.let { Text(stringResource(R.string.ttd_ditandatangani_pada, format.format(it)), style = Huruf.kecil, color = Lark.warna.teks2) }
                        h.alasan?.let { Text(stringResource(R.string.ttd_alasan, it), style = Huruf.kecil, color = Lark.warna.teks2) }
                    }
                }
            }
        }
    }
}
