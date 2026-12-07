package com.islami.Aha.ui.home.components

import androidx.compose.foundation.layout.Box
import com.islami.Aha.ui.components.sasaranTur
import com.islami.Aha.ui.theme.teks

import androidx.compose.material3.MaterialTheme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.material.icons.rounded.Mosque
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.graphics.Color
import com.islami.Aha.R
import com.islami.Aha.data.model.Habit
import com.islami.Aha.ui.theme.Emerald
import com.islami.Aha.ui.theme.Gold
import com.islami.Aha.ui.theme.InfoBlue

@Composable
fun HabitSectionHeader(
    completedCount: Int,
    totalCount: Int,
    progressTextOverride: String? = null,
    judul: String? = null,
    keterangan: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = judul ?: stringResource(R.string.home_habit_today_title),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            if (keterangan != null) {
                Text(keterangan, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Surface(
            shape = RoundedCornerShape(50),
            color = Color(0xFFF2C66D).copy(alpha = 0.16f)
        ) {
            Text(
                text = progressTextOverride
                    ?: stringResource(R.string.home_habit_progress_format, completedCount, totalCount),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFF2C66D).teks(),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
    }
    Spacer(Modifier.height(12.dp))
}

@Composable
fun HomeHabitItem(
    habit: Habit,
    onCheckedChange: (Boolean) -> Unit,
    onToggleReminder: () -> Unit,
    currentTime: String,
    jamDicatat: String? = null,
    modifier: Modifier = Modifier,
    /** Sholat wajib yang ditandai "Tertinggal" hari ini. */
    tertinggal: Boolean = false,
    /** null = kartu tanpa tombol Tertinggal (bukan sholat wajib). */
    onTertinggal: (() -> Unit)? = null,
    onBatalTertinggal: () -> Unit = {},
    /** Hari Jumat (laki-laki): true = kartu Jumat (bisa diganti Dzuhur), false = kartu Dzuhur pengganti. */
    opsiJumat: Boolean? = null,
    onGantiTengahHari: (keDzuhur: Boolean) -> Unit = {},
    /** Paket 1: waktu sholat belum masuk; lingkaran terkunci dan ketukan hanya memberi tahu. */
    terkunci: Boolean = false,
    /** Paket 1: cara sholat tersimpan (kartu sudah dicentang); null + [onCaraSholat] null = tidak ditampilkan. */
    caraSholat: String? = null,
    onCaraSholat: ((String) -> Unit)? = null,
    /** Paket 1: tombol dzikir setelah sholat; null = tidak ditampilkan. */
    dzikirSetelah: com.islami.Aha.ui.home.DzikirSetelahUi? = null,
    onDzikirSetelah: (Boolean) -> Unit = {},
    /** Paket 2: waktu sholat ini udzur (Mode Cuti): terkunci tanpa tombol apa pun. */
    udzur: Boolean = false,
    /** P1: "HH.MM" jendela waktunya terbuka (kartu terkunci); null = tidak ditampilkan. */
    terbukaPukul: String? = null,
    /** 1.3.1: kartu yang dijelaskan tur Beranda (tombol Tertinggal dan lonceng ikut disorot). */
    sasaranTur: Boolean = false
) {
    val completionStateDescription = if (habit.isCompleted) {
        stringResource(R.string.home_completed_cd)
    } else {
        stringResource(R.string.home_not_completed_cd)
    }
    val reminderStateDescription = if (habit.isReminderEnabled) {
        stringResource(R.string.notification_switch_habit_on_format, habit.name)
    } else {
        stringResource(R.string.notification_switch_habit_off_format, habit.name)
    }

    // Waktu sholat yang sedang berjalan diberi bingkai emas.
    val isCurrentPrayer = isCurrentPrayerTime(habit.time, currentTime) && !habit.isCompleted && !tertinggal && !terkunci && !udzur
    val hijau = Color(0xFF14A87D)
    val emas = Color(0xFFF2C66D)
    val shape = RoundedCornerShape(16.dp)
    val context = LocalContext.current
    // 1.3.0: kartu Tertinggal bisa langsung dicentang setelah dikonfirmasi (dulu chip harus dibatalkan dulu).
    var konfirmasiSudah by remember { mutableStateOf(false) }
    if (konfirmasiSudah) {
        KonfirmasiUbahSudah(
            nama = habit.name.removePrefix("Sholat ").ifBlank { habit.name },
            onYa = { konfirmasiSudah = false; onCheckedChange(true) },
            onBatal = { konfirmasiSudah = false }
        )
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .then(if (isCurrentPrayer) Modifier.border(1.dp, emas.copy(alpha = 0.7f), shape) else Modifier)
            .toggleable(value = habit.isCompleted, role = Role.Checkbox) {
                when {
                    udzur -> android.widget.Toast.makeText(
                        context, "Udzur (Mode Cuti): ${habit.name.removePrefix("Sholat ")} tidak perlu dicatat",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                    terkunci -> peringatkanBelumMasuk(context, habit, terbukaPukul)
                    tertinggal -> konfirmasiSudah = true
                    else -> onCheckedChange(!habit.isCompleted)
                }
            }
            .semantics { stateDescription = completionStateDescription }
            .padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .then(
                    when {
                        habit.isCompleted -> Modifier.background(hijau)
                        tertinggal -> Modifier.background(MerahTertinggal)
                        terkunci || udzur -> Modifier.border(2.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), CircleShape)
                        else -> Modifier.border(2.dp, if (isCurrentPrayer) emas else MaterialTheme.colorScheme.outline, CircleShape)
                    }
                )
        ) {
            if (terkunci || udzur) {
                Icon(
                    Icons.Default.Lock, contentDescription = if (udzur) "Udzur (Mode Cuti)" else "Belum masuk waktu",
                    tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(14.dp)
                )
            } else {
                IsiLingkaran(selesai = habit.isCompleted, tertinggal = tertinggal, ukuran = 18.dp)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = habit.name.removePrefix("Sholat ").ifBlank { habit.name },
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (habit.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                val keterangan = habit.time.ifEmpty { habit.description }
                if (keterangan.isNotEmpty()) {
                    Text(keterangan.replace(":", "."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (isCurrentPrayer) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Sekarang",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = emas.teks(),
                        modifier = Modifier.clip(CircleShape).background(emas.copy(alpha = 0.16f)).padding(horizontal = 8.dp, vertical = 1.dp)
                    )
                } else if (udzur) {
                    Spacer(Modifier.width(8.dp))
                    Text("Udzur", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else if (terkunci && terbukaPukul != null) {
                    Spacer(Modifier.width(8.dp))
                    TeksTerbukaPukul(terbukaPukul)
                } else if (habit.isCompleted) {
                    Spacer(Modifier.width(8.dp))
                    Text(if (jamDicatat != null) "Dicatat $jamDicatat" else "Dicatat", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = hijau.teks())
                }
            }
            if (!udzur) AksiSholatWajib(
                habit = habit,
                currentTime = currentTime,
                tertinggal = tertinggal,
                onTertinggal = onTertinggal,
                onBatalTertinggal = onBatalTertinggal,
                opsiJumat = opsiJumat,
                onGantiTengahHari = onGantiTengahHari,
                sasaranTur = sasaranTur
            )
            if (habit.isCompleted && onCaraSholat != null) {
                PilihCaraSholat(cara = caraSholat, onPilih = onCaraSholat)
            }
            if (dzikirSetelah != null) {
                TombolDzikirSetelah(dzikirSetelah.dicatat, dzikirSetelah.bisaDiubah, onDzikirSetelah, susulan = dzikirSetelah.susulan)
            }
        }
        IconButton(
            onClick = onToggleReminder,
            modifier = if (sasaranTur) Modifier.sasaranTur(com.islami.Aha.ui.components.TurAha.LONCENG) else Modifier
        ) {
            Icon(
                imageVector = if (habit.isReminderEnabled) Icons.Outlined.Notifications else Icons.Outlined.NotificationsOff,
                contentDescription = reminderStateDescription,
                tint = if (habit.isReminderEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}


/**
 * Baris aksi kecil di kartu sholat wajib: "Tertinggal" (setelah waktunya masuk), tanda tertinggal
 * yang bisa dibatalkan, dan di hari Jumat (laki-laki) pilihan Jumat <-> Dzuhur.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun AksiSholatWajib(
    habit: Habit,
    currentTime: String,
    tertinggal: Boolean,
    onTertinggal: (() -> Unit)?,
    onBatalTertinggal: () -> Unit,
    opsiJumat: Boolean?,
    onGantiTengahHari: (Boolean) -> Unit,
    sasaranTur: Boolean = false
) {
    var konfirmasiGanti by remember { mutableStateOf(false) }
    val bisaTertinggal = onTertinggal != null && !habit.isCompleted && !tertinggal && waktuSudahMasuk(habit.time, currentTime)
    if (!bisaTertinggal && !tertinggal && opsiJumat == null) return
    // 1.3.1: FlowRow supaya "Ganti Dzuhur" turun ke baris baru di layar sempit/huruf besar (dulu terpotong).
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.padding(top = 4.dp)
    ) {
        if (tertinggal || bisaTertinggal) {
            Box(if (sasaranTur) Modifier.sasaranTur(com.islami.Aha.ui.components.TurAha.TERTINGGAL) else Modifier) {
                TombolTertinggal(aktif = tertinggal, onTandai = { onTertinggal?.invoke() }, onBatal = onBatalTertinggal)
            }
        }
        when (opsiJumat) {
            true -> AksiKecil("Tidak Jumat? Ganti Dzuhur") {
                if (habit.isCompleted || tertinggal) konfirmasiGanti = true else onGantiTengahHari(true)
            }
            false -> AksiKecil("Kembali ke Jumat") {
                if (habit.isCompleted || tertinggal) konfirmasiGanti = true else onGantiTengahHari(false)
            }
            null -> Unit
        }
    }
    if (konfirmasiGanti && opsiJumat != null) {
        val dari = if (opsiJumat) "Jumat" else "Dzuhur"
        val ke = if (opsiJumat) "Dzuhur" else "Jumat"
        AlertDialog(
            onDismissRequest = { konfirmasiGanti = false },
            title = { Text("Ganti ke $ke?") },
            text = { Text("Catatan $dari hari ini akan dihapus. Satu hari Jumat hanya mencatat salah satu: Jumat atau Dzuhur.") },
            confirmButton = {
                TextButton(onClick = { konfirmasiGanti = false; onGantiTengahHari(opsiJumat) }) { Text("Ganti ke $ke") }
            },
            dismissButton = { TextButton(onClick = { konfirmasiGanti = false }) { Text("Batal") } }
        )
    }
}

/**
 * Tombol "Tertinggal" untuk kartu puasa & habit sunnah: muncul setelah [waktu] masuk (habit tanpa
 * jam = sepanjang hari). Ketuk sekali = tandai (tombol jadi merah), ketuk lagi = batalkan.
 * Hilang bila sudah dicentang.
 */
@Composable
internal fun AksiTertinggal(
    selesai: Boolean,
    waktu: String?,
    currentTime: String,
    tertinggal: Boolean,
    onTertinggal: () -> Unit,
    onBatal: () -> Unit
) {
    val bisa = !selesai && !tertinggal && (waktu.isNullOrBlank() || waktuSudahMasuk(waktu, currentTime))
    if (!bisa && !tertinggal) return
    TombolTertinggal(aktif = tertinggal, onTandai = onTertinggal, onBatal = onBatal)
}

/**
 * Ibadah yang ditandai Tertinggal tidak bisa langsung dicentang lewat lingkaran: tanda harus
 * dibatalkan dulu lewat tombol Tertinggal, supaya ketukan tak sengaja tidak mengubah catatan.
 */
internal const val PESAN_MASIH_TERTINGGAL =
    "Masih ditandai Tertinggal. Ketuk tombol Tertinggal untuk membatalkannya dulu."

/** 1.3.0: "Ubah jadi sudah?" saat lingkaran kartu yang ditandai Tertinggal diketuk. */
@Composable
internal fun KonfirmasiUbahSudah(nama: String, onYa: () -> Unit, onBatal: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onBatal,
        title = { Text("Ubah jadi sudah?") },
        text = { Text("$nama sedang ditandai tertinggal. Ubah jadi sudah dikerjakan?") },
        confirmButton = { androidx.compose.material3.TextButton(onClick = onYa) { Text("Ya, sudah") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onBatal) { Text("Batal") } }
    )
}

internal fun peringatkanTertinggal(context: android.content.Context) {
    android.widget.Toast.makeText(context, PESAN_MASIH_TERTINGGAL, android.widget.Toast.LENGTH_SHORT).show()
}

/** Paket 1: kartu sholat wajib dikunci sampai waktunya masuk. */
internal fun peringatkanBelumMasuk(context: android.content.Context, habit: Habit, terbukaPukul: String? = null) {
    val nama = habit.name.removePrefix("Sholat ").ifBlank { habit.name }
    val pesan = if (terbukaPukul != null) teksPesanTerkunci(nama, terbukaPukul) else {
        val jam = habit.time.takeIf { it.isNotBlank() }?.let { " (${it.replace(":", ".")})" }.orEmpty()
        "Waktu $nama belum masuk$jam"
    }
    android.widget.Toast.makeText(context, pesan, android.widget.Toast.LENGTH_SHORT).show()
}

/** P1: pesan singkat saat kartu terkunci diketuk. */
fun teksPesanTerkunci(nama: String, terbukaPukul: String): String = "$nama bisa dicatat mulai pukul $terbukaPukul"

/** P1: "Terbuka pukul HH.MM" di bawah nama kartu yang terkunci. */
@Composable
internal fun TeksTerbukaPukul(jam: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(12.dp))
        Spacer(Modifier.width(4.dp))
        Text("Terbuka pukul $jam", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Merah penanda "Tertinggal": lingkaran kartu dan tombol yang sedang aktif. */
internal val MerahTertinggal = Color(0xFFE5675A)

/**
 * Isi lingkaran status di kartu ibadah: centang (sudah dikerjakan), silang (tertinggal), atau kosong.
 * Warna latarnya diatur pemanggil (hijau/biru saat selesai, [MerahTertinggal] saat tertinggal).
 */
@Composable
internal fun IsiLingkaran(selesai: Boolean, tertinggal: Boolean, ukuran: Dp, warnaIkon: Color = Color.White) {
    when {
        selesai -> Icon(Icons.Default.Check, contentDescription = null, tint = warnaIkon, modifier = Modifier.size(ukuran))
        tertinggal -> Icon(Icons.Default.Close, contentDescription = null, tint = Color.White, modifier = Modifier.size(ukuran))
    }
}

/**
 * Satu tombol untuk menandai dan membatalkan "Tertinggal". Belum aktif: teks biasa. Aktif: pil merah
 * dengan tanda silang; mengetuknya lagi membatalkan tanda.
 */
@Composable
internal fun TombolTertinggal(aktif: Boolean, onTandai: () -> Unit, onBatal: () -> Unit) {
    val keterangan = if (aktif) "Ditandai tertinggal. Ketuk lagi untuk membatalkan." else "Belum ditandai"
    // 1.3.0: belum aktif = tombol netral bergaris "Tandai tertinggal" (dulu teks hijau "Tertinggal" yang
    // terbaca seperti status/selesai). Aktif = pil merah "Tertinggal" dengan silang.
    val warnaTeks = if (aktif) MerahTertinggal.teks() else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .height(30.dp)
            .clip(CircleShape)
            .then(
                if (aktif) Modifier.background(MerahTertinggal.copy(alpha = 0.16f))
                else Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
            )
            .toggleable(value = aktif, role = Role.Switch) { if (aktif) onBatal() else onTandai() }
            .semantics { stateDescription = keterangan }
            .padding(horizontal = 10.dp)
    ) {
        if (aktif) {
            Icon(Icons.Default.Close, contentDescription = null, tint = warnaTeks, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(if (aktif) "Tertinggal" else "Tandai tertinggal", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = warnaTeks, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun AksiKecil(label: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
        modifier = Modifier.height(30.dp)
    ) {
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
    }
}

/** "HH:mm" waktu sholat sudah lewat/masuk dibanding jam sekarang ("HH:mm"). Tak terbaca = false. */
internal fun waktuSudahMasuk(habitTime: String, currentTime: String): Boolean {
    fun menit(t: String): Int? {
        val bagian = t.trim().split(":")
        if (bagian.size < 2) return null
        val j = bagian[0].trim().toIntOrNull() ?: return null
        val m = bagian[1].trim().take(2).toIntOrNull() ?: return null
        return j * 60 + m
    }
    val waktu = menit(habitTime) ?: return false
    val sekarang = menit(currentTime) ?: return false
    return sekarang >= waktu
}
