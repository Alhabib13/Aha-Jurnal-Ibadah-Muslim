package com.islami.Aha.ui.settings

import com.islami.Aha.ui.domisili.PilihDomisili
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.islami.Aha.data.research.ResearchLogRepository
import com.islami.Aha.util.GenderProfile
import com.islami.Aha.util.UserPreferencesManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PrivacyDataUiState(
    val ikutPenelitian: Boolean = false,
    val isLoggedIn: Boolean = false,
    /** Akun anonim: bisa mundur penuh (hapus semua data + akun) dari layar ini. */
    val isAnonim: Boolean = false,
    /** ID pengguna, untuk permintaan penghapusan lewat web. */
    val idPengguna: String? = null,
    val showHapusAkunConfirm: Boolean = false,
    val isMenghapusAkun: Boolean = false,
    val showDeleteConfirm: Boolean = false,
    val isDeleting: Boolean = false,
    val message: String? = null,
    /** Paket 3: umur di bawah 18 -> tidak bisa ikut penelitian. */
    val bolehIkut: Boolean = true,
    /** Paket 3: "Kota Kediri, Jawa Timur" + sumbernya; null = belum ada. */
    val domisili: com.islami.Aha.data.domisili.Domisili? = null,
    val izinLokasi: Boolean = false,
    val pilihDomisiliDibuka: Boolean = false,
    val memperbaruiDomisili: Boolean = false,
    /** R2: setuju tetapi akun ini belum boleh mengunggah (anonim di rilis): catatan menunggu di HP. */
    val belumTerkirim: Boolean = false
)

@HiltViewModel
class PrivacyDataViewModel @Inject constructor(
    private val researchLogRepository: ResearchLogRepository,
    firebaseAuth: FirebaseAuth,
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
    private val authRepository: com.islami.Aha.data.repository.AuthRepository,
    private val habitDao: com.islami.Aha.data.local.HabitDao,
    private val userHabitDao: com.islami.Aha.data.local.UserHabitDao,
    private val habitCompletionDao: com.islami.Aha.data.local.HabitCompletionDao,
    private val dzikirHabitRepository: com.islami.Aha.data.dzikir.DzikirHabitRepository,
    private val tilawahState: com.islami.Aha.data.research.TilawahStateRepository,
    private val sharedPreferences: android.content.SharedPreferences
) : ViewModel() {
    private val _uiState = MutableStateFlow(
        PrivacyDataUiState(
            ikutPenelitian = researchLogRepository.researchConsent() == true,
            isLoggedIn = firebaseAuth.currentUser != null,
            isAnonim = firebaseAuth.currentUser?.isAnonymous == true,
            belumTerkirim = researchLogRepository.researchConsent() == true && !researchLogRepository.akunBolehIkutPenelitian(),
            idPengguna = firebaseAuth.currentUser?.uid,
            bolehIkut = researchLogRepository.umurBolehIkutPenelitian(),
            domisili = researchLogRepository.domisili.baca(),
            izinLokasi = com.islami.Aha.util.LocationHelper.hasLocationPermission(context)
        )
    )

    /**
     * Paket 3: ketuk "Domisili". Izin lokasi ada -> perbarui sekarang dari lokasi HP; tidak ada -> pilih
     * provinsi lalu kab/kota.
     */
    fun ketukDomisili() {
        val izin = com.islami.Aha.util.LocationHelper.hasLocationPermission(context)
        _uiState.update { it.copy(izinLokasi = izin) }
        if (!izin) {
            _uiState.update { it.copy(pilihDomisiliDibuka = true) }
            return
        }
        _uiState.update { it.copy(memperbaruiDomisili = true) }
        viewModelScope.launch {
            researchLogRepository.perbaruiDomisiliGps(paksa = true)
            val d = researchLogRepository.domisili.baca()
            _uiState.update {
                it.copy(
                    memperbaruiDomisili = false, domisili = d,
                    message = if (d?.sumber == com.islami.Aha.data.research.ResearchSchema.Profil.SUMBER_GPS) "Domisili diperbarui dari lokasi HP."
                    else "Lokasi HP belum terbaca. Buka Beranda sebentar agar lokasi diperbarui, lalu coba lagi."
                )
            }
        }
    }

    fun tutupPilihDomisili() = _uiState.update { it.copy(pilihDomisiliDibuka = false) }

    fun simpanDomisiliManual(provinsi: String, kabkota: String) {
        researchLogRepository.simpanDomisiliManual(provinsi, kabkota)
        _uiState.update { it.copy(pilihDomisiliDibuka = false, domisili = researchLogRepository.domisili.baca()) }
    }

    fun showHapusAkunConfirm(show: Boolean) = _uiState.update { it.copy(showHapusAkunConfirm = show) }

    /** Akun anonim: hapus semua data di server dan akun Firebase-nya, lalu data di HP. */
    fun hapusSemuaDataDanAkun() {
        _uiState.update { it.copy(showHapusAkunConfirm = false, isMenghapusAkun = true) }
        viewModelScope.launch {
            val hasil = authRepository.hapusAkunAnonim()
            if (hasil.isFailure) {
                _uiState.update {
                    it.copy(isMenghapusAkun = false, message = "Gagal menghapus. Periksa koneksi internet lalu coba lagi. Belum ada yang dihapus.")
                }
                return@launch
            }
            hapusDataLokal()
            _uiState.update {
                it.copy(
                    isMenghapusAkun = false,
                    isAnonim = false,
                    isLoggedIn = false,
                    idPengguna = null,
                    ikutPenelitian = false,
                    message = if (hasil.getOrNull() == true) "Semua datamu dan akunmu sudah dihapus."
                    else "Semua datamu sudah dihapus. Penghapusan akun diproses peneliti paling lambat 30 hari."
                )
            }
        }
    }

    /** Data di HP: habit, catatan, log penelitian, dzikir, tilawah, profil, dan pengingat. */
    private suspend fun hapusDataLokal() {
        runCatching {
            userHabitDao.getActiveReminderHabits().forEach {
                com.islami.Aha.util.NotificationScheduler.cancelHabitReminder(context, it.id)
            }
            com.islami.Aha.util.NotificationScheduler.cancelAllAlarms(context)
        }
        runCatching {
            habitDao.deleteAllHabits()
            userHabitDao.deleteAll()
            habitCompletionDao.deleteAll()
        }
        runCatching { researchLogRepository.clearLocal() }
        runCatching { dzikirHabitRepository.clearLocal() }
        runCatching { tilawahState.clearLocal() }
        sharedPreferences.edit().remove("hasSeeded").apply()
        UserPreferencesManager.clearAll()
        // Mundur dari penelitian: tercatat "tidak ikut" supaya layar persetujuan tidak muncul lagi.
        researchLogRepository.setResearchConsent(false)
    }
    val uiState: StateFlow<PrivacyDataUiState> = _uiState.asStateFlow()

    fun setIkutPenelitian(ikut: Boolean) {
        // Paket 3: di bawah 18 tahun tidak bisa ikut penelitian.
        if (ikut && !researchLogRepository.umurBolehIkutPenelitian()) {
            _uiState.update { it.copy(message = "Penelitian hanya untuk usia 18 tahun ke atas.") }
            return
        }
        researchLogRepository.setResearchConsent(ikut)
        _uiState.update {
            it.copy(
                ikutPenelitian = ikut,
                message = when {
                    !ikut -> "Catatan baru tidak lagi dikirim untuk penelitian."
                    // Paket 3: tanpa akun Google/email catatan menunggu di HP sampai akun ditautkan.
                    !researchLogRepository.akunBolehIkutPenelitian() ->
                        "Tautkan akun Google atau email di Profil supaya catatanmu bisa dikirim untuk penelitian."
                    else -> "Terima kasih, catatanmu akan ikut membantu penelitian."
                }
            )
        }
    }

    fun showDeleteConfirm(show: Boolean) = _uiState.update { it.copy(showDeleteConfirm = show) }

    fun deleteResearchData() {
        _uiState.update { it.copy(showDeleteConfirm = false, isDeleting = true) }
        viewModelScope.launch {
            val status = researchLogRepository.deleteMyResearchData()
            _uiState.update {
                it.copy(
                    isDeleting = false,
                    ikutPenelitian = false,
                    message = if (status.hasIssue) "Gagal menghapus. Periksa koneksi lalu coba lagi."
                    else "Data penelitianmu sudah dihapus. Catatan ibadah di HP tetap ada."
                )
            }
        }
    }

    fun messageShown() = _uiState.update { it.copy(message = null) }
}

/** Pemilih domisili manual, layar sendiri; menyimpan lewat [viewModel] milik Privasi & Data. */
@Composable
fun PilihDomisiliLayar(viewModel: PrivacyDataViewModel, onTutup: () -> Unit) {
    com.islami.Aha.ui.components.LayarPenuh(onTutup = onTutup) {
        PilihDomisili(
            onPilih = { prov, kab ->
                viewModel.simpanDomisiliManual(prov, kab)
                onTutup()
            },
            onLewati = null
        )
    }
}

/** Pengaturan › Privasi & Data: ikut/berhenti penelitian, hapus data penelitian, profil terkunci. */
@Composable
fun PrivacyDataScreen(
    onNavigateBack: () -> Unit,
    /** Domisili manual (izin lokasi ditolak): buka layar pemilih. */
    onPilihDomisili: () -> Unit = {},
    /** R2: anonim yang sudah setuju: langsung ke alur tautkan akun. */
    onTautkanAkun: () -> Unit = {},
    viewModel: PrivacyDataViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val gender by UserPreferencesManager.gender.collectAsStateWithLifecycle()
    val usia by UserPreferencesManager.ageRange.collectAsStateWithLifecycle()
    val umur by UserPreferencesManager.umur.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(uiState.message) {
        uiState.message?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            viewModel.messageShown()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
            IconButton(onClick = onNavigateBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Kembali")
            }
            Text("Privasi & Data", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            // R2: tetap terlihat selama akun anonim yang sudah setuju belum ditautkan.
            if (uiState.belumTerkirim) {
                com.islami.Aha.ui.home.components.TautkanAkunBanner(onTautkan = onTautkanAkun)
            }
            Kelompok("Penelitian") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = uiState.bolehIkut || uiState.ikutPenelitian) { viewModel.setIkutPenelitian(!uiState.ikutPenelitian) }
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Ikut penelitian", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            when {
                                uiState.ikutPenelitian && uiState.belumTerkirim ->
                                    "Catatan tersimpan di HP dan baru dikirim setelah akun ditautkan."
                                uiState.ikutPenelitian -> "Catatan ibadahmu dikirim untuk penelitian skripsi."
                                !uiState.bolehIkut -> "Penelitian hanya untuk usia 18 tahun ke atas. Aplikasi tetap bisa dipakai penuh."
                                else -> "Catatan tetap tersimpan di HP dan tidak dikirim untuk penelitian."
                            },
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = uiState.ikutPenelitian,
                        onCheckedChange = { viewModel.setIkutPenelitian(it) },
                        enabled = uiState.bolehIkut || uiState.ikutPenelitian
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !uiState.isDeleting) { viewModel.showDeleteConfirm(true) }
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Hapus data penelitianku", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Menghapus catatan yang sudah terkirim untuk penelitian. Akun dan catatan ibadahmu tetap ada.",
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (uiState.isDeleting) CircularProgressIndicator(modifier = Modifier.padding(start = 8.dp))
                    else Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
                }
            }
            Kelompok("Profil") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Profil ibadah", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        val jk = when (gender) {
                            GenderProfile.MALE -> "Laki-laki"
                            GenderProfile.FEMALE -> "Perempuan"
                            GenderProfile.UNSPECIFIED -> "Belum diatur"
                        }
                        // Paket 3: umur angka; pengguna lama yang belum mengisinya masih menampilkan rentang.
                        val labelUmur = umur?.let { "$it tahun" } ?: usia?.label
                        Text(listOfNotNull(jk, labelUmur).joinToString(" · "), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (gender != GenderProfile.UNSPECIFIED) {
                        Icon(Icons.Rounded.Lock, contentDescription = "Terkunci", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (uiState.ikutPenelitian) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !uiState.memperbaruiDomisili) { viewModel.ketukDomisili() }
                            .padding(horizontal = 18.dp, vertical = 14.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("Domisili (kab/kota)", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            val d = uiState.domisili
                            Text(
                                when {
                                    d == null -> if (uiState.izinLokasi) "Belum terbaca. Ketuk untuk membaca dari lokasi HP." else "Belum diisi. Ketuk untuk memilih."
                                    d.sumber == com.islami.Aha.data.research.ResearchSchema.Profil.SUMBER_GPS ->
                                        "${d.label} · dari lokasi HP, diperbarui otomatis tiap minggu"
                                    d.sumber == com.islami.Aha.data.research.ResearchSchema.Profil.SUMBER_JARINGAN ->
                                        "${d.label} · dari jaringan HP; kab/kota belum diisi. Ketuk untuk memilih."
                                    else -> "${d.label} · dipilih manual"
                                },
                                fontSize = 13.sp, lineHeight = 19.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (uiState.memperbaruiDomisili) CircularProgressIndicator(modifier = Modifier.padding(start = 8.dp))
                        else Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
                    }
                }
            }
            Kelompok("Lainnya") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            context.startActivity(
                                Intent(context, LegalDocumentActivity::class.java)
                                    .putExtra(LegalDocumentActivity.EXTRA_DOCUMENT_TYPE, LegalDocumentActivity.DOC_PRIVACY)
                            )
                        }
                        .padding(horizontal = 18.dp, vertical = 16.dp)
                ) {
                    Text("Kebijakan privasi", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                if (uiState.isAnonim) {
                    // Tanpa akun (anonim): mundur penuh dari sini, plus ID untuk permintaan lewat web.
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !uiState.isMenghapusAkun) { viewModel.showHapusAkunConfirm(true) }
                            .padding(horizontal = 18.dp, vertical = 14.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("Hapus semua data dan akun", fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.error)
                            Text(
                                "Menghapus semua catatan, profil, pengingat, dan akun tanpa-login di HP ini, di server maupun di HP. Tidak bisa dibatalkan.",
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (uiState.isMenghapusAkun) CircularProgressIndicator(modifier = Modifier.padding(start = 8.dp))
                        else Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
                    }
                    uiState.idPengguna?.let { id ->
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                                    cm?.setPrimaryClip(android.content.ClipData.newPlainText("ID pengguna Islamic Tracker", id))
                                    Toast.makeText(context, "ID pengguna disalin", Toast.LENGTH_SHORT).show()
                                }
                                .padding(horizontal = 18.dp, vertical = 14.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text("ID pengguna", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                Text(id, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("Ketuk untuk menyalin. Dipakai bila meminta penghapusan lewat web.",
                                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                } else {
                    Text(
                        "Untuk menghapus akun beserta seluruh datanya, buka Pengaturan › Akun & Keamanan › Hapus akun permanen.",
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)
                    )
                }
            }
        }
    }

    // Sinyal sekali pakai dari ketukan "Domisili" tanpa izin lokasi: pemilihnya layar sendiri.
    LaunchedEffect(uiState.pilihDomisiliDibuka) {
        if (uiState.pilihDomisiliDibuka) {
            viewModel.tutupPilihDomisili()
            onPilihDomisili()
        }
    }

    if (uiState.showHapusAkunConfirm) {
        AlertDialog(
            onDismissRequest = { viewModel.showHapusAkunConfirm(false) },
            title = { Text("Hapus semua data dan akun?") },
            text = {
                Text(
                    "Semua catatan ibadah, profil, habit, pengingat, dan data penelitianmu akan dihapus dari server dan dari HP ini, " +
                        "beserta akun tanpa-login-mu. Kamu juga berhenti ikut penelitian. Tindakan ini tidak bisa dibatalkan."
                )
            },
            confirmButton = {
                TextButton(onClick = viewModel::hapusSemuaDataDanAkun) {
                    Text("Hapus semua", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { viewModel.showHapusAkunConfirm(false) }) { Text("Batal") } }
        )
    }

    if (uiState.showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { viewModel.showDeleteConfirm(false) },
            title = { Text("Hapus data penelitian?") },
            text = {
                Text(
                    if (uiState.isLoggedIn) "Semua catatanmu yang sudah dikirim untuk penelitian akan dihapus dari server, dan kamu berhenti ikut penelitian. Catatan ibadah di HP tetap ada."
                    else "Kamu sedang dalam mode tamu, jadi belum ada data yang dikirim. Kamu akan berhenti ikut penelitian."
                )
            },
            confirmButton = { TextButton(onClick = viewModel::deleteResearchData) { Text("Hapus") } },
            dismissButton = { TextButton(onClick = { viewModel.showDeleteConfirm(false) }) { Text("Batal") } }
        )
    }
}

@Composable
private fun Kelompok(judul: String, isi: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            judul.uppercase(),
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(20.dp))
        ) { isi() }
    }
}
