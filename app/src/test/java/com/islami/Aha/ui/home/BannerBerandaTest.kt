package com.islami.Aha.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BannerBerandaTest {
    private fun pilih(
        tautkan: Boolean = false, notif: Boolean = false, ikut: Boolean = false, profil: Boolean = false,
        bannerLokasi: Boolean = false, izinLokasi: Boolean = true, pilihKota: Boolean = false, perkiraan: Boolean = false
    ) = pilihBannerBeranda(tautkan, notif, ikut, profil, bannerLokasi, izinLokasi, pilihKota, perkiraan)

    @Test
    fun `tidak ada yang perlu, tidak ada banner`() = assertNull(pilih())

    @Test
    fun `hanya satu banner, urut kepentingan`() {
        val semua = pilih(true, true, true, true, true, false, true, true)
        assertEquals(BannerBeranda.TAUTKAN_AKUN, semua)
        assertEquals(BannerBeranda.IZIN_NOTIFIKASI, pilih(notif = true, ikut = true, perkiraan = true))
        assertEquals(BannerBeranda.IKUT_PENELITIAN, pilih(ikut = true, profil = true, perkiraan = true))
        assertEquals(BannerBeranda.LENGKAPI_PROFIL, pilih(profil = true, bannerLokasi = true, izinLokasi = false))
    }

    @Test
    fun `lokasi paling akhir dan digabung bila jadwal perkiraan`() {
        assertEquals(BannerBeranda.LOKASI_ATAU_KOTA, pilih(bannerLokasi = true, izinLokasi = false, perkiraan = true))
        assertEquals(BannerBeranda.PILIH_KOTA, pilih(pilihKota = true))
        assertEquals(BannerBeranda.JADWAL_PERKIRAAN, pilih(perkiraan = true))
        assertEquals(BannerBeranda.IZIN_LOKASI, pilih(bannerLokasi = true, izinLokasi = false))
    }
}
