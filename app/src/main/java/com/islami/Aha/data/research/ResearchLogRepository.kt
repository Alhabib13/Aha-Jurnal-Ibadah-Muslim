package com.islami.Aha.data.research

import android.content.Context
import android.content.SharedPreferences
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.islami.Aha.data.local.DeletedSyncDao
import com.islami.Aha.data.local.DzikirHabitDao
import com.islami.Aha.data.local.HabitDao
import com.islami.Aha.data.quran.TilawahRange
import com.islami.Aha.data.local.ResearchLogDao
import com.islami.Aha.data.jadwal.JadwalSholatTersimpan
import com.islami.Aha.data.jadwal.JendelaSholat
import com.islami.Aha.data.model.DeletedSyncRecord
import com.islami.Aha.data.model.ResearchLogEntity
import com.islami.Aha.data.repository.CloudSyncStatus
import com.islami.Aha.util.GenderProfile
import com.islami.Aha.util.UserPreferencesManager
import com.islami.Aha.worker.SyncResearchLogsWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Date
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Slot log beserta id lokal (hanya terisi untuk slot yang membutuhkannya). */
data class SlotRef(val slot: IbadahSlot, val localId: String?)

/**
 * Menulis log penelitian ke tabel lokal `research_logs` lalu mengunggahnya ke
 * koleksi Firestore `logs`. Berjalan berdampingan dengan jalur lama
 * (habit_completion_records -> habit_completions) dan tidak pernah menyentuhnya.
 *
 * Fungsi record/remove aman dipanggil di dalam `appDatabase.withTransaction`
 * (hanya akses Room). Upload selalu lewat [scheduleUpload] di luar transaksi.
 */
@Singleton
class ResearchLogRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val researchLogDao: ResearchLogDao,
    private val deletedSyncDao: DeletedSyncDao,
    private val sharedPreferences: SharedPreferences,
    private val habitDao: HabitDao,
    private val tilawahState: TilawahStateRepository,
    private val dzikirHabitDao: DzikirHabitDao
) {
    companion object {
        const val RECORD_TYPE = "RESEARCH_LOG"
        private const val UNIQUE_WORK_NAME = "sync_research_logs"
        private const val WRITE_TIMEOUT_MS = 15_000L
        private const val FLUSH_TIMEOUT_MS = 5_000L
        private const val UPLOAD_FAILED_NOTICE = "Sinkronisasi log ibadah ke cloud belum berhasil."
        private const val RESTORE_TIMEOUT_MS = 30_000L

        /**
         * v1.2.0 awal: dialog "Mengerti" tanpa pilihan menolak. TIDAK dihitung sebagai persetujuan:
         * pemiliknya dianggap belum memutuskan sampai menjawab layar persetujuan yang baru.
         * Kunci ini dihapus begitu keputusan disimpan.
         */
        const val KEY_RESEARCH_NOTICE_ACK = "research_notice_ack_v1"
        /** Keputusan pengguna atas penelitian: [CONSENT_SETUJU] / [CONSENT_TOLAK]; tidak ada = belum memutuskan. */
        const val KEY_RESEARCH_CONSENT = "research_consent_v2"
        const val CONSENT_SETUJU = "setuju"
        const val CONSENT_TOLAK = "tolak"
        private const val KEY_RESTORED_PREFIX = "research_logs_restored_"
        /** Sumber yang sah untuk "Tertinggal" (sama dengan validJamDanSumber di firestore.rules). */
        val SUMBER_TERTINGGAL = setOf(ResearchSchema.Sumber.DARI_NOTIFIKASI, ResearchSchema.Sumber.BUKA_APLIKASI)
        /** Kode responden (dihapus sejak 1.3.0; kunci tetap dipakai untuk membersihkan sisa lama). */
        const val KEY_KODE_RESPONDEN = "research_kode_responden"
        private const val KEY_KODE_DIBERSIHKAN_PREFIX = "research_kode_dibersihkan_"
        private const val KEY_RENTANG_DIBERSIHKAN_PREFIX = "research_rentang_dibersihkan_"

        /** Field lama users/{uid} yang dihapus 1.3.0: kode_responden; rentang_umur hanya bila umur sudah terisi. */
        fun fieldLamaUntukDihapus(kunciServer: Set<String>, hapusKode: Boolean, hapusRentang: Boolean): List<String> =
            buildList {
                if (hapusKode && ResearchSchema.Profil.KODE_RESPONDEN in kunciServer) add(ResearchSchema.Profil.KODE_RESPONDEN)
                if (hapusRentang && ResearchSchema.Profil.RENTANG_UMUR in kunciServer) add(ResearchSchema.Profil.RENTANG_UMUR)
            }
        /** Isi profil penelitian terakhir yang berhasil dikirim, per akun. */
        private const val KEY_PROFIL_TERKIRIM_PREFIX = "research_profil_terkirim_"
        /**
         * UID yang penarikan persetujuannya belum tercatat di server (ditarik_pada). Tidak ikut
         * dihapus saat logout, supaya penarikan yang belum terkirim tetap terkirim begitu akun
         * yang sama masuk lagi; dibersihkan saat terkirim atau saat pengguna setuju lagi.
         */
        const val KEY_PENARIKAN_TERTUNDA = "research_penarikan_tertunda_uid"
        /** Tanggal Mode Cuti sejauh ini yang disamakan dengan baris udzur (satu siklus + sisa). */
        const val UDZUR_JENDELA_HARI = 45L
        private const val KATEGORI_PUASA_WAJIB = "Puasa Wajib"


        private fun prefixSesiDzikir(tanggal: String, slug: String, idHabit: String) =
            "${tanggal}_${ResearchSchema.Jenis.DZIKIR}_${slug}_${idHabit}_"

        /** Penghitung pembatalan centang sholat wajib (A2), dikirim di profil sebagai jumlah_dibatalkan. */
        const val KEY_JUMLAH_DIBATALKAN = "research_jumlah_dibatalkan"
        /** Paket 2: tanggal mulai model Mode Cuti per jam; baris udzur sebelum tanggal ini tidak disentuh. */
        const val KEY_MODE_CUTI_PER_JAM_SEJAK = "mode_cuti_per_jam_sejak"
        /** Jam bawaan aplikasi (= HomeFardhuDefaults) untuk Mode Cuti bila tidak ada jadwal sama sekali. */
        val JADWAL_BAWAAN = com.islami.Aha.data.jadwal.JadwalHari("04:20", "04:30", "05:45", "11:55", "15:10", "18:00", "19:15")
        /** Paket 1: cara sholat terakhir yang dipilih, bawaan saat mencentang berikutnya. */
        const val KEY_CARA_SHOLAT_TERAKHIR = "research_cara_sholat_terakhir"
        /** 1.3.0: pilihan berjamaah terakhir (rumah/masjid), isi tombol "Berjamaah" di notifikasi. */
        const val KEY_CARA_BERJAMAAH_TERAKHIR = "research_cara_berjamaah_terakhir"

        /** idHabit sesi dzikir_bada_sholat dari kartu sholat: satu "habit" tetap per waktu sholat. */
        fun idDzikirSetelah(terkait: String) = "setelah-$terkait"
        private val IQRO_SLOT = IbadahSlot(ResearchSchema.Jenis.IQRO, null, null)

        /** Habit bawaan (tabel `habits`). */
        fun slotForDefaultHabit(name: String, category: String): SlotRef? =
            ResearchMapping.fromDefaultHabit(name, category)?.let { SlotRef(it, null) }

        /** Habit sunnah (tabel `user_habits`); id habit jadi id lokal bila dibutuhkan. */
        /**
         * 1.3.2: akun anonim (tanpa login) yang sudah menyetujui boleh ikut penelitian dan catatannya langsung
         * terkirim, di rilis maupun debug. Sebelumnya (1.3.0-1.3.1) hanya Google/email dan catatan anonim
         * menunggu di HP sampai akun ditautkan; antrean itu ikut terkirim setelah pembaruan ini.
         */
        const val ANONIM_BOLEH_IKUT: Boolean = true

        fun akunBoleh(statusLogin: String?, anonimBoleh: Boolean): Boolean =
            statusLogin == ResearchSchema.Profil.LOGIN_GOOGLE || statusLogin == ResearchSchema.Profil.LOGIN_EMAIL ||
                (anonimBoleh && statusLogin == ResearchSchema.Profil.LOGIN_ANONIM)

        fun slotForSunnahHabit(id: String, name: String, category: String): SlotRef? =
            ResearchMapping.fromSunnahHabit(name, category)?.let { slot ->
                val needsId = ResearchSchema.butuhIdLokal(slot.jenisIbadah, slot.namaDetail)
                SlotRef(slot, if (needsId) id else null)
            }
    }

    private val auth: FirebaseAuth? by lazy { runCatching { FirebaseAuth.getInstance() }.getOrNull() }
    private val firestore: FirebaseFirestore? by lazy { runCatching { FirebaseFirestore.getInstance() }.getOrNull() }

    private fun currentUid(): String? = auth?.currentUser?.uid

    /**
     * Catat satu ibadah "dikerjakan". [tanggal] = hari ibadahnya (bisa hari lampau),
     * [jamPencatatanMs] = saat pengguna mencatat.
     */
    suspend fun recordDikerjakan(
        ref: SlotRef?,
        tanggal: String,
        jamPencatatanMs: Long = System.currentTimeMillis(),
        sumber: String = ResearchSchema.Sumber.BUKA_APLIKASI,
        jumlah: Int? = null,
        jilid: Int? = null,
        jumlahAyat: Int? = null,
        juz: Int? = null,
        modePencatatan: String? = null,
        waktuDzikir: String? = null,
        targetHitungan: Int? = null,
        durasiDetik: Int? = null,
        keteranganWaktu: String? = null,
        alasanTertinggal: String? = null,
        caraSholat: String? = null,
        terkaitSholat: String? = null
    ) {
        ref ?: return
        // Catatan SELALU disimpan di HP (dzikir/tilawah/iqro hanya ada di tabel ini).
        // Persetujuan penelitian hanya mengatur pengunggahan: lihat syncPending().
        val key = slotKeyOrNull(ref, tanggal) ?: return
        val (selisih, jadwalTidakTersedia) = if (ref.slot.jenisIbadah in ResearchSchema.JENIS_DENGAN_SELISIH) {
            hitungSelisihAdzan(ref.slot, tanggal, jamPencatatanMs)
        } else {
            null to false
        }
        researchLogDao.upsert(
            ResearchLogEntity(
                slotKey = key,
                tanggal = tanggal,
                jenisIbadah = ref.slot.jenisIbadah,
                namaDetail = ref.slot.namaDetail,
                namaDetailAsli = ref.slot.namaDetailAsli?.take(100),
                status = ResearchSchema.Status.DIKERJAKAN,
                // Aturan kejujuran data: dzikir mode centang tidak pernah punya jumlah.
                jumlah = if (modePencatatan == ResearchSchema.ModePencatatan.CENTANG) null else jumlah,
                jilid = jilid,
                jamPencatatan = jamPencatatanMs,
                sumberPencatatan = sumber,
                ownerUid = currentUid(),
                isSynced = false,
                updatedAt = System.currentTimeMillis(),
                jumlahAyat = jumlahAyat,
                juz = juz,
                offsetWaktu = ResearchTime.offsetString(jamPencatatanMs),
                selisihMenitDariAdzan = selisih,
                jadwalTidakTersedia = jadwalTidakTersedia.takeIf { it },
                modePencatatan = modePencatatan,
                waktuDzikir = waktuDzikir,
                targetHitungan = targetHitungan,
                // Mode centang: jumlah & durasi WAJIB null (tidak tahu != nol, jangan diisi target).
                durasiDetik = if (modePencatatan == ResearchSchema.ModePencatatan.LAYAR) durasiDetik else null,
                // Paket 1: nilai di luar skema / jenis yang salah dibuang (sama dengan firestore.rules).
                keteranganWaktu = keteranganWaktu.takeIf { sholatWajib(ref) && it in ResearchSchema.KETERANGAN_WAKTU },
                alasanTertinggal = alasanTertinggal.takeIf {
                    sholatWajib(ref) && keteranganWaktu == ResearchSchema.KeteranganWaktu.QADHA && it in ResearchSchema.ALASAN_TERTINGGAL
                },
                caraSholat = caraSholatSah(ref, caraSholat),
                terkaitSholat = terkaitSholat.takeIf {
                    ref.slot.jenisIbadah == ResearchSchema.Jenis.DZIKIR &&
                        ref.slot.namaDetail == ResearchSchema.Detail.DZIKIR_BADA_SHOLAT && it in ResearchSchema.TERKAIT_SHOLAT
                }
            )
        )
        // Dicentang ulang sebelum hapusan sempat terkirim: cukup timpa dokumennya.
        deletedSyncDao.deleteByRecordIdAndType(key, RECORD_TYPE)
    }

    /**
     * Pengguna sendiri menekan "Tertinggal" untuk sholat wajib, di notifikasi
     * ([sumber] = dari_notifikasi) atau di kartu Beranda (buka_aplikasi): baris "tidak" dengan
     * jam = saat menekan (beda dari "tidak" hasil penyimpulan, yang jam & sumbernya null).
     * ID sama dengan baris "dikerjakan", jadi centang belakangan menimpanya. Baris "dikerjakan"
     * yang sudah ada tidak pernah ditimpa jadi "tidak". Mengembalikan true bila baris ditulis.
     */
    suspend fun recordTidakDariNotifikasi(
        ref: SlotRef?,
        tanggal: String,
        jamPencatatanMs: Long = System.currentTimeMillis(),
        sumber: String = ResearchSchema.Sumber.DARI_NOTIFIKASI,
        alasanTertinggal: String? = null
    ): Boolean {
        if (sumber !in SUMBER_TERTINGGAL) return false
        ref ?: return false
        if (ref.slot.jenisIbadah !in ResearchSchema.JENIS_BOLEH_TERTINGGAL) return false
        val key = slotKeyOrNull(ref, tanggal) ?: return false
        if (researchLogDao.getBySlotKey(key)?.status == ResearchSchema.Status.DIKERJAKAN) return false
        researchLogDao.upsert(
            ResearchLogEntity(
                slotKey = key,
                tanggal = tanggal,
                jenisIbadah = ref.slot.jenisIbadah,
                namaDetail = ref.slot.namaDetail,
                namaDetailAsli = null,
                status = ResearchSchema.Status.TIDAK,
                jumlah = null,
                jilid = null,
                jamPencatatan = jamPencatatanMs,
                sumberPencatatan = sumber,
                ownerUid = currentUid(),
                isSynced = false,
                updatedAt = System.currentTimeMillis(),
                jumlahAyat = null,
                juz = null,
                offsetWaktu = ResearchTime.offsetString(jamPencatatanMs),
                selisihMenitDariAdzan = null,
                modePencatatan = null,
                waktuDzikir = null,
                targetHitungan = null,
                durasiDetik = null,
                alasanTertinggal = alasanTertinggal.takeIf { sholatWajib(ref) && it in ResearchSchema.ALASAN_TERTINGGAL }
            )
        )
        deletedSyncDao.deleteByRecordIdAndType(key, RECORD_TYPE)
        return true
    }

    // ---------- Paket 1: keterangan sholat wajib ----------

    private fun sholatWajib(ref: SlotRef) = ref.slot.jenisIbadah == ResearchSchema.Jenis.SHOLAT_WAJIB

    /** cara_sholat yang disimpan: Sholat Jumat selalu berjamaah_masjid; jenis selain sholat wajib null. */
    private fun caraSholatSah(ref: SlotRef, cara: String?): String? = when {
        !sholatWajib(ref) -> null
        ref.slot.namaDetail == ResearchSchema.Detail.JUMAT -> ResearchSchema.CaraSholat.BERJAMAAH_MASJID
        else -> cara.takeIf { it in ResearchSchema.CARA_SHOLAT }
    }

    /**
     * Jendela waktu sholat [detail] pada [tanggal] dari jadwal tanggal itu (tersimpan / dihitung di HP).
     * null = jadwal tidak tersedia: kartu tidak dikunci dan keterangan_waktu tidak bisa ditentukan (A3.5).
     */
    fun jendelaSholat(detail: String?, tanggal: String): JendelaSholat.Rentang? = runCatching {
        val (hari, jadwal, besok) = jadwalDanBesok(tanggal) ?: return null
        JendelaSholat.waktuSholat(detail, hari, jadwal.jadwal, jadwal.zona, besok)
    }.getOrNull()

    /** Rentang tombol "+ Dzikir setelah sholat" untuk [detail] pada [tanggal]; null = tidak dikunci. */
    fun jendelaDzikirSetelah(detail: String?, tanggal: String): JendelaSholat.Rentang? = runCatching {
        val (hari, jadwal, besok) = jadwalDanBesok(tanggal) ?: return null
        JendelaSholat.waktuDzikirSetelah(detail, hari, jadwal.jadwal, jadwal.zona, besok)
    }.getOrNull()

    /** Jadwal tanggal ibadah untuk jendela & kunci kartu; tanpa lokasi = jadwal perkiraan zona HP (P2.1). */
    private fun jadwalDanBesok(tanggal: String): Triple<java.time.LocalDate, JadwalSholatTersimpan.Hasil, com.islami.Aha.data.jadwal.JadwalHari?>? {
        val hari = runCatching { java.time.LocalDate.parse(tanggal) }.getOrNull() ?: return null
        val jadwal = jadwalTersimpan.untukTanggalAtauPerkiraan(hari)
        val besok = jadwalTersimpan.untukTanggalAtauPerkiraan(hari.plusDays(1)).takeIf { it.zona == jadwal.zona }?.jadwal
        return Triple(hari, jadwal, besok)
    }

    /**
     * P1: status jendela waktu kartu [slot] pada [tanggal] di [nowMs] ([com.islami.Aha.data.jadwal.JendelaIbadah]).
     * Dipakai repository untuk MENOLAK centang sebelum waktunya (jalur mana pun: Beranda, notifikasi, Statistik).
     */
    fun kunciWaktu(
        slot: IbadahSlot?,
        tanggal: String,
        nowMs: Long = System.currentTimeMillis()
    ): com.islami.Aha.data.jadwal.JendelaIbadah.Status {
        val (hari, jadwal, besok) = jadwalDanBesok(tanggal) ?: return com.islami.Aha.data.jadwal.JendelaIbadah.Status.Terbuka
        return com.islami.Aha.data.jadwal.JendelaIbadah.status(
            slot?.jenisIbadah, slot?.namaDetail, hari, nowMs, jadwal.zona, jadwal.jadwal, besok
        )
    }

    /** Tanggal ibadah untuk centang [slot] sekarang (tahajud/witir sebelum Subuh = malam sebelumnya). */
    fun tanggalPencatatan(slot: IbadahSlot?, nowMs: Long = System.currentTimeMillis()): String {
        val zona = java.time.ZoneId.systemDefault()
        val hari = java.time.Instant.ofEpochMilli(nowMs).atZone(zona).toLocalDate()
        val jadwal = jadwalTersimpan.untukTanggalAtauPerkiraan(hari, zona)
        return com.islami.Aha.data.jadwal.JendelaIbadah.tanggalPencatatan(
            slot?.jenisIbadah, slot?.namaDetail, nowMs, jadwal.zona, jadwal.jadwal
        ).toString()
    }

    /** Sumber jadwal hari ini (Beranda: banner "Jadwal perkiraan"). */
    fun sumberJadwal(tanggal: java.time.LocalDate): JadwalSholatTersimpan.Sumber = jadwalTersimpan.untukTanggalAtauPerkiraan(tanggal).sumber

    /**
     * keterangan_waktu otomatis untuk centang sholat wajib [detail] pada [tanggal] di [nowMs]:
     * di dalam waktunya = tepat_waktu; setelah waktunya habis = [jawabanTerlambat] (dicatat_terlambat /
     * qadha, dari pertanyaan "Kapan kamu sholat ...?"; null bila tidak ditanya, mis. dari notifikasi);
     * sebelum masuk atau jadwal tidak tersedia = null (tidak diketahui).
     */
    fun keteranganWaktu(detail: String?, tanggal: String, nowMs: Long, jawabanTerlambat: String?): String? =
        when (jendelaSholat(detail, tanggal)?.posisi(nowMs)) {
            // Jadwal perkiraan (tanpa lokasi): "tepat waktu" tidak bisa dipastikan, jadi tidak diisi.
            JendelaSholat.Posisi.DALAM_WAKTU -> ResearchSchema.KeteranganWaktu.TEPAT_WAKTU.takeIf {
                runCatching { sumberJadwal(java.time.LocalDate.parse(tanggal)) }.getOrNull() != JadwalSholatTersimpan.Sumber.PERKIRAAN
            }
            JendelaSholat.Posisi.SUDAH_HABIS -> jawabanTerlambat.takeIf {
                it == ResearchSchema.KeteranganWaktu.DICATAT_TERLAMBAT || it == ResearchSchema.KeteranganWaktu.QADHA
            }
            else -> null
        }

    /** Pilihan cara sholat terakhir (bawaan berikutnya); awal: sendiri. */
    fun caraSholatTerakhir(): String =
        sharedPreferences.getString(KEY_CARA_SHOLAT_TERAKHIR, null)?.takeIf { it in ResearchSchema.CARA_SHOLAT }
            ?: ResearchSchema.CaraSholat.SENDIRI

    /** Pilihan berjamaah terakhir (rumah/masjid); null bila belum pernah memilih berjamaah. */
    fun caraBerjamaahTerakhir(): String? =
        sharedPreferences.getString(KEY_CARA_BERJAMAAH_TERAKHIR, null)
            ?: caraSholatTerakhir().takeIf { it != ResearchSchema.CaraSholat.SENDIRI }

    /**
     * Pengguna mengganti cara sholat di kartu yang sudah dicentang; pilihan ini juga menjadi bawaan
     * berikutnya. false bila baris bukan sholat wajib "dikerjakan" atau slotnya Jumat.
     */
    suspend fun setCaraSholat(ref: SlotRef?, tanggal: String, cara: String): Boolean {
        ref ?: return false
        if (cara !in ResearchSchema.CARA_SHOLAT) return false
        if (ref.slot.namaDetail == ResearchSchema.Detail.JUMAT) return false
        sharedPreferences.edit().putString(KEY_CARA_SHOLAT_TERAKHIR, cara).apply {
            if (cara != ResearchSchema.CaraSholat.SENDIRI) putString(KEY_CARA_BERJAMAAH_TERAKHIR, cara)
        }.apply()
        return perbarui(ref, tanggal) { row ->
            if (row.status != ResearchSchema.Status.DIKERJAKAN || row.caraSholat == cara) null
            else row.copy(caraSholat = cara)
        }
    }

    /**
     * Alasan dari pertanyaan sesudah "Tertinggal" atau sesudah memilih qadha. Hanya untuk baris sholat
     * wajib berstatus "tidak", atau "dikerjakan" dengan keterangan_waktu = qadha.
     */
    suspend fun setAlasanTertinggal(ref: SlotRef?, tanggal: String, alasan: String?): Boolean {
        ref ?: return false
        if (alasan != null && alasan !in ResearchSchema.ALASAN_TERTINGGAL) return false
        return perbarui(ref, tanggal) { row ->
            val boleh = row.jenisIbadah == ResearchSchema.Jenis.SHOLAT_WAJIB && (
                row.status == ResearchSchema.Status.TIDAK ||
                    (row.status == ResearchSchema.Status.DIKERJAKAN && row.keteranganWaktu == ResearchSchema.KeteranganWaktu.QADHA)
                )
            if (!boleh || row.alasanTertinggal == alasan) null else row.copy(alasanTertinggal = alasan)
        }
    }

    /** Ubah satu baris yang sudah ada lalu tandai belum terkirim. [ubah] mengembalikan null = tidak berubah. */
    private suspend fun perbarui(ref: SlotRef, tanggal: String, ubah: (ResearchLogEntity) -> ResearchLogEntity?): Boolean {
        val key = slotKeyOrNull(ref, tanggal) ?: return false
        val row = researchLogDao.getBySlotKey(key) ?: return false
        val baru = ubah(row) ?: return false
        researchLogDao.upsert(baru.copy(isSynced = false, updatedAt = System.currentTimeMillis()))
        return true
    }

    // ---------- Paket 1: dzikir setelah sholat (tombol di kartu sholat wajib) ----------

    /**
     * Catat dzikir setelah sholat [detailSholat] (mode centang, waktu bada_sholat, terkait_sholat).
     * Satu catatan per waktu sholat per hari: bila sudah ada, tidak menambah baris.
     */
    suspend fun catatDzikirSetelahSholat(detailSholat: String?, tanggal: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val terkait = JendelaSholat.terkaitSholat(detailSholat) ?: return false
        val idHabit = idDzikirSetelah(terkait)
        if (getDzikirSessions(ResearchSchema.Detail.DZIKIR_BADA_SHOLAT, idHabit, tanggal).isNotEmpty()) return false
        return recordDzikirSession(
            slug = ResearchSchema.Detail.DZIKIR_BADA_SHOLAT,
            idHabit = idHabit,
            tanggal = tanggal,
            modePencatatan = ResearchSchema.ModePencatatan.CENTANG,
            waktuDzikir = ResearchSchema.WaktuDzikir.BADA_SHOLAT,
            nowMs = nowMs,
            terkaitSholat = terkait
        ) != null
    }

    /** Batalkan dzikir setelah sholat [detailSholat] hari itu (baris dihapus). */
    suspend fun batalDzikirSetelahSholat(detailSholat: String?, tanggal: String): Boolean {
        val terkait = JendelaSholat.terkaitSholat(detailSholat) ?: return false
        return removeLatestDzikirSession(ResearchSchema.Detail.DZIKIR_BADA_SHOLAT, idDzikirSetelah(terkait), tanggal)
    }

    // ---------- Mode Cuti per jam (Paket 2; menggantikan udzur per tanggal Tahap 5) ----------

    val periodeCuti by lazy { PeriodeCutiStore(sharedPreferences) }

    /**
     * Jadwal untuk Mode Cuti: jadwal tanggal itu (tersimpan / hitung lokal), atau jam bawaan aplikasi
     * (sama dengan kartu "Default lokal") bila tidak ada lokasi sama sekali. Beda dengan penguncian
     * Paket 1: batas haid tetap harus dibandingkan dengan sesuatu.
     */
    private data class JadwalCuti(val jadwal: com.islami.Aha.data.jadwal.JadwalHari, val zona: java.time.ZoneId, val bawaan: Boolean)

    private fun jadwalModeCuti(tanggal: java.time.LocalDate): JadwalCuti =
        runCatching { jadwalTersimpan.untukTanggal(tanggal) }.getOrNull()?.let { JadwalCuti(it.jadwal, it.zona, false) }
            // P2.1: sama dengan jadwal yang tampil di Beranda tanpa lokasi (perkiraan zona HP).
            ?: java.time.ZoneId.systemDefault().let { z -> JadwalCuti(com.islami.Aha.data.jadwal.JadwalPerkiraan.hitung(tanggal, z), z, true) }

    fun slotModeCuti(tanggal: java.time.LocalDate): List<ModeCutiPerJam.SlotWaktu> {
        val hari = jadwalModeCuti(tanggal)
        val besok = jadwalModeCuti(tanggal.plusDays(1)).takeIf { it.zona == hari.zona }
        return ModeCutiPerJam.slotHari(tanggal, hari.jadwal, hari.zona, besok?.jadwal, hari.bawaan, besok?.bawaan ?: false)
    }

    /**
     * Apakah jam [ms] (jam mulai haid / jam suci) dibandingkan dengan jam bawaan aplikasi: waktu sholat
     * yang memuatnya memakai jam bawaan; di luar waktu sholat (mis. syuruq-Dzuhur) jadwal tanggal itu.
     */
    fun jadwalBawaanPada(ms: Long): Boolean {
        val tanggal = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        val slot = (slotModeCuti(tanggal.minusDays(1)) + slotModeCuti(tanggal)).firstOrNull { ms >= it.mulaiMs && ms < it.akhirMs }
        return slot?.jadwalBawaan ?: jadwalModeCuti(tanggal).bawaan
    }

    /** Mulai periode Mode Cuti (dengan penanda jadwal bawaan). */
    fun mulaiPeriodeCuti(mulaiMs: Long, nowMs: Long = System.currentTimeMillis()): ModeCutiPerJam.Periode? =
        periodeCuti.mulai(mulaiMs, nowMs, jadwalBawaanPada(mulaiMs))

    /** Selesaikan periode Mode Cuti yang berlangsung (dengan penanda jadwal bawaan). */
    fun selesaiPeriodeCuti(selesaiMs: Long, nowMs: Long = System.currentTimeMillis()): ModeCutiPerJam.Periode? =
        periodeCuti.selesai(selesaiMs, nowMs, jadwalBawaanPada(selesaiMs))

    /**
     * Menyamakan periode dengan status Mode Cuti dari versi lama / perangkat lain:
     * - Mode Cuti aktif tanpa periode berlangsung: periode dibuat mulai pukul 00.00 hari pertama
     *   rangkaian tanggal haid yang berakhir hari ini (jam aslinya tidak pernah dicatat versi lama).
     * - Mode Cuti mati tetapi masih ada periode berlangsung: diselesaikan sekarang.
     * Juga menetapkan tanggal mulai model per jam: baris udzur sebelum tanggal itu tidak disentuh.
     */
    fun selaraskanPeriodeCuti(isHaidhMode: Boolean, tanggalHaid: Set<String>, nowMs: Long = System.currentTimeMillis()) {
        val zona = java.time.ZoneId.systemDefault()
        val hariIni = java.time.Instant.ofEpochMilli(nowMs).atZone(zona).toLocalDate()
        val aktif = periodeCuti.aktif()
        if (isHaidhMode && aktif == null) {
            var awal = hariIni
            while (awal.minusDays(1).toString() in tanggalHaid) awal = awal.minusDays(1)
            val mulai = maxOf(
                awal.atStartOfDay(zona).toInstant().toEpochMilli(),
                (periodeCuti.periode().mapNotNull { it.selesaiMs }.maxOrNull() ?: 0L)
            ).coerceAtMost(nowMs)
            mulaiPeriodeCuti(mulai, nowMs)
        } else if (!isHaidhMode && aktif != null) {
            selesaiPeriodeCuti(nowMs, nowMs)
        }
        if (sharedPreferences.getString(KEY_MODE_CUTI_PER_JAM_SEJAK, null) == null) {
            val awalPeriode = periodeCuti.periode().minOfOrNull { it.mulaiMs }
                ?.let { java.time.Instant.ofEpochMilli(it).atZone(zona).toLocalDate().minusDays(1) }
            sharedPreferences.edit()
                .putString(KEY_MODE_CUTI_PER_JAM_SEJAK, minOf(awalPeriode ?: hariIni, hariIni).toString()).apply()
        }
    }

    data class HasilModeCuti(val berubah: Int, val tanyaHaid: List<ModeCutiPerJam.SlotWaktu>)

    /**
     * Menyamakan baris "udzur" sholat wajib (dan puasa Ramadan) dengan periode Mode Cuti, per waktu
     * sholat (lihat [ModeCutiPerJam]). Baris otomatis milik fungsi ini: ditulis, diberi/dilepas penanda
     * suci_di_tengah_waktu, dan dihapus bila tidak lagi berlaku (mis. jam suci lebih awal). Catatan
     * pengguna (dikerjakan / tidak / jawaban konfirmasi "sudah") tidak pernah ditimpa. Jawaban "belum"
     * untuk haid di tengah waktu dihapus bila periodenya berubah sehingga kasus itu tidak ada lagi.
     *
     * Hanya tanggal sejak model per jam berlaku dan dalam [jendelaHari] hari terakhir yang disentuh.
     * @return jumlah baris berubah dan waktu yang perlu ditanyakan "Sudah sempat sholat ...?".
     */
    suspend fun sinkronModeCuti(
        perempuan: Boolean,
        nowMs: Long = System.currentTimeMillis(),
        jendelaHari: Long = UDZUR_JENDELA_HARI
    ): HasilModeCuti {
        val zona = java.time.ZoneId.systemDefault()
        val hariIni = java.time.Instant.ofEpochMilli(nowMs).atZone(zona).toLocalDate()
        val batas = sharedPreferences.getString(KEY_MODE_CUTI_PER_JAM_SEJAK, null)
            ?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() } ?: hariIni
        val sejak = maxOf(hariIni.minusDays(jendelaHari), batas)
        val periode = if (perempuan) periodeCuti.periode() else emptyList()
        // Hanya tanggal yang disentuh periode (+1 hari sebelumnya: Isya berlanjut sampai Subuh).
        val tanggal = generateSequence(sejak) { it.plusDays(1) }.takeWhile { !it.isAfter(hariIni) }
            .filter { t -> periode.any { p -> menyentuh(p, t, zona, nowMs) } }.toList()
        val slots = tanggal.flatMap { slotModeCuti(it) }
        val rencana = ModeCutiPerJam.rencana(periode, slots, nowMs)
        val kunciUdzur = rencana.udzur.mapKeys { (s, _) -> kunciSlot(s) }
        val kunciBawaan = rencana.udzur.keys.filter { it.jadwalBawaan }.map { kunciSlot(it) }.toSet()
        val adzanPerKunci = rencana.udzur.keys.associate { kunciSlot(it) to it.mulaiMs }
        val kunciTanya = rencana.tanyaHaid.map { kunciSlot(it) }.toSet()
        var berubah = 0

        // 1. Baris lama yang tidak lagi berlaku.
        researchLogDao.getByStatusBetween(ResearchSchema.Status.UDZUR, sejak.toString(), hariIni.toString()).forEach { row ->
            val otomatis = row.sumberPencatatan == null || row.sumberPencatatan == ResearchSchema.Sumber.OTOMATIS_MODE_CUTI
            val konfirmasi = row.sumberPencatatan == ResearchSchema.Sumber.KONFIRMASI_MODE_CUTI
            when {
                row.jenisIbadah == ResearchSchema.Jenis.PUASA -> Unit // puasa di bawah
                otomatis && row.slotKey !in kunciUdzur -> { removeBySlotKey(row.slotKey); berubah++ }
                otomatis && (kunciUdzur[row.slotKey] != row.kasusBatasCuti
                    || (row.slotKey in kunciBawaan) != (row.jadwalTidakTersedia == true)
                    || adzanPerKunci[row.slotKey] != row.jamAdzan) -> {
                    researchLogDao.upsert(row.copy(
                        kasusBatasCuti = kunciUdzur[row.slotKey],
                        jadwalTidakTersedia = (row.slotKey in kunciBawaan).takeIf { it },
                        jamAdzan = adzanPerKunci[row.slotKey],
                        isSynced = false, updatedAt = nowMs
                    ))
                    berubah++
                }
                konfirmasi && row.slotKey !in kunciTanya -> { removeBySlotKey(row.slotKey); berubah++ }
            }
        }
        // 2. Udzur baru untuk waktu yang seluruhnya di dalam masa haid dan belum punya catatan.
        for ((slot, kasus) in rencana.udzur) {
            val key = kunciSlot(slot)
            if (researchLogDao.getBySlotKey(key) != null) continue
            tulisUdzur(key, slot.tanggal.toString(), IbadahSlot(ResearchSchema.Jenis.SHOLAT_WAJIB, slot.detail, null),
                jamMs = null, sumber = ResearchSchema.Sumber.OTOMATIS_MODE_CUTI, kasus = kasus, nowMs = nowMs,
                jadwalBawaan = slot.jadwalBawaan, jamAdzanMs = slot.mulaiMs)
            berubah++
        }
        // 3. Puasa Ramadan: hari puasa (Subuh..Maghrib) yang tersentuh haid.
        berubah += sinkronPuasaRamadan(periode, sejak, hariIni, nowMs)

        val tanya = rencana.tanyaHaid.filter { researchLogDao.getBySlotKey(kunciSlot(it)) == null }
        return HasilModeCuti(berubah, tanya)
    }

    private fun menyentuh(p: ModeCutiPerJam.Periode, t: java.time.LocalDate, zona: java.time.ZoneId, nowMs: Long): Boolean {
        val awal = t.atStartOfDay(zona).toInstant().toEpochMilli()
        val akhir = t.plusDays(2).atStartOfDay(zona).toInstant().toEpochMilli() // Isya sampai Subuh besok
        return p.mulaiMs < akhir && (p.selesaiMs ?: nowMs) > awal
    }

    private fun kunciSlot(s: ModeCutiPerJam.SlotWaktu) =
        ResearchSchema.slotKey(s.tanggal.toString(), ResearchSchema.Jenis.SHOLAT_WAJIB, s.detail)

    private suspend fun sinkronPuasaRamadan(periode: List<ModeCutiPerJam.Periode>, sejak: java.time.LocalDate, hariIni: java.time.LocalDate, nowMs: Long): Int {
        val adaPuasaWajib = runCatching {
            habitDao.getHabitsSnapshot().any { it.category == KATEGORI_PUASA_WAJIB }
        }.getOrDefault(false)
        val slot = IbadahSlot(ResearchSchema.Jenis.PUASA, ResearchSchema.Detail.RAMADAN, null)
        var berubah = 0
        // tanggal -> hari puasanya memakai jam bawaan aplikasi?
        val target: Map<String, Boolean> = if (!adaPuasaWajib) emptyMap() else generateSequence(sejak) { it.plusDays(1) }
            .takeWhile { !it.isAfter(hariIni) }
            .filter { bulanRamadan(it) }
            .mapNotNull { t ->
                val s = slotModeCuti(t)
                val subuh = s.firstOrNull { it.detail == ResearchSchema.Detail.SUBUH } ?: return@mapNotNull null
                val awal = subuh.mulaiMs
                val akhir = s.firstOrNull { it.detail == ResearchSchema.Detail.MAGHRIB }?.mulaiMs ?: return@mapNotNull null
                val kena = awal <= nowMs && periode.any { p -> p.mulaiMs < akhir && (p.selesaiMs ?: nowMs) > awal }
                if (kena) t.toString() to subuh.jadwalBawaan else null
            }.toMap()
        researchLogDao.getByStatusBetween(ResearchSchema.Status.UDZUR, sejak.toString(), hariIni.toString())
            .filter { it.jenisIbadah == ResearchSchema.Jenis.PUASA && it.tanggal !in target }
            .forEach { removeBySlotKey(it.slotKey); berubah++ }
        for ((t, bawaan) in target) {
            val key = slotKeyOrNull(SlotRef(slot, null), t) ?: continue
            if (researchLogDao.getBySlotKey(key) != null) continue
            tulisUdzur(key, t, slot, jamMs = null, sumber = ResearchSchema.Sumber.OTOMATIS_MODE_CUTI, kasus = null, nowMs = nowMs,
                jadwalBawaan = bawaan)
            berubah++
        }
        return berubah
    }

    private suspend fun tulisUdzur(
        key: String, tanggal: String, slot: IbadahSlot, jamMs: Long?, sumber: String, kasus: String?, nowMs: Long,
        jadwalBawaan: Boolean, jamAdzanMs: Long? = null
    ) {
        researchLogDao.upsert(
            ResearchLogEntity(
                slotKey = key,
                tanggal = tanggal,
                jenisIbadah = slot.jenisIbadah,
                namaDetail = slot.namaDetail,
                namaDetailAsli = null,
                status = ResearchSchema.Status.UDZUR,
                jumlah = null,
                jilid = null,
                // Udzur otomatis: tanpa jam. Jawaban "belum" (konfirmasi): jam = saat menjawab.
                jamPencatatan = jamMs,
                sumberPencatatan = sumber,
                ownerUid = currentUid(),
                isSynced = false,
                updatedAt = nowMs,
                jumlahAyat = null,
                juz = null,
                offsetWaktu = ResearchTime.offsetString(jamMs ?: nowMs),
                selisihMenitDariAdzan = null,
                modePencatatan = null,
                waktuDzikir = null,
                targetHitungan = null,
                durasiDetik = null,
                kasusBatasCuti = kasus,
                // Sama dengan A3: batas waktunya memakai jam bawaan aplikasi, bukan jadwal sungguhan.
                jadwalTidakTersedia = jadwalBawaan.takeIf { it },
                jamAdzan = jamAdzanMs
            )
        )
        deletedSyncDao.deleteByRecordIdAndType(key, RECORD_TYPE)
    }

    /**
     * Jawaban "belum" atas "Sudah sempat sholat [detail]?" (haid mulai di tengah waktunya): udzur dengan
     * kasus_batas_cuti = haid_di_tengah_waktu, sumber konfirmasi_mode_cuti, jam = saat menjawab.
     * Jawaban "sudah" dicatat lewat DefaultHabitCompletionRepository.catatKonfirmasiModeCuti.
     */
    suspend fun jawabBelumSholatSebelumHaid(tanggal: String, detail: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val slot = IbadahSlot(ResearchSchema.Jenis.SHOLAT_WAJIB, detail, null)
        val key = slotKeyOrNull(SlotRef(slot, null), tanggal) ?: return false
        if (researchLogDao.getBySlotKey(key) != null) return false
        val slotWaktu = runCatching { java.time.LocalDate.parse(tanggal) }.getOrNull()
            ?.let { t -> slotModeCuti(t).firstOrNull { it.detail == detail } }
        tulisUdzur(key, tanggal, slot, jamMs = nowMs, sumber = ResearchSchema.Sumber.KONFIRMASI_MODE_CUTI,
            kasus = ModeCutiPerJam.HAID_DI_TENGAH_WAKTU, nowMs = nowMs, jadwalBawaan = slotWaktu?.jadwalBawaan ?: false,
            jamAdzanMs = slotWaktu?.mulaiMs)
        return true
    }

    /** Unggah periode Mode Cuti (hanya peserta aktif; dipanggil dari [syncPending] setelah profil siap). */
    private suspend fun syncPeriodeCuti(uid: String) {
        val col = firestore?.collection(ResearchSchema.COLLECTION_USERS)?.document(uid)
            ?.collection(ResearchSchema.PeriodeCuti.SUBCOLLECTION) ?: return
        for (id in periodeCuti.hapusanTertunda()) {
            withTimeout(WRITE_TIMEOUT_MS) { col.document(id).delete().await() }
            periodeCuti.hapusanTerkirim(id)
        }
        for (b in periodeCuti.semua().filter { !it.terkirim }) {
            val p = b.periode
            val data = buildMap<String, Any?> {
                put(ResearchSchema.PeriodeCuti.MULAI, Timestamp(Date(p.mulaiMs)))
                put(ResearchSchema.PeriodeCuti.SELESAI, p.selesaiMs?.let { Timestamp(Date(it)) })
                put(ResearchSchema.PeriodeCuti.OFFSET_WAKTU, ResearchTime.offsetString(p.selesaiMs ?: p.mulaiMs))
                if (b.jadwalBawaan) put(ResearchSchema.PeriodeCuti.JADWAL_TIDAK_TERSEDIA, true)
            }
            withTimeout(WRITE_TIMEOUT_MS) { col.document(p.id).set(data).await() }
            periodeCuti.tandaiTerkirim(p)
        }
    }

    private fun bulanRamadan(tanggal: java.time.LocalDate): Boolean = runCatching {
        java.time.chrono.HijrahDate.from(tanggal).get(java.time.temporal.ChronoField.MONTH_OF_YEAR) == 9
    }.getOrDefault(false)

    /** Status baris slot [ref] pada [tanggal] ("dikerjakan" / "tidak" / "udzur"), null bila belum ada. */
    suspend fun statusSlot(ref: SlotRef?, tanggal: String): String? {
        ref ?: return null
        return researchLogDao.getBySlotKey(slotKeyOrNull(ref, tanggal) ?: return null)?.status
    }

    /** "Tertinggal" dibatalkan: hanya baris berstatus "tidak" yang dihapus. */
    suspend fun removeTidak(ref: SlotRef?, tanggal: String): Boolean {
        if (statusSlot(ref, tanggal) != ResearchSchema.Status.TIDAK) return false
        remove(ref, tanggal)
        return true
    }

    fun observeSemuaStatus(tanggal: String, jenis: String): Flow<List<ResearchLogEntity>> =
        researchLogDao.observeSemuaStatus(tanggal, jenis)

    /** Semua baris pada [tanggal], semua jenis; kartu puasa & sunnah di Beranda. */
    fun observeHari(tanggal: String): Flow<List<ResearchLogEntity>> = researchLogDao.observeHari(tanggal)

    /** slotKey lokal [ref] pada [tanggal] (null bila tidak sah), untuk mencocokkan status di UI. */
    fun slotKey(ref: SlotRef?, tanggal: String): String? = ref?.let { slotKeyOrNull(it, tanggal) }

    /** Hapus baris slot [ref] (keputusan C: baris dihapus, bukan diubah jadi "tidak"). */
    suspend fun remove(ref: SlotRef?, tanggal: String) {
        ref ?: return
        removeBySlotKey(slotKeyOrNull(ref, tanggal) ?: return)
    }

    /**
     * PENGGUNA membatalkan centang (keputusan C tetap: baris dihapus; status di dataset selalu
     * keadaan akhir, slot kosong ditangani aturan inferensi). Bila yang dibatalkan adalah sholat
     * wajib "dikerjakan", penghitung jumlah_dibatalkan bertambah 1 (A2, indikator kualitas data).
     * Pembersihan slot lawan Jumat/Dzuhur dan "Ganti Dzuhur" memakai [remove], tidak dihitung.
     */
    suspend fun batalkanCentang(ref: SlotRef?, tanggal: String) {
        ref ?: return
        val key = slotKeyOrNull(ref, tanggal) ?: return
        val lama = researchLogDao.getBySlotKey(key)
        removeBySlotKey(key)
        if (lama != null && lama.jenisIbadah == ResearchSchema.Jenis.SHOLAT_WAJIB &&
            lama.status == ResearchSchema.Status.DIKERJAKAN
        ) {
            tambahJumlahDibatalkan()
        }
    }

    /** Jumlah pembatalan centang sholat wajib di HP ini (A2). */
    fun jumlahDibatalkan(): Int = sharedPreferences.getInt(KEY_JUMLAH_DIBATALKAN, 0)

    private fun tambahJumlahDibatalkan() {
        val baru = (jumlahDibatalkan() + 1).coerceAtMost(ResearchSchema.Profil.JUMLAH_DIBATALKAN_MAKS)
        sharedPreferences.edit().putInt(KEY_JUMLAH_DIBATALKAN, baru).apply()
    }

    suspend fun removeBySlotKey(key: String) {
        researchLogDao.getBySlotKey(key) ?: return
        researchLogDao.deleteBySlotKey(key)
        if (currentUid() != null) {
            deletedSyncDao.insert(DeletedSyncRecord(recordId = key, recordType = RECORD_TYPE))
        }
    }

    // ---------- persetujuan penelitian ----------

    /** true = setuju, false = menolak, null = belum memutuskan (tampilkan layar persetujuan). */
    fun researchConsent(): Boolean? = when (sharedPreferences.getString(KEY_RESEARCH_CONSENT, null)) {
        CONSENT_SETUJU -> true
        CONSENT_TOLAK -> false
        // Termasuk pemilik KEY_RESEARCH_NOTICE_ACK lama: belum pernah menyetujui di layar baru.
        else -> null
    }

    fun hasDecidedConsent(): Boolean = researchConsent() != null

    /**
     * Simpan keputusan pengguna. Setuju = catatan di HP (termasuk yang dibuat sebelumnya)
     * mulai diunggah; menolak = tidak ada yang diunggah, aplikasi tetap berfungsi penuh.
     *
     * Menolak / berhenti saat sedang masuk akun = `ditarik_pada` dicatat di users/{uid} (bila
     * dokumennya ada) lewat worker unggah. Setuju lagi = penarikan tertunda dibatalkan dan profil
     * dikirim ulang supaya `ditarik_pada` dihapus dari server.
     */
    fun setResearchConsent(setuju: Boolean) {
        val uid = currentUid()
        sharedPreferences.edit().apply {
            putString(KEY_RESEARCH_CONSENT, if (setuju) CONSENT_SETUJU else CONSENT_TOLAK)
            remove(KEY_RESEARCH_NOTICE_ACK)
            if (setuju) {
                remove(KEY_PENARIKAN_TERTUNDA)
                if (uid != null) remove(KEY_PROFIL_TERKIRIM_PREFIX + uid)
            } else if (uid != null) {
                putString(KEY_PENARIKAN_TERTUNDA, uid)
            }
        }.apply()
        if (setuju || uid != null) scheduleUpload()
    }

    /** UID yang penarikannya belum tercatat di server, atau null. */
    fun penarikanTertunda(): String? = sharedPreferences.getString(KEY_PENARIKAN_TERTUNDA, null)

    /**
     * 1.3.0: kode responden dan rentang usia tidak lagi diminta. Dijalankan saat aplikasi dibuka:
     * kode responden lama dihapus dari HP dan dari users/{uid} milik sendiri; rentang_umur dihapus
     * dari users/{uid} hanya bila umur sudah terisi (mis. lewat pop-up Lengkapi data). Selesai per UID
     * ditandai di HP; gagal / offline = dicoba lagi saat dibuka berikutnya.
     */
    suspend fun bersihkanFieldLama() {
        sharedPreferences.edit().remove(KEY_KODE_RESPONDEN).apply()
        val uid = currentUid() ?: return
        val kunciKode = KEY_KODE_DIBERSIHKAN_PREFIX + uid
        val kunciRentang = KEY_RENTANG_DIBERSIHKAN_PREFIX + uid
        val perluKode = !sharedPreferences.getBoolean(kunciKode, false)
        val perluRentang = UserPreferencesManager.umur.value != null && !sharedPreferences.getBoolean(kunciRentang, false)
        if (!perluKode && !perluRentang) return
        val db = firestore ?: return
        runCatching {
            val ref = db.collection(ResearchSchema.COLLECTION_USERS).document(uid)
            val snap = withTimeout(WRITE_TIMEOUT_MS) { ref.get(Source.SERVER).await() }
            val hapus = fieldLamaUntukDihapus(snap.data?.keys.orEmpty(), perluKode, perluRentang)
            if (hapus.isNotEmpty()) {
                withTimeout(WRITE_TIMEOUT_MS) { ref.update(hapus.associateWith { FieldValue.delete() }).await() }
            }
            sharedPreferences.edit().apply {
                if (perluKode) putBoolean(kunciKode, true)
                if (perluRentang) putBoolean(kunciRentang, true)
            }.apply()
        }.onFailure { error -> if (!error.isRetryable()) com.islami.Aha.util.logCrashlyticsSafe(error) }
    }

    /**
     * "Hapus data penelitianku": hapus semua dokumen `logs` dan profil `users/{uid}` milik akun ini di server
     * (termasuk manufaktur; token FCM di meta/notifikasi tidak tersentuh),
     * berhenti ikut penelitian, dan tandai catatan lokal belum terkirim (catatan ibadah di HP
     * tetap ada; bila kelak setuju lagi, catatan itu ikut terkirim sesuai keputusan pemilik proyek).
     */
    suspend fun deleteMyResearchData(): CloudSyncStatus {
        // Kode responden ikut dihapus dari HP.
        setResearchConsent(false)
        sharedPreferences.edit().remove(KEY_KODE_RESPONDEN).apply()
        val uid = currentUid() ?: run {
            researchLogDao.markAllUnsynced()
            return CloudSyncStatus.success()
        }
        val db = firestore ?: return CloudSyncStatus.success()
        return runCatching {
            val docs = withTimeout(RESTORE_TIMEOUT_MS) {
                db.collection(ResearchSchema.COLLECTION_LOGS)
                    .whereEqualTo(ResearchSchema.Log.USER_ID, uid)
                    .get(com.google.firebase.firestore.Source.SERVER).await()
            }.documents
            docs.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                withTimeout(WRITE_TIMEOUT_MS) { batch.commit().await() }
            }
            // Periode Mode Cuti (data penelitian) ikut dihapus; di HP tetap ada untuk Mode Cuti.
            val periode = withTimeout(RESTORE_TIMEOUT_MS) {
                db.collection(ResearchSchema.COLLECTION_USERS).document(uid)
                    .collection(ResearchSchema.PeriodeCuti.SUBCOLLECTION).get(com.google.firebase.firestore.Source.SERVER).await()
            }.documents
            periode.forEach { withTimeout(WRITE_TIMEOUT_MS) { it.reference.delete().await() } }
            periodeCuti.tandaiBelumTerkirim()
            // Profil penelitian ikut dihapus (subkoleksi penanda/target/dzikir_habits tidak tersentuh).
            withTimeout(WRITE_TIMEOUT_MS) {
                db.collection(ResearchSchema.COLLECTION_USERS).document(uid).delete().await()
            }
            // Dokumennya sudah tidak ada: tidak ada lagi yang perlu ditandai ditarik.
            sharedPreferences.edit().remove(KEY_PROFIL_TERKIRIM_PREFIX + uid).apply()
            if (penarikanTertunda() == uid) sharedPreferences.edit().remove(KEY_PENARIKAN_TERTUNDA).apply()
            researchLogDao.markAllUnsynced()
            deletedSyncDao.deleteByType(RECORD_TYPE)
            CloudSyncStatus.success(docs.size)
        }.getOrElse { error -> failure(0, retry = error.isRetryable(), error) }
    }

    // ---------- dzikir / tilawah / iqro ----------

    fun observeDikerjakan(tanggal: String, jenis: String): Flow<List<ResearchLogEntity>> =
        researchLogDao.observeDikerjakan(tanggal, jenis)

    fun observeLatestIqro(): Flow<ResearchLogEntity?> = researchLogDao.observeLatestIqro()

    /**
     * Catat satu SESI dzikir (satu baris per sesi; keputusan 4.2). ID deterministik per sesi:
     * {tanggal}_dzikir_{slug}_{idHabit}_{sesiMs}. Pencatatan slug + habit yang sama dalam
     * DZIKIR_JENDELA_SESI_MS dianggap sesi yang sama: ID dan jam pencatatan awal dipakai ulang,
     * sehingga ketukan ganda / percobaan ulang tidak membuat baris palsu.
     * @return slotKey sesi, atau null bila tidak tercatat (data tidak sah / belum ada persetujuan).
     */
    suspend fun recordDzikirSession(
        slug: String,
        idHabit: String,
        tanggal: String,
        modePencatatan: String,
        waktuDzikir: String,
        targetHitungan: Int? = null,
        jumlah: Int? = null,
        durasiDetik: Int? = null,
        namaDetailAsli: String? = null,
        nowMs: Long = System.currentTimeMillis(),
        sumber: String = ResearchSchema.Sumber.BUKA_APLIKASI,
        terkaitSholat: String? = null
    ): String? {
        if (slug !in ResearchSchema.DETAIL_PER_JENIS.getValue(ResearchSchema.Jenis.DZIKIR)) return null
        if (modePencatatan !in ResearchSchema.MODE_PENCATATAN || waktuDzikir !in ResearchSchema.WAKTU_DZIKIR) return null
        // P1: dzikir pagi/petang sebelum waktunya (dan tanggal mendatang) ditolak.
        if (kunciWaktu(IbadahSlot(ResearchSchema.Jenis.DZIKIR, slug, null), tanggal, nowMs).terkunci) return null
        val prefix = prefixSesiDzikir(tanggal, slug, idHabit)
        val sesiSebelumnya = researchLogDao.findRecentByPrefix(prefix, nowMs - ResearchSchema.DZIKIR_JENDELA_SESI_MS)
        val sesiMs = sesiSebelumnya?.slotKey?.substringAfterLast('_')?.toLongOrNull() ?: nowMs
        val localId = runCatching { ResearchSchema.dzikirLocalId(idHabit, sesiMs) }.getOrNull() ?: return null
        val asli = if (slug == ResearchSchema.Detail.DZIKIR_LAINNYA) namaDetailAsli?.trim()?.takeIf { it.isNotEmpty() } else null
        if (slug == ResearchSchema.Detail.DZIKIR_LAINNYA && asli == null) return null
        val ref = SlotRef(IbadahSlot(ResearchSchema.Jenis.DZIKIR, slug, asli), localId)
        recordDikerjakan(
            ref, tanggal,
            jamPencatatanMs = sesiSebelumnya?.jamPencatatan ?: nowMs,
            sumber = sumber,
            jumlah = jumlah,
            modePencatatan = modePencatatan,
            waktuDzikir = waktuDzikir,
            targetHitungan = targetHitungan,
            durasiDetik = durasiDetik,
            terkaitSholat = terkaitSholat
        )
        return slotKeyOrNull(ref, tanggal)
    }

    /** Sesi dzikir [idHabit] pada [tanggal], urut jam pencatatan. */
    suspend fun getDzikirSessions(slug: String, idHabit: String, tanggal: String): List<ResearchLogEntity> =
        researchLogDao.getBySlotKeyPrefix(prefixSesiDzikir(tanggal, slug, idHabit)).sortedBy { it.jamPencatatan ?: 0L }

    /** Batalkan sesi TERAKHIR habit ini hari itu (keputusan C: baris dihapus, bukan "tidak"). */
    suspend fun removeLatestDzikirSession(slug: String, idHabit: String, tanggal: String): Boolean {
        val terakhir = getDzikirSessions(slug, idHabit, tanggal).lastOrNull() ?: return false
        removeBySlotKey(terakhir.slotKey)
        return true
    }

    /**
     * Tilawah model rentang: satu baris per sesi (idLokal acak), tidak ditimpa & tidak dijumlahkan.
     * jumlah = halaman tersentuh (untuk tampilan), jumlah_ayat = ukuran halus (untuk model),
     * juz = juz awal sesi. Semuanya dihitung QuranCalculator, bukan diketik pengguna.
     */
    suspend fun addTilawahSession(jenisSesi: String, range: TilawahRange, tanggal: String): Boolean {
        if (jenisSesi !in ResearchSchema.DETAIL_PER_JENIS.getValue(ResearchSchema.Jenis.TILAWAH)) return false
        if (range.jumlahHalaman !in ResearchSchema.TILAWAH_HALAMAN ||
            range.jumlahAyat !in ResearchSchema.TILAWAH_AYAT ||
            range.juzAwal !in ResearchSchema.JUZ
        ) return false
        recordDikerjakan(
            SlotRef(IbadahSlot(ResearchSchema.Jenis.TILAWAH, jenisSesi, null), UUID.randomUUID().toString()),
            tanggal,
            jumlah = range.jumlahHalaman,
            jumlahAyat = range.jumlahAyat,
            juz = range.juzAwal
        )
        return true
    }

    private val jadwalTersimpan by lazy { com.islami.Aha.data.jadwal.JadwalSholatTersimpan(sharedPreferences) }

    /**
     * (selisih menit dari adzan, jadwal_tidak_tersedia). Jadwal = jadwal TANGGAL IBADAH: tersimpan
     * (kalender API) atau hitungan lokal dari lokasi terakhir (A3). Tidak ada lokasi sama sekali =
     * selisih null dengan penanda jadwal_tidak_tersedia = true. Slot tanpa acuan adzan (dzikir bada
     * sholat, sebelum tidur, bebas) = (null, false): bukan karena jadwalnya tidak ada.
     */
    private fun hitungSelisihAdzan(slot: IbadahSlot, tanggal: String, jamMs: Long): Pair<Int?, Boolean> {
        val waktu = ResearchTime.waktuAcuanAdzan(slot.jenisIbadah, slot.namaDetail) ?: return null to false
        val hari = runCatching { java.time.LocalDate.parse(tanggal) }.getOrNull() ?: return null to false
        val jadwal = runCatching { jadwalTersimpan.untukTanggal(hari) }.getOrNull() ?: return null to true
        return ResearchTime.selisihMenitDariAdzan(
            jamPencatatanMs = jamMs,
            tanggalIbadah = tanggal,
            adzanHHmm = jadwal.jadwal.waktu(waktu),
            zonaJadwal = jadwal.zona
        ) to false
    }

    /** Iqro (dan metode sejenis): posisi terakhir, satu baris per hari yang menimpa. */
    suspend fun saveIqro(jilid: Int, halaman: Int, tanggal: String): Boolean {
        if (jilid !in ResearchSchema.IQRO_JILID || halaman !in ResearchSchema.IQRO_HALAMAN) return false
        recordDikerjakan(SlotRef(IQRO_SLOT, null), tanggal, jumlah = halaman, jilid = jilid)
        tilawahState.setPenandaIqro(jilid, halaman)
        return true
    }

    // ---------- pemulihan dari cloud ----------

    /**
     * Isi ulang tabel lokal dari koleksi `logs` milik akun ini (setelah install ulang /
     * login di HP lain), supaya riwayat dzikir & tilawah tetap tampil di heatmap.
     * Hanya cache tampilan: baris ditandai terkirim dan tidak pernah membuat log baru.
     * Dijalankan sekali per akun per instalasi untuk menghemat kuota baca Firestore.
     */
    suspend fun restoreFromCloudIfNeeded(): CloudSyncStatus {
        val uid = currentUid() ?: return CloudSyncStatus.success()
        if (sharedPreferences.getBoolean(KEY_RESTORED_PREFIX + uid, false)) return CloudSyncStatus.success()
        val col = firestore?.collection(ResearchSchema.COLLECTION_LOGS) ?: return CloudSyncStatus.success()
        return runCatching {
            val snapshot = withTimeout(RESTORE_TIMEOUT_MS) {
                col.whereEqualTo(ResearchSchema.Log.USER_ID, uid).get().await()
            }
            val prefix = "${uid}_"
            val rows = snapshot.documents.mapNotNull { doc ->
                if (!doc.id.startsWith(prefix)) return@mapNotNull null
                ResearchLogEntity(
                    slotKey = doc.id.removePrefix(prefix),
                    tanggal = doc.getString(ResearchSchema.Log.TANGGAL) ?: return@mapNotNull null,
                    jenisIbadah = doc.getString(ResearchSchema.Log.JENIS_IBADAH) ?: return@mapNotNull null,
                    namaDetail = doc.getString(ResearchSchema.Log.NAMA_DETAIL),
                    namaDetailAsli = doc.getString(ResearchSchema.Log.NAMA_DETAIL_ASLI),
                    status = doc.getString(ResearchSchema.Log.STATUS) ?: return@mapNotNull null,
                    jumlah = doc.getLong(ResearchSchema.Log.JUMLAH)?.toInt(),
                    jilid = doc.getLong(ResearchSchema.Log.JILID)?.toInt(),
                    jamPencatatan = doc.getTimestamp(ResearchSchema.Log.JAM_PENCATATAN)?.toDate()?.time,
                    sumberPencatatan = doc.getString(ResearchSchema.Log.SUMBER_PENCATATAN),
                    ownerUid = uid,
                    isSynced = true,
                    updatedAt = 0L,
                    jumlahAyat = doc.getLong(ResearchSchema.Log.JUMLAH_AYAT)?.toInt(),
                    juz = doc.getLong(ResearchSchema.Log.JUZ)?.toInt(),
                    offsetWaktu = doc.getString(ResearchSchema.Log.OFFSET_WAKTU) ?: return@mapNotNull null,
                    selisihMenitDariAdzan = doc.getLong(ResearchSchema.Log.SELISIH_MENIT_DARI_ADZAN)?.toInt(),
                    jadwalTidakTersedia = doc.getBoolean(ResearchSchema.Log.JADWAL_TIDAK_TERSEDIA)?.takeIf { it },
                    modePencatatan = doc.getString(ResearchSchema.Log.MODE_PENCATATAN),
                    waktuDzikir = doc.getString(ResearchSchema.Log.WAKTU_DZIKIR),
                    targetHitungan = doc.getLong(ResearchSchema.Log.TARGET_HITUNGAN)?.toInt(),
                    durasiDetik = doc.getLong(ResearchSchema.Log.DURASI_DETIK)?.toInt(),
                    keteranganWaktu = doc.getString(ResearchSchema.Log.KETERANGAN_WAKTU),
                    alasanTertinggal = doc.getString(ResearchSchema.Log.ALASAN_TERTINGGAL),
                    caraSholat = doc.getString(ResearchSchema.Log.CARA_SHOLAT),
                    terkaitSholat = doc.getString(ResearchSchema.Log.TERKAIT_SHOLAT),
                    kasusBatasCuti = doc.getString(ResearchSchema.Log.KASUS_BATAS_CUTI),
                    jamAdzan = doc.getTimestamp(ResearchSchema.Log.JAM_ADZAN)?.toDate()?.time
                )
            }
            researchLogDao.insertIgnore(rows)
            sharedPreferences.edit().putBoolean(KEY_RESTORED_PREFIX + uid, true).apply()
            CloudSyncStatus.success(rows.size)
        }.getOrElse { error ->
            failure(0, retry = error.isRetryable(), error)
        }
    }

    fun scheduleUpload() {
        runCatching {
            val request = OneTimeWorkRequestBuilder<SyncResearchLogsWorker>()
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                )
                .build()
            // APPEND_OR_REPLACE: perubahan yang masuk saat worker berjalan tetap dapat giliran.
            WorkManager.getInstance(context)
                .enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }.onFailure { runCatching { com.islami.Aha.util.logCrashlyticsSafe(it) } }
    }

    /** Unggah hapusan & baris tertunda milik akun yang sedang login. */
    suspend fun syncPending(): CloudSyncStatus {
        val uid = currentUid() ?: return CloudSyncStatus.success()
        // Tanpa persetujuan penelitian tidak ada yang diunggah (hapusan tetap boleh dikirim).
        // Akun Firebase (Google/email/anonim, lihat ANONIM_BOLEH_IKUT) dan hanya umur >= 18.
        val bolehUnggah = researchConsent() == true && akunBolehIkutPenelitian() && umurBolehIkutPenelitian()
        val col = firestore?.collection(ResearchSchema.COLLECTION_LOGS) ?: return CloudSyncStatus.success()
        var changed = 0
        var firstIssue: CloudSyncStatus? = null

        val pendingDeletes = deletedSyncDao.getAllDeletedRecords().filter { it.recordType == RECORD_TYPE }
        for (record in pendingDeletes) {
            val result = runCatching {
                withTimeout(WRITE_TIMEOUT_MS) {
                    col.document(ResearchSchema.logId(uid, record.recordId)).delete().await()
                }
            }
            val error = result.exceptionOrNull()
            when {
                error == null -> { deletedSyncDao.deleteRecordById(record.id); changed++ }
                // Dokumen tidak ada / bukan milik akun ini: tidak ada yang perlu dihapus.
                error.isPermissionDenied() -> deletedSyncDao.deleteRecordById(record.id)
                error.isRetryable() -> return failure(changed, retry = true, error)
                else -> firstIssue = firstIssue ?: failure(changed, retry = false, error)
            }
        }

        if (!bolehUnggah && penarikanTertunda() == uid) {
            runCatching { catatPenarikan(uid) }.onFailure { error ->
                if (error.isRetryable()) return failure(changed, retry = true, error)
                firstIssue = firstIssue ?: failure(changed, retry = false, error)
            }
        }

        // Log hanya diunggah bila profil penelitian (users/{uid} dengan disetujui_pada) sudah ada di
        // server: tanpa itu responden tidak masuk dataset, dan aturan Firestore pun menolak lognya.
        // Profil belum bisa dibuat (mis. jenis kelamin belum diisi) = log menunggu di HP.
        var profilSiap = false
        if (bolehUnggah) {
            runCatching { profilSiap = syncProfilPenelitian(uid) }.onFailure { error ->
                if (error.isRetryable()) return failure(changed, retry = true, error)
                firstIssue = firstIssue ?: failure(changed, retry = false, error)
            }
        }

        if (bolehUnggah && profilSiap) {
            runCatching { syncPeriodeCuti(uid) }.onFailure { error ->
                if (error.isRetryable()) return failure(changed, retry = true, error)
                firstIssue = firstIssue ?: failure(changed, retry = false, error)
            }
        }

        val pendingUploads = if (bolehUnggah && profilSiap) researchLogDao.getPendingUploads(uid) else emptyList()
        for (row in pendingUploads) {
            val result = runCatching {
                withTimeout(WRITE_TIMEOUT_MS) {
                    col.document(ResearchSchema.logId(uid, row.slotKey)).set(row.toFirestore(uid)).await()
                }
            }
            val error = result.exceptionOrNull()
            when {
                error == null -> { researchLogDao.markSynced(row.slotKey, row.updatedAt, uid); changed++ }
                error.isRetryable() -> return failure(changed, retry = true, error)
                // Ditolak rules (bentuk data salah): lanjut ke baris lain, jangan blokir antrean.
                else -> firstIssue = firstIssue ?: failure(changed, retry = false, error)
            }
        }
        return firstIssue?.copy(changedCount = changed) ?: CloudSyncStatus.success(changed)
    }

    /**
     * Sebelum logout: coba unggah atas nama akun yang masih login, lalu kosongkan
     * antrean lokal. Gagal karena offline = log hilang; lebih baik daripada
     * terunggah atas nama akun berikutnya.
     */
    suspend fun flushAndClear() {
        runCatching { withTimeoutOrNull(FLUSH_TIMEOUT_MS) { syncPending() } }
        clearLocal()
    }

    suspend fun clearLocal() {
        // Keputusan penelitian milik orang yang login; akun berikutnya ditanya ulang.
        sharedPreferences.edit().remove(KEY_RESEARCH_CONSENT).remove(KEY_RESEARCH_NOTICE_ACK).apply()
        researchLogDao.deleteAll()
        deletedSyncDao.deleteByType(RECORD_TYPE)
        clearRestoreFlags()
        tilawahState.clearLocal()
        dzikirHabitDao.deleteAll()
        periodeCuti.bersihkan()
        domisili.hapus()
        sharedPreferences.edit().remove(KEY_MODE_CUTI_PER_JAM_SEJAK).apply()
    }

    private fun clearRestoreFlags() {
        val editor = sharedPreferences.edit()
        sharedPreferences.all.keys
            .filter { it.startsWith(KEY_RESTORED_PREFIX) || it.startsWith(KEY_PROFIL_TERKIRIM_PREFIX) }
            .forEach { editor.remove(it) }
        editor.apply()
    }

    /** Akun berganti tanpa lewat logout: buang baris milik akun lain. */
    /**
     * Akun anonim baru dibuat: catatan tamu sebelumnya (tanpa pemilik) menjadi miliknya. Kalau
     * kelak tamu itu masuk ke akun lain, catatan ini tidak ikut terkirim atas nama akun itu.
     */
    suspend fun klaimCatatanTamu(uid: String) = researchLogDao.klaimTanpaPemilik(uid)

    suspend fun clearRowsNotOwnedBy(uid: String) {
        researchLogDao.deleteNotOwnedBy(uid)
        deletedSyncDao.deleteByType(RECORD_TYPE)
        clearRestoreFlags()
        tilawahState.clearLocal()
        dzikirHabitDao.deleteNotOwnedBy(uid)
    }

    /**
     * Isi profil penelitian `users/{uid}` dari pilihan onboarding, atau null bila profil ibadah
     * belum diatur (jenis_kelamin wajib di skema). Rentang umur kode lama dikirim null.
     */
    internal fun isiProfilPenelitian(): Map<String, Any?>? {
        val jenisKelamin = when (UserPreferencesManager.gender.value) {
            GenderProfile.MALE -> ResearchSchema.Profil.LAKI_LAKI
            GenderProfile.FEMALE -> ResearchSchema.Profil.PEREMPUAN
            GenderProfile.UNSPECIFIED -> return null
        }
        val umur = UserPreferencesManager.umur.value
        val d = domisili.baca()
        return buildMap {
            put(ResearchSchema.Profil.JENIS_KELAMIN, jenisKelamin)
            // 1.3.0: rentang_umur tidak lagi dikirim (umur angka menggantikannya). Rentang lama di server
            // dihapus setelah umur terisi (syncProfilPenelitian / bersihkanFieldLama).
            if (umur != null) put(ResearchSchema.Profil.UMUR, umur.toLong())
            put(ResearchSchema.Profil.STATUS_AKTIVITAS, UserPreferencesManager.statusAktivitas.value?.code)
            put(ResearchSchema.Profil.PILIHAN_AWAL, ResearchSchema.Profil.normalisasiPilihanAwal(UserPreferencesManager.pilihanAwal.value))
            // Domisili hanya bila ada (null tidak dikirim supaya isian di server tidak terhapus).
            if (d != null) {
                put(ResearchSchema.Profil.DOMISILI_KABKOTA, d.kabkota?.take(ResearchSchema.Profil.NAMA_WILAYAH_MAKS))
                put(ResearchSchema.Profil.PROVINSI, d.provinsi?.take(ResearchSchema.Profil.NAMA_WILAYAH_MAKS))
                put(ResearchSchema.Profil.NEGARA, d.negara?.take(ResearchSchema.Profil.NAMA_WILAYAH_MAKS))
                put(ResearchSchema.Profil.SUMBER_DOMISILI, d.sumber)
            }
            put(ResearchSchema.Profil.IZIN_LOKASI, com.islami.Aha.util.LocationHelper.hasLocationPermission(context))
            put(ResearchSchema.Profil.IZIN_NOTIFIKASI, izinNotifikasi())
            statusLogin()?.let { put(ResearchSchema.Profil.STATUS_LOGIN, it) }
            put(ResearchSchema.Profil.JENIS_BUILD, ResearchSchema.Profil.jenisBuild(com.islami.Aha.BuildConfig.DEBUG))
        }
    }

    private fun izinNotifikasi(): Boolean =
        runCatching { androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled() }.getOrDefault(false)

    /** Jenis akun saat ini (google / email / anonim), null bila belum ada akun Firebase. */
    fun statusLogin(): String? {
        val user = auth?.currentUser ?: return null
        return ResearchSchema.Profil.statusLogin(user.isAnonymous, user.providerData.map { it.providerId })
    }

    /**
     * Ikut penelitian: akun Google/email, dan sejak 1.3.2 juga akun anonim ([ANONIM_BOLEH_IKUT]). Tanpa akun
     * Firebase sama sekali (statusLogin null) tidak bisa mengunggah. Profil build debug tetap bertanda
     * jenis_build = debug dan dibuang skrip ekspor.
     */
    fun akunBolehIkutPenelitian(): Boolean = akunBoleh(statusLogin(), ANONIM_BOLEH_IKUT)

    /** Paket 3: umur >= 18 (pengguna lama tanpa umur: dari rentangnya). */
    fun umurBolehIkutPenelitian(): Boolean =
        ResearchSchema.Profil.bolehIkutPenelitian(UserPreferencesManager.umur.value, UserPreferencesManager.ageRange.value?.code)

    // ---------- Paket 3: domisili ----------

    val domisili by lazy { com.islami.Aha.data.domisili.DomisiliStore(sharedPreferences) }

    /**
     * Domisili dari lokasi terakhir HP (yang sudah dipakai untuk jadwal sholat), di-reverse-geocode di HP
     * menjadi kab/kota, provinsi, negara. Koordinat tidak disimpan dan tidak dikirim. Hanya untuk peserta
     * penelitian, hanya bila izin lokasi ada, dan paling sering seminggu sekali (kecuali [paksa]).
     * @return true bila domisili berubah.
     */
    suspend fun perbaruiDomisiliGps(nowMs: Long = System.currentTimeMillis(), paksa: Boolean = false): Boolean {
        if (researchConsent() != true) return false
        if (!com.islami.Aha.util.LocationHelper.hasLocationPermission(context)) return isiNegaraDariJaringan(nowMs)
        if (!paksa && !domisili.perluPerbaruiGps(nowMs)) return false
        val baru = domisiliDariLokasi(nowMs) ?: return false
        val lama = domisili.baca()
        domisili.simpan(baru)
        val berubah = lama?.copy(diperbaruiMs = 0) != baru.copy(diperbaruiMs = 0)
        if (berubah) scheduleUpload()
        return berubah
    }

    /**
     * Domisili dari lokasi terakhir HP (reverse geocoding di HP), TANPA menyimpannya. null bila izin lokasi
     * tidak ada, lokasi belum terbaca, atau geocoder tidak mengenali tempatnya. Dipakai juga oleh layar
     * konfirmasi domisili di alur Ikut penelitian (sebelum persetujuan; disimpan hanya bila setuju).
     */
    suspend fun domisiliDariLokasi(nowMs: Long = System.currentTimeMillis()): com.islami.Aha.data.domisili.Domisili? {
        if (!com.islami.Aha.util.LocationHelper.hasLocationPermission(context)) return null
        val lokasi = com.islami.Aha.util.LocationHelper.getCachedLocationQuick(context) ?: return null
        if (!android.location.Geocoder.isPresent()) return null
        val alamat = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                @Suppress("DEPRECATION")
                android.location.Geocoder(context, java.util.Locale.forLanguageTag("id-ID"))
                    .getFromLocation(lokasi.latitude, lokasi.longitude, 1)?.firstOrNull()
            }.getOrNull()
        } ?: return null
        return com.islami.Aha.data.domisili.DomisiliAlamat.dariAlamat(
            alamat.subAdminArea, alamat.locality, alamat.adminArea, alamat.countryName, nowMs
        )
    }

    /** Domisili GPS yang sudah dikonfirmasi pengguna (alur Ikut penelitian: "Benar"). */
    fun simpanDomisiliGps(d: com.islami.Aha.data.domisili.Domisili) {
        domisili.simpan(d.copy(sumber = ResearchSchema.Profil.SUMBER_GPS))
        scheduleUpload()
    }

    /**
     * Izin lokasi ditolak dan belum ada domisili: negara dari SIM / jaringan seluler HP, tanpa bertanya
     * (kab/kota & provinsi kosong). Pilihan manual tidak pernah ditimpa. @return true bila berubah.
     */
    internal fun isiNegaraDariJaringan(nowMs: Long, kodeNegara: String? = kodeNegaraHp()): Boolean {
        val lama = domisili.baca()
        if (lama != null && lama.sumber != ResearchSchema.Profil.SUMBER_JARINGAN) return false
        val baru = com.islami.Aha.data.domisili.DomisiliAlamat.dariKodeNegara(kodeNegara, nowMs) ?: return false
        if (lama?.negara == baru.negara) return false
        domisili.simpan(baru)
        scheduleUpload()
        return true
    }

    private fun kodeNegaraHp(): String? = runCatching {
        val tm = context.getSystemService(android.telephony.TelephonyManager::class.java)
        tm?.simCountryIso?.takeIf { it.isNotBlank() } ?: tm?.networkCountryIso?.takeIf { it.isNotBlank() }
    }.getOrNull()

    /** Pilihan manual (Privasi & Data): provinsi lalu kab/kota dari daftar wilayah Indonesia. */
    fun simpanDomisiliManual(provinsi: String, kabkota: String, nowMs: Long = System.currentTimeMillis()) {
        domisili.simpan(
            com.islami.Aha.data.domisili.Domisili(
                kabkota = kabkota, provinsi = provinsi, negara = com.islami.Aha.data.domisili.WilayahIndonesia.NEGARA,
                sumber = ResearchSchema.Profil.SUMBER_MANUAL, diperbaruiMs = nowMs
            )
        )
        // A3.3: tanpa izin lokasi, atau belum pernah ada lokasi (mis. layanan lokasi HP mati), jadwal sholat
        // memakai titik pusat kab/kota pilihan (hanya di HP). Lokasi GPS berikutnya menggantikannya.
        if (!com.islami.Aha.util.LocationHelper.hasLocationPermission(context) || jadwalTersimpan.lokasiTerakhir() == null) {
            com.islami.Aha.data.domisili.WilayahIndonesia.muat(context).titik(provinsi, kabkota)
                ?.let { jadwalTersimpan.catatLokasi(it.lat, it.lon) }
        }
        scheduleUpload()
    }

    /**
     * Kirim profil penelitian bila isinya berubah sejak pengiriman terakhir. Dokumen baru
     * mendapat tanggal_mulai = waktu server; dokumen lama hanya diperbarui (tanggal_mulai tetap).
     * Isian yang kosong di HP (mis. setelah instal ulang lalu login) lebih dulu dipulihkan dari
     * server, supaya jawaban lama tidak tertimpa null.
     * @return true bila profil penelitian ada di server (baru dikirim atau sudah terkirim sebelumnya).
     */
    private suspend fun syncProfilPenelitian(uid: String): Boolean {
        val kunci = KEY_PROFIL_TERKIRIM_PREFIX + uid
        val awal = isiProfilPenelitian() ?: return false
        // Merek HP untuk mengukur keandalan notifikasi per merek; ikut sidik supaya profil yang
        // sudah terkirim sebelum field ini ada dikirim ulang sekali.
        val manufaktur = manufakturPerangkat()
        val dibatalkan = jumlahDibatalkan()
        if (sharedPreferences.getString(kunci, null) == sidikProfil(awal, manufaktur, dibatalkan)) return true
        val db = firestore ?: return false
        val ref = db.collection(ResearchSchema.COLLECTION_USERS).document(uid)
        val sidik = withTimeout(WRITE_TIMEOUT_MS) {
            val snap = ref.get(Source.SERVER).await()
            if (snap.exists()) pulihkanProfilKosong(snap)
            val isi = isiProfilPenelitian() ?: return@withTimeout null
            val tulis = buildMap<String, Any?> {
                // Kunci profil wajib ada walau bernilai null (rules: hasAll).
                putAll(isi)
                // manufaktur null tidak dikirim (rules: string 1-64 bila ada).
                if (manufaktur != null) put(ResearchSchema.Profil.MANUFAKTUR, manufaktur)
                // A2: penghitung pembatalan centang sholat wajib (indikator kualitas data, bukan fitur).
                put(ResearchSchema.Profil.JUMLAH_DIBATALKAN, dibatalkan.toLong())
                // 1.3.0: kode responden tidak lagi dikirim; rentang_umur lama dihapus begitu umur terisi.
                fieldLamaUntukDihapus(
                    snap.data?.keys.orEmpty(), hapusKode = true,
                    hapusRentang = isi.containsKey(ResearchSchema.Profil.UMUR)
                ).forEach { put(it, FieldValue.delete()) }
                // tanggal_mulai & disetujui_pada hanya diisi sekali (waktu server). Profil lama yang
                // dibuat sebelum disetujui_pada ada mendapatkannya di pengiriman berikutnya.
                if (!snap.contains(ResearchSchema.Profil.TANGGAL_MULAI)) put(ResearchSchema.Profil.TANGGAL_MULAI, FieldValue.serverTimestamp())
                if (!snap.contains(ResearchSchema.Profil.DISETUJUI_PADA)) put(ResearchSchema.Profil.DISETUJUI_PADA, FieldValue.serverTimestamp())
                // Profil hanya dikirim saat setuju: tanda penarikan sebelumnya dibatalkan. Selalu
                // dikirim (bukan hanya bila snap memuatnya): penarikan yang masih antre offline
                // sampai lebih dulu di server, lalu dihapus oleh tulisan ini (urutan tulisan dijaga SDK).
                put(ResearchSchema.Profil.DITARIK_PADA, FieldValue.delete())
            }
            ref.set(tulis, SetOptions.merge()).await()
            sidikProfil(isi, manufaktur, dibatalkan)
        } ?: return false
        sharedPreferences.edit().putString(kunci, sidik).apply()
        return true
    }

    /**
     * Tulis `ditarik_pada` (waktu server) di users/{uid}. Dokumen belum ada (tidak pernah ikut,
     * atau sudah dihapus) = tidak ada data penelitian yang perlu ditandai: selesai.
     */
    private suspend fun catatPenarikan(uid: String) {
        val db = firestore ?: return
        val ref = db.collection(ResearchSchema.COLLECTION_USERS).document(uid)
        try {
            withTimeout(WRITE_TIMEOUT_MS) {
                ref.update(ResearchSchema.Profil.DITARIK_PADA, FieldValue.serverTimestamp()).await()
            }
        } catch (e: FirebaseFirestoreException) {
            // Dokumen yang tidak ada bisa dilaporkan NOT_FOUND atau PERMISSION_DENIED (rules dinilai
            // sebagai create). Pastikan dari server bahwa memang tidak ada; selain itu = gagal sungguhan.
            if (e.code != FirebaseFirestoreException.Code.NOT_FOUND &&
                e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) throw e
            val ada = withTimeout(WRITE_TIMEOUT_MS) { ref.get(Source.SERVER).await().exists() }
            if (ada) throw e
        }
        // Hanya dibersihkan bila belum berubah (mis. pengguna sudah setuju lagi sementara itu).
        if (penarikanTertunda() == uid) sharedPreferences.edit().remove(KEY_PENARIKAN_TERTUNDA).apply()
    }

    /** "v2": format 1.3.0 (tanpa kode responden); profil yang sudah terkirim dikirim ulang sekali. */
    private fun sidikProfil(isi: Map<String, Any?>, manufaktur: String?, dibatalkan: Int): String =
        (listOf<Any?>("v2") + isi.values + manufaktur + dibatalkan).joinToString("|")

    /** Build.MANUFACTURER apa adanya (dipangkas, maks 64 huruf), null bila kosong. */
    private fun manufakturPerangkat(): String? =
        android.os.Build.MANUFACTURER?.trim()?.take(64)?.takeIf { it.isNotEmpty() }

    /**
     * Saat login: pulihkan usia/kesibukan/pilihan awal dari profil penelitian di server, supaya
     * pengguna yang pernah mengisi tidak ditanya ulang. Gagal (offline) = diam saja; worker
     * unggah tetap memulihkan sebelum menulis.
     */
    suspend fun pulihkanProfilDariServer() {
        val uid = currentUid() ?: return
        val db = firestore ?: return
        runCatching {
            val snap = withTimeout(WRITE_TIMEOUT_MS) {
                db.collection(ResearchSchema.COLLECTION_USERS).document(uid).get(Source.SERVER).await()
            }
            if (snap.exists()) pulihkanProfilKosong(snap)
        }
    }

    private fun pulihkanProfilKosong(snap: com.google.firebase.firestore.DocumentSnapshot) {
        pulihkanProfilKosong(
            rentangUmur = snap.getString(ResearchSchema.Profil.RENTANG_UMUR),
            statusAktivitas = snap.getString(ResearchSchema.Profil.STATUS_AKTIVITAS),
            pilihanAwal = (snap.get(ResearchSchema.Profil.PILIHAN_AWAL) as? List<*>)?.filterIsInstance<String>(),
            umur = snap.getLong(ResearchSchema.Profil.UMUR)?.toInt(),
            domisiliServer = snap.getString(ResearchSchema.Profil.SUMBER_DOMISILI)
                ?.takeIf { it in ResearchSchema.Profil.SUMBER_DOMISILI_VALUES }
                ?.let { sumber ->
                    com.islami.Aha.data.domisili.Domisili(
                        kabkota = snap.getString(ResearchSchema.Profil.DOMISILI_KABKOTA),
                        provinsi = snap.getString(ResearchSchema.Profil.PROVINSI),
                        negara = snap.getString(ResearchSchema.Profil.NEGARA),
                        sumber = sumber,
                        // Waktu tidak dikirim ke server: GPS dianggap perlu diperbarui.
                        diperbaruiMs = 0L
                    )
                }
        )
    }

    /** Isi pilihan lokal yang masih kosong dengan nilai dari server; nilai lokal yang ada menang. */
    internal fun pulihkanProfilKosong(
        rentangUmur: String?,
        statusAktivitas: String?,
        pilihanAwal: List<String>?,
        umur: Int? = null,
        domisiliServer: com.islami.Aha.data.domisili.Domisili? = null
    ) {
        if (UserPreferencesManager.umur.value == null && umur != null && umur in ResearchSchema.Profil.UMUR_MIN..ResearchSchema.Profil.UMUR_MAKS) {
            UserPreferencesManager.setUmur(umur, UserPreferencesManager.guardianOk.value)
        }
        if (domisili.baca() == null && domisiliServer != null) domisili.simpan(domisiliServer)
        if (UserPreferencesManager.ageRange.value == null) {
            com.islami.Aha.util.AgeRange.fromCode(rentangUmur)?.let {
                UserPreferencesManager.setAgeRange(it, UserPreferencesManager.guardianOk.value)
            }
        }
        if (UserPreferencesManager.statusAktivitas.value == null) {
            com.islami.Aha.util.StatusAktivitas.fromCode(statusAktivitas)?.let { UserPreferencesManager.setStatusAktivitas(it) }
        }
        if (UserPreferencesManager.pilihanAwal.value == null && pilihanAwal != null) {
            UserPreferencesManager.setPilihanAwal(pilihanAwal.toSet())
        }
    }

    private fun slotKeyOrNull(ref: SlotRef, tanggal: String): String? =
        // Pengaman: "jumat" di tanggal selain Jumat tidak pernah ditulis (server pasti menolaknya).
        if (ref.slot.namaDetail == ResearchSchema.Detail.JUMAT && !SholatJumat.hariJumat(tanggal)) null
        else runCatching {
            ResearchSchema.slotKey(tanggal, ref.slot.jenisIbadah, ref.slot.namaDetail, ref.localId)
        }.onFailure { runCatching { com.islami.Aha.util.logCrashlyticsSafe(it) } }.getOrNull()

    private fun ResearchLogEntity.toFirestore(uid: String): Map<String, Any?> = buildMap {
        putAll(toFirestoreWajib(uid))
        // Opsional (rules: hasOnly, bukan hasAll): hanya dikirim bila benar, supaya dokumen
        // dari versi lama dan baris biasa tidak berubah bentuk.
        if (jadwalTidakTersedia == true) put(ResearchSchema.Log.JADWAL_TIDAK_TERSEDIA, true)
        // Paket 1: sama, hanya bila terisi.
        keteranganWaktu?.let { put(ResearchSchema.Log.KETERANGAN_WAKTU, it) }
        alasanTertinggal?.let { put(ResearchSchema.Log.ALASAN_TERTINGGAL, it) }
        caraSholat?.let { put(ResearchSchema.Log.CARA_SHOLAT, it) }
        terkaitSholat?.let { put(ResearchSchema.Log.TERKAIT_SHOLAT, it) }
        // Paket 2.
        kasusBatasCuti?.let { put(ResearchSchema.Log.KASUS_BATAS_CUTI, it) }
        jamAdzan?.let { put(ResearchSchema.Log.JAM_ADZAN, Timestamp(Date(it))) }
    }

    private fun ResearchLogEntity.toFirestoreWajib(uid: String): Map<String, Any?> = mapOf(
        ResearchSchema.Log.USER_ID to uid,
        ResearchSchema.Log.TANGGAL to tanggal,
        ResearchSchema.Log.JENIS_IBADAH to jenisIbadah,
        ResearchSchema.Log.NAMA_DETAIL to namaDetail,
        ResearchSchema.Log.NAMA_DETAIL_ASLI to namaDetailAsli,
        ResearchSchema.Log.STATUS to status,
        ResearchSchema.Log.JUMLAH to jumlah?.toLong(),
        ResearchSchema.Log.JILID to jilid?.toLong(),
        ResearchSchema.Log.JAM_PENCATATAN to jamPencatatan?.let { Timestamp(Date(it)) },
        ResearchSchema.Log.SUMBER_PENCATATAN to sumberPencatatan,
        ResearchSchema.Log.JUMLAH_AYAT to jumlahAyat?.toLong(),
        ResearchSchema.Log.JUZ to juz?.toLong(),
        ResearchSchema.Log.OFFSET_WAKTU to offsetWaktu,
        ResearchSchema.Log.SELISIH_MENIT_DARI_ADZAN to selisihMenitDariAdzan?.toLong(),
        ResearchSchema.Log.MODE_PENCATATAN to modePencatatan,
        ResearchSchema.Log.WAKTU_DZIKIR to waktuDzikir,
        ResearchSchema.Log.TARGET_HITUNGAN to targetHitungan?.toLong(),
        ResearchSchema.Log.DURASI_DETIK to durasiDetik?.toLong()
    )

    private fun failure(changed: Int, retry: Boolean, error: Throwable): CloudSyncStatus {
        runCatching { com.islami.Aha.util.logCrashlyticsSafe(error) }
        return CloudSyncStatus.failure(UPLOAD_FAILED_NOTICE, shouldRetry = retry, changedCount = changed)
    }

    private fun Throwable.isPermissionDenied(): Boolean =
        this is FirebaseFirestoreException && code == FirebaseFirestoreException.Code.PERMISSION_DENIED

    private fun Throwable.isRetryable(): Boolean =
        this is TimeoutCancellationException ||
            this is java.io.IOException ||
            (this is FirebaseFirestoreException && code in setOf(
                FirebaseFirestoreException.Code.UNAVAILABLE,
                FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
                FirebaseFirestoreException.Code.UNAUTHENTICATED,
                FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED,
                FirebaseFirestoreException.Code.ABORTED,
                FirebaseFirestoreException.Code.INTERNAL
            ))
}
