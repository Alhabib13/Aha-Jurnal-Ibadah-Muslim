package com.islami.Aha.ui.home

import com.islami.Aha.data.model.Habit
import com.islami.Aha.domain.model.SunnahHabit
import com.islami.Aha.ui.addhabit.SunnahCategoryType
import com.islami.Aha.util.DateUtils
import com.islami.Aha.util.GenderProfile
import java.util.Calendar

/** Satu sesi tilawah hari ini (satu baris research_logs). */
data class TilawahSessionUi(
    val slotKey: String,
    val jenisSesi: String,
    val halaman: Int,
    val ayat: Int,
    val juz: Int,
    val jam: String
)

/** Satu habit dzikir pilihan pengguna beserta catatannya hari ini. */
data class DzikirHabitUi(
    val id: String,
    val slug: String,
    val nama: String,
    /** Keterangan waktu netral, mis. "Pagi" / "Kapan saja". */
    val waktuLabel: String,
    val targetHitungan: Int?,
    /** Jumlah sesi yang dicatat hari ini (0 = belum dicatat, BUKAN "tidak dikerjakan"). */
    val sesiHariIni: Int,
    val jamTerakhir: String?,
    /** ResearchSchema.WaktuDzikir, untuk ikon & warna kartu. */
    val waktu: String = "",
    /** P1: "HH.MM" jendela waktunya terbuka (dzikir pagi/petang sebelum waktunya); null = terbuka. */
    val terbukaPukul: String? = null
) {
    val dicatatHariIni: Boolean get() = sesiHariIni > 0
}

/** Posisi terakhir Iqro/metode sejenis. */
data class IqroProgressUi(val jilid: Int, val halaman: Int, val tanggal: String, val jam: String = "")

/** Paket 1: pertanyaan yang sedang ditampilkan di Beranda untuk satu kartu sholat wajib. */
sealed class PertanyaanSholat {
    abstract val habit: Habit
    /** Dicentang setelah waktunya habis: "Kapan kamu sholat ...?". */
    data class Terlambat(override val habit: Habit, val tanggal: String? = null) : PertanyaanSholat()
    /** Sesudah Tertinggal atau sesudah memilih qadha: alasan. */
    data class Alasan(override val habit: Habit, val tanggal: String? = null) : PertanyaanSholat()
    // tanggal: hari ibadah bila bukan hari ini (mis. Isya kemarin yang ditanya dari notifikasi setelah tengah malam).
}

/** Paket 2: dialog jam saat menyalakan / mematikan Mode Cuti. */
/** Ajakan penelitian: belum memutuskan -> IKUT; peserta lama tanpa umur -> LENGKAPI_UMUR. */
enum class AjakanPenelitian { IKUT, LENGKAPI_UMUR }

sealed class DialogModeCuti {
    /** "Mulai halangan jam berapa?"; [palingAwalMs] = akhir periode sebelumnya. */
    data class Mulai(val palingAwalMs: Long) : DialogModeCuti()
    /** "Suci sejak jam berapa?"; [bisaDibatalkan] = periode baru saja dimulai (salah tekan). */
    data class Selesai(val mulaiMs: Long, val bisaDibatalkan: Boolean) : DialogModeCuti()
}

/** Paket 2: pertanyaan Mode Cuti per waktu sholat. */
sealed class PertanyaanCuti {
    data class SudahSempat(val slot: com.islami.Aha.data.research.ModeCutiPerJam.SlotWaktu, val mulaiHaidMs: Long) : PertanyaanCuti()
    data class JamSholat(val slot: com.islami.Aha.data.research.ModeCutiPerJam.SlotWaktu, val palingAkhirMs: Long) : PertanyaanCuti()
    data class SejakSuci(val suciMs: Long, val slots: List<com.islami.Aha.data.research.ModeCutiPerJam.SlotWaktu>) : PertanyaanCuti()
}

/** Paket 1: tombol "+ Dzikir setelah sholat" di kartu sholat wajib yang sudah dicentang. */
/** Keterangan waktu sholat yang membuka tombol dzikir setelah sholat sampai akhir hari. */
val KETERANGAN_DZIKIR_SUSULAN = setOf(
    com.islami.Aha.data.research.ResearchSchema.KeteranganWaktu.DICATAT_TERLAMBAT,
    com.islami.Aha.data.research.ResearchSchema.KeteranganWaktu.QADHA
)

/** [susulan] = tombol terbuka karena sholatnya dicatat terlambat/qadha (sesudah waktu dzikir berikutnya masuk). */
data class DzikirSetelahUi(val dicatat: Boolean, val bisaDiubah: Boolean, val susulan: Boolean = false)

internal const val BELUM_ADA = "Belum ada"
internal const val MODE_CUTI_AKTIF = "Mode Cuti aktif"
internal const val BELUM_DICATAT = "Belum dicatat"

data class HomeUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isLocationLoading: Boolean = false,
    val currentTime: String = "",
    val location: String = "Memuat lokasi...",
    val gregorianDate: String = "",
    val hijriDate: String = "",
    val userName: String = "",
    val isLoggedIn: Boolean = false,
    val nextPrayerName: String = "",
    val nextPrayerTimeRemaining: String = "",
    val nextPrayerProgress: Float = 0f,
    /** Jam sholat berikutnya ("HH.mm") dan sisa menitnya, untuk hitung mundur. */
    val nextPrayerJam: String = "",
    val nextPrayerMenit: Int = -1,
    /** Imsak & Terbit dari API jadwal (kosong = belum pernah sinkron lokasi). */
    val jadwalImsak: String = "",
    val jadwalTerbit: String = "",
    val prayerTimeSource: String = "DEFAULT",
    val prayerTimeLastSyncAtMs: Long = 0L,
    val prayerTimeStatusText: String = "",
    val isJumatEnabled: Boolean = false,
    val isHaidhMode: Boolean = false,
    val genderProfile: GenderProfile = GenderProfile.UNSPECIFIED,
    /** Pengguna dari v1.1.1: jenis kelamin yang perlu ditegaskan di kartu "Lengkapi profil"; null = tidak perlu. */
    val konfirmasiGender: GenderProfile? = null,
    /** Jenis kelamin belum diisi (dilewati di onboarding): kartu Lengkapi profil menanyakannya. */
    val pilihGender: Boolean = false,
    /** Usia & kesibukan sudah terisi: setelah memilih jenis kelamin kartu langsung selesai. */
    val usiaLengkap: Boolean = false,
    /** Ajakan penelitian yang berlaku untuk pengguna ini (kartu & bottom sheet), null = tidak ada. */
    val ajakanPenelitian: AjakanPenelitian? = null,
    /** Kartu "Ikut penelitian" di Beranda (ajakan IKUT dan tidak sedang ditunda). */
    val tampilKartuIkut: Boolean = false,
    /** Akun anonim: ajakan menyebut syarat akun Google/email sejak awal. */
    val ajakanPerluAkun: Boolean = false,
    /** Bottom sheet ajakan, disiapkan setelah mencentang satu ibadah. */
    val ajakanSheet: AjakanPenelitian? = null,
    /** 1.3.1: buka jendela ulasan Google Play (sekali saja). */
    val mintaUlasan: Boolean = false,
    /** 1.3.1: sambutan saat catatan pertama tersimpan. */
    val sambutanPertama: Boolean = false,
    /** Paket 3: ikut penelitian tetapi belum berakun Google/email -> kartu "Tautkan akun". */
    val perluTautkanAkun: Boolean = false,
    /** Paket 3: dialog sekali setelah menyetujui penelitian tanpa akun. */
    val tampilTautkanAkun: Boolean = false,
    val puasaWajibRamadanEnabled: Boolean = true,
    val ramadanScheduleByLocationEnabled: Boolean = true,
    val sholatTarawihEnabled: Boolean = true,
    val fardhuScheduleByLocationEnabled: Boolean = true,
    val ramadanImsakTime: String = "",
    val ramadanIftarTime: String = "",
    val ramadanStatusText: String = "",
    val selectedMainCategory: String = "Sholat",
    val selectedSubTabIndex: Int = 0,
    val allHabits: List<Habit> = emptyList(),
    val hadithText: String = "Memuat hadis...",
    val hadithSource: String = "",
    val surahMeaning: String = "Memuat arti surah...",
    val surahReference: String = "",
    val showHadithContent: Boolean = true,
    val motivationalQuote: String = "Memuat hadis...",
    val quoteSource: String = "",
    val sunnahHabits: List<SunnahHabit> = emptyList(),
    val snackbarMessage: String? = null,
    val showSyncNotice: Boolean = false,
    val syncNoticeMessage: String = "",
    val isRamadanMonth: Boolean = DateUtils.isRamadanMonth(),
    val showGenderPrompt: Boolean = false,
    /** Kartu "Lengkapi profil penelitian": ikut penelitian tapi usia/kesibukan belum diisi. */
    val tampilLengkapiProfil: Boolean = false,
    /** Habit dzikir pilihan pengguna; kosong = Beranda menampilkan pintu masuk netral, bukan 0/0. */
    val dzikirHabits: List<DzikirHabitUi> = emptyList(),
    val tilawahSessions: List<TilawahSessionUi> = emptyList(),
    val iqroProgress: IqroProgressUi? = null,
    /** Sholat fardhu hari ini: nama_detail -> jam pencatatan "HH.mm" (dari research_logs). */
    val jamSholatDicatat: Map<String, String> = emptyMap(),
    /** Sholat fardhu hari ini: nama_detail -> status ("dikerjakan" / "tidak" / "udzur"). */
    val statusSholatHariIni: Map<String, String> = emptyMap(),
    /** Semua catatan hari ini: slotKey -> status; kartu puasa & sunnah (Tertinggal). */
    val statusSlotHariIni: Map<String, String> = emptyMap(),
    /** Tanggal milik [statusSlotHariIni] (yyyy-MM-dd). */
    val tanggalStatus: String = "",
    /** Slot tengah hari hari ini: "jumat" (laki-laki di hari Jumat) atau "dzuhur". */
    val detailTengahHariIni: String = com.islami.Aha.data.research.ResearchSchema.Detail.DZUHUR,
    val tilawahJenisDipilih: String = com.islami.Aha.data.research.ResearchSchema.Detail.BACAAN_HARIAN,
    /** Posisi AKHIR sesi terakhir per jenis sesi Al-Qur'an. */
    val tilawahPenanda: Map<String, com.islami.Aha.data.quran.AyatPosition?> = emptyMap(),
    /** Target harian bacaan_harian (halaman); null = tanpa target. */
    val tilawahTargetHalaman: Int? = null,
    val showKhatamDialog: Boolean = false,
    // ---- Paket 1 ----
    /** Jendela waktu sholat hari ini per nama_detail; kosong = jadwal tidak tersedia (tidak dikunci, A3.5). */
    val jendelaSholat: Map<String, com.islami.Aha.data.jadwal.JendelaSholat.Rentang> = emptyMap(),
    /** Rentang tombol dzikir setelah sholat per nama_detail. */
    val jendelaDzikirSetelah: Map<String, com.islami.Aha.data.jadwal.JendelaSholat.Rentang> = emptyMap(),
    /** Saat [jendelaSholat] terakhir dibandingkan (diperbarui tiap menit). */
    val nowMs: Long = System.currentTimeMillis(),
    /** Sholat wajib hari ini: nama_detail -> cara_sholat yang tersimpan. */
    val caraSholatHariIni: Map<String, String> = emptyMap(),
    /** Sholat wajib hari ini: nama_detail -> keterangan_waktu (tepat_waktu / dicatat_terlambat / qadha). */
    val keteranganSholatHariIni: Map<String, String> = emptyMap(),
    /** terkait_sholat yang sudah punya catatan dzikir setelah sholat hari ini. */
    val dzikirSetelahHariIni: Set<String> = emptySet(),
    val pertanyaanSholat: PertanyaanSholat? = null,
    // ---- Paket 2 ----
    val dialogModeCuti: DialogModeCuti? = null,
    val pertanyaanCuti: PertanyaanCuti? = null,
    // ---- P1: kunci kartu sesuai waktu ----
    /** Kunci kartu -> saat jendelanya terbuka (epoch ms). Kunci: "default_<id>", "sunnah_<id>", "dzikir_<id>". */
    val kunciKartu: Map<String, Long> = emptyMap(),
    /** 1.3.0: kartu "Minggu ini" (null = belum ada catatan untuk diringkas). */
    val ringkasanMinggu: RingkasanMinggu? = null,
    /** Habit sunnah yang tanggal pencatatannya bukan hari ini (tahajud/witir sebelum Subuh): id -> tanggal. */
    val tanggalSunnah: Map<String, String> = emptyMap(),
    /** P2.1: jadwal hari ini perkiraan dari zona waktu HP (tanpa lokasi & kota): tampilkan banner. */
    val jadwalPerkiraan: Boolean = false,
    /** P2.1: tawarkan "Pilih kota untuk jadwal sholat" (sekali). */
    val tawarkanPilihKota: Boolean = false,
    /** Q2: pop-up "Lengkapi data penelitian" (peserta lama tanpa umur/domisili). */
    val popUpDataPenelitian: Boolean = false,
    /** Q2: akun anonim: pop-up yang sama mengajak menautkan akun Google. */
    val popUpAnonim: Boolean = false,
    /** R6.1: data yang kosong ("umur", "kesibukan", "kab/kota"), untuk teks pop-up. */
    val popUpKosong: List<String> = emptyList(),
    /** R2: anonim yang sudah setuju penelitian (rilis: catatannya belum terkirim). */
    val anonimBelumTerkirim: Boolean = false,
    /** 1.3.2: tanggal kemarin bila belum ada catatan (lihat PengingatCatat), null = tidak diingatkan. */
    val kemarinBelumTercatat: String? = null,
    /** Q4: habit bawaan yang tanggal pencatatannya malam sebelumnya (Tarawih 00.00-Subuh): id -> tanggal. */
    val tanggalDefault: Map<Int, String> = emptyMap(),
    /** Q4: id habit di [tanggalDefault] yang sudah dicatat untuk malam itu. */
    val selesaiMalam: Set<Int> = emptySet()
) {
    /** Kartu habit bawaan sesuai tanggal pencatatannya (Tarawih sebelum Subuh = catatan malam sebelumnya). */
    fun tampilanDefault(h: Habit): Habit = if (h.id in tanggalDefault) h.copy(isCompleted = h.id in selesaiMalam) else h

    /** P1: "HH.MM" kartu [kunci] terbuka; null = tidak terkunci. */
    fun terbukaPukul(kunci: String): String? =
        kunciKartu[kunci]?.let { com.islami.Aha.data.jadwal.JendelaIbadah.jamTampil(it, java.time.ZoneId.systemDefault()) }

    fun terbukaPukul(habit: Habit): String? = if (habit.isCompleted) null else terbukaPukul("default_${habit.id}")

    /** Kartu sunnah sesuai tanggal pencatatannya (tahajud/witir sebelum Subuh = catatan malam sebelumnya). */
    fun tampilanSunnah(h: SunnahHabit): SunnahHabit =
        tanggalSunnah[h.id]?.let { h.copy(isCompletedToday = h.completedDateKey == it) } ?: h

    /** Paket 2: waktu sholat ini udzur (Mode Cuti); kartu terkunci. */
    fun udzur(habit: Habit): Boolean =
        detailSholat(habit)?.let { statusSholatHariIni[it] } == com.islami.Aha.data.research.ResearchSchema.Status.UDZUR

    /** nama_detail kartu sholat wajib (Jumat sudah diganti namanya di [filteredHabits]); null bila bukan. */
    fun detailSholat(habit: Habit): String? =
        com.islami.Aha.data.research.ResearchMapping.fromDefaultHabit(habit.name, habit.category)
            ?.takeIf { it.jenisIbadah == com.islami.Aha.data.research.ResearchSchema.Jenis.SHOLAT_WAJIB }
            ?.namaDetail

    /** Posisi waktu sekarang terhadap waktu sholat kartu ini; null = jadwal tidak tersedia / bukan sholat wajib. */
    fun posisiSholat(habit: Habit): com.islami.Aha.data.jadwal.JendelaSholat.Posisi? =
        detailSholat(habit)?.let { jendelaSholat[it] }?.posisi(nowMs)

    /** Kartu dikunci: waktunya belum masuk dan belum dicentang. */
    fun terkunci(habit: Habit): Boolean =
        !habit.isCompleted && (posisiSholat(habit) == com.islami.Aha.data.jadwal.JendelaSholat.Posisi.BELUM_MASUK ||
            "default_${habit.id}" in kunciKartu)

    /** Mode Cuti: sholat sunnah & puasa tetap disembunyikan; kartu fardhu tampil dengan status per waktu. */
    private fun disembunyikanSaatCuti(habit: Habit): Boolean =
        isHaidhMode && (selectedMainCategory == "Puasa" ||
            (selectedMainCategory == "Sholat" && habit.category != "Sholat Fardhu"))

    fun caraSholat(habit: Habit): String? =
        if (!habit.isCompleted) null else detailSholat(habit)?.let { caraSholatHariIni[it] }

    /** null = tombol tidak ditampilkan (belum dicentang, atau waktunya lewat tanpa catatan). */
    fun dzikirSetelah(habit: Habit): DzikirSetelahUi? {
        if (!habit.isCompleted) return null
        val detail = detailSholat(habit) ?: return null
        val terkait = com.islami.Aha.data.jadwal.JendelaSholat.terkaitSholat(detail) ?: return null
        val dicatat = terkait in dzikirSetelahHariIni
        val dalamWaktu = jendelaDzikirSetelah[detail]?.let { nowMs < it.akhirMs } ?: true
        // Sholat yang baru sempat dicatat (dicatat_terlambat) atau diqadha: dzikir setelahnya tetap bisa dicatat
        // sampai akhir hari ibadah itu, ditandai susulan (jam pencatatan sesudah waktu sholat berikutnya).
        val susulan = !dalamWaktu && keteranganSholatHariIni[detail] in KETERANGAN_DZIKIR_SUSULAN
        val terbuka = dalamWaktu || susulan
        if (!terbuka && !dicatat) return null
        return DzikirSetelahUi(dicatat = dicatat, bisaDiubah = terbuka, susulan = susulan)
    }

    /** Judul bagian sesuai kategori yang dipilih. */
    val judulBagian: String
        get() = when (selectedMainCategory) {
            "Sholat" -> "Sholat hari ini"
            "Puasa" -> "Puasa hari ini"
            "Dzikir" -> "Dzikir hari ini"
            "Tilawah" -> "Tilawah hari ini"
            else -> "Habit hari ini"
        }

    val keteranganBagian: String?
        get() = if (isDzikirCategory && dzikirHabits.isNotEmpty()) "Ketuk Catat setiap selesai berdzikir" else null

    /** Warna kontrol segmen mengikuti kategori. */
    val warnaSegmen: Pair<Long, Long>
        get() = when (selectedMainCategory) {
            "Puasa" -> 0xFF7C4DE0 to 0xFFFFFFFF
            "Tilawah" -> 0xFFEDB84E to 0xFF3A2400
            else -> 0xFF2ECC9B to 0xFF062B1F
        }

    /** Imsak, Subuh, Terbit, Dzuhur, Ashar, Maghrib, Isya — untuk kartu waktu sholat. */
    val jadwalHarian: List<JadwalWaktu>
        get() = susunJadwalHarian(allHabits, jadwalImsak, jadwalTerbit, currentTime)

    /** "01:27" — jam:menit menuju sholat berikutnya. */
    val hitungMundur: String
        get() = if (nextPrayerMenit < 0) "" else "%02d:%02d".format(nextPrayerMenit / 60, nextPrayerMenit % 60)

    /** Habit bawaan (sholat wajib, puasa Ramadan) yang ditandai "Tertinggal" hari ini (dan belum dicentang). */
    fun tertinggal(habit: com.islami.Aha.data.model.Habit): Boolean {
        if (habit.isCompleted) return false
        val slot = com.islami.Aha.data.research.ResearchMapping.fromDefaultHabit(habit.name, habit.category) ?: return false
        if (slot.jenisIbadah == com.islami.Aha.data.research.ResearchSchema.Jenis.SHOLAT_WAJIB) {
            return statusSholatHariIni[slot.namaDetail] == com.islami.Aha.data.research.ResearchSchema.Status.TIDAK
        }
        return statusSlot(com.islami.Aha.data.research.SlotRef(slot, null)) == com.islami.Aha.data.research.ResearchSchema.Status.TIDAK
    }

    /** Habit sunnah/puasa buatan pengguna yang ditandai "Tertinggal" hari ini. */
    fun tertinggal(habit: com.islami.Aha.domain.model.SunnahHabit): Boolean {
        if (habit.isCompletedToday) return false
        val ref = com.islami.Aha.data.research.ResearchLogRepository
            .slotForSunnahHabit(habit.id, habit.name, habit.category.name) ?: return false
        return statusSlot(ref) == com.islami.Aha.data.research.ResearchSchema.Status.TIDAK
    }

    /** Kartu habit sunnah/puasa ini punya tombol Tertinggal. */
    fun bisaTertinggal(habit: com.islami.Aha.domain.model.SunnahHabit): Boolean =
        com.islami.Aha.data.research.ResearchLogRepository.slotForSunnahHabit(habit.id, habit.name, habit.category.name)
            ?.slot?.jenisIbadah in com.islami.Aha.data.research.ResearchSchema.JENIS_BOLEH_TERTINGGAL

    private fun statusSlot(ref: com.islami.Aha.data.research.SlotRef): String? {
        if (tanggalStatus.isEmpty()) return null
        val key = runCatching {
            com.islami.Aha.data.research.ResearchSchema.slotKey(tanggalStatus, ref.slot.jenisIbadah, ref.slot.namaDetail, ref.localId)
        }.getOrNull() ?: return null
        return statusSlotHariIni[key]
    }

    /** Kartu sholat wajib (yang punya tombol Tertinggal). */
    fun sholatWajib(habit: com.islami.Aha.data.model.Habit): Boolean =
        com.islami.Aha.data.research.ResearchMapping.fromDefaultHabit(habit.name, habit.category)?.jenisIbadah ==
            com.islami.Aha.data.research.ResearchSchema.Jenis.SHOLAT_WAJIB

    /**
     * Opsi tukar slot tengah hari di kartu itu (laki-laki, hari Jumat): true = kartu sedang Jumat
     * dan bisa diganti Dzuhur; false = sedang Dzuhur dan bisa kembali ke Jumat; null = tidak berlaku.
     */
    fun opsiJumat(habit: com.islami.Aha.data.model.Habit): Boolean? {
        if (!isJumatEnabled || !isFriday || habit.category != "Sholat Fardhu") return null
        return when (habit.name) {
            com.islami.Aha.data.research.SholatJumat.NAMA_JUMAT -> true
            com.islami.Aha.data.research.SholatJumat.NAMA_DZUHUR -> false
            else -> null
        }
    }

    /** Jam pencatatan sholat fardhu yang sudah dicentang hari ini; null bila tidak diketahui. */
    fun jamDicatat(habit: com.islami.Aha.data.model.Habit): String? {
        if (!habit.isCompleted) return null
        val slot = com.islami.Aha.data.research.ResearchMapping.fromDefaultHabit(habit.name, habit.category) ?: return null
        if (slot.jenisIbadah != com.islami.Aha.data.research.ResearchSchema.Jenis.SHOLAT_WAJIB) return null
        return jamSholatDicatat[slot.namaDetail]
    }

    val bacaanHarianHalamanToday: Int
        get() = tilawahSessions
            .filter { it.jenisSesi == com.islami.Aha.data.research.ResearchSchema.Detail.BACAAN_HARIAN }
            .sumOf { it.halaman }

    val isTilawahIqroTab: Boolean
        get() = isTilawahCategory && selectedSubTabIndex == 1

    /** Habit dzikir yang punya minimal satu catatan hari ini (berapa pun sesinya). */
    val dzikirDoneCount: Int
        get() = dzikirHabits.count { it.dicatatHariIni }

    /**
     * Penyebut rasio dzikir = semua habit dzikir, termasuk yang ber-waktu "bebas".
     * Dzikir tetap aktif saat Mode Cuti: lihat ModeCutiPolicy.
     */
    val dzikirTotalCount: Int
        get() = if (com.islami.Aha.data.research.ModeCutiPolicy.aktif(
                com.islami.Aha.data.research.ResearchSchema.Jenis.DZIKIR, isHaidhMode
            )
        ) dzikirHabits.size else 0

    val tilawahHalamanToday: Int
        get() = tilawahSessions.sumOf { it.halaman }

    val isDzikirCategory: Boolean
        get() = selectedMainCategory == "Dzikir"

    val isTilawahCategory: Boolean
        get() = selectedMainCategory == "Tilawah"

    /** false selama Mode Cuti bila tilawah disembunyikan (ModeCutiPolicy.TILAWAH_SAAT_CUTI). */
    val tilawahTampil: Boolean
        get() = com.islami.Aha.data.research.ModeCutiPolicy.aktif(
            com.islami.Aha.data.research.ResearchSchema.Jenis.TILAWAH, isHaidhMode
        )

    /** Kartu kategori yang tampil di Beranda. */
    fun kategoriTampil(kategori: String): Boolean = kategori != "Tilawah" || tilawahTampil

    /** Mode Cuti dinyalakan saat kategori yang dipilih ikut tersembunyi: pindah ke Dzikir. */
    fun denganModeCuti(aktif: Boolean): HomeUiState {
        val baru = copy(isHaidhMode = aktif)
        return if (baru.kategoriTampil(baru.selectedMainCategory)) baru
        else baru.copy(selectedMainCategory = "Dzikir", selectedSubTabIndex = 0)
    }

    private val selectedSubCategory: String?
        get() = subTabCategories.getOrNull(selectedSubTabIndex)

    val ramadanPuasaHabit: Habit?
        get() = allHabits.firstOrNull { it.category == "Puasa Wajib" }

    val ramadanTarawihHabit: Habit?
        get() = allHabits.firstOrNull { it.category == "Sholat Tarawih" }

    private val isPuasaRamadanContext: Boolean
        get() = selectedMainCategory == "Puasa" && selectedSubCategory == "Puasa Wajib"

    private val isTarawihContext: Boolean
        get() = selectedMainCategory == "Sholat" && selectedSubCategory == "Sholat Tarawih"

    private val ramadanUnifiedHabits: List<Habit>
        get() {
            return buildList {
                if (isPuasaRamadanContext && puasaWajibRamadanEnabled) {
                    ramadanPuasaHabit?.takeIf { !isHaidhMode || it.isCompleted }?.let { add(it) }
                }
                if (isTarawihContext && sholatTarawihEnabled) {
                    ramadanTarawihHabit?.takeIf { !isHaidhMode || it.isCompleted }?.let { add(it) }
                }
            }
        }

    val subTabCategories: List<String>
        get() = when (selectedMainCategory) {
            "Sholat" -> buildList {
                add("Sholat Fardhu")
                add("Sholat Sunnah")
                if (sholatTarawihEnabled && isRamadanMonth) {
                    add("Sholat Tarawih")
                }
            }
            "Puasa" -> listOf("Puasa Sunnah", "Puasa Wajib")
            // Iqro satu kelompok tampilan dengan Al-Qur'an, tetapi jenis_ibadah-nya tetap terpisah.
            "Tilawah" -> listOf("Tilawah Al-Qur'an", "Tilawah Iqro")
            else -> emptyList()
        }

    val subTabDisplayNames: List<String>
        get() = when (selectedMainCategory) {
            "Sholat" -> buildList {
                add("Fardhu")
                add("Sunnah")
                if (sholatTarawihEnabled && isRamadanMonth) {
                    add("Tarawih")
                }
            }
            "Puasa" -> listOf("Sunnah", "Wajib (Ramadan)")
            "Tilawah" -> listOf("Al-Qur'an", "Iqro")
            else -> emptyList()
        }

    val comingSoonCategories: List<String> = emptyList()

    val isComingSoon: Boolean
        get() = selectedMainCategory in comingSoonCategories

    val isFriday: Boolean
        get() = com.islami.Aha.util.DateUtils.hariIni().dayOfWeek == java.time.DayOfWeek.FRIDAY

    val filteredHabits: List<Habit>
        get() {
            if (isComingSoon || isTilawahCategory) return emptyList()
            val subCategory = subTabCategories.getOrNull(selectedSubTabIndex) ?: return emptyList()
            return allHabits.filter { habit ->
                if (habit.category != subCategory) return@filter false
                if (habit.category == "Puasa Wajib" && (!isRamadanMonth || !puasaWajibRamadanEnabled)) return@filter false
                if (habit.category == "Sholat Tarawih" && (!isRamadanMonth || !sholatTarawihEnabled)) return@filter false
                
                if (disembunyikanSaatCuti(habit)) return@filter false
                
                true
            }.map { habit ->
                if (detailTengahHariIni == com.islami.Aha.data.research.ResearchSchema.Detail.JUMAT &&
                    habit.name == com.islami.Aha.data.research.SholatJumat.NAMA_DZUHUR
                ) {
                    habit.copy(name = com.islami.Aha.data.research.SholatJumat.NAMA_JUMAT)
                } else {
                    habit
                }
            }
        }

    val filteredSunnahHabits: List<SunnahHabit>
        get() {
            if (isComingSoon) return emptyList()
            // Menurut nama sub-tab, bukan indeks: di Puasa urutannya Sunnah (0) lalu Wajib (1), sedangkan di Sholat
            // Sunnah ada di indeks 1. Dulu dua-duanya memakai indeks 1, sehingga puasa sunnah tidak pernah tampil.
            return when (subTabCategories.getOrNull(selectedSubTabIndex)) {
                "Sholat Sunnah" -> if (isHaidhMode) emptyList() else sunnahHabits.filter { it.category == SunnahCategoryType.SHOLAT }
                "Puasa Sunnah" -> if (isHaidhMode) emptyList() else sunnahHabits.filter { it.category == SunnahCategoryType.PUASA }
                else -> emptyList()
            }
        }

    val showRamadanUnifiedCard: Boolean
        get() {
            if (!isRamadanMonth) return false
            return ramadanUnifiedHabits.isNotEmpty()
        }

    val completedHabitsCount: Int
        get() {
            if (isDzikirCategory) return dzikirDoneCount
            val habitCount = if (showRamadanUnifiedCard) {
                ramadanUnifiedHabits.count { it.isCompleted }
            } else {
                filteredHabits.count { it.isCompleted }
            }
            return habitCount + filteredSunnahHabits.count { it.isCompletedToday }
        }

    val totalHabitsCount: Int
        get() {
            if (isDzikirCategory) return dzikirTotalCount
            val habitCount = if (showRamadanUnifiedCard) {
                ramadanUnifiedHabits.size
            } else {
                filteredHabits.size
            }
            return habitCount + filteredSunnahHabits.size
        }

    /**
     * Teks chip di samping "Habit Hari Ini". null = pakai hitungan "x/y selesai".
     * Hitungan hanya tampil bila penyebutnya > 0 dan jenis ibadahnya tidak dinonaktifkan
     * Mode Cuti; selain itu ditampilkan keterangan keadaan (tidak ada / tidak dihitung).
     */
    val habitHeaderLabel: String?
        get() = when {
            // Belum ada sesi hari ini = belum dicatat, bukan "membaca 0 halaman".
            isTilawahCategory -> if (tilawahSessions.isEmpty()) BELUM_DICATAT else "$tilawahHalamanToday halaman"
            isDzikirCategory -> when {
                !com.islami.Aha.data.research.ModeCutiPolicy.aktif(
                    com.islami.Aha.data.research.ResearchSchema.Jenis.DZIKIR, isHaidhMode
                ) -> MODE_CUTI_AKTIF
                dzikirTotalCount == 0 -> BELUM_ADA
                else -> "$dzikirDoneCount dari $dzikirTotalCount dicatat"
            }
            // Sholat & puasa tidak dihitung selama Mode Cuti: angka apa pun di sini salah.
            isHaidhMode && (selectedMainCategory == "Sholat" || selectedMainCategory == "Puasa") -> MODE_CUTI_AKTIF
            // Judulnya "Sholat/Puasa hari ini": hitung seluruh kategori, bukan hanya sub-tab yang dibuka.
            selectedMainCategory == "Sholat" || selectedMainCategory == "Puasa" ->
                hitunganKategori(selectedMainCategory).let { (selesai, total) ->
                    if (total == 0) BELUM_ADA else "$selesai/$total selesai"
                }
            totalHabitsCount == 0 -> BELUM_ADA
            else -> null
        }

    /** (selesai, total) hari ini untuk "Sholat" atau "Puasa", fardhu/wajib + sunnah. */
    private fun hitunganKategori(mainCategory: String): Pair<Int, Int> {
        val habits = allHabits.filter {
            it.category.startsWith(mainCategory) &&
                !(it.category == "Sholat Tarawih" && (!isRamadanMonth || !sholatTarawihEnabled)) &&
                !(it.category == "Puasa Wajib" && (!isRamadanMonth || !puasaWajibRamadanEnabled))
        }
        val jenisSunnah = if (mainCategory == "Sholat") SunnahCategoryType.SHOLAT else SunnahCategoryType.PUASA
        val sunnah = sunnahHabits.filter { it.category == jenisSunnah }
        return (habits.count { it.isCompleted } + sunnah.count { it.isCompletedToday }) to (habits.size + sunnah.size)
    }

    fun getCategoryBadge(mainCategory: String): String {
        return when (mainCategory) {
            "Sholat", "Puasa" -> {
                if (isHaidhMode) return "Cuti"
                val (completed, total) = hitunganKategori(mainCategory)
                // Di luar Ramadan tanpa puasa sunnah: "tidak ada", bukan hitungan 0/0.
                if (total == 0) BELUM_ADA else "$completed/$total"
            }
            // Cakupan Mode Cuti untuk dzikir & tilawah: ModeCutiPolicy (MENUNGGU VALIDASI PAKAR).
            "Dzikir" -> if (dzikirTotalCount == 0) BELUM_ADA else "$dzikirDoneCount/$dzikirTotalCount"
            "Tilawah" -> if (tilawahSessions.isEmpty()) BELUM_DICATAT else "$tilawahHalamanToday hlm"
            else -> "Segera"
        }
    }

    val showRamadanScheduleCard: Boolean
        get() = isRamadanMonth &&
            ramadanScheduleByLocationEnabled &&
            ramadanImsakTime.isNotBlank() &&
            ramadanIftarTime.isNotBlank()
}
