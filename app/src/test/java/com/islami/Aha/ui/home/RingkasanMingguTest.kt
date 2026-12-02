package com.islami.Aha.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class RingkasanMingguTest {
    private val rabu = LocalDate.of(2026, 12, 2)
    private fun hari(t: String, n: Int) = List(n) { LocalDate.parse(t) }

    @Test
    fun `minggu ini dibanding hari yang sama minggu lalu`() {
        val data = hari("2026-11-30", 5) + hari("2026-12-01", 3) + hari("2026-12-02", 2) + // Sen-Rab ini: 10
            hari("2026-11-23", 4) + hari("2026-11-25", 3) + // Sen-Rab lalu: 7
            hari("2026-11-26", 5) // Kamis lalu: di luar pembanding
        val r = RingkasanMinggu.hitung(data, rabu)!!
        assertEquals(false, r.mingguLalu)
        assertEquals(10, r.dikerjakan)
        assertEquals(3, r.selisih)
        assertEquals(1, r.hariLengkap)
    }

    @Test
    fun `Senin menampilkan minggu lalu utuh`() {
        val senin = LocalDate.of(2026, 12, 7)
        val r = RingkasanMinggu.hitung(hari("2026-12-01", 5) + hari("2026-11-24", 2), senin)!!
        assertTrue(r.mingguLalu)
        assertEquals(5, r.dikerjakan)
        assertEquals(3, r.selisih)
    }

    @Test
    fun `tanpa pembanding selisih kosong, tanpa data tidak tampil`() {
        assertNull(RingkasanMinggu.hitung(hari("2026-12-02", 2), rabu)!!.selisih)
        assertNull(RingkasanMinggu.hitung(emptyList(), rabu))
    }
}
