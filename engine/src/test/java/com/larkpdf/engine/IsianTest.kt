package com.larkpdf.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IsianTest {
    private fun baris(vararg kolom: String) = kolom.joinToString("\u001F")

    @Test
    fun teksBanyakBaris() {
        val i = Isian.urai(baris("4", "6", "${1 shl 12}", "0.1", "0.2", "0.5", "0.25", "form1[0].nama_lengkap[0]", "Budi | Santoso", "0", "", ""))!!
        assertEquals(4, i.indeks)
        assertEquals(JenisIsian.TEKS, i.jenis)
        assertTrue(i.banyakBaris)
        assertFalse(i.bacaSaja)
        assertEquals("Budi | Santoso", i.nilai)
        assertEquals("nama lengkap", i.labelRapi)
    }

    @Test
    fun menuDenganOpsi() {
        val i = Isian.urai(baris("0", "4", "0", "0.1", "0.2", "0.5", "0.25", "Provinsi", "Maluku", "0", "Aceh\u001EMaluku\u001EPapua", "1"))!!
        assertEquals(JenisIsian.MENU, i.jenis)
        assertEquals(listOf("Aceh", "Maluku", "Papua"), i.opsi)
        assertEquals(setOf(1), i.terpilih)
        assertEquals("Provinsi", i.labelRapi)
    }

    @Test
    fun centangDanBarisRusak() {
        val c = Isian.urai(baris("2", "2", "1", "0.1", "0.2", "0.12", "0.22", "setuju", "Yes", "1", "", ""))!!
        assertTrue(c.dicentang)
        assertTrue(c.bacaSaja)
        // Tombol tekan (1) dan tanda tangan (7) tak ditangani; kotak kosong ditolak.
        assertNull(Isian.urai(baris("2", "1", "0", "0.1", "0.2", "0.12", "0.22", "", "", "0", "", "")))
        assertNull(Isian.urai(baris("2", "6", "0", "0.1", "0.2", "0.1", "0.22", "", "", "0", "", "")))
        assertNull(Isian.urai("1\u001F6"))
    }
}
