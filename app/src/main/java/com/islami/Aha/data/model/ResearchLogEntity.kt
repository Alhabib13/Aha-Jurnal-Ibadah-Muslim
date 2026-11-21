package com.islami.Aha.data.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Antrean lokal untuk koleksi Firestore `logs` (instrumen penelitian).
 *
 * Sengaja terpisah dari `habit_completion_records`: tabel itu dibaca heatmap & streak
 * yang menghitung setiap baris sebagai "dikerjakan", sehingga baris "tidak"/"udzur"
 * akan merusaknya. Nilai kolom mengikuti ResearchSchema.
 */
@Entity(
    tableName = "research_logs",
    indices = [Index(value = ["tanggal"]), Index(value = ["isSynced"])]
)
data class ResearchLogEntity(
    /** ResearchSchema.slotKey: ID log tanpa uid. */
    @PrimaryKey
    val slotKey: String,
    val tanggal: String,
    val jenisIbadah: String,
    val namaDetail: String?,
    val namaDetailAsli: String?,
    val status: String,
    val jumlah: Int?,
    val jilid: Int?,
    /** Epoch ms dari jam HP; null untuk "udzur" dan "tidak" hasil penyimpulan (Tertinggal mengisinya). */
    val jamPencatatan: Long?,
    val sumberPencatatan: String?,
    /**
     * uid yang login saat baris dibuat; null = tamu. Baris milik uid lain tidak
     * pernah diunggah, sehingga log tidak bisa masuk ke akun yang salah.
     */
    val ownerUid: String?,
    val isSynced: Boolean = false,
    val updatedAt: Long,
    /** Tilawah: jumlah ayat (ukuran halus untuk model); jenis lain null. */
    val jumlahAyat: Int? = null,
    /** Tilawah: juz awal sesi; jenis lain null. */
    val juz: Int? = null,
    /** Zona waktu HP saat baris dibuat, mis. "+07:00". Wajib untuk semua jenis. */
    val offsetWaktu: String,
    /** Menit dari adzan (sholat_wajib & dzikir), dihitung di HP; null bila tak bisa dihitung. */
    val selisihMenitDariAdzan: Int? = null,
    /** Dzikir: "layar" | "centang". Kolom v15. */
    val modePencatatan: String? = null,
    /** Dzikir: bada_sholat | pagi | petang | sebelum_tidur | bebas. Kolom v15. */
    val waktuDzikir: String? = null,
    /** Dzikir: target hitungan pilihan pengguna; null = tanpa target. Kolom v15. */
    val targetHitungan: Int? = null,
    /** Dzikir mode layar: durasi membaca (detik); null pada mode centang. Kolom v15. */
    val durasiDetik: Int? = null,
    /**
     * true = selisih adzan tidak bisa dihitung karena jadwal sholat tidak tersedia sama sekali (A3).
     * null untuk semua baris lain. Kolom v17.
     */
    val jadwalTidakTersedia: Boolean? = null,
    /** Paket 1, kolom v18. Sholat wajib dikerjakan: tepat_waktu / dicatat_terlambat / qadha; null = tidak diketahui. */
    val keteranganWaktu: String? = null,
    /** Paket 1, kolom v18. Sholat wajib "tidak" atau qadha: alasan pilihan pengguna; null = tidak menjawab. */
    val alasanTertinggal: String? = null,
    /** Paket 1, kolom v18. Sholat wajib dikerjakan: sendiri / berjamaah_rumah / berjamaah_masjid. */
    val caraSholat: String? = null,
    /** Paket 1, kolom v18. Dzikir setelah sholat dari kartu sholat: subuh..isya. */
    val terkaitSholat: String? = null,
    /** Paket 2, kolom v19. Sholat wajib udzur: haid_di_tengah_waktu / suci_di_tengah_waktu; null = bukan kasus batas. */
    val kasusBatasCuti: String? = null,
    /**
     * Kolom v20. Udzur sholat wajib dari Mode Cuti: jam masuk waktu (adzan) sholat itu, supaya aturan
     * kasus batas di skrip ekspor tidak perlu memperkirakannya. null untuk baris lain.
     */
    val jamAdzan: Long? = null
)
