package com.islami.Aha.ui.home

import com.islami.Aha.data.jadwal.JendelaSholat
import com.islami.Aha.data.model.Habit
import com.islami.Aha.data.research.ResearchSchema.KeteranganWaktu
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Tombol "Dzikir setelah sholat" untuk sholat yang dicatat terlambat / diqadha: tetap terbuka (susulan). */
class DzikirSusulanTest {
    private val dzuhur = Habit(id = 2, name = "Sholat Dzuhur", category = "Sholat Fardhu", icon = "", description = "", isCompleted = true)
    private val jendela = mapOf("dzuhur" to JendelaSholat.Rentang(1_000L, 2_000L)) // sampai Ashar masuk

    private fun st(now: Long, ket: String?, dicatat: Boolean = false) = HomeUiState(
        jendelaDzikirSetelah = jendela, nowMs = now,
        keteranganSholatHariIni = ket?.let { mapOf("dzuhur" to it) } ?: emptyMap(),
        dzikirSetelahHariIni = if (dicatat) setOf("dzuhur") else emptySet()
    )

    @Test
    fun `dalam waktu - terbuka, bukan susulan`() {
        assertEquals(DzikirSetelahUi(dicatat = false, bisaDiubah = true, susulan = false), st(1_500L, KeteranganWaktu.TEPAT_WAKTU).dzikirSetelah(dzuhur))
    }

    @Test
    fun `sesudah Ashar - tepat waktu yang tidak dicatat disembunyikan`() {
        assertNull(st(2_500L, KeteranganWaktu.TEPAT_WAKTU).dzikirSetelah(dzuhur))
    }

    @Test
    fun `sesudah Ashar - dicatat terlambat atau qadha tetap terbuka sebagai susulan`() {
        for (k in listOf(KeteranganWaktu.DICATAT_TERLAMBAT, KeteranganWaktu.QADHA)) {
            assertEquals(k, DzikirSetelahUi(dicatat = false, bisaDiubah = true, susulan = true), st(2_500L, k).dzikirSetelah(dzuhur))
            assertEquals(k, DzikirSetelahUi(dicatat = true, bisaDiubah = true, susulan = true), st(2_500L, k, dicatat = true).dzikirSetelah(dzuhur))
        }
    }

    @Test
    fun `belum dicentang - tidak ada tombol`() {
        assertNull(st(1_500L, null).dzikirSetelah(dzuhur.copy(isCompleted = false)))
    }
}
