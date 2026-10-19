package com.larkpdf.app.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

class TandaTanganTest {
    private fun bolakBalik(t: TandaTangan): TandaTangan {
        val b = ByteArrayOutputStream()
        DataOutputStream(b).use { t.tulis(it) }
        return TandaTangan.baca(DataInputStream(ByteArrayInputStream(b.toByteArray())))
    }

    @Test
    fun bentukTerisiBolakBalikBiner() {
        val t = TandaTangan.dariIsi(listOf(floatArrayOf(0f, 0f, 20f, 0f, 20f, 10f)), TandaTangan.WARNA_HITAM)!!
        val u = bolakBalik(t)
        assertEquals(t.id, u.id)
        assertEquals(2f, u.rasio, 1e-6f)
        assertEquals(TandaTangan.WARNA_HITAM, u.warna)
        assertArrayEquals(floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f), u.isi[0], 1e-6f)
        assertTrue(u.garis.isEmpty())
    }

    @Test
    fun goresanBolakBalikBiner() {
        val t = TandaTangan.dari(listOf(floatArrayOf(0f, 0f, 30f, 10f), floatArrayOf(15f, 5f)))!!
        val u = bolakBalik(t)
        assertEquals(TandaTangan.WARNA_BIRU, u.warna)
        assertEquals(2, u.garis.size)
        assertArrayEquals(t.garis[1], u.garis[1], 0f)
    }

    @Test
    fun binerRusakDitolak() {
        fun baca(tulis: DataOutputStream.() -> Unit) {
            val b = ByteArrayOutputStream()
            DataOutputStream(b).use(tulis)
            TandaTangan.baca(DataInputStream(ByteArrayInputStream(b.toByteArray())))
        }
        // Versi tak dikenal.
        assertThrows(IOException::class.java) { baca { writeInt(99) } }
        // Jumlah titik negatif.
        assertThrows(IOException::class.java) {
            baca {
                writeInt(1)
                writeUTF("x")
                writeFloat(1f)
                writeInt(0)
                writeInt(1)
                writeInt(-5)
            }
        }
        // Kosong.
        assertThrows(IOException::class.java) {
            baca {
                writeInt(1)
                writeUTF("x")
                writeFloat(1f)
                writeInt(0)
                writeInt(0)
                writeInt(0)
            }
        }
        // Terpotong.
        assertThrows(IOException::class.java) { baca { writeInt(1) } }
    }
}
