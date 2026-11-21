package com.islami.Aha.ui.onboarding

import com.islami.Aha.ui.domisili.PilihDomisili
import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Mosque
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.islami.Aha.R
import com.islami.Aha.ui.consent.ResearchConsentContent
import com.islami.Aha.ui.settings.LegalDocumentActivity
import com.islami.Aha.util.AgeRange
import com.islami.Aha.util.GenderProfile
import com.islami.Aha.util.NotificationScheduler
import com.islami.Aha.util.StatusAktivitas

private const val HAL_SELAMAT_DATANG = 0
private const val HAL_FITUR = 1
private const val HAL_PROFIL = 2
private const val HAL_USIA = 3
private const val HAL_PERSETUJUAN = 4
private const val HAL_PILIHAN = 5
private const val HAL_LOKASI = 6
private const val HAL_NOTIFIKASI = 7
private const val JUMLAH_HAL = 8

private val PinkCuti = Color(0xFFF48FB1)
private val Emas = Color(0xFFE2B65A)

/**
 * Onboarding: pengenalan → profil ibadah (permanen) → usia & kesibukan → persetujuan penelitian
 * → ibadah yang biasa dilakukan → izin lokasi → izin notifikasi lalu (di halaman yang sama)
 * izin "Alarm & pengingat" agar pengingat tepat waktu. Halaman tidak bisa digeser; berpindah hanya lewat tombol,
 * supaya setiap keputusan diambil dengan tindakan aktif.
 */
@Composable
fun OnboardingScreen(
    onFinish: () -> Unit,
    onNavigateToLogin: () -> Unit = {},
    viewModel: OnboardingViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    var halaman by rememberSaveable { mutableIntStateOf(HAL_SELAMAT_DATANG) }
    val butuhIzinNotifikasi = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    // Halaman notifikasi punya dua tahap: izin notifikasi, lalu izin alarm tepat waktu.
    var tahapAlarm by rememberSaveable { mutableStateOf(false) }
    // Tahap ketiga (HP Xiaomi/Oppo/Vivo/Huawei dkk.): panduan Autostart & baterai, sekali saja.
    var tahapPanduan by rememberSaveable { mutableStateOf(false) }
    val prefsPerangkat = remember { com.islami.Aha.util.SecurePrefsProvider.get(context) }

    /** Akhir langkah Notifikasi: panduan dulu bila HP membutuhkannya, lalu onboarding selesai. */
    fun selesai() {
        if (com.islami.Aha.util.PanduanPengingat.perluDitampilkan(prefsPerangkat)) {
            tahapPanduan = true
            halaman = HAL_NOTIFIKASI
        } else {
            onFinish()
        }
    }

    // Langkah domisili manual (di halaman Lokasi): peserta penelitian yang tidak memberi izin lokasi.
    var tahapDomisili by rememberSaveable { mutableStateOf(false) }

    fun lanjut() {
        var berikut = halaman + 1
        // Paket 3: di bawah 18 tahun tidak ditawari ikut penelitian (keputusannya tidak dicatat).
        if (berikut == HAL_PERSETUJUAN && !viewModel.bolehIkutPenelitian()) berikut++
        when {
            berikut >= JUMLAH_HAL -> selesai()
            berikut == HAL_NOTIFIKASI && !butuhIzinNotifikasi -> {
                if (NotificationScheduler.canScheduleExactAlarms(context)) selesai()
                else { tahapAlarm = true; halaman = berikut }
            }
            else -> halaman = berikut
        }
    }

    fun setelahIzinNotifikasi() {
        if (NotificationScheduler.canScheduleExactAlarms(context)) selesai() else tahapAlarm = true
    }

    /** Setelah langkah izin lokasi: peserta tanpa izin lokasi memilih domisili manual dulu. */
    fun setelahIzinLokasi() {
        if (viewModel.perluPilihDomisili(com.islami.Aha.util.LocationHelper.hasLocationPermission(context))) tahapDomisili = true
        else lanjut()
    }

    val izinLokasi = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { setelahIzinLokasi() }
    val izinNotifikasi = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { setelahIzinNotifikasi() }
    // Pengaturan sistem tidak mengembalikan hasil; apa pun pilihannya, lanjut ke akhir.
    val izinAlarm = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { selesai() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        when (halaman) {
            HAL_SELAMAT_DATANG -> SelamatDatang(onMulai = { lanjut() }, onMasuk = onNavigateToLogin)
            HAL_FITUR -> Kerangka(halaman, aksiKanan = "Lewati" to { halaman = HAL_PROFIL }) {
                PengenalanFitur(onLanjut = { lanjut() })
            }
            HAL_PROFIL -> Kerangka(halaman) {
                PilihProfil(
                    onSimpan = { profil -> viewModel.simpanProfil(profil); lanjut() },
                    onNanti = { lanjut() }
                )
            }
            HAL_USIA -> Kerangka(halaman) {
                PilihUsia(onLanjut = { umur, izinWali, status -> viewModel.simpanUsia(umur, izinWali, status); lanjut() })
            }
            HAL_PERSETUJUAN -> Kerangka(halaman) {
                ResearchConsentContent(
                    onAccept = { viewModel.simpanPersetujuan(true); lanjut() },
                    onDecline = { viewModel.simpanPersetujuan(false); lanjut() },
                    onOpenPrivacyPolicy = {
                        context.startActivity(
                            Intent(context, LegalDocumentActivity::class.java)
                                .putExtra(LegalDocumentActivity.EXTRA_DOCUMENT_TYPE, LegalDocumentActivity.DOC_PRIVACY)
                        )
                    }
                )
            }
            HAL_PILIHAN -> Kerangka(halaman, aksiKanan = "Lewati" to { lanjut() }) {
                PilihIbadahAwal(
                    onSimpan = { pilihan -> viewModel.simpanPilihanAwal(pilihan); lanjut() },
                    onBelumAda = { viewModel.simpanPilihanAwal(emptySet()); lanjut() }
                )
            }
            HAL_LOKASI -> if (tahapDomisili) Kerangka(halaman) {
                PilihDomisili(
                    onPilih = { prov, kab -> viewModel.simpanDomisili(prov, kab); lanjut() },
                    onLewati = { lanjut() }
                )
            } else Kerangka(halaman) {
                LayarIzin(
                    icon = Icons.Rounded.LocationOn,
                    warnaIcon = MaterialTheme.colorScheme.primary,
                    judul = "Jadwal sholat yang tepat\nuntuk kotamu",
                    isi = "Aha memakai lokasi HP untuk menghitung waktu sholat. Titik lokasimu tidak dikirim ke server. " +
                        "Bila kamu ikut penelitian, yang dicatat hanya nama kabupaten/kota, provinsi, dan negaramu.",
                    petunjuk = "Setelah ini Android akan menanyakan izin. Pilih “Saat aplikasi digunakan”.",
                    tombol = "Izinkan lokasi",
                    tombolNanti = "Nanti saja, pakai jadwal default",
                    onIzinkan = {
                        izinLokasi.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    },
                    onNanti = { setelahIzinLokasi() }
                )
            }
            HAL_NOTIFIKASI -> if (tahapPanduan) Kerangka(halaman) {
                PanduanPengingatLayar(labelLanjut = "Lanjut ke Aha") {
                    com.islami.Aha.util.PanduanPengingat.tandaiDitampilkan(prefsPerangkat)
                    onFinish()
                }
            } else if (tahapAlarm) Kerangka(halaman) {
                LayarIzin(
                    icon = Icons.Rounded.Alarm,
                    warnaIcon = Emas,
                    judul = "Pengingat tepat\npada waktunya",
                    isi = "Tanpa izin “Alarm & pengingat”, Android bisa menunda pengingat sholat beberapa menit atau lebih. Izinkan supaya pengingat berbunyi tepat waktu.",
                    petunjuk = "Setelah ini pengaturan HP terbuka. Aktifkan “Izinkan setel alarm dan pengingat”, lalu kembali ke Aha.",
                    tombol = "Izinkan alarm tepat waktu",
                    tombolNanti = "Nanti saja",
                    onIzinkan = {
                        val intent = NotificationScheduler.exactAlarmSettingsIntent(context)
                        if (intent == null || runCatching { izinAlarm.launch(intent) }.isFailure) selesai()
                    },
                    onNanti = { selesai() }
                )
            } else Kerangka(halaman) {
                LayarIzin(
                    icon = Icons.Rounded.NotificationsActive,
                    warnaIcon = Emas,
                    judul = "Pengingat yang\ntidak mengganggu",
                    isi = "Aha mengingatkan waktu sholat dan ibadah sunnah yang kamu pilih. Kamu bisa mematikan pengingat mana pun kapan saja.",
                    petunjuk = null,
                    tombol = "Aktifkan pengingat",
                    tombolNanti = "Nanti saja",
                    onIzinkan = {
                        if (butuhIzinNotifikasi) izinNotifikasi.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else setelahIzinNotifikasi()
                    },
                    onNanti = { setelahIzinNotifikasi() }
                )
            }
        }
    }
}

/** Indikator halaman + tombol kanan atas opsional, lalu isi halaman. */
@Composable
private fun Kerangka(
    halaman: Int,
    aksiKanan: Pair<String, () -> Unit>? = null,
    isi: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(start = 24.dp, end = 12.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                repeat(JUMLAH_HAL) { i ->
                    Box(
                        modifier = Modifier
                            .height(6.dp)
                            .width(if (i == halaman) 24.dp else 6.dp)
                            .clip(CircleShape)
                            .background(
                                if (i <= halaman) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant
                            )
                    )
                }
            }
            if (aksiKanan != null) {
                TextButton(onClick = aksiKanan.second) {
                    Text(aksiKanan.first, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        isi()
    }
}

@Composable
private fun TombolUtama(teks: String, onClick: () -> Unit, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
    ) { Text(teks, fontSize = 17.sp, fontWeight = FontWeight.Bold) }
}

@Composable
private fun TombolKecil(teks: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier
        .fillMaxWidth()
        .height(48.dp)) {
        Text(teks, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SelamatDatang(onMulai: () -> Unit, onMasuk: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(132.dp)
                    .clip(RoundedCornerShape(40.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.logo),
                    contentDescription = "Logo Aha",
                    modifier = Modifier.size(84.dp),
                    colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary)
                )
            }
            Spacer(Modifier.height(28.dp))
            Text(
                "AHA · JURNAL IBADAH MUSLIM",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.sp,
                color = Emas
            )
            Spacer(Modifier.height(12.dp))
            Text(
                "Catat ibadahmu,\npelan-pelan tapi konsisten",
                fontSize = 30.sp,
                lineHeight = 36.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(12.dp))
            Text(
                "Sholat, puasa, dzikir, dan tilawah dalam satu tempat. Tanpa skor, tanpa peringkat — hanya catatanmu sendiri.",
                fontSize = 16.sp,
                lineHeight = 25.sp,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        TombolUtama("Mulai", onMulai)
        TombolKecil("Sudah punya akun? Masuk", onMasuk)
    }
}

@Composable
private fun ColumnScope.PengenalanFitur(onLanjut: () -> Unit) {
    Column(
        modifier = Modifier
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Semua ibadah harian,\nsatu jurnal", fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold)
        Text(
            "Catat yang kamu kerjakan. Yang belum dicatat tidak pernah dihitung gagal.",
            fontSize = 15.sp,
            lineHeight = 23.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        KartuFitur(Icons.Rounded.Mosque, MaterialTheme.colorScheme.primary, "Sholat & puasa",
            "Jadwal sholat sesuai lokasimu, sholat sunnah, puasa Ramadan dan sunnah.")
        KartuFitur(Icons.AutoMirrored.Rounded.MenuBook, Emas, "Dzikir, tilawah & Iqro",
            "Pilih dzikir yang biasa kamu amalkan, catat rentang ayat yang dibaca, atau jilid Iqro terakhir.")
        KartuFitur(Icons.Rounded.BarChart, PinkCuti, "Statistik tanpa penilaian",
            "Lihat kebiasaanmu dari waktu ke waktu. Saat Mode Cuti, ibadah yang tidak wajib tidak dihitung.")
    }
    Column(modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
        TombolUtama("Lanjut", onLanjut)
    }
}

@Composable
private fun KartuFitur(icon: ImageVector, warna: Color, judul: String, isi: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(18.dp)
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(warna.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) { Icon(icon, contentDescription = null, tint = warna, modifier = Modifier.size(26.dp)) }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(judul, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(isi, fontSize = 14.sp, lineHeight = 21.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun ColumnScope.PilihProfil(onSimpan: (GenderProfile) -> Unit, onNanti: () -> Unit) {
    var pilihan by rememberSaveable { mutableStateOf<GenderProfile?>(null) }
    var konfirmasi by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Profil ibadahmu", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
        Text(
            "Dipakai untuk menyesuaikan jadwal: Mode Cuti untuk perempuan, pengingat Sholat Jumat untuk laki-laki.",
            fontSize = 15.sp,
            lineHeight = 23.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            // Ikon yang sama dengan dialog Profil Ibadah di Pengaturan.
            KartuProfil(R.drawable.ic_gender_male, "Laki-laki", pilihan == GenderProfile.MALE,
                Modifier.weight(1f)) { pilihan = GenderProfile.MALE }
            KartuProfil(R.drawable.ic_gender_female, "Perempuan", pilihan == GenderProfile.FEMALE,
                Modifier.weight(1f)) { pilihan = GenderProfile.FEMALE }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Emas.copy(alpha = 0.14f))
                .padding(16.dp)
        ) {
            Icon(Icons.Rounded.Lock, contentDescription = null, tint = Emas, modifier = Modifier.size(22.dp))
            Text(
                "Profil tidak bisa diubah setelah disimpan. Pastikan pilihanmu benar.",
                fontSize = 14.sp,
                lineHeight = 21.sp
            )
        }
    }
    Column(modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
        TombolUtama("Simpan profil", onClick = { konfirmasi = true }, enabled = pilihan != null)
        TombolKecil("Atur nanti", onNanti)
    }
    val terpilih = pilihan
    if (konfirmasi && terpilih != null) {
        val nama = if (terpilih == GenderProfile.MALE) "laki-laki" else "perempuan"
        AlertDialog(
            onDismissRequest = { konfirmasi = false },
            title = { Text("Simpan sebagai $nama?") },
            text = { Text("Profil ibadah tidak bisa diubah lagi setelah disimpan.") },
            confirmButton = { TextButton(onClick = { konfirmasi = false; onSimpan(terpilih) }) { Text("Ya, simpan") } },
            dismissButton = { TextButton(onClick = { konfirmasi = false }) { Text("Periksa lagi") } }
        )
    }
}

@Composable
internal fun KartuProfil(
    iconRes: Int,
    label: String,
    dipilih: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val border = if (dipilih) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        modifier = modifier
            .height(168.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(if (dipilih) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant)
            .border(BorderStroke(2.dp, border), RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
    ) {
        Image(
            painter = painterResource(iconRes),
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onSurface)
        )
        Text(label, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        if (dipilih) Text("Dipilih", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
    }
}

/**
 * Kartu "Lengkapi profil", untuk pengguna dari v1.1.1: tegaskan jenis kelamin sekali sebelum
 * dikunci. [awal] = nilai yang tersimpan sekarang (bisa saja nilai lama yang tertimpa dari server).
 */
@Composable
internal fun ColumnScope.KonfirmasiProfilIbadah(awal: GenderProfile, onBenar: (GenderProfile) -> Unit) {
    var pilihan by rememberSaveable { mutableStateOf(awal) }
    val namaAwal = if (awal == GenderProfile.MALE) "Laki-laki" else "Perempuan"
    Column(
        modifier = Modifier
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Profil ibadahmu: $namaAwal — sudah benar?", fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.ExtraBold)
        Text(
            "Dipakai untuk Mode Cuti (perempuan) dan Sholat Jumat (laki-laki). Kalau keliru, pilih yang benar sekarang.",
            fontSize = 15.sp,
            lineHeight = 23.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            KartuProfil(R.drawable.ic_gender_male, "Laki-laki", pilihan == GenderProfile.MALE,
                Modifier.weight(1f)) { pilihan = GenderProfile.MALE }
            KartuProfil(R.drawable.ic_gender_female, "Perempuan", pilihan == GenderProfile.FEMALE,
                Modifier.weight(1f)) { pilihan = GenderProfile.FEMALE }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Emas.copy(alpha = 0.14f))
                .padding(16.dp)
        ) {
            Icon(Icons.Rounded.Lock, contentDescription = null, tint = Emas, modifier = Modifier.size(22.dp))
            Text(
                "Setelah ini profil ibadah dikunci dan tidak bisa diubah lagi.",
                fontSize = 14.sp,
                lineHeight = 21.sp
            )
        }
    }
    Column(modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
        TombolUtama(
            if (pilihan == awal) "Ya, sudah benar" else "Simpan sebagai ${if (pilihan == GenderProfile.MALE) "laki-laki" else "perempuan"}",
            onClick = { onBenar(pilihan) }
        )
    }
}

/**
 * Paket 3: umur diisi angka (menggantikan pilihan rentang). [umurAwal] / [statusAwal]: isian yang sudah
 * ada (mis. kartu "Lengkapi profil" untuk pengguna lama yang baru punya kesibukan).
 */
@Composable
internal fun ColumnScope.PilihUsia(
    umurAwal: Int? = null,
    statusAwal: StatusAktivitas? = null,
    onLanjut: (umur: Int, izinWali: Boolean, status: StatusAktivitas) -> Unit
) {
    var teksUmur by rememberSaveable { mutableStateOf(umurAwal?.toString().orEmpty()) }
    val umur = com.islami.Aha.data.research.ResearchSchema.Profil.parseUmur(teksUmur)
    var izinWali by rememberSaveable { mutableStateOf(false) }
    var status by rememberSaveable { mutableStateOf(statusAwal) }
    Column(
        modifier = Modifier
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Umur dan kesibukanmu", fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold)
        Text(
            "Cukup umur dalam tahun. Kami tidak meminta tanggal lahir.",
            fontSize = 15.sp,
            lineHeight = 23.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        androidx.compose.material3.OutlinedTextField(
            value = teksUmur,
            onValueChange = { baru -> teksUmur = baru.filter(Char::isDigit).take(3) },
            label = { Text("Umur") },
            suffix = { Text("tahun") },
            isError = teksUmur.isNotEmpty() && umur == null,
            supportingText = if (teksUmur.isNotEmpty() && umur == null) {
                { Text("Isi umur antara ${com.islami.Aha.data.research.ResearchSchema.Profil.UMUR_MIN} dan ${com.islami.Aha.data.research.ResearchSchema.Profil.UMUR_MAKS} tahun.") }
            } else null,
            singleLine = true,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
            ),
            modifier = Modifier.fillMaxWidth()
        )
        if (umur != null && umur < com.islami.Aha.data.research.ResearchSchema.Profil.UMUR_MIN_PENELITIAN) {
            Row(
                verticalAlignment = Alignment.Top,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { izinWali = !izinWali }
                    .padding(8.dp)
            ) {
                Checkbox(checked = izinWali, onCheckedChange = { izinWali = it })
                Text(
                    "Orang tua atau waliku sudah mengizinkan aku memakai aplikasi ini.",
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    modifier = Modifier.padding(top = 12.dp, end = 8.dp)
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("Kesibukan utamamu saat ini", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        StatusAktivitas.entries.forEach { s ->
            BarisPilihan(s.label, status == s) { status = s }
        }
    }
    Column(modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
        TombolUtama(
            "Lanjut",
            onClick = {
                val u = umur
                val kesibukan = status
                if (u != null && kesibukan != null) onLanjut(u, izinWali, kesibukan)
            },
            enabled = umur != null && status != null
        )
    }
}

@Composable
private fun ColumnScope.PilihIbadahAwal(onSimpan: (Set<String>) -> Unit, onBelumAda: () -> Unit) {
    var dipilih by rememberSaveable { mutableStateOf(emptyList<String>()) }
    Column(
        modifier = Modifier
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Ibadah yang biasa\nkamu lakukan",fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold)
        Text(
            "Centang yang sudah biasa kamu kerjakan. Sholat sunnah, puasa sunnah, dan dzikir yang dicentang langsung masuk daftar ibadahmu, dan bisa diubah kapan saja.",
            fontSize = 15.sp,
            lineHeight = 23.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        KelompokPilihan.entries.forEach { kelompok ->
            Spacer(Modifier.height(8.dp))
            Text(kelompok.label, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            OPSI_PILIHAN_AWAL.filter { it.kelompok == kelompok }.forEach { opsi ->
                val centang = opsi.kode in dipilih
                fun ubah() { dipilih = if (centang) dipilih - opsi.kode else dipilih + opsi.kode }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (centang) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { ubah() }
                        .padding(start = 8.dp, end = 16.dp)
                ) {
                    Checkbox(checked = centang, onCheckedChange = { ubah() })
                    Text(opsi.label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
    Column(modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
        TombolUtama(
            if (dipilih.isEmpty()) "Simpan pilihan" else "Simpan ${dipilih.size} pilihan",
            onClick = { onSimpan(dipilih.toSet()) },
            enabled = dipilih.isNotEmpty()
        )
        TombolKecil("Belum ada yang rutin", onBelumAda)
    }
}

@Composable
private fun BarisPilihan(label: String, dipilih: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (dipilih) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(start = 20.dp, end = 8.dp)
    ) {
        Text(label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        RadioButton(selected = dipilih, onClick = onClick)
    }
}

@Composable
private fun ColumnScope.LayarIzin(
    icon: ImageVector,
    warnaIcon: Color,
    judul: String,
    isi: String,
    petunjuk: String?,
    tombol: String,
    tombolNanti: String,
    onIzinkan: () -> Unit,
    onNanti: () -> Unit
) {
    Column(
        modifier = Modifier
            .weight(1f)
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(120.dp)
                .clip(CircleShape)
                .background(warnaIcon.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) { Icon(icon, contentDescription = null, tint = warnaIcon, modifier = Modifier.size(56.dp)) }
        Spacer(Modifier.height(28.dp))
        Text(judul, fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        Text(isi, fontSize = 15.sp, lineHeight = 23.sp, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (petunjuk != null) {
            Spacer(Modifier.height(20.dp))
            Text(petunjuk, fontSize = 13.sp, lineHeight = 20.sp, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    Column(modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
        TombolUtama(tombol, onIzinkan)
        TombolKecil(tombolNanti, onNanti)
    }
}
