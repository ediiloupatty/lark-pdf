package com.larkpdf.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.larkpdf.app.R
import com.larkpdf.app.ui.tema.Huruf
import com.larkpdf.app.ui.tema.Ikon
import com.larkpdf.app.ui.tema.Lark

enum class Tab(val ikon: ImageVector, val judul: Int) {
    BERANDA(Ikon.beranda, R.string.nav_beranda),
    BERKAS(Ikon.berkas, R.string.nav_berkas),
    ALAT(Ikon.alat, R.string.nav_alat),
    CARI(Ikon.cari, R.string.nav_cari),
    SETELAN(Ikon.setelan, R.string.nav_setelan),
}

/**
 * Satu kapsul berisi lima tab, tiap tab ikon dengan namanya di bawah; tab aktif berlatar pil.
 * [kecil] (daftar sedang digulir ke bawah): nama disembunyikan dan kapsul menyusut ke tengah jadi
 * deretan ikon, memberi ruang baca. Lebar dan tinggi dianimasikan sendiri dari tengah.
 */
@Composable
fun BilahNavigasi(aktif: Tab, onPilih: (Tab) -> Unit, modifier: Modifier = Modifier, kecil: Boolean = false) {
    val w = Lark.warna
    val bentuk = RoundedCornerShape(50)
    val gerak = spring<Dp>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
    val gayaNama = Huruf.kecil.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val lebarKecil = (LEBAR_TAB_KECIL * Tab.entries.size + 16.dp).coerceAtMost(maxWidth)
        val lebar by animateDpAsState(if (kecil) lebarKecil else maxWidth, gerak, label = "lebar-bilah")
        val tinggi by animateDpAsState(if (kecil) 52.dp else 68.dp, gerak, label = "tinggi-bilah")
        Row(
            Modifier
                .width(lebar)
                .height(tinggi)
                .shadow(if (kecil) 10.dp else 16.dp, bentuk, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(bentuk)
                // Pekat: isi daftar yang lewat di belakang tak boleh terbaca.
                .background(w.kapsul.copy(alpha = 1f))
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Tab.entries.forEach { tab ->
                val dipilih = tab == aktif
                val latar by animateColorAsState(if (dipilih) w.pilAktif else Color.Transparent, label = "latar-tab")
                val warna by animateColorAsState(if (dipilih) w.aksenTeks else w.teks2, label = "warna-tab")
                val judul = stringResource(tab.judul)
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                        .background(latar)
                        .selectable(selected = dipilih, role = Role.Tab, onClick = { onPilih(tab) }),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    // Nama tab dibacakan dari teksnya; saat disembunyikan, ikonlah yang membawa nama.
                    Icon(tab.ikon, contentDescription = if (kecil) judul else null, tint = warna, modifier = Modifier.size(22.dp))
                    AnimatedVisibility(
                        !kecil,
                        enter = fadeIn(tween(200, delayMillis = 100)) + expandVertically(tween(220)),
                        exit = fadeOut(tween(100)) + shrinkVertically(tween(180)),
                    ) {
                        Text(
                            judul,
                            style = gayaNama,
                            color = warna,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 3.dp, start = 2.dp, end = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Lebar satu tab di bilah yang menyusut. */
private val LEBAR_TAB_KECIL = 52.dp
