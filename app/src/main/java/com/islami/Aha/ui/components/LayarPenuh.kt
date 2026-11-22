package com.islami.Aha.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Kerangka layar selayar penuh di jendela utama (tujuan navigasi, bukan dialog): tombol "Tutup" di atas,
 * isi di bawahnya, dengan ruang untuk bilah status, bilah navigasi (gestur / 3 tombol), dan keyboard.
 * Rutenya harus terdaftar di ruteInsetSendiri supaya inset tidak dihitung dua kali.
 */
@Composable
fun LayarPenuh(onTutup: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        TextButton(onClick = onTutup, modifier = Modifier.padding(start = 8.dp, top = 4.dp)) { Text("Tutup") }
        content()
    }
}
