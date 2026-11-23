package com.islami.Aha.ui.home.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** P2.1: teks banner selama jadwal dihitung dari zona waktu HP. */
const val TEKS_JADWAL_PERKIRAAN = "Jadwal perkiraan. Nyalakan lokasi atau pilih kota agar tepat"

/** P2.1: tawaran sekali saat tidak ada lokasi maupun domisili/kota: pilih kota untuk jadwal sholat. */
@Composable
fun TawaranPilihKota(onPilih: () -> Unit, onLewati: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Pilih kota untuk jadwal sholat", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(
                "Lokasi HP tidak tersedia, jadi jadwal sekarang perkiraan dari zona waktu. Pilih kotamu agar jadwal dan kunci kartu tepat. Disimpan di HP saja.",
                fontSize = 12.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onPilih) { Text("Pilih kota", fontWeight = FontWeight.SemiBold) }
                TextButton(onClick = onLewati) { Text("Lewati") }
            }
        }
    }
}

/** P2.1: banner kecil selama jadwal perkiraan (kunci kartu tetap berlaku). */
@Composable
fun BannerJadwalPerkiraan(onPilihKota: () -> Unit) {
    PermissionBanner(icon = Icons.Filled.LocationCity, text = TEKS_JADWAL_PERKIRAAN, buttonText = "Pilih kota", onClick = onPilihKota)
}
