package com.larkpdf.app.data.banding

import android.content.Context
import android.net.Uri
import com.larkpdf.app.data.Brankas
import com.larkpdf.app.data.InfoBerkas
import com.larkpdf.app.data.Keluaran
import com.larkpdf.engine.Dokumen
import com.larkpdf.engine.IsiBanding
import com.larkpdf.engine.LarkEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** Tahap Bandingkan untuk tampilan kemajuan. */
sealed interface TahapBanding {
    data class Baca(val ke: Int, val jumlah: Int) : TahapBanding
    data object Cocokkan : TahapBanding
}

data class BerkasBanding(val uri: String, val nama: String)

/** Satu sesi Bandingkan: kedua dokumen tetap terbuka (untuk ditinjau) beserta hasilnya. */
class SesiBanding(
    val lama: BerkasBanding,
    val baru: BerkasBanding,
    val dokLama: Dokumen,
    val dokBaru: Dokumen,
    val hasil: HasilBanding,
)

/** Teks catatan di PDF bertanda (dari sumber daya, sesuai bahasa app). */
class TeksBertanda(
    val dihapus: (String) -> String,
    val sebelumnya: (String) -> String,
    val format: (Perubahan) -> String,
    val gambar: (JenisGambar) -> String,
)

/**
 * Bandingkan dua PDF di perangkat. Isi tiap dokumen dibaca proses mesinnya sendiri (lama di
 * mesin app, baru di mesin ketiga) supaya berjalan paralel, lalu dicocokkan ([Banding]).
 * Dokumen tak pernah keluar dari perangkat; berkas asli tak diubah.
 */
class Pembanding(
    private val context: Context,
    private val engineLama: LarkEngine,
    private val engineBaru: LarkEngine,
    private val brankas: Brankas,
) {
    /** PDF yang dipilih di layar Bandingkan (bertahan saat pindah tab). */
    val lama = MutableStateFlow<String?>(null)
    val baru = MutableStateFlow<String?>(null)

    /** Saringan daftar hasil (null = semua) dan tampil/sembunyi perubahan kepala/kaki halaman. */
    val saring = MutableStateFlow<Jenis?>(null)
    val tampilTepi = MutableStateFlow(false)

    private val _sesi = MutableStateFlow<SesiBanding?>(null)
    val sesi: StateFlow<SesiBanding?> = _sesi.asStateFlow()

    suspend fun bandingkan(uriLama: String, uriBaru: String, tahap: (TahapBanding) -> Unit): SesiBanding = coroutineScope {
        tutup()
        val dA = engineLama.buka(Uri.parse(uriLama), sandi(uriLama))
        val dB = try {
            engineBaru.buka(Uri.parse(uriBaru), sandi(uriBaru))
        } catch (e: Throwable) {
            withContext(NonCancellable) { dA.tutup() }
            throw e
        }
        try {
            val jumlah = dA.jumlahHalaman + dB.jumlahHalaman
            var dibaca = 0
            val lapor = { tahap(TahapBanding.Baca(++dibaca, jumlah)) }
            val isiA = async { baca(dA, lapor) }
            val isiB = async { baca(dB, lapor) }
            val a = isiA.await()
            val b = isiB.await()
            tahap(TahapBanding.Cocokkan)
            val hasil = withContext(Dispatchers.Default) { Banding.hitung(a, b) }
            val namaA = withContext(Dispatchers.IO) { InfoBerkas.dari(context, Uri.parse(uriLama)).nama }
            val namaB = withContext(Dispatchers.IO) { InfoBerkas.dari(context, Uri.parse(uriBaru)).nama }
            saring.value = null
            tampilTepi.value = false
            SesiBanding(BerkasBanding(uriLama, namaA), BerkasBanding(uriBaru, namaB), dA, dB, hasil).also { _sesi.value = it }
        } catch (e: Throwable) {
            withContext(NonCancellable) {
                dA.tutup()
                dB.tutup()
            }
            throw e
        }
    }

    /** Lepas dokumen sesi sekarang dari proses mesin. */
    suspend fun tutup() {
        _sesi.value?.let { tutup(it) }
    }

    /** Lepas [s] bila masih sesi sekarang (sesi yang lebih baru tak ikut tertutup). */
    suspend fun tutup(s: SesiBanding) {
        if (_sesi.value !== s) return
        _sesi.value = null
        withContext(NonCancellable) {
            s.dokLama.tutup()
            s.dokBaru.tutup()
        }
    }

    private suspend fun baca(d: Dokumen, lapor: () -> Unit): IsiDokumen {
        val ukuran = d.ukuranSemua()
        val isi = ArrayList<IsiBanding?>(ukuran.size)
        for (h in ukuran.indices) {
            isi += d.isiBanding(h)
            lapor()
        }
        return withContext(Dispatchers.Default) { IsiDokumen.dari(isi, ukuran) }
    }

    private suspend fun sandi(uri: String): String? = withContext(Dispatchers.IO) { brankas.ambil(uri) }

    /**
     * Salinan PDF baru dengan tanda perubahan: stabilo di teks yang ditambah/diubah/berubah format,
     * catatan berisi teks yang dihapus atau teks sebelumnya. Disimpan di Download/Lark PDF.
     */
    suspend fun simpanBertanda(s: SesiBanding, nama: String, teks: TeksBertanda): Uri {
        val d = engineBaru.buka(Uri.parse(s.baru.uri), sandi(s.baru.uri))
        try {
            val h = s.hasil
            for ((i, p) in h.perubahan.withIndex()) {
                if (p.tepi) continue
                val id = "lark-banding-$i"
                val baru = p.baru ?: continue
                val catatanDi = baru.fokus
                val fx = (catatanDi.x1 + 0.01f).coerceAtMost(0.95f)
                val fy = catatanDi.y0
                when (p.jenis) {
                    Jenis.TAMBAH -> stabilo(d, baru, WARNA_TAMBAH, id)
                    Jenis.UBAH -> {
                        stabilo(d, baru, WARNA_UBAH, id)
                        d.tambahCatatan(baru.halaman, fx, fy, teks.sebelumnya(h.teksLama(p, MAKS_CATATAN)), CATATAN_UBAH, "$id-c")
                    }
                    Jenis.HAPUS -> d.tambahCatatan(baru.halaman, fx, fy, teks.dihapus(h.teksLama(p, MAKS_CATATAN)), CATATAN_HAPUS, id)
                    Jenis.FORMAT -> {
                        stabilo(d, baru, WARNA_FORMAT, id)
                        d.tambahCatatan(baru.halaman, fx, fy, teks.format(p), CATATAN_FORMAT, "$id-c")
                    }
                    Jenis.GAMBAR -> d.tambahCatatan(baru.halaman, fx, fy, teks.gambar(p.gambar ?: JenisGambar.GANTI), CATATAN_GAMBAR, id)
                }
            }
            return Keluaran.tulis(context, nama) { d.simpan(it, inkremental = false) }
        } finally {
            withContext(NonCancellable) { d.tutup() }
        }
    }

    private suspend fun stabilo(d: Dokumen, t: Tempat, warna: Int, id: String) {
        if (t.sisip) return
        for ((h, k) in t.sorot) d.tambahStabilo(h, k, warna, "$id-$h")
    }

    private companion object {
        const val MAKS_CATATAN = 600
        const val WARNA_TAMBAH = 0xFFA5EEA0.toInt()
        const val WARNA_UBAH = 0xFFFFC58F.toInt()
        const val WARNA_FORMAT = 0xFF9DD5FF.toInt()
        const val CATATAN_HAPUS = 0xFFF0475A.toInt()
        const val CATATAN_UBAH = 0xFFFF8C42.toInt()
        const val CATATAN_FORMAT = 0xFF4C9AFF.toInt()
        const val CATATAN_GAMBAR = 0xFFA97CF8.toInt()
    }
}
