package com.islami.Aha.data.research

/**
 * Cakupan Mode Cuti (haid/nifas) per jenis_ibadah — SATU-SATUNYA tempat konfigurasinya.
 *
 * MENUNGGU_VALIDASI_PAKAR (lihat FITUR_DZIKIR_README.md, bagian "Mode Cuti"):
 * - dzikir TETAP AKTIF. Alasan sementara: dzikir tidak mensyaratkan suci dari hadats besar,
 *   jadi menyembunyikannya bisa terbaca sebagai "dilarang". Bila pakar memutuskan lain,
 *   cukup ubah nilai di peta ini; kode UI/statistik membaca dari sini.
 * - tilawah (bacaan harian, hafalan, murajaah) & iqro DISEMBUNYIKAN selama Mode Cuti, diatur satu
 *   konstanta [ModeCutiPolicy.TILAWAH_SAAT_CUTI]. Bila pakar membolehkan: ubah menjadi true.
 * - sholat_wajib, sholat_sunnah, qadha_sholat, puasa NONAKTIF: perilaku lama aplikasi.
 *
 * Menyembunyikan bukan menghukumi: tidak ada baris "udzur" untuk tilawah (lihat JENIS_BOLEH_UDZUR), dan
 * catatan yang sudah ada tetap tampil di Statistik.
 *
 * Catatan: kode lama sholat/puasa (HomeUiState, StatisticViewModel, ProfileViewModel,
 * HomeViewModel) masih memeriksa kategori secara langsung; nilainya sama dengan peta ini.
 */
object ModeCutiPolicy {
    /**
     * true = tilawah, hafalan, murajaah, dan Iqro tetap tampil & bisa dicatat selama Mode Cuti.
     * SATU konstanta untuk kartu Beranda, pencatatan, pengingat, dan teks banner.
     */
    const val TILAWAH_SAAT_CUTI = false

    private val PERLAKUAN_TILAWAH get() = if (TILAWAH_SAAT_CUTI) Perlakuan.TETAP_AKTIF else Perlakuan.NONAKTIF

    enum class Perlakuan {
        /** Disembunyikan dan keluar dari penyebut rasio selama Mode Cuti. */
        NONAKTIF,
        /** Tetap tampil dan tetap masuk rasio selama Mode Cuti. */
        TETAP_AKTIF
    }

    val CAKUPAN: Map<String, Perlakuan> = mapOf(
        ResearchSchema.Jenis.SHOLAT_WAJIB to Perlakuan.NONAKTIF,
        ResearchSchema.Jenis.SHOLAT_SUNNAH to Perlakuan.NONAKTIF,
        ResearchSchema.Jenis.QADHA_SHOLAT to Perlakuan.NONAKTIF,
        ResearchSchema.Jenis.PUASA to Perlakuan.NONAKTIF,
        ResearchSchema.Jenis.DZIKIR to Perlakuan.TETAP_AKTIF,
        ResearchSchema.Jenis.TILAWAH to PERLAKUAN_TILAWAH,
        ResearchSchema.Jenis.IQRO to PERLAKUAN_TILAWAH
    )

    /** Jenis yang tidak terdaftar dianggap tetap aktif (tidak menyembunyikan apa pun diam-diam). */
    fun perlakuan(jenisIbadah: String): Perlakuan = CAKUPAN[jenisIbadah] ?: Perlakuan.TETAP_AKTIF

    /** true bila [jenisIbadah] tetap tampil & masuk rasio pada hari dengan Mode Cuti aktif. */
    fun aktif(jenisIbadah: String, modeCutiAktif: Boolean): Boolean =
        !modeCutiAktif || perlakuan(jenisIbadah) == Perlakuan.TETAP_AKTIF

    /** Kata pada nama pengingat -> jenis ibadahnya (alarm lokal & jadwal server hanya membawa nama). */
    private val KATA_PENGINGAT = listOf(
        "sholat" to ResearchSchema.Jenis.SHOLAT_WAJIB,
        "puasa" to ResearchSchema.Jenis.PUASA,
        "tilawah" to ResearchSchema.Jenis.TILAWAH,
        "hafalan" to ResearchSchema.Jenis.TILAWAH,
        "murajaah" to ResearchSchema.Jenis.TILAWAH,
        "iqro" to ResearchSchema.Jenis.IQRO
    )

    /** false bila pengingat bernama [nama] tidak boleh berbunyi karena jenisnya dinonaktifkan Mode Cuti. */
    fun pengingatAktif(nama: String, modeCutiAktif: Boolean): Boolean =
        KATA_PENGINGAT.none { (kata, jenis) -> nama.contains(kata, ignoreCase = true) && !aktif(jenis, modeCutiAktif) }

    /** Teks banner Mode Cuti: hanya menyebut jenis yang masih bisa dicatat. */
    fun teksTetapDicatat(): String {
        val jenis = listOfNotNull(
            "dzikir".takeIf { aktif(ResearchSchema.Jenis.DZIKIR, true) },
            "tilawah".takeIf { aktif(ResearchSchema.Jenis.TILAWAH, true) }
        )
        if (jenis.isEmpty()) return ""
        return jenis.joinToString(" dan ").replaceFirstChar { it.uppercase() } + " tetap bisa dicatat"
    }
}
