package com.islami.Aha.ui.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VolunteerActivism
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.islami.Aha.ui.home.AjakanPenelitian
import com.islami.Aha.ui.theme.EmeraldDark
import com.islami.Aha.ui.theme.GoldMuted
import com.islami.Aha.ui.theme.GradientEnd
import com.islami.Aha.ui.theme.GradientStart

/** Teks ajakan penelitian (kartu Beranda & bottom sheet): judul, isi, tombol. */
internal data class TeksAjakan(val judul: String, val isi: String, val tombol: String)

internal fun teksAjakan(jenis: AjakanPenelitian, perluAkun: Boolean = false): TeksAjakan = when (jenis) {
    AjakanPenelitian.IKUT -> TeksAjakan(
        "Bantu penelitian ibadah",
        "Cukup pakai Islamic Tracker seperti biasa. Catatanmu membantu skripsi tentang kebiasaan ibadah, " +
            "supaya pengingat nanti lebih pas dengan keseharian kita.",
        "Ikut penelitian"
    )
    AjakanPenelitian.LENGKAPI_UMUR -> TeksAjakan(
        "Satu langkah lagi",
        "Terima kasih sudah ikut penelitian. Isi umurmu supaya catatanmu bisa dipakai.",
        "Lengkapi profil"
    )
}

/** Poin singkat ajakan: ±1 menit, periode utama, tanpa nama. */
private val POIN_AJAKAN = listOf(
    Icons.Rounded.Timer to "±1 menit",
    Icons.Rounded.EventAvailable to "4 minggu",
    Icons.Rounded.Lock to "Tanpa nama"
)

private val gradienAjakan = Brush.linearGradient(listOf(GradientStart, GradientEnd))

/**
 * Kartu ajakan penelitian di Beranda. Warna hijau Aha (bukan warna peringatan) supaya tidak terbaca
 * seperti kartu masalah lokasi/izin di atasnya. [perluAkun] = akun anonim: syarat akun disebut di depan.
 */
@Composable
fun AjakanPenelitianBanner(
    jenis: AjakanPenelitian,
    onAksi: () -> Unit,
    onNanti: () -> Unit,
    perluAkun: Boolean = false
) {
    val teks = teksAjakan(jenis, perluAkun)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(gradienAjakan)
    ) {
        Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LingkaranIkon(Icons.Rounded.VolunteerActivism, ukuran = 44)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    if (jenis == AjakanPenelitian.IKUT) {
                        Text(
                            "PENELITIAN SKRIPSI", fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.8.sp, color = Color.White.copy(alpha = 0.75f)
                        )
                    }
                    Text(teks.judul, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White, lineHeight = 22.sp)
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(teks.isi, fontSize = 13.sp, lineHeight = 19.sp, color = Color.White.copy(alpha = 0.9f))
            if (jenis == AjakanPenelitian.IKUT) {
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    POIN_AJAKAN.forEach { (ikon, label) -> Pil(ikon, label) }
                }
                if (perluAkun) {
                    Spacer(Modifier.height(10.dp))
                    CatatanAkun(warnaTeks = Color.White.copy(alpha = 0.9f))
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onNanti) {
                    Text("Nanti", fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.85f))
                }
                Spacer(Modifier.width(4.dp))
                Button(
                    onClick = onAksi,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = EmeraldDark)
                ) { Text(teks.tombol, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

/**
 * Bottom sheet ajakan penelitian: muncul setelah mencentang satu ibadah (bukan saat aplikasi dibuka),
 * paling banyak 3 kali, "Nanti saja" menunda 3 hari (lihat HomeViewModel.setelahMencentang).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AjakanPenelitianSheet(
    jenis: AjakanPenelitian,
    onAksi: () -> Unit,
    onNanti: () -> Unit,
    perluAkun: Boolean = false
) {
    val teks = teksAjakan(jenis, perluAkun)
    ModalBottomSheet(onDismissRequest = onNanti) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                Modifier
                    .size(60.dp)
                    .clip(CircleShape)
                    .background(gradienAjakan),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.VolunteerActivism, contentDescription = null, tint = GoldMuted, modifier = Modifier.size(30.dp))
            }
            Text(
                if (jenis == AjakanPenelitian.IKUT) "MasyaAllah, sudah 5 hari kamu mencatat ibadah. Mau sekalian bantu penelitian?" else teks.judul,
                fontSize = 21.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold
            )
            Text(teks.isi, fontSize = 14.sp, lineHeight = 21.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (jenis == AjakanPenelitian.IKUT) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    BarisPoin(Icons.Rounded.Timer, "±1 menit", "isi umur, kesibukan, dan kabupaten/kota")
                    BarisPoin(Icons.Rounded.EventAvailable, "Penelitian utama ±4 minggu", "cukup centang ibadahmu setiap hari, seperti biasa")
                    BarisPoin(Icons.Rounded.Lock, "Tanpa nama dan email", "bisa berhenti kapan saja")
                }
                if (perluAkun) CatatanAkun(warnaTeks = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(
                onClick = onAksi,
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            ) { Text(teks.tombol, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
            TextButton(onClick = onNanti, modifier = Modifier.fillMaxWidth()) {
                Text("Nanti saja", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun LingkaranIkon(ikon: ImageVector, ukuran: Int) {
    Box(
        Modifier
            .size(ukuran.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(ikon, contentDescription = null, tint = GoldMuted, modifier = Modifier.size((ukuran / 2).dp))
    }
}

@Composable
private fun Pil(ikon: ImageVector, label: String) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.16f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(ikon, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
    }
}

@Composable
private fun BarisPoin(ikon: ImageVector, tebal: String, sisa: String) {
    Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.Top) {
        Icon(ikon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(tebal, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(sisa, fontSize = 13.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Akun anonim: syarat akun Google/email disebut sejak awal, bukan baru di layar persetujuan. */
@Composable
internal fun CatatanAkun(warnaTeks: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.AccountCircle, contentDescription = null, tint = warnaTeks, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text("Perlu masuk dengan akun Google atau email", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = warnaTeks)
    }
}
