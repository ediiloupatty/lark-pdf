package com.larkpdf.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.penyimpanan by preferencesDataStore(name = "setelan")

enum class Tema { SISTEM, GELAP, TERANG }

/** Warna halaman saat membaca. Malam membalik terang-gelap tetapi menjaga rona warna. */
enum class WarnaHalaman { ASLI, MALAM, SEPIA }

class Setelan(private val context: Context) {
    private val kunciTema = stringPreferencesKey("tema")
    private val kunciWarna = stringPreferencesKey("warna_halaman")

    val tema: Flow<Tema> = context.penyimpanan.data.map { p ->
        p[kunciTema]?.let { nama -> Tema.entries.firstOrNull { it.name == nama } } ?: Tema.GELAP
    }

    val warnaHalaman: Flow<WarnaHalaman> = context.penyimpanan.data.map { p ->
        p[kunciWarna]?.let { nama -> WarnaHalaman.entries.firstOrNull { it.name == nama } } ?: WarnaHalaman.ASLI
    }

    suspend fun aturTema(tema: Tema) {
        context.penyimpanan.edit { it[kunciTema] = tema.name }
    }

    suspend fun aturWarnaHalaman(warna: WarnaHalaman) {
        context.penyimpanan.edit { it[kunciWarna] = warna.name }
    }
}
