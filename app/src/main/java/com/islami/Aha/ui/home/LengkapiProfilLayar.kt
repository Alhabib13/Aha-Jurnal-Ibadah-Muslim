package com.islami.Aha.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.islami.Aha.data.domisili.Domisili
import com.islami.Aha.data.domisili.WilayahIndonesia
import com.islami.Aha.data.research.ResearchSchema
import com.islami.Aha.ui.components.LayarPenuh
import com.islami.Aha.ui.domisili.KonfirmasiDomisili
import com.islami.Aha.ui.domisili.MembacaDomisili
import com.islami.Aha.ui.domisili.PilihDomisili
import com.islami.Aha.ui.onboarding.KonfirmasiProfilIbadah
import com.islami.Aha.ui.onboarding.PilihProfil
import com.islami.Aha.ui.onboarding.PilihUsia
import com.islami.Aha.util.GenderProfile
import com.islami.Aha.util.UserPreferencesManager

/**
 * "Lengkapi profil" (kartu / bottom sheet di Beranda). Pengguna dari v1.1.1: jenis kelamin ditegaskan dulu,
 * baru umur; yang dulu melewati "Profil ibadahmu" memilih jenis kelamin dulu. Peserta lama: cukup umur
 * (kesibukan hanya ditanya bila masih kosong). Q2: bila kab/kota belum ada, langkah domisili menyusul
 * (konfirmasi dari lokasi HP atau pilih provinsi lalu kab/kota); rentang_umur lama tidak dihapus.
 */
@Composable
fun LengkapiProfilLayar(viewModel: HomeViewModel, onTutup: () -> Unit) {
    // Dibaca sekali: setelah disimpan keadaan Beranda berubah, sedangkan layar ini sedang menutup.
    val awal = remember { viewModel.uiState.value }
    val umurAwal = remember { UserPreferencesManager.umur.value }
    val statusAwal = remember { UserPreferencesManager.statusAktivitas.value }
    val perluKonfirmasi = awal.konfirmasiGender
    var genderDitegaskan by rememberSaveable { mutableStateOf<String?>(null) }
    val profilLengkap = perluKonfirmasi == null && !awal.pilihGender && umurAwal != null && statusAwal != null
    var keDomisili by rememberSaveable { mutableStateOf(profilLengkap && viewModel.domisiliKosong()) }
    var tahapDomisili by rememberSaveable { mutableIntStateOf(0) } // 0 membaca, 1 konfirmasi, 2 pilih
    var calon by remember { mutableStateOf<Domisili?>(null) }
    LayarPenuh(onTutup = onTutup) {
        if (keDomisili) {
            LaunchedEffect(Unit) {
                if (tahapDomisili != 0) return@LaunchedEffect
                calon = viewModel.domisiliUntukDikonfirmasi()
                tahapDomisili = if (calon != null) 1 else 2
            }
            when {
                tahapDomisili == 0 -> MembacaDomisili()
                tahapDomisili == 1 && calon != null -> KonfirmasiDomisili(
                    label = listOfNotNull(calon?.kabkota, calon?.provinsi).joinToString(", "),
                    onBenar = { calon?.let { viewModel.simpanDomisiliPenelitian(it) }; onTutup() },
                    onUbah = { tahapDomisili = 2 }
                )
                else -> PilihDomisili(
                    onPilih = { prov, kab ->
                        viewModel.simpanDomisiliPenelitian(
                            Domisili(kab, prov, WilayahIndonesia.NEGARA, ResearchSchema.Profil.SUMBER_MANUAL, System.currentTimeMillis())
                        )
                        onTutup()
                    },
                    onLewati = onTutup
                )
            }
        } else if (perluKonfirmasi != null && genderDitegaskan == null) {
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
                    if (viewModel.domisiliKosong() && umur >= ResearchSchema.Profil.UMUR_MIN_PENELITIAN) keDomisili = true else onTutup()
                }
            )
        }
    }
}
