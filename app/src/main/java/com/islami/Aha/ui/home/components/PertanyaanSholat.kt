package com.islami.Aha.ui.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.islami.Aha.data.research.ResearchSchema
import com.islami.Aha.ui.theme.teks

/** Label pilihan Paket 1 untuk pengguna; nilai yang disimpan tetap kode ResearchSchema. */
internal val LABEL_ALASAN_TERTINGGAL = linkedMapOf(
    ResearchSchema.AlasanTertinggal.KETIDURAN to "Ketiduran",
    ResearchSchema.AlasanTertinggal.SIBUK_BEKERJA_KULIAH to "Sibuk bekerja / kuliah",
    ResearchSchema.AlasanTertinggal.SAKIT to "Sakit",
    ResearchSchema.AlasanTertinggal.PERJALANAN to "Dalam perjalanan",
    ResearchSchema.AlasanTertinggal.LAINNYA to "Lainnya"
)

internal val LABEL_CARA_SHOLAT = linkedMapOf(
    ResearchSchema.CaraSholat.SENDIRI to "Sendiri",
    ResearchSchema.CaraSholat.BERJAMAAH_RUMAH to "Jamaah di rumah",
    ResearchSchema.CaraSholat.BERJAMAAH_MASJID to "Jamaah di masjid"
)

/**
 * Dicentang setelah waktu sholat habis. Satu ketukan pada salah satu jawaban langsung menyimpan;
 * "Batal" tidak mencatat apa pun.
 */
@Composable
fun DialogKapanSholat(namaSholat: String, onJawab: (String) -> Unit, onBatal: () -> Unit) {
    AlertDialog(
        onDismissRequest = onBatal,
        title = { Text("Kapan kamu sholat $namaSholat?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Waktu $namaSholat sudah habis.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                PilihanPenuh("Tepat waktu, baru sempat mencatat") { onJawab(ResearchSchema.KeteranganWaktu.DICATAT_TERLAMBAT) }
                PilihanPenuh("Setelah waktunya habis (qadha)") { onJawab(ResearchSchema.KeteranganWaktu.QADHA) }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onBatal) { Text("Batal") } }
    )
}

/** Alasan tertinggal / qadha. "Lewati" = tidak menjawab (alasan tetap kosong). */
@Composable
fun DialogAlasanTertinggal(namaSholat: String, onJawab: (String?) -> Unit) {
    AlertDialog(
        onDismissRequest = { onJawab(null) },
        title = { Text("Apa yang membuat $namaSholat tertinggal?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LABEL_ALASAN_TERTINGGAL.forEach { (kode, label) -> PilihanPenuh(label) { onJawab(kode) } }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = { onJawab(null) }) { Text("Lewati") } }
    )
}

@Composable
internal fun PilihanPenuh(label: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Text(label, fontSize = 14.sp, modifier = Modifier.fillMaxWidth())
    }
}

/**
 * Cara sholat di kartu yang sudah dicentang. Nilai bawaan (pilihan terakhir) sudah tersimpan saat
 * mencentang; mengetuk pilihan lain langsung menggantinya.
 */
@Composable
internal fun PilihCaraSholat(cara: String?, onPilih: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
        LABEL_CARA_SHOLAT.forEach { (kode, label) ->
            val dipilih = kode == cara
            Text(
                label,
                fontSize = 11.sp,
                fontWeight = if (dipilih) FontWeight.SemiBold else FontWeight.Normal,
                color = if (dipilih) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (dipilih) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent)
                    .selectable(selected = dipilih, role = Role.RadioButton) { if (!dipilih) onPilih(kode) }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

/** Tombol kecil "+ Dzikir setelah sholat"; setelah dicatat menjadi pil hijau (ketuk lagi = batal). */
@Composable
internal fun TombolDzikirSetelah(dicatat: Boolean, bisaDiubah: Boolean, onUbah: (Boolean) -> Unit) {
    val hijau = Color(0xFF14A87D)
    val warna = if (dicatat) hijau.teks() else MaterialTheme.colorScheme.primary
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(top = 2.dp)
            .height(28.dp)
            .clip(CircleShape)
            .then(if (dicatat) Modifier.background(hijau.copy(alpha = 0.14f)) else Modifier)
            .toggleable(value = dicatat, enabled = bisaDiubah, role = Role.Checkbox) { onUbah(it) }
            .padding(horizontal = 10.dp)
    ) {
        Icon(if (dicatat) Icons.Default.Check else Icons.Default.Add, contentDescription = null, tint = warna, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text("Dzikir setelah sholat", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = warna)
    }
}
