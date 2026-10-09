package com.larkpdf.app.data

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.max
import kotlin.math.min

/**
 * Tanda tangan: goresan dinormalkan ke kotak batasnya (0–1 di kedua sumbu);
 * [rasio] = lebar / tinggi kotak itu, supaya bentuknya tak gepeng saat ditempel.
 */
class TandaTangan(val rasio: Float, val garis: List<FloatArray>) {
    companion object {
        /** Goresan mentah ([x0, y0, x1, y1, ...] piksel) → dinormalkan; null bila kosong. */
        fun dari(garis: List<FloatArray>): TandaTangan? {
            val dipakai = garis.filter { it.size >= 2 }
            if (dipakai.isEmpty()) return null
            var x0 = Float.MAX_VALUE
            var y0 = Float.MAX_VALUE
            var x1 = -Float.MAX_VALUE
            var y1 = -Float.MAX_VALUE
            for (g in dipakai) {
                for (i in 0 until g.size / 2) {
                    x0 = min(x0, g[i * 2])
                    x1 = max(x1, g[i * 2])
                    y0 = min(y0, g[i * 2 + 1])
                    y1 = max(y1, g[i * 2 + 1])
                }
            }
            // Garis lurus mendatar/tegak tetap punya kotak yang masuk akal.
            var lebar = max(x1 - x0, 1f)
            var tinggi = max(y1 - y0, 1f)
            if (lebar / tinggi > RASIO_MAKS) tinggi = lebar / RASIO_MAKS
            if (tinggi / lebar > RASIO_MAKS) lebar = tinggi / RASIO_MAKS
            val normal = dipakai.map { g ->
                FloatArray((g.size / 2) * 2) { i ->
                    if (i % 2 == 0) (g[i] - x0) / lebar else (g[i] - y0) / tinggi
                }
            }
            return TandaTangan(lebar / tinggi, normal)
        }

        const val RASIO_MAKS = 12f
    }
}

/** Satu tanda tangan tersimpan di penyimpanan privat app (tak ikut cadangan). */
class SimpananTtd(context: Context) {
    private val berkas = AtomicFile(File(context.filesDir, "tanda_tangan.json"))

    suspend fun muat(): TandaTangan? = withContext(Dispatchers.IO) {
        runCatching {
            val o = JSONObject(berkas.readFully().decodeToString())
            val g = o.getJSONArray("garis")
            TandaTangan(
                o.getDouble("rasio").toFloat(),
                List(g.length()) { i ->
                    val a = g.getJSONArray(i)
                    FloatArray(a.length()) { a.getDouble(it).toFloat() }
                },
            )
        }.getOrNull()?.takeIf { it.garis.isNotEmpty() && it.rasio > 0f }
    }

    suspend fun simpan(ttd: TandaTangan) = withContext(Dispatchers.IO) {
        val o = JSONObject()
            .put("rasio", ttd.rasio.toDouble())
            .put("garis", JSONArray().apply { ttd.garis.forEach { g -> put(JSONArray().apply { g.forEach { put(it.toDouble()) } }) } })
        val keluar = berkas.startWrite()
        try {
            keluar.write(o.toString().toByteArray())
            berkas.finishWrite(keluar)
        } catch (e: Exception) {
            berkas.failWrite(keluar)
            throw e
        }
    }

    suspend fun hapus() = withContext(Dispatchers.IO) { berkas.delete() }
}
