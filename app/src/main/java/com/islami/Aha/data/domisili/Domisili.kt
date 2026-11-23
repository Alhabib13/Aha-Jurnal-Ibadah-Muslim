package com.islami.Aha.data.domisili

import android.content.SharedPreferences
import com.islami.Aha.data.research.ResearchSchema

/**
 * Paket 3: domisili tingkat kab/kota untuk profil penelitian. Koordinat TIDAK pernah disimpan di
 * sini dan tidak dikirim ke server; dari GPS hanya nama kab/kota, provinsi, dan negara hasil reverse
 * geocoding di HP.
 *
 * [sumber] = [ResearchSchema.Profil.SUMBER_GPS] atau [ResearchSchema.Profil.SUMBER_MANUAL].
 */
data class Domisili(
    val kabkota: String?,
    val provinsi: String?,
    val negara: String?,
    val sumber: String,
    val diperbaruiMs: Long
) {
    /** "Kota Kediri, Jawa Timur" (untuk tampilan). */
    val label: String get() = listOfNotNull(kabkota, provinsi).joinToString(", ").ifEmpty { negara.orEmpty() }
}

/** Mengubah hasil reverse geocoding (Address Android) menjadi [Domisili]. Murni, mudah diuji. */
object DomisiliAlamat {
    private const val PANJANG_MAKS = 100

    /**
     * [subAdminArea] = kab/kota (mis. "Kabupaten Kediri" / "Kediri Regency"), [locality] = cadangan bila
     * subAdminArea kosong (beberapa kota hanya mengisi locality), [adminArea] = provinsi,
     * [countryName] = negara. Semua kosong = null (geocoder tidak mengenali tempat itu).
     */
    fun dariAlamat(subAdminArea: String?, locality: String?, adminArea: String?, countryName: String?, nowMs: Long): Domisili? {
        val kab = bersih(subAdminArea)?.let(::normalisasiKabKota) ?: bersih(locality)?.let(::normalisasiKabKota)
        val prov = bersih(adminArea)?.let(::normalisasiProvinsi)
        val negara = bersih(countryName)
        if (kab == null && prov == null && negara == null) return null
        return Domisili(kab, prov, negara, ResearchSchema.Profil.SUMBER_GPS, nowMs)
    }

    /**
     * Nama kab/kota dalam bentuk baku Indonesia: "Kediri Regency" / "Kab. Kediri" -> "Kabupaten Kediri",
     * "Kediri City" -> "Kota Kediri". Nama tanpa penanda dibiarkan (dicocokkan ke daftar resmi di
     * skrip ekspor).
     */
    fun normalisasiKabKota(nama: String): String {
        val n = nama.trim().replace(Regex("\\s+"), " ")
        val regency = Regex("^(.+?) Regency$", RegexOption.IGNORE_CASE)
        val city = Regex("^(.+?) City$", RegexOption.IGNORE_CASE)
        val kab = Regex("^Kab(?:upaten|\\.)?\\s+(.+)$", RegexOption.IGNORE_CASE)
        val kota = Regex("^Kota\\s+(.+)$", RegexOption.IGNORE_CASE)
        return when {
            regency.matches(n) -> "Kabupaten " + regency.find(n)!!.groupValues[1]
            city.matches(n) -> "Kota " + city.find(n)!!.groupValues[1]
            kab.matches(n) -> "Kabupaten " + kab.find(n)!!.groupValues[1]
            kota.matches(n) -> "Kota " + kota.find(n)!!.groupValues[1]
            else -> n
        }.take(PANJANG_MAKS)
    }

    /** "East Java" dari geocoder berbahasa Inggris tidak diterjemahkan di sini; hanya dirapikan. */
    fun normalisasiProvinsi(nama: String): String =
        nama.trim().replace(Regex("\\s+"), " ").removePrefix("Provinsi ").take(PANJANG_MAKS)

    private fun bersih(s: String?): String? = s?.trim()?.takeIf { it.isNotEmpty() }

    /**
     * Izin lokasi ditolak: hanya negara, dari kode negara SIM / jaringan ("id" -> "Indonesia"). Kab/kota
     * dan provinsi kosong. null bila kode tidak ada / tidak dikenal.
     */
    fun dariKodeNegara(kodeIso: String?, nowMs: Long): Domisili? {
        val kode = kodeIso?.trim()?.uppercase(java.util.Locale.ROOT)?.takeIf { it.length == 2 } ?: return null
        val nama = java.util.Locale("", kode).getDisplayCountry(java.util.Locale.forLanguageTag("id-ID"))
            .takeIf { it.isNotBlank() && !it.equals(kode, ignoreCase = true) } ?: return null
        return Domisili(null, null, nama, ResearchSchema.Profil.SUMBER_JARINGAN, nowMs)
    }
}

/** Domisili tersimpan di HP (prefs). Hanya diisi untuk peserta penelitian. */
class DomisiliStore(private val prefs: SharedPreferences) {

    fun baca(): Domisili? {
        val sumber = prefs.getString(KEY_SUMBER, null) ?: return null
        return Domisili(
            kabkota = prefs.getString(KEY_KABKOTA, null),
            provinsi = prefs.getString(KEY_PROVINSI, null),
            negara = prefs.getString(KEY_NEGARA, null),
            sumber = sumber,
            diperbaruiMs = prefs.getLong(KEY_DIPERBARUI, 0L)
        )
    }

    fun simpan(d: Domisili) {
        prefs.edit()
            .putString(KEY_KABKOTA, d.kabkota)
            .putString(KEY_PROVINSI, d.provinsi)
            .putString(KEY_NEGARA, d.negara)
            .putString(KEY_SUMBER, d.sumber)
            .putLong(KEY_DIPERBARUI, d.diperbaruiMs)
            .apply()
    }

    fun hapus() {
        prefs.edit().remove(KEY_KABKOTA).remove(KEY_PROVINSI).remove(KEY_NEGARA)
            .remove(KEY_SUMBER).remove(KEY_DIPERBARUI).apply()
    }

    /**
     * Perlu diperbarui otomatis dari GPS? Belum ada, isian negara dari jaringan, atau isian GPS terakhir
     * sudah [INTERVAL_GPS_MS] lalu. Pilihan MANUAL tidak pernah ditimpa otomatis (hanya bila pengguna
     * sendiri meminta "perbarui dari lokasi" di Privasi & Data).
     */
    fun perluPerbaruiGps(nowMs: Long): Boolean {
        val d = baca() ?: return true
        return when (d.sumber) {
            ResearchSchema.Profil.SUMBER_MANUAL -> false
            ResearchSchema.Profil.SUMBER_GPS -> nowMs - d.diperbaruiMs >= INTERVAL_GPS_MS || nowMs < d.diperbaruiMs
            else -> true
        }
    }

    companion object {
        private const val KEY_KABKOTA = "domisili_kabkota"
        private const val KEY_PROVINSI = "domisili_provinsi"
        private const val KEY_NEGARA = "domisili_negara"
        private const val KEY_SUMBER = "domisili_sumber"
        private const val KEY_DIPERBARUI = "domisili_diperbarui_ms"
        /** Domisili dari GPS diperbarui otomatis seminggu sekali. */
        const val INTERVAL_GPS_MS = 7L * 24 * 60 * 60 * 1000
    }
}
