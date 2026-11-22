package com.islami.Aha.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.islami.Aha.ui.components.LayarPenuh
import com.islami.Aha.ui.onboarding.KonfirmasiProfilIbadah
import com.islami.Aha.ui.onboarding.PilihProfil
import com.islami.Aha.ui.onboarding.PilihUsia
import com.islami.Aha.util.GenderProfile
import com.islami.Aha.util.UserPreferencesManager

/**
 * "Lengkapi profil" (kartu / bottom sheet di Beranda). Pengguna dari v1.1.1: jenis kelamin ditegaskan dulu,
 * baru umur; yang dulu melewati "Profil ibadahmu" memilih jenis kelamin dulu. Peserta lama: cukup umur
 * (kesibukan hanya ditanya bila masih kosong).
 */
@Composable
fun LengkapiProfilLayar(viewModel: HomeViewModel, onTutup: () -> Unit) {
    // Dibaca sekali: setelah disimpan keadaan Beranda berubah, sedangkan layar ini sedang menutup.
    val awal = remember { viewModel.uiState.value }
    val umurAwal = remember { UserPreferencesManager.umur.value }
    val statusAwal = remember { UserPreferencesManager.statusAktivitas.value }
    val perluKonfirmasi = awal.konfirmasiGender
    var genderDitegaskan by rememberSaveable { mutableStateOf<String?>(null) }
    LayarPenuh(onTutup = onTutup) {
        if (perluKonfirmasi != null && genderDitegaskan == null) {
            KonfirmasiProfilIbadah(awal = perluKonfirmasi, onBenar = { genderDitegaskan = it.name })
        } else if (awal.pilihGender && genderDitegaskan == null) {
            PilihProfil(
                onSimpan = { gender ->
                    if (awal.usiaLengkap) {
                        viewModel.simpanJenisKelamin(gender)
                        onTutup()
                    } else {
                        genderDitegaskan = gender.name
                    }
                },
                onNanti = onTutup
            )
        } else {
            PilihUsia(
                umurAwal = umurAwal,
                statusAwal = statusAwal,
                tanyaStatus = statusAwal == null,
                labelLanjut = "Simpan",
                onLanjut = { umur, izinWali, status ->
                    viewModel.simpanLengkapiProfil(umur, izinWali, status, genderDitegaskan?.let { GenderProfile.valueOf(it) })
                    onTutup()
                }
            )
        }
    }
}
