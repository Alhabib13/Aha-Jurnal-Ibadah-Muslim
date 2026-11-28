package com.islami.Aha.data.research

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * Perhitungan waktu untuk log penelitian. Semua dihitung DI HP saat pencatatan, sehingga
 * tidak ada lokasi maupun jadwal sholat yang dikirim ke server.
 */
object ResearchTime {
    private val HHMM = DateTimeFormatter.ofPattern("HH:mm")

    /** Offset zona waktu pada saat [epochMs], format "+07:00" / "-03:30" / "+00:00". */
    fun offsetString(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val offset: ZoneOffset = zone.rules.getOffset(Instant.ofEpochMilli(epochMs))
        val totalMinutes = offset.totalSeconds / 60
        val sign = if (totalMinutes < 0) "-" else "+"
        val abs = kotlin.math.abs(totalMinutes)
        return "%s%02d:%02d".format(sign, abs / 60, abs % 60)
    }

    /**
     * Menit dari adzan ke saat pencatatan (negatif = dicatat sebelum adzan).
     *
     * [adzanHHmm] adalah jadwal TANGGAL IBADAH itu (jadwal tersimpan per tanggal atau hitungan
     * lokal, lihat JadwalSholatTersimpan) dan berlaku di [zonaJadwal] (zona lokasi jadwal).
     * Adzan dijadikan instan di zona jadwal, jadi HP yang zonanya berbeda dari lokasi jadwal
     * (mis. emulator ber-zona Amerika dengan jadwal Jakarta) tidak lagi menghasilkan selisih
     * belasan jam.
     *
     * Null bila: [adzanHHmm] tidak ada / tidak valid, atau pencatatan susulan (tanggal ibadah
     * berbeda dari tanggal lokal HP saat mencatat).
     */
    fun selisihMenitDariAdzan(
        jamPencatatanMs: Long,
        tanggalIbadah: String,
        adzanHHmm: String?,
        zonaJadwal: ZoneId,
        zone: ZoneId = ZoneId.systemDefault()
    ): Int? {
        if (adzanHHmm == null) return null
        val tanggal = runCatching { LocalDate.parse(tanggalIbadah) }.getOrNull() ?: return null
        val dicatat = Instant.ofEpochMilli(jamPencatatanMs).atZone(zone)
        if (dicatat.toLocalDate() != tanggal) return null
        val adzan = runCatching { LocalTime.parse(adzanHHmm, HHMM) }.getOrNull() ?: return null
        val menit = ChronoUnit.MINUTES.between(tanggal.atTime(adzan).atZone(zonaJadwal).toInstant(), dicatat.toInstant())
        return menit.toInt().takeIf { it in ResearchSchema.SELISIH_MENIT }
    }

    /**
     * Waktu jadwal (kunci JadwalHari.waktu) yang dipakai sebagai acuan adzan untuk slot ini.
     * Jumat diukur dari Dzuhur; dzikir pagi dari Subuh, dzikir petang dari Ashar. Slot lain null.
     */
    fun waktuAcuanAdzan(jenis: String, detail: String?): String? = when (habitAcuanAdzan(jenis, detail)) {
        "Sholat Subuh" -> "subuh"
        "Sholat Dzuhur" -> "dzuhur"
        "Sholat Ashar" -> "ashar"
        "Sholat Maghrib" -> "maghrib"
        "Sholat Isya" -> "isya"
        else -> null
    }

    /** Nama habit fardhu yang jadwalnya dipakai sebagai acuan adzan untuk slot ini. */
    fun habitAcuanAdzan(jenis: String, detail: String?): String? = when (jenis) {
        ResearchSchema.Jenis.SHOLAT_WAJIB -> when (detail) {
            ResearchSchema.Detail.SUBUH -> "Sholat Subuh"
            // Jumat diukur dari adzan Dzuhur (waktunya sama).
            ResearchSchema.Detail.DZUHUR, ResearchSchema.Detail.JUMAT -> "Sholat Dzuhur"
            ResearchSchema.Detail.ASHAR -> "Sholat Ashar"
            ResearchSchema.Detail.MAGHRIB -> "Sholat Maghrib"
            ResearchSchema.Detail.ISYA -> "Sholat Isya"
            else -> null
        }
        // Dzikir pagi diukur dari Subuh, dzikir petang dari Ashar. Dzikir lain (bada sholat
        // = sholat yang mana tidak diketahui, sebelum tidur, bebas) tidak punya acuan -> null.
        ResearchSchema.Jenis.DZIKIR -> when (detail) {
            ResearchSchema.Detail.DZIKIR_PAGI -> "Sholat Subuh"
            ResearchSchema.Detail.DZIKIR_PETANG -> "Sholat Ashar"
            else -> null
        }
        else -> null
    }
}
