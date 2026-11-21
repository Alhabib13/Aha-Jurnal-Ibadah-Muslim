package com.islami.Aha.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.islami.Aha.ui.components.DialogLayarPenuh
import com.islami.Aha.ui.consent.ResearchConsentContent
import com.islami.Aha.ui.onboarding.PilihProfil
import com.islami.Aha.ui.onboarding.PilihUsia
import com.islami.Aha.util.GenderProfile
import com.islami.Aha.util.UserPreferencesManager

private const val LANGKAH_PROFIL = 0
private const val LANGKAH_UMUR = 1
private const val LANGKAH_SETUJU = 2

/**
 * Alur "Ikut penelitian" (dari kartu / bottom sheet di Beranda): jenis kelamin bila belum diatur,
 * umur & kesibukan, lalu layar persetujuan. Setuju tanpa akun Google/email -> dialog "Tautkan akun dulu"
 * (HomeViewModel.decideResearchConsent). Di bawah 18 tahun alur berhenti sebelum persetujuan.
 * Menutup alur di tengah jalan tidak dianggap memutuskan.
 */
@Composable
fun AlurIkutPenelitian(viewModel: HomeViewModel, onTutup: () -> Unit, onOpenPrivacyPolicy: () -> Unit) {
    val awal = if (UserPreferencesManager.gender.value == GenderProfile.UNSPECIFIED) LANGKAH_PROFIL else LANGKAH_UMUR
    var langkah by rememberSaveable { mutableIntStateOf(awal) }
    DialogLayarPenuh(onDismissRequest = onTutup) {
            TextButton(onClick = onTutup, modifier = Modifier.padding(start = 8.dp, top = 4.dp)) { Text("Tutup") }
            when (langkah) {
                LANGKAH_PROFIL -> PilihProfil(
                    onSimpan = { gender ->
                        viewModel.simpanJenisKelamin(gender)
                        langkah = LANGKAH_UMUR
                    },
                    onNanti = onTutup
                )
                LANGKAH_UMUR -> PilihUsia(
                    umurAwal = UserPreferencesManager.umur.value,
                    statusAwal = UserPreferencesManager.statusAktivitas.value,
                    tanyaIzinWali = false,
                    onLanjut = { umur, _, status ->
                        if (viewModel.simpanUmurPenelitian(umur, status)) langkah = LANGKAH_SETUJU else onTutup()
                    }
                )
                else -> ResearchConsentContent(
                    onAccept = {
                        viewModel.decideResearchConsent(true)
                        onTutup()
                    },
                    onDecline = {
                        viewModel.decideResearchConsent(false)
                        onTutup()
                    },
                    onOpenPrivacyPolicy = onOpenPrivacyPolicy,
                    modifier = Modifier.weight(1f)
                )
            }
    }
}
