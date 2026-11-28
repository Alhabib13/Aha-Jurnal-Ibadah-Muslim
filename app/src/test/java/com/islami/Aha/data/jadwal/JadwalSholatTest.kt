package com.islami.Aha.data.jadwal

import com.islami.Aha.data.research.ResearchTime
import com.islami.Aha.testutil.FakeSharedPreferences
import com.islami.Aha.util.PrayerTimeApiService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.abs

class JadwalSholatTest {
    private val wib = ZoneId.of("Asia/Jakarta")
    private val hariIni = LocalDate.of(2026, 11, 20)

    private data class Contoh(val tanggal: String, val lat: Double, val lon: Double, val zona: String, val api: String)

    /** Nilai dari api.aladhan.com/v1/calendar, method=11 (sama dengan aplikasi), diambil 19 Nov 2026. */
    private val contohApi = listOf(
        Contoh("2026-11-01", -6.2088, 106.8456, "Asia/Jakarta", "03:56|04:06|05:26|11:36|14:53|17:46|18:58"),
        Contoh("2026-11-10", -6.2088, 106.8456, "Asia/Jakarta", "03:54|04:04|05:25|11:36|14:57|17:48|19:01"),
        Contoh("2026-11-20", -6.2088, 106.8456, "Asia/Jakarta", "03:53|04:03|05:26|11:38|15:02|17:51|19:05"),
        Contoh("2026-11-30", -6.2088, 106.8456, "Asia/Jakarta", "03:53|04:03|05:28|11:41|15:07|17:55|19:10"),
        Contoh("2026-06-01", 3.5952, 98.6722, "Asia/Jakarta", "04:40|04:50|06:14|12:23|15:49|18:33|19:47"),
        Contoh("2026-06-10", 3.5952, 98.6722, "Asia/Jakarta", "04:41|04:51|06:15|12:25|15:52|18:35|19:50"),
        Contoh("2026-06-20", 3.5952, 98.6722, "Asia/Jakarta", "04:42|04:52|06:17|12:27|15:54|18:37|19:52"),
        Contoh("2026-06-30", 3.5952, 98.6722, "Asia/Jakarta", "04:45|04:55|06:19|12:29|15:55|18:39|19:54"),
        Contoh("2026-12-01", -0.9471, 119.8707, "Asia/Makassar", "04:11|04:21|05:44|11:49|15:15|17:55|19:09"),
        Contoh("2026-12-10", -0.9471, 119.8707, "Asia/Makassar", "04:14|04:24|05:48|11:53|15:19|17:58|19:13"),
        Contoh("2026-12-20", -0.9471, 119.8707, "Asia/Makassar", "04:18|04:28|05:53|11:58|15:24|18:03|19:19"),
        Contoh("2026-12-31", -0.9471, 119.8707, "Asia/Makassar", "04:24|04:34|05:58|12:03|15:29|18:09|19:24"),
    )

    private fun menit(hhmm: String) = LocalTime.parse(hhmm).let { it.hour * 60 + it.minute }

    @Test
    fun `hitungan lokal sama dengan API maksimal 1 menit (Jakarta, Medan, Palu)`() {
        for (c in contohApi) {
            val j = HitungJadwalSholat.hitung(LocalDate.parse(c.tanggal), c.lat, c.lon, ZoneId.of(c.zona))
            val hitung = listOf(j.imsak, j.subuh, j.terbit, j.dzuhur, j.ashar, j.maghrib, j.isya)
            c.api.split("|").zip(hitung).forEach { (api, lokal) ->
                assertTrue("${c.tanggal} ${c.zona}: API $api vs lokal $lokal", abs(menit(api) - menit(lokal)) <= 1)
            }
            assertTrue(j.lengkap())
        }
    }

    @Test
    fun `kalender API diurai per tanggal, akhiran zona dibuang, zona dari meta`() {
        val payload = """
            {"code":200,"data":[
              {"timings":{"Fajr":"04:06 (WIB)","Sunrise":"05:26 (WIB)","Dhuhr":"11:36 (WIB)","Asr":"14:53 (WIB)",
                "Maghrib":"17:46 (WIB)","Isha":"18:58 (WIB)","Imsak":"03:56 (WIB)"},
               "date":{"gregorian":{"date":"01-11-2026"}},"meta":{"timezone":"Asia/Jakarta"}},
              {"timings":{"Fajr":"","Sunrise":"05:26 (WIB)","Dhuhr":"11:36 (WIB)","Asr":"14:53 (WIB)",
                "Maghrib":"17:46 (WIB)","Isha":"18:58 (WIB)","Imsak":"03:56 (WIB)"},
               "date":{"gregorian":{"date":"02-11-2026"}},"meta":{"timezone":"Asia/Jakarta"}}
            ]}
        """.trimIndent()
        val (zona, hari) = PrayerTimeApiService.parseKalender(payload)!!
        assertEquals(wib, zona)
        assertEquals(setOf(LocalDate.of(2026, 11, 1)), hari.keys) // 2 Nov tidak lengkap: dibuang
        val j = hari.getValue(LocalDate.of(2026, 11, 1))
        assertEquals(listOf("03:56", "04:06", "05:26", "11:36", "14:53", "17:46", "18:58"),
            listOf(j.imsak, j.subuh, j.terbit, j.dzuhur, j.ashar, j.maghrib, j.isya))
        assertNull(PrayerTimeApiService.parseKalender("{\"code\":200}"))
        assertNull(PrayerTimeApiService.parseKalender("bukan json"))
    }

    private fun jadwal(subuh: String = "04:03") = JadwalHari("03:53", subuh, "05:26", "11:38", "15:02", "17:51", "19:05")

    @Test
    fun `urutan sumber - tersimpan, lalu hitung lokal dari lokasi terakhir, lalu tidak ada`() {
        val prefs = FakeSharedPreferences()
        val store = JadwalSholatTersimpan(prefs)
        // Belum pernah ada lokasi maupun jadwal: semua sumber gagal.
        assertNull(store.untukTanggal(hariIni, wib))

        store.catatLokasi(-6.2088, 106.8456)
        val lokal = store.untukTanggal(hariIni, wib)!!
        assertEquals(JadwalSholatTersimpan.Sumber.HITUNG_LOKAL, lokal.sumber)
        assertEquals(wib, lokal.zona)

        store.simpanKalender(-6.2088, 106.8456, wib, 11, mapOf(hariIni to jadwal("04:01")), hariIni)
        val simpan = store.untukTanggal(hariIni, wib)!!
        assertEquals(JadwalSholatTersimpan.Sumber.TERSIMPAN, simpan.sumber)
        assertEquals("04:01", simpan.jadwal.subuh)
        // Tanggal yang tidak tersimpan: kembali ke hitungan lokal.
        assertEquals(JadwalSholatTersimpan.Sumber.HITUNG_LOKAL, store.untukTanggal(hariIni.plusDays(40), wib)!!.sumber)
        // Bertahan setelah aplikasi dibuka ulang (dibaca dari penyimpanan).
        assertEquals("04:01", JadwalSholatTersimpan(prefs).tersimpan(hariIni)!!.jadwal.subuh)
    }

    @Test
    fun `pindah kota - jadwal tersimpan kota lama tidak dipakai`() {
        val store = JadwalSholatTersimpan(FakeSharedPreferences())
        store.simpanKalender(-6.2088, 106.8456, wib, 11, mapOf(hariIni to jadwal()), hariIni)
        store.catatLokasi(-7.2575, 112.7521) // Surabaya, ~660 km
        assertNull(store.tersimpan(hariIni))
        assertEquals(JadwalSholatTersimpan.Sumber.HITUNG_LOKAL, store.untukTanggal(hariIni, wib)!!.sumber)
        // Masih di kota yang sama (geser < 15 km): jadwal tersimpan tetap dipakai, zona API dipertahankan.
        val store2 = JadwalSholatTersimpan(FakeSharedPreferences())
        store2.simpanKalender(-6.2088, 106.8456, wib, 11, mapOf(hariIni to jadwal()), hariIni)
        store2.catatLokasi(-6.25, 106.80)
        assertNotNull(store2.tersimpan(hariIni))
        assertEquals(wib, store2.lokasiTerakhir()!!.zona)
    }

    @Test
    fun `kalender digabung untuk lokasi sama dan tanggal lama dibuang`() {
        val store = JadwalSholatTersimpan(FakeSharedPreferences())
        val awal = (0L..29L).associate { hariIni.plusDays(it) to jadwal() }
        store.simpanKalender(-6.2088, 106.8456, wib, 11, awal, hariIni)
        assertEquals(30, store.jumlahHariKeDepan(hariIni))
        // 5 hari kemudian: diambil lagi 30 hari; yang lebih dari 2 hari lalu dibuang.
        val nanti = hariIni.plusDays(5)
        store.simpanKalender(-6.2088, 106.8456, wib, 11, (0L..29L).associate { nanti.plusDays(it) to jadwal() }, nanti)
        assertEquals(30, store.jumlahHariKeDepan(nanti))
        assertNull(store.tersimpan(nanti.minusDays(3)))
        assertNotNull(store.tersimpan(nanti.minusDays(2)))
    }

    @Test
    fun `koordinat tidak sah diabaikan`() {
        val store = JadwalSholatTersimpan(FakeSharedPreferences())
        store.catatLokasi(0.0, 0.0)
        store.catatLokasi(120.0, 10.0)
        assertNull(store.lokasiTerakhir())
    }

    @Test
    fun `selisih memakai zona jadwal - emulator zona Amerika dengan jadwal Jakarta`() {
        // Kasus temuan 2: HP ber-zona -08:00 mencatat Isya Jakarta. Dulu jam HP (01:41 PST) dibandingkan
        // langsung dengan "19:05" sehingga -1014 menit. Sekarang adzan dijadikan instan WIB dulu.
        val pst = ZoneId.of("America/Los_Angeles")
        val dicatat = LocalDateTime.parse("2026-11-20T05:00").atZone(pst).toInstant().toEpochMilli() // 20:00 WIB
        assertEquals(55, ResearchTime.selisihMenitDariAdzan(dicatat, "2026-11-20", "19:05", wib, pst))
    }
}
