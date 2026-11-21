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
    fun `store - GPS diperbarui seminggu sekali, manual digantikan GPS bila izin ada`() {
        val store = DomisiliStore(FakeSharedPreferences())
        val t0 = 1_000_000_000_000L
        assertTrue(store.perluPerbaruiGps(t0))
        store.simpan(Domisili("Kota Kediri", "Jawa Timur", "Indonesia", ResearchSchema.Profil.SUMBER_GPS, t0))
        assertFalse(store.perluPerbaruiGps(t0 + DomisiliStore.INTERVAL_GPS_MS - 1))
        assertTrue(store.perluPerbaruiGps(t0 + DomisiliStore.INTERVAL_GPS_MS))
        assertTrue(store.perluPerbaruiGps(t0 - 1)) // jam HP mundur
        store.simpan(Domisili("Kota Malang", "Jawa Timur", "Indonesia", ResearchSchema.Profil.SUMBER_MANUAL, t0))
        assertTrue(store.perluPerbaruiGps(t0 + 1))
        assertEquals("Kota Malang, Jawa Timur", store.baca()!!.label)
        store.hapus()
        assertNull(store.baca())
    }

    @Test
    fun `file wilayah - terbaca, dan masih DITANDAI CONTOH (ganti dengan data resmi BPS-Kemendagri)`() {
        val f = File("src/main/assets/${WilayahIndonesia.ASSET}")
        val w = WilayahIndonesia.dariJson(f.readText())
        assertTrue(w.provinsi.isNotEmpty())
        assertTrue(w.provinsi.all { p -> p.kabkota.isNotEmpty() && p.kabkota.all { it.startsWith("Kabupaten ") || it.startsWith("Kota ") } })
        // Tes ini sengaja menjaga penanda: selama datanya contoh, layar pemilih menampilkan "DATA CONTOH".
        // Saat data resmi masuk, ubah "contoh" menjadi false dan sesuaikan baris ini.
        assertTrue(w.contoh)
    }

    @Test
    fun `json - provinsi tanpa kab_kota dibuang, contoh bawaan false`() {
        val w = WilayahIndonesia.dariJson(
            """{"provinsi":[{"nama":"A","kabkota":["Kota X"," "]},{"nama":"B","kabkota":[]}]}"""
        )
        assertEquals(listOf("A"), w.provinsi.map { it.nama })
        assertEquals(listOf("Kota X"), w.provinsi.single().kabkota)
        assertFalse(w.contoh)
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
