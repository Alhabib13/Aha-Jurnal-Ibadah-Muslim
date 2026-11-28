package com.islami.Aha.data.research

import com.islami.Aha.ui.home.HomeUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Satu konstanta ModeCutiPolicy.TILAWAH_SAAT_CUTI untuk kartu, pencatatan, pengingat, dan banner. */
class ModeCutiTilawahTest {
    private val saatCuti = ModeCutiPolicy.TILAWAH_SAAT_CUTI

    @Test
    fun `keputusan 22 Nov 2026 - tilawah disembunyikan selama Mode Cuti`() {
        assertFalse(saatCuti)
    }

    @Test
    fun `tilawah dan iqro mengikuti konstanta, di luar Mode Cuti selalu aktif`() {
        listOf(ResearchSchema.Jenis.TILAWAH, ResearchSchema.Jenis.IQRO).forEach {
            assertEquals(saatCuti, ModeCutiPolicy.aktif(it, modeCutiAktif = true))
            assertTrue(ModeCutiPolicy.aktif(it, modeCutiAktif = false))
        }
        // Hafalan & murajaah adalah detail dari jenis tilawah, jadi ikut konstanta yang sama.
        assertTrue(
            ResearchSchema.DETAIL_PER_JENIS.getValue(ResearchSchema.Jenis.TILAWAH)
                .containsAll(setOf(ResearchSchema.Detail.HAFALAN, ResearchSchema.Detail.MURAJAAH))
        )
    }

    @Test
    fun `kartu tilawah hilang saat Mode Cuti, kategori lain tetap`() {
        val cuti = HomeUiState().copy(isHaidhMode = true)
        assertEquals(saatCuti, cuti.kategoriTampil("Tilawah"))
        listOf("Sholat", "Puasa", "Dzikir").forEach { assertTrue(it, cuti.kategoriTampil(it)) }
        assertTrue(HomeUiState().copy(isHaidhMode = false).kategoriTampil("Tilawah"))
    }

    @Test
    fun `Mode Cuti dinyalakan saat Tilawah dipilih memindah ke Dzikir`() {
        val s = HomeUiState().copy(selectedMainCategory = "Tilawah", selectedSubTabIndex = 1).denganModeCuti(true)
        assertTrue(s.isHaidhMode)
        assertEquals(if (saatCuti) "Tilawah" else "Dzikir", s.selectedMainCategory)
        if (!saatCuti) assertEquals(0, s.selectedSubTabIndex)
        assertEquals("Sholat", HomeUiState().copy(selectedMainCategory = "Sholat").denganModeCuti(true).selectedMainCategory)
        assertEquals("Tilawah", HomeUiState().copy(selectedMainCategory = "Tilawah").denganModeCuti(false).selectedMainCategory)
    }

    @Test
    fun `pengingat tilawah, hafalan, murajaah, iqro ikut konstanta`() {
        listOf("Tilawah pagi", "Hafalan", "Murajaah juz 30", "Iqro").forEach {
            assertEquals(it, saatCuti, ModeCutiPolicy.pengingatAktif(it, modeCutiAktif = true))
            assertTrue(it, ModeCutiPolicy.pengingatAktif(it, modeCutiAktif = false))
        }
        assertFalse(ModeCutiPolicy.pengingatAktif("Sholat Subuh", true))
        assertFalse(ModeCutiPolicy.pengingatAktif("Puasa Senin Kamis", true))
        assertTrue(ModeCutiPolicy.pengingatAktif("Dzikir pagi", true))
    }

    @Test
    fun `teks banner hanya menyebut yang masih bisa dicatat`() {
        assertEquals(
            if (saatCuti) "Dzikir dan tilawah tetap bisa dicatat" else "Dzikir tetap bisa dicatat",
            ModeCutiPolicy.teksTetapDicatat()
        )
    }
}
