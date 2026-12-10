package com.islami.Aha.ui.home

/**
 * 1.3.1: paling banyak SATU banner di atas kartu ibadah, supaya pengguna baru langsung melihat kartu
 * sholat. Banner lain mengantre dan muncul setelah yang di depannya selesai atau ditunda.
 * Urutan = kepentingan: data penelitian yang tertahan > kemarin belum tercatat > izin notifikasi > ajakan >
 * profil > lokasi. (1.3.2: "kemarin belum tercatat" hanya sehari dan bisa ditutup, jadi diletakkan sebelum
 * banner izin notifikasi yang bisa tampil lama.)
 * (Banner lokasi/kota bisa tampil lama selama jadwal masih perkiraan, jadi diletakkan paling akhir.)
 */
enum class BannerBeranda { TAUTKAN_AKUN, KEMARIN_BELUM_TERCATAT, IZIN_NOTIFIKASI, IKUT_PENELITIAN, LENGKAPI_PROFIL, LOKASI_ATAU_KOTA, PILIH_KOTA, JADWAL_PERKIRAAN, IZIN_LOKASI }

fun pilihBannerBeranda(
    tautkanAkun: Boolean,
    izinNotifikasiKurang: Boolean,
    ajakanIkut: Boolean,
    lengkapiProfil: Boolean,
    tampilBannerLokasi: Boolean,
    izinLokasiAda: Boolean,
    tawarkanPilihKota: Boolean,
    jadwalPerkiraan: Boolean,
    kemarinBelumTercatat: Boolean = false
): BannerBeranda? {
    val lokasiKurang = tampilBannerLokasi && !izinLokasiAda
    return when {
        tautkanAkun -> BannerBeranda.TAUTKAN_AKUN
        kemarinBelumTercatat -> BannerBeranda.KEMARIN_BELUM_TERCATAT
        izinNotifikasiKurang -> BannerBeranda.IZIN_NOTIFIKASI
        ajakanIkut -> BannerBeranda.IKUT_PENELITIAN
        lengkapiProfil -> BannerBeranda.LENGKAPI_PROFIL
        lokasiKurang && (tawarkanPilihKota || jadwalPerkiraan) -> BannerBeranda.LOKASI_ATAU_KOTA
        tawarkanPilihKota -> BannerBeranda.PILIH_KOTA
        jadwalPerkiraan -> BannerBeranda.JADWAL_PERKIRAAN
        lokasiKurang -> BannerBeranda.IZIN_LOKASI
        else -> null
    }
}
