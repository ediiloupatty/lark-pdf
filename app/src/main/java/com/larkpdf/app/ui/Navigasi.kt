package com.larkpdf.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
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
 * sedang digulir ke bawah): kapsul menyusut jadi deretan ikon di tengah, memberi ruang baca.
 */
@Composable
fun BilahNavigasi(aktif: Tab, onPilih: (Tab) -> Unit, modifier: Modifier = Modifier, kecil: Boolean = false) {
    val w = Lark.warna
    val bentuk = RoundedCornerShape(50)
    Row(
        modifier
            .animateContentSize()
            .then(if (kecil) Modifier.wrapContentWidth() else Modifier.fillMaxWidth())
            .height(if (kecil) 52.dp else 64.dp)
            .shadow(if (kecil) 10.dp else 16.dp, bentuk, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(bentuk)
            .background(w.kapsul)
            .padding(horizontal = if (kecil) 6.dp else 9.dp)
            .selectableGroup(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (kecil) Arrangement.spacedBy(2.dp) else Arrangement.SpaceBetween,
    ) {
        Tab.entries.forEach { tab ->
            val dipilih = tab == aktif
            val latar by animateColorAsState(if (dipilih) w.pilAktif else Color.Transparent, label = "latar-tab")
            val warna by animateColorAsState(if (dipilih) w.aksenTeks else w.teks2, label = "warna-tab")
            val judul = stringResource(tab.judul)
            Row(
                Modifier
                    .height(if (kecil) 40.dp else 46.dp)
                    .widthIn(min = if (kecil) 48.dp else 54.dp)
                    .clip(RoundedCornerShape(50))
                    .background(latar)
                    .selectable(selected = dipilih, role = Role.Tab, onClick = { onPilih(tab) })
                    .padding(horizontal = if (kecil) 12.dp else 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                // Tab aktif sudah bernama lewat teksnya; jangan dibacakan dua kali.
                val berlabel = dipilih && !kecil
                Icon(tab.ikon, contentDescription = if (berlabel) null else judul, tint = warna, modifier = Modifier.size(if (kecil) 20.dp else 22.dp))
                AnimatedVisibility(berlabel, enter = fadeIn() + expandHorizontally(), exit = fadeOut() + shrinkHorizontally()) {
                    Text(judul, style = Huruf.tombol, color = warna, maxLines = 1, modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }
}
