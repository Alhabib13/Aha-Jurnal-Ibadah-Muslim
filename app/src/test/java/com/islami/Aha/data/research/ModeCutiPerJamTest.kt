package com.islami.Aha.data.research

import com.islami.Aha.data.jadwal.JadwalHari
import com.islami.Aha.data.research.ModeCutiPerJam.Periode
import com.islami.Aha.data.research.ResearchSchema.Detail
import com.islami.Aha.testutil.FakeSharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class ModeCutiPerJamTest {
    private val wib = ZoneId.of("Asia/Jakarta")
    private val hari = LocalDate.of(2026, 11, 20)
    // Subuh 04:03, terbit 05:26, Dzuhur 11:38, Ashar 15:02, Maghrib 17:51, Isya 19:05.
    private val jadwal = JadwalHari("03:53", "04:03", "05:26", "11:38", "15:02", "17:51", "19:05")

    private fun ms(t: String) = LocalDateTime.parse(t).atZone(wib).toInstant().toEpochMilli()
    private fun slots(vararg tanggal: LocalDate) = tanggal.flatMap { ModeCutiPerJam.slotHari(it, jadwal, wib, jadwal) }
    private fun Map<ModeCutiPerJam.SlotWaktu, String?>.detail(t: LocalDate = hari) =
        keys.filter { it.tanggal == t }.map { it.detail }.toSet()

    @Test
    fun `haid mulai di tengah Ashar - sebelumnya dibiarkan, Ashar ditanya, sesudahnya udzur`() {
        val p = Periode("cuti-1", ms("2026-11-20T16:00"), null)
        val r = ModeCutiPerJam.rencana(listOf(p), slots(hari), ms("2026-11-20T21:00"))
        assertEquals(setOf(Detail.MAGHRIB, Detail.ISYA), r.udzur.detail())
        assertEquals(listOf(Detail.ASHAR), r.tanyaHaid.map { it.detail })
        assertTrue(r.udzur.values.all { it == null })
    }

    @Test
    fun `waktu yang belum masuk belum diputuskan`() {
        val p = Periode("cuti-1", ms("2026-11-20T09:00"), null)
        val r = ModeCutiPerJam.rencana(listOf(p), slots(hari), ms("2026-11-20T12:00"))
        assertEquals(setOf(Detail.DZUHUR), r.udzur.detail())
        assertTrue(r.tanyaHaid.isEmpty()) // Subuh habis 05:26, sebelum haid
    }

    @Test
    fun `bug lama - suci di jam Maghrib, Subuh sampai Ashar udzur (terkunci), Maghrib dan Isya terbuka`() {
        val p = Periode("cuti-1", ms("2026-11-15T10:00"), ms("2026-11-20T18:00"))
        val r = ModeCutiPerJam.rencana(listOf(p), slots(hari.minusDays(1), hari), ms("2026-11-20T18:05"))
        assertEquals(setOf(Detail.SUBUH, Detail.DZUHUR, Detail.ASHAR), r.udzur.detail())
        assertEquals(5, r.udzur.detail(hari.minusDays(1)).size)
        assertTrue(r.tanyaHaid.isEmpty())
        assertTrue(r.udzur.values.all { it == null }) // suci di waktu Maghrib: tidak ada pasangan
    }

    @Test
    fun `suci di waktu Ashar - Dzuhur udzur diberi penanda, Ashar terbuka`() {
        val p = Periode("cuti-1", ms("2026-11-15T10:00"), ms("2026-11-20T16:00"))
        val r = ModeCutiPerJam.rencana(listOf(p), slots(hari), ms("2026-11-20T16:30"))
        assertEquals(setOf(Detail.SUBUH, Detail.DZUHUR), r.udzur.detail())
        assertEquals(ModeCutiPerJam.SUCI_DI_TENGAH_WAKTU, r.udzur.entries.single { it.key.detail == Detail.DZUHUR }.value)
        assertNull(r.udzur.entries.single { it.key.detail == Detail.SUBUH }.value)
    }

    @Test
    fun `suci lewat tengah malam di waktu Isya - Maghrib kemarin diberi penanda, Isya terbuka`() {
        val p = Periode("cuti-1", ms("2026-11-15T10:00"), ms("2026-11-21T01:00"))
        val r = ModeCutiPerJam.rencana(listOf(p), slots(hari), ms("2026-11-21T01:30"))
        assertEquals(setOf(Detail.SUBUH, Detail.DZUHUR, Detail.ASHAR, Detail.MAGHRIB), r.udzur.detail())
        assertEquals(ModeCutiPerJam.SUCI_DI_TENGAH_WAKTU, r.udzur.entries.single { it.key.detail == Detail.MAGHRIB }.value)
    }

    @Test
    fun `haid mulai dan selesai di waktu yang sama - tidak ditanya, tidak udzur`() {
        val p = Periode("cuti-1", ms("2026-11-20T16:00"), ms("2026-11-20T16:10"))
        val r = ModeCutiPerJam.rencana(listOf(p), slots(hari), ms("2026-11-20T21:00"))
        assertTrue(r.udzur.isEmpty())
        assertTrue(r.tanyaHaid.isEmpty())
    }

    @Test
    fun `sholat sejak suci - waktu yang dilalui dalam keadaan suci sampai sekarang`() {
        val p = Periode("cuti-1", ms("2026-11-15T10:00"), ms("2026-11-20T16:00"))
        val list = ModeCutiPerJam.waktuSejakSuci(p, slots(hari), ms("2026-11-20T20:00"))
        assertEquals(listOf(Detail.ASHAR, Detail.MAGHRIB, Detail.ISYA), list.map { it.detail })
        // Jam bawaan: adzan, tetapi tidak sebelum jam suci.
        assertEquals(ms("2026-11-20T16:00"), ModeCutiPerJam.jamBawaan(list[0], p.selesaiMs))
        assertEquals(ms("2026-11-20T17:51"), ModeCutiPerJam.jamBawaan(list[1], p.selesaiMs))
        // Suci = sekarang: tidak ada yang ditanyakan.
        assertTrue(ModeCutiPerJam.waktuSejakSuci(p.copy(selesaiMs = ms("2026-11-20T20:00")), slots(hari), ms("2026-11-20T20:00")).isEmpty())
    }

    @Test
    fun `store - mulai, selesai, tumpang tindih ditolak, bertahan setelah dibaca ulang`() {
        val prefs = FakeSharedPreferences()
        val store = PeriodeCutiStore(prefs)
        val now = ms("2026-11-20T12:00")
        assertNull(store.mulai(now + 60_000, now)) // masa depan
        val p = store.mulai(ms("2026-11-20T08:00"), now)!!
        assertEquals("cuti-${ms("2026-11-20T08:00")}", p.id)
        assertNull(store.mulai(ms("2026-11-20T09:00"), now)) // masih berlangsung
        assertNull(store.selesai(ms("2026-11-20T07:00"), now)) // sebelum mulai
        assertNull(store.selesai(now + 1, now)) // masa depan
        val s = store.selesai(ms("2026-11-20T11:00"), now)!!
        assertNull(store.aktif())
        assertNull(store.mulai(ms("2026-11-20T10:00"), now)) // tumpang tindih dengan periode tadi
        assertNotNull(store.mulai(ms("2026-11-20T11:30"), now))
        val baca = PeriodeCutiStore(prefs).semua()
        assertEquals(listOf(s, store.aktif()), baca.map { it.periode })
        assertTrue(baca.none { it.terkirim })
        store.tandaiTerkirim(s)
        assertTrue(PeriodeCutiStore(prefs).semua().first().terkirim)
        store.hapus(s.id)
        assertEquals(setOf(s.id), store.hapusanTertunda())
        assertEquals(1, store.periode().size)
    }

    @Test
    fun `koreksi Paket 2 - slot dari jam bawaan ditandai (Isya ikut bila Subuh besok bawaan)`() {
        val biasa = ModeCutiPerJam.slotHari(hari, jadwal, wib, jadwal)
        assertTrue(biasa.none { it.jadwalBawaan })
        val bawaan = ModeCutiPerJam.slotHari(hari, jadwal, wib, jadwal, bawaan = true)
        assertTrue(bawaan.all { it.jadwalBawaan })
        val besokBawaan = ModeCutiPerJam.slotHari(hari, jadwal, wib, jadwal, bawaan = false, besokBawaan = true)
        assertEquals(listOf(Detail.ISYA), besokBawaan.filter { it.jadwalBawaan }.map { it.detail })
    }

    @Test
    fun `koreksi Paket 2 - penanda jadwal bawaan periode tersimpan, baris lama 4 kolom tetap terbaca`() {
        val prefs = FakeSharedPreferences()
        val store = PeriodeCutiStore(prefs)
        val now = ms("2026-11-20T12:00")
        store.mulai(ms("2026-11-20T08:00"), now, jadwalBawaan = false)
        store.selesai(ms("2026-11-20T11:00"), now, jadwalBawaan = true) // jam suci memakai jam bawaan
        assertTrue(PeriodeCutiStore(prefs).semua().single().jadwalBawaan)
        // Format Paket 2 awal (tanpa kolom terakhir).
        prefs.edit().putString(PeriodeCutiStore.KEY, "cuti-1|1|2|1").apply()
        val lama = PeriodeCutiStore(prefs).semua().single()
        assertEquals(ModeCutiPerJam.Periode("cuti-1", 1, 2), lama.periode)
        assertTrue(lama.terkirim)
        assertTrue(!lama.jadwalBawaan)
    }
}
