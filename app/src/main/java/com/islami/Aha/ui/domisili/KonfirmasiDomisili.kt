package com.islami.Aha.ui.domisili

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** "Domisilimu: Kota Kediri, Jawa Timur. Sudah benar?" (teks dipisah supaya mudah diuji). */
fun teksKonfirmasiDomisili(label: String): String = "Domisilimu: $label. Sudah benar?"

/**
 * Alur Ikut penelitian: konfirmasi domisili dari lokasi HP / isian tersimpan. Satu ketukan: Benar
 * (bawaan), atau Ubah untuk memilih provinsi lalu kab/kota.
 */
@Composable
fun ColumnScope.KonfirmasiDomisili(label: String, onBenar: () -> Unit, onUbah: () -> Unit) {
    Column(
        modifier = Modifier
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(teksKonfirmasiDomisili(label), fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.ExtraBold)
        Text(
            "Cukup kabupaten/kota, untuk penelitian. Alamat lengkap dan koordinat lokasi HP tidak dikirim.",
            fontSize = 15.sp, lineHeight = 23.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    Column(
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Button(onClick = onBenar, modifier = Modifier.fillMaxWidth().height(56.dp)) {
            Text("Benar", fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        OutlinedButton(onClick = onUbah, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text("Ubah", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Sementara lokasi HP dibaca (paling lama beberapa detik, lalu langsung ke pilihan manual). */
@Composable
fun ColumnScope.MembacaDomisili() {
    Column(
        modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Membaca domisilimu…", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        CircularProgressIndicator()
    }
}
