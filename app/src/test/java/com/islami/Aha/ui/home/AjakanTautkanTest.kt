package com.islami.Aha.ui.home

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AjakanTautkanTest {
    private val hari = 24 * 60 * 60_000L
    private val now = 100 * hari

    private fun perlu(perlu: Boolean = true, popUpLain: Boolean = false, jumlah: Int = 0, terakhir: Long = 0L) =
        HomeViewModel.perluAjakanTautkan(perlu, popUpLain, jumlah, terakhir, now)

    @Test
    fun `tampil pertama kali untuk peserta anonim`() = assertTrue(perlu())

    @Test
    fun `tidak tampil bila akun sudah boleh ikut penelitian`() = assertFalse(perlu(perlu = false))

    @Test
    fun `tidak bersamaan dengan pop-up lain`() = assertFalse(perlu(popUpLain = true))

    @Test
    fun `jeda 3 hari dan paling banyak 2 kali`() {
        assertFalse(perlu(jumlah = 1, terakhir = now - 2 * hari))
        assertTrue(perlu(jumlah = 1, terakhir = now - 3 * hari))
        assertFalse(perlu(jumlah = 2, terakhir = now - 30 * hari))
    }
}
