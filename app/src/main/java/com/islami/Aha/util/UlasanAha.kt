package com.islami.Aha.util

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.google.android.play.core.review.ReviewManagerFactory

/**
 * 1.3.1: ajakan ulasan Google Play (In-App Review resmi). Aturan Google: tidak boleh mengarahkan ke
 * bintang tertentu dan tidak boleh menyaring dulu ("Suka Aha?"), jadi jendela resmi langsung dibuka
 * sekali saja, setelah pengguna cukup lama memakai Aha dan baru saja mencentang ibadah.
 * Google sendiri bisa memutuskan tidak menampilkannya (kuota), dan itu tidak apa-apa.
 */
object UlasanAha {
    private const val PREFS = "aha_ulasan"
    private const val KEY_DIMINTA = "diminta_ms"

    /** Minimal hari berbeda yang punya catatan ibadah sebelum ajakan muncul. */
    const val HARI_AKTIF_MIN = 5

    /** Jendela baca hari aktif (hari ke belakang). */
    const val JENDELA_HARI = 60L

    fun sudahDiminta(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_DIMINTA, 0L) > 0L

    fun tandaiDiminta(context: Context, nowMs: Long = System.currentTimeMillis()) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(KEY_DIMINTA, nowMs).apply()
    }

    /** Aturan murni: belum pernah diminta dan sudah aktif cukup hari. */
    fun perluMinta(sudahDiminta: Boolean, hariAktif: Int): Boolean = !sudahDiminta && hariAktif >= HARI_AKTIF_MIN

    /** Jendela ulasan di dalam aplikasi; kegagalan diabaikan (tidak ada Play Store, kuota, dsb.). */
    fun luncurkan(activity: Activity) {
        val manager = ReviewManagerFactory.create(activity)
        runCatching {
            manager.requestReviewFlow().addOnCompleteListener { tugas ->
                if (tugas.isSuccessful && !activity.isFinishing) {
                    runCatching { manager.launchReviewFlow(activity, tugas.result) }
                }
            }
        }
    }

    /** Dari Profil (atas kemauan pengguna): buka halaman Aha di Play Store. */
    fun bukaDiPlayStore(context: Context) {
        val pkg = context.packageName
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(market)
        } catch (_: ActivityNotFoundException) {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }
}
