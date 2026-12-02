package com.islami.Aha.ui.home.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import com.islami.Aha.ui.home.RingkasanMinggu

/**
 * 1.3.0: "Minggu ini · 18 sholat fardhu dikerjakan". Bahasanya tidak menghakimi: minggu yang lebih
 * sedikit tidak diberi warna merah, hanya ajakan melanjutkan.
 */
@Composable
fun KartuRingkasanMinggu(r: RingkasanMinggu) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                if (r.mingguLalu) "MINGGU LALU" else "MINGGU INI",
                fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${r.dikerjakan}", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    "sholat fardhu dikerjakan", fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(bottom = 4.dp)
                )
            }
            val banding = when {
                r.selisih == null -> null
                r.selisih > 0 -> "${r.selisih} lebih banyak dari ${if (r.mingguLalu) "minggu sebelumnya" else "minggu lalu"} pada hari yang sama. MasyaAllah!"
                r.selisih == 0 -> "Sama seperti ${if (r.mingguLalu) "minggu sebelumnya" else "minggu lalu"}. Istiqamah itu berharga."
                else -> "${-r.selisih} lebih sedikit dari ${if (r.mingguLalu) "minggu sebelumnya" else "minggu lalu"}. Tidak apa, lanjutkan pelan-pelan."
            }
            if (banding != null) {
                Text(
                    banding, fontSize = 13.sp, lineHeight = 18.sp,
                    color = if ((r.selisih ?: 0) > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (r.hariLengkap > 0) {
                Text(
                    "${r.hariLengkap} hari lengkap 5 waktu",
                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
