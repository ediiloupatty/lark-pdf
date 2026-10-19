package com.larkpdf.app.ui.pembaca

import android.content.Context
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import com.larkpdf.app.R

/**
 * Pintasan papan ketik di pembaca (keyboard fisik, Chromebook, tablet berpapan ketik), mengikuti
 * kebiasaan pembaca PDF di komputer. [navigasi] = tombol yang juga dipakai tombol/kolom yang sedang
 * difokus (Spasi, panah, …): hanya berlaku bila halaman sendiri yang difokus.
 */
enum class AksiTombol(val navigasi: Boolean = false) {
    LAYAR_BAWAH(true),
    LAYAR_ATAS(true),
    BAWAH(true),
    ATAS(true),
    KIRI(true),
    KANAN(true),
    AWAL(true),
    AKHIR(true),

    /** Delete/Backspace: hapus gambar terpilih (Edit gambar). */
    HAPUS(true),
    PERBESAR,
    PERKECIL,
    PAS_LEBAR,
    CARI,
    CARI_BERIKUT,
    CARI_SEBELUM,
    KE_HALAMAN,
    SIMPAN,
    CETAK,
    URUNG,
    ULANG,
    SALIN,
    PILIH_SEMUA,
    PENANDA,

    /** Kembali ke posisi sebelum lompat (tautan, daftar isi), seperti tombol kembali peramban. */
    KEMBALI_POSISI,
    LAYAR_PENUH,
    TUTUP,

    /** Daftar pintasan sistem (Ctrl + /). */
    DAFTAR_PINTASAN,
}

/** Tombol [kode] (KeyEvent.KEYCODE_*) dengan pengubahnya → aksi pembaca; null = bukan pintasan pembaca. */
fun aksiTombol(kode: Int, ctrl: Boolean, shift: Boolean, alt: Boolean): AksiTombol? {
    if (ctrl && !alt) {
        return when (kode) {
            KeyEvent.KEYCODE_EQUALS, KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_NUMPAD_ADD -> AksiTombol.PERBESAR
            KeyEvent.KEYCODE_MINUS, KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> AksiTombol.PERKECIL
            KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_NUMPAD_0 -> AksiTombol.PAS_LEBAR
            KeyEvent.KEYCODE_F -> AksiTombol.CARI
            KeyEvent.KEYCODE_G -> AksiTombol.KE_HALAMAN
            KeyEvent.KEYCODE_S -> AksiTombol.SIMPAN
            KeyEvent.KEYCODE_P -> AksiTombol.CETAK
            KeyEvent.KEYCODE_Z -> if (shift) AksiTombol.ULANG else AksiTombol.URUNG
            KeyEvent.KEYCODE_Y -> AksiTombol.ULANG
            KeyEvent.KEYCODE_C -> AksiTombol.SALIN
            KeyEvent.KEYCODE_A -> AksiTombol.PILIH_SEMUA
            KeyEvent.KEYCODE_D -> AksiTombol.PENANDA
            KeyEvent.KEYCODE_W -> AksiTombol.TUTUP
            KeyEvent.KEYCODE_SLASH -> AksiTombol.DAFTAR_PINTASAN
            KeyEvent.KEYCODE_MOVE_HOME -> AksiTombol.AWAL
            KeyEvent.KEYCODE_MOVE_END -> AksiTombol.AKHIR
            else -> null
        }
    }
    if (alt) return if (kode == KeyEvent.KEYCODE_DPAD_LEFT && !ctrl && !shift) AksiTombol.KEMBALI_POSISI else null
    return when (kode) {
        KeyEvent.KEYCODE_PAGE_DOWN -> AksiTombol.LAYAR_BAWAH
        KeyEvent.KEYCODE_PAGE_UP -> AksiTombol.LAYAR_ATAS
        KeyEvent.KEYCODE_SPACE -> if (shift) AksiTombol.LAYAR_ATAS else AksiTombol.LAYAR_BAWAH
        KeyEvent.KEYCODE_DPAD_DOWN -> AksiTombol.BAWAH
        KeyEvent.KEYCODE_DPAD_UP -> AksiTombol.ATAS
        KeyEvent.KEYCODE_DPAD_LEFT -> AksiTombol.KIRI
        KeyEvent.KEYCODE_DPAD_RIGHT -> AksiTombol.KANAN
        KeyEvent.KEYCODE_MOVE_HOME -> AksiTombol.AWAL
        KeyEvent.KEYCODE_MOVE_END -> AksiTombol.AKHIR
        KeyEvent.KEYCODE_FORWARD_DEL, KeyEvent.KEYCODE_DEL -> AksiTombol.HAPUS
        KeyEvent.KEYCODE_ZOOM_IN -> AksiTombol.PERBESAR
        KeyEvent.KEYCODE_ZOOM_OUT -> AksiTombol.PERKECIL
        KeyEvent.KEYCODE_F3 -> if (shift) AksiTombol.CARI_SEBELUM else AksiTombol.CARI_BERIKUT
        KeyEvent.KEYCODE_F11 -> AksiTombol.LAYAR_PENUH
        else -> null
    }
}

/** Tangga zoom papan ketik/roda: naik atau turun satu anak tangga dari [zoom]. */
fun zoomBerikut(zoom: Float, naik: Boolean): Float =
    if (naik) TANGGA_ZOOM.firstOrNull { it > zoom + 0.01f } ?: ZOOM_MAKS else TANGGA_ZOOM.lastOrNull { it < zoom - 0.01f } ?: 1f

private val TANGGA_ZOOM = floatArrayOf(1f, 1.25f, 1.5f, 2f, 2.5f, 3f, 4f, 5f)

/** Pembaca sedang tampil: daftar pintasan sistem (Meta + /) memuat pintasan pembaca. */
object PintasanPembaca {
    @Volatile
    var aktif = false

    /** Kelompok pintasan untuk Activity.onProvideKeyboardShortcuts. */
    fun kelompok(context: Context): KeyboardShortcutGroup {
        val ctrl = KeyEvent.META_CTRL_ON
        val daftar = listOf(
            Triple(R.string.banding_halaman_berikutnya, KeyEvent.KEYCODE_PAGE_DOWN, 0),
            Triple(R.string.banding_halaman_sebelumnya, KeyEvent.KEYCODE_PAGE_UP, 0),
            Triple(R.string.halaman_pertama, KeyEvent.KEYCODE_MOVE_HOME, 0),
            Triple(R.string.halaman_terakhir, KeyEvent.KEYCODE_MOVE_END, 0),
            Triple(R.string.ke_halaman, KeyEvent.KEYCODE_G, ctrl),
            Triple(R.string.kembali, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.META_ALT_ON),
            Triple(R.string.perbesar, KeyEvent.KEYCODE_EQUALS, ctrl),
            Triple(R.string.perkecil, KeyEvent.KEYCODE_MINUS, ctrl),
            Triple(R.string.pas_lebar, KeyEvent.KEYCODE_0, ctrl),
            Triple(R.string.cari_di_dokumen, KeyEvent.KEYCODE_F, ctrl),
            Triple(R.string.berikutnya, KeyEvent.KEYCODE_F3, 0),
            Triple(R.string.sebelumnya, KeyEvent.KEYCODE_F3, KeyEvent.META_SHIFT_ON),
            Triple(R.string.salin, KeyEvent.KEYCODE_C, ctrl),
            Triple(R.string.pilih_semua, KeyEvent.KEYCODE_A, ctrl),
            Triple(R.string.urungkan, KeyEvent.KEYCODE_Z, ctrl),
            Triple(R.string.ulangi, KeyEvent.KEYCODE_Y, ctrl),
            Triple(R.string.tandai_halaman, KeyEvent.KEYCODE_D, ctrl),
            Triple(R.string.simpan, KeyEvent.KEYCODE_S, ctrl),
            Triple(R.string.cetak, KeyEvent.KEYCODE_P, ctrl),
            Triple(R.string.layar_penuh, KeyEvent.KEYCODE_F11, 0),
            Triple(R.string.tutup_dokumen, KeyEvent.KEYCODE_W, ctrl),
        )
        return KeyboardShortcutGroup(
            context.getString(R.string.app_name),
            daftar.map { (teks, kode, pengubah) -> KeyboardShortcutInfo(context.getString(teks), kode, pengubah) },
        )
    }
}
