package com.islami.Aha.ui.components

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IsiDenganTombolBatasTest {
    @Test
    fun `tombol ikut digulir hanya bila ruang di bawah batas`() {
        assertFalse(tombolTetapDiBawah(200.dp))
        assertFalse(tombolTetapDiBawah(239.dp))
        assertTrue(tombolTetapDiBawah(240.dp))
        assertTrue(tombolTetapDiBawah(600.dp))
    }
}
