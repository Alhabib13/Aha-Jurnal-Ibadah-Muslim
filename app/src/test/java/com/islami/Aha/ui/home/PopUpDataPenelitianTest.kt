package com.islami.Aha.ui.home

import com.islami.Aha.data.research.ResearchLogRepository
import com.islami.Aha.data.research.ResearchSchema.Profil
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Q2: pop-up "Lengkapi data penelitian" untuk peserta lama; Q1.5: akun anonim hanya boleh di build debug. */
class PopUpDataPenelitianTest {
    private val hari = 24L * 60 * 60 * 1000
    private val t0 = 1_800_000_000_000L
    private fun perlu(setuju: Boolean? = true, umur: Int? = null, kab: String? = null, n: Int = 0, terakhir: Long = 0, now: Long = t0) =
        HomeViewModel.perluPopUpDataPenelitian(setuju, umur, kab, n, terakhir, now)

    @Test
    fun `tampil untuk peserta lama tanpa umur atau domisili`() {
        assertTrue(perlu())
        assertTrue(perlu(umur = 22))            // domisili kosong
        assertTrue(perlu(kab = "Kota Kediri")) // umur kosong
        assertFalse(perlu(umur = 22, kab = "Kota Kediri"))
        assertFalse(perlu(setuju = false))
        assertFalse(perlu(setuju = null))
    }

    @Test
    fun `setelah Nanti paling cepat 3 hari lagi, paling banyak 3 kali`() {
        assertFalse(perlu(n = 1, terakhir = t0, now = t0 + 3 * hari - 1))
        assertTrue(perlu(n = 1, terakhir = t0, now = t0 + 3 * hari))
        assertTrue(perlu(n = 2, terakhir = t0, now = t0 + 10 * hari))
        assertFalse(perlu(n = 3, terakhir = t0, now = t0 + 30 * hari))
    }

    @Test
    fun `sejak 1_3_2 akun anonim boleh ikut penelitian, tanpa akun Firebase tidak`() {
        assertTrue(ResearchLogRepository.ANONIM_BOLEH_IKUT) // rilis dan debug
        assertTrue(ResearchLogRepository.akunBoleh(Profil.LOGIN_GOOGLE, anonimBoleh = false))
        assertTrue(ResearchLogRepository.akunBoleh(Profil.LOGIN_EMAIL, anonimBoleh = false))
        assertTrue(ResearchLogRepository.akunBoleh(Profil.LOGIN_ANONIM, ResearchLogRepository.ANONIM_BOLEH_IKUT))
        assertFalse(ResearchLogRepository.akunBoleh(Profil.LOGIN_ANONIM, anonimBoleh = false))
        assertFalse(ResearchLogRepository.akunBoleh(null, ResearchLogRepository.ANONIM_BOLEH_IKUT))
    }
    @Test
    fun `teks pop-up hanya menyebut data yang kosong`() {
        val k = HomeViewModel.dataPenelitianKosong(22, com.islami.Aha.util.StatusAktivitas.entries.first(), null)
        org.junit.Assert.assertEquals(listOf("kab/kota"), k)
        org.junit.Assert.assertEquals("kab/kota", com.islami.Aha.ui.home.components.teksDataKosong(k))
        org.junit.Assert.assertEquals("umur dan kab/kota", com.islami.Aha.ui.home.components.teksDataKosong(
            HomeViewModel.dataPenelitianKosong(null, com.islami.Aha.util.StatusAktivitas.entries.first(), "")))
        org.junit.Assert.assertEquals("umur, kesibukan, dan kab/kota", com.islami.Aha.ui.home.components.teksDataKosong(
            HomeViewModel.dataPenelitianKosong(null, null, null)))
    }
}
