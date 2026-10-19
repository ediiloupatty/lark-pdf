package com.larkpdf.app.data

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import com.larkpdf.engine.Galat
import com.larkpdf.engine.GalatMesin
import com.larkpdf.engine.IzinPdf
import com.larkpdf.engine.Kotak
import com.larkpdf.engine.LarkEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/** Hasil redaksi: PDF baru, huruf yang dihapus, dan halaman yang terpaksa diratakan jadi gambar. */
data class HasilRedaksiPdf(val uri: Uri, val huruf: Int, val diratakan: Int)

/**
 * Redaksi: isi di area terpilih dihapus dari berkas (bukan sekadar ditutup).
 * Berkas asli tak diubah; hasilnya PDF baru di Download/Lark PDF.
 *
 * Langkah: buka sumber → redaksi tiap halaman (Lark Engine) → simpan penuh tanpa
 * enkripsi → rapikan dengan qpdf (objek lama yang tak dirujuk tak ikut ditulis)
 * → buka ulang hasilnya dan pastikan tak ada huruf tersisa di area. Halaman yang
 * gagal diperiksa diulang dengan cara rata (dirender jadi gambar); bila masih
 * gagal, tak ada berkas yang dibuat.
 */
class Peredaksi(private val context: Context, private val engine: LarkEngine, private val brankas: Brankas) {

    suspend fun redaksi(uri: String, sandi: String?, area: Map<Int, List<Kotak>>, nama: String): HasilRedaksiPdf {
        val isi = area.filterValues { it.isNotEmpty() }
        if (isi.isEmpty()) throw GalatMesin(Galat.SIMPAN)
        val folder = File(context.cacheDir, "redaksi").apply { mkdirs() }
        val dasar = UUID.randomUUID().toString()
        val mentah = File(folder, "$dasar-1.pdf")
        val rapi = File(folder, "$dasar-2.pdf")
        val terkunci = File(folder, "$dasar-3.pdf")
        try {
            var rata = emptySet<Int>()
            while (true) {
                val (huruf, diratakan, izin) = tulis(uri, sandi, isi, rata, mentah)
                // PFD di sisi app tetap terbuka setelah dikirim lewat binder: tutup sendiri.
                buka(mentah, baca = true).use { m -> buka(rapi, baca = false).use { r -> engine.rapikanRedaksi(m, r) } }
                val gagal = periksa(rapi, isi)
                if (gagal.isEmpty()) {
                    // PDF berpassword tetap berpassword, larangan cetak/salin tetap berlaku: hasilnya dikunci
                    // lagi dengan password yang sama (pemilik baru yang acak bila ada larangan).
                    val akhir = if (sandi == null && !izin.terbatas) {
                        rapi
                    } else {
                        val pemilik = if (izin.terbatas) sandiAcak() else null
                        buka(rapi, baca = true).use { m ->
                            buka(terkunci, baca = false).use { k -> engine.kunci(m, null, k, sandi.orEmpty(), izin, pemilik) }
                        }
                        terkunci
                    }
                    val keluar = Keluaran.tulis(context, nama) { pfd ->
                        akhir.inputStream().use { masuk ->
                            ParcelFileDescriptor.AutoCloseOutputStream(pfd.dup()).use { masuk.copyTo(it) }
                        }
                    }
                    if (sandi != null && withContext(Dispatchers.IO) { brankas.ada(uri) }) {
                        withContext(Dispatchers.IO) { brankas.simpan(keluar.toString(), sandi) }
                    }
                    return HasilRedaksiPdf(keluar, huruf, diratakan)
                }
                Log.w(TAG, "huruf masih ada di area halaman $gagal")
                // Sudah diratakan tapi masih gagal: jangan pernah menyerahkan hasil yang bocor.
                if (gagal.all { it in rata }) throw GalatMesin(Galat.SIMPAN)
                rata = rata + gagal
            }
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                mentah.delete()
                rapi.delete()
                terkunci.delete()
            }
        }
    }

    /** Redaksi semua halaman di [area] lalu simpan penuh ke [tujuan]. (huruf dihapus, halaman diratakan, izin asli) */
    private suspend fun tulis(uri: String, sandi: String?, area: Map<Int, List<Kotak>>, rata: Set<Int>, tujuan: File): Triple<Int, Int, IzinPdf> {
        val d = engine.buka(Uri.parse(uri), sandi)
        try {
            val izin = d.izin()
            var huruf = 0
            var diratakan = 0
            for ((h, kotak) in area.toSortedMap()) {
                if (h !in 0 until d.jumlahHalaman) continue
                val r = d.redaksi(h, kotak, rata = h in rata) ?: throw GalatMesin(Galat.SIMPAN)
                huruf += r.huruf
                if (r.rata) diratakan++
            }
            buka(tujuan, baca = false).use { d.simpanBersih(it) }
            return Triple(huruf, diratakan, izin)
        } finally {
            withContext(NonCancellable) { d.tutup() }
        }
    }

    /** Halaman yang masih punya huruf di area pada berkas [hasil] yang dibuka ulang. */
    private suspend fun periksa(hasil: File, area: Map<Int, List<Kotak>>): Set<Int> {
        val d = engine.buka(Uri.fromFile(hasil), null)
        try {
            return area.filter { (h, kotak) -> h < d.jumlahHalaman && d.sisaRedaksi(h, kotak) != 0 }.keys
        } finally {
            withContext(NonCancellable) { d.tutup() }
        }
    }

    private suspend fun buka(berkas: File, baca: Boolean): ParcelFileDescriptor = withContext(Dispatchers.IO) {
        val mode = if (baca) {
            ParcelFileDescriptor.MODE_READ_ONLY
        } else {
            ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE or ParcelFileDescriptor.MODE_WRITE_ONLY
        }
        ParcelFileDescriptor.open(berkas, mode)
    }

    private companion object {
        const val TAG = "LarkRedaksi"
    }
}
