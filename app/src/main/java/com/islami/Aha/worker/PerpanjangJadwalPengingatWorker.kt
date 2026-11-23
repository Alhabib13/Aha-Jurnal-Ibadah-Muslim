package com.islami.Aha.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.islami.Aha.AhaApplication
import dagger.hilt.android.EntryPointAccessors
import java.util.concurrent.TimeUnit

/**
 * P4 (FCM tahap 1): sekali sehari memperpanjang `users/{uid}/jadwal_pengingat` walau aplikasi tidak dibuka.
 * Sebelumnya jadwal hanya diunggah selagi aplikasi tampil, sehingga setelah sekitar 5-7 hari tanpa membuka
 * aplikasi jadwal di server habis (23 Nov 2026: 28 dari 47 pengguna jadwalnya seluruhnya sudah lewat).
 * Tulisan tetap hemat: [com.islami.Aha.data.notifikasi.JadwalPengingat.perluUnggah] dan hanya entri yang
 * berubah yang ditulis.
 */
class PerpanjangJadwalPengingatWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = runCatching {
        EntryPointAccessors.fromApplication(applicationContext, AhaApplication.AppEntryPoint::class.java)
            .sinkronJadwalPengingat().sinkronkan()
        Result.success()
    }.getOrElse { if (runAttemptCount < 3) Result.retry() else Result.failure() }

    companion object {
        const val NAMA = "perpanjang_jadwal_pengingat"

        fun jadwalkan(context: Context) {
            val req = PeriodicWorkRequestBuilder<PerpanjangJadwalPengingatWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAMA, ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}
