package com.islami.Aha.ui.home.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** Koreksi Paket 2: "Pilih jam lain" mundur sampai 7 hari, hari dipilih lewat chip. */
class PemilihJamTest {
    private val wib = ZoneId.of("Asia/Jakarta")
    private fun ms(t: String) = LocalDateTime.parse(t).atZone(wib).toInstant().toEpochMilli()

    @Test
    fun `hari dipilih - jam ditaruh di hari itu, bukan hari pertama rentang`() {
        val now = ms("2026-11-21T10:00")
        val awal = now - MUNDUR_MAKS_HARI * 24 * 60 * 60 * 1000L
        assertEquals(ms("2026-11-14T10:00"), awal)
        // 16.00 pada Rabu 18 Nov.
        assertEquals(ms("2026-11-18T16:00"), jamDalamRentang(LocalTime.of(16, 0), LocalDate.of(2026, 11, 18), awal, now, wib))
        // Hari ini, jam yang belum lewat: ditolak.
        assertNull(jamDalamRentang(LocalTime.of(16, 0), LocalDate.of(2026, 11, 21), awal, now, wib))
        // Hari paling awal, sebelum batas: ditolak.
        assertNull(jamDalamRentang(LocalTime.of(9, 0), LocalDate.of(2026, 11, 14), awal, now, wib))
    }

    @Test
    fun `tanpa pilihan hari (rentang satu waktu sholat) - hari pertama yang cocok`() {
        // Isya 19.05 sampai Subuh 04.03 besok: 01.00 jatuh ke hari berikutnya.
        val awal = ms("2026-11-20T19:05")
        val akhir = ms("2026-11-21T04:03")
        assertEquals(ms("2026-11-21T01:00"), jamDalamRentang(LocalTime.of(1, 0), null, awal, akhir, wib))
        assertEquals(ms("2026-11-20T20:00"), jamDalamRentang(LocalTime.of(20, 0), null, awal, akhir, wib))
        assertNull(jamDalamRentang(LocalTime.of(12, 0), null, awal, akhir, wib))
    }
}
