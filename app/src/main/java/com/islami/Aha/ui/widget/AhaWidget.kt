package com.islami.Aha.ui.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.islami.Aha.MainActivity
import com.islami.Aha.R
import com.islami.Aha.data.local.HabitCompletionDao
import com.islami.Aha.data.local.HabitDao
import com.islami.Aha.data.repository.DefaultHabitCompletionRepository
import com.islami.Aha.data.research.ModeCutiPolicy
import com.islami.Aha.data.research.ResearchSchema
import com.islami.Aha.util.DateUtils
import com.islami.Aha.util.TertinggalStore
import com.islami.Aha.util.UserPreferencesManager
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

// ---------------------------------------------------------------- data

enum class StatusWaktu { SELESAI, TERTINGGAL, SEKARANG, NANTI }

data class WaktuWidget(val nama: String, val jam: LocalTime?, val status: StatusWaktu)

data class DataWidget(
    val waktu: List<WaktuWidget>,
    val berikutnyaNama: String?,
    val berikutnyaJam: String?,
    val besok: Boolean,
    val selesai: Int,
    /** Mode Cuti: sholat tidak dihitung, jadi widget tidak menampilkan hitungan. */
    val modeCuti: Boolean = false,
    /** Fase langit (latar & matahari/bulan) mengikuti jadwal sholat; null = jadwal tidak lengkap (latar hijau). */
    val fase: com.islami.Aha.util.FaseLangit.Fase? = null,
    val siang: Boolean = true,
    /** Jam fase berikutnya mulai (termasuk Terbit), untuk menjadwalkan pembaruan. */
    val pergantianFase: LocalTime? = null
)

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun habitDao(): HabitDao
    fun habitCompletionDao(): HabitCompletionDao
}

private fun parseJam(time: String): LocalTime? = runCatching {
    val (h, m) = time.split(":").map { it.trim().toInt() }
    LocalTime.of(h, m)
}.getOrNull()

private fun fmt(t: LocalTime) = "%02d.%02d".format(t.hour, t.minute)

internal suspend fun muatDataWidget(context: Context, sekarang: LocalDateTime = LocalDateTime.now()): DataWidget {
    val ep = EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java)
    val fardhu = ep.habitDao().getFardhuHabits()
    val selesaiKeys = ep.habitCompletionDao().getRecordsForDate(DateUtils.getTodayKey()).map { it.habitKey }.toSet()
    val tertinggal = TertinggalStore.hariIni(context)
    val jamSekarang = sekarang.toLocalTime()
    val modeCuti = !ModeCutiPolicy.aktif(ResearchSchema.Jenis.SHOLAT_WAJIB, UserPreferencesManager.isHaidhMode.value)

    val urut = fardhu.map { it to parseJam(it.time) }
    // Waktu yang sedang berjalan = waktu terakhir yang jamnya sudah lewat.
    val idxSekarang = urut.indexOfLast { (_, jam) -> jam != null && !jam.isAfter(jamSekarang) }
    val waktu = urut.mapIndexed { i, (h, jam) ->
        val status = when {
            modeCuti -> StatusWaktu.NANTI
            DefaultHabitCompletionRepository.habitKey(h.id) in selesaiKeys -> StatusWaktu.SELESAI
            h.id in tertinggal -> StatusWaktu.TERTINGGAL
            i == idxSekarang -> StatusWaktu.SEKARANG
            else -> StatusWaktu.NANTI
        }
        WaktuWidget(h.name.removePrefix("Sholat ").trim(), jam, status)
    }
    // Fase langit: lima waktu sholat (urut) + Terbit yang disimpan Beranda ("HH:mm").
    val terbit = runCatching { com.islami.Aha.util.SecurePrefsProvider.get(context).getString("jadwal_terbit", null) }.getOrNull()
    val j = urut.map { it.first.time }
    val batasLangit = if (j.size >= 5) com.islami.Aha.util.FaseLangit.batas(j[0], terbit, j[1], j[2], j[3], j[4]) else null
    val langit = batasLangit?.let { com.islami.Aha.util.FaseLangit.keadaan(it, jamSekarang) }
    val berikutnya = waktu.firstOrNull { it.jam != null && it.jam.isAfter(jamSekarang) }
    val besok = berikutnya == null
    val target = berikutnya ?: waktu.firstOrNull { it.jam != null }
    return DataWidget(
        waktu = waktu,
        berikutnyaNama = target?.nama,
        berikutnyaJam = target?.jam?.let(::fmt),
        besok = besok,
        selesai = waktu.count { it.status == StatusWaktu.SELESAI },
        modeCuti = modeCuti,
        fase = langit?.fase,
        siang = langit?.siang ?: true,
        pergantianFase = batasLangit?.let { com.islami.Aha.util.FaseLangit.pergantianBerikutnya(it, jamSekarang) }
    )
}

// ---------------------------------------------------------------- tampilan

private val Putih = ColorProvider(Color(0xFFFFFFFF))
private val PutihRedup = ColorProvider(Color(0xCCFFFFFF))
private val PutihSamar = ColorProvider(Color(0x99FFFFFF))
private val Emas = ColorProvider(Color(0xFFF2C66D))
private val HijauTua = ColorProvider(Color(0xFF0D7C5F))
private val Pink = ColorProvider(Color(0xFFFFC1D6))

/** Ambang tampilan. Glance memilih ukuran terbesar yang muat di sel widget. */
private val UKURAN_KECIL = DpSize(110.dp, 110.dp)
private val UKURAN_PENDEK = DpSize(250.dp, 50.dp)
private val UKURAN_SEDANG = DpSize(250.dp, 110.dp)
private val UKURAN_TINGGI = DpSize(250.dp, 220.dp)

@Composable
private fun bukaAplikasi() = GlanceModifier.clickable(
    actionStartActivity(Intent(LocalContext.current, MainActivity::class.java))
)

private fun latarFase(f: com.islami.Aha.util.FaseLangit.Fase?) = when (f) {
    com.islami.Aha.util.FaseLangit.Fase.FAJAR -> R.drawable.widget_bg_fajar
    com.islami.Aha.util.FaseLangit.Fase.PAGI -> R.drawable.widget_bg_pagi
    com.islami.Aha.util.FaseLangit.Fase.SIANG -> R.drawable.widget_bg_siang
    com.islami.Aha.util.FaseLangit.Fase.SORE -> R.drawable.widget_bg_sore
    com.islami.Aha.util.FaseLangit.Fase.SENJA -> R.drawable.widget_bg_senja
    com.islami.Aha.util.FaseLangit.Fase.MALAM -> R.drawable.widget_bg_malam
    null -> R.drawable.widget_bg
}

/** Latar mengikuti fase langit; matahari / bulan samar di pojok kanan atas, di belakang isi. */
@Composable
private fun Latar(d: DataWidget, content: @Composable () -> Unit) {
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ImageProvider(latarFase(d.fase)))
            .cornerRadius(24.dp)
            .then(bukaAplikasi())
    ) { content() }
}

/** Matahari (Terbit-Maghrib) / bulan sabit kecil, sebaris dengan label waktu. */
@Composable
private fun IkonLangit(d: DataWidget, ukuran: Int = 14) {
    if (d.fase == null) return
    Image(
        provider = ImageProvider(if (d.siang) R.drawable.widget_matahari else R.drawable.widget_bulan),
        contentDescription = null,
        modifier = GlanceModifier.size(ukuran.dp)
    )
    Spacer(GlanceModifier.width(4.dp))
}

@Composable
private fun Logo(ukuran: Int) {
    Box(
        modifier = GlanceModifier.size(ukuran.dp).background(ImageProvider(R.drawable.widget_logo_badge)),
        contentAlignment = Alignment.Center
    ) {
        Image(
            provider = ImageProvider(R.drawable.logo),
            contentDescription = "Islamic Tracker",
            modifier = GlanceModifier.size((ukuran * 0.68f).toInt().dp)
        )
    }
}

@Composable
private fun Chip(teks: String) {
    Box(
        modifier = GlanceModifier
            .background(ImageProvider(R.drawable.widget_chip))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(teks, style = TextStyle(color = Putih, fontSize = 11.sp, fontWeight = FontWeight.Medium), maxLines = 1)
    }
}

private fun teksProgres(d: DataWidget) =
    if (d.modeCuti) "Mode Cuti aktif" else "${d.selesai}/${d.waktu.size} tercatat"

@Composable
private fun Lingkaran(status: StatusWaktu, ukuran: Int) {
    val bg = when (status) {
        StatusWaktu.SELESAI -> R.drawable.widget_lingkaran_selesai
        StatusWaktu.TERTINGGAL -> R.drawable.widget_lingkaran_tertinggal
        StatusWaktu.SEKARANG -> R.drawable.widget_lingkaran_sekarang
        StatusWaktu.NANTI -> R.drawable.widget_lingkaran_kosong
    }
    Box(
        modifier = GlanceModifier.size(ukuran.dp).background(ImageProvider(bg)),
        contentAlignment = Alignment.Center
    ) {
        when (status) {
            StatusWaktu.SELESAI -> Text("✓", style = TextStyle(color = HijauTua, fontSize = (ukuran / 2).sp, fontWeight = FontWeight.Bold))
            StatusWaktu.TERTINGGAL -> Text("!", style = TextStyle(color = Pink, fontSize = (ukuran / 2).sp, fontWeight = FontWeight.Bold))
            else -> {}
        }
    }
}

@Composable
private fun BlokBerikutnya(d: DataWidget, ukuranNama: Int) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IkonLangit(d)
            Text(
                if (d.besok) "Sholat berikutnya · besok" else "Sholat berikutnya",
                style = TextStyle(color = PutihRedup, fontSize = 11.sp),
                maxLines = 1
            )
        }
        if (d.berikutnyaNama != null) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(d.berikutnyaNama, style = TextStyle(color = Putih, fontSize = ukuranNama.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                Spacer(GlanceModifier.width(8.dp))
                Text(d.berikutnyaJam.orEmpty(), style = TextStyle(color = Emas, fontSize = ukuranNama.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            }
        } else {
            Text("Jadwal belum ada", style = TextStyle(color = Putih, fontSize = 16.sp, fontWeight = FontWeight.Bold))
        }
    }
}

@Composable
private fun DeretTitik(d: DataWidget, ukuran: Int, jarak: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        d.waktu.forEachIndexed { i, w ->
            if (i > 0) Spacer(GlanceModifier.width(jarak.dp))
            Lingkaran(w.status, ukuran)
        }
    }
}

/** 2x2 / sempit: logo, sholat berikutnya, deret titik. */
@Composable
private fun TampilanKecil(d: DataWidget) {
    Column(modifier = GlanceModifier.fillMaxSize().padding(12.dp)) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Logo(26)
            Spacer(GlanceModifier.defaultWeight())
            IkonLangit(d)
            Text(if (d.besok) "Besok" else "Berikutnya", style = TextStyle(color = PutihRedup, fontSize = 11.sp))
        }
        Spacer(GlanceModifier.defaultWeight())
        Text(d.berikutnyaNama ?: "—", style = TextStyle(color = Putih, fontSize = 18.sp, fontWeight = FontWeight.Bold), maxLines = 1)
        Text(d.berikutnyaJam.orEmpty(), style = TextStyle(color = Emas, fontSize = 22.sp, fontWeight = FontWeight.Bold), maxLines = 1)
        Spacer(GlanceModifier.defaultWeight())
        DeretTitik(d, 12, 5)
    }
}

/** 4x1 / pendek: satu baris. */
@Composable
private fun TampilanPendek(d: DataWidget) {
    Row(
        modifier = GlanceModifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Logo(32)
        Spacer(GlanceModifier.width(10.dp))
        Column(modifier = GlanceModifier.defaultWeight()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IkonLangit(d)
                Text(if (d.besok) "Berikutnya · besok" else "Berikutnya", style = TextStyle(color = PutihRedup, fontSize = 11.sp), maxLines = 1)
            }
            Text(
                listOfNotNull(d.berikutnyaNama, d.berikutnyaJam).joinToString(" ").ifBlank { "Jadwal belum ada" },
                style = TextStyle(color = Putih, fontSize = 16.sp, fontWeight = FontWeight.Bold),
                maxLines = 1
            )
        }
        DeretTitik(d, 14, 5)
    }
}

/** 4x2: kepala, sholat berikutnya, lima waktu dengan jamnya. */
@Composable
private fun TampilanSedang(d: DataWidget) {
    Column(modifier = GlanceModifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp)) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Logo(30)
            Spacer(GlanceModifier.width(10.dp))
            Column(modifier = GlanceModifier.defaultWeight()) { BlokBerikutnya(d, 18) }
            Chip(teksProgres(d))
        }
        Spacer(GlanceModifier.defaultWeight())
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            d.waktu.forEach { w ->
                val sekarang = w.status == StatusWaktu.SEKARANG
                Column(modifier = GlanceModifier.defaultWeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Lingkaran(w.status, 26)
                    Spacer(GlanceModifier.height(3.dp))
                    Text(
                        w.nama,
                        style = TextStyle(
                            color = if (sekarang) Emas else Putih,
                            fontSize = 11.sp,
                            fontWeight = if (sekarang) FontWeight.Bold else FontWeight.Medium
                        ),
                        maxLines = 1
                    )
                    Text(w.jam?.let(::fmt) ?: "--.--", style = TextStyle(color = PutihSamar, fontSize = 10.sp), maxLines = 1)
                }
            }
        }
    }
}

/** 4x3 ke atas: daftar lima waktu ke bawah. */
@Composable
private fun TampilanTinggi(d: DataWidget) {
    Column(modifier = GlanceModifier.fillMaxSize().padding(14.dp)) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Logo(34)
            Spacer(GlanceModifier.width(10.dp))
            Column(modifier = GlanceModifier.defaultWeight()) { BlokBerikutnya(d, 20) }
        }
        Spacer(GlanceModifier.height(8.dp))
        Chip(teksProgres(d))
        Spacer(GlanceModifier.height(6.dp))
        d.waktu.forEach { w ->
            val sekarang = w.status == StatusWaktu.SEKARANG
            Row(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .defaultWeight()
                    .then(if (sekarang) GlanceModifier.background(ImageProvider(R.drawable.widget_baris)) else GlanceModifier)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Lingkaran(w.status, 20)
                Spacer(GlanceModifier.width(10.dp))
                Text(
                    w.nama,
                    style = TextStyle(color = if (sekarang) Emas else Putih, fontSize = 14.sp, fontWeight = FontWeight.Medium),
                    modifier = GlanceModifier.defaultWeight(),
                    maxLines = 1
                )
                Text(w.jam?.let(::fmt) ?: "--.--", style = TextStyle(color = if (sekarang) Emas else PutihRedup, fontSize = 14.sp, fontWeight = FontWeight.Bold))
            }
        }
    }
}

@Composable
private fun KontenWidget(d: DataWidget) {
    val ukuran = LocalSize.current
    Latar(d) {
        when {
            ukuran.width < 250.dp -> TampilanKecil(d)
            ukuran.height < 110.dp -> TampilanPendek(d)
            ukuran.height < 220.dp -> TampilanSedang(d)
            else -> TampilanTinggi(d)
        }
    }
}

class AhaWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(UKURAN_KECIL, UKURAN_PENDEK, UKURAN_SEDANG, UKURAN_TINGGI))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = muatDataWidget(context)
        // Dijadwalkan di sini (masih di dalam pekerjaan Glance yang dijaga hidup oleh sistem).
        AhaWidgetUpdater.jadwalkanPergantianWaktu(context, data)
        provideContent { KontenWidget(data) }
    }
}

class AhaWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AhaWidget()
}

// ---------------------------------------------------------------- pembaruan

/**
 * Pembaruan widget lewat siaran APPWIDGET_UPDATE ke penerima Glance. Penerima itu memakai
 * goAsync, jadi sistem menjaga proses tetap hidup sampai widget selesai digambar. Dulu
 * dipakai coroutine lepas; prosesnya dibekukan Android begitu tombol notifikasi selesai,
 * sehingga widget tidak ikut berubah setelah "Sudah".
 */
object AhaWidgetUpdater {
    private const val REQ_PERGANTIAN = 778_001

    private fun idWidget(context: Context): IntArray =
        AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, AhaWidgetReceiver::class.java))

    private fun intentPembaruan(context: Context, ids: IntArray) =
        Intent(context, AhaWidgetReceiver::class.java).apply {
            action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
        }

    /** Gambar ulang widget Aha (dipanggil setelah ada catatan baru). Aman dari receiver mana pun. */
    fun requestUpdate(context: Context) {
        val app = context.applicationContext
        val ids = runCatching { idWidget(app) }.getOrDefault(IntArray(0))
        if (ids.isEmpty()) return
        runCatching { app.sendBroadcast(intentPembaruan(app, ids)) }
    }

    /**
     * Alarm ringan (tidak membangunkan HP) di pergantian waktu sholat berikutnya, supaya
     * "Berikutnya" dan lingkaran emas tetap benar walau pengingat dimatikan.
     */
    fun jadwalkanPergantianWaktu(context: Context, d: DataWidget) {
        val app = context.applicationContext
        runCatching {
            val ids = idWidget(app)
            if (ids.isEmpty()) return@runCatching
            val sekarang = LocalDateTime.now()
            // Pergantian waktu sholat ATAU fase langit (Terbit), mana yang lebih dulu.
            val jamBerikut = (d.waktu.mapNotNull { it.jam } + listOfNotNull(d.pergantianFase))
                .filter { it.isAfter(sekarang.toLocalTime()) }.minOrNull()
            val target = if (jamBerikut != null) LocalDate.now().atTime(jamBerikut)
            else LocalDate.now().plusDays(1).atStartOfDay().plusMinutes(1)
            val millis = target.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            val pi = PendingIntent.getBroadcast(
                app, REQ_PERGANTIAN, intentPembaruan(app, ids),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            (app.getSystemService(Context.ALARM_SERVICE) as AlarmManager).set(AlarmManager.RTC, millis, pi)
        }
    }
}
