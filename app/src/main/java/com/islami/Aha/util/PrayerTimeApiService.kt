package com.islami.Aha.util

import android.util.Log
import com.google.firebase.crashlytics.FirebaseCrashlytics
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.io.IOException
import java.util.Locale

object PrayerTimeApiService {
    private const val TAG = "PrayerTimeApiService"
    private const val BASE_URL = "https://api.aladhan.com/v1/timings"
    const val METHOD_ID = 11 // Kemenag-like regional method for Indonesia
    private val DATE_FORMATTER = DateTimeFormatter.ofPattern("dd-MM-yyyy", Locale.ROOT)

    data class FardhuTimes(
        val imsak: String,
        val subuh: String,
        val dzuhur: String,
        val ashar: String,
        val maghrib: String,
        val isya: String,
        /** Matahari terbit (akhir waktu Subuh). Bukan waktu sholat. */
        val terbit: String = ""
    )

    sealed class FetchResult {
        data class Success(val times: FardhuTimes) : FetchResult()
        data class Failure(val userMessage: String) : FetchResult()
    }

    fun fetchTodayFardhuTimes(latitude: Double, longitude: Double): FardhuTimes? {
        return when (val result = fetchTodayFardhuTimesResult(latitude, longitude)) {
            is FetchResult.Success -> result.times
            is FetchResult.Failure -> null
        }
    }

    fun fetchTodayFardhuTimesResult(latitude: Double, longitude: Double): FetchResult {
        val date = LocalDate.now().format(DATE_FORMATTER)
        val url =
            "$BASE_URL/$date?latitude=$latitude&longitude=$longitude&method=$METHOD_ID"
        val connection = (URL(url).openConnection() as? HttpURLConnection)
            ?: return FetchResult.Failure("Sinkron jadwal gagal: koneksi API tidak tersedia.")
        return try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000

            val responseCode = connection.responseCode
            if (responseCode !in 200..299) {
                return FetchResult.Failure(
                    "Sinkron jadwal gagal: server API merespons kode $responseCode."
                )
            }
            val payload = connection.inputStream.bufferedReader().use { it.readText() }
            val root = JSONObject(payload)
            val timings = root.optJSONObject("data")?.optJSONObject("timings")
                ?: return FetchResult.Failure(
                    "Sinkron jadwal gagal: format data API tidak valid."
                )

            val times = FardhuTimes(
                imsak = normalize(timings.optString("Imsak").ifBlank { timings.optString("Fajr") }),
                subuh = normalize(timings.optString("Fajr")),
                dzuhur = normalize(timings.optString("Dhuhr")),
                ashar = normalize(timings.optString("Asr")),
                maghrib = normalize(timings.optString("Maghrib")),
                isya = normalize(timings.optString("Isha")),
                terbit = normalize(timings.optString("Sunrise"))
            )
            if (
                times.subuh.isBlank() ||
                times.dzuhur.isBlank() ||
                times.ashar.isBlank() ||
                times.maghrib.isBlank() ||
                times.isya.isBlank()
            ) {
                return FetchResult.Failure(
                    "Sinkron jadwal gagal: data waktu sholat dari API belum lengkap."
                )
            }
            FetchResult.Success(times)
        } catch (e: SocketTimeoutException) {
            Log.e(TAG, "Timed out fetching prayer times", e)
            runCatching { com.islami.Aha.util.logCrashlyticsSafe(e) }
            FetchResult.Failure("Sinkron jadwal gagal: API timeout, coba lagi.")
        } catch (e: UnknownHostException) {
            Log.e(TAG, "Host resolution failed", e)
            runCatching { com.islami.Aha.util.logCrashlyticsSafe(e) }
            FetchResult.Failure("Sinkron jadwal gagal: internet tidak tersedia.")
        } catch (e: IOException) {
            Log.e(TAG, "I/O failure fetching prayer times", e)
            runCatching { com.islami.Aha.util.logCrashlyticsSafe(e) }
            FetchResult.Failure("Sinkron jadwal gagal: koneksi jaringan bermasalah.")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to fetch prayer times", e)
            runCatching { com.islami.Aha.util.logCrashlyticsSafe(e) }
            FetchResult.Failure("Sinkron jadwal gagal: terjadi kendala pada layanan jadwal.")
        } finally {
            connection.disconnect()
        }
    }

    // ---------- kalender (A3: jadwal 30 hari ke depan disimpan di HP) ----------

    private const val CALENDAR_URL = "https://api.aladhan.com/v1/calendar"

    sealed class KalenderResult {
        /** [zona] = zona waktu lokasi menurut API (mis. Asia/Jakarta); jam jadwal berlaku di zona itu. */
        data class Success(val zona: java.time.ZoneId, val hari: Map<LocalDate, com.islami.Aha.data.jadwal.JadwalHari>) : KalenderResult()
        data class Failure(val userMessage: String) : KalenderResult()
    }

    /**
     * Jadwal [hariIni] sampai [jumlahHari] - 1 hari ke depan (endpoint kalender bulanan, 1-2
     * permintaan). Hanya Success bila jadwal [hariIni] ada dan lengkap.
     */
    fun fetchKalenderResult(latitude: Double, longitude: Double, hariIni: LocalDate, jumlahHari: Int = 30): KalenderResult {
        val akhir = hariIni.plusDays((jumlahHari - 1).toLong())
        val bulan = generateSequence(java.time.YearMonth.from(hariIni)) { it.plusMonths(1) }
            .takeWhile { !it.isAfter(java.time.YearMonth.from(akhir)) }.toList()
        val semua = mutableMapOf<LocalDate, com.islami.Aha.data.jadwal.JadwalHari>()
        var zona: java.time.ZoneId? = null
        for (ym in bulan) {
            val url = "$CALENDAR_URL/${ym.year}/${ym.monthValue}?latitude=$latitude&longitude=$longitude&method=$METHOD_ID"
            val payload = when (val r = ambil(url)) {
                is Ambil.Isi -> r.teks
                is Ambil.Gagal -> return KalenderResult.Failure(r.pesan)
            }
            val hasil = parseKalender(payload)
                ?: return KalenderResult.Failure("Sinkron jadwal gagal: format data API tidak valid.")
            zona = zona ?: hasil.first
            semua += hasil.second
        }
        val rentang = semua.filterKeys { !it.isBefore(hariIni) && !it.isAfter(akhir) }
        if (rentang[hariIni]?.lengkap() != true || zona == null) {
            return KalenderResult.Failure("Sinkron jadwal gagal: data waktu sholat dari API belum lengkap.")
        }
        return KalenderResult.Success(zona, rentang)
    }

    /** Isi respons /v1/calendar -> (zona, jadwal per tanggal). Null bila formatnya tidak dikenali. */
    internal fun parseKalender(payload: String): Pair<java.time.ZoneId, Map<LocalDate, com.islami.Aha.data.jadwal.JadwalHari>>? =
        runCatching {
            val data = JSONObject(payload).getJSONArray("data")
            var zona: java.time.ZoneId? = null
            val hari = mutableMapOf<LocalDate, com.islami.Aha.data.jadwal.JadwalHari>()
            for (i in 0 until data.length()) {
                val item = data.getJSONObject(i)
                val t = item.getJSONObject("timings")
                val tanggal = LocalDate.parse(item.getJSONObject("date").getJSONObject("gregorian").getString("date"), DATE_FORMATTER)
                zona = zona ?: runCatching { java.time.ZoneId.of(item.getJSONObject("meta").getString("timezone")) }.getOrNull()
                val subuh = normalize(t.optString("Fajr"))
                val j = com.islami.Aha.data.jadwal.JadwalHari(
                    imsak = normalize(t.optString("Imsak")).ifBlank { subuh },
                    subuh = subuh,
                    terbit = normalize(t.optString("Sunrise")),
                    dzuhur = normalize(t.optString("Dhuhr")),
                    ashar = normalize(t.optString("Asr")),
                    maghrib = normalize(t.optString("Maghrib")),
                    isya = normalize(t.optString("Isha"))
                )
                if (j.lengkap()) hari[tanggal] = j
            }
            (zona ?: return@runCatching null) to hari
        }.getOrNull()

    private sealed class Ambil {
        data class Isi(val teks: String) : Ambil()
        data class Gagal(val pesan: String) : Ambil()
    }

    private fun ambil(url: String): Ambil {
        val connection = (runCatching { URL(url).openConnection() as? HttpURLConnection }.getOrNull())
            ?: return Ambil.Gagal("Sinkron jadwal gagal: koneksi API tidak tersedia.")
        return try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            val code = connection.responseCode
            if (code !in 200..299) return Ambil.Gagal("Sinkron jadwal gagal: server API merespons kode $code.")
            Ambil.Isi(connection.inputStream.bufferedReader().use { it.readText() })
        } catch (e: SocketTimeoutException) {
            Log.e(TAG, "Timed out fetching prayer calendar", e)
            Ambil.Gagal("Sinkron jadwal gagal: API timeout, coba lagi.")
        } catch (e: UnknownHostException) {
            Ambil.Gagal("Sinkron jadwal gagal: internet tidak tersedia.")
        } catch (e: IOException) {
            Log.e(TAG, "I/O failure fetching prayer calendar", e)
            Ambil.Gagal("Sinkron jadwal gagal: koneksi jaringan bermasalah.")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to fetch prayer calendar", e)
            runCatching { com.islami.Aha.util.logCrashlyticsSafe(e) }
            Ambil.Gagal("Sinkron jadwal gagal: terjadi kendala pada layanan jadwal.")
        } finally {
            connection.disconnect()
        }
    }

    private fun normalize(value: String): String {
        return value.substringBefore(" ").trim()
    }
}
