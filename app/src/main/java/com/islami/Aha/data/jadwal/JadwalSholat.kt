package com.islami.Aha.data.jadwal

import android.content.SharedPreferences
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Jadwal satu hari, semua "HH:mm" waktu setempat jadwal itu. terbit = syuruq (akhir waktu Subuh). */
data class JadwalHari(
    val imsak: String,
    val subuh: String,
    val terbit: String,
    val dzuhur: String,
    val ashar: String,
    val maghrib: String,
    val isya: String
) {
    /** Waktu untuk kunci "subuh" | "dzuhur" | "ashar" | "maghrib" | "isya" | "terbit" | "imsak". */
    fun waktu(kunci: String): String? = when (kunci) {
        "imsak" -> imsak
        "subuh" -> subuh
        "terbit" -> terbit
        "dzuhur" -> dzuhur
        "ashar" -> ashar
        "maghrib" -> maghrib
        "isya" -> isya
        else -> null
    }

    /** Lima waktu wajib berformat HH:mm. Jadwal yang tidak lengkap tidak dipakai. */
    fun lengkap(): Boolean = listOf(subuh, dzuhur, ashar, maghrib, isya).all { HHMM.matches(it) }

    /**
     * Jadwal yang sama dinyatakan dalam jam dinding zona [ke] (mis. zona HP). Jadwal tersimpan memakai
     * zona lokasinya; bila zona HP berbeda (lokasi lama dari kota/negara lain, atau HP diatur manual),
     * kartu, pengingat, dan teks Beranda harus memakai jam HP agar sama dengan kunci kartu dan jendela
     * sholat (yang dihitung dari [dari]). Nilai yang bukan HH:mm dibiarkan.
     */
    fun keZona(dari: java.time.ZoneId, ke: java.time.ZoneId, tanggal: java.time.LocalDate): JadwalHari {
        val siang = tanggal.atTime(12, 0)
        if (dari.rules.getOffset(siang.atZone(dari).toInstant()) == ke.rules.getOffset(siang.atZone(dari).toInstant())) {
            return this
        }
        fun ubah(hhmm: String): String {
            if (!HHMM.matches(hhmm)) return hhmm
            val (j, m) = hhmm.split(":").map { it.toInt() }
            val t = tanggal.atTime(j, m).atZone(dari).withZoneSameInstant(ke)
            return String.format(java.util.Locale.ROOT, "%02d:%02d", t.hour, t.minute)
        }
        return JadwalHari(ubah(imsak), ubah(subuh), ubah(terbit), ubah(dzuhur), ubah(ashar), ubah(maghrib), ubah(isya))
    }

    companion object {
        val HHMM = Regex("^([01][0-9]|2[0-3]):[0-5][0-9]$")
    }
}

/**
 * Perhitungan jadwal di HP (cadangan terakhir bila tidak ada jadwal tersimpan dan API gagal).
 * Algoritma praytimes.org, dasar yang sama dengan api.aladhan.com, dengan parameter metode 11
 * yang dipakai aplikasi (PrayerTimeApiService.METHOD_ID): Subuh 20 derajat, Isya 18 derajat,
 * Ashar Syafi'i (bayangan 1x), Maghrib = terbenam, Imsak = Subuh - 10 menit. Selisih terhadap API
 * diuji maksimal 1 menit (HitungJadwalSholatTest).
 */
object HitungJadwalSholat {
    const val SUDUT_SUBUH = 20.0
    const val SUDUT_ISYA = 18.0
    private const val SUDUT_TERBIT = 0.833
    private const val IMSAK_MENIT_SEBELUM_SUBUH = 10.0

    fun hitung(tanggal: LocalDate, lat: Double, lon: Double, zona: ZoneId): JadwalHari {
        // Offset zona di tengah hari tanggal itu (menangani zona ber-DST juga).
        val tz = zona.rules.getOffset(ZonedDateTime.of(tanggal.atTime(12, 0), zona).toInstant()).totalSeconds / 3600.0
        val jd0 = julian(tanggal.year, tanggal.monthValue, tanggal.dayOfMonth) - lon / (15 * 24)

        fun tengah(t: Double) = fix(12 - matahari(jd0 + t).second, 24.0)
        fun sudut(angle: Double, t: Double, sebelumTengah: Boolean): Double {
            val decl = matahari(jd0 + t).first
            val x = (-dsin(angle) - dsin(decl) * dsin(lat)) / (dcos(decl) * dcos(lat))
            val jam = dacos(x.coerceIn(-1.0, 1.0)) / 15
            return tengah(t) + if (sebelumTengah) -jam else jam
        }
        fun ashar(t: Double): Double {
            val decl = matahari(jd0 + t).first
            return sudut(-dacot(1 + dtan(abs(lat - decl))), t, false)
        }

        val koreksi = tz - lon / 15
        val subuh = sudut(SUDUT_SUBUH, 5 / 24.0, true) + koreksi
        return JadwalHari(
            imsak = hhmm(subuh - IMSAK_MENIT_SEBELUM_SUBUH / 60),
            subuh = hhmm(subuh),
            terbit = hhmm(sudut(SUDUT_TERBIT, 6 / 24.0, true) + koreksi),
            dzuhur = hhmm(tengah(12 / 24.0) + koreksi),
            ashar = hhmm(ashar(13 / 24.0) + koreksi),
            maghrib = hhmm(sudut(SUDUT_TERBIT, 18 / 24.0, false) + koreksi),
            isya = hhmm(sudut(SUDUT_ISYA, 18 / 24.0, false) + koreksi)
        )
    }

    private fun hhmm(jam: Double): String {
        val menit = Math.floorMod(floor(jam * 60 + 0.5).toInt(), 1440)
        return "%02d:%02d".format(menit / 60, menit % 60)
    }

    private fun julian(y0: Int, m0: Int, d: Int): Double {
        var y = y0
        var m = m0
        if (m <= 2) { y -= 1; m += 12 }
        val a = floor(y / 100.0)
        val b = 2 - a + floor(a / 4)
        return floor(365.25 * (y + 4716)) + floor(30.6001 * (m + 1)) + d + b - 1524.5
    }

    /** (deklinasi, persamaan waktu dalam jam) untuk hari Julian [jd]. */
    private fun matahari(jd: Double): Pair<Double, Double> {
        val d = jd - 2451545.0
        val g = fix(357.529 + 0.98560028 * d, 360.0)
        val q = fix(280.459 + 0.98564736 * d, 360.0)
        val l = fix(q + 1.915 * dsin(g) + 0.020 * dsin(2 * g), 360.0)
        val e = 23.439 - 0.00000036 * d
        val ra = Math.toDegrees(atan2(dcos(e) * dsin(l), dcos(l))) / 15
        return dasin(dsin(e) * dsin(l)) to (q / 15 - fix(ra, 24.0))
    }

    private fun fix(a: Double, b: Double): Double {
        val r = a - b * floor(a / b)
        return if (r < 0) r + b else r
    }
    private fun dsin(d: Double) = sin(Math.toRadians(d))
    private fun dcos(d: Double) = cos(Math.toRadians(d))
    private fun dtan(d: Double) = tan(Math.toRadians(d))
    private fun dasin(x: Double) = Math.toDegrees(asin(x))
    private fun dacos(x: Double) = Math.toDegrees(acos(x))
    private fun dacot(x: Double) = Math.toDegrees(atan(1 / x))
}

/**
 * Jadwal sholat per tanggal yang tersimpan di HP (A3), supaya jadwal tetap ada saat offline.
 *
 * - Kalender 30 hari dari API disimpan per tanggal beserta koordinat, zona, dan metode hitungnya.
 * - Lokasi terakhir (koordinat + zona) disimpan HANYA di HP untuk perhitungan lokal; tidak pernah
 *   dikirim ke server.
 * - Urutan sumber [untukTanggal]: jadwal tersimpan untuk tanggal itu (bila koordinatnya masih
 *   dekat dengan lokasi terakhir), lalu perhitungan lokal dari lokasi terakhir. API diambil oleh
 *   HomeViewModel dan hasilnya masuk lewat [simpanKalender]. Tidak ada keduanya = null.
 */
class JadwalSholatTersimpan(private val prefs: SharedPreferences) {

    enum class Sumber { TERSIMPAN, HITUNG_LOKAL, PERKIRAAN }

    data class Hasil(val jadwal: JadwalHari, val zona: ZoneId, val sumber: Sumber)

    data class Lokasi(val lat: Double, val lon: Double, val zona: ZoneId?)

    /** Lokasi terakhir yang dipakai untuk jadwal (GPS atau cache lokasi HP). */
    fun catatLokasi(lat: Double, lon: Double, zona: ZoneId? = null) {
        if (!koordinatSah(lat, lon)) return
        val lama = lokasiTerakhir()
        // Zona dari API (zona lokasi) dipertahankan selama koordinatnya masih dekat.
        val z = zona ?: lama?.takeIf { jarakKm(it.lat, it.lon, lat, lon) <= RADIUS_KM }?.zona
        prefs.edit().putString(KEY_LOKASI, "$lat|$lon|${z?.id.orEmpty()}").apply()
    }

    fun lokasiTerakhir(): Lokasi? {
        val p = prefs.getString(KEY_LOKASI, null)?.split("|") ?: return null
        val lat = p.getOrNull(0)?.toDoubleOrNull() ?: return null
        val lon = p.getOrNull(1)?.toDoubleOrNull() ?: return null
        if (!koordinatSah(lat, lon)) return null
        return Lokasi(lat, lon, p.getOrNull(2)?.takeIf { it.isNotBlank() }?.let { zonaAtauNull(it) })
    }

    /**
     * Simpan kalender API. Koordinat yang sama (<= [RADIUS_KM]) = digabung dengan yang lama;
     * koordinat lain = jadwal lama dibuang. Tanggal sebelum [hariIni] - [SIMPAN_HARI_LALU] dibuang.
     */
    fun simpanKalender(lat: Double, lon: Double, zona: ZoneId, metode: Int, hari: Map<LocalDate, JadwalHari>, hariIni: LocalDate) {
        val lama = baca()
        val gabung = if (lama != null && jarakKm(lama.lat, lama.lon, lat, lon) <= RADIUS_KM && lama.metode == metode) {
            lama.hari + hari
        } else {
            hari
        }
        val batas = hariIni.minusDays(SIMPAN_HARI_LALU)
        val disimpan = gabung.filterKeys { !it.isBefore(batas) }.filterValues { it.lengkap() }
        prefs.edit().putString(KEY_KALENDER, encode(Kalender(lat, lon, zona, metode, disimpan))).apply()
        catatLokasi(lat, lon, zona)
    }

    /** Jadwal tersimpan untuk [tanggal] saja (tanpa perhitungan lokal), bila koordinatnya cocok. */
    fun tersimpan(tanggal: LocalDate): Hasil? {
        val k = baca() ?: return null
        val lok = lokasiTerakhir()
        if (lok != null && jarakKm(lok.lat, lok.lon, k.lat, k.lon) > RADIUS_KM) return null
        val j = k.hari[tanggal] ?: return null
        return Hasil(j, k.zona, Sumber.TERSIMPAN)
    }

    /** Jadwal tersimpan untuk [tanggal]; bila tidak ada, dihitung di HP dari lokasi terakhir. */
    fun untukTanggal(tanggal: LocalDate, zonaHp: ZoneId = ZoneId.systemDefault()): Hasil? {
        tersimpan(tanggal)?.let { return it }
        val lok = lokasiTerakhir() ?: return null
        val zona = lok.zona ?: zonaHp
        return Hasil(HitungJadwalSholat.hitung(tanggal, lok.lat, lok.lon, zona), zona, Sumber.HITUNG_LOKAL)
    }

    /**
     * P2.1: seperti [untukTanggal], tetapi bila tidak ada lokasi sama sekali dipakai [JadwalPerkiraan] (kota
     * acuan zona waktu HP). Selalu ada jadwal lengkap, jadi kunci kartu selalu berlaku.
     */
    fun untukTanggalAtauPerkiraan(tanggal: LocalDate, zonaHp: ZoneId = ZoneId.systemDefault()): Hasil =
        untukTanggal(tanggal, zonaHp) ?: Hasil(JadwalPerkiraan.hitung(tanggal, zonaHp), zonaHp, Sumber.PERKIRAAN)

    /** Banyak tanggal tersimpan mulai [hariIni] (untuk memutuskan perlu tidaknya mengambil ulang). */
    fun jumlahHariKeDepan(hariIni: LocalDate): Int = baca()?.hari?.keys?.count { !it.isBefore(hariIni) } ?: 0

    internal data class Kalender(val lat: Double, val lon: Double, val zona: ZoneId, val metode: Int, val hari: Map<LocalDate, JadwalHari>)

    private fun baca(): Kalender? = prefs.getString(KEY_KALENDER, null)?.let { decode(it) }

    companion object {
        private const val KEY_KALENDER = "jadwal_sholat_tersimpan_v1"
        private const val KEY_LOKASI = "jadwal_sholat_lokasi_terakhir_v1"
        /** Jadwal dianggap untuk lokasi yang sama bila titiknya tidak lebih jauh dari ini. */
        const val RADIUS_KM = 15.0
        /** Simpan juga beberapa hari lalu: pencatatan lewat tengah malam masih butuh jadwal kemarin. */
        const val SIMPAN_HARI_LALU = 2L

        fun koordinatSah(lat: Double, lon: Double) =
            lat in -90.0..90.0 && lon in -180.0..180.0 && !(lat == 0.0 && lon == 0.0)

        fun jarakKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a = sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
            return 6371.0 * 2 * atan2(sqrt(a), sqrt(1 - a))
        }

        private fun zonaAtauNull(id: String): ZoneId? = runCatching { ZoneId.of(id) }.getOrNull()

        /** Baris 1: lat|lon|zona|metode; baris berikut: tanggal|imsak|subuh|terbit|dzuhur|ashar|maghrib|isya. */
        internal fun encode(k: Kalender): String = buildString {
            append("${k.lat}|${k.lon}|${k.zona.id}|${k.metode}")
            k.hari.toSortedMap().forEach { (t, j) ->
                append("\n$t|${j.imsak}|${j.subuh}|${j.terbit}|${j.dzuhur}|${j.ashar}|${j.maghrib}|${j.isya}")
            }
        }

        internal fun decode(teks: String): Kalender? = runCatching {
            val baris = teks.lines()
            val h = baris.first().split("|")
            val hari = baris.drop(1).mapNotNull { b ->
                val p = b.split("|")
                if (p.size != 8) return@mapNotNull null
                val t = runCatching { LocalDate.parse(p[0]) }.getOrNull() ?: return@mapNotNull null
                t to JadwalHari(p[1], p[2], p[3], p[4], p[5], p[6], p[7])
            }.toMap()
            Kalender(h[0].toDouble(), h[1].toDouble(), ZoneId.of(h[2]), h[3].toInt(), hari)
        }.getOrNull()
    }
}
