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

/** Penanda halaman bernama di satu dokumen. */
data class Penanda(val halaman: Int, val nama: String)

/**
 * Satu dokumen yang pernah dibuka. [tetap] = izin bacanya permanen, jadi bisa dibuka lagi kapan saja.
 * Posisi baca = [halaman] + [fy] (pecahan tinggi halaman yang sudah lewat di atas layar) + [zoom].
 * [kananKeKiri] = arah baca yang dipilih sendiri untuk dokumen ini; null = ikut PDF (/Direction).
 */
data class Entri(
    val uri: String,
    val nama: String,
    val sumber: String,
    val dibuka: Long,
    val halaman: Int = 0,
    val fy: Float = 0f,
    val zoom: Float = 1f,
    val penanda: List<Penanda> = emptyList(),
    val jumlahHalaman: Int = 0,
    val favorit: Boolean = false,
    val bersandi: Boolean = false,
    val tetap: Boolean = false,
    val kananKeKiri: Boolean? = null,
)

/**
 * Daftar Terbaru + Favorit, disimpan sebagai JSON di penyimpanan privat app
 * (AtomicFile: tulis ke berkas sementara lalu ganti, jadi tak pernah setengah jadi).
 */
class RepoTerbaru(context: Context) {
    private val berkas = AtomicFile(File(context.filesDir, "terbaru.json"))
    private val kunci = Mutex()
    private val _daftar = MutableStateFlow(urai(berkas))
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
        // Favorit tak ikut terbuang saat Terbaru penuh.
        (listOf(gabung) + daftar.filter { it.uri != baru.uri }).filterIndexed { i, e -> i < BATAS || e.favorit }
    }

    /**
     * Favorit dari daftar File. Berkas yang belum pernah dibuka dicatat di ujung tanpa waktu buka
     * ([Entri.dibuka] = 0): tampil di Favorit, bukan di Terbaru, widget, atau pintasan.
     */
    suspend fun aturFavoritBerkas(berkas: Entri, favorit: Boolean) = ubah { daftar ->
        when {
            daftar.any { it.uri == berkas.uri } -> daftar.map { if (it.uri == berkas.uri) it.copy(favorit = favorit) else it }
            favorit -> daftar + berkas.copy(dibuka = 0L, favorit = true, tetap = false)
            else -> daftar
        }
    }

    suspend fun simpanPosisi(uri: String, halaman: Int, fy: Float, zoom: Float) = ubah { daftar ->
        daftar.map { if (it.uri == uri) it.copy(halaman = halaman, fy = fy, zoom = zoom) else it }
    }

    /** Satu penanda per halaman: menandai halaman yang sudah bertanda mengganti namanya. */
    suspend fun aturPenanda(uri: String, penanda: Penanda) = ubah { daftar ->
        daftar.map { e ->
            if (e.uri != uri) e else e.copy(penanda = (e.penanda.filter { it.halaman != penanda.halaman } + penanda).sortedBy { it.halaman })
        }
    }

    suspend fun hapusPenanda(uri: String, halaman: Int) = ubah { daftar ->
        daftar.map { e -> if (e.uri != uri) e else e.copy(penanda = e.penanda.filter { it.halaman != halaman }) }
    }

    /** Berkas diganti namanya; [baru] = URI-nya sekarang (bisa sama). Favorit, posisi, dan penanda ikut. */
    suspend fun gantiNama(lama: String, baru: String, nama: String) = ubah { daftar ->
        daftar.filter { it.uri != baru || baru == lama }.map { if (it.uri == lama) it.copy(uri = baru, nama = nama) else it }
    }

    /** null = kembali ikut arah baca dari PDF. */
    suspend fun aturArah(uri: String, kananKeKiri: Boolean?) = ubah { daftar ->
        daftar.map { if (it.uri == uri) it.copy(kananKeKiri = kananKeKiri) else it }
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
                    .put("fy", it.fy.toDouble())
                    .put("zoom", it.zoom.toDouble())
                    .put("penanda", JSONArray().apply { it.penanda.forEach { p -> put(JSONObject().put("h", p.halaman).put("n", p.nama)) } })
                    .put("jumlahHalaman", it.jumlahHalaman)
                    .put("favorit", it.favorit)
                    .put("bersandi", it.bersandi)
                    .put("tetap", it.tetap)
                    .apply { it.kananKeKiri?.let { k -> put("kananKeKiri", k) } },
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

/** Isi terbaru.json tanpa membuat repo: widget yang dibangunkan saat UI app belum pernah dibuka. */
fun bacaTerbaru(context: Context): List<Entri> = urai(AtomicFile(File(context.filesDir, "terbaru.json")))

private fun urai(berkas: AtomicFile): List<Entri> = runCatching {
    val json = JSONArray(String(berkas.readFully(), Charsets.UTF_8))
    List(json.length()) { i ->
        val o = json.getJSONObject(i)
        Entri(
            uri = o.getString("uri"),
            nama = o.getString("nama"),
            sumber = o.optString("sumber"),
            dibuka = o.optLong("dibuka"),
            halaman = o.optInt("halaman"),
            fy = o.optDouble("fy", 0.0).toFloat().coerceIn(0f, 1f),
            zoom = o.optDouble("zoom", 1.0).toFloat().coerceIn(1f, 5f),
            penanda = o.optJSONArray("penanda")?.let { a ->
                List(a.length()) { j -> a.getJSONObject(j).let { Penanda(it.getInt("h"), it.optString("n")) } }
            }.orEmpty(),
            jumlahHalaman = o.optInt("jumlahHalaman"),
            favorit = o.optBoolean("favorit"),
            bersandi = o.optBoolean("bersandi"),
            tetap = o.optBoolean("tetap"),
            kananKeKiri = if (o.has("kananKeKiri")) o.optBoolean("kananKeKiri") else null,
        )
    }
}.getOrDefault(emptyList())
