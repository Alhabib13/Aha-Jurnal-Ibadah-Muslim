package com.islami.Aha.ui.home

import com.islami.Aha.data.model.Habit
import com.islami.Aha.data.research.ResearchSchema.Detail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** R6.2: pertanyaan alasan tertinggal untuk kelima sholat wajib (dan Jumat), lewat Tertinggal maupun qadha. */
class PertanyaanAlasanTest {
    @Test
    fun `alasan ditanyakan untuk lima waktu dan Jumat`() {
        for ((nama, detail) in listOf(
            "Sholat Subuh" to Detail.SUBUH, "Sholat Dzuhur" to Detail.DZUHUR, "Sholat Jumat" to Detail.JUMAT,
            "Sholat Ashar" to Detail.ASHAR, "Sholat Maghrib" to Detail.MAGHRIB, "Sholat Isya" to Detail.ISYA
        )) {
            val h = Habit(id = 1, name = nama, category = "Sholat Fardhu", icon = "", description = "")
            assertEquals(nama, PertanyaanSholat.Alasan(h), HomeViewModel.pertanyaanAlasan(h, detail, perlu = true))
            // Dicentang "tepat waktu, baru sempat mencatat": tidak ditanya alasan.
            assertNull(nama, HomeViewModel.pertanyaanAlasan(h, detail, perlu = false))
        }
        // Bukan sholat wajib: tidak ditanya.
        val dhuha = Habit(id = 2, name = "Dhuha", category = "Sholat Sunnah", icon = "", description = "")
        assertNull(HomeViewModel.pertanyaanAlasan(dhuha, null, perlu = true))
    }
}
