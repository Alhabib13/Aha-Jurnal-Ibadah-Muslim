package com.islami.Aha.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.islami.Aha.data.dzikir.DzikirHabitRepository
import com.islami.Aha.data.jadwal.JadwalHari
import com.islami.Aha.data.jadwal.JadwalSholatTersimpan
import com.islami.Aha.data.local.AppDatabase
import com.islami.Aha.data.model.DzikirHabitEntity
import com.islami.Aha.data.model.Habit
import com.islami.Aha.data.research.IbadahSlot
import com.islami.Aha.data.research.ResearchLogRepository
import com.islami.Aha.data.research.ResearchSchema
import com.islami.Aha.data.research.ResearchSchema.AlasanTertinggal
import com.islami.Aha.data.research.ResearchSchema.CaraSholat
import com.islami.Aha.data.research.ResearchSchema.KeteranganWaktu
import com.islami.Aha.data.research.SlotRef
import com.islami.Aha.data.research.TilawahStateRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** Paket 1: keterangan_waktu, alasan_tertinggal, cara_sholat, dzikir setelah sholat. */
@RunWith(AndroidJUnit4::class)
class KartuSholatPaket1Test {
    private lateinit var db: AppDatabase
    private lateinit var repo: DefaultHabitCompletionRepository
    private lateinit var research: ResearchLogRepository
    private lateinit var prefs: android.content.SharedPreferences
    private lateinit var context: Context
    private val wib = ZoneId.of("Asia/Jakarta")
    private val kemarin = LocalDate.now().minusDays(1)
    private var isyaId = 0
    private val jadwal = JadwalHari("03:53", "04:03", "05:26", "11:38", "15:02", "17:51", "19:05")

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        prefs = context.getSharedPreferences("kartu-sholat-paket1-test", Context.MODE_PRIVATE)
        prefs.edit().clear().putString(ResearchLogRepository.KEY_RESEARCH_CONSENT, ResearchLogRepository.CONSENT_SETUJU).commit()
        research = ResearchLogRepository(
            context, db.researchLogDao(), db.deletedSyncDao(), prefs, db.habitDao(), TilawahStateRepository(prefs),
            db.dzikirHabitDao()
        )
        repo = DefaultHabitCompletionRepository(
            context, db, db.habitDao(), db.habitCompletionDao(), research,
            CompletionSyncRepository(db.habitCompletionDao(), db.deletedSyncDao(), prefs), prefs
        )
        db.habitDao().insertHabit(Habit(name = "Sholat Isya", category = "Sholat Fardhu", icon = "", description = ""))
        isyaId = db.habitDao().getFardhuHabits().single().id
    }

    @After
    fun tearDown() = db.close()

    /** Jadwal Jakarta tersimpan untuk kemarin & hari ini (seperti hasil kalender API). */
    private fun simpanJadwal() {
        val store = JadwalSholatTersimpan(prefs)
        store.catatLokasi(-6.2088, 106.8456)
        store.simpanKalender(-6.2088, 106.8456, wib, 11, mapOf(kemarin to jadwal, kemarin.plusDays(1) to jadwal), kemarin)
    }

    private fun ms(hari: LocalDate, jam: String) = hari.atTime(java.time.LocalTime.parse(jam)).atZone(wib).toInstant().toEpochMilli()
    private suspend fun baris() = db.researchLogDao().getAll().single()

    @Test
    fun centangDalamWaktu_tepatWaktu_caraTersimpan() = runBlocking {
        simpanJadwal()
        repo.setCompleted(isyaId, true, dateKey = kemarin.toString(), caraSholat = CaraSholat.BERJAMAAH_RUMAH,
            nowMs = ms(kemarin, "20:00"))
        assertEquals(KeteranganWaktu.TEPAT_WAKTU, baris().keteranganWaktu)
        assertEquals(CaraSholat.BERJAMAAH_RUMAH, baris().caraSholat)
        assertNull(baris().alasanTertinggal)
    }

    @Test
    fun isyaSetelahTengahMalamSebelumSubuh_masihTepatWaktu() = runBlocking {
        simpanJadwal()
        repo.setCompleted(isyaId, true, dateKey = kemarin.toString(), nowMs = ms(kemarin.plusDays(1), "02:00"))
        assertEquals(KeteranganWaktu.TEPAT_WAKTU, baris().keteranganWaktu)
    }

    @Test
    fun setelahWaktuHabis_tanpaJawaban_keteranganKosong() = runBlocking {
        // Mis. "Sudah" di notifikasi yang ditekan siang hari berikutnya: tidak ditanya, tidak ditebak.
        simpanJadwal()
        repo.setCompleted(isyaId, true, ResearchSchema.Sumber.DARI_NOTIFIKASI, dateKey = kemarin.toString(),
            nowMs = ms(kemarin.plusDays(1), "12:00"))
        assertNull(baris().keteranganWaktu)
        assertNull(baris().caraSholat)
    }

    @Test
    fun qadha_denganAlasan_laluAlasanDiganti() = runBlocking {
        simpanJadwal()
        repo.setCompleted(isyaId, true, dateKey = kemarin.toString(), jawabanTerlambat = KeteranganWaktu.QADHA,
            alasanQadha = AlasanTertinggal.KETIDURAN, nowMs = ms(kemarin.plusDays(1), "06:00"))
        assertEquals(KeteranganWaktu.QADHA, baris().keteranganWaktu)
        assertEquals(AlasanTertinggal.KETIDURAN, baris().alasanTertinggal)
        assertTrue(repo.setAlasanTertinggal(isyaId, kemarin.toString(), AlasanTertinggal.SAKIT))
        assertEquals(AlasanTertinggal.SAKIT, baris().alasanTertinggal)
        assertFalse(baris().isSynced)
    }

    @Test
    fun dicatatTerlambat_alasanDitolak() = runBlocking {
        simpanJadwal()
        repo.setCompleted(isyaId, true, dateKey = kemarin.toString(), jawabanTerlambat = KeteranganWaktu.DICATAT_TERLAMBAT,
            alasanQadha = AlasanTertinggal.KETIDURAN, nowMs = ms(kemarin.plusDays(1), "06:00"))
        assertEquals(KeteranganWaktu.DICATAT_TERLAMBAT, baris().keteranganWaktu)
        assertNull(baris().alasanTertinggal)
        assertFalse(repo.setAlasanTertinggal(isyaId, kemarin.toString(), AlasanTertinggal.SAKIT))
    }

    @Test
    fun tanpaLokasi_dalamWaktuMenurutPerkiraan_tepatWaktuTidakDiisi() = runBlocking {
        val hariIni = java.time.LocalDate.now()
        val malam = hariIni.atTime(23, 30).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertNotNull(repo.setCompleted(isyaId, true, dateKey = hariIni.toString(), nowMs = malam))
        assertNull(baris().keteranganWaktu)
    }

    @Test
    fun tanpaLokasi_jadwalPerkiraan_jawabanPenggunaDisimpan() = runBlocking {
        // P2.1: tanpa lokasi ada jadwal perkiraan zona HP, jadi pertanyaan "Kapan kamu sholat?" ditanyakan dan
        // jawaban pengguna disimpan. Yang tidak diisi hanya tepat_waktu (tidak bisa dipastikan dari perkiraan).
        repo.setCompleted(isyaId, true, dateKey = kemarin.toString(), jawabanTerlambat = KeteranganWaktu.QADHA)
        assertEquals(KeteranganWaktu.QADHA, baris().keteranganWaktu)
        assertEquals(1, db.researchLogDao().getAll().size)
    }

    @Test
    fun tertinggal_alasanDariPertanyaan() = runBlocking {
        assertTrue(repo.markTertinggal(isyaId, kemarin.toString(), ResearchSchema.Sumber.BUKA_APLIKASI))
        assertNull(baris().alasanTertinggal)
        assertTrue(repo.setAlasanTertinggal(isyaId, kemarin.toString(), AlasanTertinggal.PERJALANAN))
        assertEquals(ResearchSchema.Status.TIDAK, baris().status)
        assertEquals(AlasanTertinggal.PERJALANAN, baris().alasanTertinggal)
        // Nilai di luar daftar ditolak.
        assertFalse(repo.setAlasanTertinggal(isyaId, kemarin.toString(), "malas"))
    }

    @Test
    fun caraSholat_bawaanPilihanTerakhir_diganti() = runBlocking {
        assertEquals(CaraSholat.SENDIRI, research.caraSholatTerakhir())
        repo.setCompleted(isyaId, true, dateKey = kemarin.toString(), caraSholat = research.caraSholatTerakhir())
        assertEquals(CaraSholat.SENDIRI, baris().caraSholat)
        assertTrue(repo.setCaraSholat(isyaId, kemarin.toString(), CaraSholat.BERJAMAAH_MASJID))
        assertEquals(CaraSholat.BERJAMAAH_MASJID, baris().caraSholat)
        assertEquals(CaraSholat.BERJAMAAH_MASJID, research.caraSholatTerakhir())
        assertFalse(repo.setCaraSholat(isyaId, kemarin.toString(), "berjamaah"))
    }

    @Test
    fun jumat_selaluBerjamaahMasjid() = runBlocking {
        val jumat = LocalDate.now().with(TemporalAdjusters.previous(DayOfWeek.FRIDAY)).toString()
        val ref = SlotRef(IbadahSlot(ResearchSchema.Jenis.SHOLAT_WAJIB, ResearchSchema.Detail.JUMAT, "Sholat Jumat"), null)
        research.recordDikerjakan(ref, jumat, caraSholat = CaraSholat.SENDIRI)
        assertEquals(CaraSholat.BERJAMAAH_MASJID, baris().caraSholat)
        assertFalse(research.setCaraSholat(ref, jumat, CaraSholat.SENDIRI))
    }

    @Test
    fun dzikirSetelahSholat_satuPerWaktu_bisaDibatalkan() = runBlocking {
        val t = kemarin.toString()
        assertTrue(repo.dzikirSetelahSholat(isyaId, t, catat = true))
        assertFalse(repo.dzikirSetelahSholat(isyaId, t, catat = true))
        val row = baris()
        assertEquals(ResearchSchema.Jenis.DZIKIR, row.jenisIbadah)
        assertEquals(ResearchSchema.Detail.DZIKIR_BADA_SHOLAT, row.namaDetail)
        assertEquals(ResearchSchema.ModePencatatan.CENTANG, row.modePencatatan)
        assertEquals(ResearchSchema.WaktuDzikir.BADA_SHOLAT, row.waktuDzikir)
        assertEquals(ResearchSchema.Detail.ISYA, row.terkaitSholat)
        assertNull(row.jumlah)
        assertTrue(row.slotKey.contains("_dzikir_dzikir_bada_sholat_setelah-isya_"))
        assertTrue(repo.dzikirSetelahSholat(isyaId, t, catat = false))
        assertTrue(db.researchLogDao().getAll().isEmpty())
    }

    @Test
    fun habitDzikirSetelahSholatLama_dilebur_riwayatTetap() = runBlocking {
        val dzikir = DzikirHabitRepository(context, db.dzikirHabitDao())
        fun h(id: String, slug: String) = DzikirHabitEntity(id, slug, null, "centang", "bebas", null, 1L, null)
        db.dzikirHabitDao().upsert(h("lama-bada", ResearchSchema.Detail.DZIKIR_BADA_SHOLAT))
        db.dzikirHabitDao().upsert(h("istighfar-1", ResearchSchema.Detail.ISTIGHFAR))
        research.recordDzikirSession(ResearchSchema.Detail.DZIKIR_BADA_SHOLAT, "lama-bada", kemarin.toString(),
            ResearchSchema.ModePencatatan.CENTANG, ResearchSchema.WaktuDzikir.BADA_SHOLAT)
        assertEquals(1, dzikir.leburDzikirSetelahSholat())
        assertEquals(listOf("istighfar-1"), db.dzikirHabitDao().getAll().map { it.id })
        // Riwayat log habit lama tidak dihapus.
        assertEquals(ResearchSchema.Detail.DZIKIR_BADA_SHOLAT, baris().namaDetail)
        assertNull(baris().terkaitSholat)
        assertEquals(0, dzikir.leburDzikirSetelahSholat())
        assertFalse(dzikir.katalogPilihan.any { it.slug == ResearchSchema.Detail.DZIKIR_BADA_SHOLAT })
    }
    /** R6.2: alasan tertinggal tersimpan untuk kelima sholat, lewat Tertinggal maupun qadha (hari kemarin = terbuka). */
    @Test
    fun alasanTertinggal_limaWaktu_tertinggalDanQadha() = runBlocking {
        for (n in listOf("Subuh", "Dzuhur", "Ashar", "Maghrib")) {
            db.habitDao().insertHabit(Habit(name = "Sholat $n", category = "Sholat Fardhu", icon = "", description = ""))
        }
        val semua = db.habitDao().getFardhuHabits()
        assertEquals(5, semua.size)
        val tgl = kemarin.toString()
        val besokLusa = kemarin.minusDays(1).toString() // dua hari lalu
        for (h in semua) {
            // Tertinggal lalu alasan.
            assertTrue(h.name, repo.markTertinggal(h.id, tgl, ResearchSchema.Sumber.BUKA_APLIKASI))
            assertTrue(h.name, repo.setAlasanTertinggal(h.id, tgl, AlasanTertinggal.KETIDURAN))
            // Qadha dengan alasan (hari lain).
            assertNotNull(h.name, repo.setCompleted(h.id, true, dateKey = besokLusa, jawabanTerlambat = KeteranganWaktu.QADHA,
                alasanQadha = AlasanTertinggal.SIBUK_BEKERJA_KULIAH))
        }
        val rows = db.researchLogDao().getAll()
        for (d in listOf("subuh", "dzuhur", "ashar", "maghrib", "isya")) {
            val t = rows.single { it.namaDetail == d && it.tanggal == tgl }
            assertEquals(d, ResearchSchema.Status.TIDAK, t.status)
            assertEquals(d, AlasanTertinggal.KETIDURAN, t.alasanTertinggal)
            val q = rows.single { it.namaDetail == d && it.tanggal == besokLusa }
            assertEquals(d, KeteranganWaktu.QADHA, q.keteranganWaktu)
            assertEquals(d, AlasanTertinggal.SIBUK_BEKERJA_KULIAH, q.alasanTertinggal)
        }
    }
}
