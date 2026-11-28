package com.islami.Aha.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.islami.Aha.data.local.AppDatabase
import com.islami.Aha.data.model.Habit
import com.islami.Aha.data.research.ResearchLogRepository
import com.islami.Aha.data.research.ResearchSchema
import com.islami.Aha.data.research.TilawahStateRepository
import com.islami.Aha.util.DateUtils
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** "Sudah" dari notifikasi mencatat ke hari ibadah pengingatnya, bukan hari saat tombol ditekan. */
@RunWith(AndroidJUnit4::class)
class DefaultHabitCompletionTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: DefaultHabitCompletionRepository
    private val hariIni = DateUtils.getTodayKey()
    private val kemarin = LocalDate.now().minusDays(1).toString()
    /** P1: Isya hari ini baru terbuka setelah adzan; centang uji dilakukan pukul 23.30. */
    private val malam = LocalDate.now().atTime(23, 30).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    private var isyaId = 0
    private lateinit var research: ResearchLogRepository
    private lateinit var prefsUji: android.content.SharedPreferences

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val prefs = context.getSharedPreferences("default-habit-completion-test", Context.MODE_PRIVATE)
        prefs.edit().clear().putString(ResearchLogRepository.KEY_RESEARCH_CONSENT, ResearchLogRepository.CONSENT_SETUJU).commit()
        prefsUji = prefs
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

    @Test
    fun sudahUntukKemarin_tercatatKemarin_tampilanHariIniTidakBerubah() = runBlocking {
        val hasil = repo.setCompleted(isyaId, true, ResearchSchema.Sumber.DARI_NOTIFIKASI, dateKey = kemarin)!!
        assertTrue(hasil.berubah)
        assertTrue(repo.isCompletedOn(isyaId, kemarin))
        assertFalse(repo.isCompletedToday(isyaId))
        assertFalse(db.habitDao().getHabitById(isyaId)!!.isCompleted)

        val log = db.researchLogDao().getAll().single()
        assertEquals(kemarin, log.tanggal)
        assertEquals(ResearchSchema.Sumber.DARI_NOTIFIKASI, log.sumberPencatatan)
        // Pencatatan susulan: jam = saat menekan (hari ini), tanggal = hari ibadah.
        assertTrue(log.jamPencatatan!! > 0)
    }

    @Test
    fun tersimpanLokal_dipanggilSekaliSetelahBarisAda() = runBlocking {
        var panggilan = 0
        var barisSaatDipanggil = -1
        repeat(2) { // ketukan kedua tidak mengubah apa pun: tidak dipanggil lagi
            repo.setCompleted(isyaId, true, dateKey = kemarin, onTersimpanLokal = {
                panggilan++
                barisSaatDipanggil = runBlocking { db.researchLogDao().getAll().size }
            })
        }
        assertEquals(1, panggilan)
        assertEquals(1, barisSaatDipanggil)
    }

    @Test
    fun sudahHariIni_tetapSepertiSebelumnya() = runBlocking {
        repo.setCompleted(isyaId, true, ResearchSchema.Sumber.DARI_NOTIFIKASI, nowMs = malam)
        assertTrue(repo.isCompletedToday(isyaId))
        assertTrue(db.habitDao().getHabitById(isyaId)!!.isCompleted)
        assertEquals(hariIni, db.researchLogDao().getAll().single().tanggal)
    }

    @Test
    fun centangSetelahBadanNotifikasiDiketuk_sumberDariNotifikasiDibuka() = runBlocking {
        val key = DefaultHabitCompletionRepository.habitKey(isyaId)
        com.islami.Aha.util.NotifikasiSesi.tandai(key, hariIni)
        repo.setCompleted(isyaId, true, com.islami.Aha.util.NotifikasiSesi.sumberUntuk(key, hariIni), nowMs = malam)
        assertEquals(ResearchSchema.Sumber.DARI_NOTIFIKASI_DIBUKA, db.researchLogDao().getAll().single().sumberPencatatan)
    }

    @Test
    fun centangDariAplikasi_sumberBukaAplikasi() = runBlocking {
        repo.setCompleted(isyaId, true, nowMs = malam)
        assertEquals(ResearchSchema.Sumber.BUKA_APLIKASI, db.researchLogDao().getAll().single().sumberPencatatan)
    }

    @Test
    fun batalkanKemarin_menghapusCatatanKemarinSaja() = runBlocking {
        repo.setCompleted(isyaId, true, dateKey = hariIni, nowMs = malam)
        repo.setCompleted(isyaId, true, dateKey = kemarin)
        repo.setCompleted(isyaId, false, dateKey = kemarin)
        assertFalse(repo.isCompletedOn(isyaId, kemarin))
        assertTrue(repo.isCompletedToday(isyaId))
        assertEquals(listOf(hariIni), db.researchLogDao().getAll().map { it.tanggal })
    }

    @Test
    fun batalCentangSholatWajib_menambahJumlahDibatalkan_tertinggalTidak() = runBlocking {
        assertEquals(0, research.jumlahDibatalkan())
        repo.setCompleted(isyaId, true, ResearchSchema.Sumber.BUKA_APLIKASI, dateKey = kemarin)
        repo.setCompleted(isyaId, false, dateKey = kemarin)
        assertEquals(1, research.jumlahDibatalkan())
        // Keputusan C tetap: baris dihapus, bukan diubah jadi "tidak".
        assertTrue(db.researchLogDao().getAll().isEmpty())
        // Membatalkan Tertinggal bukan pembatalan centang.
        repo.markTertinggal(isyaId, kemarin, ResearchSchema.Sumber.BUKA_APLIKASI)
        repo.batalkanTertinggal(isyaId, kemarin)
        assertEquals(1, research.jumlahDibatalkan())
        // Menghapus centang yang tidak ada tidak dihitung.
        repo.setCompleted(isyaId, false, dateKey = kemarin)
        assertEquals(1, research.jumlahDibatalkan())
    }

    @Test
    fun tanpaJadwalSamaSekali_selisihNullDenganPenanda_adaLokasi_selisihTerhitung() = runBlocking {
        val hariIni = LocalDate.now().toString()
        repo.setCompleted(isyaId, true, ResearchSchema.Sumber.BUKA_APLIKASI, dateKey = hariIni, nowMs = malam)
        val tanpa = db.researchLogDao().getAll().single()
        assertNull(tanpa.selisihMenitDariAdzan)
        assertEquals(true, tanpa.jadwalTidakTersedia)
        repo.setCompleted(isyaId, false, dateKey = hariIni)

        // Lokasi terakhir ada (tanpa jadwal tersimpan, mis. offline): dihitung di HP.
        com.islami.Aha.data.jadwal.JadwalSholatTersimpan(prefsUji).catatLokasi(-6.2088, 106.8456)
        repo.setCompleted(isyaId, true, ResearchSchema.Sumber.BUKA_APLIKASI, dateKey = hariIni, nowMs = malam)
        val ada = db.researchLogDao().getAll().single()
        assertNotNull(ada.selisihMenitDariAdzan)
        assertNull(ada.jadwalTidakTersedia)
    }

    @Test
    fun tanggalMasaDepan_ditolak() = runBlocking {
        val besok = LocalDate.now().plusDays(1).toString()
        assertNull(repo.setCompleted(isyaId, true, dateKey = besok, nowMs = malam))
        assertTrue(db.researchLogDao().getAll().isEmpty())
    }

    @Test
    fun tertinggal_menulisTidakDariNotifikasi_tanpaMenyentuhCentang() = runBlocking {
        assertTrue(repo.markTertinggal(isyaId, kemarin))
        val log = db.researchLogDao().getAll().single()
        assertEquals(kemarin, log.tanggal)
        assertEquals(ResearchSchema.Status.TIDAK, log.status)
        assertEquals(ResearchSchema.Sumber.DARI_NOTIFIKASI, log.sumberPencatatan)
        assertTrue(log.jamPencatatan!! > 0)
        assertNull(log.selisihMenitDariAdzan)
        assertFalse(repo.isCompletedOn(isyaId, kemarin))
    }

    @Test
    fun tertinggalLaluDicentang_tertimpaJadiDikerjakan() = runBlocking {
        repo.markTertinggal(isyaId, kemarin)
        repo.setCompleted(isyaId, true, ResearchSchema.Sumber.BUKA_APLIKASI, dateKey = kemarin)
        val log = db.researchLogDao().getAll().single()
        assertEquals(ResearchSchema.Status.DIKERJAKAN, log.status)
        assertEquals(ResearchSchema.Sumber.BUKA_APLIKASI, log.sumberPencatatan)
    }

    @Test
    fun tertinggalSetelahSudah_diabaikan() = runBlocking {
        repo.setCompleted(isyaId, true, ResearchSchema.Sumber.DARI_NOTIFIKASI, dateKey = kemarin)
        assertFalse(repo.markTertinggal(isyaId, kemarin))
        assertEquals(ResearchSchema.Status.DIKERJAKAN, db.researchLogDao().getAll().single().status)
    }

    @Test
    fun tertinggalMasaDepan_ditolak() = runBlocking {
        assertFalse(repo.markTertinggal(isyaId, LocalDate.now().plusDays(1).toString()))
        assertTrue(db.researchLogDao().getAll().isEmpty())
    }

    @Test
    fun progresFardhu_perTanggal() = runBlocking {
        repo.setCompleted(isyaId, true, dateKey = kemarin)
        assertEquals(1 to 1, repo.fardhuProgressOn(kemarin))
        assertEquals(0 to 1, repo.fardhuProgressOn(hariIni))
    }
}
