package com.larkpdf.app.data

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Satu dokumen yang pernah dibuka. [tetap] = izin bacanya permanen, jadi bisa dibuka lagi kapan saja. */
data class Entri(
    val uri: String,
    val nama: String,
    val sumber: String,
    val dibuka: Long,
    val halaman: Int = 0,
    val jumlahHalaman: Int = 0,
    val favorit: Boolean = false,
    val bersandi: Boolean = false,
    val tetap: Boolean = false,
)

/**
 * Daftar Terbaru + Favorit, disimpan sebagai JSON di penyimpanan privat app
 * (AtomicFile: tulis ke berkas sementara lalu ganti, jadi tak pernah setengah jadi).
 */
class RepoTerbaru(context: Context) {
    private val berkas = AtomicFile(File(context.filesDir, "terbaru.json"))
    private val kunci = Mutex()
    private val _daftar = MutableStateFlow(muat())
    val daftar: StateFlow<List<Entri>> = _daftar.asStateFlow()

    fun cari(uri: String): Entri? = _daftar.value.firstOrNull { it.uri == uri }

    /** Mencatat dokumen yang baru dibuka; naik ke paling atas, data lama (favorit, halaman) dipertahankan. */
    suspend fun catat(baru: Entri) = ubah { daftar ->
        val lama = daftar.firstOrNull { it.uri == baru.uri }
        val gabung = lama?.copy(
            nama = baru.nama,
            sumber = baru.sumber,
            dibuka = baru.dibuka,
            jumlahHalaman = baru.jumlahHalaman,
            bersandi = baru.bersandi,
            tetap = lama.tetap || baru.tetap,
        ) ?: baru
        (listOf(gabung) + daftar.filter { it.uri != baru.uri }).take(BATAS)
    }

    suspend fun simpanPosisi(uri: String, halaman: Int) = ubah { daftar ->
        daftar.map { if (it.uri == uri) it.copy(halaman = halaman) else it }
    }

    suspend fun aturFavorit(uri: String, favorit: Boolean) = ubah { daftar ->
        daftar.map { if (it.uri == uri) it.copy(favorit = favorit) else it }
    }

    suspend fun hapus(uri: String) = ubah { daftar -> daftar.filter { it.uri != uri } }

    suspend fun hapusSemua() = ubah { emptyList() }

    private suspend fun ubah(blok: (List<Entri>) -> List<Entri>) = withContext(Dispatchers.IO) {
        kunci.withLock {
            val baru = blok(_daftar.value)
            if (baru != _daftar.value) {
                _daftar.value = baru
                simpan(baru)
            }
        }
    }

    private fun muat(): List<Entri> = runCatching {
        val json = JSONArray(String(berkas.readFully(), Charsets.UTF_8))
        List(json.length()) { i ->
            val o = json.getJSONObject(i)
            Entri(
                uri = o.getString("uri"),
                nama = o.getString("nama"),
                sumber = o.optString("sumber"),
                dibuka = o.optLong("dibuka"),
                halaman = o.optInt("halaman"),
                jumlahHalaman = o.optInt("jumlahHalaman"),
                favorit = o.optBoolean("favorit"),
                bersandi = o.optBoolean("bersandi"),
                tetap = o.optBoolean("tetap"),
            )
        }
    }.getOrDefault(emptyList())

    private fun simpan(daftar: List<Entri>) {
        val json = JSONArray()
        daftar.forEach {
            json.put(
                JSONObject()
                    .put("uri", it.uri)
                    .put("nama", it.nama)
                    .put("sumber", it.sumber)
                    .put("dibuka", it.dibuka)
                    .put("halaman", it.halaman)
                    .put("jumlahHalaman", it.jumlahHalaman)
                    .put("favorit", it.favorit)
                    .put("bersandi", it.bersandi)
                    .put("tetap", it.tetap),
            )
        }
        val keluar = berkas.startWrite()
        try {
            keluar.write(json.toString().toByteArray(Charsets.UTF_8))
            berkas.finishWrite(keluar)
        } catch (e: Exception) {
            berkas.failWrite(keluar)
            throw e
        }
    }

    private companion object {
        const val BATAS = 200
    }
}
