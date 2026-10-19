package com.larkpdf.app.data.ttd

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.larkpdf.app.data.Keluaran
import com.larkpdf.app.data.TandaTangan
import com.larkpdf.engine.Kotak
import com.larkpdf.engine.LarkEngine
import com.larkpdf.engine.TtdPdf
import com.larkpdf.engine.bukaBerkas
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.cert.CertPathValidator
import java.security.cert.CertificateFactory
import java.security.cert.PKIXParameters
import java.security.cert.X509Certificate
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlin.math.abs

/**
 * Tanda tangan digital PAdES. Mesin (proses terisolasi) menyalin PDF dan menambahkan
 * pembaruan inkremental dengan tempat CMS kosong; app mengisi CMS dengan kunci dari
 * Android Keystore/KeyChain. Berkas asli tak diubah; hasilnya PDF baru.
 */
class TandaTanganDigital(private val context: Context, private val engine: LarkEngine, val identitas: KelolaIdentitas) {

    /**
     * [kotak] = pecahan halaman (dari kiri-atas); [ukuranHalaman] = (lebar, tinggi) halaman
     * di layar dalam poin. [label] = baris pertama tampilan; [coretan] = tanda tangan tersimpan
     * yang ikut tampil (bila dipilih). Melempar GalatMesin(SANDI) untuk PDF berpassword.
     */
    suspend fun tandatangani(
        sumber: String,
        halaman: Int,
        kotak: Kotak,
        ukuranHalaman: Pair<Float, Float>,
        id: Identitas,
        coretan: TandaTangan?,
        label: String,
        namaBerkas: String,
    ): Uri {
        val (kunci, rantai) = identitas.kunci(id)
        val nama = KelolaIdentitas.namaUmum(rantai.first().subjectX500Principal)
        val sekarang = Date()
        val lebar = (kotak.x1 - kotak.x0) * ukuranHalaman.first
        val tinggi = (kotak.y1 - kotak.y0) * ukuranHalaman.second
        // Waktu menurut bahasa app bila aksaranya termuat Helvetica (WinAnsi); selain itu format Inggris.
        // Spasi sempit (U+202F, mis. "10:05 AM" di ICU baru) tak ada di WinAnsi: jadi spasi biasa.
        fun waktu(locale: Locale) = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale).format(sekarang)
            .replace(' ', ' ').replace(' ', ' ')
        val waktuTampil = waktu(Locale.getDefault()).takeIf(Tampilan::bisaDitulis) ?: waktu(Locale.US)
        val tampilan = if (coretan == null) {
            Tampilan.buat(lebar, tinggi, label, nama, waktuTampil, null, 0f)
        } else {
            Tampilan.buat(lebar, tinggi, label, nama, waktuTampil, coretan.garis, coretan.rasio, coretan.isi, coretan.warna)
        }
        val folder = File(context.cacheDir, "ttd").apply { mkdirs() }
        val sementara = File(folder, UUID.randomUUID().toString() + ".pdf")
        try {
            var ruang = RUANG_AWAL
            while (true) {
                // PFD di sisi app tetap terbuka setelah dikirim lewat binder: tutup sendiri.
                val (awal, akhir) = bukaSumber(sumber).use { m ->
                    buka(sementara).use { k ->
                        engine.siapkanTtd(m, k, halaman, kotak, nama, tanggalPdf(sekarang), tampilan, lebar, tinggi, ruang)
                    }
                }
                try {
                    withContext(Dispatchers.IO) { Pengisi.isi(sementara, awal, akhir, kunci, rantai) }
                    break
                } catch (e: Pengisi.RuangKurang) {
                    // Rantai sertifikat panjang: siapkan ulang dengan tempat lebih besar.
                    if (ruang >= RUANG_MAKS) throw e
                    ruang *= 4
                }
            }
            // Hasil harus tetap terbuka oleh mesin sebelum diserahkan.
            engine.buka(Uri.fromFile(sementara), null).tutup()
            return Keluaran.tulis(context, namaBerkas) { pfd ->
                sementara.inputStream().use { masuk -> ParcelFileDescriptor.AutoCloseOutputStream(pfd.dup()).use { masuk.copyTo(it) } }
            }
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { sementara.delete() }
        }
    }

    /**
     * Periksa tanda tangan [daftar] (dari mesin) pada berkas [uri]. Kepercayaan penerbit:
     * rantai sampai CA tepercaya perangkat (sistem + yang dipasang pengguna), tanpa cek pencabutan.
     */
    suspend fun periksa(uri: String, daftar: List<TtdPdf>): List<HasilTtd> = withContext(Dispatchers.IO) {
        if (daftar.isEmpty()) return@withContext emptyList()
        bukaSumber(uri).use { pfd ->
            FileInputStream(pfd.fileDescriptor).channel.use { kanal ->
                val berkas = BerkasAcak(kanal.size()) { pos, buf, mulai, n -> kanal.read(ByteBuffer.wrap(buf, mulai, n), pos) }
                daftar.map { PemeriksaTtd.periksa(it, berkas, ::percaya) }
            }
        }
    }

    private fun percaya(semua: List<X509Certificate>, penanda: X509Certificate, saat: Date): Boolean {
        val ca = KeyStore.getInstance("AndroidCAStore").apply { load(null) }
        // Jalur: penanda → perantara (urut penerbit), tanpa akar yang menandatangani dirinya sendiri.
        val jalur = mutableListOf(penanda)
        while (jalur.size < 10) {
            val kini = jalur.last()
            val induk = semua.firstOrNull { c ->
                c !in jalur && c.subjectX500Principal == kini.issuerX500Principal && c.subjectX500Principal != c.issuerX500Principal
            } ?: break
            jalur += induk
        }
        val param = PKIXParameters(ca).apply {
            isRevocationEnabled = false
            date = saat
        }
        CertPathValidator.getInstance("PKIX").validate(CertificateFactory.getInstance("X.509").generateCertPath(jalur), param)
        return true
    }

    // Pabrik PFD: pemanggil menutupnya dengan use {}.
    private suspend fun bukaSumber(uri: String): ParcelFileDescriptor = withContext(Dispatchers.IO) {
        context.contentResolver.bukaBerkas(Uri.parse(uri))
    }

    private suspend fun buka(berkas: File): ParcelFileDescriptor = withContext(Dispatchers.IO) {
        ParcelFileDescriptor.open(berkas, ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE or ParcelFileDescriptor.MODE_WRITE_ONLY)
    }

    companion object {
        private const val RUANG_AWAL = 16 * 1024
        private const val RUANG_MAKS = 256 * 1024

        /** Tanggal PDF: D:YYYYMMDDHHmmSS+HH'mm' (zona waktu perangkat). */
        fun tanggalPdf(t: Date, zona: TimeZone = TimeZone.getDefault()): String {
            val f = SimpleDateFormat("yyyyMMddHHmmss", Locale.ROOT).apply { timeZone = zona }
            val geser = zona.getOffset(t.time) / 60000
            val tanda = if (geser >= 0) '+' else '-'
            return String.format(Locale.ROOT, "D:%s%c%02d'%02d'", f.format(t), tanda, abs(geser) / 60, abs(geser) % 60)
        }
    }
}
