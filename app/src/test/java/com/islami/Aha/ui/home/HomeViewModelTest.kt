package com.islami.Aha.ui.home

import com.islami.Aha.data.model.Habit
import com.islami.Aha.domain.model.SunnahHabit
import com.islami.Aha.ui.addhabit.SunnahCategoryType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeViewModelTest {

    // ===================== Default State =====================

    @Test
    fun `default state keeps expected base values`() {
        val state = HomeUiState()
        assertEquals("Memuat lokasi...", state.location)
        assertEquals("Sholat", state.selectedMainCategory)
        assertEquals(0, state.selectedSubTabIndex)
        assertTrue(state.isLoading)
    }

    // ===================== Sub Tab Categories =====================

    @Test
    fun `sholat category has fardhu and sunnah sub tabs`() {
        val state = HomeUiState(
            selectedMainCategory = "Sholat",
            isRamadanMonth = false
        )
        assertEquals(listOf("Sholat Fardhu", "Sholat Sunnah"), state.subTabCategories)
    }

    @Test
    fun `sholat category adds tarawih tab when ramadan and enabled`() {
        val state = HomeUiState(
            selectedMainCategory = "Sholat",
            isRamadanMonth = true,
            sholatTarawihEnabled = true
        )
        assertEquals(
            listOf("Sholat Fardhu", "Sholat Sunnah", "Sholat Tarawih"),
            state.subTabCategories
        )
    }

    @Test
    fun `puasa category shows sunnah tab before wajib tab`() {
        // Urutan Sunnah lalu Wajib adalah keputusan produk sejak v1.1.1.
        val state = HomeUiState(selectedMainCategory = "Puasa")
        assertEquals(listOf("Puasa Sunnah", "Puasa Wajib"), state.subTabCategories)
    }

    @Test
    fun `dzikir category has empty sub tabs`() {
        val state = HomeUiState(selectedMainCategory = "Dzikir")
        assertTrue(state.subTabCategories.isEmpty())
    }

    // ===================== Dzikir & Tilawah (v1.2.0, bukan lagi "segera hadir") =====================

    private fun dz(id: String, sesi: Int, waktu: String = "Pagi") =
        DzikirHabitUi(id, "dzikir_pagi", "Dzikir pagi", waktu, null, sesi, if (sesi > 0) "05.10" else null)

    @Test
    fun `dzikir ratio follows user's dzikir habits, sessions count once per habit`() {
        val state = HomeUiState(
            selectedMainCategory = "Dzikir",
            dzikirHabits = listOf(dz("a", 3), dz("b", 0), dz("c", 1, waktu = "Kapan saja"))
        )
        assertFalse(state.isComingSoon)
        assertEquals(2, state.completedHabitsCount)
        // Habit ber-waktu "bebas" tetap masuk penyebut.
        assertEquals(3, state.totalHabitsCount)
        assertEquals("2/3", state.getCategoryBadge("Dzikir"))
    }

    @Test
    fun `no dzikir habit shows neutral entry, never a 0 of 0 badge`() {
        val state = HomeUiState(selectedMainCategory = "Dzikir")
        assertEquals("Belum ada", state.getCategoryBadge("Dzikir"))
        assertEquals(0, state.dzikirTotalCount)
        assertFalse(state.isComingSoon)
    }

    @Test
    fun `tilawah is available and sums session pages`() {
        val state = HomeUiState(
            selectedMainCategory = "Tilawah",
            tilawahSessions = listOf(TilawahSessionUi("a", "bacaan_harian", 3, 20, 1, "05.00"), TilawahSessionUi("b", "hafalan", 2, 5, 30, "20.00"))
        )
        assertFalse(state.isComingSoon)
        assertEquals(5, state.tilawahHalamanToday)
        assertEquals("5 hlm", state.getCategoryBadge("Tilawah"))
    }

    @Test
    fun `dzikir and tilawah stay visible in haidh mode`() {
        val state = HomeUiState(isHaidhMode = true, dzikirHabits = listOf(dz("a", 1), dz("b", 0)))
        assertEquals("1/2", state.getCategoryBadge("Dzikir"))
        assertEquals("Belum dicatat", state.getCategoryBadge("Tilawah"))
    }

    @Test
    fun `sholat is not coming soon`() {
        val state = HomeUiState(selectedMainCategory = "Sholat")
        assertFalse(state.isComingSoon)
    }

    // ===================== Filtered Habits =====================

    private val sampleHabits = listOf(
        Habit(id = 1, name = "Subuh", category = "Sholat Fardhu", icon = "sunrise", description = ""),
        Habit(id = 2, name = "Sholat Dzuhur", category = "Sholat Fardhu", icon = "sun", description = ""),
        Habit(id = 3, name = "Dhuha", category = "Sholat Sunnah", icon = "sun", description = ""),
        Habit(id = 4, name = "Ramadan", category = "Puasa Wajib", icon = "plate", description = ""),
        Habit(id = 5, name = "Senin", category = "Puasa Sunnah", icon = "moon", description = "")
    )

    @Test
    fun `filtered habits returns sholat fardhu for sholat tab 0`() {
        val state = HomeUiState(
            selectedMainCategory = "Sholat",
            selectedSubTabIndex = 0,
            allHabits = sampleHabits
        )
        assertEquals(2, state.filteredHabits.size)
        assertTrue(state.filteredHabits.all { it.category == "Sholat Fardhu" })
    }

    @Test
    fun `filtered habits returns sholat sunnah for sholat tab 1`() {
        val state = HomeUiState(
            selectedMainCategory = "Sholat",
            selectedSubTabIndex = 1,
            allHabits = sampleHabits
        )
        assertEquals(1, state.filteredHabits.size)
        assertEquals("Dhuha", state.filteredHabits.first().name)
    }

    @Test
    fun `filtered habits returns puasa sunnah for tab 0 and puasa wajib for tab 1`() {
        val sunnah = HomeUiState(
            selectedMainCategory = "Puasa",
            selectedSubTabIndex = 0,
            allHabits = sampleHabits,
            isRamadanMonth = true
        )
        assertEquals(listOf("Senin"), sunnah.filteredHabits.map { it.name })
        val wajib = sunnah.copy(selectedSubTabIndex = 1)
        assertEquals(listOf("Ramadan"), wajib.filteredHabits.map { it.name })
    }

    @Test
    fun `filtered habits returns empty for dzikir category`() {
        val state = HomeUiState(
            selectedMainCategory = "Dzikir",
            selectedSubTabIndex = 0,
            allHabits = sampleHabits
        )
        assertTrue(state.filteredHabits.isEmpty())
    }

    // ===================== Filtered Sunnah Habits =====================

    private val sampleSunnahHabits = listOf(
        SunnahHabit(id = "1", name = "Tahajud", category = SunnahCategoryType.SHOLAT, isCompletedToday = true),
        SunnahHabit(id = "2", name = "Istikharah", category = SunnahCategoryType.SHOLAT),
        SunnahHabit(id = "3", name = "Senin Kamis", category = SunnahCategoryType.PUASA, isCompletedToday = true)
    )

    @Test
    fun `filtered sunnah habits returns sholat sunnah on sholat tab 1`() {
        val state = HomeUiState(
            selectedMainCategory = "Sholat",
            selectedSubTabIndex = 1,
            sunnahHabits = sampleSunnahHabits
        )
        assertEquals(2, state.filteredSunnahHabits.size)
        assertTrue(state.filteredSunnahHabits.all { it.category == SunnahCategoryType.SHOLAT })
    }

    @Test
    fun `filtered sunnah habits returns puasa sunnah on puasa tab 0 (Sunnah tampil pertama)`() {
        val state = HomeUiState(
            selectedMainCategory = "Puasa",
            selectedSubTabIndex = 0,
            sunnahHabits = sampleSunnahHabits
        )
        assertEquals(1, state.filteredSunnahHabits.size)
        assertEquals("Senin Kamis", state.filteredSunnahHabits.first().name)
    }

    @Test
    fun `tab Wajib (Ramadan) di Puasa tidak menampilkan puasa sunnah`() {
        val state = HomeUiState(selectedMainCategory = "Puasa", selectedSubTabIndex = 1, sunnahHabits = sampleSunnahHabits)
        assertEquals("Puasa Wajib", state.subTabCategories[1])
        assertTrue(state.filteredSunnahHabits.isEmpty())
    }

    @Test
    fun `filtered sunnah habits returns empty on fardhu tab`() {
        val state = HomeUiState(
            selectedMainCategory = "Sholat",
            selectedSubTabIndex = 0,
            sunnahHabits = sampleSunnahHabits
        )
        assertTrue(state.filteredSunnahHabits.isEmpty())
    }

    // ===================== Completed & Total Counts =====================

    @Test
    fun `completed count includes both fardhu and sunnah`() {
        val state = HomeUiState(
            selectedMainCategory = "Sholat",
            selectedSubTabIndex = 1,
            allHabits = listOf(
                Habit(id = 3, name = "Dhuha", category = "Sholat Sunnah", icon = "sun", description = "", isCompleted = true)
            ),
            sunnahHabits = sampleSunnahHabits
        )
        // 1 fardhu habit completed + 1 sunnah completed (Tahajud)
        assertEquals(2, state.completedHabitsCount)
        assertEquals(3, state.totalHabitsCount) // 1 fardhu + 2 sunnah
    }

    // ===================== Category Badge =====================

    @Test
    fun `getCategoryBadge for sholat shows correct counts`() {
        val state = HomeUiState(
            allHabits = listOf(
                Habit(id = 1, name = "Subuh", category = "Sholat Fardhu", icon = "sunrise", description = "", isCompleted = true),
                Habit(id = 2, name = "Sholat Dzuhur", category = "Sholat Fardhu", icon = "sun", description = ""),
                Habit(id = 3, name = "Dhuha", category = "Sholat Sunnah", icon = "sun", description = "", isCompleted = true)
            ),
            sunnahHabits = listOf(
                SunnahHabit(id = "1", name = "Tahajud", category = SunnahCategoryType.SHOLAT, isCompletedToday = true)
            )
        )
        assertEquals("3/4", state.getCategoryBadge("Sholat"))
    }

    @Test
    fun `getCategoryBadge for puasa shows correct counts`() {
        val state = HomeUiState(
            allHabits = listOf(
                Habit(id = 4, name = "Ramadan", category = "Puasa Wajib", icon = "plate", description = "", isCompleted = true)
            ),
            sunnahHabits = listOf(
                SunnahHabit(id = "3", name = "Senin Kamis", category = SunnahCategoryType.PUASA)
            ),
            isRamadanMonth = true
        )
        assertEquals("1/2", state.getCategoryBadge("Puasa"))
    }

    @Test
    fun `getCategoryBadge for dzikir returns habit progress`() {
        val state = HomeUiState(dzikirHabits = listOf(dz("a", 0)))
        assertEquals("0/1", state.getCategoryBadge("Dzikir"))
    }

    // ===================== Display Names =====================

    @Test
    fun `puasa sub tab display names include ramadan label`() {
        val state = HomeUiState(selectedMainCategory = "Puasa")
        assertEquals(listOf("Sunnah", "Wajib (Ramadan)"), state.subTabDisplayNames)
    }

    // ===================== Tidak ada angka saat penyebut nol / Mode Cuti =====================

    @Test
    fun `puasa badge without any puasa habit says belum ada, not 0 of 0`() {
        val state = HomeUiState(isRamadanMonth = false, allHabits = sampleHabits.filter { it.category.startsWith("Sholat") })
        assertEquals("Belum ada", state.getCategoryBadge("Puasa"))
    }

    @Test
    fun `sholat header during mode cuti shows state, never a count`() {
        val state = HomeUiState(selectedMainCategory = "Sholat", isHaidhMode = true, allHabits = sampleHabits)
        // Paket 2: kartu fardhu tetap tampil (status per waktu sholat); sub-tab sunnah tetap kosong.
        assertEquals(sampleHabits.count { it.category == "Sholat Fardhu" }, state.totalHabitsCount)
        assertEquals(0, state.copy(selectedSubTabIndex = 1).totalHabitsCount)
        assertEquals("Mode Cuti aktif", state.habitHeaderLabel)
        assertEquals("Mode Cuti aktif", state.copy(selectedMainCategory = "Puasa").habitHeaderLabel)
    }

    @Test
    fun `header with zero denominator says belum ada, otherwise uses the count`() {
        val kosong = HomeUiState(selectedMainCategory = "Sholat", selectedSubTabIndex = 1)
        assertEquals("Belum ada", kosong.habitHeaderLabel)
        val isi = HomeUiState(selectedMainCategory = "Sholat", selectedSubTabIndex = 0, allHabits = sampleHabits)
        assertEquals(isi.getCategoryBadge("Sholat") + " selesai", isi.habitHeaderLabel)
    }

    @Test
    fun `sholat header counts the whole category on every sub-tab`() {
        val fardhu = HomeUiState(selectedMainCategory = "Sholat", selectedSubTabIndex = 0, allHabits = sampleHabits)
        val sunnah = fardhu.copy(selectedSubTabIndex = 1)
        // Sub-tab berbeda menghitung isi berbeda, tetapi label kepala tetap seluruh kategori.
        org.junit.Assert.assertNotEquals(fardhu.totalHabitsCount, sunnah.totalHabitsCount)
        assertEquals(fardhu.habitHeaderLabel, sunnah.habitHeaderLabel)
    }

    @Test
    fun `tilawah without a session today says belum dicatat, never zero pages`() {
        val kosong = HomeUiState(selectedMainCategory = "Tilawah")
        assertEquals("Belum dicatat", kosong.getCategoryBadge("Tilawah"))
        assertEquals("Belum dicatat", kosong.habitHeaderLabel)
        val isi = kosong.copy(tilawahSessions = listOf(TilawahSessionUi("a", "hafalan", 2, 9, 30, "20.00")))
        assertEquals("2 hlm", isi.getCategoryBadge("Tilawah"))
        assertEquals("2 halaman", isi.habitHeaderLabel)
    }
}
