package com.islami.Aha.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.VolunteerActivism
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.islami.Aha.ui.home.components.CatatanAkun
import com.islami.Aha.ui.home.components.LingkaranIkon
import com.islami.Aha.ui.theme.GradientEnd
import com.islami.Aha.ui.theme.GradientStart

/**
 * Layar pertama alur "Ikut penelitian": menjelaskan untuk apa dan apa yang diminta SEBELUM data apa pun
 * ditanyakan. Tidak menyimpan apa-apa; persetujuan tetap di layar terakhir.
 */
@Composable
fun ColumnScope.PembukaPenelitian(perluAkun: Boolean, onMulai: () -> Unit, onNanti: () -> Unit) {
    Column(
        modifier = Modifier
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(Brush.linearGradient(listOf(GradientStart, GradientEnd)))
                .padding(20.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LingkaranIkon(Icons.Rounded.VolunteerActivism, ukuran = 40)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "PENELITIAN SKRIPSI", fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp, color = Color.White.copy(alpha = 0.8f)
                    )
                }
                Text(
                    "Bantu memahami kebiasaan ibadah sehari-hari",
                    fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.ExtraBold, color = Color.White
                )
                Text(
                    "Hasilnya untuk membuat pengingat ibadah lebih pas dengan keseharian kita.",
                    fontSize = 14.sp, lineHeight = 20.sp, color = Color.White.copy(alpha = 0.9f)
                )
            }
        }

        Text("Yang perlu kamu lakukan", fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Langkah(1, "Isi profil singkat", "Umur, kesibukan, dan kabupaten/kota.")
            Langkah(2, "Baca dan setujui", "Kamu melihat apa saja yang dicatat sebelum memutuskan.")
            Langkah(
                3, "Pakai Islamic Tracker seperti biasa",
                "Sekitar 4 minggu. Centang ibadahmu setiap hari, termasuk yang tertinggal: " +
                    "catatan yang jujur lebih berharga daripada yang sempurna."
            )
        }

        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(16.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Text(
                "Tanpa nama dan email. Tidak dijual dan tidak dipakai untuk iklan. Bisa berhenti kapan saja " +
                    "di Pengaturan › Privasi & Data.",
                fontSize = 13.sp, lineHeight = 19.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (perluAkun) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                CatatanAkun(warnaTeks = MaterialTheme.colorScheme.onSecondaryContainer)
                Text(
                    "Kamu belum masuk akun. Setelah setuju, kamu akan diminta masuk dengan Google atau email " +
                        "agar catatanmu bisa terkirim. Catatanmu tetap aman di HP.",
                    fontSize = 13.sp, lineHeight = 19.sp, color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }
        Text(
            "Peneliti: Alhabib Husein Alaydrus, pengembang Islamic Tracker.",
            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp, top = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Button(
            onClick = onMulai,
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        ) { Text("Mulai, ±1 menit", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
        TextButton(onClick = onNanti, modifier = Modifier.height(48.dp)) {
            Text("Nanti saja", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Langkah(nomor: Int, judul: String, isi: String) {
    Row(verticalAlignment = Alignment.Top) {
        Box(
            Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Text("$nomor", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(judul, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(isi, fontSize = 13.sp, lineHeight = 19.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Penanda langkah alur ("Langkah 2 dari 3") di atas setiap layar setelah pembuka. */
@Composable
fun PenandaLangkah(ke: Int, dari: Int) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            "Langkah $ke dari $dari", fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary
        )
        LinearProgressIndicator(
            progress = { ke.toFloat() / dari },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(50)),
            strokeCap = StrokeCap.Round,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            drawStopIndicator = {}
        )
    }
}
