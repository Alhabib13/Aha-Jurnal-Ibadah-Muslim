package com.islami.Aha.ui.domisili

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.islami.Aha.data.domisili.WilayahIndonesia
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Alur Ikut penelitian, langkah domisili: konfirmasi (Benar/Ubah) dan pilihan provinsi -> kab/kota. */
@RunWith(AndroidJUnit4::class)
class KonfirmasiDomisiliTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun konfirmasi_benarDanUbah() {
        val aksi = mutableListOf<String>()
        compose.setContent {
            Column(Modifier.fillMaxSize()) {
                KonfirmasiDomisili("Kota Kediri, Jawa Timur", onBenar = { aksi += "benar" }, onUbah = { aksi += "ubah" })
            }
        }
        compose.onNodeWithText("Domisilimu: Kota Kediri, Jawa Timur. Sudah benar?").assertIsDisplayed()
        compose.onNodeWithText("Benar").performClick()
        compose.onNodeWithText("Ubah").performClick()
        assertEquals(listOf("benar", "ubah"), aksi)
    }

    @Test
    fun pilihManual_provinsiLaluKabKota() {
        var hasil: Pair<String, String>? = null
        val wilayah = WilayahIndonesia(
            listOf(WilayahIndonesia.Provinsi("Jawa Timur", listOf("Kabupaten Kediri", "Kota Kediri"))), sumber = null
        )
        compose.setContent {
            Column(Modifier.fillMaxSize()) {
                PilihDomisili(onPilih = { p, k -> hasil = p to k }, onLewati = {}, wilayahUji = wilayah)
            }
        }
        compose.onNodeWithText("Jawa Timur").performClick()
        compose.onNodeWithText("Kota Kediri").performClick()
        assertEquals("Jawa Timur" to "Kota Kediri", hasil)
    }
}
