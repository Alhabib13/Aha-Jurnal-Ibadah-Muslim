package com.islami.Aha.app

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.islami.Aha.ui.components.AhaBottomNavBar
import com.islami.Aha.ui.theme.HabitIslamiTheme
import com.islami.Aha.ui.theme.ThemeManager

@Composable
fun AhaApp() {
    val themeMode by ThemeManager.themeMode.collectAsStateWithLifecycle()
    val isSystemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val isDarkTheme = when (themeMode) {
        com.islami.Aha.ui.theme.ThemeMode.LIGHT -> false
        com.islami.Aha.ui.theme.ThemeMode.DARK -> true
        com.islami.Aha.ui.theme.ThemeMode.SYSTEM -> isSystemDark
    }

    HabitIslamiTheme(darkTheme = isDarkTheme) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            val navController = rememberNavController()
            val navBackStackEntry by navController.currentBackStackEntryAsState()
            val currentRoute = navBackStackEntry?.destination?.route
            val scaffoldInsets = if (shouldShowBottomNav(currentRoute)) {
                WindowInsets(0, 0, 0, 0).only(WindowInsetsSides.Horizontal)
            } else if (currentRoute == Screen.Splash.route || currentRoute in ruteInsetSendiri) {
                WindowInsets(0, 0, 0, 0)
            } else if (currentRoute == Screen.AddHabit.route) {
                WindowInsets(0, 0, 0, 0).only(WindowInsetsSides.Horizontal)
            } else if (currentRoute == Screen.Settings.route || currentRoute == Screen.PrivacyData.route || currentRoute == Screen.AccountSecurity.route) {
                WindowInsets(0, 0, 0, 0).only(WindowInsetsSides.Horizontal)
            } else if (currentRoute == Screen.Home.route || currentRoute == Screen.Profile.route) {
                ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
            } else {
                ScaffoldDefaults.contentWindowInsets
            }

            androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
            Scaffold(
                contentWindowInsets = scaffoldInsets,
                bottomBar = {
                    if (shouldShowBottomNav(currentRoute)) {
                        AhaBottomNavBar(
                            currentRoute = currentRoute ?: Screen.Home.route,
                            onItemSelected = { route ->
                                navController.navigate(route) {
                                    popUpTo(navController.graph.startDestinationId) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        )
                    }
                }
            ) { innerPadding ->
                AhaNavHost(
                    navController = navController,
                    modifier = Modifier.padding(innerPadding)
                )
            }
            // 1.3.1: tur coach mark di atas seluruh layar Beranda (termasuk bilah bawah).
            if (com.islami.Aha.ui.components.TurAha.aktif && currentRoute == Screen.Home.route) {
                val gender by com.islami.Aha.util.UserPreferencesManager.gender.collectAsStateWithLifecycle()
                com.islami.Aha.ui.components.LapisanTur(perempuan = gender == com.islami.Aha.util.GenderProfile.FEMALE)
            }
            }
        }
    }
}

val bottomNavRoutes = setOf(
    Screen.Home.route,
    Screen.Statistic.route,
    Screen.Notification.route,
    Screen.Profile.route
)

fun shouldShowBottomNav(route: String?): Boolean {
    return route in bottomNavRoutes
}
