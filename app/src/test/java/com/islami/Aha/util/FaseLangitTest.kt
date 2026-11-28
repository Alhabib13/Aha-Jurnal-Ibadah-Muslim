package com.islami.Aha.util

import com.islami.Aha.util.FaseLangit.Fase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class FaseLangitTest {
    private val b = FaseLangit.batas("03.39", "05.03", "11.18", "14.42", "17.34", "18.49")!!
    private fun k(j: String) = FaseLangit.keadaan(b, LocalTime.parse(j))

    @Test
    fun `fase mengikuti jadwal sholat`() {
        assertEquals(Fase.MALAM, k("02:00").fase)
        assertEquals(Fase.FAJAR, k("03:39").fase)
        assertEquals(Fase.PAGI, k("05:03").fase)
        assertEquals(Fase.SIANG, k("11:18").fase)
        assertEquals(Fase.SORE, k("14:42").fase)
        assertEquals(Fase.SENJA, k("17:34").fase)
        assertEquals(Fase.MALAM, k("18:49").fase)
        assertEquals(Fase.MALAM, k("23:59").fase)
    }

    @Test
    fun `matahari dari terbit ke maghrib, bulan dari maghrib ke subuh`() {
        assertTrue(k("05:03").siang); assertEquals(0f, k("05:03").posisi, 0.001f)
        assertEquals(1f, k("17:33").posisi, 0.01f)
        assertFalse(k("17:34").siang); assertEquals(0f, k("17:34").posisi, 0.001f)
        assertEquals(1f, k("03:38").posisi, 0.01f)
        val tengahMalam = k("00:00").posisi
        assertTrue(tengahMalam > 0.5f && tengahMalam < 0.7f)
    }

    @Test
    fun `terbit kosong diperkirakan, jadwal tidak lengkap null`() {
        assertEquals(LocalTime.of(4, 59), FaseLangit.batas("03.39", "--.--", "11.18", "14.42", "17.34", "18.49")!!.terbit)
        assertNull(FaseLangit.batas("03.39", "05.03", "--.--", "14.42", "17.34", "18.49"))
    }

    @Test
    fun `pergantian berikutnya`() {
        assertEquals(LocalTime.of(5, 3), FaseLangit.pergantianBerikutnya(b, LocalTime.of(4, 0)))
        assertEquals(LocalTime.of(3, 39), FaseLangit.pergantianBerikutnya(b, LocalTime.of(20, 0)))
    }
}
