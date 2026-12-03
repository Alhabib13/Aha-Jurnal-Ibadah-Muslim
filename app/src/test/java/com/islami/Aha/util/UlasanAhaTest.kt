package com.islami.Aha.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UlasanAhaTest {

    @Test
    fun `belum cukup hari aktif tidak diminta`() {
        assertFalse(UlasanAha.perluMinta(sudahDiminta = false, hariAktif = UlasanAha.HARI_AKTIF_MIN - 1))
    }

    @Test
    fun `cukup hari aktif dan belum pernah diminta`() {
        assertTrue(UlasanAha.perluMinta(sudahDiminta = false, hariAktif = UlasanAha.HARI_AKTIF_MIN))
    }

    @Test
    fun `sudah pernah diminta tidak diminta lagi`() {
        assertFalse(UlasanAha.perluMinta(sudahDiminta = true, hariAktif = 30))
    }
}
