package com.islami.Aha.util

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * Panduan "Agar pengingat tidak terlewat" untuk HP yang manajemen baterainya agresif: nyalakan Autostart
 * dan bebaskan Aha dari penghemat baterai. Tanpa ini, setelah aplikasi diusap dari daftar terbaru, alarm
 * lokal bisa tidak berbunyi dan pesan FCM tidak dikirim ke aplikasi yang dihentikan.
 *
 * - Merek di [MEREK_AUTOSTART]: langkah Autostart (hanya bila layarnya ada di HP itu) + baterai.
 * - Samsung: langkah baterai saja. Merek lain (Pixel dkk.): tanpa panduan.
 *
 * Hanya urusan perangkat: tanda "sudah ditampilkan" disimpan di SharedPreferences, tidak pernah
 * dikirim ke Firestore.
 */
object PanduanPengingat {
    const val KEY_DITAMPILKAN = "panduan_autostart_ditampilkan"

    val MEREK_AUTOSTART = setOf(
        "xiaomi", "redmi", "poco", "oppo", "realme", "vivo", "iqoo", "huawei", "honor", "oneplus", "infinix", "tecno"
    )
    val MEREK_BATERAI = setOf("samsung")

    enum class Langkah { AUTOSTART, BATERAI }

    /** Merek yang dikenal dari pabrikan / merek HP: kata pertamanya ("INFINIX MOBILITY LIMITED" -> infinix). */
    fun merek(manufaktur: String?, merek: String?): List<String> =
        listOfNotNull(manufaktur, merek)
            .map { it.trim().lowercase().substringBefore(' ') }
            .filter { it in MEREK_AUTOSTART || it in MEREK_BATERAI }
            .distinct()

    fun merekHpIni(): List<String> = merek(Build.MANUFACTURER, Build.BRAND)

    /** Langkah untuk HP dengan merek ini; [layarAutostartAda] = layar Autostart mereknya ada di HP. */
    fun langkahUntuk(manufaktur: String?, merek: String?, layarAutostartAda: Boolean): List<Langkah> {
        val dikenal = merek(manufaktur, merek)
        return when {
            dikenal.isEmpty() -> emptyList()
            layarAutostartAda && dikenal.any { it in MEREK_AUTOSTART } -> listOf(Langkah.AUTOSTART, Langkah.BATERAI)
            else -> listOf(Langkah.BATERAI)
        }
    }

    fun langkah(context: Context): List<Langkah> =
        langkahUntuk(Build.MANUFACTURER, Build.BRAND, AutoStartHelper.layarAutostartAda(context))

    /** HP ini punya panduan (baris di Pengaturan tampil). */
    fun berlaku(): Boolean = merekHpIni().isNotEmpty()

    fun sudahDitampilkan(prefs: SharedPreferences): Boolean = prefs.getBoolean(KEY_DITAMPILKAN, false)

    fun tandaiDitampilkan(prefs: SharedPreferences) {
        prefs.edit().putBoolean(KEY_DITAMPILKAN, true).apply()
    }

    /** Halaman dilewati bila semua langkah TERBACA aktif dari sistem ("sudah dibuka" saja tidak cukup). */
    fun semuaTerbacaAktif(status: List<Status>): Boolean = status.all { it == Status.AKTIF }

    fun status(context: Context, langkah: Langkah): Status = when (langkah) {
        Langkah.AUTOSTART -> statusAutostart(context)
        Langkah.BATERAI -> statusBaterai(context)
    }

    /** Onboarding menampilkan panduan sekali, hanya di HP yang membutuhkannya dan belum beres. */
    fun perluDitampilkan(context: Context, prefs: SharedPreferences): Boolean =
        !sudahDitampilkan(prefs) && !semuaTerbacaAktif(langkah(context).map { status(context, it) })

    /**
     * Letak pengaturan baterai per aplikasi, sesuai keluarga merek. [pengelolaPabrikAda] = false (mis. Xiaomi
     * dengan ROM kustom tanpa Security Center): menu khas MIUI tidak ada, jadi pakai teks umum Android.
     */
    fun petunjukBaterai(
        manufaktur: String? = Build.MANUFACTURER,
        merek: String? = Build.BRAND,
        pengelolaPabrikAda: Boolean = true
    ): String {
        val m = listOfNotNull(manufaktur, merek).joinToString(" ").lowercase()
        return when {
            !pengelolaPabrikAda -> TEKS_BATERAI_UMUM
            listOf("xiaomi", "redmi", "poco").any { it in m } -> "Pilih Penghemat baterai › Tanpa pembatasan."
            listOf("oppo", "realme", "oneplus").any { it in m } ->
                "Pilih Penggunaan baterai › izinkan aktivitas latar belakang dan mulai otomatis."
            listOf("vivo", "iqoo").any { it in m } -> "Pilih Baterai › izinkan penggunaan daya tinggi di latar belakang."
            listOf("huawei", "honor").any { it in m } -> "Pilih Peluncuran aplikasi › atur manual, nyalakan semua."
            "samsung" in m -> "Pilih Baterai › Tidak dibatasi."
            else -> TEKS_BATERAI_UMUM
        }
    }

    const val TEKS_BATERAI_UMUM = "Pilih Baterai › Tanpa pembatasan."

    /** Xiaomi/Redmi/POCO: Security Center (pengelola baterai MIUI/HyperOS) terpasang. Merek lain: true. */
    fun pengelolaPabrikAda(context: Context): Boolean =
        !keluargaXiaomi(Build.MANUFACTURER, Build.BRAND) || AutoStartHelper.paketAda(context, AutoStartHelper.PAKET_SECURITY_CENTER_MIUI)

    /** Halaman Info aplikasi Aha (memuat pengaturan baterai per aplikasi di semua merek). */
    fun bukaPengaturanBaterai(context: Context): Boolean = runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }.isSuccess

    enum class HasilBuka { LAYAR_KHUSUS, INFO_APLIKASI, GAGAL }

    /** Layar Autostart pabrikan; tidak bisa dibuka -> Info aplikasi; itu pun gagal -> petunjuk tertulis. */
    fun bukaAutostart(context: Context): HasilBuka = when {
        AutoStartHelper.bukaLayarAutostart(context) -> HasilBuka.LAYAR_KHUSUS
        bukaPengaturanBaterai(context) -> HasilBuka.INFO_APLIKASI
        else -> HasilBuka.GAGAL
    }

    // ---------- status pengaturan (supaya layar panduan menampilkan centang bila sudah aktif) ----------

    /** AKTIF/BELUM = terbaca dari sistem; TIDAK_DIKETAHUI = HP tidak menyediakan cara membacanya. */
    enum class Status { AKTIF, BELUM, TIDAK_DIKETAHUI }

    // Bukan "panduan_autostart_dibuka": tanda lama itu tersimpan juga saat layarnya gagal dibuka.
    const val KEY_AUTOSTART_DIBUKA = "panduan_autostart_terbuka"
    const val KEY_BATERAI_DIBUKA = "panduan_baterai_dibuka"

    /** Pengecualian penghemat baterai Android (MIUI "Tanpa pembatasan" juga mencatatnya di sini). */
    fun statusBaterai(context: Context): Status =
        if (AutoStartHelper.isIgnoringBatteryOptimizations(context)) Status.AKTIF else Status.BELUM

    /**
     * Autostart hanya bisa dibaca di MIUI/HyperOS (op 10008 "mulai otomatis"). Merek lain tidak
     * menyediakannya: TIDAK_DIKETAHUI, layar menampilkan "sudah dibuka" berdasar tanda di HP.
     */
    fun statusAutostart(context: Context): Status {
        if (!keluargaXiaomi(Build.MANUFACTURER, Build.BRAND)) return Status.TIDAK_DIKETAHUI
        val mode = runCatching {
            val ops = context.getSystemService(android.app.AppOpsManager::class.java)
            val cek = android.app.AppOpsManager::class.java.getMethod(
                "checkOpNoThrow", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, String::class.java
            )
            cek.invoke(ops, OP_AUTOSTART_MIUI, android.os.Process.myUid(), context.packageName) as Int
        }.getOrNull()
        return statusDariModeMiui(mode)
    }

    private const val OP_AUTOSTART_MIUI = 10008

    internal fun keluargaXiaomi(manufaktur: String?, merek: String?): Boolean =
        listOfNotNull(manufaktur, merek).any { it.trim().lowercase() in setOf("xiaomi", "redmi", "poco") }

    /** Mode AppOps MIUI: 0 = diizinkan, 1 = ditolak; lainnya / gagal dibaca = tidak diketahui. */
    internal fun statusDariModeMiui(mode: Int?): Status = when (mode) {
        android.app.AppOpsManager.MODE_ALLOWED -> Status.AKTIF
        android.app.AppOpsManager.MODE_IGNORED -> Status.BELUM
        else -> Status.TIDAK_DIKETAHUI
    }

    /** Langkah dianggap beres: terbaca aktif, atau tak terbaca tapi sudah pernah dibuka. */
    fun beres(status: Status, dibuka: Boolean): Boolean =
        status == Status.AKTIF || (status == Status.TIDAK_DIKETAHUI && dibuka)

    /** Keterangan di bawah judul langkah. */
    fun keteranganStatus(status: Status, dibuka: Boolean): String = when {
        status == Status.AKTIF -> "Sudah aktif"
        status == Status.BELUM && dibuka -> "Belum aktif · ketuk untuk membuka lagi"
        status == Status.BELUM -> "Belum aktif · ketuk untuk membuka"
        dibuka -> "Sudah dibuka · pastikan Islamic Tracker sudah dinyalakan"
        else -> "Ketuk untuk membuka"
    }

    fun tandaiDibuka(prefs: SharedPreferences, key: String) {
        prefs.edit().putBoolean(key, true).apply()
    }
}
