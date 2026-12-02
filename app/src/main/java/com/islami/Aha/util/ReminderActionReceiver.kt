package com.islami.Aha.util

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.islami.Aha.R
import com.islami.Aha.data.repository.DefaultHabitCompletionRepository
import com.islami.Aha.data.research.ResearchSchema
import com.islami.Aha.ui.widget.AhaWidgetUpdater
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Tombol di notifikasi pengingat, semuanya dengan sumber_pencatatan = dari_notifikasi.
 *
 * Sholat wajib (1.3.0, lihat [TahapSholat]): Ingatkan 15 mnt, Sendiri / Berjamaah (menulis
 * "dikerjakan" beserta cara_sholat), Belum (menjadwalkan pengingat terakhir), dan Batalkan pada
 * konfirmasi "tercatat". "Tidak sempat" bukan siaran: tombolnya langsung membuka aplikasi
 * ([PermintaanNotifikasi]) agar alasannya ditanyakan.
 *
 * Sholat Jumat dan ibadah lain: Sudah / Nanti. ACTION_TERTINGGAL tinggal untuk notifikasi 1.3.0
 * yang mungkin masih tersisa di panel saat aplikasi diperbarui.
 */
class ReminderActionReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface ActionEntryPoint {
        fun defaultHabitCompletion(): DefaultHabitCompletionRepository
        fun researchLogRepository(): com.islami.Aha.data.research.ResearchLogRepository
    }

    data class Payload(
        val habitDbId: Int,
        val habitId: String,
        val habitName: String,
        val namaTampil: String,
        val hour: Int,
        val minute: Int,
        val notificationId: Int,
        val isFardhu: Boolean,
        /** Hari ibadah pengingat ini (yyyy-MM-dd), bukan hari saat tombol ditekan. */
        val tanggal: String
    )

    companion object {
        private const val TAG = "ReminderAction"
        const val ACTION_SUDAH = "com.islami.Aha.action.SUDAH"
        const val ACTION_NANTI = "com.islami.Aha.action.NANTI"
        const val ACTION_TERTINGGAL = "com.islami.Aha.action.TERTINGGAL"
        const val ACTION_BATALKAN = "com.islami.Aha.action.BATALKAN"
        const val ACTION_SENDIRI = "com.islami.Aha.action.SENDIRI"
        const val ACTION_BERJAMAAH = "com.islami.Aha.action.BERJAMAAH"
        const val ACTION_BELUM = "com.islami.Aha.action.BELUM"
        const val SNOOZE_MINUTES = 15
        /** Penanda tombol "Berjamaah": rumah atau masjid ditentukan saat ditekan. */
        private const val BERJAMAAH = "berjamaah"
        private val LABEL_CARA = mapOf(
            ResearchSchema.CaraSholat.SENDIRI to "sendiri",
            ResearchSchema.CaraSholat.BERJAMAAH_RUMAH to "berjamaah di rumah",
            ResearchSchema.CaraSholat.BERJAMAAH_MASJID to "berjamaah di masjid"
        )

        /** Batalkan hanya sah sebentar setelah "Sudah" (notifikasinya hilang setelah 10 detik). */
        private const val UNDO_VISIBLE_MS = 10_000L
        private const val UNDO_GRACE_MS = 30_000L
        private const val CONFIRM_CHANNEL_ID = "aha_konfirmasi"
        private const val PREFS = "reminder_actions"

        fun pendingIntent(context: Context, action: String, p: Payload): PendingIntent {
            val intent = Intent(context, ReminderActionReceiver::class.java).apply {
                this.action = action
                putExtra("habit_db_id", p.habitDbId)
                putExtra("habit_id", p.habitId)
                putExtra("habit_name", p.habitName)
                putExtra("nama_tampil", p.namaTampil)
                putExtra("hour", p.hour)
                putExtra("minute", p.minute)
                putExtra("notification_id", p.notificationId)
                putExtra("is_fardhu", p.isFardhu)
                putExtra("tanggal", p.tanggal)
            }
            return PendingIntent.getBroadcast(
                context,
                java.util.Objects.hash(p.notificationId, action),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun payloadOf(intent: Intent): Payload? {
            val dbId = intent.getIntExtra("habit_db_id", -1).takeIf { it >= 0 } ?: return null
            return Payload(
                habitDbId = dbId,
                habitId = intent.getStringExtra("habit_id") ?: return null,
                habitName = intent.getStringExtra("habit_name") ?: return null,
                namaTampil = intent.getStringExtra("nama_tampil") ?: "",
                hour = intent.getIntExtra("hour", -1),
                minute = intent.getIntExtra("minute", -1),
                notificationId = intent.getIntExtra("notification_id", 0),
                isFardhu = intent.getBooleanExtra("is_fardhu", false),
                // Notifikasi dari versi sebelumnya tidak membawa tanggal.
                tanggal = intent.getStringExtra("tanggal") ?: DateUtils.getTodayKey()
            )
        }

        /** "Tidak sempat" atau "Sudah" yang terlambat: buka aplikasi ke pertanyaannya. */
        fun bukaPertanyaan(context: Context, jenis: PermintaanNotifikasi.Jenis, p: Payload): PendingIntent =
            PendingIntent.getActivity(
                context,
                java.util.Objects.hash(p.notificationId, jenis.name),
                PermintaanNotifikasi.intent(context, jenis, p.habitDbId, p.habitId, p.tanggal, p.notificationId),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

        private fun snoozeRequestCode(p: Payload) = java.util.Objects.hash(p.habitId, "snooze")

        private fun snoozeIntent(context: Context, p: Payload): PendingIntent {
            val intent = Intent(context, NotificationReceiver::class.java).apply {
                putExtra("habit_id", p.habitId)
                putExtra("habit_name", p.habitName)
                putExtra("hour", p.hour)
                putExtra("minute", p.minute)
                putExtra(NotificationReceiver.EXTRA_IS_SNOOZE, true)
                putExtra(NotificationReceiver.EXTRA_TANGGAL, p.tanggal)
            }
            return PendingIntent.getBroadcast(
                context,
                snoozeRequestCode(p),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        val p = payloadOf(intent) ?: return
        val nm = context.getSystemService(NotificationManager::class.java)
        when (intent.action) {
            ACTION_NANTI -> {
                nm.cancel(p.notificationId)
                // Pertanyaan otomatis diganti pengingat yang diminta ini.
                PengingatSholat.batalkan(context, p.habitId, TahapSholat.TANYA)
                val waktu = jadwalkanUlang(context, p)
                toast(context, "Diingatkan lagi pukul $waktu")
            }
            ACTION_BELUM -> jalankan(context) { repo ->
                nm.cancel(p.notificationId)
                batalkanPengingatUlang(context, p)
                val akhir = repo.jendelaSholat(p.habitDbId, p.tanggal)?.akhirMs
                // Isya: paling lambat 21.30 hari ibadahnya, bukan 30 menit sebelum Subuh.
                val batasMalam = if (p.habitName.endsWith("Isya")) runCatching {
                    java.time.LocalDate.parse(p.tanggal)
                        .atTime(TahapSholat.JAM_BATAS_MALAM, TahapSholat.MENIT_BATAS_MALAM)
                        .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
                }.getOrNull() else null
                val t = TahapSholat.waktuAkhir(System.currentTimeMillis(), akhir, batasMalam)
                val pesan = if (t != null) {
                    PengingatSholat.jadwalkan(context, p.habitId, p.habitName, p.hour, p.minute, p.tanggal, TahapSholat.AKHIR, t)
                    "Oke, diingatkan sekali lagi pukul ${jam(t)}"
                } else {
                    "Oke. Catat di aplikasi kalau sudah sholat"
                }
                withContext(Dispatchers.Main) { toast(context, pesan) }
            }
            ACTION_SENDIRI -> catat(context, p, ResearchSchema.CaraSholat.SENDIRI)
            ACTION_BERJAMAAH -> catat(context, p, BERJAMAAH)
            ACTION_TERTINGGAL -> jalankan(context) { repo ->
                nm.cancel(p.notificationId)
                batalkanPengingatUlang(context, p)
                // Pilihan B: status "tidak" untuk hari ibadah pengingat (sumber dari_notifikasi).
                // Centang belakangan tetap menimpanya menjadi "dikerjakan".
                repo.markTertinggal(p.habitDbId, p.tanggal)
                // Penanda widget hanya untuk hari ini.
                if (p.tanggal == DateUtils.getTodayKey()) TertinggalStore.tandai(context, p.habitDbId)
                AhaWidgetUpdater.requestUpdate(context)
                withContext(Dispatchers.Main) { toast(context, "${p.namaTampil} ditandai tertinggal") }
            }
            ACTION_SUDAH -> catat(context, p, cara = null)
            ACTION_BATALKAN -> jalankan(context) { repo ->
                nm.cancel(p.notificationId)
                val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                val sejak = System.currentTimeMillis() - prefs.getLong("undo_${p.habitDbId}", 0L)
                prefs.edit().remove("undo_${p.habitDbId}").apply()
                if (sejak in 0..UNDO_GRACE_MS) {
                    repo.setCompleted(p.habitDbId, false, dateKey = p.tanggal)
                    withContext(Dispatchers.Main) { toast(context, "Catatan ${p.namaTampil} dibatalkan") }
                }
            }
        }
    }

    /**
     * Catat "dikerjakan" dari notifikasi. [cara] = cara_sholat ([BERJAMAAH] = pilihan berjamaah
     * terakhir), null untuk Jumat, ibadah sunnah, dan notifikasi 1.3.0.
     */
    private fun catat(context: Context, p: Payload, cara: String?) = jalankan(context) { repo ->
        val nm = context.getSystemService(NotificationManager::class.java)
        batalkanPengingatUlang(context, p)
        PengingatSholat.batalkan(context, p.habitId)
        TertinggalStore.hapus(context, p.habitDbId)
        // Waktunya sudah habis: "kapan kamu sholat" ditanyakan di aplikasi, tidak ditebak di sini.
        if (p.isFardhu && repo.posisiSholat(p.habitDbId, p.tanggal) == com.islami.Aha.data.jadwal.JendelaSholat.Posisi.SUDAH_HABIS) {
            tampilkanWaktuHabis(context, p)
            return@jalankan
        }
        val caraTersimpan = when (cara) {
            BERJAMAAH -> TahapSholat.caraBerjamaah(
                repo.caraBerjamaahTerakhir(),
                lakiLaki = UserPreferencesManager.gender.value == GenderProfile.MALE
            )
            else -> cara
        }
        val hasil = repo.setCompleted(
            p.habitDbId, true, ResearchSchema.Sumber.DARI_NOTIFIKASI,
            dateKey = p.tanggal, caraSholat = caraTersimpan
        )
        if (hasil == null) {
            // Ditolak (waktunya belum masuk, Mode Cuti, atau habit terhapus): jangan hilang tanpa kabar.
            nm.cancel(p.notificationId)
            withContext(Dispatchers.Main) { toast(context, "${p.namaTampil} belum bisa dicatat dari notifikasi. Buka aplikasi untuk mencatat.") }
            return@jalankan
        }
        if (hasil.berubah) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putLong("undo_${p.habitDbId}", System.currentTimeMillis()).apply()
        }
        tampilkanKonfirmasi(context, p, repo, bisaDibatalkan = hasil.berubah, cara = caraTersimpan.takeIf { hasil.berubah })
    }

    private fun buatChannelKonfirmasi(nm: NotificationManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(CONFIRM_CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CONFIRM_CHANNEL_ID, "Konfirmasi catatan", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Konfirmasi singkat setelah mencatat dari notifikasi"
                    setSound(null, null)
                    enableVibration(false)
                }
            )
        }
    }

    /** "Sudah" ditekan setelah waktunya habis (notifikasi tertinggal di panel): ajak catat di aplikasi. */
    private fun tampilkanWaktuHabis(context: Context, p: Payload) {
        val nm = context.getSystemService(NotificationManager::class.java)
        buatChannelKonfirmasi(nm)
        val builder = NotificationCompat.Builder(context, CONFIRM_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_aha)
            .setColor(0xFF0D7C5F.toInt())
            .setContentTitle("Waktu ${p.namaTampil} sudah habis")
            .setContentText("Ketuk untuk mencatat di aplikasi")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .setAutoCancel(true)
            .setContentIntent(bukaPertanyaan(context, PermintaanNotifikasi.Jenis.TERLAMBAT, p))
        nm.notify(p.notificationId, builder.build())
    }

    private fun jalankan(context: Context, block: suspend (DefaultHabitCompletionRepository) -> Unit) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = EntryPointAccessors.fromApplication(context.applicationContext, ActionEntryPoint::class.java)
                    .defaultHabitCompletion()
                block(repo)
            } catch (e: Exception) {
                Log.e(TAG, "Reminder action failed", e)
                logCrashlyticsSafe(e)
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun tampilkanKonfirmasi(
        context: Context,
        p: Payload,
        repo: DefaultHabitCompletionRepository,
        bisaDibatalkan: Boolean,
        cara: String? = null
    ) {
        val nm = context.getSystemService(NotificationManager::class.java)
        buatChannelKonfirmasi(nm)
        val teks = if (p.isFardhu) {
            val (selesai, total) = repo.fardhuProgressOn(p.tanggal)
            val hari = when (p.tanggal) {
                DateUtils.getTodayKey() -> "hari ini"
                java.time.LocalDate.now().minusDays(1).toString() -> "kemarin"
                else -> "tanggal ${p.tanggal}"
            }
            "Alhamdulillah · $selesai dari $total sholat $hari"
        } else {
            "Alhamdulillah, sudah tercatat"
        }
        // 1.3.0: peserta anonim yang hanya mencatat dari notifikasi tetap diberi tahu, tanpa notifikasi tambahan.
        val research = runCatching {
            EntryPointAccessors.fromApplication(context.applicationContext, ActionEntryPoint::class.java).researchLogRepository()
        }.getOrNull()
        val belumTerkirim = research != null && research.researchConsent() == true && !research.akunBolehIkutPenelitian()
        val teksTampil = if (belumTerkirim) "$teks · Tautkan akun di aplikasi agar terkirim ke penelitian" else teks
        val builder = NotificationCompat.Builder(context, CONFIRM_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_aha)
            .setColor(0xFF0D7C5F.toInt())
            .setContentTitle(
                LABEL_CARA[cara]?.let { "${p.namaTampil} tercatat · $it" } ?: "${p.namaTampil} tercatat"
            )
            .setContentText(teksTampil)
            .setStyle(NotificationCompat.BigTextStyle().bigText(teksTampil))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .setAutoCancel(true)
            .setTimeoutAfter(UNDO_VISIBLE_MS)
        if (bisaDibatalkan) {
            builder.addAction(0, "Batalkan", pendingIntent(context, ACTION_BATALKAN, p))
        }
        // Salah pilih sendiri/berjamaah: ketuk untuk menggantinya di kartu (atau menautkan akun).
        if (cara != null || belumTerkirim) {
            builder.setContentIntent(
                PendingIntent.getActivity(
                    context, p.notificationId,
                    Intent(context, com.islami.Aha.MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
        }
        // Id yang sama: notifikasi pengingat berubah menjadi konfirmasi.
        nm.notify(p.notificationId, builder.build())
    }

    private fun jadwalkanUlang(context: Context, p: Payload): String {
        val trigger = System.currentTimeMillis() + SNOOZE_MINUTES * 60_000L
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = snoozeIntent(context, p)
        val bisaTepat = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
        runCatching {
            if (bisaTepat) alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
            else alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
        }.onFailure {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
        }
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = trigger }
        return String.format(
            Locale.ROOT, "%02d.%02d",
            cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE)
        )
    }

    private fun jam(ms: Long): String {
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = ms }
        return String.format(Locale.ROOT, "%02d.%02d", cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE))
    }

    private fun batalkanPengingatUlang(context: Context, p: Payload) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(snoozeIntent(context, p))
    }

    private fun toast(context: Context, pesan: String) {
        runCatching { Toast.makeText(context.applicationContext, pesan, Toast.LENGTH_SHORT).show() }
    }
}

/**
 * Penanda lokal "tertinggal" dari tombol notifikasi, hanya untuk tampilan widget hari ini.
 * Data penelitiannya ditulis terpisah lewat DefaultHabitCompletionRepository.markTertinggal.
 */
object TertinggalStore {
    private const val PREFS = "tertinggal_hari_ini"

    private fun kunci(habitDbId: Int) = "${DateUtils.getTodayKey()}|$habitDbId"

    fun tandai(context: Context, habitDbId: Int) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val hariIni = DateUtils.getTodayKey()
        val sisa = p.getStringSet("daftar", emptySet()).orEmpty().filter { it.startsWith("$hariIni|") }.toMutableSet()
        sisa += kunci(habitDbId)
        p.edit().putStringSet("daftar", sisa).apply()
    }

    fun hapus(context: Context, habitDbId: Int) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val sisa = p.getStringSet("daftar", emptySet()).orEmpty() - kunci(habitDbId)
        p.edit().putStringSet("daftar", sisa).apply()
    }

    fun hariIni(context: Context): Set<Int> {
        val awalan = "${DateUtils.getTodayKey()}|"
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet("daftar", emptySet()).orEmpty()
            .filter { it.startsWith(awalan) }
            .mapNotNull { it.removePrefix(awalan).toIntOrNull() }
            .toSet()
    }
}
