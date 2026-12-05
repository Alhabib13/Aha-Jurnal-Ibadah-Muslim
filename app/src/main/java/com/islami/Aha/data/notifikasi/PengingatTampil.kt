package com.islami.Aha.data.notifikasi

import android.content.Context
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 1.3.1: satu pengingat jadwal (alarm adzan/pengingat harian) hanya tampil SEKALI per hari, walau
 * datang dari dua jalur: alarm lokal dan cadangan dari server (FCM, lihat functions/). Siapa yang
 * lebih dulu [klaim] menampilkan, yang lain diam.
 *
 * Disimpan di prefs biasa: satu kunci per pengingat berisi tanggal terakhir yang sudah tampil.
 */
object PengingatTampil {
    private const val PREFS = "aha_pengingat_tampil"

    /** Pesan server yang datang lebih lambat dari ini setelah jadwalnya dianggap basi (HP baru online). */
    const val BATAS_TERLAMBAT_MS = 30L * 60 * 1000

    private val kunci = Any()

    /** Aturan murni: boleh tampil bila tanggal terakhir yang tercatat bukan [tanggal]. */
    fun bolehTampil(tercatat: String?, tanggal: String): Boolean = tercatat != tanggal

    /** true = belum tampil hari [tanggal] dan sekarang dicatat sudah tampil; false = sudah tampil. */
    fun klaim(context: Context, idPengingat: String, tanggal: String): Boolean = synchronized(kunci) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!bolehTampil(prefs.getString(idPengingat, null), tanggal)) return false
        prefs.edit().putString(idPengingat, tanggal).commit()
        true
    }

    fun sudahTampil(context: Context, idPengingat: String, tanggal: String): Boolean =
        !bolehTampil(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(idPengingat, null), tanggal)

    /** Tanggal ibadah (yyyy-MM-dd, zona HP) dari waktu kirim; sama dengan kunci tanggal alarm lokal. */
    fun tanggalDari(waktuKirimMs: Long, zona: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(waktuKirimMs).atZone(zona).toLocalDate()
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT))

    /** Pesan server masih layak ditampilkan pada [sekarangMs]? (tidak dari masa depan jauh, tidak basi) */
    fun pesanMasihBerlaku(waktuKirimMs: Long, sekarangMs: Long): Boolean =
        sekarangMs - waktuKirimMs in -5L * 60 * 1000..BATAS_TERLAMBAT_MS
}
