package com.islami.Aha.data.domisili

import com.islami.Aha.data.research.ResearchSchema
import com.islami.Aha.testutil.FakeSharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DomisiliTest {

    @Test
    fun `reverse geocoding - nama kab_kota dibakukan, tanpa koordinat`() {
        val d = DomisiliAlamat.dariAlamat("Kediri Regency", "Pare", "East Java", "Indonesia", 1000L)!!
        assertEquals("Kabupaten Kediri", d.kabkota)
        assertEquals("East Java", d.provinsi)
        assertEquals("Indonesia", d.negara)
        assertEquals(ResearchSchema.Profil.SUMBER_GPS, d.sumber)
        assertEquals("Kota Kediri", DomisiliAlamat.normalisasiKabKota("Kediri City"))
        assertEquals("Kabupaten Kediri", DomisiliAlamat.normalisasiKabKota("Kab. Kediri"))
        assertEquals("Kabupaten Kediri", DomisiliAlamat.normalisasiKabKota("kabupaten  Kediri"))
        assertEquals("Kota Kediri", DomisiliAlamat.normalisasiKabKota("Kota Kediri"))
        assertEquals("Kediri", DomisiliAlamat.normalisasiKabKota("Kediri"))
        assertEquals("Jawa Timur", DomisiliAlamat.normalisasiProvinsi("Provinsi Jawa Timur"))
    }

    @Test
    fun `subAdminArea kosong memakai locality, semua kosong = null`() {
        assertEquals("Kota Surabaya", DomisiliAlamat.dariAlamat(null, "Surabaya City", "Jawa Timur", "Indonesia", 0)!!.kabkota)
        assertNull(DomisiliAlamat.dariAlamat(" ", null, "", null, 0))
        assertEquals(100, DomisiliAlamat.normalisasiKabKota("x".repeat(150)).length)
    }

    @Test
    fun `store - GPS diperbarui seminggu sekali, pilihan manual tidak ditimpa otomatis`() {
        val store = DomisiliStore(FakeSharedPreferences())
        val t0 = 1_000_000_000_000L
        assertTrue(store.perluPerbaruiGps(t0))
        store.simpan(Domisili("Kota Kediri", "Jawa Timur", "Indonesia", ResearchSchema.Profil.SUMBER_GPS, t0))
        assertFalse(store.perluPerbaruiGps(t0 + DomisiliStore.INTERVAL_GPS_MS - 1))
        assertTrue(store.perluPerbaruiGps(t0 + DomisiliStore.INTERVAL_GPS_MS))
        assertTrue(store.perluPerbaruiGps(t0 - 1)) // jam HP mundur
        store.simpan(Domisili("Kota Malang", "Jawa Timur", "Indonesia", ResearchSchema.Profil.SUMBER_MANUAL, t0))
        assertFalse(store.perluPerbaruiGps(t0 + 1))
        assertFalse(store.perluPerbaruiGps(t0 + 10 * DomisiliStore.INTERVAL_GPS_MS))
        assertEquals("Kota Malang, Jawa Timur", store.baca()!!.label)
        // Negara dari jaringan saja: GPS boleh melengkapinya.
        store.simpan(Domisili(null, null, "Indonesia", ResearchSchema.Profil.SUMBER_JARINGAN, t0))
        assertTrue(store.perluPerbaruiGps(t0 + 1))
        store.hapus()
        assertNull(store.baca())
    }

    @Test
    fun `file wilayah resmi - 38 provinsi, 514 kab_kota, semuanya bertitik pusat di Indonesia`() {
        val teks = File("src/main/assets/${WilayahIndonesia.ASSET}").readText()
        val w = WilayahIndonesia.dariJson(teks)
        assertEquals(38, w.provinsi.size)
        assertEquals(514, w.provinsi.sumOf { it.kabkota.size })
        assertTrue(w.provinsi.all { p -> p.kabkota.all { it.startsWith("Kabupaten ") || it.startsWith("Kota ") } })
        assertTrue(w.provinsi.all { p -> p.kabkota.all { it in p.titik } })
        assertTrue(w.provinsi.flatMap { it.titik.values }.all { it.lat in -11.5..6.5 && it.lon in 94.5..141.5 })
        assertTrue(w.provinsi.all { p -> p.kabkota.size == p.kabkota.toSet().size }) // tanpa nama ganda per provinsi
        assertFalse(teks.contains("\"contoh\""))
        assertTrue(w.sumber!!.contains("v2026.11"))
        val kediri = w.titik("Jawa Timur", "Kota Kediri")!!
        assertEquals(-7.81, kediri.lat, 0.05)
        assertEquals(112.01, kediri.lon, 0.05)
        assertEquals(123.54, w.titik("Sulawesi Tenggara", "Kabupaten Wakatobi")!!.lon, 0.05) // dikoreksi
    }

    @Test
    fun `json - provinsi tanpa kab_kota dibuang, kab_kota string atau objek bertitik`() {
        val w = WilayahIndonesia.dariJson(
            """{"provinsi":[{"nama":"A","kabkota":["Kota X"," ",{"nama":"Kota Y","lat":-7.5,"lon":112.5},{"nama":"Kota Z","lat":null,"lon":null}]},{"nama":"B","kabkota":[]}]}"""
        )
        assertEquals(listOf("A"), w.provinsi.map { it.nama })
        assertEquals(listOf("Kota X", "Kota Y", "Kota Z"), w.provinsi.single().kabkota)
        assertEquals(WilayahIndonesia.Titik(-7.5, 112.5), w.titik("A", "Kota Y"))
        assertNull(w.titik("A", "Kota X"))
        assertNull(w.titik("A", "Kota Z"))
    }

    @Test
    fun `izin lokasi ditolak - negara dari kode SIM atau jaringan`() {
        val d = DomisiliAlamat.dariKodeNegara("id", 5L)!!
        assertEquals("Indonesia", d.negara)
        assertNull(d.kabkota)
        assertNull(d.provinsi)
        assertEquals(ResearchSchema.Profil.SUMBER_JARINGAN, d.sumber)
        assertEquals("Malaysia", DomisiliAlamat.dariKodeNegara(" MY ", 5L)!!.negara)
        assertNull(DomisiliAlamat.dariKodeNegara("", 5L))
        assertNull(DomisiliAlamat.dariKodeNegara(null, 5L))
        assertNull(DomisiliAlamat.dariKodeNegara("idn", 5L))
    }
}
