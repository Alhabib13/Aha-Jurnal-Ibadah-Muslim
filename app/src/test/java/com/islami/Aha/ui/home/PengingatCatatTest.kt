package com.islami.Aha.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class PengingatCatatTest {
    private val kamis = LocalDate.of(2026, 12, 10)

    @Test
    fun `kemarin diingatkan hanya bila kosong, pernah mencatat sebelumnya, bukan cuti, belum ditutup`() {
        val lama = listOf("2026-12-07", "2026-12-08")
        assertEquals("2026-12-09", PengingatCatat.kemarinPerluDiingatkan(kamis, lama, emptySet(), null))
        assertNull(PengingatCatat.kemarinPerluDiingatkan(kamis, lama + "2026-12-09", emptySet(), null)) // sudah tercatat
        assertNull(PengingatCatat.kemarinPerluDiingatkan(kamis, emptyList(), emptySet(), null))         // pengguna baru
        assertNull(PengingatCatat.kemarinPerluDiingatkan(kamis, listOf("2026-12-10"), emptySet(), null)) // baru mulai hari ini
        assertNull(PengingatCatat.kemarinPerluDiingatkan(kamis, lama, setOf("2026-12-09"), null))       // Mode Cuti
        assertNull(PengingatCatat.kemarinPerluDiingatkan(kamis, lama, emptySet(), "2026-12-09"))        // ditutup
        assertEquals("2026-12-09", PengingatCatat.kemarinPerluDiingatkan(kamis, lama, emptySet(), "2026-12-08"))
    }

    @Test
    fun `pop-up data mendapat satu kesempatan lagi setelah 1_3_2`() {
        assertEquals(2, PengingatCatat.jumlahPopUpPutaranBaru(3, 3))
        assertEquals(2, PengingatCatat.jumlahPopUpPutaranBaru(5, 3))
        assertEquals(1, PengingatCatat.jumlahPopUpPutaranBaru(1, 3))
        assertEquals(0, PengingatCatat.jumlahPopUpPutaranBaru(0, 3))
    }

    @Test
    fun `kemarin didahulukan dari banner izin notifikasi`() {
        assertEquals(BannerBeranda.KEMARIN_BELUM_TERCATAT, pilihBannerBeranda(false, true, true, false, false, true, false, false, kemarinBelumTercatat = true))
        assertEquals(BannerBeranda.TAUTKAN_AKUN, pilihBannerBeranda(true, true, false, false, false, true, false, false, kemarinBelumTercatat = true))
        assertEquals(BannerBeranda.IZIN_NOTIFIKASI, pilihBannerBeranda(false, true, false, false, false, true, false, false))
    }
}
