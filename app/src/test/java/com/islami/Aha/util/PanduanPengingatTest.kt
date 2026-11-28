package com.islami.Aha.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PanduanPengingatTest {
    private val dua = listOf(PanduanPengingat.Langkah.AUTOSTART, PanduanPengingat.Langkah.BATERAI)
    private val baterai = listOf(PanduanPengingat.Langkah.BATERAI)

    @Test
    fun `merek autostart mendapat dua langkah`() {
        listOf(
            "Xiaomi" to "Redmi", "Xiaomi" to "POCO", "Xiaomi" to "xiaomi", "OPPO" to "OPPO", "realme" to "realme",
            "vivo" to "vivo", "vivo" to "iQOO", "HUAWEI" to "HUAWEI", "HONOR" to "HONOR", "OnePlus" to "OnePlus",
            "INFINIX MOBILITY LIMITED" to "Infinix", "TECNO MOBILE LIMITED" to "TECNO"
        ).forEach { (pabrik, merek) ->
            assertEquals("$pabrik/$merek", dua, PanduanPengingat.langkahUntuk(pabrik, merek, layarAutostartAda = true))
        }
    }

    @Test
    fun `layar autostart tidak ada di HP - hanya langkah baterai`() {
        // Mis. Mi 10T Pro dengan ROM AOSP: pabrikannya Xiaomi, tetapi tanpa Security Center.
        assertEquals(baterai, PanduanPengingat.langkahUntuk("Xiaomi", "Xiaomi", layarAutostartAda = false))
        assertEquals(baterai, PanduanPengingat.langkahUntuk("realme", "realme", layarAutostartAda = false))
    }

    @Test
    fun `Samsung hanya langkah baterai, Pixel dan merek lain tanpa halaman`() {
        assertEquals(baterai, PanduanPengingat.langkahUntuk("samsung", "samsung", layarAutostartAda = true))
        listOf("Google" to "google", "motorola" to "motorola", "asus" to "asus", null to null).forEach { (pabrik, merek) ->
            assertTrue("$pabrik/$merek", PanduanPengingat.langkahUntuk(pabrik, merek, layarAutostartAda = true).isEmpty())
        }
    }

    @Test
    fun `halaman dilewati hanya bila semua langkah terbaca aktif`() {
        val (aktif, belum, tidakTahu) = listOf(
            PanduanPengingat.Status.AKTIF, PanduanPengingat.Status.BELUM, PanduanPengingat.Status.TIDAK_DIKETAHUI
        )
        assertTrue(PanduanPengingat.semuaTerbacaAktif(listOf(aktif, aktif)))
        assertTrue(PanduanPengingat.semuaTerbacaAktif(emptyList())) // merek tanpa halaman
        assertFalse(PanduanPengingat.semuaTerbacaAktif(listOf(aktif, belum)))
        // Autostart yang tidak terbaca (di luar MIUI) tidak dianggap aktif.
        assertFalse(PanduanPengingat.semuaTerbacaAktif(listOf(tidakTahu, aktif)))
    }

    @Test
    fun `semua merek autostart punya kandidat layar dan paketnya ada di queries manifest`() {
        assertEquals(PanduanPengingat.MEREK_AUTOSTART, AutoStartHelper.KANDIDAT.keys)
        val manifest = java.io.File("src/main/AndroidManifest.xml").readText()
        val queries = manifest.substringAfter("<queries>").substringBefore("</queries>")
        AutoStartHelper.KANDIDAT.values.flatten().map { it.paket }.distinct().forEach {
            assertTrue(it, queries.contains("android:name=\"$it\""))
        }
        assertFalse(manifest.contains("REQUEST_IGNORE_BATTERY_OPTIMIZATIONS"))
    }

    @Test
    fun `petunjuk baterai mengikuti keluarga merek`() {
        assertTrue(PanduanPengingat.petunjukBaterai("Xiaomi", "POCO").contains("Tanpa pembatasan"))
        assertTrue(PanduanPengingat.petunjukBaterai("OPPO", "OPPO").contains("latar belakang"))
        assertTrue(PanduanPengingat.petunjukBaterai("HUAWEI", "HUAWEI").contains("Peluncuran aplikasi"))
        assertTrue(PanduanPengingat.petunjukBaterai("OnePlus", "OnePlus").contains("mulai otomatis"))
        assertTrue(PanduanPengingat.petunjukBaterai("samsung", "samsung").contains("Tidak dibatasi"))
        // ROM kustom di HP Xiaomi (tanpa Security Center): teks umum, bukan menu MIUI.
        assertEquals(PanduanPengingat.TEKS_BATERAI_UMUM, PanduanPengingat.petunjukBaterai("Xiaomi", "Xiaomi", pengelolaPabrikAda = false))
        assertFalse(PanduanPengingat.petunjukBaterai("Xiaomi", "Xiaomi", pengelolaPabrikAda = false).contains("Penghemat"))
    }

    @Test
    fun `mode autostart MIUI dibaca sebagai status`() {
        assertEquals(PanduanPengingat.Status.AKTIF, PanduanPengingat.statusDariModeMiui(0))
        assertEquals(PanduanPengingat.Status.BELUM, PanduanPengingat.statusDariModeMiui(1))
        assertEquals(PanduanPengingat.Status.TIDAK_DIKETAHUI, PanduanPengingat.statusDariModeMiui(null))
        assertEquals(PanduanPengingat.Status.TIDAK_DIKETAHUI, PanduanPengingat.statusDariModeMiui(3))
    }

    @Test
    fun `autostart hanya dibaca di keluarga Xiaomi`() {
        assertTrue(PanduanPengingat.keluargaXiaomi("Xiaomi", "Redmi"))
        assertTrue(PanduanPengingat.keluargaXiaomi("Xiaomi", "POCO"))
        assertFalse(PanduanPengingat.keluargaXiaomi("OPPO", "OPPO"))
        assertFalse(PanduanPengingat.keluargaXiaomi(null, null))
    }

    @Test
    fun `langkah tercentang bila aktif, atau tak terbaca tapi sudah dibuka`() {
        val s = PanduanPengingat.Status.values()
        assertTrue(PanduanPengingat.beres(s[0], dibuka = false)) // AKTIF
        assertFalse(PanduanPengingat.beres(PanduanPengingat.Status.BELUM, dibuka = true))
        assertTrue(PanduanPengingat.beres(PanduanPengingat.Status.TIDAK_DIKETAHUI, dibuka = true))
        assertFalse(PanduanPengingat.beres(PanduanPengingat.Status.TIDAK_DIKETAHUI, dibuka = false))
    }

    @Test
    fun `keterangan status jujur soal apa yang terbaca`() {
        assertEquals("Sudah aktif", PanduanPengingat.keteranganStatus(PanduanPengingat.Status.AKTIF, false))
        assertTrue(PanduanPengingat.keteranganStatus(PanduanPengingat.Status.BELUM, true).startsWith("Belum aktif"))
        assertTrue(PanduanPengingat.keteranganStatus(PanduanPengingat.Status.TIDAK_DIKETAHUI, true).startsWith("Sudah dibuka"))
        assertEquals("Ketuk untuk membuka", PanduanPengingat.keteranganStatus(PanduanPengingat.Status.TIDAK_DIKETAHUI, false))
    }
}
