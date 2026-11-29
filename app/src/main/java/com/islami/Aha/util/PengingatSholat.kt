package com.islami.Aha.util

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 1.3.1: alarm tahap notifikasi sholat wajib ([TahapSholat.TANYA] dan [TahapSholat.AKHIR]).
 * Alarm adzan harian tetap di [NotificationScheduler]; alarm "Ingatkan 15 mnt" tetap di
 * [ReminderActionReceiver] (tampil sebagai [TahapSholat.ULANG]).
 */
object PengingatSholat {

    private fun requestCode(habitId: String, tahap: TahapSholat) = java.util.Objects.hash(habitId, "tahap", tahap.kode)

    private fun intent(context: Context, habitId: String, habitName: String, hour: Int, minute: Int, tanggal: String, tahap: TahapSholat): PendingIntent {
        val i = Intent(context, NotificationReceiver::class.java).apply {
            putExtra("habit_id", habitId)
            putExtra("habit_name", habitName)
            putExtra("hour", hour)
            putExtra("minute", minute)
            putExtra(NotificationReceiver.EXTRA_TANGGAL, tanggal)
            putExtra(NotificationReceiver.EXTRA_TAHAP, tahap.kode)
        }
        return PendingIntent.getBroadcast(
            context, requestCode(habitId, tahap), i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun jadwalkan(context: Context, habitId: String, habitName: String, hour: Int, minute: Int, tanggal: String, tahap: TahapSholat, triggerMs: Long) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = intent(context, habitId, habitName, hour, minute, tanggal, tahap)
        val bisaTepat = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        runCatching {
            if (bisaTepat) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
        }.onFailure { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi) }
    }

    /** Batalkan alarm tahap [tahap] (bawaan: semua tahap) milik [habitId]. Extra tidak ikut dibandingkan. */
    fun batalkan(context: Context, habitId: String, vararg tahap: TahapSholat = arrayOf(TahapSholat.TANYA, TahapSholat.AKHIR)) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        tahap.forEach { t ->
            val pi = PendingIntent.getBroadcast(
                context, requestCode(habitId, t), Intent(context, NotificationReceiver::class.java),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            ) ?: return@forEach
            am.cancel(pi)
            pi.cancel()
        }
    }
}

/**
 * 1.3.1: tombol notifikasi yang perlu jawaban di aplikasi ("Tidak sempat", atau "Sudah" yang
 * terlambat). MainActivity menerima intent-nya, lalu Beranda menampilkan pertanyaannya. Hanya di memori.
 */
object PermintaanNotifikasi {
    const val EXTRA_JENIS = "notif_permintaan_jenis"
    const val EXTRA_HABIT_DB_ID = "notif_permintaan_habit_db_id"
    const val EXTRA_TANGGAL = "notif_permintaan_tanggal"
    const val EXTRA_NOTIFICATION_ID = "notif_permintaan_notification_id"

    enum class Jenis { TIDAK_SEMPAT, TERLAMBAT }

    data class Permintaan(val jenis: Jenis, val habitDbId: Int, val tanggal: String)

    private val _permintaan = MutableStateFlow<Permintaan?>(null)
    val permintaan: StateFlow<Permintaan?> = _permintaan.asStateFlow()

    fun intent(context: Context, jenis: Jenis, habitDbId: Int, habitId: String, tanggal: String, notificationId: Int): Intent =
        Intent(context, com.islami.Aha.MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_JENIS, jenis.name)
            putExtra(EXTRA_HABIT_DB_ID, habitDbId)
            putExtra(EXTRA_TANGGAL, tanggal)
            putExtra(EXTRA_NOTIFICATION_ID, notificationId)
            // Pencatatan berikutnya untuk habit ini berstatus dari_notifikasi_dibuka.
            putExtra(NotifikasiSesi.EXTRA_HABIT_ID, habitId)
            putExtra(NotifikasiSesi.EXTRA_TANGGAL, tanggal)
        }

    /** Dipanggil MainActivity; notifikasi asalnya ditutup (tombol yang membuka aplikasi tidak menutupnya). */
    fun dariIntent(context: Context, intent: Intent?) {
        val jenis = intent?.getStringExtra(EXTRA_JENIS)?.let { n -> Jenis.entries.firstOrNull { it.name == n } } ?: return
        val dbId = intent.getIntExtra(EXTRA_HABIT_DB_ID, -1).takeIf { it >= 0 } ?: return
        val tanggal = intent.getStringExtra(EXTRA_TANGGAL) ?: DateUtils.getTodayKey()
        val notifId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0)
        if (notifId != 0) context.getSystemService(android.app.NotificationManager::class.java).cancel(notifId)
        intent.removeExtra(EXTRA_JENIS)
        _permintaan.value = Permintaan(jenis, dbId, tanggal)
    }

    /** Beranda selesai menangani permintaan. */
    fun selesai(p: Permintaan) {
        _permintaan.compareAndSet(p, null)
    }
}
