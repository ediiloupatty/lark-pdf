package com.larkpdf.app.data

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import com.larkpdf.app.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.UUID

/** Crash yang tercatat di HP, menunggu pengguna memilih kirim atau tidak. */
data class CatatanCrash(
    /** "java", "native", atau "anr" (sama dengan SEBAB_CRASH di web/src/laporan.js). */
    val sebab: String,
    val proses: String,
    val waktu: Long,
    val jejak: String,
    val versi: String,
    val kode: Long,
)

/**
 * Laporan ke pengembang lewat situs Lark PDF (POST /api/laporan, web/src/laporan.js): masalah atau saran
 * dari Setelan › Laporkan masalah, dan crash yang pengguna setujui untuk dikirim saat app dibuka lagi.
 *
 * Tak ada yang terkirim tanpa pengguna menekan Kirim. Isinya pesan, email bila diisi, versi app, merek
 * dan model HP, versi Android, bahasa, ABI, dan untuk crash jejak galatnya. Jejak dibersihkan dulu dari
 * alamat berkas dan nama PDF ([bersihkan]); tak ada isi dokumen atau ID perangkat. Gagal karena luring =
 * disimpan dan dikirim lagi saat app dibuka berikutnya.
 */
class Pelapor(private val app: Context) {
    enum class Jenis(val kode: String) { MASALAH("masalah"), SARAN("saran") }

    enum class Hasil { TERKIRIM, ANTRE }

    private val folder = File(app.filesDir, FOLDER)
    private val antre = File(folder, "antre")
    private val kunci = Mutex()

    /** Pengiriman tak ikut batal saat lembar atau dialog ditutup. */
    private val lingkup = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var sudahMulai = false

    private val _crash = MutableStateFlow<CatatanCrash?>(null)

    /** Crash terakhir yang belum ditawarkan ke pengguna; null bila tak ada. */
    val crash: StateFlow<CatatanCrash?> = _crash.asStateFlow()

    /**
     * Sekali per proses, saat layar app pertama dibuka: ambil crash yang tercatat sejak terakhir
     * (Java dari [PencatatCrash], native/ANR dari catatan keluar Android) lalu kirim antrean.
     */
    suspend fun mulai() {
        kunci.withLock {
            if (sudahMulai) return
            sudahMulai = true
        }
        val c = withContext(Dispatchers.IO) {
            val java = runCatching { File(folder, BERKAS_CRASH).takeIf { it.exists() }?.readText()?.let(::dariJson) }.getOrNull()
            val keluar = runCatching { keluarTerakhir() }.getOrNull()
            listOfNotNull(java, keluar).maxByOrNull { it.waktu }
                ?.takeIf { System.currentTimeMillis() - it.waktu < UMUR_CRASH_MS }
        }
        if (c != null) _crash.value = c else hapusCrash()
        kirimAntrean()
    }

    fun kirim(jenis: Jenis, pesan: String, kontak: String, selesai: (Hasil) -> Unit) {
        val isi = isi(jenis.kode, pesan.trim(), kontak.trim(), null)
        lingkup.launch { selesai(kirimIsi(isi)) }
    }

    fun kirimCrash(c: CatatanCrash, selesai: (Hasil) -> Unit) {
        abaikanCrash()
        val isi = isi("crash", "", "", c)
        lingkup.launch { selesai(kirimIsi(isi)) }
    }

    /** Pengguna memilih tak mengirim, atau crash sudah dikirim. */
    fun abaikanCrash() {
        _crash.value = null
        hapusCrash()
    }

    private fun hapusCrash() {
        File(folder, BERKAS_CRASH).delete()
    }

    private fun isi(jenis: String, pesan: String, kontak: String, c: CatatanCrash?): JSONObject = JSONObject().apply {
        put("id", UUID.randomUUID().toString())
        put("jenis", jenis)
        put("pesan", pesan.take(4000))
        put("kontak", kontak.take(200))
        put(
            "app",
            JSONObject()
                .put("versi", c?.versi ?: BuildConfig.VERSION_NAME)
                .put("kode", c?.kode ?: BuildConfig.VERSION_CODE.toLong()),
        )
        put(
            "perangkat",
            JSONObject()
                .put("merek", Build.MANUFACTURER)
                .put("model", Build.MODEL)
                .put("android", Build.VERSION.RELEASE)
                .put("sdk", Build.VERSION.SDK_INT)
                .put("bahasa", Locale.getDefault().toLanguageTag())
                .put("abi", Build.SUPPORTED_ABIS.firstOrNull().orEmpty()),
        )
        if (c != null) {
            put(
                "crash",
                JSONObject()
                    .put("sebab", c.sebab)
                    .put("proses", c.proses)
                    .put("waktu", c.waktu)
                    .put("jejak", bersihkan(c.jejak).take(BATAS_JEJAK)),
            )
        }
    }

    private suspend fun kirimIsi(isi: JSONObject): Hasil {
        if (posting(isi)) return Hasil.TERKIRIM
        withContext(Dispatchers.IO) {
            antre.mkdirs()
            File(antre, "${isi.getString("id")}.json").writeText(isi.toString())
        }
        return Hasil.ANTRE
    }

    /** Laporan yang dulu gagal terkirim. Yang lebih tua dari 30 hari dibuang. */
    private suspend fun kirimAntrean() {
        val berkas = withContext(Dispatchers.IO) { antre.listFiles()?.sortedBy { it.lastModified() }.orEmpty() }
        for (f in berkas.take(10)) {
            if (System.currentTimeMillis() - f.lastModified() > UMUR_ANTRE_MS) {
                f.delete()
                continue
            }
            val isi = runCatching { JSONObject(withContext(Dispatchers.IO) { f.readText() }) }.getOrNull()
            if (isi == null || posting(isi)) f.delete() else break
        }
    }

    /**
     * true = sampai, atau ditolak sebagai isi tak sah.
     * false = luring, server sibuk, dibatasi, atau rute belum ada: coba lagi nanti.
     */
    private suspend fun posting(isi: JSONObject): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val c = (URL(BuildConfig.URL_LAPORAN).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 15_000
                useCaches = false
                doOutput = true
                // User-Agent bawaan memuat model HP; model sudah ada di isi bila pengguna mengirim.
                setRequestProperty("User-Agent", "LarkPDF/${BuildConfig.VERSION_NAME}")
                setRequestProperty("Content-Type", "application/json")
            }
            c.outputStream.use { it.write(isi.toString().toByteArray()) }
            val kode = c.responseCode
            (if (kode in 200..299) c.inputStream else c.errorStream)?.close()
            // 400/413/415 = isi ditolak server, mengulang tak menolong. Sisanya (404 rute belum ada, 429, 5xx) diulang.
            kode in 200..299 || kode == 400 || kode == 413 || kode == 415
        }.getOrDefault(false)
    }

    /** Crash native atau ANR proses utama sejak pemeriksaan terakhir (Android 11+). */
    private fun keluarTerakhir(): CatatanCrash? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val am = app.getSystemService(ActivityManager::class.java) ?: return null
        val pref = app.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val sejak = pref.getLong(PREF_KELUAR, 0L)
        val daftar = am.getHistoricalProcessExitReasons(null, 0, 16)
        daftar.maxOfOrNull { it.timestamp }?.let { pref.edit().putLong(PREF_KELUAR, maxOf(it, sejak)).apply() }
        // Pertama kali dipasang: catatan lama (versi sebelumnya) tak ditawarkan.
        if (sejak == 0L) return null
        val info = daftar
            .filter { it.timestamp > sejak && it.processName == app.packageName }
            .filter { it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE || it.reason == ApplicationExitInfo.REASON_ANR }
            .maxByOrNull { it.timestamp } ?: return null
        val anr = info.reason == ApplicationExitInfo.REASON_ANR
        val jejak = buildString {
            append(info.description.orEmpty().ifEmpty { if (anr) "ANR" else "Native crash" })
            // ANR: dump thread berupa teks. Native (12+): tombstone protobuf, tak dibaca di sini.
            if (anr) {
                runCatching {
                    info.traceInputStream?.bufferedReader()?.use { r ->
                        val buf = CharArray(BATAS_JEJAK)
                        val n = r.read(buf)
                        if (n > 0) append("\n\n").append(buf, 0, n)
                    }
                }
            }
        }
        return CatatanCrash(if (anr) "anr" else "native", info.processName, info.timestamp, jejak, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE.toLong())
    }

    companion object {
        const val FOLDER = "laporan"
        const val BERKAS_CRASH = "crash.json"
        private const val PREF = "laporan"
        private const val PREF_KELUAR = "keluar_dicek"
        const val BATAS_JEJAK = 32_000
        private const val UMUR_CRASH_MS = 7L * 24 * 3_600_000
        private const val UMUR_ANTRE_MS = 30L * 24 * 3_600_000

        private const val AKAR = "storage|sdcard|mnt/media_rw|mnt/user"
        private val POLA_URI = Regex("""\b(content|file)://[^\s)'"\]]+""")
        private val POLA_JALUR_PDF = Regex("""/($AKAR)/[^\n]*?\.pdf\b""", RegexOption.IGNORE_CASE)
        private val POLA_JALUR = Regex("""/($AKAR)/[^\s)'"\]]+""")

        // Nama PDF boleh berspasi: semua teks sejak pembatas terakhir di baris itu sampai ".pdf".
        private val POLA_PDF = Regex("""[^\s/\\()\[\]'":][^\n/\\()\[\]'":]*\.pdf\b""", RegexOption.IGNORE_CASE)

        /** Alamat berkas, URI dokumen, dan nama PDF dalam jejak galat diganti "…" sebelum dikirim. */
        fun bersihkan(jejak: String): String = jejak
            .replace(POLA_URI) { "${it.groupValues[1]}://…" }
            .replace(POLA_JALUR_PDF) { "/${it.groupValues[1]}/….pdf" }
            .replace(POLA_JALUR) { "/${it.groupValues[1]}/…" }
            .replace(POLA_PDF, "….pdf")

        fun keJson(c: CatatanCrash): String = JSONObject()
            .put("sebab", c.sebab)
            .put("proses", c.proses)
            .put("waktu", c.waktu)
            .put("jejak", c.jejak)
            .put("versi", c.versi)
            .put("kode", c.kode)
            .toString()

        fun dariJson(teks: String): CatatanCrash? = runCatching {
            val o = JSONObject(teks)
            CatatanCrash(
                sebab = o.getString("sebab"),
                proses = o.optString("proses"),
                waktu = o.getLong("waktu"),
                jejak = o.getString("jejak"),
                versi = o.optString("versi"),
                kode = o.optLong("kode"),
            )
        }.getOrNull()
    }
}

/**
 * Mencatat crash Java ke berkas sebelum proses mati, lalu meneruskan ke penangan bawaan (dialog
 * "keeps stopping" dan laporan Play tetap jalan). Dipasang di LarkApp untuk proses utama dan :terjemah;
 * proses mesin terisolasi tak bisa menulis berkas, jadi tak tercatat di sini.
 */
object PencatatCrash {
    fun pasang(app: Application) {
        val lama = Thread.getDefaultUncaughtExceptionHandler()
        val berkas = File(File(app.filesDir, Pelapor.FOLDER), Pelapor.BERKAS_CRASH)
        val proses = Application.getProcessName()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                val jejak = "Thread: ${t.name}\n${e.stackTraceToString()}".take(Pelapor.BATAS_JEJAK)
                berkas.parentFile?.mkdirs()
                berkas.writeText(
                    Pelapor.keJson(
                        CatatanCrash("java", proses, System.currentTimeMillis(), jejak, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE.toLong()),
                    ),
                )
            } catch (_: Throwable) {
            }
            lama?.uncaughtException(t, e)
        }
    }
}
