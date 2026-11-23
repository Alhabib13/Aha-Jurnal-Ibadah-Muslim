package com.islami.Aha.data.jadwal

import com.islami.Aha.data.research.ResearchSchema
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * SATU sumber aturan "kapan kartu ibadah boleh dicentang" (P1, 23 Nov 2026). Kartu hanya dikunci SEBELUM
 * jendelanya terbuka; sesudah itu boleh dicentang sampai akhir hari ibadahnya. Sholat wajib memakai
 * [JendelaSholat] (alur "centang di luar waktu" tidak berubah). Semua batas = konstanta bernama di bawah,
 * MENUNGGU JAWABAN PAKAR (kyai); ubah di sini saja.
 *
 * Fungsi murni: jam ([nowMs]) dan jadwal disuntik pemanggil, tidak membaca jam sistem.
 * Dipakai UI (Beranda: ikon kunci + "Terbuka pukul HH.MM") DAN lapisan data (repository menolak centang).
 */
object JendelaIbadah {

    /** Dhuha terbuka [MENIT_SETELAH_TERBIT_DHUHA] menit setelah terbit (syuruq). */
    const val MENIT_SETELAH_TERBIT_DHUHA = 15L

    /** Kapan jendela sebuah kartu terbuka. */
    enum class Pembuka {
        /** Sholat wajib: mulai waktu sholatnya ([JendelaSholat.waktuSholat]). */
        WAKTU_SHOLAT_WAJIB,
        /** Adzan Subuh tanggal itu: rawatib, dzikir pagi, semua puasa. */
        ADZAN_SUBUH,
        /** Terbit + [MENIT_SETELAH_TERBIT_DHUHA]: dhuha. */
        DHUHA,
        /** Adzan Ashar: dzikir petang. */
        ADZAN_ASHAR,
        /** Adzan Isya tanggal itu sampai Subuh besok: tahajud, witir, tarawih. Lihat [tanggalPencatatan]. */
        ADZAN_ISYA,
        /** Tidak dikunci waktu; hanya tanggal mendatang yang dikunci. */
        HANYA_TANGGAL_MENDATANG
    }

    /**
     * Aturan per jenis_ibadah / nama_detail. Yang tidak disebut (taubat, istikharah, qadha sholat,
     * sholat/puasa buatan pengguna di luar preset, dzikir selain pagi/petang, tilawah, iqro) =
     * [Pembuka.HANYA_TANGGAL_MENDATANG]. Puasa buatan pengguna (sunnah_lainnya) tetap puasa: Subuh.
     */
    fun pembuka(jenis: String?, detail: String?): Pembuka = when (jenis) {
        ResearchSchema.Jenis.SHOLAT_WAJIB -> Pembuka.WAKTU_SHOLAT_WAJIB
        ResearchSchema.Jenis.PUASA -> Pembuka.ADZAN_SUBUH
        ResearchSchema.Jenis.SHOLAT_SUNNAH -> when (detail) {
            ResearchSchema.Detail.DHUHA -> Pembuka.DHUHA
            ResearchSchema.Detail.RAWATIB -> Pembuka.ADZAN_SUBUH
            ResearchSchema.Detail.TAHAJUD, ResearchSchema.Detail.WITIR, ResearchSchema.Detail.TARAWIH -> Pembuka.ADZAN_ISYA
            else -> Pembuka.HANYA_TANGGAL_MENDATANG
        }
        ResearchSchema.Jenis.DZIKIR -> when (detail) {
            ResearchSchema.Detail.DZIKIR_PAGI -> Pembuka.ADZAN_SUBUH
            ResearchSchema.Detail.DZIKIR_PETANG -> Pembuka.ADZAN_ASHAR
            else -> Pembuka.HANYA_TANGGAL_MENDATANG
        }
        else -> Pembuka.HANYA_TANGGAL_MENDATANG
    }

    sealed class Status {
        object Terbuka : Status()
        /** [bukaMs] = saat jendela terbuka; null = tanggal mendatang (belum bisa dicatat). */
        data class Terkunci(val bukaMs: Long?) : Status()

        val terkunci: Boolean get() = this is Terkunci
    }

    /**
     * Status kartu ([jenis], [detail]) untuk [tanggal] ibadah di [nowMs]. [jadwal] = jadwal tanggal itu
     * (null = tidak tersedia: hanya tanggal mendatang yang dikunci, A3.5), [besok] = jadwal hari berikutnya.
     */
    fun status(
        jenis: String?,
        detail: String?,
        tanggal: LocalDate,
        nowMs: Long,
        zona: ZoneId,
        jadwal: JadwalHari?,
        besok: JadwalHari? = null
    ): Status {
        val hariIni = Instant.ofEpochMilli(nowMs).atZone(zona).toLocalDate()
        if (tanggal.isAfter(hariIni)) return Status.Terkunci(null)
        val buka = bukaMs(pembuka(jenis, detail), detail, tanggal, zona, jadwal, besok) ?: return Status.Terbuka
        return if (nowMs < buka) Status.Terkunci(buka) else Status.Terbuka
    }

    /** Saat jendela terbuka (epoch ms), null bila tidak dikunci waktu atau jadwal tidak terbaca. */
    fun bukaMs(
        pembuka: Pembuka,
        detail: String?,
        tanggal: LocalDate,
        zona: ZoneId,
        jadwal: JadwalHari?,
        besok: JadwalHari? = null
    ): Long? {
        if (jadwal == null) return null
        return when (pembuka) {
            Pembuka.WAKTU_SHOLAT_WAJIB -> JendelaSholat.waktuSholat(detail, tanggal, jadwal, zona, besok)?.mulaiMs
            Pembuka.ADZAN_SUBUH -> ms(tanggal, jadwal.subuh, zona)
            Pembuka.DHUHA -> ms(tanggal, jadwal.terbit, zona)?.plus(MENIT_SETELAH_TERBIT_DHUHA * 60_000)
            Pembuka.ADZAN_ASHAR -> ms(tanggal, jadwal.ashar, zona)
            Pembuka.ADZAN_ISYA -> ms(tanggal, jadwal.isya, zona)
            Pembuka.HANYA_TANGGAL_MENDATANG -> null
        }
    }

    /**
     * Tanggal ibadah untuk centang [jenis]/[detail] pada [nowMs]. Tahajud & witir antara 00.00 dan adzan
     * Subuh ikut MALAM SEBELUMNYA (seperti Isya: jendela Isya tanggal D berlaku sampai Subuh D+1); selain
     * itu = tanggal kalender. [jadwalHariIni] = jadwal tanggal kalender [nowMs] (null: tanggal kalender).
     */
    fun tanggalPencatatan(jenis: String?, detail: String?, nowMs: Long, zona: ZoneId, jadwalHariIni: JadwalHari?): LocalDate {
        val hariIni = Instant.ofEpochMilli(nowMs).atZone(zona).toLocalDate()
        if (pembuka(jenis, detail) != Pembuka.ADZAN_ISYA) return hariIni
        val subuh = jadwalHariIni?.let { ms(hariIni, it.subuh, zona) } ?: return hariIni
        return if (nowMs < subuh) hariIni.minusDays(1) else hariIni
    }

    /** "HH.MM" untuk teks "Terbuka pukul HH.MM". */
    fun jamTampil(ms: Long, zona: ZoneId): String {
        val t = Instant.ofEpochMilli(ms).atZone(zona).toLocalTime()
        return "%02d.%02d".format(t.hour, t.minute)
    }

    private fun ms(hari: LocalDate, hhmm: String?, zona: ZoneId): Long? =
        hhmm?.let { runCatching { LocalTime.parse(it) }.getOrNull() }?.let { hari.atTime(it).atZone(zona).toInstant().toEpochMilli() }
}

/**
 * P2.1: jadwal PERKIRAAN bila tidak ada lokasi, jadwal tersimpan, maupun kota pilihan: dihitung dari kota
 * acuan zona waktu HP. Di luar zona Indonesia: titik di khatulistiwa pada bujur offset zona (waktu matahari
 * kira-kira). Jadwal ini lengkap (termasuk terbit) supaya kunci kartu tetap berlaku; Beranda menandainya
 * "Jadwal perkiraan". Tidak dipakai untuk selisih menit dari adzan di data penelitian.
 */
object JadwalPerkiraan {
    data class Acuan(val nama: String, val lat: Double, val lon: Double)

    val WIB = Acuan("Jakarta", -6.2088, 106.8456)
    val WITA = Acuan("Makassar", -5.1477, 119.4327)
    val WIT = Acuan("Jayapura", -2.5337, 140.7181)

    private val ZONA_WIB = setOf("Asia/Jakarta", "Asia/Pontianak")
    private val ZONA_WITA = setOf("Asia/Makassar", "Asia/Ujung_Pandang")
    private val ZONA_WIT = setOf("Asia/Jayapura")

    /** Kota acuan zona Indonesia; null di luar Indonesia. */
    fun acuanIndonesia(zona: ZoneId): Acuan? = when (zona.id) {
        in ZONA_WIB -> WIB
        in ZONA_WITA -> WITA
        in ZONA_WIT -> WIT
        else -> null
    }

    fun acuan(zona: ZoneId, tanggal: LocalDate): Acuan = acuanIndonesia(zona) ?: run {
        val offsetJam = zona.rules.getOffset(tanggal.atStartOfDay(zona).toInstant()).totalSeconds / 3600.0
        Acuan("perkiraan zona ${zona.id}", 0.0, (offsetJam * 15).coerceIn(-180.0, 180.0))
    }

    fun hitung(tanggal: LocalDate, zona: ZoneId): JadwalHari {
        val a = acuan(zona, tanggal)
        return HitungJadwalSholat.hitung(tanggal, a.lat, a.lon, zona)
    }
}
