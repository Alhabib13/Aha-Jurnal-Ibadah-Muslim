package com.islami.Aha.ui.home

import com.islami.Aha.util.StatusAktivitas
import org.junit.Assert.assertEquals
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
        konfirmasiGender: Boolean = false
    ) = HomeViewModel.perluLengkapiProfil(genderKosong, setuju, umur, status, hariIni, ditunda, konfirmasiGender)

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
    fun `ajakan - belum memutuskan diajak ikut, peserta tanpa umur lengkapi, yang menolak tidak`() {
        assertEquals(AjakanPenelitian.IKUT, HomeViewModel.jenisAjakan(null, umurBoleh = true, umur = null))
        assertEquals(null, HomeViewModel.jenisAjakan(null, umurBoleh = false, umur = 16))
        assertEquals(AjakanPenelitian.LENGKAPI_UMUR, HomeViewModel.jenisAjakan(true, umurBoleh = true, umur = null))
        assertEquals(null, HomeViewModel.jenisAjakan(true, umurBoleh = true, umur = 21))
        assertEquals(null, HomeViewModel.jenisAjakan(false, umurBoleh = true, umur = null))
    }

    @Test
    fun `bottom sheet maksimal 3 kali dan ditunda 3 hari`() {
        assertTrue(HomeViewModel.bolehTampilSheet(jumlah = 0, ditundaSampai = 0, hariIni = 100))
        assertFalse(HomeViewModel.bolehTampilSheet(jumlah = 1, ditundaSampai = 103, hariIni = 102))
        assertTrue(HomeViewModel.bolehTampilSheet(jumlah = 2, ditundaSampai = 103, hariIni = 103))
        assertFalse(HomeViewModel.bolehTampilSheet(jumlah = 3, ditundaSampai = 0, hariIni = 200))
        // 1.3.1: sheet ajakan baru muncul setelah 5 hari aktif.
        assertFalse(HomeViewModel.bolehTampilSheet(jumlah = 0, ditundaSampai = 0, hariIni = 100, hariAktif = 1))
        assertFalse(HomeViewModel.bolehTampilSheet(jumlah = 0, ditundaSampai = 0, hariIni = 100, hariAktif = 4))
        assertTrue(HomeViewModel.bolehTampilSheet(jumlah = 0, ditundaSampai = 0, hariIni = 100, hariAktif = 5))
        assertEquals(3, HomeViewModel.AJAKAN_SHEET_MAKS)
        assertEquals(3L, HomeViewModel.AJAKAN_SHEET_TUNDA_HARI)
    }
}
