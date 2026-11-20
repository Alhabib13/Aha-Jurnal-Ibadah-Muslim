package com.islami.Aha.data.jadwal

import com.islami.Aha.data.research.ResearchSchema
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Jendela waktu sholat wajib (Paket 1): kapan kartu boleh dicentang, kapan waktunya habis, dan sampai
 * kapan tombol "+ Dzikir setelah sholat" terbuka. Fungsi murni dari jadwal TANGGAL IBADAH (A3).
 *
 * Batas akhir (madzhab acuan Syafi'i, waktu ikhtiyar tidak dipakai):
 * Subuh -> terbit (syuruq); Dzuhur/Jumat -> Ashar; Ashar -> Maghrib; Maghrib -> Isya;
 * Isya -> [BATAS_ISYA] (Subuh hari berikutnya, atau tengah malam).
 */
object JendelaSholat {

    enum class BatasIsya { SUBUH_BERIKUTNYA, TENGAH_MALAM }

    /** MENUNGGU JAWABAN PAKAR. Ganti ke [BatasIsya.TENGAH_MALAM] bila pakar memilih tengah malam. */
    val BATAS_ISYA = BatasIsya.SUBUH_BERIKUTNYA

    enum class Posisi {
        /** Adzan belum masuk: kartu dikunci. */
        BELUM_MASUK,
        /** Di dalam waktunya: centang = tepat_waktu. */
        DALAM_WAKTU,
        /** Waktunya sudah habis: tanya "Kapan kamu sholat ...?". */
        SUDAH_HABIS
    }

    /** Rentang epoch ms [mulai, akhir). */
    data class Rentang(val mulaiMs: Long, val akhirMs: Long) {
        fun posisi(nowMs: Long): Posisi = when {
            nowMs < mulaiMs -> Posisi.BELUM_MASUK
            nowMs < akhirMs -> Posisi.DALAM_WAKTU
            else -> Posisi.SUDAH_HABIS
        }
    }

    /**
     * Jendela waktu [detail] (subuh/dzuhur/jumat/ashar/maghrib/isya) pada [tanggal].
     * [besok] = jadwal hari berikutnya (batas Isya); bila null, Subuh hari ini + 1 hari dipakai.
     * null bila detail tidak dikenal atau jamnya tidak terbaca (= tidak dikunci, A3.5).
     */
    fun waktuSholat(
        detail: String?,
        tanggal: LocalDate,
        jadwal: JadwalHari,
        zona: ZoneId,
        besok: JadwalHari? = null,
        batasIsya: BatasIsya = BATAS_ISYA
    ): Rentang? {
        fun ms(hari: LocalDate, hhmm: String?): Long? = hhmm?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
            ?.let { hari.atTime(it).atZone(zona).toInstant().toEpochMilli() }
        val (mulai, akhir) = when (detail) {
            ResearchSchema.Detail.SUBUH -> ms(tanggal, jadwal.subuh) to ms(tanggal, jadwal.terbit)
            ResearchSchema.Detail.DZUHUR, ResearchSchema.Detail.JUMAT -> ms(tanggal, jadwal.dzuhur) to ms(tanggal, jadwal.ashar)
            ResearchSchema.Detail.ASHAR -> ms(tanggal, jadwal.ashar) to ms(tanggal, jadwal.maghrib)
            ResearchSchema.Detail.MAGHRIB -> ms(tanggal, jadwal.maghrib) to ms(tanggal, jadwal.isya)
            ResearchSchema.Detail.ISYA -> ms(tanggal, jadwal.isya) to when (batasIsya) {
                BatasIsya.TENGAH_MALAM -> tanggal.plusDays(1).atStartOfDay(zona).toInstant().toEpochMilli()
                BatasIsya.SUBUH_BERIKUTNYA -> ms(tanggal.plusDays(1), besok?.subuh ?: jadwal.subuh)
            }
            else -> null to null
        }
        if (mulai == null || akhir == null || akhir <= mulai) return null
        return Rentang(mulai, akhir)
    }

    /**
     * Rentang tombol "+ Dzikir setelah sholat" [detail]: dari adzan sholat itu sampai waktu sholat
     * BERIKUTNYA masuk (Subuh -> Dzuhur, Dzuhur -> Ashar, ..., Isya -> Subuh besok). Beda dengan
     * [waktuSholat] untuk Subuh: dzikir setelah Subuh tetap terbuka setelah terbit.
     */
    fun waktuDzikirSetelah(
        detail: String?,
        tanggal: LocalDate,
        jadwal: JadwalHari,
        zona: ZoneId,
        besok: JadwalHari? = null
    ): Rentang? {
        if (detail == ResearchSchema.Detail.SUBUH) {
            val s = waktuSholat(detail, tanggal, jadwal, zona, besok) ?: return null
            val dzuhur = waktuSholat(ResearchSchema.Detail.DZUHUR, tanggal, jadwal, zona, besok) ?: return null
            return Rentang(s.mulaiMs, dzuhur.mulaiMs)
        }
        // Isya: selalu sampai Subuh besok (waktu sholat berikutnya), apa pun BATAS_ISYA.
        return waktuSholat(detail, tanggal, jadwal, zona, besok, BatasIsya.SUBUH_BERIKUTNYA)
    }

    /** Nilai terkait_sholat untuk slot [detail]: Jumat dicatat sebagai dzuhur (Kamus: 5 nilai). */
    fun terkaitSholat(detail: String?): String? = when (detail) {
        ResearchSchema.Detail.JUMAT -> ResearchSchema.Detail.DZUHUR
        in ResearchSchema.TERKAIT_SHOLAT -> detail
        else -> null
    }
}
