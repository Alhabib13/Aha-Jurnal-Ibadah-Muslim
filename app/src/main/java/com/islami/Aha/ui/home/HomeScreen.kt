package com.islami.Aha.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.gestures.animateScrollBy
import com.islami.Aha.ui.components.sasaranTur
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.islami.Aha.data.model.Habit
import com.islami.Aha.R
import com.islami.Aha.domain.model.SunnahHabit
import com.islami.Aha.ui.addhabit.SunnahCategoryType
import com.islami.Aha.ui.components.AhaLoadingOverlay
import com.islami.Aha.ui.components.AhaToastTone
import com.islami.Aha.ui.components.AhaToastHost
import com.islami.Aha.ui.theme.*
import com.islami.Aha.util.LocationHelper
import com.islami.Aha.util.rememberLocationPermissionState
import com.islami.Aha.util.rememberNotificationPermissionState
import com.islami.Aha.ui.home.components.*

internal const val CATEGORY_SHOLAT = "Sholat"
internal const val CATEGORY_PUASA = "Puasa"
internal const val CATEGORY_DZIKIR = "Dzikir"
internal const val CATEGORY_TILAWAH = "Tilawah"
internal const val CATEGORY_SHOLAT_TARAWIH = "Sholat Tarawih"
internal const val CATEGORY_PUASA_WAJIB = "Puasa Wajib"
internal const val CATEGORY_PREFIX_PUASA = "Puasa"


@Composable
fun HomeScreen(
    viewModel: HomeViewModel = hiltViewModel(),
    transientSnackbarMessage: String? = null,
    onTransientSnackbarShown: () -> Unit = {},
    onNavigateToAddHabit: () -> Unit,
    onNavigateToAddDzikir: () -> Unit = onNavigateToAddHabit,
    onNavigateToSettings: () -> Unit,
    /** Paket 3: "Tautkan akun" (login/daftar menautkan akun anonim, UID tetap). */
    onNavigateToLogin: () -> Unit = {},
    /** Alur "Ikut penelitian" dan "Lengkapi profil": layar sendiri (lihat Navigation). */
    onIkutPenelitian: () -> Unit = {},
    onLengkapiProfil: () -> Unit = {},
    /** P2.1: "Pilih kota untuk jadwal sholat" (layar sendiri). */
    onPilihKotaJadwal: () -> Unit = {},
    /** 1.3.2: "Catat kemarin" membuka Catat susulan di Statistik untuk tanggal itu. */
    onCatatSusulan: (String) -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var toastMessage by remember { mutableStateOf<String?>(null) }
    var showLocationPermissionBanner by rememberSaveable { mutableStateOf(false) }
    var showLocationPermissionDialog by rememberSaveable { mutableStateOf(false) }
    var showLocationServiceDialog by rememberSaveable { mutableStateOf(false) }
    var hasPromptedLocationPermission by rememberSaveable { mutableStateOf(false) }
    // 1.3.0: dialog "Aktifkan Layanan Lokasi" muncul sendiri paling banyak sekali per JEDA_DIALOG_LOKASI_HARI
    // (dulu setiap Beranda dibuka, dan muncul lagi setelah pop-up Google ditolak). Ketuk chip lokasi
    // tetap membukanya kapan saja.
    var hasPromptedLocationService by rememberSaveable {
        mutableStateOf(dialogLokasiBaruDitanya(context))
    }
    var hasAutoRequestedLocationPermission by rememberSaveable { mutableStateOf(false) }
    // 1.3.2: tawaran pasang widget di banner izin notifikasi (diperbarui saat Beranda kembali tampil).
    var widgetBisaDitawarkan by remember { mutableStateOf(PengingatCatat.widgetBisaDitawarkan(context)) }

    var backPressedTime by remember { mutableLongStateOf(0L) }
    androidx.activity.compose.BackHandler {
        val currentTime = System.currentTimeMillis()
        if (currentTime - backPressedTime < 2000) {
            (context as? android.app.Activity)?.finish()
        } else {
            backPressedTime = currentTime
            android.widget.Toast.makeText(context, context.getString(R.string.double_tap_exit), android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    val locationSettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) {
        showLocationServiceDialog = false
        hasPromptedLocationService = true
        tandaiDialogLokasiDitanya(context)
        // Ditolak: tetap pakai lokasi terakhir / kota pilihan.
        viewModel.refreshLocation(force = true)
    }

    val locationPermission = rememberLocationPermissionState(
        onPermissionResult = { granted ->
            if (!granted) {
                showLocationPermissionDialog = true
                hasPromptedLocationPermission = true
                return@rememberLocationPermissionState
            }
            if (LocationHelper.isLocationEnabled(context)) {
                showLocationPermissionDialog = false
                showLocationServiceDialog = false
                viewModel.refreshLocation()
            } else {
                showLocationServiceDialog = !hasPromptedLocationService
                viewModel.refreshLocation()
            }
        }
    )

    fun syncLocationRequirementUi() {
        val hasPermission = locationPermission.isGranted
        val locationEnabled = hasPermission && LocationHelper.isLocationEnabled(context)
        showLocationPermissionBanner = !hasPermission
        
        // Auto-show GPS warning if permission is granted but GPS is off
        showLocationServiceDialog = hasPermission && !locationEnabled && !hasPromptedLocationService
        
        if (hasPermission) {
            viewModel.refreshLocation()
        }
    }

    LaunchedEffect(locationPermission.isGranted) {
        syncLocationRequirementUi()
    }

    LaunchedEffect(transientSnackbarMessage) {
        val message = transientSnackbarMessage ?: return@LaunchedEffect
        toastMessage = message
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage ?: return@LaunchedEffect
        toastMessage = message
    }

    val toastTone = if (
        (toastMessage == transientSnackbarMessage && !transientSnackbarMessage.isNullOrBlank()) ||
        toastMessage == stringResource(R.string.sambutan_catatan_pertama)
    ) {
        AhaToastTone.SUCCESS
    } else {
        AhaToastTone.AUTO
    }

    DisposableEffect(lifecycleOwner, locationPermission.isGranted) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                syncLocationRequirementUi()
                viewModel.hitungPengingatCatat()
                widgetBisaDitawarkan = PengingatCatat.widgetBisaDitawarkan(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationPermission = rememberNotificationPermissionState()

    Box(modifier = Modifier.fillMaxSize()) {
        HomeScreenContent(
            uiState = uiState,
            locationPermissionGranted = locationPermission.isGranted,
            showLocationPermissionBanner = showLocationPermissionBanner && !locationPermission.isGranted,
            notificationPermissionGranted = notificationPermission.isGranted,
            onRequestLocationPermission = {
                showLocationPermissionDialog = true
                hasPromptedLocationPermission = true
            },
            onRequestNotificationPermission = notificationPermission.requestPermission,
            onRefresh = { viewModel.refreshData() },
            onRefreshLocation = {
                if (!locationPermission.isGranted) {
                    showLocationPermissionBanner = true
                    showLocationPermissionDialog = true
                    hasPromptedLocationPermission = true
                } else if (!LocationHelper.isLocationEnabled(context)) {
                    showLocationServiceDialog = true
                    hasPromptedLocationService = true
                    viewModel.refreshLocation(force = true)
                } else {
                    viewModel.refreshLocation(force = true)
                }
            },
            onToggleHabitCompletion = viewModel::toggleHabitCompletion,
            onTandaiTertinggal = viewModel::tandaiTertinggal,
            onBatalkanTertinggal = viewModel::batalkanTertinggal,
            onTandaiTertinggalSunnah = viewModel::tandaiTertinggalSunnah,
            onBatalkanTertinggalSunnah = viewModel::batalkanTertinggalSunnah,
            onGantiTengahHari = viewModel::gantiTengahHari,
            onGantiCaraSholat = viewModel::gantiCaraSholat,
            onDzikirSetelahSholat = viewModel::dzikirSetelahSholat,
            onToggleHabitReminder = viewModel::toggleReminderEnabled,
            onNavigateToAddHabit = onNavigateToAddHabit,
            onNavigateToAddDzikir = onNavigateToAddDzikir,
            onNavigateToSettings = onNavigateToSettings,
            onToggleHaidhMode = viewModel::toggleHaidhMode,
            onSelectMainCategory = viewModel::selectMainCategory,
            onSelectSubTab = viewModel::selectSubTab,
            onToggleSunnahCompletion = viewModel::toggleSunnahHabitCompletion,
            onToggleSunnahReminder = viewModel::toggleSunnahReminder,
            onDeleteSunnah = viewModel::removeSunnahHabit,
            onRecordDzikir = viewModel::recordDzikir,
            onUndoDzikir = viewModel::undoLastDzikir,
            onDeleteDzikirHabit = viewModel::removeDzikirHabit,
            onDeleteTilawahSession = viewModel::removeTilawahSession,
            onSaveIqro = viewModel::saveIqro,
            onSelectTilawahJenis = viewModel::selectTilawahJenis,
            onSaveTilawahSession = viewModel::saveTilawahSession,
            onSetTilawahPenanda = viewModel::setTilawahPenanda,
            onSetTilawahTarget = viewModel::setTilawahTarget,
            onLengkapiProfil = onLengkapiProfil,
            onTundaLengkapiProfil = viewModel::tundaLengkapiProfil,
            onTautkanAkun = onNavigateToLogin,
            onIkutPenelitian = onIkutPenelitian,
            onTundaIkutPenelitian = viewModel::tundaKartuAjakan,
            onJadikanHabitPuasa = viewModel::jadikanHabitPuasa,
            onPilihKotaJadwal = onPilihKotaJadwal,
            onLewatiPilihKota = viewModel::tutupTawaranPilihKota,
            onCatatSusulan = onCatatSusulan,
            onTutupKemarin = viewModel::tutupKemarinBelumTercatat,
            onPasangWidget = if (widgetBisaDitawarkan) ({ PengingatCatat.mintaPasangWidget(context) }) else null
        )

        if (uiState.popUpDataPenelitian) {
            androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.popUpDataDitampilkan() }
            com.islami.Aha.ui.home.components.PopUpDataPenelitian(
                anonim = uiState.popUpAnonim,
                kosong = uiState.popUpKosong.ifEmpty { listOf("umur", "kesibukan", "kab/kota") },
                onLengkapi = { viewModel.tutupPopUpData(); onLengkapiProfil() },
                onNanti = viewModel::tutupPopUpData,
                onTautkan = { viewModel.tutupPopUpData(); onNavigateToLogin() }
            )
        }

        if (uiState.showKhatamDialog) {
            KhatamDialog(onDismiss = viewModel::dismissKhatamDialog)
        }

        // Paket 2: Mode Cuti per jam.
        when (val d = uiState.dialogModeCuti) {
            is DialogModeCuti.Mulai -> com.islami.Aha.ui.home.components.DialogJamModeCuti(
                mulai = true, palingAwalMs = d.palingAwalMs,
                onSimpan = viewModel::mulaiModeCuti, onBatal = viewModel::tutupDialogModeCuti
            )
            is DialogModeCuti.Selesai -> com.islami.Aha.ui.home.components.DialogJamModeCuti(
                mulai = false, palingAwalMs = d.mulaiMs + 60_000L,
                onSimpan = viewModel::selesaiModeCuti, onBatal = viewModel::tutupDialogModeCuti,
                onSalahTekan = if (d.bisaDibatalkan) viewModel::batalkanModeCuti else null
            )
            null -> Unit
        }
        when (val q = uiState.pertanyaanCuti) {
            is PertanyaanCuti.SudahSempat -> com.islami.Aha.ui.home.components.DialogSudahSempat(
                slot = q.slot, mulaiHaidMs = q.mulaiHaidMs,
                onSudah = { viewModel.jawabSudahSempat(q, true) },
                onBelum = { viewModel.jawabSudahSempat(q, false) }
            )
            is PertanyaanCuti.JamSholat -> com.islami.Aha.ui.home.components.DialogJamSholat(
                slot = q.slot, palingAkhirMs = q.palingAkhirMs,
                onSimpan = { viewModel.simpanJamSholatCuti(q, it) },
                onBatal = { viewModel.batalJamSholatCuti(q) }
            )
            is PertanyaanCuti.SejakSuci -> com.islami.Aha.ui.home.components.DialogSejakSuci(
                suciMs = q.suciMs, slots = q.slots, onSimpan = viewModel::simpanSejakSuci
            )
            null -> Unit
        }

        // Paket 1: pertanyaan kartu sholat wajib (satu ketukan per jawaban).
        when (val p = uiState.pertanyaanSholat) {
            is PertanyaanSholat.Terlambat -> com.islami.Aha.ui.home.components.DialogKapanSholat(
                namaSholat = p.habit.name.removePrefix("Sholat "),
                onJawab = { viewModel.jawabSholatTerlambat(p.habit, it) },
                onBatal = viewModel::tutupPertanyaanSholat
            )
            is PertanyaanSholat.Alasan -> com.islami.Aha.ui.home.components.DialogAlasanTertinggal(
                namaSholat = p.habit.name.removePrefix("Sholat "),
                onJawab = { viewModel.jawabAlasanTertinggal(p.habit, it) }
            )
            null -> Unit
        }

        // Ajakan setelah mencentang satu ibadah, tidak bertabrakan dengan pertanyaan sholat / Mode Cuti.
        val ajakan = uiState.ajakanSheet
        if (ajakan != null && uiState.pertanyaanSholat == null && uiState.dialogModeCuti == null &&
            uiState.pertanyaanCuti == null && !uiState.showKhatamDialog
        ) {
            com.islami.Aha.ui.home.components.AjakanPenelitianSheet(
                jenis = ajakan,
                perluAkun = uiState.ajakanPerluAkun,
                onAksi = {
                    viewModel.tutupAjakanSheet()
                    if (ajakan == AjakanPenelitian.IKUT) onIkutPenelitian() else onLengkapiProfil()
                },
                onNanti = viewModel::tutupAjakanSheet
            )
        }

        // 1.3.1: sambutan catatan pertama, setelah pertanyaan sholat / dialog lain selesai.
        val sambutanSiap = uiState.sambutanPertama && uiState.pertanyaanSholat == null && uiState.ajakanSheet == null &&
            uiState.dialogModeCuti == null && uiState.pertanyaanCuti == null && !uiState.showKhatamDialog &&
            !com.islami.Aha.ui.components.TurAha.aktif &&
            // Menunggu toast "ditandai selesai" hilang dulu, supaya tidak saling menimpa.
            toastMessage == null && uiState.snackbarMessage == null
        val teksSambutan = stringResource(R.string.sambutan_catatan_pertama)
        LaunchedEffect(sambutanSiap) {
            if (sambutanSiap) {
                // Toast "ditandai selesai" datang sesaat setelah catatan tersimpan; beri jeda supaya
                // sambutan tampil SESUDAH-nya, tidak tertimpa. Bila toast lain muncul, efek ini diulang.
                kotlinx.coroutines.delay(900)
                if (toastMessage != null || uiState.snackbarMessage != null) return@LaunchedEffect
                toastMessage = teksSambutan
                viewModel.sambutanPertamaTampil()
            }
        }

        // 1.3.1: jendela ulasan resmi Google Play, sekali saja, saat tidak ada dialog lain.
        val aktivitas = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
        val ulasanSiap = uiState.mintaUlasan && uiState.ajakanSheet == null && uiState.pertanyaanSholat == null &&
            uiState.dialogModeCuti == null && uiState.pertanyaanCuti == null && !uiState.showKhatamDialog &&
            !uiState.tampilTautkanAkun && !com.islami.Aha.ui.components.TurAha.aktif
        LaunchedEffect(ulasanSiap) {
            if (ulasanSiap && aktivitas != null) {
                kotlinx.coroutines.delay(800)
                com.islami.Aha.util.UlasanAha.luncurkan(aktivitas)
                viewModel.ulasanDiminta()
            }
        }

        if (uiState.tampilTautkanAkun) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = viewModel::tutupTautkanAkun,
                title = { Text("Catatanmu belum terkirim") },
                text = {
                    Text(
                        "Sejak versi 1.3.0, catatan penelitian hanya dikirim dari akun Google atau email. " +
                            "Catatanmu aman di HP dan langsung terkirim setelah akun ditautkan. " +
                            "Riwayatmu tidak hilang."
                    )
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = {
                        viewModel.tutupTautkanAkun()
                        onNavigateToLogin()
                    }) { Text("Tautkan sekarang") }
                },
                dismissButton = {
                    androidx.compose.material3.TextButton(onClick = viewModel::tutupTautkanAkun) { Text("Nanti") }
                }
            )
        }

        AhaToastHost(
            message = toastMessage,
            tone = toastTone,
            onDismissed = {
                if (toastMessage == transientSnackbarMessage) {
                    onTransientSnackbarShown()
                }
                if (toastMessage == uiState.snackbarMessage) {
                    viewModel.clearSnackbar()
                }
                toastMessage = null
            },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(horizontal = 16.dp, vertical = 20.dp)
        )

        AhaLoadingOverlay(
            visible = uiState.isLoading,
            message = stringResource(R.string.home_loading_message)
        )
    }

    // Gender prompt popup ("Atur Layar Ibadahmu Yuk!") has been permanently removed

    if (showLocationPermissionDialog && !locationPermission.isGranted) {
        AlertDialog(
            onDismissRequest = {
                showLocationPermissionDialog = false
                hasPromptedLocationPermission = true
            },
            title = {
                Text(
                    text = stringResource(R.string.home_location_permission_button),
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.home_location_permission_banner_text),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    hasPromptedLocationPermission = true
                    locationPermission.requestPermission()
                }) {
                    Text(stringResource(R.string.home_location_permission_button))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    hasPromptedLocationPermission = true
                    openAppPermissionSettings(context)
                }) {
                    Text(stringResource(R.string.home_location_service_button))
                }
            }
        )
    }

    if (
        showLocationServiceDialog &&
        locationPermission.isGranted &&
        !LocationHelper.isLocationEnabled(context)
    ) {
        AlertDialog(
            onDismissRequest = {
                showLocationServiceDialog = false
                hasPromptedLocationService = true
                tandaiDialogLokasiDitanya(context)
                viewModel.refreshLocation()
            },
            title = {
                Text(
                    text = stringResource(R.string.home_location_service_dialog_title),
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.home_location_service_dialog_text),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        hasPromptedLocationService = true
                        tandaiDialogLokasiDitanya(context)
                        LocationHelper.requestEnableLocationFromApp(
                            context = context,
                            onResolvable = { intentSender ->
                                locationSettingsLauncher.launch(
                                    IntentSenderRequest.Builder(intentSender).build()
                                )
                            },
                            onAlreadyEnabled = {
                                showLocationServiceDialog = false
                                viewModel.refreshLocation()
                            },
                            onFailure = {
                                openLocationSettings(context)
                            }
                        )
                    }
                ) {
                    Text(stringResource(R.string.home_location_service_enable_now))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showLocationServiceDialog = false
                        hasPromptedLocationService = true
                        tandaiDialogLokasiDitanya(context)
                        viewModel.refreshLocation()
                    }
                ) {
                    Text("Nanti")
                }
            }
        )
    }
}

private const val PREFS_DIALOG_LOKASI = "aha_dialog_lokasi"
private const val KEY_DIALOG_LOKASI_MS = "ditanya_ms"
private const val JEDA_DIALOG_LOKASI_HARI = 3L

/** Dialog layanan lokasi sudah ditanyakan dalam [JEDA_DIALOG_LOKASI_HARI] hari terakhir. */
private fun dialogLokasiBaruDitanya(context: Context, nowMs: Long = System.currentTimeMillis()): Boolean {
    val terakhir = context.getSharedPreferences(PREFS_DIALOG_LOKASI, Context.MODE_PRIVATE).getLong(KEY_DIALOG_LOKASI_MS, 0L)
    return nowMs - terakhir < JEDA_DIALOG_LOKASI_HARI * 24 * 60 * 60_000L
}

private fun tandaiDialogLokasiDitanya(context: Context) {
    context.getSharedPreferences(PREFS_DIALOG_LOKASI, Context.MODE_PRIVATE).edit()
        .putLong(KEY_DIALOG_LOKASI_MS, System.currentTimeMillis()).apply()
}

private fun openLocationSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }
}

private fun openAppPermissionSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreenContent(
    uiState: HomeUiState,
    locationPermissionGranted: Boolean = true,
    showLocationPermissionBanner: Boolean = false,
    notificationPermissionGranted: Boolean = true,
    onRequestLocationPermission: () -> Unit = {},
    onRequestNotificationPermission: () -> Unit = {},
    onRefresh: () -> Unit = {},
    onRefreshLocation: () -> Unit = {},
    onToggleHabitCompletion: (Habit) -> Unit,
    onTandaiTertinggal: (Habit) -> Unit = {},
    onBatalkanTertinggal: (Habit) -> Unit = {},
    onTandaiTertinggalSunnah: (com.islami.Aha.domain.model.SunnahHabit) -> Unit = {},
    onBatalkanTertinggalSunnah: (com.islami.Aha.domain.model.SunnahHabit) -> Unit = {},
    onGantiTengahHari: (Habit, Boolean) -> Unit = { _, _ -> },
    onGantiCaraSholat: (Habit, String) -> Unit = { _, _ -> },
    onDzikirSetelahSholat: (Habit, Boolean) -> Unit = { _, _ -> },
    onToggleHabitReminder: (Habit) -> Unit,
    onNavigateToAddHabit: () -> Unit,
    onNavigateToAddDzikir: () -> Unit = onNavigateToAddHabit,
    onNavigateToSettings: () -> Unit,
    onToggleHaidhMode: (Boolean) -> Unit,
    onSelectMainCategory: (String) -> Unit,
    onSelectSubTab: (Int) -> Unit,
    onToggleSunnahCompletion: (String) -> Unit = {},
    onToggleSunnahReminder: (String) -> Unit = {},
    onDeleteSunnah: (String) -> Unit = {},
    onRecordDzikir: (String) -> Unit = {},
    onUndoDzikir: (String) -> Unit = {},
    onDeleteDzikirHabit: (String) -> Unit = {},
    onDeleteTilawahSession: (String) -> Unit = {},
    onSaveIqro: (Int, Int) -> Unit = { _, _ -> },
    onSelectTilawahJenis: (String) -> Unit = {},
    onSaveTilawahSession: (String, com.islami.Aha.data.quran.AyatPosition, com.islami.Aha.data.quran.AyatPosition) -> Unit = { _, _, _ -> },
    onSetTilawahPenanda: (String, com.islami.Aha.data.quran.AyatPosition) -> Unit = { _, _ -> },
    onSetTilawahTarget: (Int?) -> Unit = {},
    onLengkapiProfil: () -> Unit = {},
    onTundaLengkapiProfil: () -> Unit = {},
    onTautkanAkun: () -> Unit = {},
    onIkutPenelitian: () -> Unit = {},
    onTundaIkutPenelitian: () -> Unit = {},
    onJadikanHabitPuasa: (com.islami.Aha.util.PuasaMendatang.Entri) -> Unit = {},
    onPilihKotaJadwal: () -> Unit = {},
    onLewatiPilihKota: () -> Unit = {},
    onCatatSusulan: (String) -> Unit = {},
    onTutupKemarin: () -> Unit = {},
    onPasangWidget: (() -> Unit)? = null
) {
    if (uiState.isLoading) {
        return
    }

    PullToRefreshBox(
        isRefreshing = uiState.isRefreshing,
        onRefresh = onRefresh,
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val daftarState = androidx.compose.foundation.lazy.rememberLazyListState()
        // 1.3.1: tur Beranda menggulir daftar agar bagian yang dijelaskan terlihat.
        DisposableEffect(daftarState) {
            com.islami.Aha.ui.components.TurAha.gulir = { geser ->
                if (geser < -50_000f) daftarState.scrollToItem(0)
                else daftarState.animateScrollBy(geser)
            }
            onDispose { com.islami.Aha.ui.components.TurAha.gulir = null }
        }
        // Kepala hijau di bawah status bar: ikon putih selama kepala masih terlihat.
        com.islami.Aha.ui.theme.IkonStatusBarTerang(aktif = daftarState.firstVisibleItemIndex == 0)
        LazyColumn(
            state = daftarState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            // Header with prayer info
            item {
                HomeHeader(
                    isLoggedIn = uiState.isLoggedIn,
                    userName = uiState.userName,
                    gregorianDate = uiState.gregorianDate,
                    hijriDate = uiState.hijriDate,
                    location = uiState.location,
                    nextPrayerName = uiState.nextPrayerName,
                    nextPrayerJam = uiState.nextPrayerJam,
                    hitungMundur = uiState.hitungMundur,
                    nextPrayerProgress = uiState.nextPrayerProgress,
                    jadwal = uiState.jadwalHarian,
                    prayerTimeStatusText = uiState.prayerTimeStatusText,
                    showRamadanSchedule = uiState.showRamadanScheduleCard,
                    ramadanImsakTime = uiState.ramadanImsakTime,
                    ramadanIftarTime = uiState.ramadanIftarTime,
                    ramadanStatusText = uiState.ramadanStatusText,
                    isLocationLoading = uiState.isLocationLoading,
                    onRefreshLocation = onRefreshLocation,
                    isHaidhMode = uiState.isHaidhMode,
                    genderProfile = uiState.genderProfile,
                    onToggleHaidhMode = onToggleHaidhMode
                )
            }

            // 1.3.0: izin lokasi belum ada DAN jadwal masih perkiraan -> satu kartu dengan dua pilihan,
            // bukan dua banner bertumpuk yang mendorong kartu ibadah ke bawah.
            // 1.3.1: paling banyak satu banner di atas kartu; sisanya mengantre (lihat BannerBeranda).
            val banner = pilihBannerBeranda(
                tautkanAkun = uiState.perluTautkanAkun || uiState.anonimBelumTerkirim,
                izinNotifikasiKurang = !notificationPermissionGranted,
                ajakanIkut = uiState.tampilKartuIkut,
                lengkapiProfil = uiState.tampilLengkapiProfil,
                tampilBannerLokasi = showLocationPermissionBanner,
                izinLokasiAda = locationPermissionGranted,
                tawarkanPilihKota = uiState.tawarkanPilihKota,
                jadwalPerkiraan = uiState.jadwalPerkiraan,
                kemarinBelumTercatat = uiState.kemarinBelumTercatat != null
            )
            if (banner != null) item(key = "banner_${banner.name}") {
                when (banner) {
                    BannerBeranda.TAUTKAN_AKUN ->
                        com.islami.Aha.ui.home.components.TautkanAkunBanner(onTautkan = onTautkanAkun)
                    BannerBeranda.KEMARIN_BELUM_TERCATAT -> KemarinBelumTercatatBanner(
                        onCatat = { uiState.kemarinBelumTercatat?.let(onCatatSusulan) },
                        onTutup = onTutupKemarin
                    )
                    // 1.3.2: notifikasi mati -> tawarkan juga widget (tetap tampil tanpa izin notifikasi).
                    BannerBeranda.IZIN_NOTIFIKASI -> IzinNotifikasiBanner(
                        teks = stringResource(R.string.notification_permission_banner_text),
                        tombolIzin = stringResource(R.string.notification_permission_action),
                        onIzinkan = onRequestNotificationPermission,
                        onPasangWidget = onPasangWidget
                    )
                    BannerBeranda.IKUT_PENELITIAN -> com.islami.Aha.ui.home.components.AjakanPenelitianBanner(
                        jenis = AjakanPenelitian.IKUT, onAksi = onIkutPenelitian, onNanti = onTundaIkutPenelitian,
                        perluAkun = uiState.ajakanPerluAkun
                    )
                    BannerBeranda.LENGKAPI_PROFIL -> com.islami.Aha.ui.home.components.LengkapiProfilBanner(
                        onLengkapi = onLengkapiProfil,
                        konfirmasiGender = uiState.konfirmasiGender != null,
                        onNanti = onTundaLengkapiProfil
                    )
                    BannerBeranda.LOKASI_ATAU_KOTA -> com.islami.Aha.ui.home.components.BannerLokasiAtauKota(
                        onIzinkanLokasi = onRequestLocationPermission,
                        onPilihKota = onPilihKotaJadwal,
                        onLewati = if (uiState.tawarkanPilihKota) onLewatiPilihKota else null
                    )
                    // P2.1: tanpa lokasi & kota: tawarkan pilih kota sekali; selama jadwal perkiraan, banner kecil.
                    BannerBeranda.PILIH_KOTA -> com.islami.Aha.ui.home.components.TawaranPilihKota(
                        onPilih = onPilihKotaJadwal, onLewati = onLewatiPilihKota
                    )
                    BannerBeranda.JADWAL_PERKIRAAN ->
                        com.islami.Aha.ui.home.components.BannerJadwalPerkiraan(onPilihKota = onPilihKotaJadwal)
                    BannerBeranda.IZIN_LOKASI -> PermissionBanner(
                        icon = Icons.Filled.LocationOn,
                        text = stringResource(R.string.home_location_permission_banner_text),
                        buttonText = stringResource(R.string.home_location_permission_button),
                        onClick = onRequestLocationPermission
                    )
                }
            }
            // Status sinkron bukan ajakan: tetap tampil bila ada.
            if (uiState.showSyncNotice) {
                item {
                    SyncStatusBanner(
                        message = uiState.syncNoticeMessage.ifBlank {
                            stringResource(R.string.offline_sync_notice_default)
                        }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }

            // Category Cards
            item {
                Box(Modifier.sasaranTur(com.islami.Aha.ui.components.TurAha.KATEGORI)) {
                CategoryCardsRow(
                    selectedCategory = uiState.selectedMainCategory,
                    comingSoonCategories = uiState.comingSoonCategories,
                    onSelectCategory = onSelectMainCategory,
                    getBadge = { uiState.getCategoryBadge(it) },
                    tampil = uiState::kategoriTampil
                )
                }
            }

            item { Spacer(modifier = Modifier.height(20.dp)) }

            // Habit Section Header
            item {
                HabitSectionHeader(
                    completedCount = uiState.completedHabitsCount,
                    totalCount = uiState.totalHabitsCount,
                    progressTextOverride = uiState.habitHeaderLabel,
                    judul = uiState.judulBagian,
                    keterangan = uiState.keteranganBagian
                )
            }

            // Sub-tabs (moved below "Habit Hari Ini")
            if (!uiState.isComingSoon && uiState.subTabDisplayNames.isNotEmpty()) {
                item {
                    SubTabRow(
                        tabs = uiState.subTabDisplayNames,
                        selectedIndex = uiState.selectedSubTabIndex,
                        onSelectTab = onSelectSubTab,
                        accent = androidx.compose.ui.graphics.Color(uiState.warnaSegmen.first),
                        onAccent = androidx.compose.ui.graphics.Color(uiState.warnaSegmen.second)
                    )
                }
                item { Spacer(modifier = Modifier.height(8.dp)) }
            }

            // Content based on category
            val selectedSubCategory = uiState.subTabCategories.getOrNull(uiState.selectedSubTabIndex)
            if (uiState.isDzikirCategory) {
                item {
                    if (uiState.dzikirHabits.isNotEmpty()) {
                        DzikirCard(
                            habits = uiState.dzikirHabits.map { it.copy(terbukaPukul = uiState.terbukaPukul("dzikir_${it.id}")) },
                            onRecord = onRecordDzikir,
                            onUndo = onUndoDzikir,
                            onDelete = onDeleteDzikirHabit,
                            onAdd = onNavigateToAddDzikir
                        )
                    } else {
                        // Pintu masuk netral, bukan kartu progres 0/0.
                        DzikirEntryCard(onAdd = onNavigateToAddDzikir)
                    }
                }
            } else if (uiState.isTilawahCategory) {
                if (uiState.isTilawahIqroTab) {
                    // Iqro satu kelompok tampilan dengan Al-Qur'an; data tetap jenis_ibadah "iqro".
                    item { IqroSection(progress = uiState.iqroProgress, onSave = onSaveIqro) }
                } else {
                    item {
                        TilawahQuranSection(
                            jenisDipilih = uiState.tilawahJenisDipilih,
                            penanda = uiState.tilawahPenanda,
                            targetHalaman = uiState.tilawahTargetHalaman,
                            bacaanHarianHariIni = uiState.bacaanHarianHalamanToday,
                            sessions = uiState.tilawahSessions,
                            onSelectJenis = onSelectTilawahJenis,
                            onSave = onSaveTilawahSession,
                            onDeleteSession = onDeleteTilawahSession,
                            onSetPenanda = onSetTilawahPenanda,
                            onSetTarget = onSetTilawahTarget
                        )
                    }
                }
            } else if (uiState.isComingSoon) {
                item {
                    ComingSoonState(categoryName = uiState.selectedMainCategory)
                }
            } else if (!uiState.isRamadanMonth && uiState.selectedMainCategory == CATEGORY_PUASA && selectedSubCategory == CATEGORY_PUASA_WAJIB) {
                item {
                    MenungguRamadan()
                }
            } else if (uiState.showRamadanUnifiedCard) {
                item {
                    RamadanUnifiedHabitCard(
                        puasaHabit = if (
                            uiState.selectedMainCategory == CATEGORY_PUASA &&
                            selectedSubCategory == CATEGORY_PUASA_WAJIB
                        ) {
                            uiState.ramadanPuasaHabit
                        } else {
                            null
                        },
                        tarawihHabit = (if (
                            uiState.selectedMainCategory == CATEGORY_SHOLAT &&
                            selectedSubCategory == CATEGORY_SHOLAT_TARAWIH
                        ) {
                            uiState.ramadanTarawihHabit
                        } else {
                            null
                        })?.let(uiState::tampilanDefault),
                        onToggleHabitCompletion = onToggleHabitCompletion,
                        terbukaPukul = { h -> uiState.terbukaPukul(h) },
                        onToggleHabitReminder = onToggleHabitReminder,
                        currentTime = uiState.currentTime,
                        puasaTertinggal = uiState.ramadanPuasaHabit?.let { uiState.tertinggal(it) } == true,
                        onTertinggal = onTandaiTertinggal,
                        onBatalTertinggal = onBatalkanTertinggal
                    )
                }
            } else if (uiState.filteredHabits.isEmpty() && uiState.filteredSunnahHabits.isEmpty()) {
                item {
                    if (uiState.isHaidhMode && (uiState.selectedMainCategory == "Sholat" || uiState.selectedMainCategory == "Puasa")) {
                        HaidhEmptyState()
                    } else if (!uiState.isHaidhMode) {
                        TabKosong(kategori = uiState.selectedMainCategory, onTambah = onNavigateToAddHabit)
                    }
                }
            } else {
                // Seed habits (from Room DB)
                val sasaranKartu = uiState.filteredHabits.firstOrNull { uiState.sholatWajib(it) }?.id
                items(uiState.filteredHabits, key = { it.id }) { asliHabit ->
                    val habit = uiState.tampilanDefault(asliHabit)
                    HomeHabitItem(
                        habit = habit,
                        onCheckedChange = { onToggleHabitCompletion(habit) },
                        onToggleReminder = { onToggleHabitReminder(habit) },
                        currentTime = uiState.currentTime,
                        jamDicatat = uiState.jamDicatat(habit),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).then(
                            if (asliHabit.id == sasaranKartu) Modifier.sasaranTur(com.islami.Aha.ui.components.TurAha.KARTU_SHOLAT)
                            else Modifier
                        ),
                        tertinggal = uiState.tertinggal(habit),
                        onTertinggal = if (uiState.sholatWajib(habit)) ({ onTandaiTertinggal(habit) }) else null,
                        onBatalTertinggal = { onBatalkanTertinggal(habit) },
                        opsiJumat = uiState.opsiJumat(habit),
                        onGantiTengahHari = { keDzuhur -> onGantiTengahHari(habit, keDzuhur) },
                        terkunci = uiState.terkunci(habit),
                        caraSholat = uiState.caraSholat(habit),
                        // Jumat selalu berjamaah di masjid: tanpa pilihan.
                        onCaraSholat = if (uiState.sholatWajib(habit) &&
                            uiState.detailSholat(habit) != com.islami.Aha.data.research.ResearchSchema.Detail.JUMAT
                        ) ({ cara -> onGantiCaraSholat(habit, cara) }) else null,
                        dzikirSetelah = uiState.dzikirSetelah(habit),
                        udzur = uiState.udzur(habit),
                        onDzikirSetelah = { catat -> onDzikirSetelahSholat(habit, catat) },
                        terbukaPukul = uiState.terbukaPukul(habit),
                        sasaranTur = asliHabit.id == sasaranKartu
                    )
                }
                // User-added sunnah habits (from AddHabitScreen)
                items(uiState.filteredSunnahHabits, key = { it.id }) { asli ->
                    val sunnahHabit = uiState.tampilanSunnah(asli)
                    SunnahHabitCard(
                        sunnahHabit = sunnahHabit,
                        terbukaPukul = if (sunnahHabit.isCompletedToday) null else uiState.terbukaPukul("sunnah_${sunnahHabit.id}"),
                        onToggleComplete = { onToggleSunnahCompletion(sunnahHabit.id) },
                        onToggleReminder = { onToggleSunnahReminder(sunnahHabit.id) },
                        onDelete = { onDeleteSunnah(sunnahHabit.id) },
                        currentTime = uiState.currentTime,
                        tertinggal = uiState.tertinggal(sunnahHabit),
                        onTertinggal = if (uiState.bisaTertinggal(sunnahHabit)) ({ onTandaiTertinggalSunnah(sunnahHabit) }) else null,
                        onBatalTertinggal = { onBatalkanTertinggalSunnah(sunnahHabit) }
                    )
                }
            }

            // 1.3.0: balasan kecil untuk catatan pengguna; disembunyikan selama Mode Cuti.
            val ringkasan = uiState.ringkasanMinggu
            if (uiState.selectedMainCategory == CATEGORY_SHOLAT && ringkasan != null && !uiState.isHaidhMode) {
                item(key = "ringkasan_minggu") {
                    com.islami.Aha.ui.home.components.KartuRingkasanMinggu(ringkasan)
                }
            }

            if (uiState.selectedMainCategory == CATEGORY_PUASA) {
                item(key = "puasa_mendatang") {
                    val daftarPuasa = androidx.compose.runtime.remember(uiState.gregorianDate) {
                        com.islami.Aha.util.PuasaMendatang.hitung()
                    }
                    PuasaMendatangCard(
                        daftar = daftarPuasa,
                        namaHabitAda = uiState.sunnahHabits.map { it.name.lowercase() }.toSet(),
                        modeCuti = uiState.isHaidhMode,
                        onJadikanHabit = onJadikanHabitPuasa
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }

            // Motivational Quote or Haidh Card
            item {
                    IslamicMotivationCard(
                        quote = uiState.motivationalQuote,
                        source = uiState.quoteSource
                    )
            }
        }
        com.islami.Aha.ui.theme.ScrimStatusBar(daftarState, warnaKepala = androidx.compose.ui.graphics.Color(0xFF0B6B52))
    }
}





@Preview(showBackground = true, showSystemUi = true)
@Composable
fun HomeScreenPreview() {
    HabitIslamiTheme {
        HomeScreen(
            transientSnackbarMessage = null,
            onTransientSnackbarShown = {},
            onNavigateToAddHabit = {},
            onNavigateToSettings = {}
        )
    }
}
