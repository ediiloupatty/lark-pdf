package com.larkpdf.engine

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.SharedMemory
import android.util.Log

/**
 * Proses mesin terisolasi (android:isolatedProcess). PDF jahat yang merusak
 * PDFium hanya mematikan proses ini, bukan app. Tiga subkelas di bawah = tiga
 * proses terpisah, karena PDFium tak bisa dipakai paralel dalam satu proses.
 *
 * App hanya memegang id dokumen; pegangan native tak pernah keluar dari proses ini.
 */
abstract class MesinService : Service() {
    private val kunci = Any()

    // qpdf tak menyentuh PDFium: antre sendiri, jadi render tetap jalan selama kompres.
    private val kunciQpdf = Any()
    private val dokumen = HashMap<Long, Long>()
    private var idBerikut = 1L

    override fun onCreate() {
        super.onCreate()
        NativeMesin.mulai()
    }

    override fun onBind(intent: Intent): IBinder = pengikat

    override fun onDestroy() {
        synchronized(kunci) {
            dokumen.values.forEach(NativeMesin::tutup)
            dokumen.clear()
        }
        super.onDestroy()
    }

    private fun pegangan(dok: Long): Long? = dokumen[dok]

    private val pengikat = object : IMesin.Stub() {
        override fun buka(berkas: ParcelFileDescriptor, sandi: ByteArray?): Long = synchronized(kunci) {
            val galat = IntArray(1)
            val pegangan = NativeMesin.buka(berkas.detachFd(), sandi, galat)
            sandi?.fill(0)
            if (pegangan == 0L) {
                Log.w("LarkMesin", "buka: ${Galat.dari(galat[0].toLong())} (kode ${galat[0]})")
                -galat[0].toLong().coerceAtLeast(1)
            } else {
                val id = idBerikut++
                dokumen[id] = pegangan
                id
            }
        }

        override fun jumlahHalaman(dok: Long): Int = synchronized(kunci) {
            val p = pegangan(dok) ?: return -Galat.DOKUMEN_TAK_ADA.kode
            NativeMesin.jumlahHalaman(p)
        }

        override fun ukuranHalaman(dok: Long, halaman: Int): FloatArray? = synchronized(kunci) {
            val p = pegangan(dok) ?: return null
            NativeMesin.ukuranHalaman(p, halaman)
        }

        override fun ukuranSemua(dok: Long): FloatArray? = synchronized(kunci) {
            val p = pegangan(dok) ?: return null
            val jumlah = NativeMesin.jumlahHalaman(p)
            val hasil = FloatArray(jumlah * 2)
            for (i in 0 until jumlah) {
                val u = NativeMesin.ukuranHalaman(p, i) ?: floatArrayOf(612f, 792f)
                hasil[i * 2] = u[0]
                hasil[i * 2 + 1] = u[1]
            }
            hasil
        }

        override fun render(
            dok: Long,
            halaman: Int,
            kanvas: SharedMemory,
            lebar: Int,
            tinggi: Int,
            x: Int,
            y: Int,
            lebarHalaman: Int,
            tinggiHalaman: Int,
            flags: Int,
        ): Int = synchronized(kunci) {
            try {
                val p = pegangan(dok) ?: return -Galat.DOKUMEN_TAK_ADA.kode
                val buffer = kanvas.mapReadWrite()
                try {
                    NativeMesin.render(p, halaman, buffer, lebar, tinggi, x, y, lebarHalaman, tinggiHalaman, flags)
                } finally {
                    SharedMemory.unmap(buffer)
                }
            } finally {
                kanvas.close()
            }
        }

        override fun cari(dok: Long, halaman: Int, kueri: String?): FloatArray = synchronized(kunci) {
            val p = pegangan(dok) ?: return FloatArray(0)
            if (kueri.isNullOrEmpty()) FloatArray(0) else NativeMesin.cari(p, halaman, kueri)
        }

        override fun karakterDi(dok: Long, halaman: Int, fx: Float, fy: Float): Int = synchronized(kunci) {
            val p = pegangan(dok) ?: return -1
            NativeMesin.karakterDi(p, halaman, fx, fy)
        }

        override fun kotakTeks(dok: Long, halaman: Int, awal: Int, jumlah: Int): FloatArray = synchronized(kunci) {
            val p = pegangan(dok) ?: return FloatArray(0)
            NativeMesin.kotakTeks(p, halaman, awal, jumlah)
        }

        override fun teks(dok: Long, halaman: Int, awal: Int, jumlah: Int): String = synchronized(kunci) {
            val p = pegangan(dok) ?: return ""
            NativeMesin.teks(p, halaman, awal, jumlah)
        }

        override fun daftarIsi(dok: Long): Array<String> = synchronized(kunci) {
            val p = pegangan(dok) ?: return emptyArray()
            NativeMesin.daftarIsi(p)
        }

        override fun tautan(dok: Long, halaman: Int): Array<String> = synchronized(kunci) {
            val p = pegangan(dok) ?: return emptyArray()
            NativeMesin.tautan(p, halaman)
        }

        override fun info(dok: Long): Array<String> = synchronized(kunci) {
            val p = pegangan(dok) ?: return emptyArray()
            NativeMesin.info(p)
        }

        override fun izin(dok: Long): Int = synchronized(kunci) {
            val p = pegangan(dok) ?: return -1
            NativeMesin.izin(p)
        }

        override fun arah(dok: Long): Int = synchronized(kunci) {
            val p = pegangan(dok) ?: return 0
            NativeMesin.arah(p)
        }

        override fun susun(dok: LongArray, daftar: IntArray, keluar: ParcelFileDescriptor): Int = synchronized(kunci) {
            try {
                val p = LongArray(dok.size) { pegangan(dok[it]) ?: return -Galat.DOKUMEN_TAK_ADA.kode }
                NativeMesin.susun(p, daftar, keluar.fd)
            } finally {
                keluar.close()
            }
        }

        override fun dariGambar(gambar: Array<ParcelFileDescriptor>, ukuran: FloatArray, keluar: ParcelFileDescriptor): Int = synchronized(kunci) {
            try {
                NativeMesin.dariGambar(IntArray(gambar.size) { gambar[it].fd }, ukuran, keluar.fd)
            } finally {
                gambar.forEach { runCatching { it.close() } }
                keluar.close()
            }
        }

        override fun tambahAnotasi(
            dok: Long,
            halaman: Int,
            jenis: Int,
            data: FloatArray?,
            warna: Int,
            tebal: Float,
            teks: String?,
            nama: String?,
        ): Boolean = synchronized(kunci) {
            val p = pegangan(dok) ?: return false
            if (data == null || nama.isNullOrEmpty()) return false
            NativeMesin.tambahAnotasi(p, halaman, jenis, data, warna, tebal, teks, nama)
        }

        override fun hapusAnotasi(dok: Long, halaman: Int, nama: String?): Boolean = synchronized(kunci) {
            val p = pegangan(dok) ?: return false
            if (nama.isNullOrEmpty()) false else NativeMesin.hapusAnotasi(p, halaman, nama)
        }

        override fun sembunyikanAnotasiDi(dok: Long, halaman: Int, fx: Float, fy: Float, radius: Float, namaBaru: String?): String? = synchronized(kunci) {
            val p = pegangan(dok) ?: return null
            if (namaBaru.isNullOrEmpty()) null else NativeMesin.sembunyikanAnotasiDi(p, halaman, fx, fy, radius, namaBaru)
        }

        override fun sembunyikanAnotasi(dok: Long, halaman: Int, indeks: Int, namaBaru: String?): String? = synchronized(kunci) {
            val p = pegangan(dok) ?: return null
            if (namaBaru.isNullOrEmpty()) null else NativeMesin.sembunyikanAnotasi(p, halaman, indeks, namaBaru)
        }

        override fun aturBenderaAnotasi(dok: Long, halaman: Int, nama: String?, bendera: Int): Boolean = synchronized(kunci) {
            val p = pegangan(dok) ?: return false
            if (nama.isNullOrEmpty()) false else NativeMesin.aturBenderaAnotasi(p, halaman, nama, bendera)
        }

        override fun catatan(dok: Long, halaman: Int): Array<String> = synchronized(kunci) {
            val p = pegangan(dok) ?: return emptyArray()
            NativeMesin.catatan(p, halaman)
        }

        override fun ubahCatatan(dok: Long, halaman: Int, indeks: Int, teks: String?): Boolean = synchronized(kunci) {
            val p = pegangan(dok) ?: return false
            NativeMesin.ubahCatatan(p, halaman, indeks, teks.orEmpty())
        }

        override fun simpan(dok: Long, keluar: ParcelFileDescriptor, inkremental: Boolean): Boolean = synchronized(kunci) {
            try {
                val p = pegangan(dok) ?: return false
                NativeMesin.simpan(p, keluar.fd, inkremental)
            } finally {
                keluar.close()
            }
        }

        override fun tambahTeksTersembunyi(dok: Long, halaman: Int, kotak: FloatArray?, kata: Array<String>?): Int = synchronized(kunci) {
            val p = pegangan(dok) ?: return 0
            if (kotak == null || kata == null) 0 else NativeMesin.tambahTeksTersembunyi(p, halaman, kotak, kata)
        }

        override fun isian(dok: Long, halaman: Int): Array<String> = synchronized(kunci) {
            val p = pegangan(dok) ?: return emptyArray()
            NativeMesin.isian(p, halaman)
        }

        override fun isiTeks(dok: Long, halaman: Int, indeks: Int, teks: String?): Boolean = synchronized(kunci) {
            val p = pegangan(dok) ?: return false
            NativeMesin.isiTeks(p, halaman, indeks, teks.orEmpty())
        }

        override fun ketukIsian(dok: Long, halaman: Int, indeks: Int): Boolean = synchronized(kunci) {
            val p = pegangan(dok) ?: return false
            NativeMesin.ketukIsian(p, halaman, indeks)
        }

        override fun pilihOpsi(dok: Long, halaman: Int, indeks: Int, opsi: IntArray?): Boolean = synchronized(kunci) {
            val p = pegangan(dok) ?: return false
            NativeMesin.pilihOpsi(p, halaman, indeks, opsi ?: IntArray(0))
        }

        override fun periksaSandi(masuk: ParcelFileDescriptor, sandi: ByteArray?): Int = synchronized(kunciQpdf) {
            try {
                NativeMesin.periksaSandi(masuk.fd, sandi)
            } finally {
                sandi?.fill(0)
                masuk.close()
            }
        }

        override fun kompres(masuk: ParcelFileDescriptor, sandi: ByteArray?, keluar: ParcelFileDescriptor, tingkat: Int): Int = synchronized(kunciQpdf) {
            try {
                NativeMesin.kompres(masuk.fd, sandi, keluar.fd, tingkat)
            } finally {
                sandi?.fill(0)
                masuk.close()
                keluar.close()
            }
        }

        override fun kunci(
            masuk: ParcelFileDescriptor,
            sandiLama: ByteArray?,
            keluar: ParcelFileDescriptor,
            sandiBaru: ByteArray,
            sandiPemilik: ByteArray?,
            izin: Int,
        ): Int =
            synchronized(kunciQpdf) {
                try {
                    NativeMesin.kunci(masuk.fd, sandiLama, keluar.fd, sandiBaru, sandiPemilik, izin)
                } finally {
                    sandiLama?.fill(0)
                    sandiBaru.fill(0)
                    sandiPemilik?.fill(0)
                    masuk.close()
                    keluar.close()
                }
            }

        override fun hapusSandi(masuk: ParcelFileDescriptor, sandi: ByteArray?, keluar: ParcelFileDescriptor): Int = synchronized(kunciQpdf) {
            try {
                NativeMesin.hapusSandi(masuk.fd, sandi, keluar.fd)
            } finally {
                sandi?.fill(0)
                masuk.close()
                keluar.close()
            }
        }

        override fun redaksi(dok: Long, halaman: Int, kotak: FloatArray?, rata: Boolean): IntArray? = synchronized(kunci) {
            val p = pegangan(dok) ?: return null
            if (kotak == null) null else NativeMesin.redaksi(p, halaman, kotak, rata)
        }

        override fun sisaRedaksi(dok: Long, halaman: Int, kotak: FloatArray?): Int = synchronized(kunci) {
            val p = pegangan(dok) ?: return -Galat.DOKUMEN_TAK_ADA.kode
            if (kotak == null) 0 else NativeMesin.sisaRedaksi(p, halaman, kotak)
        }

        override fun simpanBersih(dok: Long, keluar: ParcelFileDescriptor): Boolean = synchronized(kunci) {
            try {
                val p = pegangan(dok) ?: return false
                NativeMesin.simpanBersih(p, keluar.fd)
            } finally {
                keluar.close()
            }
        }

        override fun rapikanRedaksi(masuk: ParcelFileDescriptor, keluar: ParcelFileDescriptor): Int = synchronized(kunciQpdf) {
            try {
                NativeMesin.rapikanRedaksi(masuk.fd, keluar.fd)
            } finally {
                masuk.close()
                keluar.close()
            }
        }

        override fun daftarTtd(dok: Long): Array<String> = synchronized(kunci) {
            val p = pegangan(dok) ?: return emptyArray()
            NativeMesin.daftarTtd(p)
        }

        override fun strukturHalaman(dok: Long, halaman: Int): Array<String>? = synchronized(kunci) {
            val p = pegangan(dok) ?: return null
            NativeMesin.strukturHalaman(p, halaman)
        }

        override fun isiBanding(dok: Long, halaman: Int, mulai: Int): Array<String>? = synchronized(kunci) {
            val p = pegangan(dok) ?: return null
            NativeMesin.isiBanding(p, halaman, mulai)
        }

        override fun gambarObjek(dok: Long, halaman: Int, indeks: Int, kanvas: SharedMemory, lebar: Int, tinggi: Int): Boolean = synchronized(kunci) {
            try {
                val p = pegangan(dok) ?: return false
                val buffer = kanvas.mapReadWrite()
                try {
                    NativeMesin.gambarObjek(p, halaman, indeks, buffer, lebar, tinggi)
                } finally {
                    SharedMemory.unmap(buffer)
                }
            } finally {
                kanvas.close()
            }
        }

        override fun potonganTeks(dok: Long, halaman: Int, fx: Float, fy: Float): String? = synchronized(kunci) {
            val p = pegangan(dok) ?: return null
            NativeMesin.potonganTeks(p, halaman, fx, fy)
        }

        override fun suntingTeks(dok: Long, halaman: Int, huruf: IntArray?, lama: String?, baru: String?): IntArray? = synchronized(kunci) {
            val p = pegangan(dok) ?: return null
            if (huruf == null || lama == null || baru == null) return null
            NativeMesin.suntingTeks(p, halaman, huruf, lama, baru)
        }

        override fun tambahTeks(dok: Long, halaman: Int, fx: Float, fy: Float, teks: String?): IntArray? = synchronized(kunci) {
            val p = pegangan(dok) ?: return null
            if (teks.isNullOrBlank()) return null
            NativeMesin.tambahTeks(p, halaman, fx, fy, teks)
        }

        override fun urungSunting(dok: Long, id: Int): Boolean = synchronized(kunci) {
            val p = pegangan(dok) ?: return false
            NativeMesin.urungSunting(p, id)
        }

        override fun ulangSunting(dok: Long, id: Int): Boolean = synchronized(kunci) {
            val p = pegangan(dok) ?: return false
            NativeMesin.ulangSunting(p, id)
        }

        override fun daftarGambar(dok: Long, halaman: Int): Array<String>? = synchronized(kunci) {
            val p = pegangan(dok) ?: return null
            NativeMesin.daftarGambar(p, halaman)
        }

        override fun ubahGambar(
            dok: Long,
            halaman: Int,
            jenis: Int,
            indeks: Int,
            lama: FloatArray?,
            baru: FloatArray?,
            jpeg: ParcelFileDescriptor?,
            piksel: SharedMemory?,
            lebar: Int,
            tinggi: Int,
        ): IntArray? = synchronized(kunci) {
            try {
                val p = pegangan(dok) ?: return null
                val buffer = piksel?.mapReadOnly()
                try {
                    NativeMesin.ubahGambar(p, halaman, jenis, indeks, lama, baru, jpeg?.fd ?: -1, buffer, lebar, tinggi)
                } finally {
                    buffer?.let(SharedMemory::unmap)
                }
            } finally {
                runCatching { jpeg?.close() }
                piksel?.close()
            }
        }

        override fun pikselGambar(dok: Long, halaman: Int, indeks: Int, kanvas: SharedMemory, lebar: Int, tinggi: Int): Boolean = synchronized(kunci) {
            try {
                val p = pegangan(dok) ?: return false
                val buffer = kanvas.mapReadWrite()
                try {
                    NativeMesin.pikselGambar(p, halaman, indeks, buffer, lebar, tinggi)
                } finally {
                    SharedMemory.unmap(buffer)
                }
            } finally {
                kanvas.close()
            }
        }

        override fun jpegGambar(dok: Long, halaman: Int, indeks: Int, keluar: ParcelFileDescriptor): Int = synchronized(kunci) {
            try {
                val p = pegangan(dok) ?: return -Galat.DOKUMEN_TAK_ADA.kode
                NativeMesin.jpegGambar(p, halaman, indeks, keluar.fd)
            } finally {
                keluar.close()
            }
        }

        override fun siapkanTtd(
            masuk: ParcelFileDescriptor,
            keluar: ParcelFileDescriptor,
            halaman: Int,
            kotak: FloatArray?,
            nama: ByteArray?,
            waktu: ByteArray?,
            tampilan: ByteArray?,
            lebar: Float,
            tinggi: Float,
            ruang: Int,
        ): LongArray? = synchronized(kunciQpdf) {
            try {
                if (kotak == null || nama == null || waktu == null || tampilan == null) {
                    null
                } else {
                    NativeMesin.siapkanTtd(masuk.fd, keluar.fd, halaman, kotak, nama, waktu, tampilan, lebar, tinggi, ruang)
                }
            } finally {
                masuk.close()
                keluar.close()
            }
        }

        override fun tutup(dok: Long) = synchronized(kunci) {
            dokumen.remove(dok)?.let(NativeMesin::tutup)
            Unit
        }
    }
}

class Mesin1Service : MesinService()
class Mesin2Service : MesinService()
class Mesin3Service : MesinService()
