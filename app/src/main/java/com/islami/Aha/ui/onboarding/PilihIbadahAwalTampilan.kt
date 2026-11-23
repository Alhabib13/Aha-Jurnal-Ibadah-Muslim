package com.islami.Aha.ui.onboarding

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Mosque
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.islami.Aha.ui.theme.teks

// Palet yang sama dengan halaman Add Habit (warna di sana privat; Add Habit sengaja tidak diubah).
private val HijauTua = Color(0xFF0D7C5F)
private val HijauAksen = Color(0xFF2ECC9B)
private val TeksDiHijau = Color(0xFF062B1F)
private val Emas = Color(0xFFF2C66D)
private val EmasTua = Color(0xFFB8862F)
private val Ungu = Color(0xFFA48BF0)
private val UnguTua = Color(0xFF5B3CC4)
private val Toska = Color(0xFF4FD1C5)
private val ToskaTua = Color(0xFF1E8C84)

/** Ikon dan warna per kelompok, sama dengan ubin kategori di Add Habit. */
private data class GayaKelompok(val ikon: ImageVector, val aksen: Color, val gradasi: List<Color>)

private fun gaya(k: KelompokPilihan) = when (k) {
    KelompokPilihan.SHOLAT -> GayaKelompok(Icons.Rounded.Mosque, HijauAksen, listOf(HijauTua, Color(0xFF14A87D)))
    KelompokPilihan.PUASA -> GayaKelompok(Icons.Rounded.DarkMode, Ungu, listOf(UnguTua, Color(0xFF7C5CE0)))
    KelompokPilihan.DZIKIR -> GayaKelompok(Icons.Rounded.SelfImprovement, Toska, listOf(ToskaTua, Color(0xFF2FB5AA)))
    KelompokPilihan.TILAWAH -> GayaKelompok(Icons.AutoMirrored.Rounded.MenuBook, Emas, listOf(EmasTua, Emas))
}

/**
 * Daftar pilihan "Ibadah yang biasa kamu lakukan": tiap kelompok punya kepala berikon + jumlah dipilih,
 * pilihannya kartu dua kolom (nama + keterangan singkat) yang bisa dicentang banyak.
 */
@Composable
internal fun DaftarPilihanIbadah(dipilih: List<String>, onUbah: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        KelompokPilihan.entries.forEach { kelompok ->
            val opsi = OPSI_PILIHAN_AWAL.filter { it.kelompok == kelompok }
            val g = gaya(kelompok)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                KepalaKelompok(kelompok.label, g, opsi.count { it.kode in dipilih })
                opsi.chunked(2).forEach { baris ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)
                    ) {
                        baris.forEach { o ->
                            KartuOpsi(o, o.kode in dipilih, g.aksen, Modifier.weight(1f).fillMaxHeight()) { onUbah(o.kode) }
                        }
                        if (baris.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun KepalaKelompok(label: String, g: GayaKelompok, jumlah: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(Brush.linearGradient(g.gradasi))
        ) { Icon(g.ikon, contentDescription = null, tint = Color.White, modifier = Modifier.size(19.dp)) }
        Spacer(Modifier.width(10.dp))
        Text(label, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (jumlah > 0) {
            Text(
                "$jumlah dipilih", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = g.aksen.teks(),
                modifier = Modifier.clip(CircleShape).background(g.aksen.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 3.dp)
            )
        }
    }
}

@Composable
private fun KartuOpsi(o: OpsiPilihan, dipilih: Boolean, aksen: Color, modifier: Modifier, onClick: () -> Unit) {
    val bentuk = RoundedCornerShape(16.dp)
    val latar by animateColorAsState(
        if (dipilih) aksen.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface, label = "latarOpsi"
    )
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .heightIn(min = 68.dp)
            .clip(bentuk)
            .background(latar)
            .border(if (dipilih) 1.5.dp else 1.dp, if (dipilih) aksen else MaterialTheme.colorScheme.outlineVariant, bentuk)
            .toggleable(value = dipilih, role = Role.Checkbox, onValueChange = { onClick() })
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Text(
                o.label, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(6.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .then(
                        if (dipilih) Modifier.background(aksen)
                        else Modifier.border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    )
            ) {
                if (dipilih) Icon(Icons.Rounded.Check, contentDescription = null, tint = TeksDiHijau, modifier = Modifier.size(13.dp))
            }
        }
        if (o.keterangan.isNotBlank()) {
            Text(o.keterangan, fontSize = 11.sp, lineHeight = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
