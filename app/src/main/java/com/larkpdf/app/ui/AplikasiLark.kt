package com.larkpdf.app.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.larkpdf.app.R
import com.larkpdf.app.Wadah
import com.larkpdf.app.data.BerkasPdf
import com.larkpdf.app.data.Entri
import com.larkpdf.app.data.Pindaian
import com.larkpdf.app.ui.alat.Alat
import com.larkpdf.app.ui.beranda.Beranda
import com.larkpdf.app.ui.beranda.Favorit
import com.larkpdf.app.ui.beranda.FolderLayar
import com.larkpdf.app.ui.beranda.SemuaPdfLayar
import com.larkpdf.app.ui.cari.Cari
import com.larkpdf.app.ui.pembaca.Pembaca
import com.larkpdf.app.ui.setelan.Lisensi
import com.larkpdf.app.ui.setelan.Setelan
import com.larkpdf.app.ui.tema.Lark
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

private enum class Sub { FAVORIT, LISENSI, SEMUA, FOLDER, FOLDER_ISI }

/**
 * Akar app. Pembaca lahir dari sampul yang diketuk: sampul dan halaman berbagi
 * batas (shared bounds), jadi sampul tumbuh menjadi halaman dan pulang ke barisnya.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun AplikasiLark(wadah: Wadah, masuk: MutableStateFlow<Uri?>) {
    val context = LocalContext.current
    val lingkup = rememberCoroutineScope()
    var tab by rememberSaveable { mutableStateOf(Tab.BERANDA) }
    var sub by rememberSaveable { mutableStateOf<Sub?>(null) }
    var dibuka by rememberSaveable { mutableStateOf<String?>(null) }
    var sumberPaksa by rememberSaveable { mutableStateOf<String?>(null) }

    fun buka(uri: Uri, simpanIzin: Boolean, sumber: String? = null) {
        if (simpanIzin) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
        sumberPaksa = sumber
        dibuka = uri.toString()
    }

    LaunchedEffect(masuk) {
        masuk.filterNotNull().collect {
            masuk.value = null
            buka(it, simpanIzin = true)
        }
    }

    val pilihBerkas = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) buka(uri, simpanIzin = true)
    }
    val labelPindaian = stringResource(R.string.sumber_pindaian)
    val pindai = rememberPemindai { hasil ->
        lingkup.launch {
            val tersimpan = runCatching { Pindaian.simpan(context, hasil) }.getOrNull() ?: return@launch
            buka(tersimpan, simpanIzin = false, sumber = labelPindaian)
        }
    }
    val bukaEntri: (Entri) -> Unit = { buka(Uri.parse(it.uri), simpanIzin = false) }
    val bukaBerkasPdf: (BerkasPdf) -> Unit = { buka(Uri.parse(it.uri), simpanIzin = false, sumber = it.namaFolder) }
    LaunchedEffect(Unit) { wadah.semuaPdf.muat() }

    SharedTransitionLayout(Modifier.fillMaxSize().background(Lark.warna.latar)) {
        AnimatedContent(
            targetState = dibuka,
            transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(200)) },
            label = "layar",
        ) { uri ->
            CompositionLocalProvider(LocalLingkupBersama provides this@SharedTransitionLayout, LocalLingkupAnimasi provides this@AnimatedContent) {
                if (uri != null) {
                    Pembaca(wadah, uri, sumberPaksa, onTutup = { dibuka = null })
                } else {
                    LayarUtama(
                        wadah = wadah,
                        tab = tab,
                        sub = sub,
                        onTab = {
                            tab = it
                            sub = null
                        },
                        onSub = { sub = it },
                        onBuka = bukaEntri,
                        onBukaPdf = bukaBerkasPdf,
                        onBukaBerkas = { pilihBerkas.launch(arrayOf("application/pdf")) },
                        onPindai = pindai,
                    )
                }
            }
        }
    }
}

@Composable
private fun LayarUtama(
    wadah: Wadah,
    tab: Tab,
    sub: Sub?,
    onTab: (Tab) -> Unit,
    onSub: (Sub?) -> Unit,
    onBuka: (Entri) -> Unit,
    onBukaPdf: (BerkasPdf) -> Unit,
    onBukaBerkas: () -> Unit,
    onPindai: () -> Unit,
) {
    var folderJalur by rememberSaveable { mutableStateOf<String?>(null) }
    var folderNama by rememberSaveable { mutableStateOf("") }
    val navBawah = with(LocalDensity.current) { WindowInsets.navigationBars.getBottom(this).toDp() }
    val ruangBawah = PaddingValues(bottom = navBawah + 22.dp + 64.dp + 16.dp)
    Box(Modifier.fillMaxSize()) {
        Crossfade(targetState = sub to tab, animationSpec = tween(180), label = "tab") { (s, t) ->
            when (s) {
                Sub.FAVORIT -> Favorit(wadah, ruangBawah, onBuka, onKembali = { onSub(null) })
                Sub.LISENSI -> Lisensi(ruangBawah, onKembali = { onSub(null) })
                Sub.SEMUA -> SemuaPdfLayar(wadah, ruangBawah, stringResource(R.string.semua_pdf), null, onBukaPdf, onKembali = { onSub(null) })
                Sub.FOLDER -> FolderLayar(wadah, ruangBawah, onFolder = { jalur, nama ->
                    folderJalur = jalur
                    folderNama = nama
                    onSub(Sub.FOLDER_ISI)
                }, onKembali = { onSub(null) })
                Sub.FOLDER_ISI -> SemuaPdfLayar(wadah, ruangBawah, folderNama, folderJalur, onBukaPdf, onKembali = { onSub(Sub.FOLDER) })
                null -> when (t) {
                    Tab.BERANDA -> Beranda(
                        wadah, ruangBawah, onBuka, onBukaBerkas, onPindai,
                        onFavorit = { onSub(Sub.FAVORIT) },
                        onSemua = { onSub(Sub.SEMUA) },
                        onFolder = { onSub(Sub.FOLDER) },
                    )
                    Tab.ALAT -> Alat(ruangBawah, onPindai)
                    Tab.CARI -> Cari(wadah, ruangBawah, onBuka)
                    Tab.SETELAN -> Setelan(wadah, ruangBawah, onLisensi = { onSub(Sub.LISENSI) })
                }
            }
        }
        BilahNavigasi(
            aktif = tab,
            onPilih = onTab,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 22.dp),
        )
    }
}
