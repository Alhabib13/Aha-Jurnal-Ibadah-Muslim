package com.islami.Aha.ui.domisili

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.islami.Aha.data.domisili.WilayahIndonesia

/** Daftar di atas jumlah ini mendapat kolom cari (daftar resmi: 38 provinsi, ratusan kab/kota). */
private const val BATAS_TANPA_CARI = 10

/**
 * Paket 3: domisili manual saat izin lokasi ditolak. Satu ketukan per langkah: provinsi, lalu kab/kota.
 * Sumber daftarnya satu file data ([WilayahIndonesia.ASSET]); selama isinya contoh, layar ini
 * menandainya dengan jelas.
 *
 * Dipakai di dalam Column yang mengisi layar (onboarding / dialog layar penuh).
 */
@Composable
fun ColumnScope.PilihDomisili(
    onPilih: (provinsi: String, kabkota: String) -> Unit,
    onLewati: (() -> Unit)?,
    wilayahUji: WilayahIndonesia? = null
) {
    val context = LocalContext.current
    val wilayah = remember(wilayahUji) { wilayahUji ?: WilayahIndonesia.muat(context) }
    var provinsi by rememberSaveable { mutableStateOf<String?>(null) }
    var cari by rememberSaveable { mutableStateOf("") }

    val prov = wilayah.provinsi.firstOrNull { it.nama == provinsi }
    Column(
        modifier = Modifier
            .weight(1f)
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (prov != null) {
                IconButton(onClick = { provinsi = null; cari = "" }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Kembali ke provinsi")
                }
            }
            Text(
                if (prov == null) "Kamu tinggal di provinsi mana?" else "Kab/kota di ${prov.nama}?",
                fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.ExtraBold
            )
        }
        Text(
            "Cukup kabupaten/kota, untuk penelitian. Alamat lengkap dan lokasi HP tidak diminta.",
            fontSize = 14.sp, lineHeight = 21.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (wilayah.contoh) {
            Text(
                "DATA CONTOH: daftar ini belum lengkap dan belum memakai data resmi BPS/Kemendagri.",
                fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f))
                    .padding(10.dp)
            )
        }
        val semua = prov?.kabkota ?: wilayah.provinsi.map { it.nama }
        if (semua.size > BATAS_TANPA_CARI) {
            OutlinedTextField(
                value = cari, onValueChange = { cari = it.take(40) },
                label = { Text(if (prov == null) "Cari provinsi" else "Cari kab/kota") },
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )
        }
        val tampil = semua.filter { cari.isBlank() || it.contains(cari.trim(), ignoreCase = true) }
        if (wilayah.provinsi.isEmpty()) {
            Text("Daftar wilayah belum tersedia.", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
            items(tampil, key = { it }) { nama ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable {
                            if (prov == null) { provinsi = nama; cari = "" } else onPilih(prov.nama, nama)
                        }
                        .padding(horizontal = 18.dp)
                ) {
                    Text(nama, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    if (prov == null) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
                }
            }
        }
    }
    if (onLewati != null) {
        TextButton(
            onClick = onLewati,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, bottom = 16.dp)
                .height(48.dp)
        ) { Text("Lewati", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
