package com.islami.Aha.util

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * 1.3.1: "hari berturut" yang memaafkan. Satu hari kosong dalam tujuh hari tidak memutus hitungan
 * (hari itu sendiri tidak dihitung). Hari Mode Cuti menyambung tanpa dihitung, dan hari ini yang belum
 * dicatat tidak dianggap bolong. Hanya untuk tampilan, tidak menyentuh data penelitian.
 * Alasan: rantai yang putus membuat orang cenderung berhenti sama sekali (Silverman dkk., 2023).
 */
object HariBerturut {
    /** Jarak minimal (hari) antara dua hari bolong yang sama-sama dimaafkan. */
    const val JENDELA_MAAF = 7L

    /** Hitungan yang sedang berjalan sampai hari ini. */
    fun sekarang(aktif: Set<LocalDate>, cuti: Set<LocalDate>, hariIni: LocalDate = LocalDate.now()): Int {
        val awal = aktif.minOrNull() ?: return 0
        var c = hariIni
        if (c !in aktif && c !in cuti) c = c.minusDays(1)
        var n = 0
        var maafTerakhir: LocalDate? = null
        while (c >= awal) {
            when {
                c in aktif -> n++
                c in cuti -> Unit
                maafTerakhir == null || ChronoUnit.DAYS.between(c, maafTerakhir) >= JENDELA_MAAF -> maafTerakhir = c
                else -> break
            }
            c = c.minusDays(1)
        }
        return n
    }

    /** Rentang terpanjang dengan aturan yang sama: (panjang, tanggal hari aktif terakhirnya). */
    fun rekor(aktif: Set<LocalDate>, cuti: Set<LocalDate>): Pair<Int, LocalDate>? {
        val awal = aktif.minOrNull() ?: return null
        val akhir = aktif.max()
        var terbaik: Pair<Int, LocalDate> = 0 to awal
        var n = 0
        var maafTerakhir: LocalDate? = null
        var d = awal
        while (d <= akhir) {
            when {
                d in aktif -> {
                    n++
                    if (n > terbaik.first) terbaik = n to d
                }
                d in cuti -> Unit
                n > 0 && (maafTerakhir == null || ChronoUnit.DAYS.between(maafTerakhir, d) >= JENDELA_MAAF) -> maafTerakhir = d
                else -> { n = 0; maafTerakhir = null }
            }
            d = d.plusDays(1)
        }
        return terbaik
    }

    fun tanggal(daftar: Collection<String>): Set<LocalDate> =
        daftar.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toSet()
}
