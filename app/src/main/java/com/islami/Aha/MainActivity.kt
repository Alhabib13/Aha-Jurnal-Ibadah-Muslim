package com.islami.Aha

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.islami.Aha.app.AhaApp
import com.islami.Aha.data.notifikasi.SinkronJadwalPengingat
import com.islami.Aha.util.NotifikasiSesi
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var sinkronJadwal: SinkronJadwalPengingat
    @Inject lateinit var authRepository: com.islami.Aha.data.repository.AuthRepository
    @Inject lateinit var researchLogRepository: com.islami.Aha.data.research.ResearchLogRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Dibuka dari badan notifikasi pengingat (bukan saat dibuat ulang karena rotasi).
        if (savedInstanceState == null) bacaIntentNotifikasi(intent)

        enableEdgeToEdge()

        setContent {
            AhaApp()
        }

        // Tamu yang belum pernah login di HP ini masuk anonim tanpa penghalang (lihat
        // AuthRepository.masukAnonimBilaPerlu); gagal = aplikasi tetap jalan sebagai tamu.
        lifecycleScope.launch {
            runCatching {
                if (authRepository.masukAnonimBilaPerlu()) {
                    authRepository.currentUser?.uid?.let { researchLogRepository.klaimCatatanTamu(it) }
                    researchLogRepository.scheduleUpload()
                }
            }
            // 1.3.0: hapus kode responden / rentang usia lama milik sendiri (lihat bersihkanFieldLama).
            runCatching { researchLogRepository.bersihkanFieldLama() }
            // meta/profile awal akun anonim: setelah onboarding selesai (menunggu bila belum).
            runCatching {
                com.islami.Aha.util.UserPreferencesManager.hasSeenOnboarding.first { it }
                authRepository.kirimProfilAwalBilaPerlu()
            }
        }

        // Data untuk notifikasi server (Tahap 1): token FCM + jadwal 7 hari, selama aplikasi tampil.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { runCatching { sinkronJadwal.pantau() } }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        bacaIntentNotifikasi(intent)
    }

    /**
     * Extra dari notifikasi (tombol "Tidak sempat", ketuk badan notifikasi). Dibuka ulang dari Recents,
     * Android mengirim intent awal task yang sama lagi: diabaikan agar pertanyaan alasan dan penanda
     * dari_notifikasi_dibuka tidak terulang.
     */
    private fun bacaIntentNotifikasi(intent: Intent?) {
        if (intent == null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        // Urutan penting: permintaan dibaca sebelum NotifikasiSesi membuang extra-nya.
        com.islami.Aha.util.PermintaanNotifikasi.dariIntent(this, intent)
        NotifikasiSesi.dariIntent(intent)
    }
}
