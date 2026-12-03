package com.islami.Aha.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RuteInsetTest {
    @Test
    fun `layar penuh dan onboarding mengurus inset sendiri`() {
        assertEquals(
            setOf("onboarding", "ikut_penelitian", "lengkapi_profil", "panduan_pengingat", "tutorial", "pilih_domisili", "pilih_kota_jadwal"),
            ruteInsetSendiri
        )
        // Layar dengan bilah bawah memakai inset Scaffold.
        assertTrue((ruteInsetSendiri intersect bottomNavRoutes).isEmpty())
    }

    /** Jendela dialog selayar terpotong di Android 15+ (edge-to-edge dipaksakan): pakai LayarPenuh. */
    @Test
    fun `tidak ada dialog selayar penuh di kode`() {
        File("src/main/java").walk().filter { it.extension == "kt" }.forEach {
            assertFalse(it.path, it.readText().contains("usePlatformDefaultWidth = false"))
        }
    }
}
