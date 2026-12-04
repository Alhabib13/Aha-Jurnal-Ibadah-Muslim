package com.islami.Aha.ui.components

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateRectAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.islami.Aha.R
import com.islami.Aha.ui.theme.GradientEnd
import com.islami.Aha.ui.theme.GradientStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 1.3.1: tur "coach mark" di Beranda. Dibuka dengan sapaan, lalu bagian asli layar disorot satu per satu
 * (dengan panah ke bagian itu), dan ditutup dengan pesan singkat. Tampil sekali (pengguna baru setelah
 * onboarding, pengguna lama setelah update) dan bisa diputar lagi dari Profil › Bantuan.
 * Tidak mengubah data apa pun.
 */
object TurAha {
    const val JADWAL = "jadwal"
    const val MODE_CUTI = "mode_cuti"
    const val KATEGORI = "kategori"
    const val KARTU_SHOLAT = "kartu_sholat"
    const val TERTINGGAL = "tertinggal"
    const val LONCENG = "lonceng"
    const val TAMBAH = "tambah"
    const val STATISTIK = "statistik"
    const val NOTIFIKASI = "notifikasi"

    /** Sasaran di bilah bawah: selalu terlihat, tidak perlu menggulir. */
    internal val BILAH_BAWAH = setOf(TAMBAH, STATISTIK, NOTIFIKASI)
    /** Sasaran di kepala Beranda: gulir ke paling atas. */
    internal val KEPALA = setOf(JADWAL, MODE_CUTI)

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

    /**
     * Urutan langkah dari atas ke bawah layar. Mode Cuti hanya untuk perempuan. Langkah dengan [LangkahTur.induk]
     * dilewati bila bagiannya tidak ada di kartu itu (mis. "Tandai tertinggal" sebelum waktunya masuk).
     */
    fun langkah(perempuan: Boolean): List<LangkahTur> = buildList {
        add(LangkahTur(null, R.string.tur_pembuka_judul, R.string.tur_pembuka_isi))
        add(LangkahTur(JADWAL, R.string.tur_jadwal_judul, R.string.tur_jadwal_isi))
        if (perempuan) add(LangkahTur(MODE_CUTI, R.string.tur_mode_cuti_judul, R.string.tur_mode_cuti_isi))
        add(LangkahTur(KATEGORI, R.string.tur_kategori_judul, R.string.tur_kategori_isi))
        add(LangkahTur(KARTU_SHOLAT, R.string.tur_kartu_judul, R.string.tur_kartu_isi))
        add(LangkahTur(TERTINGGAL, R.string.tur_tertinggal_judul, R.string.tur_tertinggal_isi, induk = KARTU_SHOLAT))
        add(LangkahTur(LONCENG, R.string.tur_lonceng_judul, R.string.tur_lonceng_isi, induk = KARTU_SHOLAT))
        add(LangkahTur(TAMBAH, R.string.tur_tambah_judul, R.string.tur_tambah_isi))
        add(LangkahTur(STATISTIK, R.string.tur_statistik_judul, R.string.tur_statistik_isi))
        add(LangkahTur(NOTIFIKASI, R.string.tur_notifikasi_judul, R.string.tur_notifikasi_isi))
        add(LangkahTur(null, R.string.tur_penutup_judul, R.string.tur_penutup_isi))
    }
}

/** [sasaran] null = kartu di tengah layar tanpa sorotan (pembuka/penutup). */
data class LangkahTur(
    val sasaran: String?,
    @StringRes val judul: Int,
    @StringRes val isi: Int,
    val induk: String? = null
)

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
    // Arah terakhir (1 maju, -1 kembali): langkah yang bagiannya tidak ada dilewati ke arah yang sama.
    var arah by remember { mutableIntStateOf(1) }
    var siap by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val selesai: () -> Unit = {
        // Kembali ke atas Beranda dulu, baru lapisan ditutup.
        scope.launch {
            runCatching { TurAha.gulir?.invoke(-100_000f) }
            TurAha.selesai()
        }
    }
    val maju: () -> Unit = {
        arah = 1
        if (ke >= daftar.lastIndex) selesai() else ke += 1
    }
    val mundur: () -> Unit = {
        arah = -1
        if (ke > 0) ke -= 1
    }
    BackHandler { if (ke > 0) mundur() else selesai() }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            // Menahan sentuhan ke layar di bawahnya selama tur.
            .pointerInput(Unit) { detectTapGestures { } }
    ) {
        val tinggiLayar = with(density) { maxHeight.toPx() }
        val lebarLayar = with(density) { maxWidth.toPx() }
        // Sasaran cukup berada di bawah bilah status (Mode Cuti ada di paling atas daftar).
        val batasAtas = WindowInsets.statusBars.getTop(density).toFloat()
        val batasBawah = with(density) { 140.dp.toPx() }
        val langkah = daftar.getOrNull(ke)

        // Bawa sasaran ke layar (gulir daftar Beranda), lalu sorot. Sasaran yang tidak ada dilewati.
        LaunchedEffect(ke) {
            siap = false
            val l = daftar.getOrNull(ke) ?: run { selesai(); return@LaunchedEffect }
            val kunci = l.sasaran
            if (kunci == null) {
                if (ke == 0) {
                    var tunggu = 0
                    while (TurAha.gulir == null && tunggu < 30) { delay(100); tunggu++ }
                    TurAha.gulir?.invoke(-100_000f)
                }
                siap = true
                return@LaunchedEffect
            }
            var tunggu = 0
            while (TurAha.gulir == null && tunggu < 30) { delay(100); tunggu++ }
            delay(200)
            // Bagian kecil di dalam kartu: kartunya ada tetapi bagiannya tidak -> langsung lewati.
            if (l.induk != null && TurAha.sasaran[kunci] == null && TurAha.sasaran[l.induk] != null) {
                ke = (ke + arah).coerceIn(0, daftar.size); return@LaunchedEffect
            }
            repeat(10) {
                val r = TurAha.sasaran[kunci]
                if (r != null && (kunci in TurAha.BILAH_BAWAH || (r.top >= batasAtas && r.bottom <= tinggiLayar - batasBawah))) {
                    siap = true
                    return@LaunchedEffect
                }
                val g = TurAha.gulir ?: return@repeat
                val geser = when {
                    kunci in TurAha.KEPALA -> -100_000f
                    r == null -> tinggiLayar * 0.4f * arah
                    else -> r.top - tinggiLayar * 0.3f
                }
                g(geser)
                delay(120)
            }
            if (TurAha.sasaran[kunci] != null) siap = true
            else ke = (ke + arah).coerceIn(0, daftar.size)
        }

        val sasaranRect = langkah?.sasaran?.let { TurAha.sasaran[it] }
        val jarak = with(density) { 8.dp.toPx() }
        val sorot = sasaranRect?.let { Rect(it.left - jarak, it.top - jarak, it.right + jarak, it.bottom + jarak) }
        val sorotAnim by animateRectAsState(
            sorot ?: Rect(Offset(lebarLayar / 2, tinggiLayar / 2), Size.Zero), label = "sorot"
        )
        val warnaGaris = MaterialTheme.colorScheme.primary
        val denyut by rememberInfiniteTransition(label = "denyut").animateFloat(
            initialValue = 0f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
            label = "denyutSorot"
        )
        val tampilSorot = siap && sorot != null

        Canvas(
            Modifier
                .fillMaxSize()
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        ) {
            drawRect(Color.Black.copy(alpha = 0.74f))
            if (tampilSorot) {
                val radius = CornerRadius(18.dp.toPx())
                drawRoundRect(Color.Black, sorotAnim.topLeft, sorotAnim.size, radius, blendMode = BlendMode.Clear)
                drawRoundRect(warnaGaris, sorotAnim.topLeft, sorotAnim.size, radius, style = Stroke(2.dp.toPx()))
                // Cincin berdenyut di sekitar sorotan: menarik mata ke bagian yang dijelaskan.
                val lebar = 10.dp.toPx() * denyut
                drawRoundRect(
                    warnaGaris.copy(alpha = 0.55f * (1f - denyut)),
                    Offset(sorotAnim.left - lebar, sorotAnim.top - lebar),
                    Size(sorotAnim.width + 2 * lebar, sorotAnim.height + 2 * lebar),
                    CornerRadius(18.dp.toPx() + lebar), style = Stroke(2.dp.toPx())
                )
            }
        }

        if (langkah != null && siap) {
            var tinggiKartu by remember { mutableIntStateOf(0) }
            val celah = with(density) { 18.dp.toPx() }
            val diBawah = sorot != null && sorot.center.y < tinggiLayar * 0.5f
            val yTarget = when {
                sorot == null -> (tinggiLayar - tinggiKartu) / 2f
                diBawah -> sorot.bottom + celah
                else -> sorot.top - celah - tinggiKartu
            }.coerceIn(0f, (tinggiLayar - tinggiKartu).coerceAtLeast(0f))
            val y by animateFloatAsState(yTarget, tween(320), label = "posisiKartu")
            val warnaKartu = MaterialTheme.colorScheme.surface

            KartuTur(
                langkah = langkah,
                // Pembuka dan penutup tidak dihitung dalam penanda langkah.
                nomor = ke,
                jumlah = daftar.size - 2,
                pertama = ke == 0,
                terakhir = ke == daftar.lastIndex,
                onLanjut = maju,
                onKembali = mundur,
                onLewati = selesai,
                modifier = Modifier
                    .offset { IntOffset(0, y.roundToInt()) }
                    .onSizeChanged { tinggiKartu = it.height }
                    // Disembunyikan sampai tingginya terukur (posisi di atas sasaran butuh tingginya).
                    .graphicsLayer { alpha = if (tinggiKartu > 0) 1f else 0f }
            )

            // Panah kecil dari kartu ke bagian yang disorot.
            if (sorot != null && tinggiKartu > 0) {
                Canvas(Modifier.fillMaxSize()) {
                    val sisi = 20.dp.toPx()
                    val tepiKiri = sisi + 16.dp.toPx()
                    val x = sorot.center.x.coerceIn(tepiKiri, size.width - tepiKiri)
                    val lebarPanah = 11.dp.toPx()
                    val tinggiPanah = 10.dp.toPx()
                    val path = Path().apply {
                        if (diBawah) {
                            moveTo(x - lebarPanah, y + 1f); lineTo(x, y - tinggiPanah); lineTo(x + lebarPanah, y + 1f)
                        } else {
                            val bawah = y + tinggiKartu
                            moveTo(x - lebarPanah, bawah - 1f); lineTo(x, bawah + tinggiPanah); lineTo(x + lebarPanah, bawah - 1f)
                        }
                        close()
                    }
                    drawPath(path, warnaKartu)
                }
            }
        }
    }
}

@Composable
private fun KartuTur(
    langkah: LangkahTur,
    nomor: Int,
    jumlah: Int,
    pertama: Boolean,
    terakhir: Boolean,
    onLanjut: () -> Unit,
    onKembali: () -> Unit,
    onLewati: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tengah = langkah.sasaran == null
    Column(
        modifier
            .padding(horizontal = 20.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surface)
            .animateContentSize()
            .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 10.dp),
        horizontalAlignment = if (tengah) Alignment.CenterHorizontally else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (tengah) {
            Box(
                Modifier
                    .size(76.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(GradientStart, GradientEnd))),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.logo), contentDescription = null,
                    modifier = Modifier.size(46.dp), colorFilter = ColorFilter.tint(Color.White)
                )
            }
            Spacer(Modifier.height(2.dp))
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LinearProgressIndicator(
                    progress = { nomor.toFloat() / jumlah },
                    modifier = Modifier.weight(1f).height(5.dp).clip(RoundedCornerShape(50)),
                    strokeCap = StrokeCap.Round,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    drawStopIndicator = {}
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    stringResource(R.string.tur_penanda, nomor, jumlah), fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary
                )
            }
        }
        AnimatedContent(
            targetState = langkah,
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) },
            label = "isiTur"
        ) { l ->
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = if (tengah) Alignment.CenterHorizontally else Alignment.Start
            ) {
                Text(
                    stringResource(l.judul), fontSize = if (tengah) 21.sp else 18.sp, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface, textAlign = if (tengah) TextAlign.Center else TextAlign.Start
                )
                Text(
                    stringResource(l.isi), fontSize = 14.sp, lineHeight = 21.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = if (tengah) TextAlign.Center else TextAlign.Start
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            when {
                pertama -> TextButton(onClick = onLewati) {
                    Text(stringResource(R.string.tur_lewati), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else -> TextButton(onClick = onKembali) {
                    Text(stringResource(R.string.tur_kembali), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (!pertama && !terakhir) {
                TextButton(onClick = onLewati) {
                    Text(stringResource(R.string.tur_lewati), color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
                }
            }
            Spacer(Modifier.weight(1f))
            Button(onClick = onLanjut, shape = RoundedCornerShape(20.dp)) {
                Text(
                    stringResource(
                        when {
                            pertama -> R.string.tur_mulai
                            terakhir -> R.string.tur_selesai
                            else -> R.string.tur_lanjut
                        }
                    ),
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
