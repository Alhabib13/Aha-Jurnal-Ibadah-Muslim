package com.islami.Aha.util

import com.islami.Aha.data.research.ResearchSchema
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TahapSholatTest {
    private val menit = 60_000L
    private val adzan = 1_000_000_000L

    @Test
    fun `pertanyaan dikirim 25 menit setelah adzan`() {
        assertEquals(adzan + 25 * menit, TahapSholat.waktuTanya(adzan, adzan + 180 * menit))
    }

    @Test
    fun `pertanyaan tetap dikirim tanpa jadwal`() {
        assertEquals(adzan + 25 * menit, TahapSholat.waktuTanya(adzan, null))
    }

    @Test
    fun `pertanyaan tidak dikirim bila sisa waktunya kurang dari 10 menit`() {
        assertNull(TahapSholat.waktuTanya(adzan, adzan + 34 * menit))
        assertEquals(adzan + 25 * menit, TahapSholat.waktuTanya(adzan, adzan + 35 * menit))
    }

    @Test
    fun `pengingat terakhir 30 menit sebelum waktunya habis`() {
        val akhir = adzan + 180 * menit
        assertEquals(akhir - 30 * menit, TahapSholat.waktuAkhir(adzan + 25 * menit, akhir))
    }

    @Test
    fun `pengingat terakhir dilewati bila terlalu mepet atau tanpa jadwal`() {
        val akhir = adzan + 60 * menit
        // Belum ditekan 25 menit setelah adzan: pengingat jatuh 30 menit lagi -> tetap dikirim.
        assertEquals(akhir - 30 * menit, TahapSholat.waktuAkhir(adzan + 5 * menit, akhir))
        // 25 menit setelah adzan, sisa 35 menit: pengingatnya 5 menit lagi -> dilewati.
        assertNull(TahapSholat.waktuAkhir(adzan + 25 * menit, akhir))
        assertNull(TahapSholat.waktuAkhir(adzan, null))
    }

    @Test
    fun `sisa menit dibulatkan ke atas`() {
        assertEquals(30, TahapSholat.sisaMenit(0, 30 * menit))
        assertEquals(30, TahapSholat.sisaMenit(1, 30 * menit))
        assertEquals(0, TahapSholat.sisaMenit(10, 5))
    }

    @Test
    fun `berjamaah memakai pilihan terakhir lalu jenis kelamin`() {
        val rumah = ResearchSchema.CaraSholat.BERJAMAAH_RUMAH
        val masjid = ResearchSchema.CaraSholat.BERJAMAAH_MASJID
        assertEquals(rumah, TahapSholat.caraBerjamaah(rumah, lakiLaki = true))
        assertEquals(masjid, TahapSholat.caraBerjamaah(masjid, lakiLaki = false))
        assertEquals(masjid, TahapSholat.caraBerjamaah(null, lakiLaki = true))
        assertEquals(rumah, TahapSholat.caraBerjamaah(null, lakiLaki = false))
        assertEquals(rumah, TahapSholat.caraBerjamaah(ResearchSchema.CaraSholat.SENDIRI, lakiLaki = false))
    }

    @Test
    fun `kode tahap dikenali dan bawaan adzan`() {
        TahapSholat.entries.forEach { assertEquals(it, TahapSholat.dariKode(it.kode)) }
        assertEquals(TahapSholat.ADZAN, TahapSholat.dariKode(null))
        assertEquals(TahapSholat.ADZAN, TahapSholat.dariKode("lain"))
    }

    @Test
    fun `Isya - pengingat terakhir paling lambat batas malam, bukan menjelang Subuh`() {
        val adzan = 1_000_000 * menit
        val subuh = adzan + 9 * 60 * menit
        val batas = adzan + 2 * 60 * menit
        assertEquals(batas, TahapSholat.waktuAkhir(adzan + 25 * menit, subuh, batas))
        // Ditekan terlalu dekat dengan batas malam: tidak ada pengingat kedua.
        assertNull(TahapSholat.waktuAkhir(batas - 5 * menit, subuh, batas))
    }
}
