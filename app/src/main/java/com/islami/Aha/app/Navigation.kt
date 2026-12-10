package com.islami.Aha.app

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import com.islami.Aha.ui.addhabit.AddHabitScreen
import com.islami.Aha.ui.auth.LoginScreen
import com.islami.Aha.ui.auth.RegisterScreen
import com.islami.Aha.ui.components.LayarPenuh
import com.islami.Aha.ui.domisili.PilihDomisili
import com.islami.Aha.ui.home.AlurIkutPenelitian
import com.islami.Aha.ui.home.HomeScreen
import com.islami.Aha.ui.home.LengkapiProfilLayar
import com.islami.Aha.ui.notification.NotificationScreen
import com.islami.Aha.ui.onboarding.PanduanPengingatLayar
import com.islami.Aha.ui.profile.ProfileScreen
import com.islami.Aha.ui.settings.LegalDocumentActivity
import com.islami.Aha.ui.settings.SettingsScreen
import com.islami.Aha.ui.splash.SplashScreen
import com.islami.Aha.ui.statistic.StatisticScreen

private const val TRANSIENT_SNACKBAR_KEY = "transient_snackbar"

/** Kategori awal Add Habit (dipakai pintu masuk Dzikir di Beranda). */
const val ADD_HABIT_KATEGORI_KEY = "add_habit_kategori"
/** 1.3.2: tanggal Catat susulan yang dibuka dari kartu Beranda "Kemarin belum tercatat". */
const val SUSULAN_TANGGAL_KEY = "susulan_tanggal"

sealed class Screen(val route: String) {
    object Splash : Screen("splash")
    object Onboarding : Screen("onboarding")
    object Login : Screen("login")
    object Register : Screen("register")
    object Home : Screen("home")
    object Statistic : Screen("statistic")
    object AddHabit : Screen("add_habit")
    object Notification : Screen("notification")
    object Profile : Screen("profile")
    object Settings : Screen("settings")
    object PrivacyData : Screen("privacy_data")
    object AccountSecurity : Screen("account_security")

    // Layar selayar penuh (dulu dialog). Di Android 15+ jendela dialog tidak setinggi layar, sehingga
    // tombol bawahnya terpotong; sebagai layar biasa insetnya diurus LayarPenuh.
    object IkutPenelitian : Screen("ikut_penelitian")
    object LengkapiProfil : Screen("lengkapi_profil")
    object PanduanPengingat : Screen("panduan_pengingat")
    object PilihDomisili : Screen("pilih_domisili")
    /** P2.1: kota untuk jadwal sholat (tanpa lokasi); disimpan di HP saja. */
    object PilihKotaJadwal : Screen("pilih_kota_jadwal")
}

/** Layar yang mengurus sendiri inset bilah status & navigasi: Scaffold tidak boleh menambahkannya lagi. */
val ruteInsetSendiri: Set<String> = setOf(
    Screen.Onboarding.route,
    Screen.IkutPenelitian.route,
    Screen.LengkapiProfil.route,
    Screen.PanduanPengingat.route,
    Screen.PilihDomisili.route,
    Screen.PilihKotaJadwal.route
)

@Composable
fun AhaNavHost(
    navController: NavHostController,
    modifier: Modifier = Modifier,
    startDestination: String = Screen.Splash.route
) {
    NavHost(
        navController = navController,
        startDestination = startDestination,
        modifier = modifier,
        enterTransition = { fadeIn(animationSpec = tween(500)) },
        exitTransition = { fadeOut(animationSpec = tween(500)) },
        popEnterTransition = { fadeIn(animationSpec = tween(500)) },
        popExitTransition = { fadeOut(animationSpec = tween(500)) }
    ) {
        composable(Screen.Splash.route) {
            SplashScreen(
                onNavigateToHome = {
                    navController.navigate(Screen.Home.route) {
                        popUpTo(Screen.Splash.route) { inclusive = true }
                    }
                },
                onNavigateToOnboarding = {
                    navController.navigate(Screen.Onboarding.route) {
                        popUpTo(Screen.Splash.route) { inclusive = true }
                    }
                }
            )
        }

        composable(Screen.Onboarding.route) {
            com.islami.Aha.ui.onboarding.OnboardingScreen(
                onFinish = {
                    com.islami.Aha.util.UserPreferencesManager.setHasSeenOnboarding()
                    navController.navigate(Screen.Home.route) {
                        popUpTo(Screen.Onboarding.route) { inclusive = true }
                    }
                },
                onNavigateToLogin = {
                    // Sudah punya akun: profil dipulihkan dari server setelah login,
                    // persetujuan penelitian ditanyakan di Beranda.
                    com.islami.Aha.util.UserPreferencesManager.setHasSeenOnboarding()
                    navController.navigate(Screen.Home.route) {
                        popUpTo(Screen.Onboarding.route) { inclusive = true }
                    }
                    navController.navigate(Screen.Login.route)
                }
            )
        }

        composable(Screen.Login.route) { backStackEntry ->
            val context = LocalContext.current
            val snackbarMessage by backStackEntry.savedStateHandle
                .getStateFlow<String?>(TRANSIENT_SNACKBAR_KEY, null)
                .collectAsStateWithLifecycle()
            LoginScreen(
                transientSnackbarMessage = snackbarMessage,
                onTransientSnackbarShown = {
                    backStackEntry.savedStateHandle.remove<String>(TRANSIENT_SNACKBAR_KEY)
                },
                onNavigateToRegister = { navController.navigate(Screen.Register.route) },
                onNavigateToHome = {
                    navController.navigate(Screen.Home.route) {
                        popUpTo(Screen.Login.route) { inclusive = true }
                    }
                    navController.currentBackStackEntry?.savedStateHandle?.set(
                        TRANSIENT_SNACKBAR_KEY,
                        context.getString(com.islami.Aha.R.string.auth_login_success_snackbar)
                    )
                }
            )
        }

        composable(Screen.Register.route) {
            val context = LocalContext.current
            RegisterScreen(
                onNavigateToLogin = { navController.popBackStack() },
                onNavigateToHome = {
                    navController.navigate(Screen.Home.route) {
                        popUpTo(Screen.Login.route) { inclusive = true }
                    }
                    navController.currentBackStackEntry?.savedStateHandle?.set(
                        TRANSIENT_SNACKBAR_KEY,
                        context.getString(com.islami.Aha.R.string.auth_register_success_snackbar)
                    )
                },
                onPrivacyPolicyClick = {
                    context.startActivity(
                        Intent(context, LegalDocumentActivity::class.java).apply {
                            putExtra(LegalDocumentActivity.EXTRA_DOCUMENT_TYPE, LegalDocumentActivity.DOC_PRIVACY)
                        }
                    )
                },
                onTermsClick = {
                    context.startActivity(
                        Intent(context, LegalDocumentActivity::class.java).apply {
                            putExtra(LegalDocumentActivity.EXTRA_DOCUMENT_TYPE, LegalDocumentActivity.DOC_TERMS)
                        }
                    )
                }
            )
        }

        composable(Screen.Home.route) { backStackEntry ->
            val konteksBeranda = LocalContext.current
            // 1.3.1: tur Beranda sekali saja (pengguna baru setelah onboarding, pengguna lama setelah update).
            androidx.compose.runtime.LaunchedEffect(Unit) {
                if (com.islami.Aha.ui.components.TurAha.perluTampil(konteksBeranda)) {
                    com.islami.Aha.ui.components.TurAha.tandaiDilihat(konteksBeranda)
                    com.islami.Aha.ui.components.TurAha.mulai()
                }
            }
            val snackbarMessage by backStackEntry.savedStateHandle
                .getStateFlow<String?>(TRANSIENT_SNACKBAR_KEY, null)
                .collectAsStateWithLifecycle()
            HomeScreen(
                transientSnackbarMessage = snackbarMessage,
                onTransientSnackbarShown = {
                    backStackEntry.savedStateHandle.remove<String>(TRANSIENT_SNACKBAR_KEY)
                },
                onNavigateToAddHabit = { navController.navigate(Screen.AddHabit.route) },
                onNavigateToAddDzikir = {
                    navController.navigate(Screen.AddHabit.route)
                    // Entri baru: buka Add Habit langsung di kategori Dzikir.
                    navController.currentBackStackEntry?.savedStateHandle?.set(ADD_HABIT_KATEGORI_KEY, "dzikir")
                },
                onNavigateToSettings = { navController.navigate(Screen.Settings.route) },
                onNavigateToLogin = { navController.navigate(Screen.Login.route) },
                onIkutPenelitian = { bukaLayar(navController, Screen.IkutPenelitian) },
                onLengkapiProfil = { bukaLayar(navController, Screen.LengkapiProfil) },
                onPilihKotaJadwal = { bukaLayar(navController, Screen.PilihKotaJadwal) },
                onCatatSusulan = { tanggal ->
                    // Sama dengan tab bawah "Statistik", lalu Statistik membuka Catat susulan tanggal itu.
                    navController.navigate(Screen.Statistic.route) {
                        popUpTo(navController.graph.startDestinationId) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                    navController.currentBackStackEntry?.savedStateHandle?.set(SUSULAN_TANGGAL_KEY, tanggal)
                }
            )
        }

        composable(Screen.PilihKotaJadwal.route) { entry ->
            val beranda = remember(entry) { navController.getBackStackEntry(Screen.Home.route) }
            val vm: com.islami.Aha.ui.home.HomeViewModel = hiltViewModel(beranda)
            val tutup = { tutupLayar(navController, Screen.PilihKotaJadwal) }
            LayarPenuh(onTutup = tutup) {
                PilihDomisili(
                    onPilih = { prov, kab -> vm.pilihKotaJadwal(prov, kab); tutup() },
                    onLewati = { vm.tutupTawaranPilihKota(); tutup() },
                    judulProvinsi = "Pilih kota untuk jadwal sholat",
                    keterangan = "Dipakai untuk menghitung jadwal sholat di HP ini saja. Tidak dikirim ke server."
                )
            }
        }

        // Memakai HomeViewModel milik Beranda (satu keadaan ajakan / persetujuan).
        composable(Screen.IkutPenelitian.route) { entry ->
            val context = LocalContext.current
            val beranda = remember(entry) { navController.getBackStackEntry(Screen.Home.route) }
            AlurIkutPenelitian(
                viewModel = hiltViewModel(beranda),
                onTutup = { tutupLayar(navController, Screen.IkutPenelitian) },
                onOpenPrivacyPolicy = {
                    context.startActivity(
                        Intent(context, LegalDocumentActivity::class.java).apply {
                            putExtra(LegalDocumentActivity.EXTRA_DOCUMENT_TYPE, LegalDocumentActivity.DOC_PRIVACY)
                        }
                    )
                }
            )
        }

        composable(Screen.LengkapiProfil.route) { entry ->
            val beranda = remember(entry) { navController.getBackStackEntry(Screen.Home.route) }
            LengkapiProfilLayar(
                viewModel = hiltViewModel(beranda),
                onTutup = { tutupLayar(navController, Screen.LengkapiProfil) }
            )
        }

        composable(Screen.Statistic.route) { entry ->
            val susulan by entry.savedStateHandle.getStateFlow<String?>(SUSULAN_TANGGAL_KEY, null)
                .collectAsStateWithLifecycle()
            StatisticScreen(
                bukaSusulan = susulan,
                onSusulanDibuka = { entry.savedStateHandle.remove<String>(SUSULAN_TANGGAL_KEY) },
                onNavigateToAddHabit = { navController.navigate(Screen.AddHabit.route) },
                onNavigateToAddDzikir = {
                    navController.navigate(Screen.AddHabit.route)
                    navController.currentBackStackEntry?.savedStateHandle?.set(ADD_HABIT_KATEGORI_KEY, "dzikir")
                }
            )
        }

        composable(Screen.AddHabit.route) { backStackEntry ->
            val context = LocalContext.current
            AddHabitScreen(
                bukaKategoriDzikir = backStackEntry.savedStateHandle.get<String>(ADD_HABIT_KATEGORI_KEY) == "dzikir",
                onNavigateBack = { navController.popBackStack() },
                onHabitSaved = {
                    navController.previousBackStackEntry?.savedStateHandle?.set(
                        TRANSIENT_SNACKBAR_KEY,
                        context.getString(com.islami.Aha.R.string.add_habit_saved_snackbar_default)
                    )
                    navController.popBackStack()
                }
            )
        }

        composable(Screen.Notification.route) {
            NotificationScreen() // Navigasi dikelola oleh BottomNav
        }

        composable(Screen.Profile.route) {
            ProfileScreen(
                onNavigateToSettings = { navController.navigate(Screen.Settings.route) },
                onBukaTutorial = {
                    // Tur diputar di Beranda (bagian aslinya yang disorot).
                    navController.navigate(Screen.Home.route) {
                        popUpTo(navController.graph.startDestinationId) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                    com.islami.Aha.ui.components.TurAha.mulai()
                },
                onNavigateToLogin = { navController.navigate(Screen.Login.route) }
            )
        }

        composable(Screen.PrivacyData.route) {
            com.islami.Aha.ui.settings.PrivacyDataScreen(
                onNavigateBack = { navController.popBackStack() },
                onPilihDomisili = { bukaLayar(navController, Screen.PilihDomisili) },
                onTautkanAkun = { navController.navigate(Screen.Login.route) }
            )
        }

        composable(Screen.PilihDomisili.route) { entry ->
            val privasi = remember(entry) { navController.getBackStackEntry(Screen.PrivacyData.route) }
            com.islami.Aha.ui.settings.PilihDomisiliLayar(
                viewModel = hiltViewModel(privasi),
                onTutup = { tutupLayar(navController, Screen.PilihDomisili) }
            )
        }

        composable(Screen.PanduanPengingat.route) {
            val tutup = { tutupLayar(navController, Screen.PanduanPengingat) }
            LayarPenuh(onTutup = tutup) {
                PanduanPengingatLayar(labelLanjut = "Selesai", onLanjut = tutup)
            }
        }


        composable(Screen.Settings.route) {
            SettingsScreen(
                onNavigateBack = { navController.popBackStack() },
                onNavigateToPrivacyData = { navController.navigate(Screen.PrivacyData.route) },
                onNavigateToAccountSecurity = { navController.navigate(Screen.AccountSecurity.route) },
                onNavigateToPanduanPengingat = { bukaLayar(navController, Screen.PanduanPengingat) },
                onNavigateToLogin = { message -> navigateToLoginAfterAccountExit(navController, message) }
            )
        }

        composable(Screen.AccountSecurity.route) {
            com.islami.Aha.ui.settings.AccountSecurityScreen(
                onNavigateBack = { navController.popBackStack() },
                onNavigateToLogin = { message -> navigateToLoginAfterAccountExit(navController, message) }
            )
        }
    }
}

private fun bukaLayar(navController: NavHostController, layar: Screen) {
    navController.navigate(layar.route) { launchSingleTop = true }
}

/** Menutup [layar] bila masih di tumpukan (ketukan ganda tidak ikut menutup layar di bawahnya). */
private fun tutupLayar(navController: NavHostController, layar: Screen) {
    navController.popBackStack(layar.route, inclusive = true)
}

/** Setelah keluar / hapus akun: ke Login, buang tumpukan Beranda, opsional tampilkan pesan. */
private fun navigateToLoginAfterAccountExit(navController: NavHostController, message: String?) {
    navController.navigate(Screen.Login.route) {
        popUpTo(Screen.Home.route) { inclusive = true }
        launchSingleTop = true
    }
    if (!message.isNullOrBlank()) {
        navController.currentBackStackEntry?.savedStateHandle?.set(TRANSIENT_SNACKBAR_KEY, message)
    }
}
