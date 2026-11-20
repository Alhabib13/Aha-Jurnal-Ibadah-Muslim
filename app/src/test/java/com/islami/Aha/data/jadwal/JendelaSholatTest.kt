package com.islami.Aha.data.jadwal

import com.islami.Aha.data.jadwal.JendelaSholat.Posisi
import com.islami.Aha.data.research.ResearchSchema.Detail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class JendelaSholatTest {
    private val wib = ZoneId.of("Asia/Jakarta")
    private val hari = LocalDate.of(2026, 11, 20)
    // Jakarta 20 Nov 2026 (Aladhan method 11), lihat JadwalSholatTest.
    private val jadwal = JadwalHari("03:53", "04:03", "05:26", "11:38", "15:02", "17:51", "19:05")
    private val besok = jadwal.copy(subuh = "04:02")

    private fun ms(t: String, zona: ZoneId = wib) = LocalDateTime.parse(t).atZone(zona).toInstant().toEpochMilli()
    private fun posisi(detail: String, jam: String, batas: JendelaSholat.BatasIsya = JendelaSholat.BatasIsya.SUBUH_BERIKUTNYA) =
        JendelaSholat.waktuSholat(detail, hari, jadwal, wib, besok, batas)!!.posisi(ms(jam))

    @Test
    fun `batas akhir tiap waktu sholat`() {
        // Subuh sampai syuruq (terbit), bukan sampai Dzuhur.
        assertEquals(Posisi.BELUM_MASUK, posisi(Detail.SUBUH, "2026-11-20T04:02"))
        assertEquals(Posisi.DALAM_WAKTU, posisi(Detail.SUBUH, "2026-11-20T04:03"))
        assertEquals(Posisi.DALAM_WAKTU, posisi(Detail.SUBUH, "2026-11-20T05:25"))
        assertEquals(Posisi.SUDAH_HABIS, posisi(Detail.SUBUH, "2026-11-20T05:26"))
        // Dzuhur & Jumat sampai Ashar.
        for (d in listOf(Detail.DZUHUR, Detail.JUMAT)) {
            assertEquals(Posisi.BELUM_MASUK, posisi(d, "2026-11-20T11:37"))
            assertEquals(Posisi.DALAM_WAKTU, posisi(d, "2026-11-20T15:01"))
            assertEquals(Posisi.SUDAH_HABIS, posisi(d, "2026-11-20T15:02"))
        }
        assertEquals(Posisi.DALAM_WAKTU, posisi(Detail.ASHAR, "2026-11-20T17:50"))
        assertEquals(Posisi.SUDAH_HABIS, posisi(Detail.ASHAR, "2026-11-20T17:51"))
        assertEquals(Posisi.DALAM_WAKTU, posisi(Detail.MAGHRIB, "2026-11-20T19:04"))
        assertEquals(Posisi.SUDAH_HABIS, posisi(Detail.MAGHRIB, "2026-11-20T19:05"))
    }

    @Test
    fun `Isya sampai Subuh berikutnya, atau tengah malam bila BATAS_ISYA diganti`() {
        assertEquals(Posisi.BELUM_MASUK, posisi(Detail.ISYA, "2026-11-20T19:04"))
        assertEquals(Posisi.DALAM_WAKTU, posisi(Detail.ISYA, "2026-11-21T02:30"))
        assertEquals(Posisi.DALAM_WAKTU, posisi(Detail.ISYA, "2026-11-21T04:01")) // Subuh besok 04:02
        assertEquals(Posisi.SUDAH_HABIS, posisi(Detail.ISYA, "2026-11-21T04:02"))
        val tengahMalam = JendelaSholat.BatasIsya.TENGAH_MALAM
        assertEquals(Posisi.DALAM_WAKTU, posisi(Detail.ISYA, "2026-11-20T23:59", tengahMalam))
        assertEquals(Posisi.SUDAH_HABIS, posisi(Detail.ISYA, "2026-11-21T00:00", tengahMalam))
        // Tanpa jadwal besok: Subuh hari ini dipakai untuk besok.
        val r = JendelaSholat.waktuSholat(Detail.ISYA, hari, jadwal, wib, besok = null)!!
        assertEquals(ms("2026-11-21T04:03"), r.akhirMs)
        assertEquals(JendelaSholat.BatasIsya.SUBUH_BERIKUTNYA, JendelaSholat.BATAS_ISYA)
    }

    @Test
    fun `jendela dibaca di zona jadwal, bukan zona HP`() {
        // HP ber-zona PST (emulator): 05:00 PST = 20:00 WIB -> Isya masih di dalam waktunya.
        val r = JendelaSholat.waktuSholat(Detail.ISYA, hari, jadwal, wib, besok)!!
        assertEquals(Posisi.DALAM_WAKTU, r.posisi(ms("2026-11-20T05:00", ZoneId.of("America/Los_Angeles"))))
    }

    @Test
    fun `dzikir setelah sholat terbuka sampai waktu sholat berikutnya masuk`() {
        fun dz(d: String, jam: String) = JendelaSholat.waktuDzikirSetelah(d, hari, jadwal, wib, besok)!!.posisi(ms(jam))
        // Subuh: tetap terbuka setelah terbit, terkunci saat Dzuhur.
        assertEquals(Posisi.DALAM_WAKTU, dz(Detail.SUBUH, "2026-11-20T06:30"))
        assertEquals(Posisi.SUDAH_HABIS, dz(Detail.SUBUH, "2026-11-20T11:38"))
        assertEquals(Posisi.SUDAH_HABIS, dz(Detail.DZUHUR, "2026-11-20T15:02"))
        assertEquals(Posisi.DALAM_WAKTU, dz(Detail.MAGHRIB, "2026-11-20T19:04"))
        // Isya: sampai Subuh besok, terlepas dari BATAS_ISYA.
        assertEquals(Posisi.DALAM_WAKTU, dz(Detail.ISYA, "2026-11-21T03:00"))
        assertEquals(Posisi.SUDAH_HABIS, dz(Detail.ISYA, "2026-11-21T04:02"))
    }

    @Test
    fun `terkait_sholat dan input tidak sah`() {
        assertEquals(Detail.DZUHUR, JendelaSholat.terkaitSholat(Detail.JUMAT))
        assertEquals(Detail.ISYA, JendelaSholat.terkaitSholat(Detail.ISYA))
        assertNull(JendelaSholat.terkaitSholat("tahajud"))
        assertNull(JendelaSholat.terkaitSholat(null))
        assertNull(JendelaSholat.waktuSholat("tahajud", hari, jadwal, wib))
        assertNull(JendelaSholat.waktuSholat(Detail.SUBUH, hari, jadwal.copy(terbit = "rusak"), wib))
        // Jadwal mustahil (terbit sebelum subuh): tidak dikunci.
        assertNull(JendelaSholat.waktuSholat(Detail.SUBUH, hari, jadwal.copy(terbit = "03:00"), wib))
    }
}
