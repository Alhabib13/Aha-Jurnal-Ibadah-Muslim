package com.islami.Aha.ui.onboarding

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.islami.Aha.ui.theme.GoldMuted
import com.islami.Aha.ui.theme.GradientEnd
import com.islami.Aha.ui.theme.GradientStart
import kotlinx.coroutines.launch

/** 1.3.1: tutorial cara memakai Aha, tampil sekali di Beranda dan bisa dibuka lagi dari Profil. */
object TutorialAha {
    private const val PREFS = "aha_tutorial"
    private const val KEY_DILIHAT = "dilihat_v1"

    fun perluTampil(context: Context): Boolean =
        !context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_DILIHAT, false)

    fun tandaiDilihat(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_DILIHAT, true).apply()
    }

    /** Halaman tutorial; Mode Cuti hanya untuk perempuan. */
    fun halaman(perempuan: Boolean): List<HalamanTutorial> = buildList {
        add(
            HalamanTutorial(
                Icons.Rounded.CheckCircle, "Centang setelah sholat",
                "Ketuk kartu sholat di Beranda setelah kamu sholat, lalu pilih Sendiri atau Berjamaah. " +
                    "Kartu terbuka saat waktunya masuk."
            )
        )
        add(
            HalamanTutorial(
                Icons.Rounded.EventBusy, "Tertinggal? Tandai saja",
                "Tekan \"Tandai tertinggal\" dan pilih alasannya. Tidak ada skor atau hukuman. " +
                    "Catatan yang jujur membantumu melihat pola kebiasaan."
            )
        )
        add(
            HalamanTutorial(
                Icons.Rounded.NotificationsActive, "Pengingat yang tenang",
                "Saat adzan, Aha mengingatkan. Sekitar 25 menit kemudian Aha bertanya \"Sudah sholat?\" " +
                    "tanpa suara. Jawab langsung dari notifikasi, tanpa membuka aplikasi."
            )
        )
        if (perempuan) add(
            HalamanTutorial(
                Icons.Rounded.WaterDrop, "Mode Cuti",
                "Saat haid atau nifas, nyalakan Mode Cuti di Beranda. Sholat dicatat udzur, " +
                    "tidak terhitung tertinggal, dan pengingat sholat berhenti sementara."
            )
        )
        add(
            HalamanTutorial(
                Icons.Rounded.Spa, "Dzikir, puasa, dan tilawah",
                "Pilih kategori di atas daftar untuk mencatat dzikir, puasa, dan bacaan Al-Qur'an. " +
                    "Tambah ibadah lain lewat tombol +."
            )
        )
        add(
            HalamanTutorial(
                Icons.Rounded.Insights, "Lihat perkembanganmu",
                "Kartu \"Minggu ini\" dan halaman Statistik menunjukkan kebiasaanmu dari minggu ke minggu. " +
                    "Pelan-pelan, yang penting konsisten."
            )
        )
    }
}

data class HalamanTutorial(val ikon: ImageVector, val judul: String, val isi: String)

/** Isi layar tutorial (di dalam LayarPenuh). [onSelesai] dipanggil dari "Mulai" maupun "Lewati". */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ColumnScope.TutorialLayar(perempuan: Boolean, onSelesai: () -> Unit) {
    val halaman = remember(perempuan) { TutorialAha.halaman(perempuan) }
    val pager = rememberPagerState { halaman.size }
    val scope = rememberCoroutineScope()
    val terakhir = pager.currentPage == halaman.lastIndex

    HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth()) { i ->
        HalamanTutorialIsi(halaman[i], ke = i + 1, dari = halaman.size)
    }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.Center
    ) {
        repeat(halaman.size) { i ->
            val aktif = i == pager.currentPage
            val lebar by animateDpAsState(if (aktif) 22.dp else 8.dp, label = "titik")
            val warna by animateColorAsState(
                if (aktif) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                label = "warnaTitik"
            )
            Box(
                Modifier
                    .padding(horizontal = 4.dp)
                    .height(8.dp)
                    .width(lebar)
                    .clip(RoundedCornerShape(50))
                    .background(warna)
            )
        }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Button(
            onClick = { if (terakhir) onSelesai() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier.fillMaxWidth().height(56.dp)
        ) { Text(if (terakhir) "Mulai pakai Aha" else "Lanjut", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
        if (terakhir) {
            Spacer(Modifier.height(48.dp))
        } else {
            TextButton(onClick = onSelesai, modifier = Modifier.height(48.dp)) {
                Text("Lewati", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun HalamanTutorialIsi(h: HalamanTutorial, ke: Int, dari: Int) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier
                .size(168.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(GradientStart, GradientEnd))),
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier
                    .size(108.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(h.ikon, contentDescription = null, tint = GoldMuted, modifier = Modifier.size(56.dp))
            }
        }
        Spacer(Modifier.height(36.dp))
        Text(
            "CARA MEMAKAI AHA · $ke/$dari", fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.8.sp, color = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(10.dp))
        Text(
            h.judul, fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(12.dp))
        Text(
            h.isi, fontSize = 15.sp, lineHeight = 23.sp, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
