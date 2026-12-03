package com.islami.Aha.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.islami.Aha.ui.components.LayarPenuh
import com.islami.Aha.data.domisili.Domisili
import com.islami.Aha.data.domisili.WilayahIndonesia
import com.islami.Aha.data.research.ResearchSchema
import com.islami.Aha.ui.consent.ResearchConsentContent
import com.islami.Aha.ui.domisili.KonfirmasiDomisili
import com.islami.Aha.ui.domisili.MembacaDomisili
import com.islami.Aha.ui.domisili.PilihDomisili
import com.islami.Aha.ui.onboarding.PilihProfil
import com.islami.Aha.ui.onboarding.PilihUsia
import com.islami.Aha.util.GenderProfile
import com.islami.Aha.util.UserPreferencesManager

private const val LANGKAH_PEMBUKA = -1
private const val LANGKAH_PROFIL = 0
private const val LANGKAH_UMUR = 1
private const val LANGKAH_DOMISILI = 2
private const val LANGKAH_SETUJU = 3

private const val DOMISILI_MEMBACA = 0
private const val DOMISILI_KONFIRMASI = 1
private const val DOMISILI_PILIH = 2

/**
 * Alur "Ikut penelitian" (dari kartu / bottom sheet di Beranda): layar pembuka (untuk apa, apa yang diminta,
 * syarat akun), lalu jenis kelamin bila belum diatur,
 * umur & kesibukan, domisili, lalu layar persetujuan. Domisili: isian tersimpan / lokasi HP dikonfirmasi
 * ("Benar" / "Ubah"); tanpa itu (izin lokasi ditolak) langsung pilih provinsi lalu kab/kota. Pilihan
 * disimpan hanya bila pengguna menyetujui. Setuju tanpa akun Google/email -> dialog "Tautkan akun dulu"
 * (HomeViewModel.decideResearchConsent). Di bawah 18 tahun alur berhenti sebelum persetujuan.
 * Menutup alur di tengah jalan tidak dianggap memutuskan.
 */
@Composable
fun AlurIkutPenelitian(viewModel: HomeViewModel, onTutup: () -> Unit, onOpenPrivacyPolicy: () -> Unit) {
    val perluGender = rememberSaveable { UserPreferencesManager.gender.value == GenderProfile.UNSPECIFIED }
    val perluAkun = rememberSaveable { viewModel.perluAkunUntukPenelitian() }
    var langkah by rememberSaveable { mutableIntStateOf(LANGKAH_PEMBUKA) }
    val jumlahLangkah = if (perluGender) 4 else 3
    var tahapDomisili by rememberSaveable { mutableIntStateOf(DOMISILI_MEMBACA) }
    var dKab by rememberSaveable { mutableStateOf<String?>(null) }
    var dProv by rememberSaveable { mutableStateOf<String?>(null) }
    var dNegara by rememberSaveable { mutableStateOf<String?>(null) }
    var dSumber by rememberSaveable { mutableStateOf<String?>(null) }
    LayarPenuh(onTutup = onTutup) {
        if (langkah != LANGKAH_PEMBUKA) {
            PenandaLangkah(ke = langkah + (if (perluGender) 1 else 0), dari = jumlahLangkah)
        }
        when (langkah) {
            LANGKAH_PEMBUKA -> PembukaPenelitian(
                perluAkun = perluAkun,
                onMulai = { langkah = if (perluGender) LANGKAH_PROFIL else LANGKAH_UMUR },
                onNanti = onTutup
            )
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
                    if (viewModel.simpanUmurPenelitian(umur, status)) langkah = LANGKAH_DOMISILI else onTutup()
                }
            )
            LANGKAH_DOMISILI -> {
                LaunchedEffect(Unit) {
                    if (tahapDomisili != DOMISILI_MEMBACA) return@LaunchedEffect
                    val d = viewModel.domisiliUntukDikonfirmasi()
                    if (d != null) {
                        dKab = d.kabkota; dProv = d.provinsi; dNegara = d.negara; dSumber = d.sumber
                        tahapDomisili = DOMISILI_KONFIRMASI
                    } else {
                        tahapDomisili = DOMISILI_PILIH
                    }
                }
                when (tahapDomisili) {
                    DOMISILI_MEMBACA -> MembacaDomisili()
                    DOMISILI_KONFIRMASI -> KonfirmasiDomisili(
                        label = listOfNotNull(dKab, dProv).joinToString(", "),
                        onBenar = { langkah = LANGKAH_SETUJU },
                        onUbah = { tahapDomisili = DOMISILI_PILIH }
                    )
                    else -> PilihDomisili(
                        onPilih = { prov, kab ->
                            dKab = kab; dProv = prov; dNegara = WilayahIndonesia.NEGARA
                            dSumber = ResearchSchema.Profil.SUMBER_MANUAL
                            langkah = LANGKAH_SETUJU
                        },
                        onLewati = {
                            dKab = null; dProv = null; dNegara = null; dSumber = null
                            langkah = LANGKAH_SETUJU
                        }
                    )
                }
            }
            else -> ResearchConsentContent(
                onAccept = {
                    dSumber?.let { viewModel.simpanDomisiliPenelitian(Domisili(dKab, dProv, dNegara, it, System.currentTimeMillis())) }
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
