package com.larkpdf.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val Context.penyimpanan by preferencesDataStore(name = "setelan")

enum class Tema { SISTEM, GELAP, TERANG }

/** Warna halaman saat membaca. Malam membalik terang-gelap tetapi menjaga rona warna. */
enum class WarnaHalaman { ASLI, MALAM, SEPIA }

class Setelan(private val context: Context) {
    private val kunciTema = stringPreferencesKey("tema")
    private val kunciWarna = stringPreferencesKey("warna_halaman")
    private val kunciMenyala = booleanPreferencesKey("layar_menyala")
    private val kunciPerHalaman = booleanPreferencesKey("per_halaman")
    private val kunciStabilo = intPreferencesKey("warna_stabilo")
    private val kunciPena = intPreferencesKey("warna_pena")
    private val kunciWarnaBentuk = intPreferencesKey("warna_bentuk")
    private val kunciJenisBentuk = stringPreferencesKey("jenis_bentuk")
    private val kunciUkuranBaca = intPreferencesKey("ukuran_baca")
    private val kunciKecepatan = floatPreferencesKey("kecepatan_baca")
    private val kunciBahasaTerjemah = stringPreferencesKey("bahasa_terjemah")
    private val kunciOcrPindai = booleanPreferencesKey("ocr_pindai")
    private val kunciIdentitasTtd = stringPreferencesKey("identitas_ttd")
    private val kunciStatistik = booleanPreferencesKey("statistik_anonim")
    private val kunciAlatKisi = booleanPreferencesKey("alat_kisi")
    private val kunciBerkasKisi = booleanPreferencesKey("berkas_kisi")

    val tema: Flow<Tema> = context.penyimpanan.data.map { p ->
        p[kunciTema]?.let { nama -> Tema.entries.firstOrNull { it.name == nama } } ?: Tema.GELAP
    }

    val warnaHalaman: Flow<WarnaHalaman> = context.penyimpanan.data.map { p ->
        p[kunciWarna]?.let { nama -> WarnaHalaman.entries.firstOrNull { it.name == nama } } ?: WarnaHalaman.ASLI
    }

    /** Layar tetap menyala selama membaca. Bawaan aktif. */
    val layarMenyala: Flow<Boolean> = context.penyimpanan.data.map { it[kunciMenyala] ?: true }

    /** Per halaman: satu halaman per layar, geser mendatar untuk pindah. Bawaan mati (gulir kontinu). */
    val perHalaman: Flow<Boolean> = context.penyimpanan.data.map { it[kunciPerHalaman] ?: false }

    suspend fun aturPerHalaman(aktif: Boolean) {
        context.penyimpanan.edit { it[kunciPerHalaman] = aktif }
    }

    /** Warna stabilo & pena terakhir dipakai (indeks palet). */
    val warnaStabilo: Flow<Int> = context.penyimpanan.data.map { it[kunciStabilo] ?: 0 }
    val warnaPena: Flow<Int> = context.penyimpanan.data.map { it[kunciPena] ?: 0 }

    /** Alat Bentuk: warna (indeks palet pena) dan bentuk terakhir dipakai; null = bawaan. */
    val warnaBentuk: Flow<Int?> = context.penyimpanan.data.map { it[kunciWarnaBentuk] }
    val jenisBentuk: Flow<String?> = context.penyimpanan.data.map { it[kunciJenisBentuk] }

    suspend fun aturWarnaBentuk(indeks: Int) {
        context.penyimpanan.edit { it[kunciWarnaBentuk] = indeks }
    }

    suspend fun aturJenisBentuk(nama: String) {
        context.penyimpanan.edit { it[kunciJenisBentuk] = nama }
    }

    /** Ukuran huruf mode baca (sp). */
    val ukuranBaca: Flow<Int> = context.penyimpanan.data.map { it[kunciUkuranBaca] ?: UKURAN_BACA_BAWAAN }

    /** Kecepatan baca keras (1 = normal). */
    val kecepatanBaca: Flow<Float> = context.penyimpanan.data.map { it[kunciKecepatan] ?: 1f }

    /** Bahasa tujuan terjemahan (kode ML Kit); null = bahasa app. */
    val bahasaTerjemah: Flow<String?> = context.penyimpanan.data.map { it[kunciBahasaTerjemah] }

    /** Hasil pindai langsung dikenali teksnya (OCR) sebelum dibuka. Bawaan aktif. */
    val ocrPindai: Flow<Boolean> = context.penyimpanan.data.map { it[kunciOcrPindai] ?: true }

    /** Identitas tanda tangan digital terakhir (kode Identitas). */
    val identitasTtd: Flow<String?> = context.penyimpanan.data.map { it[kunciIdentitasTtd] }

    suspend fun aturIdentitasTtd(kode: String) {
        context.penyimpanan.edit { it[kunciIdentitasTtd] = kode }
    }

    /**
     * Hitungan perangkat aktif tanpa ID (lihat Detak). Bawaan aktif. Hanya berubah bila nilainya
     * berubah, jadi setelan lain yang ditulis tak memulai ulang pengiriman detak.
     */
    val statistikAnonim: Flow<Boolean> = context.penyimpanan.data.map { it[kunciStatistik] ?: true }.distinctUntilChanged()

    suspend fun aturStatistikAnonim(aktif: Boolean) {
        context.penyimpanan.edit { it[kunciStatistik] = aktif }
    }

    /** Alat tampil sebagai kotak-kotak (bawaan) atau daftar. */
    val alatKisi: Flow<Boolean> = context.penyimpanan.data.map { it[kunciAlatKisi] ?: true }.distinctUntilChanged()

    suspend fun aturAlatKisi(kisi: Boolean) {
        context.penyimpanan.edit { it[kunciAlatKisi] = kisi }
    }

    /** Daftar File tampil sebagai daftar (bawaan) atau kisi sampul. */
    val berkasKisi: Flow<Boolean> = context.penyimpanan.data.map { it[kunciBerkasKisi] ?: false }.distinctUntilChanged()

    suspend fun aturBerkasKisi(kisi: Boolean) {
        context.penyimpanan.edit { it[kunciBerkasKisi] = kisi }
    }

    suspend fun aturOcrPindai(aktif: Boolean) {
        context.penyimpanan.edit { it[kunciOcrPindai] = aktif }
    }

    suspend fun aturUkuranBaca(sp: Int) {
        context.penyimpanan.edit { it[kunciUkuranBaca] = sp.coerceIn(UKURAN_BACA_MIN, UKURAN_BACA_MAKS) }
    }

    suspend fun aturKecepatanBaca(kali: Float) {
        context.penyimpanan.edit { it[kunciKecepatan] = kali }
    }

    suspend fun aturBahasaTerjemah(kode: String) {
        context.penyimpanan.edit { it[kunciBahasaTerjemah] = kode }
    }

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

    companion object {
        const val UKURAN_BACA_BAWAAN = 18
        const val UKURAN_BACA_MIN = 13
        const val UKURAN_BACA_MAKS = 32
    }
}
