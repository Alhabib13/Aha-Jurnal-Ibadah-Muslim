package com.islami.Aha.data.jadwal

import com.islami.Aha.data.jadwal.JendelaIbadah.Pembuka
import com.islami.Aha.data.jadwal.JendelaIbadah.Status
import com.islami.Aha.data.research.ResearchSchema.Detail
import com.islami.Aha.data.research.ResearchSchema.Jenis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** P1: setiap jenis jendela waktu, termasuk tepat di menit pembukaan dan malam setelah 00.00. Jam disuntik. */
class JendelaIbadahTest {
    private val zona = ZoneId.of("Asia/Jakarta")
    private val tgl = LocalDate.of(2026, 11, 24)
    private val jadwal = JadwalHari("03:29", "03:39", "05:03", "11:18", "14:42", "17:34", "18:49")
    private val besok = JadwalHari("03:29", "03:39", "05:03", "11:19", "14:42", "17:35", "18:49")

    private fun ms(hari: LocalDate, hhmm: String) = hari.atTime(java.time.LocalTime.parse(hhmm)).atZone(zona).toInstant().toEpochMilli()
    private fun st(jenis: String, detail: String?, jam: String, hari: LocalDate = tgl, tanggal: LocalDate = tgl) =
        JendelaIbadah.status(jenis, detail, tanggal, ms(hari, jam), zona, jadwal, besok)

    private fun terkunciSampai(s: Status): Long? = (s as? Status.Terkunci)?.bukaMs

    @Test
    fun `sholat wajib - sama dengan JendelaSholat (dzuhur terbuka tepat di menit adzan)`() {
        assertEquals(ms(tgl, "11:18"), terkunciSampai(st(Jenis.SHOLAT_WAJIB, Detail.DZUHUR, "11:17")))
        assertEquals(Status.Terbuka, st(Jenis.SHOLAT_WAJIB, Detail.DZUHUR, "11:18"))
        assertEquals(Status.Terbuka, st(Jenis.SHOLAT_WAJIB, Detail.SUBUH, "10:00")) // habis = tidak dikunci (alur di luar waktu)
    }

    @Test
    fun `dhuha - terbit + 15 menit`() {
        assertEquals(15L, JendelaIbadah.MENIT_SETELAH_TERBIT_DHUHA)
        assertEquals(ms(tgl, "05:18"), terkunciSampai(st(Jenis.SHOLAT_SUNNAH, Detail.DHUHA, "05:17")))
        assertEquals(Status.Terbuka, st(Jenis.SHOLAT_SUNNAH, Detail.DHUHA, "05:18"))
        assertEquals(Status.Terbuka, st(Jenis.SHOLAT_SUNNAH, Detail.DHUHA, "21:00")) // sesudahnya tetap boleh
    }

    @Test
    fun `rawatib, dzikir pagi, dan semua puasa - adzan Subuh`() {
        for ((jenis, detail) in listOf(
            Jenis.SHOLAT_SUNNAH to Detail.RAWATIB, Jenis.DZIKIR to Detail.DZIKIR_PAGI,
            Jenis.PUASA to Detail.SENIN_KAMIS, Jenis.PUASA to Detail.SYAWAL, Jenis.PUASA to Detail.DAUD,
            Jenis.PUASA to Detail.NAZAR, Jenis.PUASA to Detail.RAMADAN, Jenis.PUASA to Detail.QADHA,
            Jenis.PUASA to Detail.AYYAMUL_BIDH, Jenis.PUASA to Detail.SUNNAH_LAINNYA
        )) {
            assertEquals("$detail", ms(tgl, "03:39"), terkunciSampai(st(jenis, detail, "03:38")))
            assertEquals("$detail", Status.Terbuka, st(jenis, detail, "03:39"))
        }
    }

    @Test
    fun `dzikir petang - adzan Ashar`() {
        assertEquals(ms(tgl, "14:42"), terkunciSampai(st(Jenis.DZIKIR, Detail.DZIKIR_PETANG, "14:41")))
        assertEquals(Status.Terbuka, st(Jenis.DZIKIR, Detail.DZIKIR_PETANG, "14:42"))
    }

    @Test
    fun `tahajud dan witir - adzan Isya, dan 00_00 sampai Subuh ikut malam sebelumnya`() {
        for (d in listOf(Detail.TAHAJUD, Detail.WITIR)) {
            assertEquals(ms(tgl, "18:49"), terkunciSampai(st(Jenis.SHOLAT_SUNNAH, d, "18:48")))
            assertEquals(Status.Terbuka, st(Jenis.SHOLAT_SUNNAH, d, "18:49"))
            // 02.00 tanggal 25: dicatat untuk malam tanggal 24, dan jendela malam itu terbuka.
            val now = ms(tgl.plusDays(1), "02:00")
            val tanggal = JendelaIbadah.tanggalPencatatan(Jenis.SHOLAT_SUNNAH, d, now, zona, besok)
            assertEquals(tgl, tanggal)
            assertEquals(Status.Terbuka, JendelaIbadah.status(Jenis.SHOLAT_SUNNAH, d, tanggal, now, zona, jadwal, besok))
            // Tepat adzan Subuh: sudah tanggal baru (jendela malam baru belum terbuka).
            val subuh = ms(tgl.plusDays(1), "03:39")
            assertEquals(tgl.plusDays(1), JendelaIbadah.tanggalPencatatan(Jenis.SHOLAT_SUNNAH, d, subuh, zona, besok))
            // Tepat 00.00: masih malam tanggal 24.
            assertEquals(tgl, JendelaIbadah.tanggalPencatatan(Jenis.SHOLAT_SUNNAH, d, ms(tgl.plusDays(1), "00:00"), zona, besok))
        }
        // Jenis lain tidak dipindah ke malam sebelumnya.
        assertEquals(tgl.plusDays(1), JendelaIbadah.tanggalPencatatan(Jenis.SHOLAT_SUNNAH, Detail.DHUHA, ms(tgl.plusDays(1), "02:00"), zona, besok))
    }

    @Test
    fun `tidak dikunci waktu - tilawah, iqro, buatan pengguna, dan kartu di luar daftar`() {
        for ((jenis, detail) in listOf(
            Jenis.TILAWAH to Detail.BACAAN_HARIAN, Jenis.TILAWAH to Detail.HAFALAN, Jenis.TILAWAH to Detail.MURAJAAH,
            Jenis.IQRO to null, Jenis.SHOLAT_SUNNAH to Detail.SUNNAH_LAINNYA, Jenis.SHOLAT_SUNNAH to Detail.TARAWIH,
            Jenis.SHOLAT_SUNNAH to Detail.TAUBAT, Jenis.SHOLAT_SUNNAH to Detail.ISTIKHARAH, Jenis.QADHA_SHOLAT to null,
            Jenis.DZIKIR to Detail.ISTIGHFAR, Jenis.DZIKIR to Detail.DZIKIR_SEBELUM_TIDUR, Jenis.DZIKIR to Detail.DZIKIR_BADA_SHOLAT,
            null to null
        )) {
            assertEquals("$jenis/$detail", Pembuka.HANYA_TANGGAL_MENDATANG, JendelaIbadah.pembuka(jenis, detail))
            assertEquals("$jenis/$detail", Status.Terbuka, st(jenis ?: "", detail, "00:01"))
        }
    }

    @Test
    fun `semua kartu di tanggal mendatang terkunci`() {
        for ((jenis, detail) in listOf(Jenis.TILAWAH to Detail.BACAAN_HARIAN, Jenis.PUASA to Detail.SENIN_KAMIS, Jenis.SHOLAT_WAJIB to Detail.SUBUH)) {
            val s = st(jenis, detail, "23:59", tanggal = tgl.plusDays(1))
            assertTrue(s.terkunci)
            assertEquals(null, terkunciSampai(s))
        }
    }

    @Test
    fun `jadwal tidak tersedia - hanya tanggal mendatang yang dikunci (A3_5)`() {
        val now = ms(tgl, "01:00")
        assertFalse(JendelaIbadah.status(Jenis.PUASA, Detail.SENIN_KAMIS, tgl, now, zona, null).terkunci)
        assertTrue(JendelaIbadah.status(Jenis.PUASA, Detail.SENIN_KAMIS, tgl.plusDays(1), now, zona, null).terkunci)
    }

    @Test
    fun `jam tampil HH_MM`() {
        assertEquals("05.18", JendelaIbadah.jamTampil(ms(tgl, "05:18"), zona))
    }

    @Test
    fun `jadwal perkiraan - lengkap dengan terbit, kota acuan per zona Indonesia, dan di luar Indonesia`() {
        assertEquals(JadwalPerkiraan.WIB, JadwalPerkiraan.acuanIndonesia(ZoneId.of("Asia/Jakarta")))
        assertEquals(JadwalPerkiraan.WITA, JadwalPerkiraan.acuanIndonesia(ZoneId.of("Asia/Makassar")))
        assertEquals(JadwalPerkiraan.WIT, JadwalPerkiraan.acuanIndonesia(ZoneId.of("Asia/Jayapura")))
        assertEquals(null, JadwalPerkiraan.acuanIndonesia(ZoneId.of("Europe/London")))
        for (z in listOf("Asia/Jakarta", "Asia/Makassar", "Asia/Jayapura", "Asia/Tokyo", "Europe/London")) {
            val j = JadwalPerkiraan.hitung(tgl, ZoneId.of(z))
            assertTrue(z, j.lengkap() && JadwalHari.HHMM.matches(j.terbit))
            assertTrue(z, j.subuh < j.terbit && j.terbit < j.dzuhur && j.dzuhur < j.ashar && j.ashar < j.maghrib && j.maghrib < j.isya)
        }
        // Jakarta 24 Nov: Subuh sekitar 04.0x, terbit sekitar 05.2x.
        val jkt = JadwalPerkiraan.hitung(tgl, ZoneId.of("Asia/Jakarta"))
        assertTrue(jkt.subuh, jkt.subuh in "03:55".."04:15")
        assertTrue(jkt.terbit, jkt.terbit in "05:15".."05:35")
    }
}
