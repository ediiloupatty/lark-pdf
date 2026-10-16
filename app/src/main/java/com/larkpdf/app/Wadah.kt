package com.larkpdf.app

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.larkpdf.app.data.Brankas
import com.larkpdf.app.data.Donasi
import com.larkpdf.app.data.IndeksTeks
import com.larkpdf.app.data.KeWord
import com.larkpdf.app.data.RepoTerbaru
import com.larkpdf.app.data.Pengenal
import com.larkpdf.app.data.Penerjemah
import com.larkpdf.app.data.Peredaksi
import com.larkpdf.app.data.ttd.KelolaIdentitas
import com.larkpdf.app.data.ttd.TandaTanganDigital
import com.larkpdf.app.data.Penyusun
import com.larkpdf.app.data.SemuaPdf
import com.larkpdf.app.data.SimpananTtd
import com.larkpdf.app.data.Sampul
import com.larkpdf.app.data.Setelan
import com.larkpdf.app.data.banding.Pembanding
import com.larkpdf.app.data.SumberIndeks
import com.larkpdf.engine.LarkEngine
import com.larkpdf.engine.Mesin2Service
import com.larkpdf.engine.Mesin3Service
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Wadah dependensi app (DI manual, sama dengan Lark Audio). Dibuat malas: proses mesin tak pernah menyentuhnya. */
@OptIn(FlowPreview::class)
class Wadah(private val app: Context) {
    /** Lingkup seumur app untuk kerja yang tak boleh ikut batal saat layar ditutup (simpan posisi, tutup dokumen). */
    val lingkup = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val engine = LarkEngine(app)
    val setelan = Setelan(app)
    val terbaru = RepoTerbaru(app)
    val brankas = Brankas(app)
    val sampul = Sampul(app, engine, brankas)
    val semuaPdf = SemuaPdf(app)
    val penyusun = Penyusun(app, engine, brankas)
    val tandaTangan = SimpananTtd(app)
    val pengenal = Pengenal(app, penyusun)
    val keWord = KeWord(app, penyusun, pengenal)
    val peredaksi = Peredaksi(app, engine, brankas)
    val ttdDigital = TandaTanganDigital(app, engine, KelolaIdentitas(app))

    /** Terjemahan & pengenal bahasa: pustakanya baru dimuat saat pertama dipakai. */
    val penerjemah by lazy { Penerjemah() }

    /** Bandingkan: PDF baru dibaca proses mesin ketiga, paralel dengan yang lama di proses mesin app. */
    val pembanding by lazy { Pembanding(app, engine, LarkEngine(app, Mesin3Service::class.java), brankas) }

    /** Isi semua PDF untuk layar Cari, diambil lewat proses mesin kedua. */
    val indeks = IndeksTeks(app, LarkEngine(app, Mesin2Service::class.java), brankas)

    init {
        // Yang dibaca: Terbaru yang bisa dibuka lagi (terbaru dulu), lalu Semua PDF bila diizinkan.
        // Posisi baca ikut mengubah Terbaru tiap detik, jadi yang dibandingkan hanya daftar sumbernya.
        lingkup.launch {
            combine(terbaru.daftar, semuaPdf.daftar, brankas.versi) { t, s, v ->
                val hasil = LinkedHashMap<String, SumberIndeks>()
                t.filter { it.tetap }.forEach { hasil[it.uri] = SumberIndeks(it.uri, it.nama, null) }
                s.orEmpty().forEach { hasil.putIfAbsent(it.uri, SumberIndeks(it.uri, it.nama, it.namaFolder)) }
                hasil.values.toList() to v
            }
                .distinctUntilChanged()
                .debounce(1500)
                .collectLatest { indeks.perbarui(it.first) }
        }
    }

    /** Baru tersambung ke Play saat lembar Dukung dibuka. */
    val donasi by lazy { Donasi(app) }

    /** Sandi tak diingat lagi: sampul dan teks terindeks dokumen itu ikut dibuang. */
    fun lupakanSandi(uri: String) {
        brankas.lupa(uri)
        lingkup.launch(Dispatchers.IO) { sampul.hapus(uri) }
    }

    /** Hapus jejak: daftar Terbaru, Favorit, izin baca tersimpan, sampul, dan salinan sementara. */
    suspend fun hapusJejak() {
        val daftar = terbaru.daftar.value
        terbaru.hapusSemua()
        withContext(Dispatchers.IO) {
            daftar.filter { it.tetap }.forEach { entri ->
                runCatching { app.contentResolver.releasePersistableUriPermission(Uri.parse(entri.uri), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            }
            sampul.hapusSemua()
            brankas.lupaSemua()
            indeks.hapusSemua()
            File(app.cacheDir, "masuk").deleteRecursively()
            File(app.cacheDir, "bagikan").deleteRecursively()
        }
    }
}

class LarkApp : Application() {
    val wadah by lazy { Wadah(this) }
}
