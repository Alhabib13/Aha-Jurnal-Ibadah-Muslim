package com.islami.Aha.data.notifikasi

import android.content.Intent
import android.util.Log
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.islami.Aha.data.local.HabitDao
import com.islami.Aha.data.local.UserHabitDao
import com.islami.Aha.util.NotificationReceiver
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/**
 * Tahap 1: menyimpan token. 1.3.1: menerima cadangan pengingat jadwal dari server (functions/,
 * data message `jenis = pengingat_jadwal`). Bila alarm lokal untuk pengingat dan tanggal itu belum
 * tampil (mis. alarm hilang/tertunda), pengingat ditampilkan lewat [NotificationReceiver] yang sama
 * sehingga isi, tombol, dan pencatatan sumbernya sama persis. Sudah tampil = diam (tidak dobel).
 */
@AndroidEntryPoint
class AhaMessagingService : FirebaseMessagingService() {
    @Inject lateinit var penyimpanToken: PenyimpanTokenFcm
    @Inject lateinit var habitDao: HabitDao
    @Inject lateinit var userHabitDao: UserHabitDao

    // Tidak dibatalkan di onDestroy: service ini berumur pendek, penulisan token harus tuntas.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        scope.launch { runCatching { penyimpanToken.tokenBaru(token) } }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        if (data[KUNCI_JENIS] != JENIS_PENGINGAT_JADWAL) return
        val idPengingat = data[KUNCI_ID_PENGINGAT]?.takeIf { it.isNotBlank() } ?: return
        val waktuKirimMs = data[KUNCI_WAKTU_KIRIM]?.toLongOrNull() ?: return
        if (!PengingatTampil.pesanMasihBerlaku(waktuKirimMs, System.currentTimeMillis())) return
        val tanggal = PengingatTampil.tanggalDari(waktuKirimMs)
        if (PengingatTampil.sudahTampil(this, idPengingat, tanggal)) return

        // onMessageReceived berjalan di thread latar dengan batas ~20 detik: cukup untuk satu baca Room.
        val pengingat = runBlocking { withTimeoutOrNull(5_000) { runCatching { cari(idPengingat) }.getOrNull() } } ?: return
        sendBroadcast(
            Intent(this, NotificationReceiver::class.java)
                .putExtra("habit_id", idPengingat)
                .putExtra("habit_name", pengingat.nama)
                .putExtra("hour", pengingat.jam)
                .putExtra("minute", pengingat.menit)
                .putExtra(NotificationReceiver.EXTRA_TANGGAL, tanggal)
                .putExtra(NotificationReceiver.EXTRA_DARI_SERVER, true)
        )
    }

    private data class Pengingat(val nama: String, val jam: Int, val menit: Int)

    /** Pengingat yang masih aktif di HP ini; null = sudah dimatikan/dihapus (server bisa basi). */
    private suspend fun cari(idPengingat: String): Pengingat? {
        val (nama, waktu) = if (idPengingat.startsWith(PREFIX_BAWAAN)) {
            val h = habitDao.getHabitById(idPengingat.removePrefix(PREFIX_BAWAAN).toIntOrNull() ?: return null) ?: return null
            if (!h.isReminderEnabled) return null
            h.name to h.time
        } else {
            val h = userHabitDao.getHabitById(idPengingat) ?: return null
            if (!h.reminderEnabled) return null
            h.name to (h.reminderTime ?: return null)
        }
        val b = waktu.split(":")
        val jam = b.getOrNull(0)?.trim()?.toIntOrNull() ?: return null
        val menit = b.getOrNull(1)?.trim()?.take(2)?.toIntOrNull() ?: return null
        if (BuildConfigLog) Log.d(TAG, "Cadangan server: $idPengingat")
        return Pengingat(nama, jam, menit)
    }

    companion object {
        private const val TAG = "AhaMessaging"
        private val BuildConfigLog = com.islami.Aha.BuildConfig.DEBUG
        private const val PREFIX_BAWAAN = "default_"

        // Harus sama dengan functions/pengingat.js.
        const val KUNCI_JENIS = "jenis"
        const val JENIS_PENGINGAT_JADWAL = "pengingat_jadwal"
        const val KUNCI_ID_PENGINGAT = "id_pengingat"
        const val KUNCI_WAKTU_KIRIM = "waktu_kirim"
    }
}
