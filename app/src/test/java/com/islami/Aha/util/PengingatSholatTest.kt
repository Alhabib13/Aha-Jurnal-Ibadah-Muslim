package com.islami.Aha.util

import com.islami.Aha.util.PengingatSholat.Catatan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PengingatSholatTest {
    private val menit = 60_000L
    private val now = 1_000_000 * menit

    @Test
    fun `catatan alarm bolak-balik, nama boleh berisi pemisah`() {
        val c = Catatan(now, "2026-12-02", 11, 55, "Sholat | Dzuhur")
        assertEquals(c, Catatan.urai(c.kodekan()))
    }

    @Test
    fun `catatan rusak diabaikan`() {
        assertNull(Catatan.urai(null))
        assertNull(Catatan.urai("abc|2026-12-02|11|55|Dzuhur"))
        assertNull(Catatan.urai("123|2026-12-02|11"))
    }

    @Test
    fun `alarm yang belum lewat dipasang pada jadwal aslinya`() {
        assertEquals(now + 10 * menit, PengingatSholat.waktuPulih(Catatan(now + 10 * menit, "d", 1, 1, "x"), now))
    }

    @Test
    fun `alarm yang terlewat saat HP mati dipasang sebentar lagi, kecuali sudah terlalu lama`() {
        assertEquals(now + menit, PengingatSholat.waktuPulih(Catatan(now - 20 * menit, "d", 1, 1, "x"), now))
        assertNull(PengingatSholat.waktuPulih(Catatan(now - 4 * 60 * menit, "d", 1, 1, "x"), now))
    }
}
