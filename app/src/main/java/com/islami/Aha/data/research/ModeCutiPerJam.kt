package com.islami.Aha.data.research

import android.content.SharedPreferences
import com.islami.Aha.data.jadwal.JadwalHari
import com.islami.Aha.data.jadwal.JendelaSholat
import java.time.LocalDate
import java.time.ZoneId

/**
 * Paket 2: Mode Cuti per jam. APLIKASI MENCATAT FAKTA (jam mulai haid, jam suci, jawaban pengguna);
 * hukum kasus batas diterapkan di skrip ekspor (kasus_batas_cuti hanya penanda).
 *
 * Status per waktu sholat dari jam mulai/suci:
 * - seluruh waktunya di dalam masa haid (sudah masuk)          -> udzur otomatis, kartu terkunci;
 * - haid mulai di tengah waktu yang belum dicatat              -> tanya "Sudah sempat sholat ...?";
 * - waktunya habis sebelum haid                                -> dibiarkan (inferensi ekspor);
 * - suci di tengah waktu                                       -> waktu itu terbuka; sholat pasangannya
 *   yang udzur (Dzuhur saat suci di waktu Ashar, Maghrib saat suci di waktu Isya) diberi penanda
 *   suci_di_tengah_waktu, tanpa memaksa pengguna;
 * - catatan yang sudah ada (mis. dikerjakan sebelum haid)      -> tidak pernah ditimpa.
 */
object ModeCutiPerJam {

    data class Periode(val id: String, val mulaiMs: Long, val selesaiMs: Long?) {
        /** Masih berlangsung pada [nowMs]? */
        fun berlangsung(nowMs: Long) = mulaiMs <= nowMs && (selesaiMs == null || selesaiMs > nowMs)
    }

    /**
     * Satu waktu sholat wajib pada satu tanggal ibadah, [mulaiMs, akhirMs). [jadwalBawaan]: batasnya
     * memakai jam bawaan aplikasi (tidak ada jadwal) -> baris udzurnya diberi jadwal_tidak_tersedia.
     */
    data class SlotWaktu(
        val tanggal: LocalDate,
        val detail: String,
        val mulaiMs: Long,
        val akhirMs: Long,
        val jadwalBawaan: Boolean = false
    )

    data class Rencana(
        /** Slot udzur otomatis -> kasus_batas_cuti (null atau suci_di_tengah_waktu). */
        val udzur: Map<SlotWaktu, String?>,
        /** Haid mulai di tengah waktu ini: pengguna ditanya (bila belum ada catatan). */
        val tanyaHaid: List<SlotWaktu>
    )

    const val HAID_DI_TENGAH_WAKTU = "haid_di_tengah_waktu"
    const val SUCI_DI_TENGAH_WAKTU = "suci_di_tengah_waktu"
    val KASUS_BATAS_CUTI = listOf(HAID_DI_TENGAH_WAKTU, SUCI_DI_TENGAH_WAKTU)

    /** Suci di waktu [key] -> sholat sebelumnya yang diperdebatkan (jamak). Madzhab acuan Syafi'i. */
    val PASANGAN_SUCI = mapOf(
        ResearchSchema.Detail.ASHAR to ResearchSchema.Detail.DZUHUR,
        ResearchSchema.Detail.ISYA to ResearchSchema.Detail.MAGHRIB
    )

    val LIMA_WAKTU = listOf(
        ResearchSchema.Detail.SUBUH, ResearchSchema.Detail.DZUHUR, ResearchSchema.Detail.ASHAR,
        ResearchSchema.Detail.MAGHRIB, ResearchSchema.Detail.ISYA
    )

    /**
     * Slot lima waktu pada [tanggal] dari jadwalnya (Isya sampai Subuh [besok]). [bawaan] / [besokBawaan]:
     * jadwal hari itu / besok adalah jam bawaan aplikasi (akhir Isya memakai Subuh besok).
     */
    fun slotHari(
        tanggal: LocalDate,
        jadwal: JadwalHari,
        zona: ZoneId,
        besok: JadwalHari?,
        bawaan: Boolean = false,
        besokBawaan: Boolean = false
    ): List<SlotWaktu> =
        LIMA_WAKTU.mapNotNull { d ->
            JendelaSholat.waktuSholat(d, tanggal, jadwal, zona, besok)?.let {
                SlotWaktu(tanggal, d, it.mulaiMs, it.akhirMs,
                    jadwalBawaan = bawaan || (d == ResearchSchema.Detail.ISYA && besokBawaan))
            }
        }

    fun rencana(periode: List<Periode>, slots: List<SlotWaktu>, nowMs: Long): Rencana {
        val udzur = linkedMapOf<SlotWaktu, String?>()
        val tanya = mutableListOf<SlotWaktu>()
        for (p in periode) {
            val selesai = p.selesaiMs ?: Long.MAX_VALUE
            for (s in slots) {
                if (s.mulaiMs > nowMs) continue // belum masuk: belum ada keputusan
                when {
                    // Seluruh waktunya di dalam masa haid.
                    s.mulaiMs >= p.mulaiMs && s.akhirMs <= selesai -> udzur.putIfAbsent(s, null)
                    // Haid mulai di tengah waktu (dan tidak suci lagi di waktu yang sama).
                    s.mulaiMs < p.mulaiMs && p.mulaiMs < s.akhirMs && p.mulaiMs <= nowMs && selesai >= s.akhirMs -> tanya += s
                }
            }
            // Suci di tengah waktu: pasangan yang udzur diberi penanda.
            val akhir = p.selesaiMs ?: continue
            for (s in slots) {
                if (!(s.mulaiMs < akhir && akhir < s.akhirMs)) continue
                val pasangan = PASANGAN_SUCI[s.detail] ?: continue
                val target = slots.firstOrNull { it.tanggal == s.tanggal && it.detail == pasangan } ?: continue
                if (target in udzur) udzur[target] = SUCI_DI_TENGAH_WAKTU
            }
        }
        return Rencana(udzur, tanya.distinct().filter { it !in udzur })
    }

    /**
     * Mode Cuti dimatikan dengan jam suci [periode].selesaiMs yang lebih awal dari sekarang: waktu sholat
     * yang sempat dilalui dalam keadaan suci (sudah masuk, belum habis saat suci) untuk pertanyaan
     * "Sejak suci jam X, sholat apa saja yang sudah dikerjakan?".
     */
    fun waktuSejakSuci(periode: Periode, slots: List<SlotWaktu>, nowMs: Long): List<SlotWaktu> {
        val suci = periode.selesaiMs ?: return emptyList()
        if (suci >= nowMs) return emptyList()
        return slots.filter { it.akhirMs > suci && it.mulaiMs <= nowMs }.sortedBy { it.mulaiMs }
    }

    /** Jam bawaan pertanyaan jam sholat: adzan, tapi tidak sebelum [palingAwal] (mis. jam suci). */
    fun jamBawaan(slot: SlotWaktu, palingAwal: Long? = null): Long = maxOf(slot.mulaiMs, palingAwal ?: slot.mulaiMs)
}

/**
 * Periode Mode Cuti di HP (prefs). Diunggah ke `users/{uid}/periode_cuti/{id}` hanya bila ikut
 * penelitian (lihat ResearchLogRepository.syncPeriodeCuti). Satu baris per periode:
 * `id|mulaiMs|selesaiMs atau kosong|terkirim(0/1)|jadwalBawaan(0/1)` (kolom terakhir boleh tidak ada:
 * baris versi Paket 2 awal).
 */
class PeriodeCutiStore(private val prefs: SharedPreferences) {

    /** [jadwalBawaan]: jam mulai / suci jatuh pada waktu yang batasnya memakai jam bawaan aplikasi. */
    data class Baris(val periode: ModeCutiPerJam.Periode, val terkirim: Boolean, val jadwalBawaan: Boolean = false)

    fun semua(): List<Baris> = decode(prefs.getString(KEY, null))

    fun periode(): List<ModeCutiPerJam.Periode> = semua().map { it.periode }

    fun aktif(): ModeCutiPerJam.Periode? = periode().lastOrNull { it.selesaiMs == null }

    /**
     * Mulai periode baru pada [mulaiMs]. Ditolak bila ada periode yang masih berlangsung, [mulaiMs] di
     * masa depan, atau tumpang tindih dengan periode sebelumnya. @return periode baru, atau null.
     */
    fun mulai(mulaiMs: Long, nowMs: Long = System.currentTimeMillis(), jadwalBawaan: Boolean = false): ModeCutiPerJam.Periode? {
        val ada = semua()
        if (ada.any { it.periode.selesaiMs == null }) return null
        if (mulaiMs > nowMs) return null
        if (ada.any { (it.periode.selesaiMs ?: Long.MAX_VALUE) > mulaiMs }) return null
        val p = ModeCutiPerJam.Periode(idUntuk(mulaiMs), mulaiMs, null)
        simpan(ada + Baris(p, terkirim = false, jadwalBawaan = jadwalBawaan))
        return p
    }

    /** Selesaikan periode yang berlangsung pada [selesaiMs] (mulai < selesai <= sekarang). */
    fun selesai(selesaiMs: Long, nowMs: Long = System.currentTimeMillis(), jadwalBawaan: Boolean = false): ModeCutiPerJam.Periode? {
        val ada = semua()
        val aktif = ada.lastOrNull { it.periode.selesaiMs == null } ?: return null
        if (selesaiMs <= aktif.periode.mulaiMs || selesaiMs > nowMs) return null
        val baru = aktif.periode.copy(selesaiMs = selesaiMs)
        simpan(ada.map {
            if (it.periode.id == baru.id) Baris(baru, terkirim = false, jadwalBawaan = it.jadwalBawaan || jadwalBawaan) else it
        })
        return baru
    }

    /** Batalkan periode (salah tekan): dihapus dari HP; dari server oleh pemanggil. */
    fun hapus(id: String) = simpan(semua().filterNot { it.periode.id == id }.also { hapusTertunda(id) })

    fun tandaiTerkirim(periode: ModeCutiPerJam.Periode) =
        simpan(semua().map { if (it.periode == periode) it.copy(terkirim = true) else it })

    fun tandaiBelumTerkirim() = simpan(semua().map { it.copy(terkirim = false) })

    /** id periode yang dihapus di HP tetapi belum terhapus di server. */
    fun hapusanTertunda(): Set<String> = prefs.getStringSet(KEY_HAPUS, emptySet())?.toSet() ?: emptySet()

    fun hapusanTerkirim(id: String) =
        prefs.edit().putStringSet(KEY_HAPUS, hapusanTertunda() - id).apply()

    private fun hapusTertunda(id: String) =
        prefs.edit().putStringSet(KEY_HAPUS, hapusanTertunda() + id).apply()

    fun bersihkan() = prefs.edit().remove(KEY).remove(KEY_HAPUS).apply()

    private fun simpan(baris: List<Baris>) =
        prefs.edit().putString(KEY, baris.sortedBy { it.periode.mulaiMs }.joinToString("\n") { encode(it) }).apply()

    companion object {
        const val KEY = "mode_cuti_periode_v1"
        private const val KEY_HAPUS = "mode_cuti_periode_hapus_v1"
        /** id dokumen Firestore: "cuti-{mulaiMs}" (cocok dengan pola di firestore.rules). */
        fun idUntuk(mulaiMs: Long) = "cuti-$mulaiMs"

        internal fun encode(b: Baris) =
            "${b.periode.id}|${b.periode.mulaiMs}|${b.periode.selesaiMs ?: ""}|${if (b.terkirim) 1 else 0}|${if (b.jadwalBawaan) 1 else 0}"

        internal fun decode(teks: String?): List<Baris> = teks.orEmpty().lines().mapNotNull { l ->
            val f = l.split("|")
            if (f.size !in 4..5) return@mapNotNull null
            val mulai = f[1].toLongOrNull() ?: return@mapNotNull null
            val selesai = f[2].takeIf { it.isNotEmpty() }?.let { it.toLongOrNull() ?: return@mapNotNull null }
            Baris(ModeCutiPerJam.Periode(f[0], mulai, selesai), f[3] == "1", f.getOrNull(4) == "1")
        }
    }
}
