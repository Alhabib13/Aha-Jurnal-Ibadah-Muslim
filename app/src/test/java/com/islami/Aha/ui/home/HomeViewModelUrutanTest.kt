package com.islami.Aha.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * init HomeViewModel langsung menjalankan coroutine (Main.immediate) dan refreshLocation(). Properti kelas yang
 * dideklarasikan SESUDAH init masih null saat itu (crash Beranda Paket 2; NPE jadwal tanpa lokasi 23 Nov 2026).
 */
class HomeViewModelUrutanTest {
    @Test
    fun `tidak ada properti kelas yang dideklarasikan sesudah init`() {
        val baris = File("src/main/java/com/islami/Aha/ui/home/HomeViewModel.kt").readLines()
        val init = baris.indexOfFirst { it == "    init {" }
        val sesudah = baris.drop(init).filter { Regex("^    (private |internal |protected )?(val|var|lateinit var) ").containsMatchIn(it) }
        assertEquals(emptyList<String>(), sesudah)
    }
}
