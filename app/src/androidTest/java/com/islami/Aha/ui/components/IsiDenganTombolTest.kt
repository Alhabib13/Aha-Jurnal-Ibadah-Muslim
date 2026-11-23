package com.islami.Aha.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Ruang sempit (mis. keyboard terbuka di layar kecil): tombol "Lanjut" tetap bisa dijangkau. */
@RunWith(AndroidJUnit4::class)
class IsiDenganTombolTest {
    @get:Rule val compose = createComposeRule()

    private fun pasang(tinggi: Int, onLanjut: () -> Unit = {}) = compose.setContent {
        Column(Modifier.height(tinggi.dp)) {
            IsiDenganTombol(
                isi = { repeat(30) { Text("Baris $it") } },
                tombol = { Button(onClick = onLanjut) { Text("Lanjut") } }
            )
        }
    }

    @Test
    fun ruangSempit_tombolIkutDigulirDanBisaDitekan() {
        var ditekan = 0
        pasang(160) { ditekan++ }
        compose.onNodeWithText("Lanjut").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(1, ditekan)
    }

    @Test
    fun ruangCukup_tombolTetapTerlihatTanpaMenggulir() {
        pasang(500)
        compose.onNodeWithText("Lanjut").assertIsDisplayed()
        compose.onNodeWithText("Baris 29").assertIsNotDisplayed()
    }
}

