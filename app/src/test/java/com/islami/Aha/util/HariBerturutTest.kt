package com.islami.Aha.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class HariBerturutTest {
    private val hariIni = LocalDate.parse("2026-12-10")
    private fun hari(vararg d: Int) = d.map { LocalDate.parse("2026-12-%02d".format(it)) }.toSet()

    @Test
    fun `tanpa catatan nol`() {
        assertEquals(0, HariBerturut.sekarang(emptySet(), emptySet(), hariIni))
        assertNull(HariBerturut.rekor(emptySet(), emptySet()))
    }

    @Test
    fun `hari ini belum dicatat tidak memutus`() {
        assertEquals(3, HariBerturut.sekarang(hari(7, 8, 9), emptySet(), hariIni))
    }

    @Test
    fun `satu hari bolong dimaafkan dan tidak dihitung`() {
        // 8 Des kosong: 5,6,7,9,10 tetap menyambung = 5 hari.
        assertEquals(5, HariBerturut.sekarang(hari(5, 6, 7, 9, 10), emptySet(), hariIni))
        assertEquals(5 to LocalDate.parse("2026-12-10"), HariBerturut.rekor(hari(5, 6, 7, 9, 10), emptySet()))
    }

    @Test
    fun `dua hari bolong berurutan memutus`() {
        assertEquals(2, HariBerturut.sekarang(hari(3, 4, 5, 9, 10), emptySet(), hariIni))
    }

    @Test
    fun `dua bolong dalam tujuh hari memutus, lebih dari tujuh hari dimaafkan lagi`() {
        // Bolong 6 dan 9 (jarak 3): putus di 6 -> 10, 8, 7 = 3 hari (9 dimaafkan).
        assertEquals(3, HariBerturut.sekarang(hari(4, 5, 7, 8, 10), emptySet(), hariIni))
        // Bolong 1 dan 9 (jarak 8): dua-duanya dimaafkan.
        val panjang = hari(2, 3, 4, 5, 6, 7, 8, 10) + LocalDate.parse("2026-11-30")
        assertEquals(9, HariBerturut.sekarang(panjang, emptySet(), hariIni))
    }

    @Test
    fun `hari Mode Cuti menyambung tanpa dihitung dan tanpa memakai jatah maaf`() {
        assertEquals(4, HariBerturut.sekarang(hari(3, 4, 8, 10), hari(5, 6, 7), hariIni))
    }

    @Test
    fun `dua hari kosong terakhir termasuk kemarin memutus`() {
        // Kemarin (9) dan 8 kosong, hari ini belum: hitungan habis.
        assertEquals(0, HariBerturut.sekarang(hari(5, 6, 7), emptySet(), hariIni))
    }
}
