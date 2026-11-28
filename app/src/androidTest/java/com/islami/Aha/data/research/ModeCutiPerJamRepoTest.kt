package com.islami.Aha.data.research

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.islami.Aha.data.jadwal.JadwalHari
import com.islami.Aha.data.jadwal.JadwalSholatTersimpan
import com.islami.Aha.data.local.AppDatabase
import com.islami.Aha.data.model.Habit
import com.islami.Aha.data.repository.CompletionSyncRepository
import com.islami.Aha.data.repository.DefaultHabitCompletionRepository
import com.islami.Aha.data.research.ResearchSchema.Detail
import com.islami.Aha.data.research.ResearchSchema.Status
import com.islami.Aha.data.research.ResearchSchema.Sumber
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Paket 2: Mode Cuti per jam (menggantikan UdzurTest per tanggal). Jadwal Jakarta tersimpan; jam uji
 * dipilih 08.00-23.59 WIB supaya tanggalnya sama di zona emulator (UTC) maupun WIB.
 */
@RunWith(AndroidJUnit4::class)
class ModeCutiPerJamRepoTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: ResearchLogRepository
    private lateinit var completion: DefaultHabitCompletionRepository
    private lateinit var prefs: android.content.SharedPreferences
    private val wib = ZoneId.of("Asia/Jakarta")
    private val jadwal = JadwalHari("03:53", "04:03", "05:26", "11:38", "15:02", "17:51", "19:05")
    private val t8 = "2026-11-08"

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        prefs = context.getSharedPreferences("mode-cuti-per-jam-test", Context.MODE_PRIVATE)
        prefs.edit().clear().putString(ResearchLogRepository.KEY_MODE_CUTI_PER_JAM_SEJAK, "2026-01-01").commit()
        repo = ResearchLogRepository(
            context, db.researchLogDao(), db.deletedSyncDao(), prefs, db.habitDao(), TilawahStateRepository(prefs),
            db.dzikirHabitDao()
        )
        completion = DefaultHabitCompletionRepository(
            context, db, db.habitDao(), db.habitCompletionDao(), repo,
            CompletionSyncRepository(db.habitCompletionDao(), db.deletedSyncDao(), prefs), prefs
        )
        for (n in listOf("Subuh", "Dzuhur", "Ashar", "Maghrib", "Isya")) {
            db.habitDao().insertHabit(Habit(name = "Sholat $n", category = "Sholat Fardhu", icon = "", description = ""))
        }
        val store = JadwalSholatTersimpan(prefs)
        store.catatLokasi(-6.2088, 106.8456)
        val hari = (listOf("2026-02-27", "2026-02-28", "2026-03-01", "2026-03-02") +
            (1..12).map { "2026-11-%02d".format(it) }).associate { LocalDate.parse(it) to jadwal }
        store.simpanKalender(-6.2088, 106.8456, wib, 11, hari, LocalDate.parse("2026-02-27"))
    }

    @After
    fun tearDown() = db.close()

    private fun ms(t: String) = LocalDateTime.parse(t).atZone(wib).toInstant().toEpochMilli()
    private suspend fun baris(tanggal: String = t8) = db.researchLogDao().getAll().filter { it.tanggal == tanggal }
    private suspend fun status(tanggal: String = t8) = baris(tanggal).associate { it.namaDetail to it.status }

    @Test
    fun haidMulaiDiTengahAshar_ditanya_belumJadiUdzurBerpenanda(): Unit = runBlocking {
        repo.periodeCuti.mulai(ms("${t8}T16:00"), ms("${t8}T21:00"))
        val hasil = repo.sinkronModeCuti(true, nowMs = ms("${t8}T21:00"))
        assertEquals(mapOf(Detail.MAGHRIB to Status.UDZUR, Detail.ISYA to Status.UDZUR), status())
        assertTrue(baris().all { it.sumberPencatatan == Sumber.OTOMATIS_MODE_CUTI && it.jamPencatatan == null })
        assertEquals(listOf(Detail.ASHAR), hasil.tanyaHaid.map { it.detail })

        assertTrue(repo.jawabBelumSholatSebelumHaid(t8, Detail.ASHAR, nowMs = ms("${t8}T21:01")))
        val ashar = baris().single { it.namaDetail == Detail.ASHAR }
        assertEquals(Status.UDZUR, ashar.status)
        assertEquals(Sumber.KONFIRMASI_MODE_CUTI, ashar.sumberPencatatan)
        assertEquals(ModeCutiPerJam.HAID_DI_TENGAH_WAKTU, ashar.kasusBatasCuti)
        assertEquals(ms("${t8}T21:01"), ashar.jamPencatatan)
        // Sinkron ulang: tidak ditanya lagi, tidak menggandakan.
        val ulang = repo.sinkronModeCuti(true, nowMs = ms("${t8}T21:05"))
        assertTrue(ulang.tanyaHaid.isEmpty())
        assertEquals(0, ulang.berubah)
        assertEquals(3, baris().size)
    }

    @Test
    fun haidMulaiDiTengahAshar_sudah_dikerjakanDenganJamPilihan(): Unit = runBlocking {
        repo.periodeCuti.mulai(ms("${t8}T16:00"), ms("${t8}T21:00"))
        repo.sinkronModeCuti(true, nowMs = ms("${t8}T21:00"))
        assertTrue(completion.catatKonfirmasiModeCuti(t8, Detail.ASHAR, ms("${t8}T15:20")))
        val ashar = baris().single { it.namaDetail == Detail.ASHAR }
        assertEquals(Status.DIKERJAKAN, ashar.status)
        assertEquals(Sumber.KONFIRMASI_MODE_CUTI, ashar.sumberPencatatan)
        assertEquals(ms("${t8}T15:20"), ashar.jamPencatatan)
        assertEquals(ResearchSchema.KeteranganWaktu.TEPAT_WAKTU, ashar.keteranganWaktu)
        assertEquals(18, ashar.selisihMenitDariAdzan)
        assertTrue(repo.sinkronModeCuti(true, nowMs = ms("${t8}T21:05")).tanyaHaid.isEmpty())
    }

    @Test
    fun bugLama_suciDiJamMaghrib_subuhSampaiAsharUdzurDanTerkunci(): Unit = runBlocking {
        repo.periodeCuti.mulai(ms("2026-11-06T10:00"), ms("2026-11-06T10:00"))
        repo.periodeCuti.selesai(ms("${t8}T18:00"), ms("${t8}T18:05"))
        repo.sinkronModeCuti(true, nowMs = ms("${t8}T18:05"))
        assertEquals(
            mapOf(Detail.SUBUH to Status.UDZUR, Detail.DZUHUR to Status.UDZUR, Detail.ASHAR to Status.UDZUR),
            status()
        )
        val asharId = db.habitDao().getFardhuHabits().single { it.name == "Sholat Ashar" }.id
        val maghribId = db.habitDao().getFardhuHabits().single { it.name == "Sholat Maghrib" }.id
        // Kartu yang udzur tidak bisa dicentang (dari jalur mana pun); Maghrib terbuka.
        assertNull(completion.setCompleted(asharId, true, dateKey = t8))
        assertTrue(!completion.markTertinggal(asharId, t8, Sumber.BUKA_APLIKASI))
        assertNotNull(completion.setCompleted(maghribId, true, dateKey = t8))
        assertEquals(Status.DIKERJAKAN, status()[Detail.MAGHRIB])
    }

    @Test
    fun suciDiWaktuAshar_dzuhurDiberiPenanda(): Unit = runBlocking {
        repo.periodeCuti.mulai(ms("2026-11-06T10:00"), ms("2026-11-06T10:00"))
        repo.periodeCuti.selesai(ms("${t8}T16:00"), ms("${t8}T16:30"))
        repo.sinkronModeCuti(true, nowMs = ms("${t8}T16:30"))
        val dzuhur = baris().single { it.namaDetail == Detail.DZUHUR }
        assertEquals(ModeCutiPerJam.SUCI_DI_TENGAH_WAKTU, dzuhur.kasusBatasCuti)
        assertNull(baris().single { it.namaDetail == Detail.SUBUH }.kasusBatasCuti)
        assertNull(status()[Detail.ASHAR])
    }

    @Test
    fun catatanYangAda_tidakDitimpa(): Unit = runBlocking {
        val sholat = { d: String -> SlotRef(IbadahSlot(ResearchSchema.Jenis.SHOLAT_WAJIB, d, null), null) }
        repo.recordDikerjakan(sholat(Detail.DZUHUR), t8, jamPencatatanMs = ms("${t8}T11:50"))
        repo.periodeCuti.mulai(ms("${t8}T11:40"), ms("${t8}T16:00"))
        repo.sinkronModeCuti(true, nowMs = ms("${t8}T16:00"))
        assertEquals(mapOf(Detail.DZUHUR to Status.DIKERJAKAN, Detail.ASHAR to Status.UDZUR), status())
    }

    @Test
    fun salahTekan_periodeDihapus_udzurDanJawabanIkutHilang(): Unit = runBlocking {
        val p = repo.periodeCuti.mulai(ms("${t8}T16:00"), ms("${t8}T21:00"))!!
        repo.sinkronModeCuti(true, nowMs = ms("${t8}T21:00"))
        repo.jawabBelumSholatSebelumHaid(t8, Detail.ASHAR, nowMs = ms("${t8}T21:01"))
        assertEquals(3, baris().size)
        repo.periodeCuti.hapus(p.id)
        repo.sinkronModeCuti(true, nowMs = ms("${t8}T21:02"))
        assertTrue(baris().isEmpty())
        assertEquals(setOf(p.id), repo.periodeCuti.hapusanTertunda())
    }

    @Test
    fun lakiLaki_udzurDibersihkan(): Unit = runBlocking {
        repo.periodeCuti.mulai(ms("${t8}T09:00"), ms("${t8}T21:00"))
        repo.sinkronModeCuti(true, nowMs = ms("${t8}T21:00"))
        assertTrue(baris().isNotEmpty())
        repo.sinkronModeCuti(false, nowMs = ms("${t8}T21:00"))
        assertTrue(baris().isEmpty())
    }

    @Test
    fun barisSebelumModelPerJam_tidakDisentuh(): Unit = runBlocking {
        prefs.edit().putString(ResearchLogRepository.KEY_MODE_CUTI_PER_JAM_SEJAK, "2026-11-08").commit()
        // Udzur per tanggal dari versi lama, 7 Nov (tanpa periode).
        db.researchLogDao().upsert(
            com.islami.Aha.data.model.ResearchLogEntity(
                slotKey = "2026-11-07_sholat_wajib_subuh", tanggal = "2026-11-07", jenisIbadah = "sholat_wajib",
                namaDetail = "subuh", namaDetailAsli = null, status = Status.UDZUR, jumlah = null, jilid = null,
                jamPencatatan = null, sumberPencatatan = null, ownerUid = null, updatedAt = 1L, offsetWaktu = "+07:00"
            )
        )
        repo.sinkronModeCuti(true, nowMs = ms("${t8}T21:00"))
        assertEquals(1, baris("2026-11-07").size)
    }

    @Test
    fun selaraskan_modeCutiLamaTanpaPeriode_mulaiTengahMalamHariPertama(): Unit = runBlocking {
        prefs.edit().remove(ResearchLogRepository.KEY_MODE_CUTI_PER_JAM_SEJAK).commit()
        val zona = ZoneId.systemDefault()
        val hariIni = LocalDate.now(zona)
        repo.selaraskanPeriodeCuti(true, setOf(hariIni.minusDays(1).toString(), hariIni.toString()))
        val p = repo.periodeCuti.aktif()!!
        assertEquals(hariIni.minusDays(1).atStartOfDay(zona).toInstant().toEpochMilli(), p.mulaiMs)
        assertEquals(hariIni.minusDays(2).toString(), prefs.getString(ResearchLogRepository.KEY_MODE_CUTI_PER_JAM_SEJAK, null))
        // Mode Cuti dimatikan di tempat lain: periode diselesaikan.
        repo.selaraskanPeriodeCuti(false, emptySet())
        assertNull(repo.periodeCuti.aktif())
    }

    @Test
    fun ramadan_puasaWajibUdzurBilaHariPuasaTersentuh(): Unit = runBlocking {
        // 1 Maret 2026 jatuh di Ramadan 1447 H.
        db.habitDao().insertHabit(Habit(name = "Puasa Ramadan", category = "Puasa Wajib", icon = "", description = ""))
        repo.periodeCuti.mulai(ms("2026-03-01T14:00"), ms("2026-03-01T20:00"))
        repo.sinkronModeCuti(true, nowMs = ms("2026-03-01T20:00"))
        val puasa = baris("2026-03-01").single { it.jenisIbadah == ResearchSchema.Jenis.PUASA }
        assertEquals(Detail.RAMADAN, puasa.namaDetail)
        assertEquals(Status.UDZUR, puasa.status)
    }

    @Test
    fun tanpaJadwal_udzurDanPeriodeDitandaiJadwalTidakTersedia(): Unit = runBlocking {
        // Tidak ada lokasi / jadwal sama sekali: batas waktu memakai jam bawaan aplikasi.
        prefs.edit().clear().putString(ResearchLogRepository.KEY_MODE_CUTI_PER_JAM_SEJAK, "2026-01-01").commit()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val r = ResearchLogRepository(
            context, db.researchLogDao(), db.deletedSyncDao(), prefs, db.habitDao(), TilawahStateRepository(prefs),
            db.dzikirHabitDao()
        )
        assertNotNull(r.mulaiPeriodeCuti(ms("${t8}T16:00"), ms("${t8}T21:00")))
        assertTrue(r.periodeCuti.semua().single().jadwalBawaan)
        r.sinkronModeCuti(true, nowMs = ms("${t8}T21:00"))
        val udzur = baris().filter { it.status == Status.UDZUR }
        assertTrue(udzur.isNotEmpty())
        assertTrue(udzur.all { it.jadwalTidakTersedia == true })
    }

    @Test
    fun denganJadwal_udzurTanpaPenandaJadwal(): Unit = runBlocking {
        assertNotNull(repo.mulaiPeriodeCuti(ms("${t8}T16:00"), ms("${t8}T21:00")))
        assertTrue(!repo.periodeCuti.semua().single().jadwalBawaan)
        repo.sinkronModeCuti(true, nowMs = ms("${t8}T21:00"))
        assertTrue(baris().isNotEmpty())
        assertTrue(baris().all { it.jadwalTidakTersedia == null })
    }

    @Test
    fun udzurMenyimpanJamAdzan(): Unit = runBlocking {
        repo.periodeCuti.mulai(ms("${t8}T16:00"), ms("${t8}T21:00"))
        repo.sinkronModeCuti(true, nowMs = ms("${t8}T21:00"))
        // Maghrib 17:51, Isya 19:05 (jadwal tersimpan).
        assertEquals(ms("${t8}T17:51"), baris().single { it.namaDetail == Detail.MAGHRIB }.jamAdzan)
        assertEquals(ms("${t8}T19:05"), baris().single { it.namaDetail == Detail.ISYA }.jamAdzan)
        assertTrue(repo.jawabBelumSholatSebelumHaid(t8, Detail.ASHAR, nowMs = ms("${t8}T21:01")))
        assertEquals(ms("${t8}T15:02"), baris().single { it.namaDetail == Detail.ASHAR }.jamAdzan)
    }

    @Test
    fun izinLokasiDitolak_negaraDariJaringan_manualTidakDitimpa(): Unit = runBlocking {
        assertTrue(repo.isiNegaraDariJaringan(1000L, kodeNegara = "id"))
        val d = repo.domisili.baca()!!
        assertEquals("Indonesia", d.negara)
        assertNull(d.kabkota)
        assertEquals(ResearchSchema.Profil.SUMBER_JARINGAN, d.sumber)
        assertTrue(!repo.isiNegaraDariJaringan(2000L, kodeNegara = "id")) // tidak berubah
        repo.simpanDomisiliManual("Jawa Timur", "Kota Kediri", nowMs = 3000L)
        assertTrue(!repo.isiNegaraDariJaringan(4000L, kodeNegara = "my"))
        assertEquals("Kota Kediri", repo.domisili.baca()!!.kabkota)
    }

    /** A3.3: domisili manual tanpa izin lokasi / tanpa lokasi terakhir -> jadwal sholat memakai titik pusat kab/kota (hanya di HP). */
    @Test
    fun domisiliManualTanpaLokasi_jadwalMemakaiTitikPusatKabKota() {
        // Syarat titik pusat dipakai: tanpa izin lokasi (aplikasi uji baru dipasang) atau belum ada lokasi.
        org.junit.Assume.assumeTrue(
            !com.islami.Aha.util.LocationHelper.hasLocationPermission(ApplicationProvider.getApplicationContext<Context>()) ||
                JadwalSholatTersimpan(prefs).lokasiTerakhir() == null
        )
        repo.simpanDomisiliManual("Jawa Timur", "Kota Kediri", nowMs = 3000L)
        val lok = JadwalSholatTersimpan(prefs).lokasiTerakhir()!!
        assertEquals(-7.81, lok.lat, 0.05)
        assertEquals(112.01, lok.lon, 0.05)
        assertEquals(ResearchSchema.Profil.SUMBER_MANUAL, repo.domisili.baca()!!.sumber)
    }
    // ---------- P2.5: kasus batas Mode Cuti dengan jam disuntik ----------
    /** detail -> "status[/kasus_batas]" untuk laporan. */
    private suspend fun ringkas(tanggal: String = t8) =
        baris(tanggal).associate { it.namaDetail to (it.status + (it.kasusBatasCuti?.let { k -> "/$k" } ?: "")) }

    @Test
    fun p25_haidMulaiDiTengahDzuhur(): Unit = runBlocking {
        repo.periodeCuti.mulai(ms("${t8}T12:30"), ms("${t8}T21:00"))
        val hasil = repo.sinkronModeCuti(true, nowMs = ms("${t8}T21:00"))
        android.util.Log.i("P25", "haid mulai 12.30 (tengah Dzuhur): ${ringkas()} tanya=${hasil.tanyaHaid.map { it.detail }}")
        assertEquals(mapOf(Detail.ASHAR to Status.UDZUR, Detail.MAGHRIB to Status.UDZUR, Detail.ISYA to Status.UDZUR), status())
        assertEquals(listOf(Detail.DZUHUR), hasil.tanyaHaid.map { it.detail })
    }

    @Test
    fun p25_haidSelesaiDiTengahAshar(): Unit = runBlocking {
        repo.periodeCuti.mulai(ms("2026-11-06T10:00"), ms("2026-11-06T10:00"))
        repo.periodeCuti.selesai(ms("${t8}T16:00"), ms("${t8}T16:30"))
        repo.sinkronModeCuti(true, nowMs = ms("${t8}T16:30"))
        android.util.Log.i("P25", "suci 16.00 (tengah Ashar): ${ringkas()}")
        assertEquals(mapOf(Detail.SUBUH to Status.UDZUR, Detail.DZUHUR to Status.UDZUR), status())
        assertEquals(ModeCutiPerJam.SUCI_DI_TENGAH_WAKTU, baris().single { it.namaDetail == Detail.DZUHUR }.kasusBatasCuti)
    }

    @Test
    fun p25_haidSelesaiDiTengahIsya(): Unit = runBlocking {
        repo.periodeCuti.mulai(ms("2026-11-06T10:00"), ms("2026-11-06T10:00"))
        repo.periodeCuti.selesai(ms("${t8}T20:00"), ms("${t8}T20:10"))
        repo.sinkronModeCuti(true, nowMs = ms("${t8}T20:10"))
        android.util.Log.i("P25", "suci 20.00 (tengah Isya): ${ringkas()}")
        assertEquals(
            mapOf(Detail.SUBUH to Status.UDZUR, Detail.DZUHUR to Status.UDZUR, Detail.ASHAR to Status.UDZUR, Detail.MAGHRIB to Status.UDZUR),
            status()
        )
        assertEquals(ModeCutiPerJam.SUCI_DI_TENGAH_WAKTU, baris().single { it.namaDetail == Detail.MAGHRIB }.kasusBatasCuti)
    }

    @Test
    fun p25_modeCutiMelewatiTengahMalam(): Unit = runBlocking {
        val t9 = "2026-11-09"
        repo.periodeCuti.mulai(ms("${t8}T20:00"), ms("${t8}T20:00"))
        val hasil = repo.sinkronModeCuti(true, nowMs = ms("${t9}T10:00"))
        android.util.Log.i("P25", "mulai 8 Nov 20.00, kini 9 Nov 10.00: 8=${ringkas()} 9=${ringkas(t9)} tanya=${hasil.tanyaHaid.map { "${it.tanggal}/${it.detail}" }}")
        assertEquals(emptyMap<String?, String>(), status())
        assertEquals(mapOf(Detail.SUBUH to Status.UDZUR), status(t9))
        assertEquals(listOf(Detail.ISYA), hasil.tanyaHaid.map { it.detail })
    }

    // ---------- P1: penolakan di lapisan data ----------
    @Test
    fun p1_repositoryMenolakCentangSebelumJendelaTerbuka(): Unit = runBlocking {
        val dzuhurId = db.habitDao().getFardhuHabits().single { it.name == "Sholat Dzuhur" }.id
        assertNull(completion.setCompleted(dzuhurId, true, dateKey = t8, nowMs = ms("${t8}T11:37")))
        assertNotNull(completion.setCompleted(dzuhurId, true, dateKey = t8, nowMs = ms("${t8}T11:38")))
        val puasa = IbadahSlot(ResearchSchema.Jenis.PUASA, Detail.SENIN_KAMIS, null)
        assertTrue(repo.kunciWaktu(puasa, t8, ms("${t8}T04:02")).terkunci)
        assertTrue(!repo.kunciWaktu(puasa, t8, ms("${t8}T04:03")).terkunci)
        assertTrue(repo.kunciWaktu(puasa, "2026-11-09", ms("${t8}T23:00")).terkunci) // tanggal mendatang
        // Dzikir petang sebelum Ashar ditolak, sesudahnya tercatat.
        assertNull(repo.recordDzikirSession(Detail.DZIKIR_PETANG, "h1", t8, "centang", "petang", nowMs = ms("${t8}T15:01")))
        assertNotNull(repo.recordDzikirSession(Detail.DZIKIR_PETANG, "h1", t8, "centang", "petang", nowMs = ms("${t8}T15:02")))
    }
    // ---------- Q4.4: tahajud/witir/tarawih 00.00-Subuh = tanggal malam sebelumnya ----------
    @Test
    fun q44_sunnahMalamSetelahTengahMalam_tanggalMalamSebelumnya(): Unit = runBlocking {
        for (d in listOf(Detail.TAHAJUD, Detail.WITIR, Detail.TARAWIH)) {
            val slot = IbadahSlot(ResearchSchema.Jenis.SHOLAT_SUNNAH, d, null)
            assertEquals(d, "2026-11-08", repo.tanggalPencatatan(slot, ms("2026-11-09T02:00")))
            assertEquals(d, "2026-11-09", repo.tanggalPencatatan(slot, ms("2026-11-09T04:03"))) // tepat Subuh
            assertTrue(d, !repo.kunciWaktu(slot, "2026-11-08", ms("2026-11-09T02:00")).terkunci)
            // Tercatat dengan tanggal malam itu dan jam sebenarnya.
            repo.recordDikerjakan(SlotRef(slot, null), "2026-11-08", jamPencatatanMs = ms("2026-11-09T02:00"))
        }
        val rows = db.researchLogDao().getAll().filter { it.jenisIbadah == ResearchSchema.Jenis.SHOLAT_SUNNAH }
        assertEquals(listOf("2026-11-08", "2026-11-08", "2026-11-08"), rows.map { it.tanggal })
        assertTrue(rows.all { it.jamPencatatan == ms("2026-11-09T02:00") })
    }
}
