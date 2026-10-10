package com.larkpdf.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.larkpdf.app.R
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark

enum class Tab(val ikon: ImageVector, val judul: Int) {
    BERANDA(Ikon.beranda, R.string.nav_beranda),
    ALAT(Ikon.alat, R.string.nav_alat),
    CARI(Ikon.cari, R.string.nav_cari),
    SETELAN(Ikon.setelan, R.string.nav_setelan),
}

/**
 * Satu kapsul berisi empat tab; hanya tab aktif yang menampilkan namanya. [kecil] (daftar
 * sedang digulir ke bawah): kapsul menyusut ke tengah jadi deretan ikon, memberi ruang baca.
 * Lebar, tinggi, dan jarak dianimasikan sendiri dari tengah (bukan animateContentSize, yang
 * menaruh isi di tepi kiri selama beranimasi sehingga kapsul tampak melompat).
 */
@Composable
fun BilahNavigasi(aktif: Tab, onPilih: (Tab) -> Unit, modifier: Modifier = Modifier, kecil: Boolean = false) {
    val w = Lark.warna
    val bentuk = RoundedCornerShape(50)
    val gerak = spring<Dp>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val lebarKecil = (LEBAR_TAB_KECIL * Tab.entries.size + 24.dp).coerceAtMost(maxWidth)
        val lebar by animateDpAsState(if (kecil) lebarKecil else maxWidth, gerak, label = "lebar-bilah")
        val tinggi by animateDpAsState(if (kecil) 52.dp else 64.dp, gerak, label = "tinggi-bilah")
        val tepi by animateDpAsState(if (kecil) 6.dp else 9.dp, gerak, label = "tepi-bilah")
        val tinggiTab by animateDpAsState(if (kecil) 40.dp else 46.dp, gerak, label = "tinggi-tab")
        val isiTab by animateDpAsState(if (kecil) 12.dp else 16.dp, gerak, label = "isi-tab")
        val ikon by animateDpAsState(if (kecil) 20.dp else 22.dp, gerak, label = "ikon-tab")
        Row(
            Modifier
                .width(lebar)
                .height(tinggi)
                .shadow(if (kecil) 10.dp else 16.dp, bentuk, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(bentuk)
                .background(w.kapsul)
                .padding(horizontal = tepi)
                .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Tab.entries.forEach { tab ->
                val dipilih = tab == aktif
                val latar by animateColorAsState(if (dipilih) w.pilAktif else Color.Transparent, label = "latar-tab")
                val warna by animateColorAsState(if (dipilih) w.aksenTeks else w.teks2, label = "warna-tab")
                val judul = stringResource(tab.judul)
                Row(
                    Modifier
                        .height(tinggiTab)
                        .widthIn(min = LEBAR_TAB_KECIL)
                        .clip(RoundedCornerShape(50))
                        .background(latar)
                        .selectable(selected = dipilih, role = Role.Tab, onClick = { onPilih(tab) })
                        .padding(horizontal = isiTab),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    // Tab aktif sudah bernama lewat teksnya; jangan dibacakan dua kali.
                    val berlabel = dipilih && !kecil
                    Icon(tab.ikon, contentDescription = if (berlabel) null else judul, tint = warna, modifier = Modifier.size(ikon))
                    // Label muncul sedikit belakangan saat melebar, supaya tak berdesakan dengan kapsul yang masih tumbuh.
                    AnimatedVisibility(
                        berlabel,
                        enter = fadeIn(tween(200, delayMillis = 120)) + expandHorizontally(tween(240, delayMillis = 60)),
                        exit = fadeOut(tween(120)) + shrinkHorizontally(tween(180)),
                    ) {
                        Text(judul, style = Huruf.tombol, color = warna, maxLines = 1, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}

/** Lebar satu tab di bilah yang menyusut. */
private val LEBAR_TAB_KECIL = 48.dp
