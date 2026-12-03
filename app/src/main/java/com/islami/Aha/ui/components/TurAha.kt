package com.islami.Aha.ui.components

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateRectAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.islami.Aha.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 1.3.1: tur "coach mark" di Beranda. Bagian asli layar disorot satu per satu dengan penjelasan singkat.
 * Tampil sekali (pengguna baru setelah onboarding, pengguna lama setelah update) dan bisa diputar lagi
 * dari Profil › Bantuan. Tidak mengubah data apa pun.
 */
object TurAha {
    const val MODE_CUTI = "mode_cuti"
    const val KATEGORI = "kategori"
    const val KARTU_SHOLAT = "kartu_sholat"
    const val TAMBAH = "tambah"
    const val STATISTIK = "statistik"
    const val NOTIFIKASI = "notifikasi"

    private const val PREFS = "aha_tutorial"
    private const val KEY_DILIHAT = "tur_beranda_v1"

    /** Posisi bagian yang bisa disorot (koordinat root = jendela). */
    internal val sasaran = mutableStateMapOf<String, Rect>()

    /** Daftar Beranda yang bisa digulir agar sasaran terlihat; diisi HomeScreenContent. */
    internal var gulir: (suspend (Float) -> Unit)? = null

    var aktif by mutableStateOf(false)
        private set

    fun mulai() { aktif = true }
    fun selesai() { aktif = false }

    fun perluTampil(context: Context): Boolean =
        !context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_DILIHAT, false)

    fun tandaiDilihat(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_DILIHAT, true).apply()
    }

    /** Urutan langkah dari atas ke bawah layar; Mode Cuti hanya untuk perempuan. */
    fun langkah(perempuan: Boolean): List<LangkahTur> = buildList {
        if (perempuan) add(LangkahTur(MODE_CUTI, R.string.tur_mode_cuti_judul, R.string.tur_mode_cuti_isi))
        add(LangkahTur(KATEGORI, R.string.tur_kategori_judul, R.string.tur_kategori_isi))
        add(LangkahTur(KARTU_SHOLAT, R.string.tur_kartu_judul, R.string.tur_kartu_isi))
        add(LangkahTur(TAMBAH, R.string.tur_tambah_judul, R.string.tur_tambah_isi))
        add(LangkahTur(STATISTIK, R.string.tur_statistik_judul, R.string.tur_statistik_isi))
        add(LangkahTur(NOTIFIKASI, R.string.tur_notifikasi_judul, R.string.tur_notifikasi_isi))
    }
}

data class LangkahTur(val sasaran: String, @StringRes val judul: Int, @StringRes val isi: Int)

/** Tandai bagian layar yang bisa disorot tur. */
fun Modifier.sasaranTur(kunci: String): Modifier = composed {
    DisposableEffect(kunci) { onDispose { TurAha.sasaran.remove(kunci) } }
    onGloballyPositioned { koordinat ->
        val r = koordinat.boundsInRoot()
        if (TurAha.sasaran[kunci] != r) TurAha.sasaran[kunci] = r
    }
}

/** Lapisan tur, diletakkan di atas seluruh layar (termasuk bilah bawah). */
@Composable
fun LapisanTur(perempuan: Boolean) {
    val daftar = remember(perempuan) { TurAha.langkah(perempuan) }
    var ke by remember { mutableIntStateOf(0) }
    var siap by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val selesai: () -> Unit = {
        // Kembali ke atas Beranda dulu, baru lapisan ditutup.
        scope.launch {
            runCatching { TurAha.gulir?.invoke(-100_000f) }
            TurAha.selesai()
        }
    }
    BackHandler(onBack = selesai)

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            // Menahan sentuhan ke layar di bawahnya selama tur.
            .pointerInput(Unit) { detectTapGestures { } }
    ) {
        val tinggiLayar = with(density) { maxHeight.toPx() }
        // Sasaran cukup berada di bawah bilah status (Mode Cuti ada di paling atas daftar).
        val batasAtas = WindowInsets.statusBars.getTop(density).toFloat()
        val batasBawah = with(density) { 140.dp.toPx() }
        val langkah = daftar.getOrNull(ke)

        // Bawa sasaran ke layar (gulir daftar Beranda), lalu sorot. Sasaran yang tidak ada dilewati.
        LaunchedEffect(ke) {
            siap = false
            val l = daftar.getOrNull(ke) ?: run { selesai(); return@LaunchedEffect }
            var tunggu = 0
            while (TurAha.gulir == null && tunggu < 30) { delay(100); tunggu++ }
            if (ke == 0) TurAha.gulir?.invoke(-100_000f)
            delay(250)
            repeat(10) {
                val r = TurAha.sasaran[l.sasaran]
                val diBilahBawah = l.sasaran in setOf(TurAha.TAMBAH, TurAha.STATISTIK, TurAha.NOTIFIKASI)
                if (r != null && (diBilahBawah || (r.top >= batasAtas && r.bottom <= tinggiLayar - batasBawah))) {
                    siap = true
                    return@LaunchedEffect
                }
                val g = TurAha.gulir ?: return@repeat
                val geser = when {
                    r == null && l.sasaran == TurAha.MODE_CUTI -> -100_000f
                    r == null -> tinggiLayar * 0.4f
                    else -> r.top - tinggiLayar * 0.3f
                }
                g(geser)
                delay(120)
            }
            if (TurAha.sasaran[l.sasaran] != null) siap = true else ke++
        }

        val sasaranRect = langkah?.let { TurAha.sasaran[it.sasaran] }
        val jarak = with(density) { 8.dp.toPx() }
        val sorot = sasaranRect?.let { Rect(it.left - jarak, it.top - jarak, it.right + jarak, it.bottom + jarak) }
        val sorotAnim by animateRectAsState(sorot ?: Rect(Offset(maxWidth.value, 0f), Size.Zero), label = "sorot")
        val warnaGaris = MaterialTheme.colorScheme.primary

        Canvas(
            Modifier
                .fillMaxSize()
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        ) {
            drawRect(Color.Black.copy(alpha = 0.74f))
            if (siap && sorot != null) {
                val radius = CornerRadius(18.dp.toPx())
                drawRoundRect(Color.Black, sorotAnim.topLeft, sorotAnim.size, radius, blendMode = BlendMode.Clear)
                drawRoundRect(warnaGaris, sorotAnim.topLeft, sorotAnim.size, radius, style = Stroke(2.dp.toPx()))
            }
        }

        if (langkah != null && siap && sorot != null) {
            var tinggiKartu by remember(ke) { mutableIntStateOf(0) }
            val celah = with(density) { 14.dp.toPx() }
            val diBawah = sorot.center.y < tinggiLayar * 0.5f
            val y = if (diBawah) sorot.bottom + celah else sorot.top - celah - tinggiKartu
            KartuTur(
                langkah = langkah,
                nomor = ke + 1,
                jumlah = daftar.size,
                terakhir = ke == daftar.lastIndex,
                onLanjut = { if (ke == daftar.lastIndex) selesai() else ke++ },
                onLewati = selesai,
                modifier = Modifier
                    .offset { IntOffset(0, y.coerceIn(0f, (tinggiLayar - tinggiKartu).coerceAtLeast(0f)).roundToInt()) }
                    .onSizeChanged { tinggiKartu = it.height }
                    // Disembunyikan sampai tingginya terukur (posisi di atas sasaran butuh tingginya).
                    .graphicsLayer { alpha = if (tinggiKartu > 0) 1f else 0f }
            )
        }
    }
}

@Composable
private fun KartuTur(
    langkah: LangkahTur,
    nomor: Int,
    jumlah: Int,
    terakhir: Boolean,
    onLanjut: () -> Unit,
    onLewati: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier
            .padding(horizontal = 20.dp)
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(22.dp))
            .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            stringResource(R.string.tur_penanda, nomor, jumlah), fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp, color = MaterialTheme.colorScheme.primary
        )
        Text(stringResource(langkah.judul), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        Text(
            stringResource(langkah.isi), fontSize = 14.sp, lineHeight = 20.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            if (!terakhir) {
                TextButton(onClick = onLewati) {
                    Text(stringResource(R.string.tur_lewati), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.weight(1f))
            Button(onClick = onLanjut, shape = RoundedCornerShape(20.dp)) {
                Text(
                    stringResource(if (terakhir) R.string.tur_selesai else R.string.tur_lanjut),
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
