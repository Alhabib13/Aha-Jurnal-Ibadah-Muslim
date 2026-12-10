package com.islami.Aha.ui.home

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.rounded.EditCalendar
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.islami.Aha.ui.theme.Emerald
import com.islami.Aha.ui.theme.Gold
import com.islami.Aha.ui.widget.AhaWidgetReceiver
import java.time.LocalDate

/**
 * 1.3.2: pengingat lembut di Beranda tanpa notifikasi (tetap bekerja walaupun izin notifikasi dimatikan).
 * Semuanya ikut aturan "paling banyak satu banner" (BannerBeranda) dan bisa ditutup.
 *  - "Kemarin belum tercatat": hanya untuk hari kemarin, hanya bila pengguna pernah mencatat sebelumnya dan
 *    kemarin bukan hari Mode Cuti. Tombolnya membuka Catat susulan di Statistik untuk tanggal kemarin.
 *  (Ringkasan mingguan sudah ada sejak 1.3.0: KartuRingkasanMinggu di daftar sholat.)
 *  - Pasang widget: ditawarkan di banner izin notifikasi; widget tetap tampil walaupun notifikasi mati.
 *  - Pop-up "Lengkapi data penelitian": yang sudah 3 kali menolak mendapat satu kesempatan lagi setelah 1.3.2.
 */
object PengingatCatat {
    const val KEY_KEMARIN_DITUTUP = "kemarin_belum_tercatat_ditutup"
    const val KEY_POPUP_DATA_PUTARAN_132 = "popup_data_penelitian_putaran_1_3_2"

    fun kemarinPerluDiingatkan(
        hariIni: LocalDate,
        tanggalTercatat: Collection<String>,
        tanggalCuti: Set<String>,
        ditutupUntuk: String?
    ): String? {
        val kemarin = hariIni.minusDays(1).toString()
        if (kemarin in tanggalTercatat || kemarin in tanggalCuti || ditutupUntuk == kemarin) return null
        // Pengguna baru (belum pernah mencatat sebelum kemarin) tidak diingatkan.
        return kemarin.takeIf { tanggalTercatat.any { it < kemarin } }
    }

    /** Ide 4: jumlah tampil pop-up data setelah pembaruan 1.3.2 (yang sudah habis jatahnya dapat satu lagi). */
    fun jumlahPopUpPutaranBaru(jumlah: Int, maks: Int): Int = if (jumlah >= maks) maks - 1 else jumlah

    /** Launcher bisa memasang widget langsung dari aplikasi dan widget Aha belum terpasang. */
    fun widgetBisaDitawarkan(context: Context): Boolean = runCatching {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return@runCatching false
        val m = AppWidgetManager.getInstance(context)
        m.isRequestPinAppWidgetSupported &&
            m.getAppWidgetIds(ComponentName(context, AhaWidgetReceiver::class.java)).isEmpty()
    }.getOrDefault(false)

    fun mintaPasangWidget(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        runCatching {
            AppWidgetManager.getInstance(context)
                .requestPinAppWidget(ComponentName(context, AhaWidgetReceiver::class.java), null, null)
        }
    }
}

@Composable
private fun KartuPengingat(
    ikon: ImageVector,
    judul: String,
    isi: String,
    tombol: String?,
    onTombol: () -> Unit,
    tombolKedua: String?,
    onTombolKedua: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Column(modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(ikon, contentDescription = null, tint = Gold, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text(judul, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(isi, fontSize = 12.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (tombolKedua != null) TextButton(onClick = onTombolKedua) {
                    Text(tombolKedua, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (tombol != null) TextButton(onClick = onTombol) {
                    Text(tombol, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Emerald)
                }
            }
        }
    }
}

@Composable
fun KemarinBelumTercatatBanner(onCatat: () -> Unit, onTutup: () -> Unit) = KartuPengingat(
    ikon = Icons.Rounded.EditCalendar,
    judul = "Kemarin belum tercatat",
    isi = "Kalau sempat ibadah kemarin, catat sekarang, termasuk yang tertinggal. Catatan yang jujur lebih berharga daripada yang sempurna.",
    tombol = "Catat kemarin", onTombol = onCatat,
    tombolKedua = "Tutup", onTombolKedua = onTutup
)

@Composable
fun IzinNotifikasiBanner(teks: String, tombolIzin: String, onIzinkan: () -> Unit, onPasangWidget: (() -> Unit)?) = KartuPengingat(
    ikon = Icons.Filled.Notifications,
    judul = "Notifikasi Aha mati",
    isi = if (onPasangWidget != null) "$teks Atau pasang widget Aha di layar utama: tetap terlihat walaupun notifikasi mati." else teks,
    tombol = tombolIzin, onTombol = onIzinkan,
    tombolKedua = if (onPasangWidget != null) "Pasang widget" else null, onTombolKedua = { onPasangWidget?.invoke() }
)
