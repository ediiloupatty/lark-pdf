package com.larkpdf.app.ui.pembaca

import android.view.MotionEvent
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput

/** Isi halaman di bawah kursor tetikus: menentukan bentuk kursornya. */
enum class DiBawahKursor { KOSONG, TEKS, TAUTAN }

/**
 * Penunjuk yang terakhir dipakai di halaman. Stylus yang baru saja dipakai (melayang di atas layar
 * atau menyentuh) membuat satu jari di mode gambar dianggap telapak tangan yang bertumpu: tak
 * menggambar. Dua jari tetap menggeser/zoom.
 */
@Stable
class PelacakPenunjuk {
    private var stylusTerakhir = Long.MIN_VALUE / 2

    /** Jenis penunjuk yang terakhir menekan halaman, dan kapan. */
    var jenisTekan: PointerType = PointerType.Touch
        private set
    private var waktuTekan = 0L

    fun catatStylus(waktu: Long) {
        stylusTerakhir = waktu
    }

    fun catatTekan(jenis: PointerType, waktu: Long) {
        jenisTekan = jenis
        waktuTekan = waktu
    }

    fun stylusDekat(waktu: Long): Boolean = waktu - stylusTerakhir in 0..JEDA_TELAPAK

    /** Tekanan terakhir = jari, padahal stylus sedang dipakai. */
    fun telapak(): Boolean = jenisTekan == PointerType.Touch && stylusDekat(waktuTekan)

    private companion object {
        /** Tangan biasanya bertumpu sesaat sesudah stylus diangkat (pindah kata, pindah baris). */
        const val JEDA_TELAPAK = 3000L
    }
}

/** Tekan tombol utama; sentuhan jari/stylus selalu utama, tetikus hanya tombol kiri. */
internal fun PointerEvent.tombolUtama(): Boolean = changes.firstOrNull()?.type != PointerType.Mouse || buttons.isPrimaryPressed

/** Tombol samping stylus sedang ditekan (S Pen, USI): di mode gambar = penghapus. */
internal fun PointerEvent.tombolStylus(): Boolean =
    changes.firstOrNull()?.type == PointerType.Stylus && ((motionEvent?.buttonState ?: 0) and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0

/** Penghapus: ujung penghapus stylus, atau stylus dengan tombol sampingnya ditekan. */
internal fun PointerEvent.penghapusStylus(): Boolean = changes.firstOrNull()?.type == PointerType.Eraser || tombolStylus()

/** Klik kanan tetikus. */
internal fun PointerEvent.klikKanan(): Boolean =
    type == PointerEventType.Press && changes.firstOrNull()?.type == PointerType.Mouse && buttons.isSecondaryPressed

/** Klik kanan tetikus membuka menu yang biasanya dibuka dengan tekan lama; [aksi] menerima titiknya. */
fun Modifier.klikKanan(aksi: (Offset) -> Unit): Modifier = pointerInput(aksi) {
    awaitEachGesture {
        val e = awaitPointerEvent(PointerEventPass.Initial)
        if (e.klikKanan()) {
            e.changes.forEach { it.consume() }
            aksi(e.changes.first().position)
        }
    }
}
