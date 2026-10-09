package com.larkpdf.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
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
    private val kunciMenyala = booleanPreferencesKey("layar_menyala")
    private val kunciStabilo = intPreferencesKey("warna_stabilo")
    private val kunciPena = intPreferencesKey("warna_pena")

    val tema: Flow<Tema> = context.penyimpanan.data.map { p ->
        p[kunciTema]?.let { nama -> Tema.entries.firstOrNull { it.name == nama } } ?: Tema.GELAP
    }

    val warnaHalaman: Flow<WarnaHalaman> = context.penyimpanan.data.map { p ->
        p[kunciWarna]?.let { nama -> WarnaHalaman.entries.firstOrNull { it.name == nama } } ?: WarnaHalaman.ASLI
    }

    /** Layar tetap menyala selama membaca. Bawaan aktif. */
    val layarMenyala: Flow<Boolean> = context.penyimpanan.data.map { it[kunciMenyala] ?: true }

    /** Warna stabilo & pena terakhir dipakai (indeks palet). */
    val warnaStabilo: Flow<Int> = context.penyimpanan.data.map { it[kunciStabilo] ?: 0 }
    val warnaPena: Flow<Int> = context.penyimpanan.data.map { it[kunciPena] ?: 0 }

    suspend fun aturWarnaStabilo(indeks: Int) {
        context.penyimpanan.edit { it[kunciStabilo] = indeks }
    }

    suspend fun aturWarnaPena(indeks: Int) {
        context.penyimpanan.edit { it[kunciPena] = indeks }
    }

    suspend fun aturLayarMenyala(aktif: Boolean) {
        context.penyimpanan.edit { it[kunciMenyala] = aktif }
    }

    suspend fun aturTema(tema: Tema) {
        context.penyimpanan.edit { it[kunciTema] = tema.name }
    }

    suspend fun aturWarnaHalaman(warna: WarnaHalaman) {
        context.penyimpanan.edit { it[kunciWarna] = warna.name }
    }
}
