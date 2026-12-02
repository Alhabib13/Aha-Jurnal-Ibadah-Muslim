package com.islami.Aha.util

import com.islami.Aha.data.research.ResearchSchema

/**
 * 1.3.0, notifikasi sholat wajib opsi B: pengguna ditanya SETELAH adzan, bukan saat adzan.
 *
 * 1. [ADZAN]: "Waktunya Dzuhur · 11.20", tombol [Ingatkan 15 mnt]. Tidak ada tombol "Sudah",
 *    karena saat adzan pengguna belum sholat.
 * 2. [TANYA]: [MENIT_TANYA] menit setelah adzan, hanya bila belum dicatat. Notifikasi adzan
 *    diganti (id sama), tanpa suara: "Sudah sholat Dzuhur?" [Sendiri] [Berjamaah] [Belum].
 *    "Ingatkan 15 mnt" memunculkan pertanyaan yang sama lebih awal, dengan satu bunyi pendek ([ULANG]).
 * 3. [AKHIR]: hanya bila pengguna menekan "Belum", [MENIT_SEBELUM_HABIS] menit sebelum waktunya habis:
 *    [Sendiri] [Berjamaah] [Tidak sempat]. "Tidak sempat" membuka aplikasi ke pertanyaan alasan.
 *
 * Semua notifikasi sholat hilang sendiri saat waktunya habis, jadi "Sudah" tidak bisa ditekan
 * setelah waktunya lewat dari notifikasi yang masih tersisa.
 */
enum class TahapSholat(val kode: String) {
    ADZAN("adzan"),
    TANYA("tanya"),
    ULANG("ulang"),
    AKHIR("akhir");

    companion object {
        const val MENIT_TANYA = 25L
        const val MENIT_SEBELUM_HABIS = 30L

        /** Pertanyaan tidak dikirim bila sisa waktunya kurang dari ini (tidak sempat dijawab). */
        private const val SISA_MINIMAL_MS = 10 * 60_000L
        private const val MENIT_MS = 60_000L

        fun dariKode(kode: String?): TahapSholat = entries.firstOrNull { it.kode == kode } ?: ADZAN

        /**
         * Kapan pertanyaan "Sudah sholat?" dikirim untuk adzan pada [adzanMs].
         * [akhirMs] = waktu sholat habis (null = jadwal tidak tersedia, pertanyaan tetap dikirim).
         * null bila waktunya terlalu mepet.
         */
        fun waktuTanya(adzanMs: Long, akhirMs: Long?): Long? {
            val tanya = adzanMs + MENIT_TANYA * MENIT_MS
            return tanya.takeIf { akhirMs == null || akhirMs - tanya >= SISA_MINIMAL_MS }
        }

        /** Pengingat terakhir Isya paling lambat jam ini (waktu Isya berakhir di Subuh, saat orang tidur). */
        const val JAM_BATAS_MALAM = 21
        const val MENIT_BATAS_MALAM = 30

        /**
         * Kapan pengingat terakhir dikirim sesudah "Belum" ditekan pada [nowMs]; null = tidak ada.
         * [batasMalamMs] (Isya): pengingat tidak dikirim lewat dari jam itu walau waktunya masih panjang.
         */
        fun waktuAkhir(nowMs: Long, akhirMs: Long?, batasMalamMs: Long? = null): Long? {
            akhirMs ?: return null
            val akhir = (akhirMs - MENIT_SEBELUM_HABIS * MENIT_MS).let { if (batasMalamMs != null) minOf(it, batasMalamMs) else it }
            // Paling cepat 10 menit lagi; kalau lebih mepet, pengingat kedua malah mengganggu.
            return akhir.takeIf { it - nowMs >= SISA_MINIMAL_MS }
        }

        /** Sisa menit sampai [akhirMs], dibulatkan ke atas, untuk teks "sisa 30 mnt". */
        fun sisaMenit(nowMs: Long, akhirMs: Long): Long = ((akhirMs - nowMs).coerceAtLeast(0) + MENIT_MS - 1) / MENIT_MS

        /**
         * Tombol "Berjamaah" di notifikasi tidak membedakan rumah dan masjid (maksimal 3 tombol).
         * Isinya pilihan berjamaah terakhir di kartu; bila belum pernah memilih, laki-laki = masjid,
         * lainnya = rumah. Pengguna bisa menggantinya di kartu.
         */
        fun caraBerjamaah(berjamaahTerakhir: String?, lakiLaki: Boolean): String = when (berjamaahTerakhir) {
            ResearchSchema.CaraSholat.BERJAMAAH_RUMAH, ResearchSchema.CaraSholat.BERJAMAAH_MASJID -> berjamaahTerakhir
            else -> if (lakiLaki) ResearchSchema.CaraSholat.BERJAMAAH_MASJID else ResearchSchema.CaraSholat.BERJAMAAH_RUMAH
        }
    }
}
