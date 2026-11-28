package com.islami.Aha.ui.home.components

import androidx.compose.material3.MaterialTheme

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.VolunteerActivism
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.islami.Aha.R
import com.islami.Aha.ui.theme.Emerald
import com.islami.Aha.ui.theme.Gold

@Composable
fun PermissionBanner(
    icon: ImageVector,
    text: String,
    buttonText: String,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Gold,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = text,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            TextButton(
                onClick = onClick,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text(
                    text = buttonText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
fun SyncStatusBanner(message: String) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Cloud,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.sync_status_label),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = message,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** Judul dan isi ajakan penelitian (kartu & bottom sheet). */
internal fun teksAjakan(jenis: com.islami.Aha.ui.home.AjakanPenelitian): Triple<String, String, String> = when (jenis) {
    com.islami.Aha.ui.home.AjakanPenelitian.IKUT -> Triple(
        "Bantu penelitian ibadah, cukup 1 menit",
        "Ikut penelitian skripsi tentang kebiasaan ibadah. Cukup isi umur, kesibukan, dan kabupaten/kota, lalu setujui. " +
            "Aplikasi tetap bisa dipakai penuh walaupun kamu tidak ikut.",
        "Ikut penelitian"
    )
    com.islami.Aha.ui.home.AjakanPenelitian.LENGKAPI_UMUR -> Triple(
        "Bantu penelitian ibadah, cukup 1 menit",
        "Terima kasih sudah ikut penelitian. Satu pertanyaan lagi: berapa umurmu?",
        "Lengkapi profil"
    )
}

/** Kartu ajakan penelitian di Beranda (di bawah peringatan lokasi & alarm). */
@Composable
fun AjakanPenelitianBanner(jenis: com.islami.Aha.ui.home.AjakanPenelitian, onAksi: () -> Unit, onNanti: () -> Unit) {
    val (judul, isi, tombol) = teksAjakan(jenis)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Column(modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.VolunteerActivism, contentDescription = null,
                    tint = Gold, modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(judul, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                isi, fontSize = 12.sp, lineHeight = 18.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 32.dp, end = 6.dp)
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onNanti) {
                    Text("Nanti", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = onAksi) {
                    Text(tombol, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Emerald)
                }
            }
        }
    }
}

/**
 * Bottom sheet ajakan penelitian: muncul setelah mencentang satu ibadah (bukan saat aplikasi dibuka),
 * paling banyak 3 kali, "Nanti saja" menunda 3 hari (lihat HomeViewModel.setelahMencentang).
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun AjakanPenelitianSheet(jenis: com.islami.Aha.ui.home.AjakanPenelitian, onAksi: () -> Unit, onNanti: () -> Unit) {
    val (judul, isi, tombol) = teksAjakan(jenis)
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onNanti) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                Icons.Rounded.VolunteerActivism, contentDescription = null,
                tint = Gold, modifier = Modifier.size(36.dp)
            )
            Text(judul, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold)
            Text(isi, fontSize = 14.sp, lineHeight = 21.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            androidx.compose.material3.Button(
                onClick = onAksi,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) { Text(tombol, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
            TextButton(onClick = onNanti, modifier = Modifier.fillMaxWidth()) {
                Text("Nanti saja", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * Paket 3: ikut penelitian tanpa akun Google/email (tamu / anonim). Catatannya menunggu di HP sampai
 * akun ditautkan (login Google / daftar email menautkan akun anonim, UID tetap).
 */
/** R2: peringatan untuk akun anonim yang sudah setuju penelitian (Beranda & Privasi & Data). */
const val TEKS_ANONIM_BELUM_TERKIRIM = "Catatanmu belum terkirim ke penelitian. Tautkan akun Google atau email agar tetap tercatat."

@Composable
fun TautkanAkunBanner(onTautkan: () -> Unit) {
    // R2: tetap tampil selama akun anonim yang sudah setuju belum ditautkan (tanpa tombol tutup).
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Column(modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.PersonOutline, contentDescription = null, tint = Gold, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text("Tautkan akun untuk ikut penelitian", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                TEKS_ANONIM_BELUM_TERKIRIM,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 30.dp, end = 6.dp)
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onTautkan) {
                    Text("Tautkan akun", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Emerald)
                }
            }
        }
    }
}

/**
 * Ajakan untuk pengguna yang ikut penelitian tetapi belum mengisi usia/kesibukan
 * (mis. masuk lewat "Sudah punya akun? Masuk" sehingga melewati onboarding).
 */
@Composable
fun LengkapiProfilBanner(onLengkapi: () -> Unit, onNanti: () -> Unit, konfirmasiGender: Boolean = false) {
    if (!konfirmasiGender) {
        AjakanPenelitianBanner(com.islami.Aha.ui.home.AjakanPenelitian.LENGKAPI_UMUR, onAksi = onLengkapi, onNanti = onNanti)
        return
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Column(modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.PersonOutline, contentDescription = null, tint = Gold, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text(if (konfirmasiGender) "Lengkapi profil" else "Lengkapi profil penelitian", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                if (konfirmasiGender) "Pastikan profil ibadahmu benar sebelum dikunci, lalu beberapa pertanyaan singkat: umur dan kesibukan."
                else "Beberapa pertanyaan singkat: umur, kesibukan, dan kab/kota tempat tinggal. Membantu penelitian memahami siapa saja pengguna Aha.",
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 30.dp, end = 6.dp)
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onNanti) {
                    Text("Nanti", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = onLengkapi) {
                    Text("Lengkapi", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Emerald)
                }
            }
        }
    }
}
