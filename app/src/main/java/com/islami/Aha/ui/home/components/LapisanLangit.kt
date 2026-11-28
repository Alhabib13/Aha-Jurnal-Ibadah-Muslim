package com.islami.Aha.ui.home.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import com.islami.Aha.ui.home.JadwalWaktu
import com.islami.Aha.util.FaseLangit
import com.islami.Aha.util.FaseLangit.Fase
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalTime
import kotlin.math.sin

/** Warna langit per fase: [atas] diwarnakan di atas gradasi hijau kepala, memudar ke bawah. */
private data class WarnaFase(val atas: Color, val cahaya: Color)

private fun warna(f: Fase) = when (f) {
    Fase.FAJAR -> WarnaFase(Color(0xFF2E3A87), Color(0xFFFFA866))
    Fase.PAGI -> WarnaFase(Color(0xFF3F9BD6), Color(0xFFFFE08A))
    Fase.SIANG -> WarnaFase(Color(0xFF5DB7E6), Color(0xFFFFF3B0))
    Fase.SORE -> WarnaFase(Color(0xFFE0922F), Color(0xFFFFC56B))
    Fase.SENJA -> WarnaFase(Color(0xFF7A3E8F), Color(0xFFFF8F6B))
    Fase.MALAM -> WarnaFase(Color(0xFF0E1A45), Color(0xFFE9EEFF))
}

/** Bintang tetap (x, y relatif area langit); berkelip bergantian. */
private val BINTANG = listOf(
    0.58f to 0.10f, 0.66f to 0.30f, 0.71f to 0.08f, 0.78f to 0.22f, 0.84f to 0.06f,
    0.89f to 0.34f, 0.94f to 0.16f, 0.62f to 0.44f, 0.75f to 0.48f, 0.97f to 0.42f
)

/** Lama kedip bintang dan denyut cahaya setiap kali Beranda tampil; sesudahnya gambar diam (0 fps). */
internal const val DURASI_ANIMASI_LANGIT_MS = 3000

/**
 * Hiasan langit di belakang kepala Beranda: warna langit mengikuti fase waktu sholat, matahari / bulan di
 * lengkungan pojok kanan atas, bintang saat senja-malam-fajar. Hanya tampilan, dan hemat baterai:
 * - langit dan posisi matahari/bulan diam, diperbarui paling sering sekali per menit (tanpa animasi geser);
 * - kedip bintang dan denyut cahaya hanya [DURASI_ANIMASI_LANGIT_MS] saat Beranda tampil (RESUMED), lalu berhenti;
 * - semua pembaruan berhenti saat Beranda tidak tampil atau aplikasi di latar belakang;
 * - bila animasi sistem dimatikan (skala animator 0), gambarnya diam sejak awal.
 */
@Composable
fun LapisanLangit(jadwal: List<JadwalWaktu>, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bolehAnimasi = remember {
        runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }
            .getOrDefault(1f) > 0f
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var sekarang by remember { mutableStateOf(LocalTime.now().withSecond(0).withNano(0)) }
    // Sekali per menit (di pergantian menit), hanya selama tampil. State berubah hanya bila menitnya berganti.
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                sekarang = LocalTime.now().withSecond(0).withNano(0)
                delay(60_000L - (System.currentTimeMillis() % 60_000L))
            }
        }
    }
    val kelip = remember { Animatable(0f) }
    val denyut = remember { Animatable(0.5f) }
    // Animasi singkat setiap kali Beranda tampil lagi; dibatalkan otomatis saat ke latar belakang.
    LaunchedEffect(lifecycle, bolehAnimasi) {
        if (!bolehAnimasi) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            coroutineScope {
                launch {
                    kelip.snapTo(0f)
                    kelip.animateTo((Math.PI * 2).toFloat(), tween(DURASI_ANIMASI_LANGIT_MS, easing = LinearEasing))
                }
                launch {
                    denyut.snapTo(0.5f)
                    denyut.animateTo(1f, tween(DURASI_ANIMASI_LANGIT_MS / 2, easing = FastOutSlowInEasing))
                    denyut.animateTo(0.5f, tween(DURASI_ANIMASI_LANGIT_MS / 2, easing = FastOutSlowInEasing))
                }
            }
            // Selesai: tidak ada frame lagi sampai Beranda tampil ulang.
        }
    }
    val sholat = jadwal.filter { it.sholat }.map { it.jam }
    val batas = remember(jadwal) {
        if (sholat.size < 5) null
        else FaseLangit.batas(sholat[0], jadwal.firstOrNull { it.nama == "Terbit" }?.jam, sholat[1], sholat[2], sholat[3], sholat[4])
    } ?: return
    val k = FaseLangit.keadaan(batas, sekarang)
    val w = warna(k.fase)
    val posisi = k.posisi
    val malamHari = k.fase == Fase.MALAM || k.fase == Fase.SENJA || k.fase == Fase.FAJAR

    Canvas(modifier) {
        // 1) Warna langit di atas gradasi hijau, memudar ke bawah supaya kartu jadwal tetap bersih.
        drawRect(Brush.verticalGradient(0f to w.atas.copy(alpha = 0.62f), 0.55f to w.atas.copy(alpha = 0.18f), 1f to Color.Transparent))

        // 2) Area langit pojok kanan atas.
        val kiri = size.width * 0.56f
        val kanan = size.width - 20.dp.toPx()
        val atas = 28.dp.toPx()
        val dasar = size.height * 0.31f
        if (malamHari) BINTANG.forEachIndexed { i, (bx, by) ->
            val a = 0.35f + 0.45f * ((sin(kelip.value + i * 1.7f) + 1f) / 2f)
            val r = (if (i % 3 == 0) 1.8f else 1.2f).dp.toPx()
            drawCircle(Color.White.copy(alpha = a * if (k.fase == Fase.MALAM) 1f else 0.6f), r,
                Offset(size.width * bx, atas + (dasar - atas) * by))
        }
        // Lengkungan tipis putus-putus.
        val p0 = Offset(kiri, dasar)
        val p1 = Offset((kiri + kanan) / 2f, atas - 18.dp.toPx())
        val p2 = Offset(kanan, dasar)
        val busur = Path().apply { moveTo(p0.x, p0.y); quadraticBezierTo(p1.x, p1.y, p2.x, p2.y) }
        drawPath(busur, Color.White.copy(alpha = 0.18f),
            style = Stroke(1.2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx()))))

        // 3) Matahari / bulan di lengkungan; fajar: matahari mengintip di ujung kiri cakrawala.
        val t = if (k.fase == Fase.FAJAR) 0f else posisi
        val titik = titikBezier(p0, p1, p2, t).let { if (k.fase == Fase.FAJAR) it.copy(y = it.y + 6.dp.toPx()) else it }
        val r = 9.dp.toPx()
        val cahaya = r * (2.2f + 0.5f * denyut.value)
        drawCircle(Brush.radialGradient(listOf(w.cahaya.copy(alpha = 0.55f), Color.Transparent), titik, cahaya), cahaya, titik)
        if (k.siang || k.fase == Fase.FAJAR) {
            drawCircle(w.cahaya, r * if (k.fase == Fase.FAJAR) 0.8f else 1f, titik)
        } else {
            bulanSabit(titik, r, w.cahaya)
        }
    }
}

private fun titikBezier(a: Offset, b: Offset, c: Offset, t: Float): Offset {
    val u = 1 - t
    return Offset(u * u * a.x + 2 * u * t * b.x + t * t * c.x, u * u * a.y + 2 * u * t * b.y + t * t * c.y)
}

/** Bulan sabit: lingkaran terang dikurangi lingkaran bergeser (Path.op). */
private fun DrawScope.bulanSabit(pusat: Offset, r: Float, warna: Color) {
    val penuh = Path().apply { addOval(androidx.compose.ui.geometry.Rect(pusat, r)) }
    val potong = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(pusat.x + r * 0.55f, pusat.y - r * 0.25f), r * 0.92f)) }
    val sabit = Path().apply { op(penuh, potong, androidx.compose.ui.graphics.PathOperation.Difference) }
    drawPath(sabit, warna)
}
