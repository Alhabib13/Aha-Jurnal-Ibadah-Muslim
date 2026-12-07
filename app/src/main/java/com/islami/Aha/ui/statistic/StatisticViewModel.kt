package com.islami.Aha.ui.statistic

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.islami.Aha.data.repository.FeatureConfigRepository
import com.islami.Aha.data.local.HabitCompletionDao
import com.islami.Aha.data.local.HabitDao
import com.islami.Aha.ui.addhabit.SunnahCategoryType
import com.islami.Aha.ui.shared.SunnahHabitSharedViewModel
import com.islami.Aha.util.DateUtils
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.firstOrNull
import com.islami.Aha.data.quran.QuranCalculator
import com.islami.Aha.data.quran.QuranData
import com.islami.Aha.data.research.ResearchSchema
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import javax.inject.Inject

private data class StatCombineData(
    val habits: List<com.islami.Aha.data.model.Habit>,
    val sunnahHabits: List<com.islami.Aha.domain.model.SunnahHabit>,
    val config: com.islami.Aha.data.repository.AppFeatureConfig,
    val haidhDates: Set<String>,
    val researchTick: String
)

data class PastDayHabitItem(
    val habitKey: String, // e.g. "default_1" or "sunnah_abc"
    val name: String,
    val isCompleted: Boolean,
    val category: String,
    val isSunnah: Boolean,
    /** Paket 2: waktu sholat ini udzur (Mode Cuti per jam): ditampilkan terkunci. */
    val udzur: Boolean = false,
    /** 1.3.1: tanggal ini ditandai "Tertinggal" (status "tidak", belum dicentang). */
    val tertinggal: Boolean = false,
    /** 1.3.1: baris ini punya tombol Tertinggal (sama dengan kartu Beranda). */
    val bisaTertinggal: Boolean = false
)

data class StatisticUiState(
    val isLoading: Boolean = true,
    /** "Kamis, 15 Oktober 2026 · 4 Jumadil Awal 1448 H" */
    val judulTanggal: String = "",
    val todayCompleted: Int = 0,
    val todayTotal: Int = 0,
    /** "5 sholat fardhu + 2 dzikir pilihanmu"; kosong bila tidak ada ibadah harian. */
    val rincianHariIni: String = "",
    val modeCuti: Boolean = false,
    val currentStreak: Int = 0,
    val bulan: YearMonth = YearMonth.now(),
    val labelBulan: String = "",
    val labelHijriBulan: String = "",
    val bisaMaju: Boolean = false,
    val kalender: List<HariKalender?> = emptyList(),
    val tanggalDipilih: String = "",
    val judulTanggalDipilih: String = "",
    val chipsDipilih: List<ChipCatatan> = emptyList(),
    val tanggalDipilihCuti: Boolean = false,
    val tanggalDipilihPuasa: String? = null,
    val pekan: RingkasanPekan = RingkasanPekan(),
    val punyaDzikir: Boolean = false,
    val punyaSunnah: Boolean = false,
    /** Juz posisi bacaan harian; null = belum ada sesi. */
    val khatamJuz: Int? = null,
    val khatamKeterangan: String = "",
    val khatamPerkiraan: PerkiraanKhatam? = null,
    val sholatBulan: RingkasanSholatBulan = RingkasanSholatBulan()
) {
    val tanggalDipilihHariIni: Boolean get() = tanggalDipilih == DateUtils.getTodayKey()
}

@HiltViewModel
class StatisticViewModel @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
    private val habitCompletionDao: HabitCompletionDao,
    private val habitDao: HabitDao,
    private val sunnahHabitSharedViewModel: SunnahHabitSharedViewModel,
    private val featureConfigRepository: FeatureConfigRepository,
    private val completionSyncRepository: com.islami.Aha.data.repository.CompletionSyncRepository,
    private val researchLogRepository: com.islami.Aha.data.research.ResearchLogRepository,
    private val activityStats: com.islami.Aha.data.research.ActivityStatsRepository,
    private val tilawahState: com.islami.Aha.data.research.TilawahStateRepository,
    private val defaultHabitCompletion: com.islami.Aha.data.repository.DefaultHabitCompletionRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(StatisticUiState())
    val uiState: StateFlow<StatisticUiState> = _uiState.asStateFlow()

    private var statsJob: kotlinx.coroutines.Job? = null

    private val _selectedPastDate = MutableStateFlow<String?>(null)
    val selectedPastDate: StateFlow<String?> = _selectedPastDate.asStateFlow()

    /** Paket 1: sholat wajib hari lampau yang dicentang setelah waktunya habis ("Kapan kamu sholat ...?"). */
    private val _pertanyaanTerlambat = MutableStateFlow<PastDayHabitItem?>(null)
    val pertanyaanTerlambat: StateFlow<PastDayHabitItem?> = _pertanyaanTerlambat.asStateFlow()
    /** Paket 1: sesudah memilih qadha: alasan. */
    private val _pertanyaanAlasan = MutableStateFlow<PastDayHabitItem?>(null)
    val pertanyaanAlasan: StateFlow<PastDayHabitItem?> = _pertanyaanAlasan.asStateFlow()

    private val _pastDayHabits = MutableStateFlow<List<PastDayHabitItem>>(emptyList())
    val pastDayHabits: StateFlow<List<PastDayHabitItem>> = _pastDayHabits.asStateFlow()

    private val _bulan = MutableStateFlow(YearMonth.now())
    private val _tanggal = MutableStateFlow(DateUtils.getTodayKey())
    /** Dinaikkan setelah catatan hari lampau diubah lewat lembar (tabel itu tidak punya Flow). */
    private val _muatUlang = MutableStateFlow(0)

    private val idLocale = Locale.forLanguageTag("id-ID")

    init {
        featureConfigRepository.refresh()
        loadStatistics()
    }

    fun bulanSebelumnya() { _bulan.update { it.minusMonths(1) } }

    fun bulanBerikutnya() { _bulan.update { b -> if (b < YearMonth.now()) b.plusMonths(1) else b } }

    fun pilihTanggal(tanggal: String) {
        if (tanggal > DateUtils.getTodayKey()) return
        _tanggal.value = tanggal
    }

    private fun loadStatistics() {
        statsJob?.cancel()
        statsJob = viewModelScope.launch {
            val sumber = combine(
                habitDao.getHabits(),
                sunnahHabitSharedViewModel.sunnahHabits,
                featureConfigRepository.featureConfig,
                com.islami.Aha.util.UserPreferencesManager.haidhDates,
                activityStats.observeChanges()
            ) { habits, sunnahHabits, config, haidhDates, researchTick ->
                StatCombineData(habits, sunnahHabits, config, haidhDates, researchTick)
            }
            combine(sumber, _bulan, _tanggal, tilawahState.version, _muatUlang) { data, bulan, tanggal, _, _ ->
                Triple(data, bulan, tanggal)
            }.collectLatest { (data, bulan, tanggal) -> hitung(data, bulan, tanggal) }
        }
    }

    private suspend fun hitung(data: StatCombineData, bulan: YearMonth, tanggal: String) {
        val habits = data.habits
        val sunnahHabits = data.sunnahHabits
        val config = data.config
        val haidhDates = data.haidhDates
        val todayKey = DateUtils.getTodayKey()
        val isTodayHaidh = haidhDates.contains(todayKey)
        val visibleHabits = habits.filter {
            if (it.category == "Puasa Wajib" && (!DateUtils.isRamadanMonth() || !config.puasaWajibRamadanEnabled)) return@filter false
            if (it.category == "Sholat Tarawih" && (!DateUtils.isRamadanMonth() || !config.sholatTarawihEnabled)) return@filter false
            if (isTodayHaidh && (it.category.startsWith("Sholat") || it.category.startsWith("Puasa"))) return@filter false
            true
        }
        val visibleSunnahHabits = sunnahHabits.filter {
            !(isTodayHaidh && (it.category == SunnahCategoryType.SHOLAT || it.category == SunnahCategoryType.PUASA))
        }

        // Hari ini: sholat/puasa harian + sunnah + dzikir pilihan. Tilawah/iqro di luar hitungan.
        val dzikir = activityStats.getDzikirProgress(todayKey, isTodayHaidh)
        val fardhuTotal = visibleHabits.count { it.category == "Sholat Fardhu" }
        val lainTotal = visibleHabits.size - fardhuTotal + visibleSunnahHabits.size
        val todayCompleted = visibleHabits.count { it.isCompleted } + visibleSunnahHabits.count { it.isCompletedToday } + dzikir.done
        val todayTotal = visibleHabits.size + visibleSunnahHabits.size + dzikir.total
        val rincian = listOfNotNull(
            fardhuTotal.takeIf { it > 0 }?.let { "$it sholat fardhu" },
            lainTotal.takeIf { it > 0 }?.let { "$it sunnah & puasa" },
            dzikir.total.takeIf { it > 0 }?.let { "$it dzikir pilihanmu" }
        ).joinToString(" + ")

        val namaHabit = habits.associate { "default_${it.id}" to it.name } +
            sunnahHabits.associate { "sunnah_${it.id}" to it.name }
        val urutanKunci = habits.map { "default_${it.id}" } + sunnahHabits.map { "sunnah_${it.id}" }

        // Kalender bulan.
        val awalBulan = bulan.atDay(1).toString()
        val akhirBulan = bulan.atEndOfMonth().toString()
        val jumlahPerTanggal = activityStats.getDailyCountsBetween(awalBulan, akhirBulan).associate { it.dateKey to it.count }
        val kalender = susunBulan(bulan, jumlahPerTanggal, haidhDates, LocalDate.now(), todayTotal)
        val completionDates = activityStats.getDistinctCompletionDatesDesc()
        val sholatBulan = susunRingkasanSholatBulan(
            bulan = bulan,
            hariIni = LocalDate.now(),
            records = activityStats.getCompletionRecordsBetween(awalBulan, akhirBulan),
            logSholat = activityStats.getSholatWajibBetween(awalBulan, akhirBulan),
            tanggalCuti = haidhDates,
            jumlahFardhu = habits.count { it.category == "Sholat Fardhu" },
            mulaiMencatat = completionDates.lastOrNull()?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        )

        // Detail tanggal terpilih.
        val chips = susunCatatanHari(
            activityStats.getCompletionRecordsBetween(tanggal, tanggal),
            namaHabit,
            urutanKunci,
            activityStats.getAktivitasLainBetween(tanggal, tanggal)
        )

        // 7 hari terakhir.
        val tujuhHari = DateUtils.getDateKeysLastDays(7)
        val pekan = if (tujuhHari.isEmpty()) RingkasanPekan() else susunRingkasanPekan(
            activityStats.getCompletionRecordsBetween(tujuhHari.first(), tujuhHari.last()),
            namaHabit,
            activityStats.getAktivitasLainBetween(tujuhHari.first(), tujuhHari.last())
        )

        // Perjalanan khatam: posisi bacaan harian.
        val posisi = tilawahState.penanda(ResearchSchema.Detail.BACAAN_HARIAN)
        val khatamJuz = posisi?.let { QuranCalculator.juzOf(it) }
        val khatamKeterangan = posisi?.let {
            "Bacaan harian sampai ${com.islami.Aha.ui.home.components.namaSurah(it.surah)} ${it.ayat} · " +
                "halaman ${QuranCalculator.halamanOf(it)} dari ${QuranData.TOTAL_HALAMAN}"
        } ?: "Belum ada sesi bacaan harian. Catat di Beranda, tab Tilawah."
        val khatamPerkiraan = posisi?.let {
            val hari = LocalDate.now()
            perkiraanKhatam(
                halamanSekarang = QuranCalculator.halamanOf(it),
                totalHalaman = QuranData.TOTAL_HALAMAN,
                sesiTilawah = activityStats.getAktivitasLainBetween(
                    hari.minusDays((JENDELA_LAJU_HARI - 1).toLong()).toString(), hari.toString()
                ),
                hariIni = hari,
                target = tilawahState.targetHalaman()
            )
        }

        val tglDipilih = runCatching { LocalDate.parse(tanggal) }.getOrNull()

        _uiState.update {
            it.copy(
                isLoading = false,
                judulTanggal = "${getCurrentDateFormatted()} · ${DateUtils.getHijriDateFormatted()}",
                todayCompleted = todayCompleted,
                todayTotal = todayTotal,
                rincianHariIni = rincian,
                modeCuti = isTodayHaidh,
                currentStreak = calculateCurrentStreak(completionDates, haidhDates),
                bulan = bulan,
                labelBulan = bulan.atDay(1).format(DateTimeFormatter.ofPattern("MMMM yyyy", idLocale)),
                labelHijriBulan = DateUtils.hijriRentang(bulan.atDay(1), bulan.atEndOfMonth()),
                bisaMaju = bulan < YearMonth.now(),
                kalender = kalender,
                tanggalDipilih = tanggal,
                judulTanggalDipilih = tglDipilih?.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", idLocale)) ?: tanggal,
                chipsDipilih = chips,
                tanggalDipilihCuti = haidhDates.contains(tanggal),
                tanggalDipilihPuasa = tglDipilih?.let { com.islami.Aha.util.PuasaMendatang.puasaSunnahPada(it) },
                pekan = pekan,
                punyaDzikir = activityStats.hasDzikirHabits(),
                punyaSunnah = sunnahHabits.isNotEmpty(),
                khatamJuz = khatamJuz,
                khatamKeterangan = khatamKeterangan,
                khatamPerkiraan = khatamPerkiraan,
                sholatBulan = sholatBulan
            )
        }
    }

    private fun getCurrentDateFormatted(): String =
        SimpleDateFormat("EEEE, d MMMM yyyy", idLocale).format(Date())

    private fun calculateCurrentStreak(distinctDatesDesc: List<String>, haidhDates: Set<String>): Int =
        com.islami.Aha.util.HariBerturut.sekarang(
            com.islami.Aha.util.HariBerturut.tanggal(distinctDatesDesc),
            com.islami.Aha.util.HariBerturut.tanggal(haidhDates)
        )

    fun onDayClicked(dateKey: String) {
        _selectedPastDate.value = dateKey
        loadPastDayHabits(dateKey)
    }

    fun dismissPastDayPopup() {
        _selectedPastDate.value = null
        _pastDayHabits.value = emptyList()
    }

    private fun loadPastDayHabits(dateKey: String) {
        viewModelScope.launch {
            val fardhuHabits = habitDao.getHabits().firstOrNull() ?: emptyList()
            val sunnahHabitsList = sunnahHabitSharedViewModel.sunnahHabits.value
            val completions = habitCompletionDao.getRecordsForDate(dateKey)
            val completedKeys = completions.map { it.habitKey }.toSet()
            
            val haidhDates = com.islami.Aha.util.UserPreferencesManager.getHaidhDates()
            val isHaidh = haidhDates.contains(dateKey)

            // Slot tengah hari tanggal itu: Jumat atau Dzuhur, disimpulkan dari catatan yang ada.
            val isJumatEnabled = com.islami.Aha.util.UserPreferencesManager.isJumatEnabled.value
            fun slotTengah(detail: String) = com.islami.Aha.data.research.SlotRef(
                com.islami.Aha.data.research.IbadahSlot(com.islami.Aha.data.research.ResearchSchema.Jenis.SHOLAT_WAJIB, detail, null), null
            )
            val gantiDzuhur = com.islami.Aha.data.research.SholatJumat.simpulkanGanti(
                adaJumat = researchLogRepository.statusSlot(slotTengah(com.islami.Aha.data.research.ResearchSchema.Detail.JUMAT), dateKey) != null,
                adaDzuhur = researchLogRepository.statusSlot(slotTengah(com.islami.Aha.data.research.ResearchSchema.Detail.DZUHUR), dateKey) != null
            )
            val isFriday = com.islami.Aha.data.research.SholatJumat.detailTengahHari(dateKey, isJumatEnabled, gantiDzuhur) ==
                com.islami.Aha.data.research.ResearchSchema.Detail.JUMAT

            val items = mutableListOf<PastDayHabitItem>()
            fardhuHabits.forEach { habit ->
                // Paket 2: sholat fardhu tetap tampil di tanggal Mode Cuti; waktu yang udzur dikunci.
                if (isHaidh && habit.category != "Sholat Fardhu" &&
                    (habit.category.startsWith("Sholat") || habit.category.startsWith("Puasa"))
                ) return@forEach
                val key = "default_${habit.id}"
                var displayTitle = habit.name
                if (isJumatEnabled && isFriday && habit.name == "Sholat Dzuhur") {
                    displayTitle = "Sholat Jumat"
                }
                
                val selesai = completedKeys.contains(key)
                val ref = com.islami.Aha.data.research.ResearchLogRepository.slotForDefaultHabit(displayTitle, habit.category)
                val status = if (habit.category == "Sholat Fardhu") researchLogRepository.statusSlot(ref, dateKey) else null
                val udzur = status == com.islami.Aha.data.research.ResearchSchema.Status.UDZUR
                items.add(PastDayHabitItem(
                    habitKey = key,
                    name = displayTitle,
                    isCompleted = selesai,
                    category = habit.category,
                    isSunnah = false,
                    udzur = udzur,
                    // Hanya sholat wajib, sama dengan Beranda (puasa Ramadhan punya tombol sendiri di sana).
                    tertinggal = !selesai && status == com.islami.Aha.data.research.ResearchSchema.Status.TIDAK,
                    bisaTertinggal = habit.category == "Sholat Fardhu" && !selesai && !udzur
                ))
            }
            sunnahHabitsList.forEach { sunnah ->
                if (isHaidh && (sunnah.category == com.islami.Aha.ui.addhabit.SunnahCategoryType.SHOLAT || sunnah.category == com.islami.Aha.ui.addhabit.SunnahCategoryType.PUASA)) return@forEach
                val key = "sunnah_${sunnah.id}"
                val selesai = completedKeys.contains(key)
                val ref = com.islami.Aha.data.research.ResearchLogRepository
                    .slotForSunnahHabit(sunnah.id, sunnah.name, sunnah.category.name)
                val boleh = ref?.slot?.jenisIbadah in com.islami.Aha.data.research.ResearchSchema.JENIS_BOLEH_TERTINGGAL
                items.add(PastDayHabitItem(
                    habitKey = key,
                    name = sunnah.name,
                    isCompleted = selesai,
                    category = sunnah.category.name,
                    isSunnah = true,
                    tertinggal = !selesai && boleh &&
                        researchLogRepository.statusSlot(ref, dateKey) == com.islami.Aha.data.research.ResearchSchema.Status.TIDAK,
                    bisaTertinggal = boleh && !selesai
                ))
            }
            // Urutan habit dipertahankan (Subuh..Isya, lalu sunnah); fardhu didahulukan.
            _pastDayHabits.value = items.sortedBy { if (it.category == "Sholat Fardhu") 0 else 1 }
        }
    }

    private suspend fun centangBawaan(
        item: PastDayHabitItem, habitId: Int, dateKey: String, willComplete: Boolean, jawabanTerlambat: String?
    ) {
        val sumber = if (willComplete) {
            com.islami.Aha.util.NotifikasiSesi.sumberUntuk(item.habitKey, dateKey)
        } else {
            com.islami.Aha.data.research.ResearchSchema.Sumber.BUKA_APLIKASI
        }
        // cara_sholat tidak ditanyakan di daftar hari lampau: tetap null (tidak diketahui).
        defaultHabitCompletion.setCompleted(habitId, willComplete, sumber, dateKey, jawabanTerlambat = jawabanTerlambat)
        loadPastDayHabits(dateKey)
        _muatUlang.update { it + 1 }
    }

    /** Paket 1: jawaban "Kapan kamu sholat ...?" di daftar hari lampau; qadha lanjut ke alasan. */
    fun jawabSholatTerlambat(item: PastDayHabitItem, jawaban: String) {
        val dateKey = _selectedPastDate.value ?: return
        val habitId = item.habitKey.removePrefix("default_").toIntOrNull() ?: return
        _pertanyaanTerlambat.value = null
        if (jawaban == com.islami.Aha.data.research.ResearchSchema.KeteranganWaktu.QADHA) _pertanyaanAlasan.value = item
        viewModelScope.launch { centangBawaan(item, habitId, dateKey, willComplete = true, jawabanTerlambat = jawaban) }
    }

    fun jawabAlasanTertinggal(item: PastDayHabitItem, alasan: String?) {
        val dateKey = _selectedPastDate.value
        _pertanyaanAlasan.value = null
        val habitId = item.habitKey.removePrefix("default_").toIntOrNull() ?: return
        if (alasan == null || dateKey == null) return
        viewModelScope.launch { defaultHabitCompletion.setAlasanTertinggal(habitId, dateKey, alasan) }
    }

    fun tutupPertanyaanSholat() {
        _pertanyaanTerlambat.value = null
        _pertanyaanAlasan.value = null
    }

    /**
     * 1.3.1: tombol "Tandai tertinggal" di lembar Catat susulan, jalur yang sama dengan kartu Beranda
     * (status "tidak", sumber buka_aplikasi) tetapi untuk tanggal yang dipilih. Sholat wajib lanjut
     * ke pertanyaan alasan seperti di Beranda.
     */
    fun tandaiTertinggalPastDay(item: PastDayHabitItem) {
        val dateKey = _selectedPastDate.value ?: return
        if (item.isCompleted || item.udzur || !item.bisaTertinggal) return
        viewModelScope.launch {
            val ok = if (item.isSunnah) {
                sunnahHabitSharedViewModel.markTertinggal(item.habitKey.removePrefix("sunnah_"), dateKey)
            } else {
                val habitId = item.habitKey.removePrefix("default_").toIntOrNull() ?: return@launch
                defaultHabitCompletion.markTertinggal(
                    habitId, dateKey, com.islami.Aha.data.research.ResearchSchema.Sumber.BUKA_APLIKASI
                )
            }
            if (!ok) return@launch
            if (!item.isSunnah) _pertanyaanAlasan.value = item
            loadPastDayHabits(dateKey)
            _muatUlang.update { it + 1 }
        }
    }

    fun batalkanTertinggalPastDay(item: PastDayHabitItem) {
        val dateKey = _selectedPastDate.value ?: return
        if (!item.tertinggal) return
        viewModelScope.launch {
            val ok = if (item.isSunnah) {
                sunnahHabitSharedViewModel.batalkanTertinggal(item.habitKey.removePrefix("sunnah_"), dateKey)
            } else {
                val habitId = item.habitKey.removePrefix("default_").toIntOrNull() ?: return@launch
                defaultHabitCompletion.batalkanTertinggal(habitId, dateKey)
            }
            if (!ok) return@launch
            loadPastDayHabits(dateKey)
            _muatUlang.update { it + 1 }
        }
    }

    fun togglePastDayHabitCompletion(item: PastDayHabitItem) {
        val dateKey = _selectedPastDate.value ?: return
        if (item.udzur) return
        viewModelScope.launch {
            val willComplete = !item.isCompleted
            if (!item.isSunnah) {
                // Habit bawaan lewat jalur tunggal (sama dengan Beranda & notifikasi): slot tengah
                // hari mengikuti Jumat/Dzuhur tanggal itu dan keduanya saling meniadakan.
                val habitId = item.habitKey.removePrefix("default_").toIntOrNull() ?: return@launch
                if (willComplete && defaultHabitCompletion.posisiSholat(habitId, dateKey) ==
                    com.islami.Aha.data.jadwal.JendelaSholat.Posisi.SUDAH_HABIS
                ) {
                    _pertanyaanTerlambat.value = item
                    return@launch
                }
                centangBawaan(item, habitId, dateKey, willComplete, jawabanTerlambat = null)
                return@launch
            }
            val record = com.islami.Aha.data.model.HabitCompletionRecord(
                habitKey = item.habitKey,
                dateKey = dateKey,
                category = item.category,
                source = if (item.isSunnah) "SUNNAH" else "DEFAULT"
            )
            // tanggal = hari ibadahnya; jam_pencatatan = sekarang (pencatatan susulan, keputusan F).
            val researchSlot = com.islami.Aha.data.research.ResearchLogRepository.slotForSunnahHabit(
                item.habitKey.removePrefix("sunnah_"), item.name, item.category
            )
            if (willComplete) {
                habitCompletionDao.insert(record)
                val idNotifikasi = item.habitKey.removePrefix("sunnah_")
                researchLogRepository.recordDikerjakan(
                    researchSlot, dateKey,
                    sumber = com.islami.Aha.util.NotifikasiSesi.sumberUntuk(idNotifikasi, dateKey)
                )
                researchLogRepository.scheduleUpload()
                // Sync to Cloud
                launch { 
                    val status = completionSyncRepository.syncAdd(record)
                    if (status.shouldRetry) scheduleSyncCompletionsWork()
                }
            } else {
                habitCompletionDao.deleteByHabitAndDate(item.habitKey, dateKey)
                researchLogRepository.batalkanCentang(researchSlot, dateKey)
                researchLogRepository.scheduleUpload()
                // Sync to Cloud
                launch { 
                    val status = completionSyncRepository.syncDelete(item.habitKey, dateKey)
                    if (status.shouldRetry) scheduleSyncCompletionsWork()
                }
            }
            // Reload the list to reflect changes
            loadPastDayHabits(dateKey)
            // Muat ulang statistik karena catatan hari lampau berubah
            _muatUlang.update { it + 1 }
        }
    }

    private fun scheduleSyncCompletionsWork() {
        val request = androidx.work.OneTimeWorkRequestBuilder<com.islami.Aha.worker.SyncCompletionsWorker>()
            .setConstraints(
                androidx.work.Constraints.Builder()
                    .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED)
                    .build()
            )
            .build()
        androidx.work.WorkManager.getInstance(context).enqueueUniqueWork(
            "sync_habit_completions",
            androidx.work.ExistingWorkPolicy.KEEP,
            request
        )
    }
}
