package com.larkpdf.app.ui.pembaca

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.larkpdf.app.R
import com.larkpdf.app.data.Alir
import com.larkpdf.app.data.Penerjemah
import com.larkpdf.app.data.namaBahasa
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark
import kotlinx.coroutines.CancellationException
import java.text.Collator

/** Bahasa tujuan bawaan: bahasa app bila bisa diterjemahkan, selain itu Inggris. */
fun tujuanBawaan(penerjemah: Penerjemah, context: Context): String =
    penerjemah.kode(context.resources.configuration.locales[0].toLanguageTag()) ?: "en"

private enum class TahapTerjemah { KENALI, UNDUH, TERJEMAH, SELESAI, TAK_DIKENALI, GAGAL }

/**
 * Terjemahan teks pilihan. Bahasa asal dikenali sendiri; bahasa tujuan bisa diganti.
 * [bolehSalin] false (pembuat PDF melarang salin): hasilnya hanya dibaca.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LembarTerjemah(teks: String, penerjemah: Penerjemah, tujuan: String, bolehSalin: Boolean, onTujuan: (String) -> Unit, onTutup: () -> Unit) {
    val context = LocalContext.current
    var pilihBahasa by remember { mutableStateOf(false) }
    var asal by remember(teks) { mutableStateOf<String?>(null) }
    var hasil by remember(teks, tujuan) { mutableStateOf("") }
    var tahap by remember(teks, tujuan) { mutableStateOf(TahapTerjemah.KENALI) }

    LaunchedEffect(teks, tujuan) {
        val dari = asal ?: penerjemah.kenali(teks).also { asal = it }
        if (dari == null) {
            tahap = TahapTerjemah.TAK_DIKENALI
            return@LaunchedEffect
        }
        tahap = TahapTerjemah.TERJEMAH
        // Baris cetak disambung dulu: menerjemahkan per baris merusak kalimat.
        val paragraf = Alir.paragraf(teks).map { it.teks }.ifEmpty { listOf(teks.trim()) }
        tahap = try {
            hasil = penerjemah.terjemahkan(paragraf, dari, tujuan) { tahap = TahapTerjemah.UNDUH }.joinToString("\n\n")
            TahapTerjemah.SELESAI
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TahapTerjemah.GAGAL
        }
    }

    ModalBottomSheet(onDismissRequest = onTutup, containerColor = Lark.warna.permukaan, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
        if (pilihBahasa) {
            DaftarBahasa(penerjemah, tujuan, onPilih = {
                pilihBahasa = false
                onTujuan(it)
            })
            return@ModalBottomSheet
        }
        Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp).verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(asal?.let { namaBahasa(it) } ?: "…", style = Huruf.barisTebal, color = Lark.warna.teks2)
                Icon(Ikon.lanjut, contentDescription = null, tint = Lark.warna.teks3, modifier = Modifier.size(14.dp))
                Row(
                    Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClickLabel = stringResource(R.string.terjemahkan_ke)) { pilihBahasa = true }
                        .padding(horizontal = 6.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(namaBahasa(tujuan), style = Huruf.barisTebal, color = Lark.warna.aksenTeks)
                    Icon(Ikon.bawah, contentDescription = null, tint = Lark.warna.aksenTeks, modifier = Modifier.size(16.dp))
                }
            }
            when (tahap) {
                TahapTerjemah.KENALI, TahapTerjemah.TERJEMAH -> Status(stringResource(R.string.menerjemahkan), sibuk = true)
                TahapTerjemah.UNDUH -> Status(stringResource(R.string.mengunduh_bahasa), sibuk = true)
                TahapTerjemah.TAK_DIKENALI -> Status(stringResource(R.string.bahasa_tak_dikenali), sibuk = false)
                TahapTerjemah.GAGAL -> Status(stringResource(R.string.gagal_terjemah), sibuk = false)
                TahapTerjemah.SELESAI -> {
                    val gaya = Huruf.baris.copy(lineHeight = Huruf.baris.fontSize * 1.5f)
                    if (bolehSalin) {
                        SelectionContainer {
                            Text(hasil, style = gaya, color = Lark.warna.teks, modifier = Modifier.padding(top = 10.dp))
                        }
                        TextButton(onClick = {
                            context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(null, hasil))
                            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) Toast.makeText(context, R.string.disalin, Toast.LENGTH_SHORT).show()
                        }, modifier = Modifier.align(Alignment.End).padding(top = 8.dp)) {
                            Text(stringResource(R.string.salin), style = Huruf.tombol, color = Lark.warna.aksenTeks)
                        }
                    } else {
                        Text(hasil, style = gaya, color = Lark.warna.teks, modifier = Modifier.padding(top = 10.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun Status(teks: String, sibuk: Boolean) {
    Column(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 8.dp)) {
        Text(teks, style = Huruf.kecil, color = Lark.warna.teks2)
        if (sibuk) LinearProgressIndicator(color = Lark.warna.aksen, trackColor = Lark.warna.garis, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
    }
}

/** Daftar bahasa terjemahan, urut nama. [atas] = baris tambahan di atas daftar (mis. "Asli"). */
@Composable
fun DaftarBahasa(penerjemah: Penerjemah, dipilih: String?, onPilih: (String) -> Unit, atas: (LazyListScope.() -> Unit)? = null) {
    val urut = remember {
        val susun = Collator.getInstance()
        penerjemah.semuaBahasa.map { it to namaBahasa(it) }.sortedWith(compareBy(susun) { it.second })
    }
    LazyColumn(Modifier.padding(horizontal = 24.dp)) {
        item { Text(stringResource(R.string.terjemahkan_ke), style = Huruf.judulLembar, color = Lark.warna.teks, modifier = Modifier.padding(bottom = 8.dp)) }
        atas?.invoke(this)
        items(urut, key = { it.first }) { (kode, nama) -> BarisPilih(nama, kode == dipilih) { onPilih(kode) } }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
fun BarisPilih(teks: String, dipilih: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Text(teks, style = Huruf.baris, color = Lark.warna.teks, modifier = Modifier.weight(1f))
        if (dipilih) Icon(Ikon.centang, contentDescription = null, tint = Lark.warna.aksenTeks, modifier = Modifier.size(20.dp))
    }
}
