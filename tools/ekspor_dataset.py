#!/usr/bin/env python3
"""
Ekspor dataset penelitian dari Firestore (HANYA MEMBACA; tidak menulis apa pun ke server).

Responden = pemilik users/{uid} yang berisi disetujui_pada, TIDAK berisi ditarik_pada, bukan jenis_build = debug, dan tidak ada di
AKUN_DIKECUALIKAN (akun uji / peneliti). Responden lain beserta seluruh lognya dibuang.

Keluaran (folder ekspor/, diabaikan git karena berisi data responden), mengikuti
Contoh_Dataset_Aha_2_Responden.xlsx dan Kamus_Variabel_Dataset_Aha.xlsx (Paket 4):
  dataset_aha.xlsx   lembar Dataset_Mingguan, Ringkasan_Bulanan, Biodata, Log_Ibadah, Periode_Cuti,
                     Keterangan; setiap lembar tabel Excel bergaris
  <lembar>.csv       isi yang sama per lembar (UTF-8 dengan BOM, terbuka langsung di Excel)
  logs_dengan_inferensi.csv  Log_Ibadah + baris "tidak" hasil penyimpulan (kolom asal), lihat
                             inferensi_tidak(): keputusan B dan 4.4 (bahan tambahan, bukan fitur)
  ringkasan.txt      responden lolos/ditolak & alasannya, syarat dataset, kekosongan field, aturan fiqih

SYARAT DATASET: pengguna (Biodata.memenuhi_syarat) = menyetujui & belum ditarik, umur >= 18, negara
Indonesia, login bukan anonim. Biodata.status_syarat membedakan yang tidak memenuhi:
  memenuhi       = memenuhi_syarat ya;
  belum_lengkap  = hanya kurang data yang bisa dilengkapi nanti (domisili kosong, akun anonim, jenis akun
                   tidak diketahui, umur kosong tanpa rentang); peserta anonim memang diizinkan;
  tidak_memenuhi = umur < 18 atau rentang 15-18, negara bukan Indonesia, akun dihapus, dst.
Minggu (Dataset_Mingguan.masuk_dataset) = hari_aktif >= 4 dan status_syarat memenuhi ATAU belum_lengkap
(bawaan); dengan --hanya-lengkap: hanya memenuhi. Baris yang tidak masuk tetap ditulis dengan penandanya.

MINGGU PENELITIAN (A1): Senin 00:00 s.d. Minggu 23:59 waktu lokal pengguna. Kolom `tanggal` sudah
tanggal lokal HP, jadi minggu_ke = ((tanggal - mulai).days // 7) + 1. Dengan --mulai (harus Senin) dan
--minggu N hanya log dalam [mulai, mulai + 7N hari) yang dipakai. Tanpa --mulai, minggu ke-1 dimulai
Senin dari tanggal log paling awal dan semua log dipakai.

FITUR MINGGUAN: definisinya sama dengan rumus di Contoh_Dataset (lihat fitur_mingguan()), dengan koreksi:
  - rata_selisih_<waktu> hanya dari catatan keterangan_waktu = tepat_waktu DAN sumber_pencatatan = buka_aplikasi
    (1.3.0: notifikasi baru bertanya >= 25 menit setelah adzan, jadi jam catatan dari notifikasi bukan jam sholat);
    banyaknya catatan yang dipakai di jumlah_catatan_selisih;
  - proporsi_berjamaah: pembaginya sholat wajib dikerjakan yang cara_sholat-nya terisi (semua sumber);
  - proporsi_masjid: sama, tetapi hanya catatan buka_aplikasi (tombol "Berjamaah" di notifikasi menebak tempatnya);
  - jumlah_checklist = catatan yang ditekan pengguna (tanpa udzur dan tanpa baris hasil aturan fiqih).
  Hari tanpa catatan = tidak diketahui, BUKAN tidak dikerjakan (A4).

ATURAN FIQIH kasus batas Mode Cuti: satu tempat saja, lihat TERAPKAN_ATURAN_KASUS_BATAS di bawah
(nonaktif: --tanpa-aturan-cuti).

UDZUR LAMA: baris udzur versi lama (sumber null) diberi sumber otomatis_mode_cuti (isi_sumber_udzur).

Autentikasi: token akses Google dari variabel lingkungan AHA_ACCESS_TOKEN bila ada; selain itu memakai
login Firebase CLI di komputer ini (`firebase login`).

Pemakaian:
  python tools/ekspor_dataset.py                                 # ke ekspor/dataset_<waktu>/
  python tools/ekspor_dataset.py --keluar D:/x                   # ke folder lain
  python tools/ekspor_dataset.py --mulai 2026-11-23 --minggu 4   # hanya 4 minggu penelitian
  python tools/ekspor_dataset.py --tanpa-aturan-cuti             # tanpa aturan fiqih kasus batas
  python tools/ekspor_dataset.py --hanya-lengkap                 # minggu peserta belum_lengkap tidak masuk
"""
import argparse
import csv
import datetime
import json
import os
import sys
import urllib.error
import urllib.parse
import urllib.request

import xlsx_sederhana

PROJECT = "aha-jurnal-ibadah-muslim"

# Akun yang TIDAK boleh masuk dataset (akun uji, akun peneliti). Salin juga ke AKUN_DIKECUALIKAN di
# functions/ajakan.js (ajakan harian tidak dikirim ke akun ini).
AKUN_DIKECUALIKAN = {
    "CGaucK5NM1W8rfpSUjn4h5Q3YSv1": "akun uji penelitian (akun Google di HP uji Mi 10T Pro)",
    "wFx2J0kZoIfNjWwbJF0pZx2I5qw2": "HP peneliti (Xiaomi, akun tanpa login)",
    "XeBUPqWyjEWS40m6BHLstKZYBxV2": "HP uji Mi 10T Pro (akun tanpa login, 8 Nov 2026)",
    "WNSsz2TYaUZ7SjQIBxTovUiBokI2": "akun pengembang (login Firebase CLI), dicek di Auth 23 Nov 2026",
    "K9y5u9KFWzYc51nL2xZjsgvkVn62": "akun anonim dari tes otomatis build debug, 21 Nov 2026 (tanpa profil)",
    "ktOpsvakxZWfHcOMHbu7By43EuH3": "akun anonim uji manual 22-23 Nov",
    "wCG8HvRMM4S7zQHgj0CmDi2EocP2": "akun anonim uji manual 22-23 Nov",
    "sq9yXFgiQmcFMLdqrH7b60oxn7c2": "akun anonim uji di HP (P3, build debug), 23 Nov 2026",
    "qMuvOooV8bglXBBa45xJt0HOS4u2": "akun anonim uji Q1.5 setelah deploy aturan (build debug), 23 Nov 2026",
    "VLbWQYwA0vfV2VSjfsb5zY5Th0n2": "akun anonim uji pop-up Q2 (build debug), 23 Nov 2026",
    "dyZ4Py4F1lQIAEu1PMo0snKWlIH2": "akun anonim uji pembaruan 1.3.1 -> 1.3.2 di emulator (build rilis), 10 Des 2026",
}

# Urutan kolom CSV = field `logs` (ResearchSchema.Log). Field tak dikenal ditambahkan di belakang.
KOLOM_LOG = [
    "user_id", "tanggal", "minggu_ke", "jenis_ibadah", "nama_detail", "nama_detail_asli", "status",
    "jumlah", "jilid", "jam_pencatatan", "sumber_pencatatan", "jumlah_ayat", "juz",
    "offset_waktu", "selisih_menit_dari_adzan", "mode_pencatatan", "waktu_dzikir",
    "target_hitungan", "durasi_detik",
    # Paket 1 (opsional di Firestore; kosong untuk data lama). Satu baris per kolom agar mudah dihapus.
    "keterangan_waktu",
    "alasan_tertinggal",
    "cara_sholat",
    "terkait_sholat",
    # Paket 2.
    "kasus_batas_cuti",
    "jadwal_tidak_tersedia",
    "jam_adzan",
]

ALASAN_DIKECUALIKAN = "dikecualikan (akun uji/peneliti)"
ALASAN_TANPA_USERS = "tidak ada users/{uid}"
ALASAN_TANPA_SETUJU = "users/{uid} tanpa disetujui_pada"
ALASAN_DITARIK = "berhenti ikut (ditarik_pada terisi)"
ALASAN_DEBUG = "profil dari build debug (jenis_build = debug)"


# ---------- logika penyaringan (murni, diuji di tools/test_ekspor_dataset.py) ----------

def alasan_ditolak(uid, profil, dikecualikan=None):
    """None bila responden lolos; selain itu alasan penolakannya. `profil` = isi users/{uid} atau None."""
    dikecualikan = AKUN_DIKECUALIKAN if dikecualikan is None else dikecualikan
    if uid in dikecualikan:
        return ALASAN_DIKECUALIKAN
    if profil is None:
        return ALASAN_TANPA_USERS
    # Build debug (uji pengembang) memakai Firebase produksi. Profil versi lama tanpa jenis_build lolos.
    if profil.get("jenis_build") == "debug":
        return ALASAN_DEBUG
    if profil.get("disetujui_pada") is None:
        return ALASAN_TANPA_SETUJU
    if "ditarik_pada" in profil:
        return ALASAN_DITARIK
    return None


def saring(logs, users, dikecualikan=None):
    """
    logs:  daftar dict field log (beserta "_id").
    users: dict uid -> isi users/{uid} (hanya dokumen yang ada).
    Hasil: (log_lolos, responden_lolos, ditolak{uid: alasan}, log_ditolak_per_alasan, log_tanpa_user_id)
    Responden = setiap uid yang punya log atau punya users/{uid}.
    """
    kandidat = {l.get("user_id") for l in logs if l.get("user_id")} | set(users)
    ditolak, lolos = {}, set()
    for uid in kandidat:
        alasan = alasan_ditolak(uid, users.get(uid), dikecualikan)
        if alasan is None:
            lolos.add(uid)
        else:
            ditolak[uid] = alasan
    log_lolos, log_ditolak, tanpa_uid = [], {}, 0
    for l in logs:
        uid = l.get("user_id")
        if not uid:
            tanpa_uid += 1
        elif uid in lolos:
            log_lolos.append(l)
        else:
            log_ditolak[ditolak[uid]] = log_ditolak.get(ditolak[uid], 0) + 1
    log_lolos.sort(key=lambda l: (l.get("user_id", ""), l.get("tanggal", ""), str(l.get("jam_pencatatan", ""))))
    return log_lolos, lolos, ditolak, log_ditolak, tanpa_uid


SUMBER_UDZUR = "otomatis_mode_cuti"


def isi_sumber_udzur(logs):
    """Baris udzur dari versi lama (sumber null) diberi sumber otomatis_mode_cuti. Mengubah di tempat."""
    for l in logs:
        if l.get("status") == "udzur" and l.get("sumber_pencatatan") is None:
            l["sumber_pencatatan"] = SUMBER_UDZUR
    return logs


def cek_mulai(teks):
    """'YYYY-MM-DD' yang jatuh pada hari Senin -> date; selain itu ValueError."""
    hari = datetime.date.fromisoformat(teks)
    if hari.weekday() != 0:
        raise ValueError(f"--mulai {teks} bukan hari Senin")
    return hari


def minggu_ke(tanggal, mulai):
    """Minggu penelitian ke berapa (1, 2, ...) untuk tanggal lokal 'YYYY-MM-DD'; < 1 = sebelum mulai."""
    return ((datetime.date.fromisoformat(tanggal) - mulai).days // 7) + 1


def saring_minggu(logs, mulai, minggu):
    """Hanya log dengan 1 <= minggu_ke <= minggu; tiap log diberi kolom minggu_ke.
    mulai None = semua log dipakai, minggu_ke kosong."""
    hasil = []
    for l in logs:
        if mulai is None:
            l["minggu_ke"] = None
            hasil.append(l)
            continue
        try:
            m = minggu_ke(l.get("tanggal") or "", mulai)
        except ValueError:
            continue
        if 1 <= m <= minggu:
            l["minggu_ke"] = m
            hasil.append(l)
    return hasil


WAKTU_KELENGKAPAN = ["subuh", "dzuhur", "ashar", "maghrib", "isya"]


def kelengkapan_sholat(log_lolos, per_minggu=False):
    """
    Fitur kelengkapan sholat wajib per responden (dan per minggu bila per_minggu), lihat docstring
    modul (A4). hari_aktif = hari dengan >= 1 catatan yang ditekan pengguna (_centang_pengguna); hari yang
    hanya berisi udzur Mode Cuti tidak aktif; udzurnya tidak mengurangi penyebut dan tidak dihitung
    (Kamus: sholat_wajib_udzur = udzur pada hari aktif). Hasil: daftar dict terurut (user_id, minggu_ke)
    berisi hari_aktif, udzur (pada hari aktif),
    dikerjakan, kelengkapan_sholat_wajib, dan per waktu: dikerjakan_<w>, udzur_<w>, kelengkapan_<w>.
    """
    grup = {}
    for l in log_lolos:
        kunci = (l["user_id"], l.get("minggu_ke") if per_minggu else None)
        g = grup.setdefault(kunci, {"hari": set(), "slot": {}})
        if l.get("tanggal") and _centang_pengguna(l):
            g["hari"].add(l["tanggal"])
        if l.get("jenis_ibadah") == "sholat_wajib":
            waktu = "dzuhur" if l.get("nama_detail") == "jumat" else l.get("nama_detail")
            if waktu in WAKTU_KELENGKAPAN:
                # Satu status per slot per hari (tidak ada baris ganda per slot).
                g["slot"][(l.get("tanggal"), waktu)] = l.get("status")
    hasil = []
    for (uid, mg), g in sorted(grup.items(), key=lambda kv: (kv[0][0], kv[0][1] or 0)):
        aktif = len(g["hari"])
        baris = {"user_id": uid, "minggu_ke": mg, "hari_aktif": aktif}
        total_dik = total_udz_aktif = 0
        for w in WAKTU_KELENGKAPAN:
            dik = sum(1 for (_, ww), st in g["slot"].items() if ww == w and st == "dikerjakan")
            # Penyebut hanya hari aktif, jadi udzur yang dikurangkan juga hanya yang jatuh di hari aktif.
            udz_aktif = sum(1 for (tgl, ww), st in g["slot"].items() if ww == w and st == "udzur" and tgl in g["hari"])
            penyebut = aktif - udz_aktif
            baris[f"dikerjakan_{w}"] = dik
            baris[f"udzur_{w}"] = udz_aktif
            baris[f"kelengkapan_{w}"] = round(dik / penyebut, 4) if penyebut > 0 else None
            total_dik += dik
            total_udz_aktif += udz_aktif
        penyebut = 5 * aktif - total_udz_aktif
        baris["dikerjakan"] = total_dik
        baris["udzur"] = total_udz_aktif
        baris["kelengkapan_sholat_wajib"] = round(total_dik / penyebut, 4) if penyebut > 0 else None
        hasil.append(baris)
    return hasil


# =====================================================================================
# PAKET 4: dataset sesuai Contoh_Dataset_Aha_2_Responden.xlsx & Kamus_Variabel_Dataset_Aha.xlsx
# (Dataset_Mingguan, Ringkasan_Bulanan, Biodata, Log_Ibadah, Periode_Cuti). Fungsi murni, diuji di
# tools/test_ekspor_dataset.py. Satu variabel = satu konstanta / satu kolom di daftar KOLOM_* di bawah.
# =====================================================================================

# ---- syarat dataset ----
UMUR_MIN = 18
# kelompok_umur (Depkes RI 2009, dipadatkan): muda 18-25 (remaja akhir), dewasa 26-45 (dewasa awal & akhir),
# lansia >= 46 (lansia awal ke atas).
UMUR_DEWASA = 26
UMUR_LANSIA = 46
NEGARA_SYARAT = "Indonesia"
HARI_AKTIF_MIN = 4          # minggu masuk dataset bila hari_aktif >= ini
# Waktu di Biodata (tanggal_mulai, disetujui_pada) tidak membawa zona HP: ditulis dalam WIB.
ZONA_BIODATA = "+07:00"
# proporsi_dari_notifikasi: penyebutnya catatan yang ditekan pengguna (= jumlah_checklist, tanpa udzur
# Mode Cuti dan tanpa baris yang diubah aturan fiqih), sama dengan Contoh_Dataset. False = udzur ikut penyebut.
NOTIFIKASI_TANPA_UDZUR = True
# Puasa wajib, tidak dihitung jumlah_puasa_sunnah.
PUASA_BUKAN_SUNNAH = {"ramadan", "qadha", "nazar"}


# ---------- ATURAN FIQIH KASUS BATAS MODE CUTI ----------
# SATU-SATUNYA tempat aturan fiqih (prinsip: aplikasi mencatat fakta, hukum diterapkan di sini).
# Madzhab acuan: Syafi'i. Nonaktifkan dengan TERAPKAN_ATURAN_KASUS_BATAS = False atau --tanpa-aturan-cuti.
#   haid_di_tengah_waktu : haid mulai setelah waktu sholat masuk dan pengguna menjawab "belum sholat".
#                          Bila sejak masuk waktu sampai haid mulai >= MENIT_MINIMAL menit, sholat itu
#                          tetap wajib (diqadha) -> status "tidak". Kurang dari itu -> tetap udzur.
#   suci_di_tengah_waktu : suci di waktu Ashar / Isya -> sholat pasangannya (Dzuhur / Maghrib) wajib
#                          (jamak) -> status "tidak" (kartunya terkunci udzur di aplikasi, jadi tidak
#                          pernah tercatat dikerjakan).
# Baris yang diubah membawa status_asli = "udzur" dan aturan_fiqih (alasannya); tidak dihitung sebagai
# centang pengguna (jumlah_checklist, jumlah_tertinggal, proporsi_dari_notifikasi).
TERAPKAN_ATURAN_KASUS_BATAS = True
MENIT_MINIMAL = 10          # SEMENTARA: menunggu jawaban pakar.
STATUS_WAJIB = "tidak"
# Jam adzan: dari kolom jam_adzan baris udzur (aplikasi sejak versi ini). Data lama tanpa jam_adzan:
# diperkirakan dari catatan sholat yang sama milik pengguna itu (jam_pencatatan - selisih_menit_dari_adzan)
# paling jauh sekian hari dari tanggalnya.
JENDELA_PERKIRAAN_ADZAN_HARI = 7


def _iso(teks):
    """Timestamp REST Firestore ('2026-11-20T09:00:00.123456789Z') -> datetime UTC, atau None."""
    if not isinstance(teks, str) or not teks:
        return None
    t = teks.replace("Z", "+00:00")
    if "." in t:
        kiri, kanan = t.split(".", 1)
        zona = kanan[kanan.find("+"):] if "+" in kanan else (kanan[kanan.find("-"):] if "-" in kanan else "")
        t = kiri + zona
    try:
        return datetime.datetime.fromisoformat(t)
    except ValueError:
        return None


def waktu_lokal(teks, offset):
    """Timestamp -> 'YYYY-MM-DD HH:MM' pada zona offset ('+07:00'); kosong bila tidak terbaca."""
    w = _iso(teks)
    return w.astimezone(_tz(offset or ZONA_BIODATA)).strftime("%Y-%m-%d %H:%M") if w else None


def _waktu_sholat(l):
    return "dzuhur" if l.get("nama_detail") == "jumat" else l.get("nama_detail")


def perkiraan_adzan(logs_pengguna, tanggal, waktu):
    """Perkiraan jam adzan [waktu] pada [tanggal] (datetime berzona), dari catatan sholat yang sama di
    hari terdekat (<= JENDELA_PERKIRAAN_ADZAN_HARI). None bila tidak ada bahan."""
    hari = datetime.date.fromisoformat(tanggal)
    terbaik = None
    for l in logs_pengguna:
        if l.get("jenis_ibadah") != "sholat_wajib" or _waktu_sholat(l) != waktu:
            continue
        selisih, jam = l.get("selisih_menit_dari_adzan"), _iso(l.get("jam_pencatatan"))
        if selisih is None or jam is None or not l.get("tanggal"):
            continue
        jarak = abs((datetime.date.fromisoformat(l["tanggal"]) - hari).days)
        if jarak > JENDELA_PERKIRAAN_ADZAN_HARI:
            continue
        tz = _tz(l.get("offset_waktu") or "+07:00")
        adzan = jam.astimezone(tz) - datetime.timedelta(minutes=int(selisih))
        if terbaik is None or jarak < terbaik[0]:
            terbaik = (jarak, adzan.timetz())
    return datetime.datetime.combine(hari, terbaik[1]) if terbaik else None


def terapkan_aturan_kasus_batas(logs, periode, aktif=None):
    """
    logs: log lolos (dict); periode: {uid: [isi periode_cuti]}. Mengembalikan (logs_baru, laporan):
    salinan log dengan aturan di atas diterapkan, dan hitungan untuk ringkasan.
    """
    aktif = TERAPKAN_ATURAN_KASUS_BATAS if aktif is None else aktif
    laporan = {"aktif": aktif, "haid_di_tengah_waktu": 0, "haid_jadi_wajib": 0, "haid_tetap_udzur": 0,
               "haid_tidak_bisa_dinilai": 0, "suci_di_tengah_waktu": 0, "suci_jadi_wajib": 0}
    per_uid = {}
    for l in logs:
        per_uid.setdefault(l.get("user_id"), []).append(l)
    hasil = []
    for l in logs:
        l = dict(l)
        kasus = l.get("kasus_batas_cuti")
        if l.get("jenis_ibadah") == "sholat_wajib" and l.get("status") == "udzur" and kasus:
            if kasus == "haid_di_tengah_waktu":
                laporan["haid_di_tengah_waktu"] += 1
                adzan = _iso(l.get("jam_adzan")) or perkiraan_adzan(per_uid[l["user_id"]], l["tanggal"], _waktu_sholat(l))
                mulai = None
                if adzan is not None:
                    calon = [_iso(p.get("mode_cuti_mulai")) for p in periode.get(l["user_id"], [])]
                    calon = [m for m in calon if m is not None and m >= adzan
                             and m - adzan <= datetime.timedelta(hours=12)]
                    mulai = min(calon) if calon else None
                if mulai is None:
                    laporan["haid_tidak_bisa_dinilai"] += 1
                else:
                    menit = int((mulai - adzan).total_seconds() // 60)
                    l["menit_sejak_masuk"] = menit
                    if menit >= MENIT_MINIMAL:
                        laporan["haid_jadi_wajib"] += 1
                        if aktif:
                            l.update(status_asli="udzur", status=STATUS_WAJIB,
                                     aturan_fiqih=f"haid {menit} menit setelah masuk waktu (>= {MENIT_MINIMAL})")
                    else:
                        laporan["haid_tetap_udzur"] += 1
            elif kasus == "suci_di_tengah_waktu":
                laporan["suci_di_tengah_waktu"] += 1
                laporan["suci_jadi_wajib"] += 1
                if aktif:
                    l.update(status_asli="udzur", status=STATUS_WAJIB,
                             aturan_fiqih="suci di waktu pasangannya (jamak), Syafi'i")
        hasil.append(l)
    return hasil, laporan


# ---------- Biodata ----------

KOLOM_BIODATA = [
    "user_id", "jenis_kelamin", "umur", "kelompok_umur", "status_aktivitas", "domisili_kabkota", "provinsi",
    "negara", "sumber_domisili", "pilihan_awal", "manufaktur", "izin_lokasi", "izin_notifikasi", "status_login",
    "tanggal_mulai", "disetujui_pada", "ditarik_pada", "memenuhi_syarat",
    # Tambahan (tidak ada di contoh): data lama, sumber status_login (profil / auth), alasan tidak memenuhi syarat,
    # status_syarat (memenuhi / belum_lengkap / tidak_memenuhi).
    "rentang_umur", "status_login_sumber", "alasan_tidak_memenuhi", "status_syarat",
]

# Alasan yang hanya berarti data belum lengkap (bisa dilengkapi peserta nanti): status_syarat = belum_lengkap.
ALASAN_BISA_DILENGKAPI = {"domisili kosong", "akun anonim", "jenis akun tidak diketahui", "umur tidak diketahui"}
STATUS_MEMENUHI, STATUS_BELUM_LENGKAP, STATUS_TIDAK_MEMENUHI = "memenuhi", "belum_lengkap", "tidak_memenuhi"


def status_syarat(p, alasan):
    """memenuhi / belum_lengkap / tidak_memenuhi. Umur tidak diketahui hanya belum_lengkap bila tidak ada rentang
    sama sekali: rentang 15-18 bisa di bawah 18 tahun, jadi tidak_memenuhi sampai umur angka diisi."""
    if not alasan:
        return STATUS_MEMENUHI
    if any(a not in ALASAN_BISA_DILENGKAPI for a in alasan):
        return STATUS_TIDAK_MEMENUHI
    if "umur tidak diketahui" in alasan and p.get("rentang_umur"):
        return STATUS_TIDAK_MEMENUHI
    return STATUS_BELUM_LENGKAP


def pengguna_masuk(bio, sertakan_belum_lengkap=True):
    """Pengguna boleh masuk Dataset_Mingguan.masuk_dataset (syarat hari_aktif dicek terpisah)."""
    if bio.get("memenuhi_syarat") == "ya":
        return True
    return sertakan_belum_lengkap and bio.get("status_syarat") == STATUS_BELUM_LENGKAP
RENTANG_DEWASA = {"19-25", "26-35", ">35"}


def _ya_tidak(v):
    return None if v is None else ("ya" if v else "tidak")


def kelompok_umur(umur, rentang=None):
    """muda 18-25, dewasa 26-45, lansia >= 46 (Depkes RI 2009). Di bawah 18: kosong (bukan peserta)."""
    if isinstance(umur, int):
        if umur < UMUR_MIN:
            return None
        return "lansia" if umur >= UMUR_LANSIA else ("dewasa" if umur >= UMUR_DEWASA else "muda")
    # Data lama (rentang): hanya yang pasti. ">35" bisa dewasa atau lansia, jadi kosong.
    return {"19-25": "muda", "26-35": "dewasa"}.get(rentang)


def status_login_efektif(p, status_auth=None):
    """
    (status_login, sumber). Profil versi baru membawa status_login ("profil"). Profil versi lama tidak: dipakai
    jenis akun dari Firebase Auth berdasarkan UID ("auth"; google.com -> google, password -> email, tanpa
    penyedia -> anonim, tidak ditemukan -> None). [status_auth] = hasil status_auth_dari_uid() untuk UID ini.
    """
    if p.get("status_login"):
        return p["status_login"], "profil"
    if status_auth is None:
        return None, None
    return status_auth.get("status"), "auth"


def alasan_tidak_memenuhi(p, status_auth=None):
    """Daftar alasan responden (users/{uid}) TIDAK memenuhi syarat pengguna; kosong = memenuhi.
    Persetujuan & penarikan sudah disaring lebih dulu (saring()). Umur: angka bila ada; profil lama tanpa umur
    memakai rentang_umur HANYA untuk kriteria >= 18 (kolom umur tetap kosong)."""
    alasan = []
    umur = p.get("umur")
    if isinstance(umur, int):
        if umur < UMUR_MIN:
            alasan.append(f"umur < {UMUR_MIN}")
    elif p.get("rentang_umur") not in RENTANG_DEWASA:
        alasan.append("umur tidak diketahui")
    if p.get("negara") != NEGARA_SYARAT:
        alasan.append("negara bukan Indonesia" if p.get("negara") else "domisili kosong")
    login, _ = status_login_efektif(p, status_auth)
    if login == "anonim":
        alasan.append("akun anonim")
    elif login not in ("google", "email"):
        alasan.append("jenis akun tidak diketahui" if status_auth is None or status_auth.get("ditemukan") else "akun tidak ada di Auth")
    if p.get("disetujui_pada") is None:
        alasan.append("belum menyetujui")
    if p.get("ditarik_pada") is not None:
        alasan.append("berhenti ikut")
    return alasan


def baris_biodata(uid, p, status_auth=None):
    alasan = alasan_tidak_memenuhi(p, status_auth)
    login, sumber_login = status_login_efektif(p, status_auth)
    pilihan = p.get("pilihan_awal")
    return {
        "user_id": uid,
        "jenis_kelamin": p.get("jenis_kelamin"),
        "umur": p.get("umur"),
        "kelompok_umur": kelompok_umur(p.get("umur"), p.get("rentang_umur")),
        "status_aktivitas": p.get("status_aktivitas"),
        "domisili_kabkota": p.get("domisili_kabkota"),
        "provinsi": p.get("provinsi"),
        "negara": p.get("negara"),
        "sumber_domisili": p.get("sumber_domisili"),
        "pilihan_awal": "; ".join(pilihan) if isinstance(pilihan, list) else None,
        "manufaktur": p.get("manufaktur"),
        "izin_lokasi": _ya_tidak(p.get("izin_lokasi")),
        "izin_notifikasi": _ya_tidak(p.get("izin_notifikasi")),
        "status_login": login,
        "status_login_sumber": sumber_login,
        "tanggal_mulai": waktu_lokal(p.get("tanggal_mulai"), ZONA_BIODATA),
        "disetujui_pada": waktu_lokal(p.get("disetujui_pada"), ZONA_BIODATA),
        "ditarik_pada": waktu_lokal(p.get("ditarik_pada"), ZONA_BIODATA),
        "memenuhi_syarat": "tidak" if alasan else "ya",
        "rentang_umur": p.get("rentang_umur"),
        "alasan_tidak_memenuhi": "; ".join(alasan) or None,
        "status_syarat": status_syarat(p, alasan),
    }


# ---------- Log_Ibadah ----------

KOLOM_LOG_IBADAH = [
    "user_id", "tanggal", "jenis_ibadah", "nama_detail", "nama_detail_asli", "status", "jumlah", "jilid",
    "jam_pencatatan", "sumber_pencatatan", "jumlah_ayat", "juz", "offset_waktu", "selisih_menit_dari_adzan",
    "mode_pencatatan", "waktu_dzikir", "target_hitungan", "durasi_detik", "keterangan_waktu",
    "alasan_tertinggal", "cara_sholat", "terkait_sholat", "kasus_batas_cuti", "jam_adzan",
    # Tambahan (tidak ada di contoh).
    "jadwal_tidak_tersedia", "minggu_ke", "status_asli", "aturan_fiqih", "menit_sejak_masuk", "id_log",
]


# Excel/CSV: sumber_pencatatan diringkas jadi 3 nilai (data mentah di Firestore tidak diubah).
RINGKAS_SUMBER = {
    "buka_aplikasi": "buka_aplikasi",
    "dari_notifikasi": "dari_notifikasi",
    "dari_notifikasi_dibuka": "dari_notifikasi",
    "otomatis_mode_cuti": "otomatis_mode_cuti",
    "konfirmasi_mode_cuti": "otomatis_mode_cuti",
}


def ringkas_sumber(sumber):
    """Tiga nilai: buka_aplikasi, dari_notifikasi, otomatis_mode_cuti. Lainnya (tidak_diketahui, kosong) -> kosong."""
    return RINGKAS_SUMBER.get(sumber)


def baris_log_ibadah(l):
    b = {k: l.get(k) for k in KOLOM_LOG_IBADAH}
    b["sumber_pencatatan"] = ringkas_sumber(l.get("sumber_pencatatan"))
    b["jam_pencatatan"] = waktu_lokal(l.get("jam_pencatatan"), l.get("offset_waktu"))
    b["jam_adzan"] = waktu_lokal(l.get("jam_adzan"), l.get("offset_waktu"))
    b["jadwal_tidak_tersedia"] = "ya" if l.get("jadwal_tidak_tersedia") is True else None
    b["id_log"] = l.get("_id")
    return b


def _centang_pengguna(l):
    """Catatan yang ditekan pengguna: bukan udzur, bukan hasil aturan fiqih."""
    return l.get("status") != "udzur" and l.get("status_asli") is None


# ---------- Periode_Cuti ----------

KOLOM_PERIODE_CUTI = ["user_id", "mode_cuti_mulai", "mode_cuti_selesai", "kasus_batas_mulai", "kasus_batas_selesai",
                      # Tambahan.
                      "jadwal_tidak_tersedia", "offset_waktu", "id_periode"]


def baris_periode_cuti(periode, logs):
    """periode: {uid: [dict periode_cuti beserta "_id"]}. kasus_batas_mulai / _selesai diturunkan dari log:
    baris berpenanda haid_di_tengah_waktu / suci_di_tengah_waktu pada tanggal jam mulai / jam suci (atau
    sehari sebelumnya: waktu Isya berlanjut lewat tengah malam)."""
    tanda = {}
    for l in logs:
        if l.get("kasus_batas_cuti") and l.get("tanggal"):
            tanda.setdefault((l["user_id"], l["kasus_batas_cuti"]), set()).add(l["tanggal"])
    hasil = []
    for uid in sorted(periode):
        for p in sorted(periode[uid], key=lambda x: str(x.get("mode_cuti_mulai"))):
            off = p.get("offset_waktu") or "+07:00"

            def kena(ts, kasus):
                w = _iso(ts)
                if w is None:
                    return None
                h = w.astimezone(_tz(off)).date()
                cocok = {h.isoformat(), (h - datetime.timedelta(days=1)).isoformat()} & tanda.get((uid, kasus), set())
                return kasus if cocok else None

            hasil.append({
                "user_id": uid,
                "mode_cuti_mulai": waktu_lokal(p.get("mode_cuti_mulai"), off),
                "mode_cuti_selesai": waktu_lokal(p.get("mode_cuti_selesai"), off),
                "kasus_batas_mulai": kena(p.get("mode_cuti_mulai"), "haid_di_tengah_waktu"),
                "kasus_batas_selesai": kena(p.get("mode_cuti_selesai"), "suci_di_tengah_waktu"),
                "jadwal_tidak_tersedia": "ya" if p.get("jadwal_tidak_tersedia") is True else None,
                "offset_waktu": p.get("offset_waktu"),
                "id_periode": p.get("_id"),
            })
    return hasil


# ---------- Dataset_Mingguan & Ringkasan_Bulanan ----------

KOLOM_MINGGUAN = (
    ["user_id", "minggu_ke", "tanggal_awal", "tanggal_akhir", "jenis_kelamin", "umur", "kelompok_umur",
     "status_aktivitas", "domisili_kabkota", "hari_aktif", "sholat_wajib_dikerjakan", "sholat_wajib_udzur",
     "kelengkapan_sholat_wajib"]
    + [f"kelengkapan_{w}" for w in WAKTU_KELENGKAPAN]
    + [f"rata_selisih_{w}" for w in WAKTU_KELENGKAPAN]
    + ["jumlah_catatan_selisih", "jumlah_qadha", "jumlah_tertinggal", "proporsi_berjamaah", "proporsi_masjid",
       "proporsi_dzikir_setelah_sholat", "jumlah_sholat_sunnah", "frekuensi_dzikir", "jumlah_ayat_tilawah",
       "jumlah_puasa_sunnah", "proporsi_dari_notifikasi", "jumlah_checklist", "rata_checklist_per_hari",
       "konsistensi_mencatat", "perubahan_checklist",
       "profil", "masuk_dataset"]
)
KOLOM_BULANAN = ["user_id", "jenis_kelamin", "kelompok_umur", "status_aktivitas", "jumlah_minggu_tercatat",
                 "jumlah_minggu_masuk_dataset", "total_hari_aktif", "total_checklist_bulan",
                 "rata_checklist_harian_bulan", "rata_kelengkapan_sholat_wajib", "konsistensi_bulanan"]


def _bagi(a, b, angka=3):
    return round(a / b, angka) if b else None


def _dasar_selisih(l):
    """
    Catatan yang dipakai menghitung rata_selisih: tepat_waktu (keterangan kosong / dicatat_terlambat / qadha
    tidak), ditekan di aplikasi (sumber_pencatatan mentah = buka_aplikasi), dan selisihnya terisi. Sejak 1.3.0
    notifikasi baru bertanya >= 25 menit setelah adzan, jadi jam catatan dari notifikasi (dari_notifikasi,
    dari_notifikasi_dibuka) bukan perkiraan jam sholat.
    """
    return (l.get("keterangan_waktu") == "tepat_waktu" and l.get("sumber_pencatatan") == "buka_aplikasi"
            and l.get("selisih_menit_dari_adzan") is not None)


def fitur_mingguan(logs, biodata, mulai, sertakan_belum_lengkap=True):
    """
    logs: log lolos SETELAH aturan fiqih, dengan minggu_ke (saring_minggu). biodata: {uid: baris_biodata}.
    mulai: Senin minggu ke-1. Satu baris per (responden, minggu yang punya catatan).
    sertakan_belum_lengkap: peserta status_syarat belum_lengkap ikut masuk_dataset (lihat pengguna_masuk).
    """
    per = {}
    for l in logs:
        per.setdefault((l["user_id"], l.get("minggu_ke")), []).append(l)
    kel = {(b["user_id"], b["minggu_ke"]): b for b in kelengkapan_sholat(logs, per_minggu=True)}
    hasil = []
    for (uid, mg), ls in sorted(per.items(), key=lambda kv: (kv[0][0], kv[0][1] or 0)):
        k = kel[(uid, mg)]
        bio = biodata.get(uid, {})
        awal = mulai + datetime.timedelta(days=7 * (mg - 1)) if mulai and mg else None
        wajib_dik = [l for l in ls if l.get("jenis_ibadah") == "sholat_wajib" and l.get("status") == "dikerjakan"]
        b = {
            "user_id": uid, "minggu_ke": mg,
            "tanggal_awal": awal.isoformat() if awal else None,
            "tanggal_akhir": (awal + datetime.timedelta(days=6)).isoformat() if awal else None,
            **{c: bio.get(c) for c in ("jenis_kelamin", "umur", "kelompok_umur", "status_aktivitas", "domisili_kabkota")},
            "hari_aktif": k["hari_aktif"],
            "sholat_wajib_dikerjakan": k["dikerjakan"],
            "sholat_wajib_udzur": k["udzur"],
            "kelengkapan_sholat_wajib": k["kelengkapan_sholat_wajib"],
        }
        jumlah_selisih = 0
        for w in WAKTU_KELENGKAPAN:
            b[f"kelengkapan_{w}"] = k[f"kelengkapan_{w}"]
            # Hanya catatan tepat_waktu yang ditekan di aplikasi (lihat _dasar_selisih).
            sel = [l["selisih_menit_dari_adzan"] for l in wajib_dik if _waktu_sholat(l) == w and _dasar_selisih(l)]
            b[f"rata_selisih_{w}"] = round(sum(sel) / len(sel), 3) if sel else None
            jumlah_selisih += len(sel)
        b["jumlah_catatan_selisih"] = jumlah_selisih
        b["jumlah_qadha"] = sum(1 for l in wajib_dik if l.get("keterangan_waktu") == "qadha")
        b["jumlah_tertinggal"] = sum(1 for l in ls if l.get("jenis_ibadah") == "sholat_wajib"
                                     and l.get("status") == "tidak" and _centang_pengguna(l))
        # Pembagi: hanya sholat wajib dikerjakan yang cara_sholat-nya terisi.
        bercara = [l for l in wajib_dik if l.get("cara_sholat")]
        b["proporsi_berjamaah"] = _bagi(sum(1 for l in bercara if l["cara_sholat"].startswith("berjamaah")), len(bercara))
        # Tempat sholat hanya dari kartu di aplikasi: "Berjamaah" di notifikasi menebak rumah/masjid.
        bercara_app = [l for l in bercara if l.get("sumber_pencatatan") == "buka_aplikasi"]
        b["proporsi_masjid"] = _bagi(sum(1 for l in bercara_app if l["cara_sholat"] == "berjamaah_masjid"),
                                     len(bercara_app))
        dzikir_sholat = {(l.get("tanggal"), l.get("terkait_sholat") or l.get("_id")) for l in ls
                         if l.get("nama_detail") == "dzikir_bada_sholat" and l.get("status") == "dikerjakan"}
        b["proporsi_dzikir_setelah_sholat"] = (min(_bagi(len(dzikir_sholat), len(wajib_dik)), 1.0)
                                               if wajib_dik else None)
        b["jumlah_sholat_sunnah"] = sum(1 for l in ls if l.get("jenis_ibadah") == "sholat_sunnah"
                                        and l.get("status") == "dikerjakan")
        b["frekuensi_dzikir"] = sum(1 for l in ls if l.get("jenis_ibadah") == "dzikir" and l.get("status") == "dikerjakan"
                                    and l.get("nama_detail") != "dzikir_bada_sholat")
        b["jumlah_ayat_tilawah"] = sum(int(l.get("jumlah_ayat") or 0) for l in ls if l.get("jenis_ibadah") == "tilawah"
                                       and l.get("status") == "dikerjakan")
        b["jumlah_puasa_sunnah"] = sum(1 for l in ls if l.get("jenis_ibadah") == "puasa" and l.get("status") == "dikerjakan"
                                       and l.get("nama_detail") not in PUASA_BUKAN_SUNNAH)
        centang = [l for l in ls if _centang_pengguna(l)]
        penyebut_notif = centang if NOTIFIKASI_TANPA_UDZUR else ls
        b["proporsi_dari_notifikasi"] = _bagi(sum(1 for l in penyebut_notif
                                                  if str(l.get("sumber_pencatatan") or "").startswith("dari_notifikasi")),
                                              len(penyebut_notif))
        b["jumlah_checklist"] = len(centang)
        b["rata_checklist_per_hari"] = round(len(centang) / 7, 3)
        b["konsistensi_mencatat"] = round(k["hari_aktif"] / 7, 3)
        b["profil"] = None  # Diisi pakar (pelabelan menyusul).
        b["masuk_dataset"] = "ya" if (k["hari_aktif"] >= HARI_AKTIF_MIN and pengguna_masuk(bio, sertakan_belum_lengkap)) else "tidak"
        hasil.append(b)
    # perubahan_checklist = (minggu ini - minggu lalu) / minggu lalu; kosong di minggu 1 atau bila minggu lalu 0.
    per_minggu = {(b["user_id"], b["minggu_ke"]): b["jumlah_checklist"] for b in hasil}
    for b in hasil:
        lalu = per_minggu.get((b["user_id"], (b["minggu_ke"] or 0) - 1), 0)
        b["perubahan_checklist"] = round((b["jumlah_checklist"] - lalu) / lalu, 3) if b["minggu_ke"] and b["minggu_ke"] > 1 and lalu else None
    return hasil


def ringkasan_bulanan(mingguan, biodata):
    hasil = []
    for uid in sorted({m["user_id"] for m in mingguan}):
        ms = [m for m in mingguan if m["user_id"] == uid]
        bio = biodata.get(uid, {})
        kel = [m["kelengkapan_sholat_wajib"] for m in ms if m["kelengkapan_sholat_wajib"] is not None]
        total = sum(m["jumlah_checklist"] for m in ms)
        hasil.append({
            "user_id": uid,
            "jenis_kelamin": bio.get("jenis_kelamin"), "kelompok_umur": bio.get("kelompok_umur"),
            "status_aktivitas": bio.get("status_aktivitas"),
            "jumlah_minggu_tercatat": len(ms),
            "jumlah_minggu_masuk_dataset": sum(1 for m in ms if m["masuk_dataset"] == "ya"),
            "total_hari_aktif": sum(m["hari_aktif"] for m in ms),
            "total_checklist_bulan": total,
            "rata_checklist_harian_bulan": _bagi(total, 7 * len(ms)),
            "rata_kelengkapan_sholat_wajib": round(sum(kel) / len(kel), 3) if kel else None,
            "konsistensi_bulanan": round(sum(m["hari_aktif"] for m in ms) / 28, 3),
        })
    return hasil


def kekosongan(logs):
    """Hitungan untuk ringkasan.txt: field Paket 1 yang kosong dan baris jadwal_tidak_tersedia."""
    wajib_dik = [l for l in logs if l.get("jenis_ibadah") == "sholat_wajib" and l.get("status") == "dikerjakan"]
    return {
        "sholat_wajib_dikerjakan": len(wajib_dik),
        "cara_sholat_kosong": sum(1 for l in wajib_dik if not l.get("cara_sholat")),
        "keterangan_waktu_kosong": sum(1 for l in wajib_dik if not l.get("keterangan_waktu")),
        "jadwal_tidak_tersedia": sum(1 for l in logs if l.get("jadwal_tidak_tersedia") is True),
        "jadwal_tidak_tersedia_udzur": sum(1 for l in logs if l.get("jadwal_tidak_tersedia") is True
                                           and (l.get("status") == "udzur" or l.get("status_asli") == "udzur")),
    }


def tulis_tabel_csv(path, kolom, baris):
    with open(path, "w", newline="", encoding="utf-8-sig") as f:
        w = csv.writer(f)
        w.writerow(kolom)
        for b in baris:
            w.writerow(["" if b.get(k) is None else b.get(k) for k in kolom])


KETERANGAN = [
    "DATASET PENELITIAN AHA (data responden; jangan dibagikan)",
    "Disusun oleh tools/ekspor_dataset.py dari Firestore (hanya membaca). Kolom kode_responden tidak disertakan.",
    "Syarat pengguna (Biodata.memenuhi_syarat): menyetujui & belum berhenti, umur >= 18, negara Indonesia, "
    "bukan akun anonim. Akun di AKUN_DIKECUALIKAN dibuang seluruhnya.",
    "status_syarat (Biodata): memenuhi; belum_lengkap = hanya kurang domisili, login akun (anonim), atau umur yang "
    "belum diisi sama sekali (data bisa dilengkapi nanti; peserta anonim diizinkan); tidak_memenuhi = selain itu "
    "(umur < 18 atau rentang 15-18, negara bukan Indonesia, akun dihapus).",
    "Syarat minggu (Dataset_Mingguan.masuk_dataset): status_syarat memenuhi atau belum_lengkap, dan hari_aktif >= 4 "
    "(ekspor dengan --hanya-lengkap: hanya memenuhi).",
    "Umur: kolom umur dari profil versi baru. Profil versi lama hanya punya rentang_umur: dipakai HANYA untuk "
    "kriteria umur >= 18 (19-25, 26-35, >35), kolom umur tetap kosong.",
    "status_login: dari profil (versi baru). Profil versi lama tanpa status_login: dari Firebase Auth berdasarkan UID "
    "(google/email = login; anonim atau tidak ditemukan = tidak memenuhi). Sumbernya di status_login_sumber.",
    "hari_aktif: hari dengan minimal satu catatan yang ditekan pengguna; hari yang hanya berisi udzur Mode Cuti tidak aktif.",
    "Kelengkapan sholat = dikerjakan / (5 x hari_aktif - udzur pada hari aktif); hari tanpa catatan tidak dihitung. "
    "Dzuhur termasuk Jumat. sholat_wajib_udzur = sholat wajib udzur pada hari aktif.",
    "sumber_pencatatan = dari_notifikasi (versi 1.3.0): dijawab lewat notifikasi pertanyaan \"Sudah sholat?\" yang "
    "muncul setelah waktu sholat (sekitar 25 menit setelah adzan, atau 30 menit sebelum waktu habis bila pengguna "
    "menjawab Belum), bukan ditekan saat adzan. Termasuk dari_notifikasi_dibuka (aplikasi dibuka dari notifikasi).",
    "rata_selisih hanya dari catatan keterangan_waktu = tepat_waktu DAN sumber_pencatatan = buka_aplikasi; "
    "catatan dari_notifikasi tidak dipakai karena jam catatannya jam menjawab pertanyaan, bukan jam sholat. "
    "jumlah_catatan_selisih = banyaknya catatan yang dipakai (semua waktu sholat); rata-rata dari sedikit "
    "catatan kurang dapat diandalkan.",
    "Catatan dari_notifikasi tetap dihitung untuk kelengkapan, jumlah_checklist, dan proporsi_dari_notifikasi.",
    "proporsi_berjamaah: pembaginya sholat wajib dikerjakan yang cara_sholat-nya terisi (semua sumber).",
    "proporsi_masjid: pembaginya sama tetapi hanya catatan buka_aplikasi, karena tombol \"Berjamaah\" di "
    "notifikasi menebak tempatnya (pilihan berjamaah terakhir; bila belum pernah: laki-laki masjid, lainnya rumah).",
    "jumlah_checklist: catatan yang ditekan pengguna; udzur Mode Cuti dan baris hasil aturan fiqih tidak dihitung.",
    "kelompok_umur: muda 18-25, dewasa 26-45, lansia >= 46 (acuan: Departemen Kesehatan RI 2009, kategori umur "
    "dipadatkan). Data lama hanya punya rentang: 19-25 = muda, 26-35 = dewasa, >35 kosong (tidak pasti).",
    "konsistensi_mencatat = hari_aktif / 7 (Dataset_Mingguan); konsistensi_bulanan = total_hari_aktif / 28 "
    "(Ringkasan_Bulanan).",
    "perubahan_checklist = (jumlah_checklist minggu ini - minggu lalu) / minggu lalu; kosong di minggu 1 "
    "(belum ada minggu lalu) dan bila jumlah_checklist minggu lalu 0 (tidak bisa dibagi nol; bukan berarti "
    "tidak ada perubahan). Contoh: 10 lalu 15 = 0,5 (naik 50%); 10 lalu 5 = -0,5.",
    "sumber_pencatatan (Log_Ibadah) diringkas jadi 3 nilai: buka_aplikasi; dari_notifikasi (termasuk "
    "dari_notifikasi_dibuka); otomatis_mode_cuti (termasuk konfirmasi_mode_cuti). tidak_diketahui = kosong. "
    "Data mentah di Firestore tidak diubah.",
    "Aturan kasus batas Mode Cuti (Syafi'i) diterapkan di skrip; baris yang diubah ditandai status_asli & aturan_fiqih.",
    "Periode_Cuti.kasus_batas_mulai / _selesai diturunkan dari penanda kasus_batas_cuti di Log_Ibadah.",
    "Kolom profil diisi pakar. Rincian per variabel ada di Kamus_Variabel_Dataset_Aha.xlsx.",
]


def nilai(v):
    """Nilai REST Firestore -> nilai Python biasa."""
    jenis, x = next(iter(v.items()))
    if jenis == "mapValue":
        return {k: nilai(b) for k, b in x.get("fields", {}).items()}
    if jenis == "arrayValue":
        return [nilai(i) for i in x.get("values", [])]
    if jenis == "nullValue":
        return None
    if jenis == "integerValue":
        return int(x)
    if jenis in ("doubleValue", "booleanValue", "stringValue", "timestampValue"):
        return x
    return json.dumps(x)


# ---------- penyimpulan status "tidak" (keputusan B & 4.4) ----------

SLOT_SHOLAT = ["subuh", "tengah_hari", "ashar", "maghrib", "isya"]
WAKTU_DZIKIR_BERJENDELA = {"bada_sholat", "pagi", "petang", "sebelum_tidur"}


def _tz(offset):
    """'+07:00' -> datetime.timezone; tidak terbaca = WIB."""
    try:
        tanda = -1 if offset[0] == "-" else 1
        j, m = offset[1:].split(":")
        return datetime.timezone(tanda * datetime.timedelta(hours=int(j), minutes=int(m)))
    except Exception:
        return datetime.timezone(datetime.timedelta(hours=7))


def inferensi_tidak(log_lolos, users, dzikir_habits=None):
    """
    Baris "tidak" yang disimpulkan, TIDAK pernah ditulis aplikasi:
      - hanya pada hari aktif: >= 1 catatan yang ditekan responden itu (keputusan B, sama dengan hari_aktif);
      - sholat wajib: 5 slot; slot tengah hari = jumat bagi laki-laki di hari Jumat, selain itu
        dzuhur; slot yang sudah punya baris (dikerjakan / tidak / udzur) dilewati, jadi hari
        Mode Cuti tidak pernah disimpulkan "tidak";
      - dzikir: hanya habit dzikir buatan pengguna yang waktunya berjendela (bukan "bebas"),
        mulai hari habit itu dibuat (keputusan 4.4).
    dzikir_habits: {uid: [ {id, slug, waktu_dzikir, dibuat_pada(ms)} ]}.
    Hasil: daftar dict log dengan asal="inferensi", jam & sumber kosong.
    """
    dzikir_habits = dzikir_habits or {}
    per_hari = {}
    for l in log_lolos:
        per_hari.setdefault((l["user_id"], l.get("tanggal")), []).append(l)
    hasil = []
    for (uid, tanggal), baris in sorted(per_hari.items()):
        if not tanggal or not any(_centang_pengguna(b) for b in baris):
            continue
        hari = datetime.date.fromisoformat(tanggal)
        ada = {(b.get("jenis_ibadah"), b.get("nama_detail")) for b in baris}
        laki = users.get(uid, {}).get("jenis_kelamin") == "laki_laki"

        def baru(jenis, detail, id_akhir=None, **lain):
            id_log = f"inferensi:{uid}_{tanggal}_{jenis}_{detail}" + (f"_{id_akhir}" if id_akhir else "")
            return {"_id": id_log, "user_id": uid, "tanggal": tanggal, "jenis_ibadah": jenis,
                    "nama_detail": detail, "status": "tidak", "asal": "inferensi", **lain}

        for slot in SLOT_SHOLAT:
            if slot == "tengah_hari":
                if ("sholat_wajib", "dzuhur") in ada or ("sholat_wajib", "jumat") in ada:
                    continue
                detail = "jumat" if (laki and hari.weekday() == 4) else "dzuhur"
            else:
                if ("sholat_wajib", slot) in ada:
                    continue
                detail = slot
            hasil.append(baru("sholat_wajib", detail))

        tz = _tz(next((b.get("offset_waktu") for b in baris if b.get("offset_waktu")), "+07:00"))
        for h in dzikir_habits.get(uid, []):
            if h.get("waktu_dzikir") not in WAKTU_DZIKIR_BERJENDELA:
                continue
            try:
                dibuat = datetime.datetime.fromtimestamp(int(h["dibuat_pada"]) / 1000, tz).date()
            except Exception:
                continue
            if hari < dibuat:
                continue
            penanda = f"_dzikir_{h.get('slug')}_{h.get('id')}_"
            if any(penanda in str(b.get("_id", "")) for b in baris):
                continue
            hasil.append(baru("dzikir", h.get("slug"), h.get("id"), waktu_dzikir=h.get("waktu_dzikir")))
    return hasil


def kelengkapan_selisih(log_lolos):
    """{uid: (jumlah_null, jumlah_relevan)} untuk sholat wajib & dzikir pagi/petang yang dikerjakan."""
    hasil = {}
    for l in log_lolos:
        relevan = l.get("status") == "dikerjakan" and (
            l.get("jenis_ibadah") == "sholat_wajib"
            or (l.get("jenis_ibadah") == "dzikir" and l.get("nama_detail") in ("dzikir_pagi", "dzikir_petang")))
        if not relevan:
            continue
        n, t = hasil.get(l["user_id"], (0, 0))
        hasil[l["user_id"]] = (n + (l.get("selisih_menit_dari_adzan") is None), t + 1)
    return hasil


def hitung(nilai_nilai):
    """Hitungan per nilai, terurut dari terbanyak; None ditulis "(kosong)"."""
    h = {}
    for v in nilai_nilai:
        k = "(kosong)" if v is None else v
        h[k] = h.get(k, 0) + 1
    return sorted(h.items(), key=lambda kv: (-kv[1], str(kv[0])))


def log_tertinggal(log_lolos):
    """Baris status "tidak" yang TERSIMPAN = pengakuan lewat tombol Tertinggal (aplikasi tidak
    pernah menulis "tidak" hasil penyimpulan). Hasil: hitungan per (jenis_ibadah, nama_detail)."""
    return hitung(f"{l.get('jenis_ibadah')}/{l.get('nama_detail') or '-'}"
                  for l in log_lolos if l.get("status") == "tidak")


# ---------- akses Firestore (baca saja) ----------

def token_akses():
    if os.environ.get("AHA_ACCESS_TOKEN"):
        return os.environ["AHA_ACCESS_TOKEN"]
    cfg_path = os.path.expanduser("~/.config/configstore/firebase-tools.json")
    try:
        cfg = json.load(open(cfg_path, encoding="utf-8"))
        refresh = cfg["tokens"]["refresh_token"]
    except (OSError, KeyError):
        sys.exit("Belum login. Jalankan `firebase login` atau isi AHA_ACCESS_TOKEN.")
    # Klien OAuth publik milik Firebase CLI (sama dengan yang dipakai `firebase` sendiri).
    body = urllib.parse.urlencode({
        "refresh_token": refresh,
        "client_id": "563584335869-fgrhgmd47bqnekij5i8b5pr03ho849e6.apps.googleusercontent.com",
        "client_secret": "j9iVZfS8kkCEFUPaAeJV0sAi",
        "grant_type": "refresh_token",
    }).encode()
    return json.load(urllib.request.urlopen("https://oauth2.googleapis.com/token", body))["access_token"]


def status_auth_dari_providers(daftar_penyedia):
    """Jenis akun dari providerUserInfo Firebase Auth (tanpa email)."""
    p = set(daftar_penyedia)
    if "google.com" in p:
        return "google"
    if "password" in p:
        return "email"
    return "anonim" if not p else "lainnya"


def status_auth_dari_uid(uids, token):
    """HANYA MEMBACA Firebase Auth (Identity Toolkit, hak Admin dari login Firebase CLI): uid -> {status, ditemukan}.
    Hanya providerId yang dipakai; email dan data lain tidak disimpan atau dicetak."""
    hasil = {u: {"status": None, "ditemukan": False} for u in uids}
    daftar = sorted(uids)
    for i in range(0, len(daftar), 100):
        body = json.dumps({"localId": daftar[i:i + 100]}).encode()
        req = urllib.request.Request(
            f"https://identitytoolkit.googleapis.com/v1/projects/{PROJECT}/accounts:lookup", data=body, method="POST",
            headers={"Authorization": "Bearer " + token, "Content-Type": "application/json", "x-goog-user-project": PROJECT})
        for u in json.load(urllib.request.urlopen(req)).get("users", []):
            hasil[u["localId"]] = {
                "status": status_auth_dari_providers(x.get("providerId") for x in u.get("providerUserInfo", [])),
                "ditemukan": True,
            }
    return hasil


def ambil_koleksi(koleksi, token):
    """Semua dokumen satu koleksi (boleh subkoleksi, mis. users/{uid}/dzikir_habits), sebagai (id, field)."""
    dasar = f"https://firestore.googleapis.com/v1/projects/{PROJECT}/databases/(default)/documents/{koleksi}"
    hasil, halaman = [], None
    while True:
        url = dasar + "?pageSize=300" + (f"&pageToken={urllib.parse.quote(halaman)}" if halaman else "")
        req = urllib.request.Request(url, headers={"Authorization": "Bearer " + token, "x-goog-user-project": PROJECT})
        try:
            data = json.load(urllib.request.urlopen(req))
        except urllib.error.HTTPError as e:
            if e.code == 404:
                return hasil
            sys.exit(f"Gagal membaca {koleksi}: HTTP {e.code} {e.read().decode()[:200]}")
        for d in data.get("documents", []):
            hasil.append((d["name"].rsplit("/", 1)[-1], {k: nilai(v) for k, v in d.get("fields", {}).items()}))
        halaman = data.get("nextPageToken")
        if not halaman:
            return hasil


# ---------- keluaran ----------

def tulis_csv(path, logs, dengan_asal=False):
    lain = sorted({k for l in logs for k in l} - set(KOLOM_LOG) - {"_id", "asal"})
    kolom = ["id_log"] + (["asal"] if dengan_asal else []) + KOLOM_LOG + lain
    with open(path, "w", newline="", encoding="utf-8-sig") as f:
        w = csv.writer(f)
        w.writerow(kolom)
        for l in logs:
            baris = dict(l)
            if dengan_asal:
                baris.setdefault("asal", "tercatat")
            w.writerow([l.get("_id")] + ["" if baris.get(k) is None else baris.get(k) for k in kolom[1:]])


def tulis_ringkasan(path, waktu, total_log, log_lolos, lolos, ditolak, log_ditolak, tanpa_uid, users, dikecualikan,
                    inferensi=(), tambahan=()):
    per_alasan = {}
    for uid, alasan in ditolak.items():
        per_alasan.setdefault(alasan, []).append(uid)
    log_per_uid = {}
    for l in log_lolos:
        log_per_uid[l["user_id"]] = log_per_uid.get(l["user_id"], 0) + 1
    baris = [
        f"Ekspor dataset Aha — {waktu} (proyek {PROJECT})",
        "",
        f"Log di server            : {total_log}",
        f"Log masuk dataset        : {len(log_lolos)}",
        f"Log tanpa user_id        : {tanpa_uid}",
        f"Baris 'tidak' disimpulkan: {len(inferensi)} (hanya di logs_dengan_inferensi.csv)",
        "",
        f"Responden lolos          : {len(lolos)}",
        f"  di antaranya tanpa log : {sum(1 for u in lolos if u not in log_per_uid)}",
        f"Responden ditolak        : {len(ditolak)}",
    ]
    for alasan in [ALASAN_DIKECUALIKAN, ALASAN_TANPA_USERS, ALASAN_TANPA_SETUJU, ALASAN_DITARIK, ALASAN_DEBUG]:
        uids = sorted(per_alasan.get(alasan, []))
        baris.append(f"  - {alasan}: {len(uids)} responden, {log_ditolak.get(alasan, 0)} log")
        for u in uids:
            ket = f" ({dikecualikan[u]})" if u in dikecualikan else ""
            baris.append(f"      {u}{ket}")
    baris += list(tambahan)
    baris += ["", "Sebaran sumber_pencatatan (log masuk dataset):"]
    baris += [f"  {k:<24} {n}" for k, n in hitung(l.get("sumber_pencatatan") for l in log_lolos)] or ["  (tidak ada log)"]
    baris += ["", "Log Tertinggal (status 'tidak' yang tersimpan) per jenis_ibadah/nama_detail:"]
    baris += [f"  {k:<32} {n}" for k, n in log_tertinggal([l for l in log_lolos if l.get("status_asli") is None])] \
        or ["  (tidak ada)"]
    baris += ["", "Merek HP (manufaktur) responden lolos:"]
    baris += [f"  {k:<24} {n}" for k, n in hitung(users.get(u, {}).get("manufaktur") for u in lolos)] or ["  (tidak ada)"]
    baris += ["", "Responden lolos (uid, jumlah log):"]
    for u in sorted(lolos):
        baris.append(f"  {u}  {log_per_uid.get(u, 0)}")
    kel = kelengkapan_selisih(log_lolos)
    n_null = sum(n for n, _ in kel.values())
    n_all = sum(t for _, t in kel.values())
    baris += ["", "Kelengkapan selisih_menit_dari_adzan (sholat wajib & dzikir pagi/petang yang dikerjakan):",
              f"  total kosong: {n_null} dari {n_all}" + (f" ({100 * n_null / n_all:.0f}%)" if n_all else "")]
    for u in sorted(kel):
        n, t = kel[u]
        baris.append(f"  {u}  kosong {n}/{t}")
    baris += ["", "Akun yang dikecualikan (AKUN_DIKECUALIKAN):"]
    baris += [f"  {u}  {k}" for u, k in dikecualikan.items()]
    with open(path, "w", encoding="utf-8") as f:
        f.write("\n".join(baris) + "\n")


def _persen(n, t):
    return f"{n} dari {t}" + (f" ({100 * n / t:.0f}%)" if t else "")


def baris_ringkasan_paket4(biodata, mingguan, kosong, aturan, periode_baris, sertakan_belum_lengkap=True):
    """Bagian ringkasan.txt untuk Paket 4: syarat dataset, kekosongan field, aturan fiqih."""
    bio = list(biodata.values())
    alasan = hitung(a for b in bio for a in (b["alasan_tidak_memenuhi"] or "").split("; ") if a)
    b = ["", "Syarat pengguna (Biodata.memenuhi_syarat):",
         f"  memenuhi: {sum(1 for x in bio if x['memenuhi_syarat'] == 'ya')}, "
         f"tidak: {sum(1 for x in bio if x['memenuhi_syarat'] == 'tidak')}"]
    b += [f"    - {k}: {n}" for k, n in alasan]
    st = hitung(x.get("status_syarat") for x in bio)
    b += ["  status_syarat: " + ", ".join(f"{k} {n}" for k, n in st)]
    b += ["", f"Minggu (Dataset_Mingguan): {len(mingguan)} baris, masuk_dataset = ya: "
              f"{sum(1 for m in mingguan if m['masuk_dataset'] == 'ya')} (syarat hari_aktif >= {HARI_AKTIF_MIN}; "
              + ("peserta belum_lengkap ikut)" if sertakan_belum_lengkap else "hanya peserta memenuhi, --hanya-lengkap)")]
    t = kosong["sholat_wajib_dikerjakan"]
    b += ["", "Kekosongan field (sholat wajib dikerjakan; notifikasi & catatan hari lampau tidak ditanya):",
          f"  cara_sholat kosong     : {_persen(kosong['cara_sholat_kosong'], t)}",
          f"  keterangan_waktu kosong: {_persen(kosong['keterangan_waktu_kosong'], t)}",
          f"Baris jadwal_tidak_tersedia (batas waktu dari jam bawaan aplikasi): {kosong['jadwal_tidak_tersedia']} log "
          f"(udzur: {kosong['jadwal_tidak_tersedia_udzur']}), "
          f"{sum(1 for p in periode_baris if p['jadwal_tidak_tersedia'] == 'ya')} periode Mode Cuti"]
    b += ["", f"Aturan fiqih kasus batas Mode Cuti (Syafi'i): {'AKTIF' if aturan['aktif'] else 'NONAKTIF'}, "
              f"MENIT_MINIMAL = {MENIT_MINIMAL} (sementara)",
          f"  haid_di_tengah_waktu: {aturan['haid_di_tengah_waktu']} baris -> wajib (status 'tidak'): "
          f"{aturan['haid_jadi_wajib']}, tetap udzur: {aturan['haid_tetap_udzur']}, "
          f"tidak bisa dinilai (jam adzan / jam haid tidak diketahui, tetap udzur): {aturan['haid_tidak_bisa_dinilai']}",
          f"  suci_di_tengah_waktu: {aturan['suci_di_tengah_waktu']} baris -> wajib: {aturan['suci_jadi_wajib']}"]
    if not aturan["aktif"]:
        b.append("  (aturan nonaktif: angka 'wajib' di atas hanya perkiraan, status tidak diubah)")
    return b


KOLOM_CEK_DEBUG = ["alasan_ditolak", "jumlah_log", "jumlah_periode_cuti", "jenis_build"] + KOLOM_BIODATA
ALASAN_CEK_DEBUG = {ALASAN_DEBUG, ALASAN_DIKECUALIKAN}


def lembar_cek_debug(logs, users, ditolak, token, mulai, minggu):
    """--sertakan-debug: profil debug & akun dikecualikan apa adanya (bentuk Biodata/Log_Ibadah/Periode_Cuti),
    untuk memeriksa bahwa build baru mengirim semua field. TIDAK ikut dataset."""
    uids = sorted(u for u, a in ditolak.items() if a in ALASAN_CEK_DEBUG and u in users)
    auth = status_auth_dari_uid({u for u in uids if not users[u].get("status_login")}, token)
    log_u = [l for l in logs if l.get("user_id") in uids]
    log_u = isi_sumber_udzur(saring_minggu(log_u, mulai, minggu))
    periode = {u: [{"_id": i, **f} for i, f in ambil_koleksi(f"users/{u}/periode_cuti", token)] for u in uids}
    bio = []
    for u in uids:
        b = baris_biodata(u, users[u], auth.get(u))
        b.update(alasan_ditolak=ditolak[u], jumlah_log=sum(1 for l in log_u if l["user_id"] == u),
                 jumlah_periode_cuti=len(periode[u]), jenis_build=users[u].get("jenis_build"))
        bio.append(b)
    return [
        ("Cek_Debug", KOLOM_CEK_DEBUG, bio),
        ("Cek_Debug_Log", KOLOM_LOG_IBADAH, [baris_log_ibadah(l) for l in log_u]),
        ("Cek_Debug_Periode_Cuti", KOLOM_PERIODE_CUTI, baris_periode_cuti(periode, log_u)),
    ]


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--keluar", help="folder keluaran (bawaan: ekspor/dataset_<waktu>/ di akar proyek)")
    ap.add_argument("--mulai", type=cek_mulai, help="hari pertama penelitian, YYYY-MM-DD, harus Senin")
    ap.add_argument("--minggu", type=int, default=4,
                    help="jumlah minggu penelitian (bawaan 4; dipakai bila --mulai diisi)")
    ap.add_argument("--sertakan-debug", action="store_true",
                    help="KHUSUS pengecekan: profil build debug & akun dikecualikan ditulis ke lembar Cek_Debug "
                         "(+ Cek_Debug_Log, Cek_Debug_Periode_Cuti). Dataset utama tetap membuangnya.")
    ap.add_argument("--hanya-lengkap", action="store_true",
                    help="minggu peserta status_syarat belum_lengkap (domisili/login/umur belum diisi) tidak masuk_dataset")
    ap.add_argument("--tanpa-aturan-cuti", action="store_true",
                    help="jangan terapkan aturan fiqih kasus batas Mode Cuti (status apa adanya dari aplikasi)")
    args = ap.parse_args()
    if args.minggu < 1:
        ap.error("--minggu minimal 1")

    waktu = datetime.datetime.now().strftime("%Y%m%d_%H%M%S")
    akar = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    keluar = args.keluar or os.path.join(akar, "ekspor", f"dataset_{waktu}")
    os.makedirs(keluar, exist_ok=True)

    token = token_akses()
    logs = [{"_id": i, **f} for i, f in ambil_koleksi("logs", token)]
    users = dict(ambil_koleksi("users", token))
    log_lolos, lolos, ditolak, log_ditolak, tanpa_uid = saring(logs, users)
    mulai, minggu = args.mulai, args.minggu
    if mulai is None:
        tanggal = sorted(l["tanggal"] for l in log_lolos if l.get("tanggal"))
        awal = datetime.date.fromisoformat(tanggal[0]) if tanggal else datetime.date.today()
        mulai = awal - datetime.timedelta(days=awal.weekday())
        akhir = datetime.date.fromisoformat(tanggal[-1]) if tanggal else mulai
        minggu = (akhir - mulai).days // 7 + 1
    log_lolos = isi_sumber_udzur(saring_minggu(log_lolos, mulai, minggu))

    periode = {u: [{"_id": i, **f} for i, f in ambil_koleksi(f"users/{u}/periode_cuti", token)] for u in lolos}
    log_aturan, aturan = terapkan_aturan_kasus_batas(
        log_lolos, periode, aktif=TERAPKAN_ATURAN_KASUS_BATAS and not args.tanpa_aturan_cuti)
    auth = status_auth_dari_uid({u for u in lolos if not users[u].get("status_login")}, token)
    biodata = {u: baris_biodata(u, users[u], auth.get(u)) for u in lolos}
    mingguan = fitur_mingguan(log_aturan, biodata, mulai, sertakan_belum_lengkap=not args.hanya_lengkap)
    bulanan = ringkasan_bulanan(mingguan, biodata)
    periode_baris = baris_periode_cuti(periode, log_lolos)
    log_baris = [baris_log_ibadah(l) for l in log_aturan]

    lembar = [
        ("Dataset_Mingguan", KOLOM_MINGGUAN, mingguan),
        ("Ringkasan_Bulanan", KOLOM_BULANAN, bulanan),
        ("Biodata", KOLOM_BIODATA, [biodata[u] for u in sorted(biodata)]),
        ("Log_Ibadah", KOLOM_LOG_IBADAH, log_baris),
        ("Periode_Cuti", KOLOM_PERIODE_CUTI, periode_baris),
    ]
    if args.sertakan_debug:
        lembar += lembar_cek_debug(logs, users, ditolak, token, mulai, minggu)
    for nama, kolom, baris in lembar:
        tulis_tabel_csv(os.path.join(keluar, f"{nama}.csv"), kolom, baris)
    xlsx_sederhana.tulis_xlsx(
        os.path.join(keluar, "dataset_aha.xlsx"),
        [(n, k, [[b.get(c) for c in k] for b in bs]) for n, k, bs in lembar] + [("Keterangan", None, KETERANGAN)])

    dzikir = {u: [{"id": i, **f} for i, f in ambil_koleksi(f"users/{u}/dzikir_habits", token)] for u in lolos}
    inferensi = inferensi_tidak(log_aturan, users, dzikir)
    for l in inferensi:
        l["minggu_ke"] = minggu_ke(l["tanggal"], mulai)
    gabungan = sorted(log_aturan + inferensi, key=lambda l: (l.get("user_id", ""), l.get("tanggal", ""), l.get("_id", "")))
    tulis_csv(os.path.join(keluar, "logs_dengan_inferensi.csv"), gabungan, dengan_asal=True)

    akhir = mulai + datetime.timedelta(days=7 * minggu - 1)
    print(f"Periode: {mulai} s.d. {akhir} ({minggu} minggu)")
    tulis_ringkasan(os.path.join(keluar, "ringkasan.txt"), waktu, len(logs), log_lolos, lolos, ditolak,
                    log_ditolak, tanpa_uid, users, AKUN_DIKECUALIKAN, inferensi,
                    tambahan=[f"", f"Periode penelitian: {mulai} s.d. {akhir} ({minggu} minggu)"]
                    + baris_ringkasan_paket4(biodata, mingguan, kekosongan(log_aturan), aturan, periode_baris,
                                             sertakan_belum_lengkap=not args.hanya_lengkap))
    print(f"{len(log_lolos)} log dari {len(lolos)} responden, {len(mingguan)} baris mingguan -> {keluar}")
    print(f"{len(ditolak)} responden ditolak; rincian di ringkasan.txt")


if __name__ == "__main__":
    main()
