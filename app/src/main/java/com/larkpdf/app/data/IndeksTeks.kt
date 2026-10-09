package com.larkpdf.app.data

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import android.util.Log
import com.larkpdf.engine.Galat
import com.larkpdf.engine.GalatMesin
import com.larkpdf.engine.LarkEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** PDF yang isinya ikut dicari. [sumber] = label asal saat dibuka dari hasil (null = pakai yang tercatat). */
data class SumberIndeks(val uri: String, val nama: String, val sumber: String?)

/** Satu halaman yang cocok; kecocokan di [potongan] diapit [IndeksTeks.TANDA_AWAL] dan [IndeksTeks.TANDA_AKHIR]. */
data class Temuan(val halaman: Int, val potongan: String)

/** Satu dokumen hasil cari: cocok namanya, isinya, atau keduanya. */
data class HasilDokumen(val uri: String, val nama: String, val sumber: String?, val temuan: List<Temuan>)

data class KemajuanIndeks(val selesai: Int, val total: Int)

/**
 * Indeks teks semua PDF (SQLite FTS4, di penyimpanan privat app). Teks diambil
 * lewat proses mesin tersendiri, jadi pembaca tak ikut menunggu dan PDF jahat
 * hanya menjatuhkan pengindeks. Dokumen diindeks ulang hanya bila ukuran atau
 * waktu ubahnya berganti; yang hilang dari daftar ikut dibuang dari indeks.
 */
class IndeksTeks(private val context: Context, private val engine: LarkEngine, private val brankas: Brankas) {
    private val basis = Basis(context)
    private val kunci = Mutex()
    private val _kemajuan = MutableStateFlow<KemajuanIndeks?>(null)

    /** Null = indeks mutakhir. */
    val kemajuan: StateFlow<KemajuanIndeks?> = _kemajuan.asStateFlow()

    suspend fun perbarui(daftar: List<SumberIndeks>) = kunci.withLock {
        withContext(Dispatchers.IO) {
            try {
                perbaruiSekarang(daftar)
            } finally {
                _kemajuan.value = null
                engine.close()
            }
        }
    }

    private suspend fun perbaruiSekarang(daftar: List<SumberIndeks>) {
        val db = basis.writableDatabase
        val lama = HashMap<String, Catatan>()
        db.rawQuery("SELECT uri, id, sidik, status FROM berkas", null).use { c ->
            while (c.moveToNext()) lama[c.getString(0)] = Catatan(c.getLong(1), c.getString(2), c.getInt(3))
        }
        val ada = daftar.mapTo(HashSet()) { it.uri }
        lama.filterKeys { it !in ada }.values.forEach { buang(db, it.id) }

        val perlu = daftar.mapNotNull { s ->
            currentCoroutineContext().ensureActive()
            val sidik = sidik(Uri.parse(s.uri))
            if (sidik == null) {
                // Tak terbaca lagi (izin dicabut, berkas dihapus): jangan tampil di hasil.
                lama[s.uri]?.let { buang(db, it.id) }
                return@mapNotNull null
            }
            val catatan = lama[s.uri]
            // Sandi baru diingat = isinya kini terbaca; sandi dilupakan = teksnya harus dibuang.
            val sandiBerubah = when (catatan?.status) {
                STATUS_SANDI -> brankas.ada(s.uri)
                STATUS_OK_SANDI -> !brankas.ada(s.uri)
                else -> false
            }
            if (catatan != null && catatan.sidik == sidik && !sandiBerubah) {
                db.execSQL("UPDATE berkas SET nama = ?, sumber = ? WHERE id = ?", arrayOf<Any?>(s.nama, s.sumber, catatan.id))
                null
            } else {
                s to sidik
            }
        }
        if (perlu.isEmpty()) return
        _kemajuan.value = KemajuanIndeks(0, perlu.size)
        perlu.forEachIndexed { n, (s, sidik) ->
            indeks(db, s, sidik)
            _kemajuan.value = KemajuanIndeks(n + 1, perlu.size)
        }
    }

    private suspend fun indeks(db: SQLiteDatabase, s: SumberIndeks, sidik: String) {
        val halaman = ArrayList<String>()
        val sandi = brankas.ambil(s.uri)
        var status = if (sandi != null) STATUS_OK_SANDI else STATUS_OK
        try {
            val d = engine.buka(Uri.parse(s.uri), sandi)
            try {
                for (i in 0 until minOf(d.jumlahHalaman, MAKS_HALAMAN)) {
                    currentCoroutineContext().ensureActive()
                    halaman += bersihkan(d.teks(i))
                }
            } finally {
                withContext(NonCancellable) { d.tutup() }
            }
        } catch (e: GalatMesin) {
            // Bersandi menunggu sandinya diingat; rusak/menjatuhkan mesin tak dicoba lagi sampai berkasnya berubah.
            status = if (e.galat == Galat.SANDI) STATUS_SANDI else STATUS_GAGAL
            // Sandi tersimpan sudah tak cocok (berkas diganti): lupakan, jangan dicoba terus.
            if (e.galat == Galat.SANDI && sandi != null) brankas.lupa(s.uri)
            halaman.clear()
            Log.i(TAG, "lewati ${s.nama}: ${e.galat}")
        }
        db.beginTransaction()
        try {
            val id = db.compileStatement("SELECT id FROM berkas WHERE uri = ?").use {
                it.bindString(1, s.uri)
                runCatching { it.simpleQueryForLong() }.getOrNull()
            }
            if (id != null) buang(db, id)
            val baru = db.insertOrThrow("berkas", null, ContentValues().apply {
                put("uri", s.uri)
                put("nama", s.nama)
                put("sumber", s.sumber)
                put("sidik", sidik)
                put("status", status)
            })
            db.compileStatement("INSERT INTO teks(docid, isi) VALUES (?, ?)").use { st ->
                halaman.forEachIndexed { i, isi ->
                    if (isi.isNotEmpty()) {
                        st.bindLong(1, baru * FAKTOR + i)
                        st.bindString(2, isi)
                        st.executeInsert()
                    }
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun buang(db: SQLiteDatabase, id: Long) {
        db.execSQL("DELETE FROM teks WHERE docid >= ? AND docid < ?", arrayOf(id * FAKTOR, (id + 1) * FAKTOR))
        db.execSQL("DELETE FROM berkas WHERE id = ?", arrayOf(id))
    }

    /** Cari [kueri] di nama dan isi semua PDF terindeks. Dokumen dengan kecocokan terbanyak di atas. */
    suspend fun cari(kueri: String): List<HasilDokumen> = withContext(Dispatchers.IO) {
        val teks = kueri.trim()
        if (teks.isEmpty()) return@withContext emptyList()
        val db = basis.readableDatabase
        val berkas = HashMap<Long, SumberIndeks>()
        db.rawQuery("SELECT id, uri, nama, sumber FROM berkas", null).use { c ->
            while (c.moveToNext()) berkas[c.getLong(0)] = SumberIndeks(c.getString(1), c.getString(2), c.getString(3))
        }
        val temuan = HashMap<Long, MutableList<Temuan>>()
        val cocok = kueriFts(teks)
        if (cocok != null) {
            runCatching {
                db.rawQuery(
                    "SELECT docid, snippet(teks, char(1), char(2), char(8230), -1, 12) FROM teks WHERE teks MATCH ? LIMIT $MAKS_TEMUAN",
                    arrayOf(cocok),
                ).use { c ->
                    while (c.moveToNext()) {
                        val docid = c.getLong(0)
                        temuan.getOrPut(docid / FAKTOR) { ArrayList() } += Temuan((docid % FAKTOR).toInt(), c.getString(1))
                    }
                }
            }.onFailure { Log.w(TAG, "cari gagal", it) }
        }
        berkas.mapNotNull { (id, s) ->
            val t = temuan[id].orEmpty().sortedBy { it.halaman }
            if (t.isEmpty() && !s.nama.contains(teks, ignoreCase = true)) null else HasilDokumen(s.uri, s.nama, s.sumber, t)
        }.sortedWith(compareByDescending<HasilDokumen> { it.temuan.size }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.nama })
    }

    suspend fun hapusSemua() = withContext(Dispatchers.IO) {
        val db = basis.writableDatabase
        db.execSQL("DELETE FROM teks")
        db.execSQL("DELETE FROM berkas")
        runCatching { db.execSQL("VACUUM") }
    }

    /** Ukuran + waktu ubah berkas; null bila tak bisa dibaca lagi. */
    private fun sidik(uri: Uri): String? = when (uri.scheme) {
        ContentResolver.SCHEME_FILE -> uri.path?.let(::File)?.takeIf { it.canRead() }?.let { "${it.length()}:${it.lastModified()}" }
        else -> runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (!c.moveToFirst()) return@use null
                fun angka(kolom: String): Long? = c.getColumnIndex(kolom).takeIf { it >= 0 && !c.isNull(it) }?.let(c::getLong)
                val ukuran = angka("_size")
                val ubah = angka("last_modified") ?: angka("date_modified")
                "${ukuran ?: "?"}:${ubah ?: "?"}"
            }
        }.getOrNull()
    }

    private class Catatan(val id: Long, val sidik: String, val status: Int)

    private class Basis(context: Context) : SQLiteOpenHelper(context, "indeks.db", null, 1) {
        init {
            setWriteAheadLoggingEnabled(true)
        }

        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE berkas (id INTEGER PRIMARY KEY, uri TEXT NOT NULL UNIQUE, nama TEXT NOT NULL, sumber TEXT, sidik TEXT NOT NULL, status INTEGER NOT NULL)")
            db.execSQL("CREATE VIRTUAL TABLE teks USING fts4(isi, tokenize=unicode61)")
        }

        override fun onUpgrade(db: SQLiteDatabase, lama: Int, baru: Int) {
            db.execSQL("DROP TABLE IF EXISTS berkas")
            db.execSQL("DROP TABLE IF EXISTS teks")
            onCreate(db)
        }
    }

    companion object {
        const val TANDA_AWAL = '\u0001'
        const val TANDA_AKHIR = '\u0002'

        private const val TAG = "LarkIndeks"
        private const val STATUS_OK = 0
        private const val STATUS_SANDI = 1
        private const val STATUS_GAGAL = 2
        private const val STATUS_OK_SANDI = 3

        /** docid = id berkas × FAKTOR + halaman, jadi satu dokumen dibuang dengan satu rentang docid. */
        private const val FAKTOR = 100_000L
        private const val MAKS_HALAMAN = 5_000
        private const val MAKS_KARAKTER = 20_000
        private const val MAKS_TEMUAN = 400

        /** Spasi dan baris baru dirapatkan supaya potongan hasil enak dibaca. */
        fun bersihkan(teks: String): String =
            teks.replace(Regex("[\\s\\u0000-\\u001F\\uFFFE\\uFFFF]+"), " ").trim().take(MAKS_KARAKTER)

        /**
         * Kueri ketikan → frasa FTS dengan kata terakhir sebagai awalan ("distribusi norm" → "distribusi norm*").
         * Tanda baca dibuang, jadi operator FTS (AND, NEAR, -, ") tak pernah lolos. Null bila tak ada kata.
         */
        fun kueriFts(teks: String): String? {
            val kata = teks.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }.take(8)
            if (kata.isEmpty() || kata.sumOf { it.length } < 2) return null
            return "\"" + kata.joinToString(" ") + "*\""
        }
    }
}
