package com.islami.Aha.ui.home

import java.time.DayOfWeek
import java.time.LocalDate

/**
 * 1.3.0: kartu "Minggu ini" di Beranda. Agar peserta penelitian tetap mendapat balasan dari catatannya
 * (bukan hanya diminta mencatat), Beranda menunjukkan jumlah sholat fardhu yang dikerjakan minggu ini
 * (Senin s.d. hari ini) dibanding rentang hari yang sama minggu lalu, dan hari yang lengkap 5 waktu.
 * Tanpa target/persen: hari Mode Cuti dan hari tanpa catatan tidak membuat angkanya terlihat buruk.
 * Senin (minggu baru belum berisi) menampilkan minggu lalu secara utuh.
 */
data class RingkasanMinggu(
    val mingguLalu: Boolean,
    val dikerjakan: Int,
    val selisih: Int?,
    val hariLengkap: Int
) {
    companion object {
        const val KATEGORI_FARDHU = "Sholat Fardhu"

        /** Rentang catatan yang perlu dibaca untuk [hitung] pada [hariIni]. */
        fun rentangBaca(hariIni: LocalDate): Pair<LocalDate, LocalDate> =
            hariIni.with(DayOfWeek.MONDAY).minusDays(14) to hariIni

        /**
         * [tanggalFardhu] = tanggal setiap sholat fardhu yang dikerjakan (satu entri per sholat).
         * null bila tidak ada yang bisa diringkas (kedua rentang kosong).
         */
        fun hitung(tanggalFardhu: List<LocalDate>, hariIni: LocalDate): RingkasanMinggu? {
            val senin = hariIni.with(DayOfWeek.MONDAY)
            val mingguLalu = hariIni == senin
            val (awal, akhir) = if (mingguLalu) senin.minusDays(7) to senin.minusDays(1) else senin to hariIni
            val (awalBanding, akhirBanding) = awal.minusDays(7) to akhir.minusDays(7)
            fun dalam(t: LocalDate, a: LocalDate, b: LocalDate) = !t.isBefore(a) && !t.isAfter(b)
            val ini = tanggalFardhu.filter { dalam(it, awal, akhir) }
            val banding = tanggalFardhu.count { dalam(it, awalBanding, akhirBanding) }
            if (ini.isEmpty() && banding == 0) return null
            return RingkasanMinggu(
                mingguLalu = mingguLalu,
                dikerjakan = ini.size,
                selisih = if (banding > 0) ini.size - banding else null,
                hariLengkap = ini.groupingBy { it }.eachCount().count { it.value >= 5 }
            )
        }
    }
}
