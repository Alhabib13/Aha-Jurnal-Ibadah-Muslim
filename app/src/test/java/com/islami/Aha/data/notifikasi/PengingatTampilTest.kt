package com.islami.Aha.data.notifikasi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class PengingatTampilTest {
    private val wib = ZoneId.of("Asia/Jakarta")

    @Test
    fun `tampil sekali per hari`() {
        assertTrue(PengingatTampil.bolehTampil(null, "2026-12-07"))
        assertTrue(PengingatTampil.bolehTampil("2026-12-06", "2026-12-07"))
        assertFalse(PengingatTampil.bolehTampil("2026-12-07", "2026-12-07"))
    }

    @Test
    fun `tanggal mengikuti zona HP`() {
        val isya = ZonedDateTime.of(2026, 12, 7, 19, 10, 0, 0, wib).toInstant().toEpochMilli()
        assertEquals("2026-12-07", PengingatTampil.tanggalDari(isya, wib))
        // 23.30 WIB = 16.30 UTC: tetap tanggal lokal, bukan UTC.
        val malam = ZonedDateTime.of(2026, 12, 7, 23, 30, 0, 0, wib).toInstant().toEpochMilli()
        assertEquals("2026-12-07", PengingatTampil.tanggalDari(malam, wib))
    }

    @Test
    fun `pesan server basi atau dari masa depan diabaikan`() {
        val t = 1_800_000_000_000L
        val menit = 60_000L
        assertTrue(PengingatTampil.pesanMasihBerlaku(t, t + 3 * menit))
        assertTrue(PengingatTampil.pesanMasihBerlaku(t, t + 30 * menit))
        assertFalse(PengingatTampil.pesanMasihBerlaku(t, t + 31 * menit))
        assertTrue(PengingatTampil.pesanMasihBerlaku(t, t - 4 * menit))
        assertFalse(PengingatTampil.pesanMasihBerlaku(t, t - 6 * menit))
    }
}
