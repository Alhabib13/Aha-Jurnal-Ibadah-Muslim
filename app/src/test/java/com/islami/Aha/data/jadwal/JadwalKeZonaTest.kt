package com.islami.Aha.data.jadwal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class JadwalKeZonaTest {
    private val tanggal = LocalDate.of(2026, 12, 2)
    private val tokyo = JadwalHari("04:42", "04:52", "06:32", "11:30", "14:09", "16:27", "17:58")

    @Test
    fun `lokasi lama di Tokyo, HP di WIB - jam dinyatakan dalam WIB`() {
        val wib = tokyo.keZona(ZoneId.of("Asia/Tokyo"), ZoneId.of("Asia/Jakarta"), tanggal)
        assertEquals(JadwalHari("02:42", "02:52", "04:32", "09:30", "12:09", "14:27", "15:58"), wib)
    }

    @Test
    fun `zona sama atau offset sama - jadwal tidak diubah`() {
        assertSame(tokyo, tokyo.keZona(ZoneId.of("Asia/Jakarta"), ZoneId.of("Asia/Jakarta"), tanggal))
        assertSame(tokyo, tokyo.keZona(ZoneId.of("Asia/Jakarta"), ZoneId.of("Asia/Bangkok"), tanggal))
    }

    @Test
    fun `WIB ke WIT tetap jam dinding yang benar`() {
        val wit = JadwalHari("04:00", "04:10", "05:30", "11:45", "15:05", "17:55", "19:05")
            .keZona(ZoneId.of("Asia/Jakarta"), ZoneId.of("Asia/Jayapura"), tanggal)
        assertEquals("13:45", wit.dzuhur)
        assertEquals("21:05", wit.isya)
    }
}
