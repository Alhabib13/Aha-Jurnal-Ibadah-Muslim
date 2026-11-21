package com.islami.Aha.ui.home.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.islami.Aha.data.research.ModeCutiPerJam
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

private val zona: ZoneId get() = ZoneId.systemDefault()

/** "16.05" (hari ini) / "kemarin 21.10" / "Sel 18 Nov 21.10". */
internal fun labelJam(ms: Long, nowMs: Long = System.currentTimeMillis()): String {
    val t = Instant.ofEpochMilli(ms).atZone(zona)
    val hari = LocalDate.ofInstant(Instant.ofEpochMilli(nowMs), zona)
    val jam = "%02d.%02d".format(t.hour, t.minute)
    return when (t.toLocalDate()) {
        hari -> jam
        hari.minusDays(1) -> "kemarin $jam"
        else -> t.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", java.util.Locale.forLanguageTag("id-ID"))) + " $jam"
    }
}

internal fun namaWaktu(detail: String) = detail.replaceFirstChar { it.uppercase() }

/** "Pilih jam lain" di Mode Cuti boleh mundur sampai sekian hari. */
internal const val MUNDUR_MAKS_HARI = 7L

/** Label hari untuk pilihan tanggal: "Hari ini" / "Kemarin" / "Sel 18 Nov". */
internal fun labelHari(t: LocalDate, hariIni: LocalDate): String = when (t) {
    hariIni -> "Hari ini"
    hariIni.minusDays(1) -> "Kemarin"
    else -> t.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", java.util.Locale.forLanguageTag("id-ID")))
}

/**
 * Jam [jam] pada hari yang [hari] (bila diisi), atau pada hari pertama yang membuatnya masuk rentang
 * [palingAwalMs]..[palingAkhirMs] (rentang pendek, mis. satu waktu sholat yang melewati tengah malam).
 */
internal fun jamDalamRentang(jam: LocalTime, hari: LocalDate?, palingAwalMs: Long, palingAkhirMs: Long, z: ZoneId = zona): Long? {
    val kandidat = if (hari != null) sequenceOf(hari)
    else generateSequence(Instant.ofEpochMilli(palingAwalMs).atZone(z).toLocalDate()) { it.plusDays(1) }.take(4)
    return kandidat.map { it.atTime(jam).atZone(z).toInstant().toEpochMilli() }.firstOrNull { it in palingAwalMs..palingAkhirMs }
}

/**
 * Memilih satu jam dalam [palingAwalMs]..[palingAkhirMs] (bisa melewati tengah malam). [pilihHari]: rentang
 * beberapa hari (Mode Cuti, mundur sampai [MUNDUR_MAKS_HARI] hari) -> hari dipilih lewat chip, bawaan
 * hari [awalMs]. Tanpa itu, tanggal dipilih otomatis (hari pertama yang membuat jamnya masuk rentang).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PemilihJam(awalMs: Long, palingAwalMs: Long, palingAkhirMs: Long, pilihHari: Boolean = false, onHasil: (Long?) -> Unit) {
    val awal = Instant.ofEpochMilli(awalMs).atZone(zona)
    var hari by remember { mutableStateOf(awal.toLocalDate()) }
    if (pilihHari) {
        val hariAkhir = Instant.ofEpochMilli(palingAkhirMs).atZone(zona).toLocalDate()
        val hariAwal = Instant.ofEpochMilli(palingAwalMs).atZone(zona).toLocalDate()
        val daftar = generateSequence(hariAkhir) { it.minusDays(1) }.takeWhile { !it.isBefore(hariAwal) }.toList()
        if (daftar.size > 1) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                daftar.forEach { t ->
                    FilterChip(selected = t == hari, onClick = { hari = t }, label = { Text(labelHari(t, hariAkhir)) })
                }
            }
        }
    }
    val state = rememberTimePickerState(initialHour = awal.hour, initialMinute = awal.minute, is24Hour = true)
    TimeInput(state = state)
    val hasil = remember(state.hour, state.minute, hari) {
        jamDalamRentang(LocalTime.of(state.hour, state.minute), hari.takeIf { pilihHari }, palingAwalMs, palingAkhirMs)
    }
    androidx.compose.runtime.LaunchedEffect(hasil) { onHasil(hasil) }
    if (hasil == null) {
        Text(
            "Pilih jam antara ${labelJam(palingAwalMs)} dan ${labelJam(palingAkhirMs)}.",
            fontSize = 12.sp, color = MaterialTheme.colorScheme.error
        )
    }
}

/**
 * "Mulai halangan jam berapa?" (menyalakan Mode Cuti) atau "Suci sejak jam berapa?" (mematikan).
 * Satu ketukan "Sekarang" langsung menyimpan; "Pilih jam lain" membuka pemilih jam (hari + jam, mundur sampai 7 hari).
 */
@Composable
fun DialogJamModeCuti(
    mulai: Boolean,
    palingAwalMs: Long,
    onSimpan: (Long) -> Unit,
    onBatal: () -> Unit,
    /** Hanya saat mematikan: periode baru saja dimulai (salah tekan) -> hapus seluruh periodenya. */
    onSalahTekan: (() -> Unit)? = null
) {
    val now = remember { System.currentTimeMillis() }
    var pilihJam by remember { mutableStateOf(false) }
    var hasil by remember { mutableStateOf<Long?>(now) }
    AlertDialog(
        onDismissRequest = onBatal,
        title = { Text(if (mulai) "Mulai halangan jam berapa?" else "Suci sejak jam berapa?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (mulai) "Sholat yang waktunya habis sebelum jam ini tetap bisa dicatat."
                    else "Sholat sejak jam ini bisa dicatat lagi.",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (pilihJam) {
                    // Paling jauh 7 hari ke belakang, tidak sebelum periode sebelumnya / jam mulai haid.
                    val awal = maxOf(palingAwalMs, now - MUNDUR_MAKS_HARI * 24 * 60 * 60 * 1000L)
                    PemilihJam(now, awal, now, pilihHari = true) { hasil = it }
                } else {
                    PilihanPenuh("Sekarang (${labelJam(now)})") { onSimpan(now) }
                    PilihanPenuh("Pilih jam lain") { pilihJam = true }
                    if (onSalahTekan != null) PilihanPenuh("Salah tekan, batalkan Mode Cuti tadi") { onSalahTekan() }
                }
            }
        },
        confirmButton = {
            if (pilihJam) TextButton(onClick = { hasil?.let(onSimpan) }, enabled = hasil != null) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onBatal) { Text("Batal") } }
    )
}

/** Haid mulai di tengah waktu sholat yang belum dicatat. Satu ketukan per jawaban. */
@Composable
fun DialogSudahSempat(slot: ModeCutiPerJam.SlotWaktu, mulaiHaidMs: Long, onSudah: () -> Unit, onBelum: () -> Unit) {
    val nama = namaWaktu(slot.detail)
    AlertDialog(
        onDismissRequest = {},
        title = { Text("Sudah sempat sholat $nama?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Waktu $nama masuk ${labelJam(slot.mulaiMs)}, halangan mulai ${labelJam(mulaiHaidMs)}.",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                PilihanPenuh("Sudah") { onSudah() }
                PilihanPenuh("Belum") { onBelum() }
            }
        },
        confirmButton = {}
    )
}

/** Jam sholat untuk jawaban "sudah"; bawaan = jam adzan (satu ketukan "Simpan"). */
@Composable
fun DialogJamSholat(slot: ModeCutiPerJam.SlotWaktu, palingAkhirMs: Long, onSimpan: (Long) -> Unit, onBatal: () -> Unit) {
    var hasil by remember { mutableStateOf<Long?>(slot.mulaiMs) }
    AlertDialog(
        onDismissRequest = onBatal,
        title = { Text("Jam berapa sholat ${namaWaktu(slot.detail)}?") },
        text = { Column { PemilihJam(slot.mulaiMs, slot.mulaiMs, palingAkhirMs) { hasil = it } } },
        confirmButton = { TextButton(onClick = { hasil?.let(onSimpan) }, enabled = hasil != null) { Text("Simpan") } },
        dismissButton = { TextButton(onClick = onBatal) { Text("Batal") } }
    )
}

/**
 * Mode Cuti dimatikan terlambat: "Sejak suci jam X, sholat apa saja yang sudah dikerjakan?". Centang
 * beserta jamnya (bawaan: adzan, atau jam suci bila lebih akhir). Tidak dicentang = tidak dicatat.
 */
@Composable
fun DialogSejakSuci(
    suciMs: Long,
    slots: List<ModeCutiPerJam.SlotWaktu>,
    onSimpan: (List<Pair<ModeCutiPerJam.SlotWaktu, Long>>) -> Unit
) {
    val now = remember { System.currentTimeMillis() }
    val dipilih = remember { mutableStateMapOf<ModeCutiPerJam.SlotWaktu, Long>() }
    var ubahJam by remember { mutableStateOf<ModeCutiPerJam.SlotWaktu?>(null) }
    AlertDialog(
        onDismissRequest = {},
        title = { Text("Sejak suci jam ${labelJam(suciMs)}, sholat apa saja yang sudah dikerjakan?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                slots.forEach { s ->
                    val jam = dipilih[s]
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable {
                            if (jam == null) dipilih[s] = ModeCutiPerJam.jamBawaan(s, suciMs) else dipilih.remove(s)
                        }
                    ) {
                        Checkbox(checked = jam != null, onCheckedChange = null)
                        Spacer(Modifier.width(8.dp))
                        Text(namaWaktu(s.detail) + if (s.tanggal != LocalDate.now()) " (${s.tanggal.dayOfMonth}/${s.tanggal.monthValue})" else "",
                            modifier = Modifier.weight(1f))
                        if (jam != null) {
                            FilterChip(selected = true, onClick = { ubahJam = s }, label = { Text("jam ${labelJam(jam)}") })
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSimpan(dipilih.toList()) }) { Text(if (dipilih.isEmpty()) "Belum ada" else "Simpan") } }
    )
    ubahJam?.let { s ->
        var hasil by remember(s) { mutableStateOf<Long?>(dipilih[s]) }
        AlertDialog(
            onDismissRequest = { ubahJam = null },
            title = { Text("Jam berapa sholat ${namaWaktu(s.detail)}?") },
            text = {
                Column {
                    PemilihJam(dipilih[s] ?: s.mulaiMs, maxOf(s.mulaiMs, suciMs), minOf(s.akhirMs, now)) { hasil = it }
                }
            },
            confirmButton = {
                TextButton(onClick = { hasil?.let { dipilih[s] = it }; ubahJam = null }, enabled = hasil != null) { Text("Simpan") }
            },
            dismissButton = { TextButton(onClick = { ubahJam = null }) { Text("Batal") } }
        )
    }
}
