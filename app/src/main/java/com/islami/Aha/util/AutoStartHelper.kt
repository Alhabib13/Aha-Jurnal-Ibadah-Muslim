package com.islami.Aha.util

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.util.Log

/**
 * Layar Autostart / mulai otomatis bawaan pabrik. Tidak ada API resminya: nama komponennya dikumpulkan
 * per keluarga merek dan bisa berubah di versi sistem berikutnya. Yang tidak ada di HP dilewati
 * (langkahnya disembunyikan, lihat [PanduanPengingat]).
 */
object AutoStartHelper {

    private const val TAG = "AutoStartHelper"

    /** Satu layar Autostart pabrikan. Paketnya harus terdaftar di `<queries>` AndroidManifest. */
    data class Kandidat(val paket: String, val kelas: String)

    const val PAKET_SECURITY_CENTER_MIUI = "com.miui.securitycenter"

    private val XIAOMI = listOf(
        Kandidat(PAKET_SECURITY_CENTER_MIUI, "com.miui.permcenter.autostart.AutoStartManagementActivity")
    )
    /** ColorOS / realme UI / OxygenOS. Versi baru menaruhnya di Info aplikasi › Penggunaan baterai. */
    private val OPLUS = listOf(
        Kandidat("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
        Kandidat("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
        Kandidat("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
        Kandidat("com.oplus.battery", "com.oplus.startupapp.view.StartupAppListActivity"),
        Kandidat("com.oneplus.security", "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity")
    )
    private val VIVO = listOf(
        Kandidat("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
        Kandidat("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
        Kandidat("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.PurviewTabActivity")
    )
    private val HUAWEI = listOf(
        Kandidat("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
        Kandidat("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity")
    )
    private val HONOR = listOf(
        Kandidat("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity")
    ) + HUAWEI
    private val TRANSSION = listOf(
        Kandidat("com.transsion.phonemaster", "com.cyin.himgr.autostart.AutoStartActivity"),
        Kandidat("com.transsion.phonemaster", "com.cyin.himgr.widget.activity.MainSettingLaunchActivity")
    )

    /** Kunci = merek di [PanduanPengingat.MEREK_AUTOSTART]. */
    val KANDIDAT: Map<String, List<Kandidat>> = mapOf(
        "xiaomi" to XIAOMI, "redmi" to XIAOMI, "poco" to XIAOMI,
        "oppo" to OPLUS, "realme" to OPLUS, "oneplus" to OPLUS,
        "vivo" to VIVO, "iqoo" to VIVO,
        "huawei" to HUAWEI, "honor" to HONOR,
        "infinix" to TRANSSION, "tecno" to TRANSSION
    )

    private fun kandidatHpIni(): List<Kandidat> = PanduanPengingat.merekHpIni().flatMap { KANDIDAT[it].orEmpty() }.distinct()

    private fun ada(context: Context, k: Kandidat): Boolean =
        runCatching { context.packageManager.getActivityInfo(ComponentName(k.paket, k.kelas), 0) }.isSuccess

    /** Paket terpasang (paketnya harus terdaftar di `<queries>`). */
    fun paketAda(context: Context, paket: String): Boolean =
        runCatching { context.packageManager.getPackageInfo(paket, 0) }.isSuccess

    /** true bila HP ini punya salah satu layar Autostart mereknya (mis. false di ROM kustom). */
    fun layarAutostartAda(context: Context): Boolean = kandidatHpIni().any { ada(context, it) }

    /** Membuka layar Autostart pabrikan; false bila tidak ada atau tidak boleh dibuka aplikasi lain. */
    fun bukaLayarAutostart(context: Context): Boolean = kandidatHpIni().filter { ada(context, it) }.any { k ->
        runCatching {
            context.startActivity(
                Intent().setComponent(ComponentName(k.paket, k.kelas)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.onFailure { Log.d(TAG, "Layar Autostart tidak bisa dibuka: ${k.kelas}") }.isSuccess
    }

    /** Aplikasi ini dikecualikan dari pengoptimalan baterai Android (Doze). */
    fun isIgnoringBatteryOptimizations(context: Context): Boolean =
        (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(context.packageName)
}
