package com.islami.Aha.util

import java.time.LocalTime

/**
 * Fase langit untuk hiasan kepala Beranda & widget, mengikuti JADWAL SHOLAT (bukan jam tetap):
 * Fajar (Subuh-Terbit), Pagi (Terbit-Dzuhur), Siang (Dzuhur-Ashar), Sore (Ashar-Maghrib),
 * Senja (Maghrib-Isya), Malam (Isya-Subuh, melewati tengah malam). Murni tampilan; tidak menyentuh data.
 */
object FaseLangit {

    enum class Fase { FAJAR, PAGI, SIANG, SORE, SENJA, MALAM }

    /**
     * [fase] sekarang, [siang] = matahari di atas cakrawala (Terbit-Maghrib), dan [posisi] 0..1 benda langit
     * di lengkungan: matahari dari Terbit (0) ke Maghrib (1), bulan dari Maghrib (0) ke Subuh berikutnya (1).
     */
    data class Keadaan(val fase: Fase, val siang: Boolean, val posisi: Float)

    data class Batas(
        val subuh: LocalTime,
        val terbit: LocalTime,
        val dzuhur: LocalTime,
        val ashar: LocalTime,
        val maghrib: LocalTime,
        val isya: LocalTime
    )

    /** "HH.mm" / "HH:mm" -> LocalTime; null bila tidak terbaca ("--.--"). */
    fun jam(teks: String?): LocalTime? = runCatching {
        val (h, m) = teks!!.trim().replace('.', ':').split(":").map { it.toInt() }
        LocalTime.of(h, m)
    }.getOrNull()

    /** Terbit tidak diketahui: perkiraan Subuh + 80 menit (cukup untuk hiasan). */
    fun batas(subuh: String?, terbit: String?, dzuhur: String?, ashar: String?, maghrib: String?, isya: String?): Batas? {
        val s = jam(subuh) ?: return null
        val t = jam(terbit) ?: s.plusMinutes(80)
        return Batas(s, t, jam(dzuhur) ?: return null, jam(ashar) ?: return null, jam(maghrib) ?: return null, jam(isya) ?: return null)
    }

    fun keadaan(b: Batas, sekarang: LocalTime): Keadaan {
        val m = menit(sekarang)
        val fase = when {
            m >= menit(b.isya) || m < menit(b.subuh) -> Fase.MALAM
            m < menit(b.terbit) -> Fase.FAJAR
            m < menit(b.dzuhur) -> Fase.PAGI
            m < menit(b.ashar) -> Fase.SIANG
            m < menit(b.maghrib) -> Fase.SORE
            else -> Fase.SENJA
        }
        val siang = m >= menit(b.terbit) && m < menit(b.maghrib)
        val posisi = if (siang) {
            (m - menit(b.terbit)).toFloat() / (menit(b.maghrib) - menit(b.terbit)).coerceAtLeast(1)
        } else {
            // Malam: Maghrib -> Subuh esok (melewati 24.00).
            val panjang = (24 * 60 - menit(b.maghrib)) + menit(b.subuh)
            val lewat = if (m >= menit(b.maghrib)) m - menit(b.maghrib) else (24 * 60 - menit(b.maghrib)) + m
            lewat.toFloat() / panjang.coerceAtLeast(1)
        }
        return Keadaan(fase, siang, posisi.coerceIn(0f, 1f))
    }

    /** Saat fase berikutnya mulai (untuk menjadwalkan pembaruan widget). */
    fun pergantianBerikutnya(b: Batas, sekarang: LocalTime): LocalTime =
        listOf(b.subuh, b.terbit, b.dzuhur, b.ashar, b.maghrib, b.isya).sorted()
            .firstOrNull { it.isAfter(sekarang) } ?: b.subuh

    private fun menit(t: LocalTime) = t.hour * 60 + t.minute
}
