package com.islami.Aha.ui.home.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

const val JUDUL_POPUP_DATA = "Lengkapi data penelitian"
const val TEKS_TAUTKAN_POPUP = "Tautkan akun Google agar catatanmu tidak hilang saat aplikasi dihapus atau ganti HP."

/** R6.1: hanya data yang benar-benar kosong, mis. ["kab/kota"] -> "kab/kota"; tiga -> "umur, kesibukan, dan kab/kota". */
fun teksDataKosong(kosong: List<String>): String = when (kosong.size) {
    0 -> "data penelitian"
    1 -> kosong[0]
    2 -> "${kosong[0]} dan ${kosong[1]}"
    else -> kosong.dropLast(1).joinToString(", ") + ", dan " + kosong.last()
}

/**
 * Q2: peserta yang sudah setuju (dari versi lama) tetapi umur/domisili belum ada. Tidak memaksa: "Nanti" menutup
 * (tampil lagi paling cepat 3 hari, maksimal 3 kali). Akun anonim mendapat ajakan menautkan akun Google.
 */
@Composable
fun PopUpDataPenelitian(
    anonim: Boolean,
    onLengkapi: () -> Unit,
    onNanti: () -> Unit,
    onTautkan: () -> Unit,
    kosong: List<String> = listOf("umur", "kesibukan", "kab/kota")
) {
    AlertDialog(
        onDismissRequest = onNanti,
        title = { Text(JUDUL_POPUP_DATA, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Terima kasih sudah ikut penelitian. Ada data yang belum ada: ${teksDataKosong(kosong)}. " +
                        "Cukup sekali, kurang dari satu menit.",
                    fontSize = 14.sp, lineHeight = 21.sp
                )
                if (anonim) Text(TEKS_TAUTKAN_POPUP, fontSize = 14.sp, lineHeight = 21.sp, color = MaterialTheme.colorScheme.primary)
            }
        },
        confirmButton = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Button(onClick = onLengkapi, modifier = Modifier.fillMaxWidth()) { Text("Lengkapi") }
                if (anonim) OutlinedButton(onClick = onTautkan, modifier = Modifier.fillMaxWidth()) { Text("Tautkan akun Google") }
                TextButton(onClick = onNanti, modifier = Modifier.fillMaxWidth()) { Text("Nanti") }
            }
        }
    )
}
