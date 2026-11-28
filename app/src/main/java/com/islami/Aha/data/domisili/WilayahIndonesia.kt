package com.islami.Aha.data.domisili

import android.content.Context
import org.json.JSONObject

/**
 * Daftar provinsi -> kab/kota untuk pilihan domisili manual (izin lokasi ditolak). SATU sumber data:
 * `assets/wilayah/wilayah_indonesia.json`: daftar resmi Kemendagri (38 provinsi, seluruh kab/kota) beserta
 * titik pusat kab/kota untuk jadwal sholat (A3.3). Sumber & versi: README.md, bagian "Data wilayah";
 * dibangun ulang dengan tools/buat_wilayah.py. Kab/kota boleh berupa string (tanpa titik) atau objek
 * {nama, lat, lon}.
 */
data class WilayahIndonesia(
    val provinsi: List<Provinsi>,
    val sumber: String?
) {
    data class Provinsi(val nama: String, val kabkota: List<String>, val titik: Map<String, Titik> = emptyMap())

    /** Titik pusat kab/kota (derajat). Hanya untuk jadwal sholat di HP; tidak dikirim ke server. */
    data class Titik(val lat: Double, val lon: Double)

    fun titik(provinsi: String, kabkota: String): Titik? =
        this.provinsi.firstOrNull { it.nama == provinsi }?.titik?.get(kabkota)

    companion object {
        const val ASSET = "wilayah/wilayah_indonesia.json"
        /** Negara untuk pilihan manual: daftarnya hanya wilayah Indonesia. */
        const val NEGARA = "Indonesia"

        fun dariJson(teks: String): WilayahIndonesia {
            val o = JSONObject(teks)
            val arr = o.getJSONArray("provinsi")
            val daftar = (0 until arr.length()).map { i ->
                val p = arr.getJSONObject(i)
                val kab = p.getJSONArray("kabkota")
                val isi = (0 until kab.length()).mapNotNull { j ->
                    val o2 = kab.optJSONObject(j)
                    val nama = (o2?.optString("nama") ?: kab.optString(j)).trim()
                    val titik = o2?.takeIf { it.has("lat") && it.has("lon") && !it.isNull("lat") && !it.isNull("lon") }
                        ?.let { Titik(it.getDouble("lat"), it.getDouble("lon")) }
                    nama.takeIf { it.isNotEmpty() }?.let { it to titik }
                }
                Provinsi(
                    nama = p.getString("nama").trim(),
                    kabkota = isi.map { it.first },
                    titik = isi.mapNotNull { (n, t) -> t?.let { n to it } }.toMap()
                )
            }.filter { it.nama.isNotEmpty() && it.kabkota.isNotEmpty() }
            return WilayahIndonesia(
                provinsi = daftar,
                sumber = o.optString("sumber").takeIf { it.isNotBlank() }
            )
        }

        /** Gagal dibaca = daftar kosong (pemilih manual menampilkan pesan, aplikasi tetap jalan). */
        fun muat(context: Context): WilayahIndonesia = runCatching {
            context.assets.open(ASSET).bufferedReader().use { dariJson(it.readText()) }
        }.getOrElse { WilayahIndonesia(emptyList(), sumber = null) }
    }
}
