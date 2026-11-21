package com.islami.Aha.ui.home

import com.islami.Aha.util.StatusAktivitas
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LengkapiProfilTest {
    private fun perlu(
        genderKosong: Boolean = false,
        setuju: Boolean? = true,
        umur: Int? = null,
        status: StatusAktivitas? = null,
        hariIni: Long = 100,
        ditunda: Long = 0,
        konfirmasiGender: Boolean = false,
        domisiliKosong: Boolean = false
    ) = HomeViewModel.perluLengkapiProfil(genderKosong, setuju, umur, status, hariIni, ditunda, konfirmasiGender, domisiliKosong)

    @Test
    fun `konfirmasi jenis kelamin (pengguna v1-1-1) tampil walau tidak ikut penelitian`() {
        assertTrue(perlu(setuju = false, konfirmasiGender = true))
        assertTrue(perlu(setuju = null, konfirmasiGender = true))
        // "Nanti" tetap berlaku.
        assertFalse(perlu(konfirmasiGender = true, hariIni = 100, ditunda = 107))
    }

    @Test
    fun `tampil untuk peserta penelitian yang usia atau kesibukannya kosong`() {
        assertTrue(perlu())
        assertTrue(perlu(umur = 21))
        assertTrue(perlu(status = StatusAktivitas.PEKERJA))
    }

    @Test
    fun `tidak tampil bila sudah lengkap atau tidak ikut penelitian`() {
        assertFalse(perlu(umur = 21, status = StatusAktivitas.PEKERJA))
        assertFalse(perlu(setuju = false))
        assertFalse(perlu(setuju = null))
    }

    @Test
    fun `nanti menyembunyikan sampai hari tundaan`() {
        assertFalse(perlu(hariIni = 100, ditunda = 107))
        assertTrue(perlu(hariIni = 107, ditunda = 107))
    }

    @Test
    fun `peserta yang melewati jenis kelamin ditanya lagi walau usia lengkap, tanpa perlu login`() {
        assertTrue(perlu(genderKosong = true, umur = 21, status = StatusAktivitas.PEKERJA))
        // Bukan peserta penelitian: tidak diganggu.
        assertFalse(perlu(genderKosong = true, setuju = false, umur = 21, status = StatusAktivitas.PEKERJA))
    }

    @Test
    fun `Paket 3 - peserta tanpa domisili (tanpa izin lokasi) ditanya walau umur & kesibukan lengkap`() {
        assertTrue(perlu(umur = 21, status = StatusAktivitas.PEKERJA, domisiliKosong = true))
        assertFalse(perlu(setuju = false, umur = 21, status = StatusAktivitas.PEKERJA, domisiliKosong = true))
    }
}
