package com.islami.Aha.ui.home

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.islami.Aha.worker.SyncCompletionsWorker
import com.islami.Aha.data.local.AppDatabase
import com.islami.Aha.data.local.HabitCompletionDao
import com.islami.Aha.data.local.HabitDao
import com.islami.Aha.data.local.UserHabitDao
import com.islami.Aha.data.model.HabitCompletionRecord
import com.islami.Aha.data.model.Habit
import com.islami.Aha.data.repository.AuthRepository
import com.islami.Aha.data.repository.FeatureConfigRepository
import com.islami.Aha.data.repository.CompletionSyncRepository
import com.islami.Aha.data.repository.DailyIslamicContentRepository
import com.islami.Aha.domain.model.SunnahHabit
import com.islami.Aha.ui.addhabit.SunnahCategoryType
import com.islami.Aha.ui.shared.SunnahHabitSharedViewModel
import com.islami.Aha.util.LocationHelper
import com.islami.Aha.util.DateUtils
import com.islami.Aha.util.NotificationScheduler
import com.islami.Aha.util.PrayerTimeApiService
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.google.firebase.firestore.FirebaseFirestore
import com.islami.Aha.R
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random
import java.io.IOException
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.text.SimpleDateFormat
import javax.inject.Inject
import com.islami.Aha.util.UserPreferencesManager
import com.islami.Aha.util.GenderProfile
import com.islami.Aha.util.UlasanAha


@HiltViewModel
class HomeViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val appDatabase: AppDatabase,
    private val habitCompletionDao: HabitCompletionDao,
    private val habitDao: HabitDao,
    private val userHabitDao: UserHabitDao,
    private val sharedPreferences: SharedPreferences,
    private val firebaseAuth: FirebaseAuth,
    private val sunnahHabitSharedViewModel: SunnahHabitSharedViewModel,
    private val featureConfigRepository: FeatureConfigRepository,
    private val dailyIslamicContentRepository: DailyIslamicContentRepository,
    private val completionSyncRepository: CompletionSyncRepository,
    private val authRepository: AuthRepository,
    private val researchLogRepository: com.islami.Aha.data.research.ResearchLogRepository,
    private val tilawahState: com.islami.Aha.data.research.TilawahStateRepository,
    private val dzikirHabitRepository: com.islami.Aha.data.dzikir.DzikirHabitRepository,
    private val defaultHabitCompletion: com.islami.Aha.data.repository.DefaultHabitCompletionRepository,
    private val activityStats: com.islami.Aha.data.research.ActivityStatsRepository
) : ViewModel() {
    companion object {
        private const val KEY_PILIH_KOTA_DITAWARKAN = "pilih_kota_jadwal_ditawarkan"
        /** Kota pilihan untuk jadwal (hanya tampilan; titiknya disimpan sebagai lokasi jadwal di HP). */
        private const val KEY_KOTA_JADWAL = "kota_jadwal_pilihan"
        /**
         * Kartu "Lengkapi profil penelitian" tampil bila: setuju ikut penelitian (dengan atau tanpa
         * login), jenis kelamin / usia / kesibukan masih kosong, dan tidak sedang ditunda ("Nanti" =
         * 7 hari). Tanpa jenis kelamin profil penelitian tidak bisa dibuat, sehingga catatannya
         * tertahan di HP dan responden tidak masuk dataset.
         */
        fun perluLengkapiProfil(
            genderKosong: Boolean,
            setujuPenelitian: Boolean?,
            /** Paket 3: umur angka (pengguna lama yang baru punya rentang ditanya lagi). */
            umur: Int?,
            status: com.islami.Aha.util.StatusAktivitas?,
            hariIni: Long,
            ditundaSampai: Long,
            perluKonfirmasiGender: Boolean = false
        ): Boolean = hariIni >= ditundaSampai && (
            // Pengguna dari v1.1.1: jenis kelamin ditegaskan sekali sebelum dikunci.
            perluKonfirmasiGender ||
                (setujuPenelitian == true && (genderKosong || umur == null || status == null))
            )

        /**
         * R6.2: "Apa yang membuat ... tertinggal?" ditanyakan untuk SEMUA sholat wajib (Subuh, Dzuhur/Jumat, Ashar,
         * Maghrib, Isya), baik sesudah tombol Tertinggal maupun sesudah menjawab qadha ([perlu] = true).
         */
        fun pertanyaanAlasan(habit: Habit, detail: String?, perlu: Boolean, tanggal: String? = null): PertanyaanSholat? =
            if (perlu && detail != null && com.islami.Aha.data.jadwal.JendelaSholat.terkaitSholat(detail) != null) {
                PertanyaanSholat.Alasan(habit, tanggal)
            } else null

        /**
         * 1.3.0: peserta yang setuju tetapi masih anonim. Banner "Tautkan akun" sudah selalu tampil,
         * tetapi mudah terlewat; pop-up "Tautkan akun dulu" muncul sendiri paling banyak
         * [AJAKAN_TAUTKAN_MAKS] kali, berjarak [AJAKAN_TAUTKAN_JEDA_HARI] hari, dan tidak bersamaan
         * dengan pop-up "Lengkapi data" (yang juga punya tombol tautkan).
         */
        fun perluAjakanTautkan(perlu: Boolean, popUpLain: Boolean, jumlah: Int, terakhirMs: Long, nowMs: Long): Boolean =
            perlu && !popUpLain && jumlah < AJAKAN_TAUTKAN_MAKS &&
                nowMs - terakhirMs >= AJAKAN_TAUTKAN_JEDA_HARI * 24 * 60 * 60_000L

        const val AJAKAN_TAUTKAN_MAKS = 2
        const val AJAKAN_TAUTKAN_JEDA_HARI = 3L
        private const val KEY_AJAKAN_TAUTKAN_JUMLAH = "ajakan_tautkan_jumlah"
        private const val KEY_AJAKAN_TAUTKAN_TERAKHIR = "ajakan_tautkan_terakhir_ms"

        /** Q2: pop-up "Lengkapi data penelitian": paling banyak [POPUP_DATA_MAKS] kali, jeda [POPUP_DATA_JEDA_HARI] hari. */
        const val POPUP_DATA_MAKS = 3
        const val POPUP_DATA_JEDA_HARI = 3L
        private const val KEY_POPUP_DATA_JUMLAH = "popup_data_penelitian_jumlah"
        private const val KEY_POPUP_DATA_TERAKHIR = "popup_data_penelitian_terakhir_ms"

        /**
         * Q2: peserta yang sudah setuju (biasanya dari versi lama) tetapi umur atau domisili kab/kota masih kosong.
         * Tampil pertama kali langsung; setelah "Nanti" paling cepat 3 hari lagi; paling banyak 3 kali.
         */
        /** R6.1: nama data penelitian yang masih kosong, urut seperti di layar. */
        fun dataPenelitianKosong(umur: Int?, status: com.islami.Aha.util.StatusAktivitas?, kabkota: String?): List<String> =
            listOfNotNull("umur".takeIf { umur == null }, "kesibukan".takeIf { status == null }, "kab/kota".takeIf { kabkota.isNullOrBlank() })

        fun perluPopUpDataPenelitian(
            setuju: Boolean?,
            umur: Int?,
            domisiliKabkota: String?,
            jumlahTampil: Int,
            terakhirTampilMs: Long,
            nowMs: Long
        ): Boolean = setuju == true && (umur == null || domisiliKabkota.isNullOrBlank()) &&
            jumlahTampil < POPUP_DATA_MAKS &&
            (jumlahTampil == 0 || nowMs - terakhirTampilMs >= POPUP_DATA_JEDA_HARI * 24 * 60 * 60 * 1000)

        private const val KEY_IS_LOGGED_IN = "is_logged_in"
        private const val KEY_USER_NAME = "user_name"
        private const val KEY_LENGKAPI_PROFIL_DITUNDA = "lengkapi_profil_ditunda_sampai"
        /** Kartu "Ikut penelitian" disembunyikan sampai hari ini ("Nanti" di kartu = 7 hari). */
        private const val KEY_AJAKAN_KARTU_DITUNDA = "ajakan_penelitian_kartu_ditunda_sampai"
        /** Bottom sheet ajakan: berapa kali sudah tampil, dan disembunyikan sampai hari ini. */
        private const val KEY_SAMBUTAN_PERTAMA = "sambutan_pertama_v1"
        private const val KEY_AJAKAN_SHEET_JUMLAH = "ajakan_penelitian_sheet_jumlah"
        private const val KEY_AJAKAN_SHEET_DITUNDA = "ajakan_penelitian_sheet_ditunda_sampai"
        /** Bottom sheet ajakan paling banyak muncul sekian kali; setelah itu hanya kartu. */
        const val AJAKAN_SHEET_MAKS = 3
        /** "Nanti saja" (atau menutup sheet) menunda sekian hari. */
        const val AJAKAN_SHEET_TUNDA_HARI = 3L
        /** 1.3.1: sheet ajakan ikut penelitian baru muncul setelah sekian hari aktif (kartu di Beranda tetap sejak awal). */
        const val AJAKAN_SHEET_HARI_AKTIF_MIN = 5

        /**
         * Ajakan penelitian untuk pengguna ini, atau null: belum memutuskan (dan umurnya tidak diketahui
         * kurang dari 18) -> [AjakanPenelitian.IKUT]; peserta yang belum punya umur -> LENGKAPI_UMUR.
         * Yang menolak tidak diajak lagi (bisa ikut dari Privasi & Data).
         */
        fun jenisAjakan(setuju: Boolean?, umurBoleh: Boolean, umur: Int?): AjakanPenelitian? = when {
            setuju == null && umurBoleh -> AjakanPenelitian.IKUT
            setuju == true && umur == null -> AjakanPenelitian.LENGKAPI_UMUR
            else -> null
        }

        /** Bottom sheet boleh muncul? Belum [AJAKAN_SHEET_MAKS] kali dan tidak sedang ditunda. */
        fun bolehTampilSheet(jumlah: Int, ditundaSampai: Long, hariIni: Long, hariAktif: Int = AJAKAN_SHEET_HARI_AKTIF_MIN): Boolean =
            jumlah < AJAKAN_SHEET_MAKS && hariIni >= ditundaSampai && hariAktif >= AJAKAN_SHEET_HARI_AKTIF_MIN
        private const val KEY_PRAYER_TIME_SOURCE = "prayer_time_source"
        private const val KEY_PRAYER_TIME_LAST_SYNC_AT = "prayer_time_last_sync_at"
        private const val PRAYER_TIME_SOURCE_DEFAULT = "DEFAULT"
        private const val PRAYER_TIME_SOURCE_API = "API"
        /** Dihitung di HP dari lokasi terakhir (offline, belum ada jadwal tersimpan). */
        private const val PRAYER_TIME_SOURCE_LOKAL = "LOKAL"
        private const val TIME_UPDATE_INTERVAL_MS = 60_000L
        private const val ISLAMIC_CONTENT_ROTATE_INTERVAL_MS = 60_000L
        private const val LOCATION_REFRESH_MIN_INTERVAL_MS = 30_000L
        private const val REFRESH_TIMEOUT_MS = 5_000L
        private const val TARAWIH_DEFAULT_TIME = "20:00"
        private const val DEFAULT_OFFLINE_NOTICE =
            "Mode offline aktif. Data cloud akan disinkronkan saat koneksi stabil."
        private val HHMM_REGEX = Regex("^\\d{2}:\\d{2}$")
        /** Imsak & Terbit terakhir dari API jadwal (sinkron lokasi). */
        private const val KEY_JADWAL_IMSAK = "jadwal_imsak"
        private const val KEY_JADWAL_TERBIT = "jadwal_terbit"
    }

    private var hasFetchedInitialCloudData = false
    private val _uiState = MutableStateFlow(HomeUiState())
    // Dideklarasikan sebelum init: dipakai observeResearchIbadah() yang dipanggil dari init.
    private val todayKeyFlow = MutableStateFlow(DateUtils.getTodayKey())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()
    private var syncHaidhJob: kotlinx.coroutines.Job? = null
    private var lastLocationRefreshAtMs: Long = 0L
    private val authPrefsListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_IS_LOGGED_IN || key == KEY_USER_NAME) {
                refreshAuthState()
            }
        }

    // Dideklarasikan sebelum init: kolektor Mode Cuti di init bisa langsung berjalan (Main.immediate).
    private val modeCutiMutex = kotlinx.coroutines.sync.Mutex()
    private var antreanTanyaHaid: List<com.islami.Aha.data.research.ModeCutiPerJam.SlotWaktu> = emptyList()

    // Dideklarasikan SEBELUM init: init memanggil refreshLocation(), yang bisa langsung memakai jadwal
    // tersimpan (properti yang dideklarasikan sesudah init masih null saat itu -> NPE).
    private val jadwalTersimpan by lazy { com.islami.Aha.data.jadwal.JadwalSholatTersimpan(sharedPreferences) }
    /** Q4: habit bawaan yang dicatat untuk malam sebelumnya (diisi hitungKunciKartu). Sebelum init: lihat atas. */
    private val tanggalDefaultBaru = mutableMapOf<Int, String>()

    init {
        featureConfigRepository.refresh()
        refreshAuthState()
        restorePrayerTimeSyncState()
        sharedPreferences.registerOnSharedPreferenceChangeListener(authPrefsListener)
        resetDefaultHabitsIfNewDay()
        seedDataIfNeeded()
        ensureRamadanFeatureHabits()
        launchSafely("syncCloudDataOnStartup") {
            handleAccountBoundaryBeforeSync()
            val syncStatuses = listOf(
                sunnahHabitSharedViewModel.syncFromCloudIfLoggedInAwait(),
                completionSyncRepository.restoreFromCloud(),
                completionSyncRepository.syncPendingRecords(),
                researchLogRepository.restoreFromCloudIfNeeded()
            )
            tilawahState.syncOnLogin()
            dzikirHabitRepository.syncOnLogin()
            researchLogRepository.pulihkanProfilDariServer()
            researchLogRepository.scheduleUpload()
            syncTodayCompletionsToUiState()
            val firstIssue = syncStatuses.firstOrNull { it.hasIssue }?.userMessage
            if (firstIssue.isNullOrBlank()) {
                clearSyncNotice()
            } else {
                showSyncNotice(firstIssue)
            }
        }
        loadHabits()
        observeResearchIbadah()
        observePermintaanNotifikasi()
        launchSafely("leburDzikirSetelahSholat") { dzikirHabitRepository.leburDzikirSetelahSholat() }
        putaranBaruPopUpData()
        hitungLengkapiProfil()
        hitungPengingatCatat()
        startPeriodicHomeUpdates()
        perbaruiDomisiliGps()
        loadDailyIslamicContent()
        
        viewModelScope.launch {
            kotlinx.coroutines.flow.combine(
                UserPreferencesManager.ageRange,
                UserPreferencesManager.umur,
                UserPreferencesManager.statusAktivitas,
                UserPreferencesManager.gender
            ) { _, _, _, _ -> }.collect { hitungLengkapiProfil() }
        }

        // Mode Cuti per jam (Paket 2) -> baris "udzur" per waktu sholat: disamakan setiap status Mode Cuti,
        // tanggal haid, atau jenis kelamin berubah (termasuk saat aplikasi dibuka), lalu tiap menit selama
        // Mode Cuti aktif (lihat updateCurrentTimeAndPrayerInfo).
        viewModelScope.launch {
            kotlinx.coroutines.flow.combine(
                UserPreferencesManager.haidhDates,
                UserPreferencesManager.gender,
                UserPreferencesManager.isHaidhMode
            ) { _, _, _ -> }
                .collect { jalankanSinkronModeCuti() }
        }

        // showGenderPrompt logic removed as requested
        viewModelScope.launch {
            UserPreferencesManager.isJumatEnabled.collect { enabled ->
                _uiState.update { it.copy(isJumatEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            UserPreferencesManager.isHaidhMode.collect { enabled ->
                _uiState.update { it.denganModeCuti(enabled) }
            }
        }
        viewModelScope.launch {
            UserPreferencesManager.gender.collect { gender ->
                _uiState.update { it.copy(genderProfile = gender) }
            }
        }
        refreshLocation()

        // Observe changes from SunnahHabitSharedViewModel
        launchSafely("observeSunnahHabits") {
            sunnahHabitSharedViewModel.sunnahHabits.collect { newSunnahHabits ->
                _uiState.update { it.copy(sunnahHabits = newSunnahHabits) }
            }
        }

        launchSafely("observeFeatureConfig") {
            featureConfigRepository.featureConfig.collect { config ->
                val previousState = _uiState.value
                ensureRamadanFeatureHabits(config)
                _uiState.update { current ->
                    val updated = current.copy(
                        puasaWajibRamadanEnabled = config.puasaWajibRamadanEnabled,
                        ramadanScheduleByLocationEnabled = config.ramadanScheduleByLocationEnabled,
                        sholatTarawihEnabled = config.sholatTarawihEnabled,
                        fardhuScheduleByLocationEnabled = config.fardhuScheduleByLocationEnabled
                    )
                    updated.copy(
                        selectedSubTabIndex = normalizeSelectedSubTabIndex(updated)
                    )
                }

                val wasFardhuApiEnabled = previousState.fardhuScheduleByLocationEnabled
                val isFardhuApiEnabled = config.fardhuScheduleByLocationEnabled
                when {
                    wasFardhuApiEnabled && !isFardhuApiEnabled -> {
                        launchSafely("disableFardhuScheduleByLocation") {
                            refreshLocation(force = true)
                        }
                    }

                    !wasFardhuApiEnabled && isFardhuApiEnabled -> {
                        refreshLocation(force = true)
                    }
                }
            }
        }

        launchSafely("syncIslamicContent") {
            val changed = dailyIslamicContentRepository.syncFromCloudIfAvailable()
            if (changed) {
                val content = dailyIslamicContentRepository.getDailyContent()
                val showHadith = Random.nextBoolean()
                val motivation = resolveMotivationContent(
                    showHadith = showHadith,
                    hadithText = content.hadithText,
                    hadithSource = content.hadithSource,
                    surahMeaning = content.surahMeaning,
                    surahReference = content.surahReference
                )
                _uiState.update {
                    it.copy(
                        hadithText = content.hadithText,
                        hadithSource = content.hadithSource,
                        surahMeaning = content.surahMeaning,
                        surahReference = content.surahReference,
                        showHadithContent = showHadith,
                        motivationalQuote = motivation.first,
                        quoteSource = motivation.second
                    )
                }
            }
            clearSyncNotice()
        }
    }

    override fun onCleared() {
        sharedPreferences.unregisterOnSharedPreferenceChangeListener(authPrefsListener)
        super.onCleared()
    }

    /** 1.3.0: kartu "Minggu ini" dari catatan sholat fardhu di HP (lihat [RingkasanMinggu]). */
    private suspend fun perbaruiRingkasanMinggu() {
        val hariIni = DateUtils.hariIni()
        val (awal, akhir) = RingkasanMinggu.rentangBaca(hariIni)
        val tanggal = appDatabase.habitCompletionDao().getRecordsBetween(awal.toString(), akhir.toString())
            .filter { it.category == RingkasanMinggu.KATEGORI_FARDHU }
            .mapNotNull { runCatching { java.time.LocalDate.parse(it.dateKey) }.getOrNull() }
        _uiState.update { it.copy(ringkasanMinggu = RingkasanMinggu.hitung(tanggal, hariIni)) }
    }

    private suspend fun syncTodayCompletionsToUiState() {
        val todayKey = DateUtils.getTodayKey()
        val todayRecords = appDatabase.habitCompletionDao().getRecordsForDate(todayKey)
        val completedHabitKeys = todayRecords.map { it.habitKey }.toSet()

        appDatabase.withTransaction {
            val allHabits = habitDao.getHabitsSnapshot()
            for (habit in allHabits) {
                val habitKey = "default_${habit.id}"
                val isCompletedInDb = completedHabitKeys.contains(habitKey)
                if (habit.isCompleted != isCompletedInDb) {
                    habitDao.updateHabit(habit.copy(isCompleted = isCompletedInDb))
                }
            }
        }
    }

    private fun restorePrayerTimeSyncState() {
        _uiState.update {
            it.copy(
                jadwalImsak = sharedPreferences.getString(KEY_JADWAL_IMSAK, null).orEmpty(),
                jadwalTerbit = sharedPreferences.getString(KEY_JADWAL_TERBIT, null).orEmpty()
            )
        }
        val source = sharedPreferences.getString(
            KEY_PRAYER_TIME_SOURCE,
            PRAYER_TIME_SOURCE_DEFAULT
        ).orEmpty().ifBlank { PRAYER_TIME_SOURCE_DEFAULT }
        val lastSyncAtMs = sharedPreferences.getLong(KEY_PRAYER_TIME_LAST_SYNC_AT, 0L)

        if (!sharedPreferences.contains(KEY_PRAYER_TIME_SOURCE)) {
            sharedPreferences.edit()
                .putString(KEY_PRAYER_TIME_SOURCE, PRAYER_TIME_SOURCE_DEFAULT)
                .apply()
        }

        _uiState.update {
            it.copy(
                prayerTimeSource = source,
                prayerTimeLastSyncAtMs = lastSyncAtMs,
                prayerTimeStatusText = buildPrayerTimeStatusText(source, lastSyncAtMs)
            )
        }
    }

    private fun markPrayerTimeSyncedFromApi() {
        val syncedAt = System.currentTimeMillis()
        sharedPreferences.edit()
            .putString(KEY_PRAYER_TIME_SOURCE, PRAYER_TIME_SOURCE_API)
            .putLong(KEY_PRAYER_TIME_LAST_SYNC_AT, syncedAt)
            .apply()
        _uiState.update {
            it.copy(
                prayerTimeSource = PRAYER_TIME_SOURCE_API,
                prayerTimeLastSyncAtMs = syncedAt,
                prayerTimeStatusText = buildPrayerTimeStatusText(
                    source = PRAYER_TIME_SOURCE_API,
                    lastSyncAtMs = syncedAt
                )
            )
        }
    }

    private fun markPrayerTimeUsingDefault() {
        sharedPreferences.edit()
            .putString(KEY_PRAYER_TIME_SOURCE, PRAYER_TIME_SOURCE_DEFAULT)
            .putLong(KEY_PRAYER_TIME_LAST_SYNC_AT, 0L)
            .apply()
        _uiState.update {
            it.copy(
                prayerTimeSource = PRAYER_TIME_SOURCE_DEFAULT,
                prayerTimeLastSyncAtMs = 0L,
                prayerTimeStatusText = buildPrayerTimeStatusText(
                    source = PRAYER_TIME_SOURCE_DEFAULT,
                    lastSyncAtMs = 0L
                )
            )
        }
    }

    private fun buildPrayerTimeStatusText(source: String, lastSyncAtMs: Long): String {
        return if (source == PRAYER_TIME_SOURCE_API) {
            if (lastSyncAtMs <= 0L) {
                "Jadwal sholat: API wilayah"
            } else {
                val formatter = SimpleDateFormat("dd MMM yyyy HH:mm", Locale.forLanguageTag("id-ID"))
                val formattedTime = formatter.format(Date(lastSyncAtMs))
                "Jadwal sholat: sinkron $formattedTime"
            }
        } else if (source == PRAYER_TIME_SOURCE_LOKAL) {
            "Jadwal sholat: dihitung di HP (offline)"
        } else {
            "Jadwal sholat: perkiraan zona waktu HP"
        }
    }

    private fun markPrayerTimeComputedLocally() {
        sharedPreferences.edit().putString(KEY_PRAYER_TIME_SOURCE, PRAYER_TIME_SOURCE_LOKAL).apply()
        _uiState.update {
            it.copy(
                prayerTimeSource = PRAYER_TIME_SOURCE_LOKAL,
                prayerTimeStatusText = buildPrayerTimeStatusText(PRAYER_TIME_SOURCE_LOKAL, it.prayerTimeLastSyncAtMs)
            )
        }
    }


    /**
     * Tanpa lokasi saat ini (izin ditolak / GPS mati / lokasi belum pernah ada): pakai jadwal
     * tersimpan atau hitungan lokal dari lokasi terakhir. Mengembalikan false bila keduanya tidak ada.
     */
    private suspend fun terapkanJadwalTanpaLokasi(): Boolean {
        // P2.1: tanpa lokasi & kota pilihan = jadwal perkiraan zona HP (lengkap, termasuk terbit), bukan jam bawaan.
        val hariIni = com.islami.Aha.util.DateUtils.hariIni()
        val hasil = jadwalTersimpan.untukTanggalAtauPerkiraan(hariIni)
        terapkanJadwal(hasil.keFardhuTimesHp(hariIni))
        when (hasil.sumber) {
            com.islami.Aha.data.jadwal.JadwalSholatTersimpan.Sumber.HITUNG_LOKAL -> markPrayerTimeComputedLocally()
            com.islami.Aha.data.jadwal.JadwalSholatTersimpan.Sumber.PERKIRAAN -> markPrayerTimeUsingDefault()
            com.islami.Aha.data.jadwal.JadwalSholatTersimpan.Sumber.TERSIMPAN -> Unit
        }
        updateCurrentTimeAndPrayerInfo()
        return true
    }

    private fun com.islami.Aha.data.jadwal.JadwalHari.keFardhuTimes() = PrayerTimeApiService.FardhuTimes(
        imsak = imsak, subuh = subuh, dzuhur = dzuhur, ashar = ashar, maghrib = maghrib, isya = isya, terbit = terbit
    )

    /**
     * Jam kartu, pengingat, dan teks Beranda selalu jam dinding HP. Jadwal tersimpan memakai zona lokasinya;
     * bila berbeda (lokasi lama dari zona lain), jamnya dikonversi agar sama dengan kunci kartu dan
     * notifikasi bertahap, dan pengguna diberi tahu bahwa lokasinya perlu diperbarui.
     */
    private fun com.islami.Aha.data.jadwal.JadwalSholatTersimpan.Hasil.keFardhuTimesHp(
        tanggal: java.time.LocalDate
    ): PrayerTimeApiService.FardhuTimes = keFardhuTimesHp(jadwal, zona, tanggal)

    private fun keFardhuTimesHp(
        jadwal: com.islami.Aha.data.jadwal.JadwalHari,
        zona: java.time.ZoneId,
        tanggal: java.time.LocalDate
    ): PrayerTimeApiService.FardhuTimes {
        val zonaHp = java.time.ZoneId.systemDefault()
        val hp = jadwal.keZona(zona, zonaHp, tanggal)
        if (hp != jadwal) {
            showSyncNotice(
                "Lokasi tersimpan memakai zona waktu lain (${zona.id}). Jadwal ditampilkan dalam jam HP-mu; " +
                    "nyalakan lokasi atau pilih kota agar jadwalnya sesuai tempatmu sekarang."
            )
        }
        return hp.keFardhuTimes()
    }

    private fun seedDataIfNeeded() {
        launchSafely("seedDataIfNeeded") {
            val count = habitDao.getHabitCount()
            if (count == 0) {
                habitDao.insertAll(resolveDefaultHabits())
                // Pertama dibuka: jam bawaan seed baru masuk SETELAH jadwal diterapkan (seed menunggu Firestore),
                // sehingga sebagian kartu memakai jam bawaan. Terapkan ulang jadwal tanggal ini (P3, 23 Nov 2026).
                if (!com.islami.Aha.util.LocationHelper.hasLocationPermission(context)) terapkanJadwalTanpaLokasi()
                else refreshLocation(force = true)
            }
            ensureFardhuTimesFallback()
            sharedPreferences.edit().putBoolean("hasSeeded", true).apply()
        }
    }

    private suspend fun handleAccountBoundaryBeforeSync() {
        val currentUid = firebaseAuth.currentUser?.uid
        val lastActiveUid = sharedPreferences.getString(AuthRepository.KEY_LAST_ACTIVE_USER_UID, null)

        when {
            currentUid.isNullOrBlank() -> {
                sharedPreferences.edit().remove(AuthRepository.KEY_LAST_ACTIVE_USER_UID).apply()
            }
            !lastActiveUid.isNullOrBlank() && lastActiveUid != currentUid -> {
                clearUserScopedLocalTrackerData()
                researchLogRepository.clearRowsNotOwnedBy(currentUid)
                sharedPreferences.edit()
                    .putString(AuthRepository.KEY_LAST_ACTIVE_USER_UID, currentUid)
                    .apply()
            }
            else -> {
                sharedPreferences.edit()
                    .putString(AuthRepository.KEY_LAST_ACTIVE_USER_UID, currentUid)
                    .apply()
            }
        }
    }

    private suspend fun clearUserScopedLocalTrackerData() {
        userHabitDao.getActiveReminderHabits().forEach { habit ->
            NotificationScheduler.cancelHabitReminder(context, habit.id)
        }
        appDatabase.withTransaction {
            userHabitDao.deleteAll()
            habitCompletionDao.deleteAll()
            habitDao.resetTrackerState()
        }
    }

    private suspend fun ensureFardhuTimesFallback() {
        // Cleanup corrupted "Sholat Jumat" bug in database
        val allFardhu = habitDao.getFardhuHabits()
        val corruptedJumat = allFardhu.find { it.name == "Sholat Jumat" }
        if (corruptedJumat != null) {
            // Restore its name to Sholat Dzuhur
            habitDao.updateHabit(corruptedJumat.copy(name = "Sholat Dzuhur"))
            
            // Delete any duplicate "Sholat Dzuhur" that might have been inserted later
            val duplicates = allFardhu.filter { it.name == "Sholat Dzuhur" }
            duplicates.forEach { dup ->
                if (dup.id > corruptedJumat.id) {
                    habitDao.deleteHabit(dup)
                }
            }
        }

        val fallbackHabits = fallbackFardhuHabits()
        val existingByName = habitDao.getFardhuHabits().associateBy { it.name }

        fallbackHabits.forEach { fallbackHabit ->
            val existing = existingByName[fallbackHabit.name]
            when {
                existing == null -> habitDao.insertHabit(fallbackHabit)
                !HHMM_REGEX.matches(existing.time) -> {
                    habitDao.updateFardhuTimeByName(fallbackHabit.name, fallbackHabit.time)
                }
            }
        }
    }

    private suspend fun applyDefaultFardhuTimes() {
        fallbackFardhuHabits().forEach { fallbackHabit ->
            habitDao.updateFardhuTimeByName(fallbackHabit.name, fallbackHabit.time)
        }
    }

    private suspend fun resolveDefaultHabits(): List<Habit> {
        val firestore = runCatching { FirebaseFirestore.getInstance() }.getOrNull()
        val cloudFardhuHabits = if (firestore != null) {
            fetchCompleteFardhuHabitsFromFirestore(
                firestore = firestore,
                onError = { error ->
                    runCatching { com.islami.Aha.util.logCrashlyticsSafe(error) }
                }
            )
        } else {
            emptyList()
        }
        return if (cloudFardhuHabits.isNotEmpty()) cloudFardhuHabits else fallbackFardhuHabits()
    }

    private fun ensureRamadanFeatureHabits(config: com.islami.Aha.data.repository.AppFeatureConfig? = null) {
        launchSafely("ensureRamadanFeatureHabits") {
            val activeConfig = config ?: featureConfigRepository.featureConfig.value
            if (activeConfig.puasaWajibRamadanEnabled) {
                ensureHabitExists(
                    name = "Puasa Ramadan",
                    category = "Puasa Wajib",
                    icon = "plate",
                    description = "Puasa wajib di bulan Ramadan",
                    time = "",
                    reminderEnabled = false
                )
            }
            if (activeConfig.sholatTarawihEnabled) {
                ensureHabitExists(
                    name = "Sholat Tarawih",
                    category = "Sholat Tarawih",
                    icon = "moon",
                    description = "Sholat malam berjamaah di bulan Ramadan",
                    time = TARAWIH_DEFAULT_TIME,
                    reminderEnabled = true
                )
            }
        }
    }

    private suspend fun ensureHabitExists(
        name: String,
        category: String,
        icon: String,
        description: String,
        time: String,
        reminderEnabled: Boolean
    ) {
        val exists = habitDao.getHabitsSnapshot().any { it.name == name && it.category == category }
        if (exists) return
        habitDao.insertHabit(
            Habit(
                name = name,
                category = category,
                icon = icon,
                description = description,
                time = time,
                isReminderEnabled = reminderEnabled
            )
        )
    }

    private fun normalizeSelectedSubTabIndex(state: HomeUiState): Int {
        val maxIndex = (state.subTabCategories.size - 1).coerceAtLeast(0)
        return state.selectedSubTabIndex.coerceIn(0, maxIndex)
    }

    private fun loadHabits() {
        launchSafely("loadHabits") {
            habitDao.getHabits().collect { habits ->
                _uiState.update { currentState ->
                    currentState.copy(
                        isLoading = false,
                        allHabits = habits,
                        gregorianDate = getGregorianDateFormatted(),
                        hijriDate = getHijriDateFormatted()
                    )
                }
                // Centang/batal centang mengubah daftar habit: ringkasan minggu ikut diperbarui.
                runCatching { perbaruiRingkasanMinggu() }
                // Recompute immediately when habits/times change so next-prayer info
                // appears without waiting for the next periodic tick.
                updateCurrentTimeAndPrayerInfo()
            }
        }
    }

    private fun loadDailyIslamicContent() {
        launchSafely("loadDailyIslamicContent") {
            val content = dailyIslamicContentRepository.getDailyContent()
            val showHadith = Random.nextBoolean()
            val motivation = resolveMotivationContent(
                showHadith = showHadith,
                hadithText = content.hadithText,
                hadithSource = content.hadithSource,
                surahMeaning = content.surahMeaning,
                surahReference = content.surahReference
            )
            _uiState.update {
                it.copy(
                    hadithText = content.hadithText,
                    hadithSource = content.hadithSource,
                    surahMeaning = content.surahMeaning,
                    surahReference = content.surahReference,
                    showHadithContent = showHadith,
                    motivationalQuote = motivation.first,
                    quoteSource = motivation.second
                )
            }
        }
    }

    private fun startPeriodicHomeUpdates() {
        launchSafely("startPeriodicHomeUpdates") {
            var lastContentRotateAtMs = System.currentTimeMillis()
            while (currentCoroutineContext().isActive) {
                updateCurrentTimeAndPrayerInfo()
                todayKeyFlow.value = DateUtils.getTodayKey()
                val nowMs = System.currentTimeMillis()
                if (nowMs - lastContentRotateAtMs >= ISLAMIC_CONTENT_ROTATE_INTERVAL_MS) {
                    rotateIslamicContentIfAvailable()
                    lastContentRotateAtMs = nowMs
                }
                delay(calculateDelayUntilNextMinute(nowMs))
            }
        }
    }

    /** Paket 1: jendela waktu sholat & dzikir setelah sholat hari ini (dari jadwal tersimpan / hitung lokal). */
    private fun muatJendelaSholat() {
        val today = DateUtils.getTodayKey()
        val detail = listOf(
            com.islami.Aha.data.research.ResearchSchema.Detail.SUBUH,
            com.islami.Aha.data.research.ResearchSchema.Detail.DZUHUR,
            com.islami.Aha.data.research.ResearchSchema.Detail.JUMAT,
            com.islami.Aha.data.research.ResearchSchema.Detail.ASHAR,
            com.islami.Aha.data.research.ResearchSchema.Detail.MAGHRIB,
            com.islami.Aha.data.research.ResearchSchema.Detail.ISYA
        )
        val sholat = detail.mapNotNull { d -> researchLogRepository.jendelaSholat(d, today)?.let { d to it } }.toMap()
        val dzikir = detail.mapNotNull { d -> researchLogRepository.jendelaDzikirSetelah(d, today)?.let { d to it } }.toMap()
        val now = System.currentTimeMillis()
        val (kunci, tanggalSunnah) = hitungKunciKartu(_uiState.value, today, now)
        val perkiraan = runCatching {
            researchLogRepository.sumberJadwal(java.time.LocalDate.parse(today)) ==
                com.islami.Aha.data.jadwal.JadwalSholatTersimpan.Sumber.PERKIRAAN
        }.getOrDefault(false)
        _uiState.update {
            it.copy(
                jendelaSholat = sholat, jendelaDzikirSetelah = dzikir, nowMs = now,
                kunciKartu = kunci, tanggalSunnah = tanggalSunnah, jadwalPerkiraan = perkiraan,
                tanggalDefault = tanggalDefaultBaru.toMap(),
                selesaiMalam = it.selesaiMalam.filter { id -> id in tanggalDefaultBaru }.toSet(),
                tawarkanPilihKota = perkiraan && !sharedPreferences.getBoolean(KEY_PILIH_KOTA_DITAWARKAN, false)
            )
        }
        muatSelesaiMalam(tanggalDefaultBaru.toMap())
    }

    /**
     * P1: kartu yang jendela waktunya belum terbuka (kunci -> saat terbuka) dan tanggal pencatatan sunnah
     * yang bukan hari ini. Aturannya di [com.islami.Aha.data.jadwal.JendelaIbadah]; repository juga menolak.
     */

    /** Q4: status catatan malam sebelumnya untuk kartu di [HomeUiState.tanggalDefault] (dibaca dari Room). */
    private fun muatSelesaiMalam(tanggal: Map<Int, String>) {
        if (tanggal.isEmpty()) return
        launchSafely("muatSelesaiMalam") {
            val selesai = tanggal.filter { (id, t) -> defaultHabitCompletion.isCompletedOn(id, t) }.keys
            _uiState.update { it.copy(selesaiMalam = selesai) }
        }
    }

    private fun hitungKunciKartu(s: HomeUiState, today: String, now: Long): Pair<Map<String, Long>, Map<String, String>> {
        val kunci = mutableMapOf<String, Long>()
        val tanggalSunnah = mutableMapOf<String, String>()
        tanggalDefaultBaru.clear()
        fun catat(k: String, slot: com.islami.Aha.data.research.IbadahSlot?, tanggal: String) {
            val st = researchLogRepository.kunciWaktu(slot, tanggal, now)
            if (st is com.islami.Aha.data.jadwal.JendelaIbadah.Status.Terkunci) st.bukaMs?.let { kunci[k] = it }
        }
        s.allHabits.forEach { h ->
            val slot = com.islami.Aha.data.research.ResearchMapping.fromDefaultHabit(h.name, h.category)
            val tanggal = researchLogRepository.tanggalPencatatan(slot, now)
            if (tanggal != today) tanggalDefaultBaru[h.id] = tanggal
            catat("default_${h.id}", slot, tanggal)
        }
        s.sunnahHabits.forEach { h ->
            val slot = com.islami.Aha.data.research.ResearchMapping.fromSunnahHabit(h.name, h.category.name)
            val tanggal = researchLogRepository.tanggalPencatatan(slot, now)
            if (tanggal != today) tanggalSunnah[h.id] = tanggal
            catat("sunnah_${h.id}", slot, tanggal)
        }
        s.dzikirHabits.forEach { d ->
            catat("dzikir_${d.id}", com.islami.Aha.data.research.IbadahSlot(com.islami.Aha.data.research.ResearchSchema.Jenis.DZIKIR, d.slug, null), today)
        }
        return kunci to tanggalSunnah
    }

    /** P2.1: tawaran "Pilih kota untuk jadwal sholat" ditutup (dipilih atau dilewati); tidak ditawarkan lagi. */
    fun tutupTawaranPilihKota() {
        sharedPreferences.edit().putBoolean(KEY_PILIH_KOTA_DITAWARKAN, true).apply()
        _uiState.update { it.copy(tawarkanPilihKota = false) }
    }

    /** P2.1: kota pilihan untuk jadwal sholat (hanya di HP, tidak dikirim). */
    fun pilihKotaJadwal(provinsi: String, kabkota: String) {
        val titik = com.islami.Aha.data.domisili.WilayahIndonesia.muat(context).titik(provinsi, kabkota) ?: return
        jadwalTersimpan.catatLokasi(titik.lat, titik.lon)
        sharedPreferences.edit().putString(KEY_KOTA_JADWAL, "$kabkota, $provinsi").apply()
        tutupTawaranPilihKota()
        launchSafely("terapkanJadwalKotaPilihan") {
            terapkanJadwalTanpaLokasi()
            updateCurrentTimeAndPrayerInfo()
        }
    }

    private fun updateCurrentTimeAndPrayerInfo() {
        runCatching { muatJendelaSholat() }.onFailure { runCatching { com.islami.Aha.util.logCrashlyticsSafe(it) } }
        if (perluSinkronModeCutiTiapMenit(System.currentTimeMillis())) viewModelScope.launch { jalankanSinkronModeCuti() }
        val now = Calendar.getInstance()
        val prayerInfo = calculateNextPrayerInfo(now, _uiState.value.allHabits)
        val berikutnya = sholatBerikutnya(now, _uiState.value.allHabits)
        val newCurrentTime = getCurrentTimeFormatted()
        _uiState.update { current ->
            val nextRamadanStatus = resolveRamadanStatusText(
                now = now,
                isRamadanMonth = current.isRamadanMonth,
                ramadanScheduleEnabled = current.ramadanScheduleByLocationEnabled,
                imsakTime = current.ramadanImsakTime,
                iftarTime = current.ramadanIftarTime
            )
            if (
                current.currentTime == newCurrentTime &&
                current.nextPrayerName == prayerInfo.first &&
                current.nextPrayerTimeRemaining == prayerInfo.second &&
                current.nextPrayerProgress == prayerInfo.third &&
                current.nextPrayerMenit == (berikutnya?.third ?: -1) &&
                current.nextPrayerJam == berikutnya?.second.orEmpty() &&
                current.ramadanStatusText == nextRamadanStatus
            ) {
                current
            } else {
                current.copy(
                    currentTime = newCurrentTime,
                    nextPrayerName = prayerInfo.first,
                    nextPrayerTimeRemaining = prayerInfo.second,
                    nextPrayerProgress = prayerInfo.third,
                    nextPrayerJam = berikutnya?.second.orEmpty(),
                    nextPrayerMenit = berikutnya?.third ?: -1,
                    ramadanStatusText = nextRamadanStatus
                )
            }
        }
    }

    private fun resolveRamadanStatusText(
        now: Calendar,
        isRamadanMonth: Boolean,
        ramadanScheduleEnabled: Boolean,
        imsakTime: String,
        iftarTime: String
    ): String {
        if (!isRamadanMonth || !ramadanScheduleEnabled) return ""
        val imsak = parseHourMinute(imsakTime) ?: return ""
        val iftar = parseHourMinute(iftarTime) ?: return ""
        val nowMinutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        val imsakMinutes = imsak.first * 60 + imsak.second
        val iftarMinutes = iftar.first * 60 + iftar.second
        return when {
            nowMinutes < imsakMinutes -> {
                "Imsak dalam ${formatRemainingTime(imsakMinutes - nowMinutes)}"
            }
            nowMinutes < iftarMinutes -> {
                "Berbuka dalam ${formatRemainingTime(iftarMinutes - nowMinutes)}"
            }
            else -> "Waktu berbuka telah tiba"
        }
    }

    private fun formatRemainingTime(totalMinutes: Int): String {
        val safe = totalMinutes.coerceAtLeast(0)
        val hours = safe / 60
        val minutes = safe % 60
        return if (hours > 0) "$hours jam $minutes menit" else "$minutes menit"
    }

    private fun rotateIslamicContentIfAvailable() {
        _uiState.update { current ->
            val canRotate = current.hadithSource.isNotBlank() && current.surahReference.isNotBlank()
            if (!canRotate) {
                current
            } else {
                val nextShowHadith = !current.showHadithContent
                val motivation = resolveMotivationContent(
                    showHadith = nextShowHadith,
                    hadithText = current.hadithText,
                    hadithSource = current.hadithSource,
                    surahMeaning = current.surahMeaning,
                    surahReference = current.surahReference
                )
                current.copy(
                    showHadithContent = nextShowHadith,
                    motivationalQuote = motivation.first,
                    quoteSource = motivation.second
                )
            }
        }
    }

    private fun calculateDelayUntilNextMinute(nowMs: Long): Long {
        val elapsedWithinWindow = nowMs % TIME_UPDATE_INTERVAL_MS
        return if (elapsedWithinWindow == 0L) TIME_UPDATE_INTERVAL_MS
        else TIME_UPDATE_INTERVAL_MS - elapsedWithinWindow
    }

    private fun resolveMotivationContent(
        showHadith: Boolean,
        hadithText: String,
        hadithSource: String,
        surahMeaning: String,
        surahReference: String
    ): Pair<String, String> {
        return if (showHadith) {
            hadithText to hadithSource
        } else {
            surahMeaning to surahReference
        }
    }

    fun toggleHabitCompletion(habit: Habit) {
        // P1: kartu yang jendela waktunya belum terbuka (repository juga menolak).
        if (!habit.isCompleted) _uiState.value.terbukaPukul(habit)?.let { jam ->
            showSnackbar(com.islami.Aha.ui.home.components.teksPesanTerkunci(habit.name.removePrefix("Sholat "), jam))
            return
        }
        val state = _uiState.value
        if (!habit.isCompleted && state.detailSholat(habit) != null) {
            when (state.copy(nowMs = System.currentTimeMillis()).posisiSholat(habit)) {
                // UI sudah mengunci kartu; pengaman bila menit berganti di antara render dan ketukan.
                com.islami.Aha.data.jadwal.JendelaSholat.Posisi.BELUM_MASUK -> {
                    showSnackbar("Waktu ${habit.name.removePrefix("Sholat ")} belum masuk")
                    return
                }
                com.islami.Aha.data.jadwal.JendelaSholat.Posisi.SUDAH_HABIS -> {
                    _uiState.update { it.copy(pertanyaanSholat = PertanyaanSholat.Terlambat(habit)) }
                    return
                }
                else -> Unit
            }
        }
        centangSholat(habit, jawabanTerlambat = null)
    }

    /** Paket 1: jawaban "Kapan kamu sholat ...?" (dicatat_terlambat / qadha). Qadha lanjut ke pertanyaan alasan. */
    fun jawabSholatTerlambat(habit: Habit, jawaban: String) {
        val qadha = jawaban == com.islami.Aha.data.research.ResearchSchema.KeteranganWaktu.QADHA
        val tanggal = (_uiState.value.pertanyaanSholat as? PertanyaanSholat.Terlambat)?.tanggal
        _uiState.update { it.copy(pertanyaanSholat = pertanyaanAlasan(habit, _uiState.value.detailSholat(habit), qadha, tanggal)) }
        centangSholat(habit, jawabanTerlambat = jawaban, tanggalPaksa = tanggal)
    }

    /** Paket 1: jawaban alasan (sesudah Tertinggal atau qadha); null = dilewati. */
    fun jawabAlasanTertinggal(habit: Habit, alasan: String?) {
        val tanggal = (_uiState.value.pertanyaanSholat as? PertanyaanSholat.Alasan)?.tanggal ?: DateUtils.getTodayKey()
        _uiState.update { it.copy(pertanyaanSholat = null) }
        if (alasan == null) return
        viewModelScope.launch { defaultHabitCompletion.setAlasanTertinggal(habit.id, tanggal, alasan) }
    }

    /**
     * 1.3.0: tombol notifikasi yang dijawab di aplikasi. "Tidak sempat" langsung dicatat "tidak"
     * (dari_notifikasi) lalu alasannya ditanya; "Sudah" yang terlambat menanyakan "Kapan kamu sholat?".
     */
    private fun observePermintaanNotifikasi() {
        viewModelScope.launch {
            com.islami.Aha.util.PermintaanNotifikasi.permintaan.collect { p ->
                p ?: return@collect
                com.islami.Aha.util.PermintaanNotifikasi.selesai(p)
                val habit = habitDao.getHabitById(p.habitDbId) ?: return@collect
                val tanggal = p.tanggal.takeIf { it != DateUtils.getTodayKey() }
                when (p.jenis) {
                    com.islami.Aha.util.PermintaanNotifikasi.Jenis.TIDAK_SEMPAT -> {
                        val ok = defaultHabitCompletion.markTertinggal(
                            habit.id, p.tanggal, com.islami.Aha.data.research.ResearchSchema.Sumber.DARI_NOTIFIKASI
                        )
                        if (!ok) return@collect
                        if (tanggal == null) com.islami.Aha.util.TertinggalStore.tandai(context, habit.id)
                        _uiState.update { it.copy(pertanyaanSholat = pertanyaanAlasan(habit, it.detailSholat(habit), true, tanggal)) }
                    }
                    com.islami.Aha.util.PermintaanNotifikasi.Jenis.TERLAMBAT -> {
                        if (defaultHabitCompletion.isCompletedOn(habit.id, p.tanggal)) return@collect
                        _uiState.update { it.copy(pertanyaanSholat = PertanyaanSholat.Terlambat(habit, tanggal)) }
                    }
                }
            }
        }
    }

    fun tutupPertanyaanSholat() {
        _uiState.update { it.copy(pertanyaanSholat = null) }
    }

    /** Paket 1: cara sholat diganti di kartu yang sudah dicentang (juga jadi bawaan berikutnya). */
    fun gantiCaraSholat(habit: Habit, cara: String) {
        viewModelScope.launch { defaultHabitCompletion.setCaraSholat(habit.id, DateUtils.getTodayKey(), cara) }
    }

    /** Paket 1: tombol "+ Dzikir setelah sholat"; [catat] = false membatalkan. */
    fun dzikirSetelahSholat(habit: Habit, catat: Boolean) {
        viewModelScope.launch {
            val ok = defaultHabitCompletion.dzikirSetelahSholat(habit.id, DateUtils.getTodayKey(), catat)
            if (ok) showSnackbar(if (catat) "Dzikir setelah ${habit.name.removePrefix("Sholat ")} dicatat" else "Dzikir setelah sholat dibatalkan")
        }
    }

    private fun centangSholat(habit: Habit, jawabanTerlambat: String?, tanggalPaksa: String? = null) {
        viewModelScope.launch {
            // Q4: Tarawih 00.00-Subuh dicatat untuk malam sebelumnya (seperti Tahajud/Witir).
            // 1.3.0: [tanggalPaksa] = hari ibadah dari notifikasi (mis. Isya kemarin), selalu mencentang.
            val tanggal = tanggalPaksa ?: _uiState.value.tanggalDefault[habit.id] ?: DateUtils.getTodayKey()
            val willComplete = when {
                tanggalPaksa != null -> !defaultHabitCompletion.isCompletedOn(habit.id, tanggal)
                habit.id in _uiState.value.tanggalDefault -> !defaultHabitCompletion.isCompletedOn(habit.id, tanggal)
                else -> !habit.isCompleted
            }
            // Jalur yang sama dengan tombol "Sudah" di notifikasi (DefaultHabitCompletionRepository).
            val sumber = if (willComplete) {
                com.islami.Aha.util.NotifikasiSesi.sumberUntuk(
                    com.islami.Aha.data.repository.DefaultHabitCompletionRepository.habitKey(habit.id), DateUtils.getTodayKey()
                )
            } else {
                com.islami.Aha.data.research.ResearchSchema.Sumber.BUKA_APLIKASI
            }
            val hasil = defaultHabitCompletion.setCompleted(
                habit.id, willComplete, sumber,
                dateKey = tanggal,
                jawabanTerlambat = jawabanTerlambat,
                caraSholat = if (willComplete) researchLogRepository.caraSholatTerakhir() else null,
                // Ajakan tampil begitu tersimpan di HP, tidak menunggu sinkronisasi.
                onTersimpanLokal = { if (willComplete) setelahMencentang() }
            ) ?: return@launch
            if (willComplete) com.islami.Aha.util.TertinggalStore.hapus(context, habit.id)
            if (habit.id in _uiState.value.tanggalDefault) _uiState.update {
                it.copy(selesaiMalam = if (willComplete) it.selesaiMalam + habit.id else it.selesaiMalam - habit.id)
            }
            val syncStatus = hasil.syncStatus
            if (syncStatus.hasIssue) {
                showSyncNotice(syncStatus.userMessage ?: DEFAULT_OFFLINE_NOTICE)
            }
            showSnackbar(
                if (willComplete) {
                    "${habit.name} ditandai selesai"
                } else {
                    "${habit.name} dibatalkan dari selesai"
                }
            )
        }
    }

    /** Tombol "Tertinggal" di kartu sholat wajib Beranda (sumber buka_aplikasi). */
    fun tandaiTertinggal(habit: Habit) {
        viewModelScope.launch {
            val hariIni = DateUtils.getTodayKey()
            val ok = defaultHabitCompletion.markTertinggal(
                habit.id, hariIni, com.islami.Aha.data.research.ResearchSchema.Sumber.BUKA_APLIKASI
            )
            if (!ok) return@launch
            com.islami.Aha.util.TertinggalStore.tandai(context, habit.id)
            showSnackbar("${habit.name.removePrefix("Sholat ")} ditandai tertinggal")
            _uiState.update { it.copy(pertanyaanSholat = pertanyaanAlasan(habit, it.detailSholat(habit), true)) }
        }
    }

    /** Tombol "Tertinggal" di kartu habit sunnah/puasa buatan pengguna. */
    fun tandaiTertinggalSunnah(habit: com.islami.Aha.domain.model.SunnahHabit) {
        viewModelScope.launch {
            if (sunnahHabitSharedViewModel.markTertinggal(habit.id)) showSnackbar("${habit.name} ditandai tertinggal")
        }
    }

    fun batalkanTertinggalSunnah(habit: com.islami.Aha.domain.model.SunnahHabit) {
        viewModelScope.launch {
            if (sunnahHabitSharedViewModel.batalkanTertinggal(habit.id)) showSnackbar("Tanda tertinggal ${habit.name} dibatalkan")
        }
    }

    fun batalkanTertinggal(habit: Habit) {
        viewModelScope.launch {
            if (!defaultHabitCompletion.batalkanTertinggal(habit.id, DateUtils.getTodayKey())) return@launch
            com.islami.Aha.util.TertinggalStore.hapus(context, habit.id)
            showSnackbar("Tanda tertinggal ${habit.name.removePrefix("Sholat ")} dibatalkan")
        }
    }

    /** Hari Jumat (laki-laki): ganti slot tengah hari ke Dzuhur, atau kembali ke Jumat. */
    fun gantiTengahHari(habit: Habit, keDzuhur: Boolean) {
        viewModelScope.launch {
            if (!defaultHabitCompletion.gantiTengahHari(habit.id, DateUtils.getTodayKey(), keDzuhur)) return@launch
            com.islami.Aha.util.TertinggalStore.hapus(context, habit.id)
            _uiState.update {
                it.copy(
                    detailTengahHariIni = if (keDzuhur) com.islami.Aha.data.research.ResearchSchema.Detail.DZUHUR
                    else com.islami.Aha.data.research.ResearchSchema.Detail.JUMAT
                )
            }
            showSnackbar(if (keDzuhur) "Hari ini dicatat sebagai Dzuhur" else "Hari ini dicatat sebagai Jumat")
        }
    }

    // ---------- Dzikir / Tilawah / Iqro (hanya research_logs) ----------

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun observeResearchIbadah() {
        val jamFormat = java.text.SimpleDateFormat("HH.mm", java.util.Locale.forLanguageTag("id-ID"))
        viewModelScope.launch {
            val katalog = dzikirHabitRepository.katalog.associateBy { it.slug }
            kotlinx.coroutines.flow.combine(
                dzikirHabitRepository.observeAll(),
                todayKeyFlow.flatMapLatest { today ->
                    researchLogRepository.observeDikerjakan(today, com.islami.Aha.data.research.ResearchSchema.Jenis.DZIKIR)
                },
                todayKeyFlow
            ) { habits, rows, today ->
                habits.map { h ->
                    val prefix = "${today}_${com.islami.Aha.data.research.ResearchSchema.Jenis.DZIKIR}_${h.slug}_${h.id}_"
                    val sesi = rows.filter { it.slotKey.startsWith(prefix) }
                    DzikirHabitUi(
                        id = h.id,
                        slug = h.slug,
                        nama = h.namaDetailAsli?.takeIf { it.isNotBlank() } ?: katalog[h.slug]?.nama ?: h.slug,
                        waktuLabel = dzikirWaktuLabel(h.waktuDzikir),
                        waktu = h.waktuDzikir,
                        targetHitungan = h.targetHitungan,
                        sesiHariIni = sesi.size,
                        jamTerakhir = sesi.mapNotNull { it.jamPencatatan }.maxOrNull()
                            ?.let { jamFormat.format(java.util.Date(it)) }
                    )
                }
            }.collect { list ->
                _uiState.update { it.copy(dzikirHabits = list) }
            }
        }
        viewModelScope.launch {
            todayKeyFlow.flatMapLatest { today ->
                researchLogRepository.observeDikerjakan(today, com.islami.Aha.data.research.ResearchSchema.Jenis.TILAWAH)
            }.collect { rows ->
                val sessions = rows.map { row ->
                    TilawahSessionUi(
                        slotKey = row.slotKey,
                        jenisSesi = row.namaDetail.orEmpty(),
                        halaman = row.jumlah ?: 0,
                        ayat = row.jumlahAyat ?: 0,
                        juz = row.juz ?: 0,
                        jam = row.jamPencatatan?.let { jamFormat.format(java.util.Date(it)) }.orEmpty()
                    )
                }
                _uiState.update { it.copy(tilawahSessions = sessions) }
            }
        }
        viewModelScope.launch {
            tilawahState.version.collect {
                _uiState.update { state ->
                    state.copy(
                        tilawahPenanda = com.islami.Aha.data.research.TilawahStateRepository.JENIS_QURAN
                            .associateWith { tilawahState.penanda(it) },
                        tilawahTargetHalaman = tilawahState.targetHalaman()
                    )
                }
            }
        }
        viewModelScope.launch {
            // Status semua catatan hari ini: tombol Tertinggal di kartu puasa & sunnah.
            todayKeyFlow.flatMapLatest { today ->
                researchLogRepository.observeHari(today).map { rows -> today to rows }
            }.collect { (today, rows) ->
                _uiState.update { s ->
                    s.copy(statusSlotHariIni = rows.associate { it.slotKey to it.status }, tanggalStatus = today)
                }
            }
        }
        viewModelScope.launch {
            // Status tiap sholat wajib hari ini (untuk tombol Tertinggal) dan slot tengah hari
            // (Jumat/Dzuhur); dihitung ulang tiap catatan berubah, hari berganti, atau profil berubah.
            kotlinx.coroutines.flow.combine(todayKeyFlow, UserPreferencesManager.isJumatEnabled) { today, _ -> today }
                .flatMapLatest { today ->
                    researchLogRepository.observeSemuaStatus(today, com.islami.Aha.data.research.ResearchSchema.Jenis.SHOLAT_WAJIB)
                        .map { rows -> today to rows }
                }
                .collect { (today, rows) ->
                    val status = rows.mapNotNull { r -> r.namaDetail?.let { it to r.status } }.toMap()
                    val cara = rows.mapNotNull { r -> r.namaDetail?.let { d -> r.caraSholat?.let { d to it } } }.toMap()
                    val keterangan = rows.mapNotNull { r -> r.namaDetail?.let { d -> r.keteranganWaktu?.let { d to it } } }.toMap()
                    val tengahHari = defaultHabitCompletion.detailTengahHari(today)
                    _uiState.update {
                        it.copy(statusSholatHariIni = status, caraSholatHariIni = cara, keteranganSholatHariIni = keterangan, detailTengahHariIni = tengahHari)
                    }
                }
        }
        viewModelScope.launch {
            todayKeyFlow.flatMapLatest { today ->
                researchLogRepository.observeDikerjakan(today, com.islami.Aha.data.research.ResearchSchema.Jenis.SHOLAT_WAJIB)
            }.collect { rows ->
                val jam = rows.mapNotNull { r ->
                    val detail = r.namaDetail ?: return@mapNotNull null
                    val ms = r.jamPencatatan ?: return@mapNotNull null
                    detail to jamFormat.format(java.util.Date(ms))
                }.toMap()
                _uiState.update { it.copy(jamSholatDicatat = jam) }
            }
        }
        viewModelScope.launch {
            // Paket 1: dzikir setelah sholat yang dicatat dari kartu sholat hari ini.
            todayKeyFlow.flatMapLatest { today ->
                researchLogRepository.observeDikerjakan(today, com.islami.Aha.data.research.ResearchSchema.Jenis.DZIKIR)
            }.collect { rows ->
                val terkait = rows.mapNotNull { it.terkaitSholat }.toSet()
                _uiState.update { it.copy(dzikirSetelahHariIni = terkait) }
            }
        }
        viewModelScope.launch {
            researchLogRepository.observeLatestIqro().collect { row ->
                val progress = row?.let { r ->
                    val jilid = r.jilid ?: return@let null
                    val halaman = r.jumlah ?: return@let null
                    IqroProgressUi(jilid, halaman, r.tanggal, r.jamPencatatan?.let { jamFormat.format(java.util.Date(it)) }.orEmpty())
                }
                _uiState.update { it.copy(iqroProgress = progress) }
            }
        }
    }

    /**
     * Keputusan atas persetujuan penelitian (Setuju / Tidak). Fitur tetap berjalan apa pun pilihannya.
     * Paket 3: setuju tanpa akun Google/email -> diminta menautkan akun dulu (catatan menunggu di HP).
     */
    fun decideResearchConsent(setuju: Boolean) {
        researchLogRepository.setResearchConsent(setuju)
        _uiState.update {
            it.copy(tampilTautkanAkun = setuju && !researchLogRepository.akunBolehIkutPenelitian(), ajakanSheet = null)
        }
        if (setuju) perbaruiDomisiliGps()
        hitungLengkapiProfil()
    }

    /**
     * Alur "Ikut penelitian", langkah domisili: domisili tersimpan (GPS/manual) atau, bila izin lokasi ada,
     * hasil lokasi HP saat ini untuk dikonfirmasi. null = langsung pilih provinsi lalu kab/kota.
     */
    suspend fun domisiliUntukDikonfirmasi(): com.islami.Aha.data.domisili.Domisili? {
        researchLogRepository.domisili.baca()
            ?.takeIf { it.kabkota != null && it.sumber != com.islami.Aha.data.research.ResearchSchema.Profil.SUMBER_JARINGAN }
            ?.let { return it }
        return kotlinx.coroutines.withTimeoutOrNull(6_000) { researchLogRepository.domisiliDariLokasi() }
            ?.takeIf { it.kabkota != null }
    }

    /** Domisili pilihan di alur Ikut penelitian; disimpan tepat sebelum persetujuan dicatat. */
    fun simpanDomisiliPenelitian(d: com.islami.Aha.data.domisili.Domisili) {
        val lama = researchLogRepository.domisili.baca()
        if (lama?.copy(diperbaruiMs = 0) == d.copy(diperbaruiMs = 0)) return
        if (d.sumber == com.islami.Aha.data.research.ResearchSchema.Profil.SUMBER_MANUAL) {
            researchLogRepository.simpanDomisiliManual(d.provinsi.orEmpty(), d.kabkota.orEmpty())
        } else {
            researchLogRepository.simpanDomisiliGps(d)
        }
        // Titik pusat kab/kota (tanpa lokasi HP) langsung dipakai untuk jadwal & kunci kartu, tanpa menunggu buka ulang.
        if (!com.islami.Aha.util.LocationHelper.hasLocationPermission(context)) launchSafely("jadwalDomisiliManual") {
            terapkanJadwalTanpaLokasi()
        }
    }

    /** Alur Ikut penelitian: akun anonim perlu masuk Google/email agar catatan terkirim. */
    fun perluAkunUntukPenelitian(): Boolean = !researchLogRepository.akunBolehIkutPenelitian()

    /**
     * Alur "Ikut penelitian", langkah umur & kesibukan (sebelum layar persetujuan).
     * @return false bila di bawah 18 tahun: alur berhenti, persetujuan tidak ditanyakan.
     */
    fun simpanUmurPenelitian(umur: Int, status: com.islami.Aha.util.StatusAktivitas?): Boolean {
        UserPreferencesManager.setUmur(umur, guardianOk = false)
        if (status != null) UserPreferencesManager.setStatusAktivitas(status)
        researchLogRepository.scheduleUpload()
        hitungLengkapiProfil()
        if (!researchLogRepository.umurBolehIkutPenelitian()) {
            showSnackbar("Terima kasih. Penelitian ini untuk usia 18 tahun ke atas; aplikasi tetap bisa dipakai penuh.")
            return false
        }
        return true
    }

    /**
     * Dipanggil setelah pengguna selesai mencentang satu ibadah: bottom sheet ajakan disiapkan bila ada
     * ajakan dan belum melewati batas (tampil di layar setelah pertanyaan sholat lain selesai).
     */
    private fun setelahMencentang() {
        viewModelScope.launch {
            val hariAktif = hitungHariAktif()
            val adaSheet = siapkanAjakanSheet(hariAktif)
            // Sheet ajakan sudah menyambut ("sudah 5 hari kamu mencatat"): sambutan cukup ditandai, tidak ditampilkan.
            cekSambutanPertama(tampilkan = !adaSheet)
            if (adaSheet) return@launch
            cekMintaUlasan(hariAktif)
        }
    }

    /** Hari berbeda yang punya catatan ibadah dalam [UlasanAha.JENDELA_HARI] hari terakhir. */
    private suspend fun hitungHariAktif(): Int {
        val hariIni = java.time.LocalDate.now()
        return appDatabase.habitCompletionDao()
            .getRecordsBetween(hariIni.minusDays(UlasanAha.JENDELA_HARI).toString(), hariIni.toString())
            .map { it.dateKey }.toSet().size
    }

    /** true bila bottom sheet ajakan penelitian disiapkan (atau sudah ada) kali ini. */
    private fun siapkanAjakanSheet(hariAktif: Int): Boolean {
        val jenis = _uiState.value.ajakanPenelitian ?: return false
        if (_uiState.value.ajakanSheet != null) return true
        val hariIni = java.time.LocalDate.now().toEpochDay()
        val jumlah = sharedPreferences.getInt(KEY_AJAKAN_SHEET_JUMLAH, 0)
        // Hanya ajakan IKUT yang menunggu 5 hari aktif; melengkapi umur peserta tidak perlu menunggu.
        val aktifCukup = if (jenis == AjakanPenelitian.IKUT) hariAktif else AJAKAN_SHEET_HARI_AKTIF_MIN
        if (!bolehTampilSheet(jumlah, sharedPreferences.getLong(KEY_AJAKAN_SHEET_DITUNDA, 0L), hariIni, aktifCukup)) return false
        // Dihitung saat disiapkan; apa pun jawabannya, sheet berikutnya paling cepat 3 hari lagi.
        sharedPreferences.edit()
            .putInt(KEY_AJAKAN_SHEET_JUMLAH, jumlah + 1)
            .putLong(KEY_AJAKAN_SHEET_DITUNDA, hariIni + AJAKAN_SHEET_TUNDA_HARI)
            .apply()
        _uiState.update { it.copy(ajakanSheet = jenis) }
        return true
    }

    /** 1.3.1: sambutan kecil sekali saja saat catatan pertama tersimpan (pengguna lama tidak melihatnya). */
    private fun cekSambutanPertama(tampilkan: Boolean) {
        if (sharedPreferences.getBoolean(KEY_SAMBUTAN_PERTAMA, false)) return
        viewModelScope.launch {
            val total = appDatabase.habitCompletionDao().getTotalCompletionCount()
            if (total == 0) return@launch
            sharedPreferences.edit().putBoolean(KEY_SAMBUTAN_PERTAMA, true).apply()
            if (total == 1 && tampilkan) _uiState.update { it.copy(sambutanPertama = true) }
        }
    }

    fun sambutanPertamaTampil() = _uiState.update { it.copy(sambutanPertama = false) }

    /** 1.3.1: ajakan ulasan Google Play sekali saja, setelah [UlasanAha.HARI_AKTIF_MIN] hari aktif. */
    private fun cekMintaUlasan(hariAktif: Int) {
        if (_uiState.value.mintaUlasan || UlasanAha.sudahDiminta(context)) return
        // Jangan berdekatan dengan sheet ajakan penelitian: tunggu jeda sheet (3 hari) selesai.
        if (java.time.LocalDate.now().toEpochDay() < sharedPreferences.getLong(KEY_AJAKAN_SHEET_DITUNDA, 0L)) return
        if (UlasanAha.perluMinta(UlasanAha.sudahDiminta(context), hariAktif)) {
            _uiState.update { it.copy(mintaUlasan = true) }
        }
    }

    /** Dipanggil HomeScreen setelah jendela ulasan dibuka (Google bisa saja tidak menampilkannya). */
    fun ulasanDiminta() {
        UlasanAha.tandaiDiminta(context)
        _uiState.update { it.copy(mintaUlasan = false) }
    }

    fun tutupAjakanSheet() = _uiState.update { it.copy(ajakanSheet = null) }

    /** "Nanti" di kartu ajakan ikut penelitian: kartu disembunyikan 7 hari. */
    fun tundaKartuAjakan() {
        sharedPreferences.edit().putLong(KEY_AJAKAN_KARTU_DITUNDA, java.time.LocalDate.now().toEpochDay() + 7).apply()
        hitungLengkapiProfil()
    }

    fun tutupTautkanAkun() = _uiState.update { it.copy(tampilTautkanAkun = false) }

    private fun hitungLengkapiProfil() {
        val genderKosong = UserPreferencesManager.gender.value == GenderProfile.UNSPECIFIED
        val setuju = researchLogRepository.researchConsent()
        val ajakan = jenisAjakan(setuju, researchLogRepository.umurBolehIkutPenelitian(), UserPreferencesManager.umur.value)
        val hariIni = java.time.LocalDate.now().toEpochDay()
        val tampil = perluLengkapiProfil(
            genderKosong = genderKosong,
            setujuPenelitian = setuju,
            umur = UserPreferencesManager.umur.value,
            status = UserPreferencesManager.statusAktivitas.value,
            hariIni = java.time.LocalDate.now().toEpochDay(),
            ditundaSampai = sharedPreferences.getLong(KEY_LENGKAPI_PROFIL_DITUNDA, 0L),
            perluKonfirmasiGender = UserPreferencesManager.perluKonfirmasiGender
        )
        val konfirmasi = UserPreferencesManager.gender.value.takeIf { UserPreferencesManager.perluKonfirmasiGender }
        _uiState.update {
            it.copy(
                tampilLengkapiProfil = tampil,
                konfirmasiGender = konfirmasi,
                pilihGender = genderKosong,
                usiaLengkap = UserPreferencesManager.umur.value != null &&
                    UserPreferencesManager.statusAktivitas.value != null,
                perluTautkanAkun = setuju == true && !researchLogRepository.akunBolehIkutPenelitian(),
                popUpDataPenelitian = it.popUpDataPenelitian || perluPopUpDataPenelitian(
                    setuju, UserPreferencesManager.umur.value, researchLogRepository.domisili.baca()?.kabkota,
                    sharedPreferences.getInt(KEY_POPUP_DATA_JUMLAH, 0), sharedPreferences.getLong(KEY_POPUP_DATA_TERAKHIR, 0L),
                    System.currentTimeMillis()
                ),
                popUpAnonim = researchLogRepository.statusLogin() == com.islami.Aha.data.research.ResearchSchema.Profil.LOGIN_ANONIM,
                popUpKosong = dataPenelitianKosong(
                    UserPreferencesManager.umur.value, UserPreferencesManager.statusAktivitas.value,
                    researchLogRepository.domisili.baca()?.kabkota
                ),
                // R2: sama dengan kenyataan unggahan (anonim di rilis); di debug anonim boleh mengunggah.
                anonimBelumTerkirim = setuju == true && !researchLogRepository.akunBolehIkutPenelitian(),
                ajakanPenelitian = ajakan,
                ajakanPerluAkun = !researchLogRepository.akunBolehIkutPenelitian(),
                tampilKartuIkut = ajakan == AjakanPenelitian.IKUT &&
                    hariIni >= sharedPreferences.getLong(KEY_AJAKAN_KARTU_DITUNDA, 0L),
                ajakanSheet = it.ajakanSheet?.takeIf { s -> s == ajakan }
            )
        }
        val nowMs = System.currentTimeMillis()
        if (!_uiState.value.tampilTautkanAkun && perluAjakanTautkan(
                perlu = _uiState.value.perluTautkanAkun,
                popUpLain = _uiState.value.popUpDataPenelitian || _uiState.value.ajakanSheet != null ||
                    _uiState.value.konfirmasiGender != null,
                jumlah = sharedPreferences.getInt(KEY_AJAKAN_TAUTKAN_JUMLAH, 0),
                terakhirMs = sharedPreferences.getLong(KEY_AJAKAN_TAUTKAN_TERAKHIR, 0L),
                nowMs = nowMs
            )
        ) {
            sharedPreferences.edit()
                .putInt(KEY_AJAKAN_TAUTKAN_JUMLAH, sharedPreferences.getInt(KEY_AJAKAN_TAUTKAN_JUMLAH, 0) + 1)
                .putLong(KEY_AJAKAN_TAUTKAN_TERAKHIR, nowMs)
                .apply()
            _uiState.update { it.copy(tampilTautkanAkun = true) }
        }
    }

    /**
     * Paket 3: domisili dari lokasi terakhir HP, paling sering seminggu sekali (hanya peserta). Tanpa izin
     * lokasi: hanya negara, dari SIM / jaringan HP.
     */
    private fun perbaruiDomisiliGps() {
        launchSafely("perbaruiDomisiliGps") {
            researchLogRepository.perbaruiDomisiliGps()
            hitungLengkapiProfil()
        }
    }

    /**
     * Simpan kartu "Lengkapi profil". [gender] = jenis kelamin yang ditegaskan pengguna dari v1.1.1
     * (null bila tidak ditanyakan). Profil langsung didorong ke meta/profile: begitu rentangUsia
     * tersimpan di server, aturan Firestore ikut mengunci jenis kelaminnya.
     */
    fun simpanLengkapiProfil(
        umur: Int,
        izinWali: Boolean,
        status: com.islami.Aha.util.StatusAktivitas?,
        gender: GenderProfile? = null
    ) {
        val login = authRepository.currentUser != null
        if (gender != null) UserPreferencesManager.konfirmasiGender(gender, belumTerkirim = login)
        UserPreferencesManager.setUmur(umur, izinWali)
        if (status != null) UserPreferencesManager.setStatusAktivitas(status)
        // Paket 3: peserta yang ternyata di bawah 18 tahun berhenti ikut (penarikan dicatat di server).
        if (!researchLogRepository.umurBolehIkutPenelitian() && researchLogRepository.researchConsent() == true) {
            researchLogRepository.setResearchConsent(false)
            showSnackbar("Penelitian hanya untuk usia 18 tahun ke atas. Aplikasi tetap bisa dipakai seperti biasa.")
        }
        selesaiSimpanProfil(login)
    }

    /**
     * Kartu "Lengkapi profil" untuk yang dulu melewati "Profil ibadahmu" (usia & kesibukan sudah
     * terisi): cukup simpan jenis kelamin. Setelah itu profil penelitian bisa dibuat dan catatan
     * yang tertahan ikut terkirim.
     */
    fun simpanJenisKelamin(gender: GenderProfile) {
        val login = authRepository.currentUser != null
        UserPreferencesManager.konfirmasiGender(gender, belumTerkirim = login)
        selesaiSimpanProfil(login)
    }

    private fun selesaiSimpanProfil(login: Boolean) {
        researchLogRepository.scheduleUpload()
        hitungLengkapiProfil()
        if (!login) return
        viewModelScope.launch {
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                authRepository.syncUserPreferences(
                    gender = UserPreferencesManager.gender.value.name,
                    isHaidhMode = UserPreferencesManager.isHaidhMode.value,
                    haidhDates = UserPreferencesManager.getHaidhDates().toList()
                ).onSuccess { UserPreferencesManager.genderTerkirim() }
            }
        }
    }

    /**
     * "+ Jadikan habit" di kartu Puasa sunnah mendatang: sama dengan Add Habit (nama preset,
     * tanpa pengingat). Diabaikan bila habitnya sudah ada atau sedang Mode Cuti.
     */
    fun jadikanHabitPuasa(entri: com.islami.Aha.util.PuasaMendatang.Entri) {
        val nama = entri.namaHabit ?: return
        if (_uiState.value.isHaidhMode) return
        if (_uiState.value.sunnahHabits.any { it.name.equals(nama, ignoreCase = true) }) return
        sunnahHabitSharedViewModel.addHabit(
            name = nama,
            category = com.islami.Aha.ui.addhabit.SunnahCategoryType.PUASA,
            frequencyLabel = entri.frekuensiHabit
        )
    }

    /** Q2: pop-up "Lengkapi data penelitian" tampil: dihitung sekali per tampil (maksimal 3 kali). */
    fun popUpDataDitampilkan() {
        sharedPreferences.edit()
            .putInt(KEY_POPUP_DATA_JUMLAH, sharedPreferences.getInt(KEY_POPUP_DATA_JUMLAH, 0) + 1)
            .putLong(KEY_POPUP_DATA_TERAKHIR, System.currentTimeMillis())
            .apply()
    }

    /** Ide 4 (1.3.2): sekali setelah pembaruan, yang sudah 3 kali menolak pop-up data mendapat satu kesempatan lagi. */
    private fun putaranBaruPopUpData() {
        if (sharedPreferences.getBoolean(PengingatCatat.KEY_POPUP_DATA_PUTARAN_132, false)) return
        val jumlah = sharedPreferences.getInt(KEY_POPUP_DATA_JUMLAH, 0)
        sharedPreferences.edit()
            .putInt(KEY_POPUP_DATA_JUMLAH, PengingatCatat.jumlahPopUpPutaranBaru(jumlah, POPUP_DATA_MAKS))
            .putBoolean(PengingatCatat.KEY_POPUP_DATA_PUTARAN_132, true)
            .apply()
    }

    /** 1.3.2: kartu "Kemarin belum tercatat". Dipanggil saat Beranda dibuka/kembali. */
    fun hitungPengingatCatat() {
        launchSafely("hitungPengingatCatat") {
            val tercatat = activityStats.getDistinctCompletionDatesDesc()
            val hariIni = java.time.LocalDate.now()
            val kemarin = PengingatCatat.kemarinPerluDiingatkan(
                hariIni, tercatat, UserPreferencesManager.haidhDates.value,
                sharedPreferences.getString(PengingatCatat.KEY_KEMARIN_DITUTUP, null)
            )
            _uiState.update { it.copy(kemarinBelumTercatat = kemarin) }
        }
    }

    fun tutupKemarinBelumTercatat() {
        val tanggal = _uiState.value.kemarinBelumTercatat ?: return
        sharedPreferences.edit().putString(PengingatCatat.KEY_KEMARIN_DITUTUP, tanggal).apply()
        _uiState.update { it.copy(kemarinBelumTercatat = null) }
    }

    /** Q2: pop-up ditutup ("Lengkapi", "Nanti", atau "Tautkan akun"). */
    fun tutupPopUpData() = _uiState.update { it.copy(popUpDataPenelitian = false) }

    /** Q2: domisili kab/kota belum ada (layar Lengkapi profil menambah langkah domisili). */
    fun domisiliKosong(): Boolean = researchLogRepository.domisili.baca()?.kabkota.isNullOrBlank()

    /** "Nanti": kartu disembunyikan 7 hari. */
    fun tundaLengkapiProfil() {
        sharedPreferences.edit()
            .putLong(KEY_LENGKAPI_PROFIL_DITUNDA, java.time.LocalDate.now().toEpochDay() + 7)
            .apply()
        hitungLengkapiProfil()
    }

    private fun dzikirWaktuLabel(waktu: String): String = when (waktu) {
        com.islami.Aha.data.research.ResearchSchema.WaktuDzikir.BADA_SHOLAT -> "Setelah sholat fardhu"
        com.islami.Aha.data.research.ResearchSchema.WaktuDzikir.PAGI -> "Pagi"
        com.islami.Aha.data.research.ResearchSchema.WaktuDzikir.PETANG -> "Petang"
        com.islami.Aha.data.research.ResearchSchema.WaktuDzikir.SEBELUM_TIDUR -> "Sebelum tidur"
        else -> "Kapan saja"
    }

    /**
     * Catat satu sesi dzikir (mode centang). sumber_pencatatan = tidak_diketahui sampai
     * Tahap 4; jumlah & durasi null. Ketukan ganda dalam 60 detik = sesi yang sama.
     */
    fun recordDzikir(habitId: String) {
        launchSafely("recordDzikir") {
            val h = dzikirHabitRepository.getAll().firstOrNull { it.id == habitId } ?: return@launchSafely
            _uiState.value.terbukaPukul("dzikir_$habitId")?.let { jam ->
                val nama = _uiState.value.dzikirHabits.firstOrNull { it.id == habitId }?.nama ?: "Dzikir"
                showSnackbar(com.islami.Aha.ui.home.components.teksPesanTerkunci(nama, jam))
                return@launchSafely
            }
            researchLogRepository.recordDzikirSession(
                slug = h.slug,
                idHabit = h.id,
                tanggal = todayKeyFlow.value,
                modePencatatan = h.modePencatatan,
                waktuDzikir = h.waktuDzikir,
                targetHitungan = h.targetHitungan,
                namaDetailAsli = h.namaDetailAsli
            )
            researchLogRepository.scheduleUpload()
            setelahMencentang()
        }
    }

    /** Batalkan catatan terakhir habit ini hari ini (baris dihapus). */
    fun undoLastDzikir(habitId: String) {
        launchSafely("undoLastDzikir") {
            val h = dzikirHabitRepository.getAll().firstOrNull { it.id == habitId } ?: return@launchSafely
            if (researchLogRepository.removeLatestDzikirSession(h.slug, h.id, todayKeyFlow.value)) {
                researchLogRepository.scheduleUpload()
            }
        }
    }

    /** Hapus habit dzikir dari daftar; catatan yang sudah ada tetap tersimpan. */
    fun removeDzikirHabit(habitId: String) {
        launchSafely("removeDzikirHabit") { dzikirHabitRepository.remove(habitId) }
    }

    fun selectTilawahJenis(jenis: String) {
        _uiState.update { it.copy(tilawahJenisDipilih = jenis) }
    }

    /**
     * Simpan satu sesi rentang. Penanda jenis sesi itu maju ke posisi akhir rentang.
     * Hanya bacaan_harian yang memakai penanda sebagai titik mulai berikutnya; bila sampai
     * 114:6, dialog khatam ditampilkan dulu (tidak di-reset diam-diam).
     */
    fun saveTilawahSession(
        jenis: String,
        dari: com.islami.Aha.data.quran.AyatPosition,
        sampai: com.islami.Aha.data.quran.AyatPosition
    ) {
        if (tilawahDitolakCuti()) return
        launchSafely("saveTilawahSession") {
            val range = com.islami.Aha.data.quran.QuranCalculator.hitung(dari, sampai) ?: return@launchSafely
            if (!researchLogRepository.addTilawahSession(jenis, range, todayKeyFlow.value)) return@launchSafely
            tilawahState.setPenanda(jenis, sampai)
            researchLogRepository.scheduleUpload()
            val khatam = jenis == com.islami.Aha.data.research.ResearchSchema.Detail.BACAAN_HARIAN &&
                com.islami.Aha.data.quran.QuranCalculator.setelah(sampai) == null
            if (khatam) {
                _uiState.update { it.copy(showKhatamDialog = true) }
            } else {
                showSnackbar("${range.jumlahAyat} ayat · ${range.jumlahHalaman} halaman dicatat")
            }
        }
    }

    fun dismissKhatamDialog() {
        _uiState.update { it.copy(showKhatamDialog = false) }
    }

    /** "Ubah posisi" manual: posisi AKHIR terakhir untuk jenis sesi itu. */
    fun setTilawahPenanda(jenis: String, pos: com.islami.Aha.data.quran.AyatPosition) {
        if (pos.isValid) tilawahState.setPenanda(jenis, pos)
    }

    fun setTilawahTarget(halaman: Int?) {
        tilawahState.setTargetHalaman(halaman)
    }

    fun removeTilawahSession(slotKey: String) {
        launchSafely("removeTilawahSession") {
            researchLogRepository.removeBySlotKey(slotKey)
            researchLogRepository.scheduleUpload()
        }
    }

    /** Pengaman pencatatan: layarnya sudah disembunyikan (ModeCutiPolicy), tetapi ketukan terakhir bisa tiba belakangan. */
    private fun tilawahDitolakCuti(): Boolean {
        val cuti = UserPreferencesManager.isHaidhMode.value
        val aktif = com.islami.Aha.data.research.ModeCutiPolicy.aktif(
            com.islami.Aha.data.research.ResearchSchema.Jenis.TILAWAH, cuti
        )
        if (!aktif) showSnackbar("Tilawah tidak dicatat selama Mode Cuti")
        return !aktif
    }

    fun saveIqro(jilid: Int, halaman: Int) {
        if (tilawahDitolakCuti()) return
        launchSafely("saveIqro") {
            if (researchLogRepository.saveIqro(jilid, halaman, todayKeyFlow.value)) {
                researchLogRepository.scheduleUpload()
                showSnackbar("Jilid $jilid halaman $halaman disimpan")
            }
        }
    }


    fun toggleReminderEnabled(habit: Habit) {
        viewModelScope.launch {
            val willEnable = !habit.isReminderEnabled
            if (willEnable) {
                val capability = NotificationScheduler.getNotificationCapability(context)
                if (capability != NotificationScheduler.NotificationCapability.AVAILABLE) {
                    showNotificationCapabilityNotice(capability)
                    return@launch
                }
            }
            val updatedHabit = habit.copy(isReminderEnabled = willEnable)
            habitDao.updateHabit(updatedHabit)

            val reminderTime = parseHourMinute(habit.time)
            if (willEnable && isGlobalNotificationEnabled() && reminderTime != null) {
                NotificationScheduler.scheduleHabitReminder(
                    context = context,
                    habitId = "default_${habit.id}",
                    habitName = habit.name,
                    hour = reminderTime.first,
                    minute = reminderTime.second
                )
            } else {
                NotificationScheduler.cancelHabitReminder(context, "default_${habit.id}")
            }
        }
    }

    fun selectMainCategory(category: String) {
        if (!_uiState.value.kategoriTampil(category)) return
        _uiState.update { it.copy(selectedMainCategory = category, selectedSubTabIndex = 0) }
    }
    
    fun setGenderProfile(profile: GenderProfile) {
        viewModelScope.launch {
            val login = authRepository.currentUser != null
            if (!UserPreferencesManager.setGender(profile, belumTerkirim = login)) return@launch // profil sudah terkunci
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                authRepository.syncUserPreferences(
                    gender = profile.name,
                    isHaidhMode = UserPreferencesManager.isHaidhMode.value,
                    haidhDates = UserPreferencesManager.getHaidhDates().toList()
                ).onSuccess { if (login) UserPreferencesManager.genderTerkirim() }
            }
        }
    }

    // ---------- Mode Cuti per jam (Paket 2) ----------

    private suspend fun jalankanSinkronModeCuti() {
        if (!modeCutiMutex.tryLock()) return
        try {
            runCatching {
                researchLogRepository.selaraskanPeriodeCuti(
                    UserPreferencesManager.isHaidhMode.value, UserPreferencesManager.getHaidhDates()
                )
                val hasil = researchLogRepository.sinkronModeCuti(UserPreferencesManager.gender.value == GenderProfile.FEMALE)
                if (hasil.berubah > 0) researchLogRepository.scheduleUpload()
                antreanTanyaHaid = hasil.tanyaHaid
                tampilkanPertanyaanCutiBerikutnya()
            }.onFailure { runCatching { com.islami.Aha.util.logCrashlyticsSafe(it) } }
        } finally {
            modeCutiMutex.unlock()
        }
    }

    /** Mode Cuti aktif, atau baru selesai (< 1 hari): waktu sholat baru bisa masuk ke masa haid. */
    private fun perluSinkronModeCutiTiapMenit(nowMs: Long): Boolean =
        UserPreferencesManager.isHaidhMode.value ||
            researchLogRepository.periodeCuti.periode().any { (it.selesaiMs ?: nowMs) > nowMs - 26 * 60 * 60 * 1000L }

    private fun tampilkanPertanyaanCutiBerikutnya() {
        if (_uiState.value.pertanyaanCuti != null || _uiState.value.dialogModeCuti != null) return
        val slot = antreanTanyaHaid.firstOrNull() ?: return
        val mulai = researchLogRepository.periodeCuti.periode()
            .firstOrNull { it.mulaiMs > slot.mulaiMs && it.mulaiMs < slot.akhirMs }?.mulaiMs ?: return
        _uiState.update { it.copy(pertanyaanCuti = PertanyaanCuti.SudahSempat(slot, mulai)) }
    }

    private fun lanjutPertanyaanCuti(selesai: com.islami.Aha.data.research.ModeCutiPerJam.SlotWaktu?) {
        antreanTanyaHaid = antreanTanyaHaid.filter { it != selesai }
        _uiState.update { it.copy(pertanyaanCuti = null) }
        tampilkanPertanyaanCutiBerikutnya()
    }

    /** Tombol Mode Cuti: menyalakan menanyakan jam mulai, mematikan menanyakan jam suci. */
    fun toggleHaidhMode(enabled: Boolean) {
        val now = System.currentTimeMillis()
        val periode = researchLogRepository.periodeCuti
        if (enabled) {
            val palingAwal = periode.periode().mapNotNull { it.selesaiMs }.maxOrNull() ?: 0L
            _uiState.update { it.copy(dialogModeCuti = DialogModeCuti.Mulai(palingAwal)) }
        } else {
            val aktif = periode.aktif()
            if (aktif == null) {
                terapkanModeCuti(false, hapusHariIni = false)
                return
            }
            _uiState.update {
                it.copy(dialogModeCuti = DialogModeCuti.Selesai(aktif.mulaiMs, bisaDibatalkan = now - aktif.mulaiMs < 60 * 60 * 1000L))
            }
        }
    }

    fun tutupDialogModeCuti() {
        _uiState.update { it.copy(dialogModeCuti = null) }
        tampilkanPertanyaanCutiBerikutnya()
    }

    fun mulaiModeCuti(mulaiMs: Long) {
        _uiState.update { it.copy(dialogModeCuti = null) }
        val p = researchLogRepository.mulaiPeriodeCuti(mulaiMs)
        if (p == null) {
            showSnackbar("Jam mulai tidak bisa dipakai (tumpang tindih dengan periode sebelumnya)")
            return
        }
        terapkanModeCuti(true)
        // Tanggal yang tersentuh sejak jam mulai (mis. mulai kemarin malam) ikut menjadi tanggal haid.
        val zona = java.time.ZoneId.systemDefault()
        val dari = java.time.Instant.ofEpochMilli(mulaiMs).atZone(zona).toLocalDate()
        UserPreferencesManager.setHaidhDates(
            generateSequence(dari) { it.plusDays(1) }.takeWhile { !it.isAfter(DateUtils.hariIni()) }.map { it.toString() }.toList()
        )
    }

    fun selesaiModeCuti(suciMs: Long) {
        _uiState.update { it.copy(dialogModeCuti = null) }
        val p = researchLogRepository.selesaiPeriodeCuti(suciMs)
        if (p == null) {
            showSnackbar("Jam suci harus setelah jam mulai halangan")
            return
        }
        terapkanModeCuti(false, hapusHariIni = false)
        viewModelScope.launch {
            jalankanSinkronModeCuti()
            // Dimatikan terlambat: tanya sholat yang sudah dikerjakan sejak suci.
            val now = System.currentTimeMillis()
            val zona = java.time.ZoneId.systemDefault()
            val dari = java.time.Instant.ofEpochMilli(suciMs).atZone(zona).toLocalDate().minusDays(1)
            val slots = generateSequence(dari) { it.plusDays(1) }.takeWhile { !it.isAfter(DateUtils.hariIni()) }
                .flatMap { researchLogRepository.slotModeCuti(it) }.toList()
            val belumDicatat = com.islami.Aha.data.research.ModeCutiPerJam.waktuSejakSuci(p, slots, now).filter { s ->
                researchLogRepository.statusSlot(
                    com.islami.Aha.data.research.SlotRef(
                        com.islami.Aha.data.research.IbadahSlot(com.islami.Aha.data.research.ResearchSchema.Jenis.SHOLAT_WAJIB, s.detail, null), null
                    ), s.tanggal.toString()
                ) == null
            }
            if (belumDicatat.isNotEmpty() && now - suciMs > 60_000L) {
                _uiState.update { it.copy(pertanyaanCuti = PertanyaanCuti.SejakSuci(suciMs, belumDicatat)) }
            }
        }
    }

    /** Mode Cuti tadi salah tekan: periode dihapus (juga dari server) dan tanggal hari ini dibuang. */
    fun batalkanModeCuti() {
        _uiState.update { it.copy(dialogModeCuti = null) }
        val aktif = researchLogRepository.periodeCuti.aktif() ?: return
        researchLogRepository.periodeCuti.hapus(aktif.id)
        terapkanModeCuti(false, hapusHariIni = true)
        val zona = java.time.ZoneId.systemDefault()
        var t = java.time.Instant.ofEpochMilli(aktif.mulaiMs).atZone(zona).toLocalDate()
        while (!t.isAfter(DateUtils.hariIni())) { UserPreferencesManager.hapusTanggalHaid(t.toString()); t = t.plusDays(1) }
        researchLogRepository.scheduleUpload()
    }

    fun jawabSudahSempat(q: PertanyaanCuti.SudahSempat, sudah: Boolean) {
        if (sudah) {
            val akhir = minOf(q.mulaiHaidMs, System.currentTimeMillis(), q.slot.akhirMs)
            _uiState.update { it.copy(pertanyaanCuti = PertanyaanCuti.JamSholat(q.slot, akhir)) }
            return
        }
        viewModelScope.launch {
            if (researchLogRepository.jawabBelumSholatSebelumHaid(q.slot.tanggal.toString(), q.slot.detail)) {
                researchLogRepository.scheduleUpload()
            }
            lanjutPertanyaanCuti(q.slot)
        }
    }

    fun simpanJamSholatCuti(q: PertanyaanCuti.JamSholat, jamMs: Long) {
        viewModelScope.launch {
            defaultHabitCompletion.catatKonfirmasiModeCuti(q.slot.tanggal.toString(), q.slot.detail, jamMs)
            lanjutPertanyaanCuti(q.slot)
        }
    }

    /** Batal memilih jam: kembali ke pertanyaan "Sudah sempat sholat ...?". */
    fun batalJamSholatCuti(q: PertanyaanCuti.JamSholat) {
        _uiState.update { it.copy(pertanyaanCuti = null) }
        tampilkanPertanyaanCutiBerikutnya()
    }

    fun simpanSejakSuci(dikerjakan: List<Pair<com.islami.Aha.data.research.ModeCutiPerJam.SlotWaktu, Long>>) {
        _uiState.update { it.copy(pertanyaanCuti = null) }
        viewModelScope.launch {
            dikerjakan.forEach { (s, jam) -> defaultHabitCompletion.catatKonfirmasiModeCuti(s.tanggal.toString(), s.detail, jam) }
            tampilkanPertanyaanCutiBerikutnya()
        }
    }

    private fun terapkanModeCuti(enabled: Boolean, hapusHariIni: Boolean = !enabled) {
        // Sinkron (bukan di dalam launch): periode dan status Mode Cuti harus berubah bersamaan, supaya
        // selaraskanPeriodeCuti tidak melihat keadaan setengah jadi dan membuat/menutup periode sendiri.
        UserPreferencesManager.setHaidhMode(enabled, reason = "toggleHaidhMode(UI)", hapusHariIni = hapusHariIni)
        viewModelScope.launch {
            // Widget menyembunyikan hitungan sholat saat Mode Cuti: gambar ulang.
            com.islami.Aha.ui.widget.AhaWidgetUpdater.requestUpdate(context)

            // Sync immediately instead of 2 second delay to prevent state loss on navigation
            syncHaidhJob?.cancel()
            syncHaidhJob = launch {
                val result = kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                    authRepository.syncUserPreferences(
                        gender = UserPreferencesManager.gender.value.name,
                        isHaidhMode = enabled,
                        haidhDates = UserPreferencesManager.getHaidhDates().toList()
                    )
                }
                result.onFailure { err ->
                    val errorMsg = context.getString(R.string.error_sync_cloud, err.message ?: "")
                    showSnackbar(errorMsg)
                }
            }
            // Reschedule alarms immediately to apply the new Haidh state
            rescheduleAllAlarms()
            
            if (enabled) {
                NotificationScheduler.scheduleHaidhReminder(context, 8, 0) // Schedule for 08:00 AM 10 days later
            }
        }
    }

    private suspend fun rescheduleAllAlarms() {
        // First, clear all existing alarms
        NotificationScheduler.cancelAllAlarms(context)
        
        // If global notifications are off, we don't reschedule anything
        if (!isGlobalNotificationEnabled()) return
        
        val isHaidh = UserPreferencesManager.isHaidhMode.value

        val allHabits = habitDao.getHabitsSnapshot()
        allHabits.forEach { habit ->
            if (isHaidh && (habit.category.startsWith("Sholat") || habit.category.startsWith("Puasa"))) return@forEach
            val reminderTime = parseHourMinute(habit.time)
            if (habit.isReminderEnabled && reminderTime != null) {
                NotificationScheduler.scheduleHabitReminder(
                    context = context,
                    habitId = "default_${habit.id}",
                    habitName = habit.name,
                    hour = reminderTime.first,
                    minute = reminderTime.second
                )
            }
        }
        
        val currentSunnah = _uiState.value.sunnahHabits
        currentSunnah.forEach { habit ->
            if (isHaidh && (habit.category == com.islami.Aha.ui.addhabit.SunnahCategoryType.SHOLAT || habit.category == com.islami.Aha.ui.addhabit.SunnahCategoryType.PUASA)) return@forEach
            if (habit.reminderEnabled) {
                val reminderTimeStr = habit.reminderTime
                if (reminderTimeStr != null) {
                    val reminderTime = parseHourMinute(reminderTimeStr)
                    if (reminderTime != null) {
                        NotificationScheduler.scheduleHabitReminder(
                            context = context,
                            habitId = habit.id,
                            habitName = habit.name,
                            hour = reminderTime.first,
                            minute = reminderTime.second
                        )
                    }
                }
            }
        }
    }
    
    fun dismissGenderPrompt() {
        viewModelScope.launch {
            UserPreferencesManager.setHasSeenPrompt()
            authRepository.syncUserPreferences(
                gender = UserPreferencesManager.gender.value.name,
                isHaidhMode = UserPreferencesManager.isHaidhMode.value,
                haidhDates = UserPreferencesManager.getHaidhDates().toList()
            )
        }
    }

    fun selectSubTab(index: Int) {
        _uiState.update { it.copy(selectedSubTabIndex = index) }
    }

    fun toggleSunnahHabitCompletion(id: String) {
        val habit = sunnahHabitSharedViewModel.getHabitById(id)?.let { _uiState.value.tampilanSunnah(it) } ?: return
        val willComplete = !habit.isCompletedToday
        // P1: kartu terkunci tidak diteruskan (repository juga menolaknya).
        if (willComplete) _uiState.value.terbukaPukul("sunnah_$id")?.let { jam ->
            showSnackbar(com.islami.Aha.ui.home.components.teksPesanTerkunci(habit.name, jam))
            return
        }
        sunnahHabitSharedViewModel.toggleHabitComplete(id)
        if (willComplete) setelahMencentang()
        showSnackbar(
            if (willComplete) {
                "${habit.name} ditandai selesai"
            } else {
                "${habit.name} dibatalkan dari selesai"
            }
        )
    }

    fun toggleSunnahReminder(id: String) {
        val habit = sunnahHabitSharedViewModel.getHabitById(id) ?: return
        val willEnable = !habit.reminderEnabled
        if (willEnable) {
            val capability = NotificationScheduler.getNotificationCapability(context)
            if (capability != NotificationScheduler.NotificationCapability.AVAILABLE) {
                showNotificationCapabilityNotice(capability)
                return
            }
        }
        sunnahHabitSharedViewModel.toggleReminder(id)

        val reminderTime = parseHourMinute(habit.reminderTime)
        if (willEnable && reminderTime != null && isGlobalNotificationEnabled()) {
            NotificationScheduler.scheduleHabitReminder(
                context = context,
                habitId = id,
                habitName = habit.name,
                hour = reminderTime.first,
                minute = reminderTime.second
            )
        } else {
            NotificationScheduler.cancelHabitReminder(context, id)
        }
        showSnackbar(
            if (willEnable) {
                "Pengingat ${habit.name} diaktifkan"
            } else {
                "Pengingat ${habit.name} dimatikan"
            }
        )
    }

    fun removeSunnahHabit(id: String) {
        val habit = sunnahHabitSharedViewModel.getHabitById(id)
        if (habit?.reminderEnabled == true) {
            NotificationScheduler.cancelHabitReminder(context, id)
        }
        sunnahHabitSharedViewModel.removeHabit(id)
        habit?.name?.let { showSnackbar("$it dihapus") }
    }

    fun refreshData() {
        _uiState.update { it.copy(isRefreshing = true) }
        refreshLocation(force = true, closeRefreshingOnFinish = true)
        // Timeout fallback - dismiss refresh after 5 seconds
        viewModelScope.launch {
            delay(REFRESH_TIMEOUT_MS)
            if (_uiState.value.isRefreshing) {
                _uiState.update { it.copy(isRefreshing = false) }
            }
        }
    }

    fun refreshLocation(force: Boolean = false, closeRefreshingOnFinish: Boolean = false) {
        val now = System.currentTimeMillis()
        if (_uiState.value.isLocationLoading) {
            if (closeRefreshingOnFinish) {
                _uiState.update { it.copy(isRefreshing = false) }
            }
            return
        }
        if (!force) {
            val elapsed = now - lastLocationRefreshAtMs
            if (elapsed in 1 until LOCATION_REFRESH_MIN_INTERVAL_MS) {
                return
            }
        }
        lastLocationRefreshAtMs = now
        val cached = LocationHelper.getCachedLocationQuick(context)
        _uiState.update { current ->
            current.copy(
                location = cached?.cityName ?: current.location,
                isLocationLoading = true
            )
        }

        if (!_uiState.value.fardhuScheduleByLocationEnabled) {
            if (cached != null) {
                launchSafely("syncPrayerTimesByCachedLocation") {
                    try {
                        syncPrayerTimesByLocation(cached.latitude, cached.longitude)
                    } finally {
                        _uiState.update { current ->
                            current.copy(
                                location = cached.cityName,
                                isLocationLoading = false,
                                isRefreshing = if (closeRefreshingOnFinish) false else current.isRefreshing
                            )
                        }
                    }
                }
            } else {
                launchSafely("applyDefaultFardhuTimes") {
                    try {
                        if (!terapkanJadwalTanpaLokasi()) {
                            applyDefaultFardhuTimes()
                            markPrayerTimeUsingDefault()
                            updateCurrentTimeAndPrayerInfo()
                        }
                        clearSyncNotice()
                    } finally {
                        _uiState.update { current ->
                            current.copy(
                                isLocationLoading = false,
                                isRefreshing = if (closeRefreshingOnFinish) false else current.isRefreshing
                            )
                        }
                    }
                }
            }
            return
        }

        LocationHelper.getLastLocation(
            context = context,
            onResult = { result ->
                launchSafely("syncPrayerTimesByLocation") {
                    try {
                        syncPrayerTimesByLocation(result.latitude, result.longitude)
                    } finally {
                        perbaruiDomisiliGps()
                        _uiState.update { current ->
                            current.copy(
                                location = result.cityName,
                                isLocationLoading = false,
                                isRefreshing = if (closeRefreshingOnFinish) false else current.isRefreshing
                            )
                        }
                    }
                }
            },
            onError = { message ->
                _uiState.update { current ->
                    current.copy(
                        location = message,
                        isLocationLoading = false,
                        isRefreshing = if (closeRefreshingOnFinish) false else current.isRefreshing
                    )
                }
                // Lokasi gagal: jadwal hari ini tetap dari jadwal tersimpan / hitungan lokal.
                launchSafely("terapkanJadwalTanpaLokasi") { terapkanJadwalTanpaLokasi() }
            }
        )
    }

    /**
     * Urutan sumber jadwal (A3): (a) jadwal tersimpan untuk hari ini, (b) API kalender 30 hari
     * (disimpan per tanggal), (c) perhitungan di HP. Koordinat hanya disimpan di HP.
     */
    private suspend fun syncPrayerTimesByLocation(latitude: Double, longitude: Double) {
        val hariIni = com.islami.Aha.util.DateUtils.hariIni()
        jadwalTersimpan.catatLokasi(latitude, longitude)
        val tersimpan = jadwalTersimpan.tersimpan(hariIni)
        if (tersimpan != null) terapkanJadwal(tersimpan.keFardhuTimesHp(hariIni))

        when (
            val result = withContext(Dispatchers.IO) {
                PrayerTimeApiService.fetchKalenderResult(latitude, longitude, hariIni)
            }
        ) {
            is PrayerTimeApiService.KalenderResult.Success -> {
                jadwalTersimpan.simpanKalender(latitude, longitude, result.zona, PrayerTimeApiService.METHOD_ID, result.hari, hariIni)
                val hari = result.hari.getValue(hariIni)
                markPrayerTimeSyncedFromApi()
                clearSyncNotice()
                if (hari != tersimpan?.jadwal || result.zona != tersimpan.zona) {
                    terapkanJadwal(keFardhuTimesHp(hari, result.zona, hariIni))
                }
            }
            is PrayerTimeApiService.KalenderResult.Failure -> {
                if (tersimpan == null) {
                    val lokal = jadwalTersimpan.untukTanggal(hariIni)
                    if (lokal != null) {
                        terapkanJadwal(lokal.keFardhuTimesHp(hariIni))
                        markPrayerTimeComputedLocally()
                    }
                    showSyncNotice(result.userMessage)
                }
            }
        }
    }

    /** Pasang jadwal [times] ke habit fardhu, kartu Ramadan, dan pengingat. */
    private suspend fun terapkanJadwal(times: PrayerTimeApiService.FardhuTimes) {
        val mapping = listOf(
            "Sholat Subuh" to times.subuh,
            "Sholat Dzuhur" to times.dzuhur,
            "Sholat Ashar" to times.ashar,
            "Sholat Maghrib" to times.maghrib,
            "Sholat Isya" to times.isya
        )

        mapping.forEach { (habitName, time) ->
            if (HHMM_REGEX.matches(time)) {
                habitDao.updateFardhuTimeByName(habitName, time)
            }
        }

        sharedPreferences.edit()
            .putString(KEY_JADWAL_IMSAK, times.imsak.takeIf { HHMM_REGEX.matches(it) })
            .putString(KEY_JADWAL_TERBIT, times.terbit.takeIf { HHMM_REGEX.matches(it) })
            .apply()

        _uiState.update {
            it.copy(
                ramadanImsakTime = times.imsak,
                ramadanIftarTime = times.maghrib,
                jadwalImsak = times.imsak.takeIf { t -> HHMM_REGEX.matches(t) }.orEmpty(),
                jadwalTerbit = times.terbit.takeIf { t -> HHMM_REGEX.matches(t) }.orEmpty()
            )
        }
        updateCurrentTimeAndPrayerInfo()

        val globalEnabled = isGlobalNotificationEnabled()
        val isHaidh = UserPreferencesManager.isHaidhMode.value

        // Keep user reminder behavior intact: only reschedule habits that are currently enabled.
        habitDao.getFardhuHabits().forEach { habit ->
            if (!globalEnabled || (isHaidh && (habit.category.startsWith("Sholat") || habit.category.startsWith("Puasa")))) {
                NotificationScheduler.cancelHabitReminder(context, "default_${habit.id}")
                return@forEach
            }
            val reminderTime = parseHourMinute(habit.time)
            if (habit.isReminderEnabled && reminderTime != null) {
                NotificationScheduler.scheduleHabitReminder(
                    context = context,
                    habitId = "default_${habit.id}",
                    habitName = habit.name,
                    hour = reminderTime.first,
                    minute = reminderTime.second
                )
            }
        }
        // Paket 1: kunci kartu langsung mengikuti jadwal baru, tidak menunggu menit berikutnya.
        runCatching { muatJendelaSholat() }
        clearSyncNotice()
    }

    fun refreshAuthState() {
        val isLoggedIn = sharedPreferences.getBoolean(KEY_IS_LOGGED_IN, false)
        val userName = if (isLoggedIn) {
            sharedPreferences.getString(KEY_USER_NAME, "Pengguna").orEmpty().ifBlank { "Pengguna" }
        } else {
            ""
        }
        val wasLoggedIn = _uiState.value.isLoggedIn
        _uiState.update {
            it.copy(
                isLoggedIn = isLoggedIn,
                userName = userName
            )
        }
        hitungLengkapiProfil()

        if (!wasLoggedIn && isLoggedIn && !hasFetchedInitialCloudData) {
            hasFetchedInitialCloudData = true
            launchSafely("syncCloudDataOnLogin") {
                handleAccountBoundaryBeforeSync()
                // Keputusan penelitian milik akun sebelumnya sudah dihapus saat logout: tanya lagi.
                hitungLengkapiProfil()
                val syncStatuses = listOf(
                    sunnahHabitSharedViewModel.syncFromCloudIfLoggedInAwait(),
                    completionSyncRepository.restoreFromCloud(),
                    completionSyncRepository.syncPendingRecords(),
                    researchLogRepository.restoreFromCloudIfNeeded()
                )
                tilawahState.syncOnLogin()
                dzikirHabitRepository.syncOnLogin()
                researchLogRepository.pulihkanProfilDariServer()
                researchLogRepository.scheduleUpload()
                
                val prefsResult = authRepository.fetchUserPreferences()
                val prefs = prefsResult.getOrNull()?.takeIf { it.isNotEmpty() }
                if (prefs != null) {
                    val genderStr = prefs["genderProfile"] as? String
                    if (genderStr != null) {
                        runCatching { com.islami.Aha.util.GenderProfile.valueOf(genderStr) }.getOrNull()?.let { profile ->
                            // Profil di server permanen dan menang atas pilihan lokal.
                            UserPreferencesManager.setGenderFromCloud(profile)
                        }
                    }
                    val cloudAge = com.islami.Aha.util.AgeRange.fromCode(prefs["rentangUsia"] as? String)
                    if (cloudAge != null && UserPreferencesManager.ageRange.value == null) {
                        UserPreferencesManager.setAgeRange(cloudAge, prefs["izinWali"] as? Boolean ?: false)
                    }
                    val haidhDates = (prefs["haidhDates"] as? List<*>)?.mapNotNull { it as? String }
                    if (haidhDates != null) {
                        UserPreferencesManager.setHaidhDates(haidhDates)
                    }
                    val isHaidh = prefs["isHaidhMode"] as? Boolean
                    if (isHaidh != null) {
                        UserPreferencesManager.setHaidhMode(isHaidh)
                    }
                    UserPreferencesManager.syncHaidhDates()
                    UserPreferencesManager.setHasSeenPrompt()
                }
                // Profil/usia yang baru ada di HP (mis. dipilih saat tamu) didorong ke server.
                if (UserPreferencesManager.isGenderLocked || UserPreferencesManager.ageRange.value != null ||
                    UserPreferencesManager.isGenderBelumTerkirim
                ) {
                    // Local has data but cloud doesn't (or fetch failed), sync up to cloud
                    authRepository.syncUserPreferences(
                        gender = UserPreferencesManager.gender.value.name,
                        isHaidhMode = UserPreferencesManager.isHaidhMode.value,
                        haidhDates = UserPreferencesManager.getHaidhDates().toList()
                    ).onSuccess { UserPreferencesManager.genderTerkirim() }
                }
                
                syncTodayCompletionsToUiState()
                val firstIssue = syncStatuses.firstOrNull { it.hasIssue }?.userMessage
                if (firstIssue.isNullOrBlank()) {
                    clearSyncNotice()
                } else {
                    showSyncNotice(firstIssue)
                }
            }
        } else if (!isLoggedIn) {
            hasFetchedInitialCloudData = false
        }
    }

    private fun isGlobalNotificationEnabled(): Boolean {
        return sharedPreferences.getBoolean(NotificationScheduler.KEY_GLOBAL_NOTIFICATION_ENABLED, true)
    }

    private fun resetDefaultHabitsIfNewDay() {
        launchSafely("resetDefaultHabitsIfNewDay") {
            defaultHabitCompletion.ensureDailyReset()
        }
    }

    private fun launchSafely(tag: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            runCatching { block() }
                .onFailure { error ->
                    Log.e("HomeViewModel", "Startup task failed: $tag", error)
                    runCatching { com.islami.Aha.util.logCrashlyticsSafe(error) }
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            showSyncNotice = if (error.isLikelyNetworkErrorForHome()) true else it.showSyncNotice,
                            syncNoticeMessage = if (error.isLikelyNetworkErrorForHome()) {
                                DEFAULT_OFFLINE_NOTICE
                            } else {
                                it.syncNoticeMessage
                            }
                        )
                    }
                }
        }
    }

    private fun showSyncNotice(message: String = DEFAULT_OFFLINE_NOTICE) {
        _uiState.update {
            it.copy(
                showSyncNotice = true,
                syncNoticeMessage = message
            )
        }
    }

    fun clearSnackbar() {
        _uiState.update { current ->
            if (current.snackbarMessage == null) return@update current
            current.copy(snackbarMessage = null)
        }
    }

    private fun showSnackbar(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    private fun showNotificationCapabilityNotice(
        capability: NotificationScheduler.NotificationCapability
    ) {
        val message = when (capability) {
            NotificationScheduler.NotificationCapability.PERMISSION_DENIED ->
                context.getString(com.islami.Aha.R.string.notification_permission_required_message)
            NotificationScheduler.NotificationCapability.SYSTEM_DISABLED ->
                context.getString(com.islami.Aha.R.string.notification_system_disabled_message)
            NotificationScheduler.NotificationCapability.CHANNEL_DISABLED ->
                context.getString(com.islami.Aha.R.string.notification_channel_disabled_message)
            NotificationScheduler.NotificationCapability.AVAILABLE -> return
        }
        _uiState.update {
            it.copy(
                showSyncNotice = true,
                syncNoticeMessage = message
            )
        }
    }

    private fun clearSyncNotice() {
        _uiState.update { current ->
            if (!current.showSyncNotice) return@update current
            current.copy(showSyncNotice = false, syncNoticeMessage = "")
        }
    }
}
