package com.larkpdf.app.ui.pembaca

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PapanKetikTest {
    private fun aksi(kode: Int, ctrl: Boolean = false, shift: Boolean = false, alt: Boolean = false) = aksiTombol(kode, ctrl, shift, alt)

    @Test
    fun gulirSepertiPembacaPdfDiKomputer() {
        assertEquals(AksiTombol.LAYAR_BAWAH, aksi(KeyEvent.KEYCODE_PAGE_DOWN))
        assertEquals(AksiTombol.LAYAR_BAWAH, aksi(KeyEvent.KEYCODE_SPACE))
        assertEquals(AksiTombol.LAYAR_ATAS, aksi(KeyEvent.KEYCODE_SPACE, shift = true))
        assertEquals(AksiTombol.LAYAR_ATAS, aksi(KeyEvent.KEYCODE_PAGE_UP))
        assertEquals(AksiTombol.BAWAH, aksi(KeyEvent.KEYCODE_DPAD_DOWN))
        assertEquals(AksiTombol.KIRI, aksi(KeyEvent.KEYCODE_DPAD_LEFT))
        assertEquals(AksiTombol.AWAL, aksi(KeyEvent.KEYCODE_MOVE_HOME))
        assertEquals(AksiTombol.AKHIR, aksi(KeyEvent.KEYCODE_MOVE_END, ctrl = true))
    }

    @Test
    fun pintasanCtrl() {
        assertEquals(AksiTombol.PERBESAR, aksi(KeyEvent.KEYCODE_EQUALS, ctrl = true))
        assertEquals(AksiTombol.PERBESAR, aksi(KeyEvent.KEYCODE_NUMPAD_ADD, ctrl = true))
        assertEquals(AksiTombol.PERKECIL, aksi(KeyEvent.KEYCODE_MINUS, ctrl = true))
        assertEquals(AksiTombol.PAS_LEBAR, aksi(KeyEvent.KEYCODE_0, ctrl = true))
        assertEquals(AksiTombol.CARI, aksi(KeyEvent.KEYCODE_F, ctrl = true))
        assertEquals(AksiTombol.KE_HALAMAN, aksi(KeyEvent.KEYCODE_G, ctrl = true))
        assertEquals(AksiTombol.URUNG, aksi(KeyEvent.KEYCODE_Z, ctrl = true))
        // Ulang: Ctrl+Y (Windows) atau Ctrl+Shift+Z (ChromeOS, Mac).
        assertEquals(AksiTombol.ULANG, aksi(KeyEvent.KEYCODE_Y, ctrl = true))
        assertEquals(AksiTombol.ULANG, aksi(KeyEvent.KEYCODE_Z, ctrl = true, shift = true))
        assertEquals(AksiTombol.SIMPAN, aksi(KeyEvent.KEYCODE_S, ctrl = true))
        assertEquals(AksiTombol.TUTUP, aksi(KeyEvent.KEYCODE_W, ctrl = true))
        assertEquals(AksiTombol.DAFTAR_PINTASAN, aksi(KeyEvent.KEYCODE_SLASH, ctrl = true))
    }

    @Test
    fun hurufTanpaCtrlBukanPintasan() {
        // Mengetik di kolom cari tak boleh memicu apa pun.
        assertNull(aksi(KeyEvent.KEYCODE_F))
        assertNull(aksi(KeyEvent.KEYCODE_S, shift = true))
        assertNull(aksi(KeyEvent.KEYCODE_SPACE, ctrl = true))
        assertNull(aksi(KeyEvent.KEYCODE_ENTER))
        // Esc dibiarkan: sistem menjadikannya tombol Kembali.
        assertNull(aksi(KeyEvent.KEYCODE_ESCAPE))
    }

    @Test
    fun altKiriKembaliKePosisiSebelumnya() {
        assertEquals(AksiTombol.KEMBALI_POSISI, aksi(KeyEvent.KEYCODE_DPAD_LEFT, alt = true))
        assertNull(aksi(KeyEvent.KEYCODE_DPAD_RIGHT, alt = true))
        assertNull(aksi(KeyEvent.KEYCODE_F, ctrl = true, alt = true))
    }

    @Test
    fun cariDenganF3() {
        assertEquals(AksiTombol.CARI_BERIKUT, aksi(KeyEvent.KEYCODE_F3))
        assertEquals(AksiTombol.CARI_SEBELUM, aksi(KeyEvent.KEYCODE_F3, shift = true))
    }

    @Test
    fun hanyaTombolGulirYangMenungguFokusHalaman() {
        assertTrue(AksiTombol.LAYAR_BAWAH.navigasi)
        assertTrue(AksiTombol.HAPUS.navigasi)
        assertFalse(AksiTombol.CARI.navigasi)
        assertFalse(AksiTombol.SIMPAN.navigasi)
    }

    @Test
    fun tanggaZoom() {
        assertEquals(1.25f, zoomBerikut(1f, naik = true), 0f)
        assertEquals(2f, zoomBerikut(1.7f, naik = true), 0f)
        assertEquals(ZOOM_MAKS, zoomBerikut(5f, naik = true), 0f)
        assertEquals(1.5f, zoomBerikut(2f, naik = false), 0f)
        assertEquals(1f, zoomBerikut(1.1f, naik = false), 0f)
        assertEquals(1f, zoomBerikut(1f, naik = false), 0f)
    }
}
