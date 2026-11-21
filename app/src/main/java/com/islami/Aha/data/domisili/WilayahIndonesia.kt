package com.islami.Aha.data.domisili

import android.content.Context
import org.json.JSONObject

/**
 * Daftar provinsi -> kab/kota untuk pilihan domisili manual (izin lokasi ditolak). SATU sumber data:
 * `assets/wilayah/wilayah_indonesia.json`. Isinya sekarang hanya contoh (ditandai `"contoh": true`);
 * daftar resmi BPS/Kemendagri menunggu persetujuan dosen dan izin unduh. Mengganti daftar cukup
 * dengan mengganti file itu; kode ini tidak perlu diubah.
 */
data class WilayahIndonesia(
    val provinsi: List<Provinsi>,
    /** true = data contoh, bukan daftar resmi (layar pemilih menampilkan penanda). */
    val contoh: Boolean,
    val sumber: String?
) {
    data class Provinsi(val nama: String, val kabkota: List<String>)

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
                Provinsi(
                    nama = p.getString("nama").trim(),
                    kabkota = (0 until kab.length()).map { kab.getString(it).trim() }.filter { it.isNotEmpty() }
                )
            }.filter { it.nama.isNotEmpty() && it.kabkota.isNotEmpty() }
            return WilayahIndonesia(
                provinsi = daftar,
                contoh = o.optBoolean("contoh", false),
                sumber = o.optString("sumber").takeIf { it.isNotBlank() }
            )
        }

        /** Gagal dibaca = daftar kosong (pemilih manual menampilkan pesan, aplikasi tetap jalan). */
        fun muat(context: Context): WilayahIndonesia = runCatching {
            context.assets.open(ASSET).bufferedReader().use { dariJson(it.readText()) }
        }.getOrElse { WilayahIndonesia(emptyList(), contoh = false, sumber = null) }
    }
}
