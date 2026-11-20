#!/usr/bin/env python3
"""
Ekspor dataset penelitian dari Firestore (HANYA MEMBACA; tidak menulis apa pun ke server).

Menarik semua dokumen `logs`, lalu hanya menyimpan log milik responden yang:
  1. punya dokumen users/{uid},
  2. dokumen itu berisi disetujui_pada (menyetujui di layar persetujuan),
  3. dokumen itu TIDAK berisi ditarik_pada (belum berhenti ikut), dan
  4. tidak ada di AKUN_DIKECUALIKAN (akun uji / akun peneliti).

Keluaran (di folder ekspor/, diabaikan git karena berisi data responden):
  logs.csv                   log yang lolos, satu baris per dokumen (apa adanya dari server)
  logs_dengan_inferensi.csv  logs.csv + baris "tidak" hasil penyimpulan (kolom asal), lihat
                             inferensi_tidak(): keputusan B dan 4.4
  kelengkapan_sholat.csv     fitur kelengkapan sholat wajib per responden (per minggu bila --mulai)
  ringkasan.txt              responden lolos/ditolak beserta alasannya, rekap per kode
                             responden (kelompok), sebaran sumber_pencatatan, log Tertinggal,
                             merek HP, kelengkapan selisih_menit_dari_adzan, dan kode yang
                             dipakai >1 ID

MINGGU PENELITIAN (A1): Senin 00:00 s.d. Minggu 23:59 waktu lokal pengguna. Kolom `tanggal`
sudah tanggal lokal HP saat ibadah (zona = offset_waktu), jadi minggu dihitung dari tanggal itu:
  minggu_ke = ((tanggal - mulai).days // 7) + 1
Dengan --mulai (harus Senin) dan --minggu N, log di luar [mulai, mulai + 7N hari) tidak masuk
dataset (juga tidak ikut inferensi). Tanpa --mulai semua log dipakai dan minggu_ke kosong.

HARI AKTIF DAN KELENGKAPAN SHOLAT WAJIB (A4), ditulis ke kelengkapan_sholat.csv:
  - Hari aktif = hari yang punya >= 1 catatan apa pun (ibadah apa saja, status apa saja) dari
    responden itu. Hari tanpa catatan sama sekali = hari TIDAK AKTIF (tidak diketahui), BUKAN
    "tidak dikerjakan": tidak masuk pembilang maupun penyebut.
  - kelengkapan_sholat_wajib = dikerjakan / (5 x hari_aktif - jumlah_udzur)
  - kelengkapan per waktu    = dikerjakan waktu itu / (hari_aktif - udzur waktu itu)
    waktu: subuh, dzuhur (Jumat dihitung sebagai slot dzuhur), ashar, maghrib, isya.
  - "dikerjakan" = baris status dikerjakan (Tertinggal / "tidak" tidak dihitung). Penyebut 0
    (mis. seluruh periode Mode Cuti) -> kolom kosong.
  Ini sama dengan aturan inferensi_tidak(): "tidak" hanya disimpulkan pada hari aktif.

UDZUR: sejak perbaikan A1-A4 aplikasi menulis sumber_pencatatan = otomatis_mode_cuti untuk baris
udzur. Baris udzur lama (sumber null) diisi nilai yang sama di keluaran ekspor (isi_sumber_udzur)
supaya tidak tertukar dengan data rusak.

kode_responden adalah kode KELOMPOK (mis. PE-01-UNP), dibakukan dengan normalisasi_kode()
sama seperti aplikasi (huruf besar, tanpa spasi), jadi data lama "pe-01-unp " ikut terkelompok.
Di logs.csv kode baku ditambahkan sebagai kolom kode_responden.

Autentikasi: token akses Google dari variabel lingkungan AHA_ACCESS_TOKEN bila ada;
selain itu memakai login Firebase CLI di komputer ini (`firebase login`).

Pemakaian:
  python tools/ekspor_dataset.py                 # ke ekspor/dataset_<waktu>/
  python tools/ekspor_dataset.py --keluar D:/x   # ke folder lain
  python tools/ekspor_dataset.py --mulai 2026-11-23 --minggu 4   # hanya 4 minggu penelitian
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

PROJECT = "aha-jurnal-ibadah-muslim"

# Akun yang TIDAK boleh masuk dataset (akun uji, akun peneliti). Ubah di sini saja.
AKUN_DIKECUALIKAN = {
    "CGaucK5NM1W8rfpSUjn4h5Q3YSv1": "akun uji penelitian (khabibhusein14)",
    "wFx2J0kZoIfNjWwbJF0pZx2I5qw2": "HP peneliti (Xiaomi, akun tanpa login)",
    "XeBUPqWyjEWS40m6BHLstKZYBxV2": "HP uji Mi 10T Pro (akun tanpa login, 8 Nov 2026)",
}

# Urutan kolom CSV = field `logs` (ResearchSchema.Log). Field tak dikenal ditambahkan di belakang.
KOLOM_LOG = [
    "user_id", "kode_responden", "tanggal", "minggu_ke", "jenis_ibadah", "nama_detail", "nama_detail_asli", "status",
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
]

ALASAN_DIKECUALIKAN = "dikecualikan (akun uji/peneliti)"
ALASAN_TANPA_USERS = "tidak ada users/{uid}"
ALASAN_TANPA_SETUJU = "users/{uid} tanpa disetujui_pada"
ALASAN_DITARIK = "berhenti ikut (ditarik_pada terisi)"


# ---------- logika penyaringan (murni, diuji di tools/test_ekspor_dataset.py) ----------

def alasan_ditolak(uid, profil, dikecualikan=None):
    """None bila responden lolos; selain itu alasan penolakannya. `profil` = isi users/{uid} atau None."""
    dikecualikan = AKUN_DIKECUALIKAN if dikecualikan is None else dikecualikan
    if uid in dikecualikan:
        return ALASAN_DIKECUALIKAN
    if profil is None:
        return ALASAN_TANPA_USERS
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
    modul (A4). Hasil: daftar dict terurut (user_id, minggu_ke) berisi hari_aktif, udzur,
    dikerjakan, kelengkapan_sholat_wajib, dan per waktu: dikerjakan_<w>, udzur_<w>, kelengkapan_<w>.
    """
    grup = {}
    for l in log_lolos:
        kunci = (l["user_id"], l.get("minggu_ke") if per_minggu else None)
        g = grup.setdefault(kunci, {"hari": set(), "slot": {}})
        if l.get("tanggal"):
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
        total_dik = total_udz = 0
        for w in WAKTU_KELENGKAPAN:
            dik = sum(1 for (_, ww), st in g["slot"].items() if ww == w and st == "dikerjakan")
            udz = sum(1 for (_, ww), st in g["slot"].items() if ww == w and st == "udzur")
            penyebut = aktif - udz
            baris[f"dikerjakan_{w}"] = dik
            baris[f"udzur_{w}"] = udz
            baris[f"kelengkapan_{w}"] = round(dik / penyebut, 4) if penyebut > 0 else None
            total_dik += dik
            total_udz += udz
        penyebut = 5 * aktif - total_udz
        baris["dikerjakan"] = total_dik
        baris["udzur"] = total_udz
        baris["kelengkapan_sholat_wajib"] = round(total_dik / penyebut, 4) if penyebut > 0 else None
        hasil.append(baris)
    return hasil


KOLOM_KELENGKAPAN = (["user_id", "kode_responden", "minggu_ke", "hari_aktif", "dikerjakan", "udzur",
                      "kelengkapan_sholat_wajib"]
                     + [f"{a}_{w}" for w in WAKTU_KELENGKAPAN for a in ("dikerjakan", "udzur", "kelengkapan")])


def tulis_kelengkapan(path, baris_baris, users):
    with open(path, "w", newline="", encoding="utf-8-sig") as f:
        w = csv.writer(f)
        w.writerow(KOLOM_KELENGKAPAN)
        for b in baris_baris:
            b = dict(b, kode_responden=kode_dari(users, b["user_id"]))
            w.writerow(["" if b.get(k) is None else b.get(k) for k in KOLOM_KELENGKAPAN])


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
      - hanya pada hari yang punya >= 1 catatan apa pun dari responden itu (keputusan B);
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
        if not tanggal:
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


def normalisasi_kode(kode):
    """Sama dengan ResearchSchema.Profil.normalisasiKodeResponden: buang semua spasi, huruf besar.
    Kosong / bukan string = None. Format tidak divalidasi ulang di sini (sudah dijaga rules)."""
    if not isinstance(kode, str):
        return None
    baku = "".join(kode.split()).upper()
    return baku or None


def kode_dari(users, uid):
    return normalisasi_kode(users.get(uid, {}).get("kode_responden"))


def kode_ganda(lolos, users):
    """{kode_responden: [uid, ...]} untuk kode yang dipakai lebih dari satu ID.
    Catatan: kode responden adalah kode KELOMPOK, jadi satu kode memang dipakai banyak orang;
    daftar ini hanya berguna untuk kode perorangan (bila nanti dipakai)."""
    per_kode = {}
    for u in lolos:
        kode = kode_dari(users, u)
        if kode:
            per_kode.setdefault(kode, []).append(u)
    return {k: sorted(v) for k, v in per_kode.items() if len(v) > 1}


def rekap_per_kode(lolos, users, log_lolos):
    """{kode atau None: {"responden", "log", "pertama", "terakhir"}}; None = responden tanpa kode."""
    hasil = {}
    for u in lolos:
        r = hasil.setdefault(kode_dari(users, u), {"responden": 0, "log": 0, "pertama": None, "terakhir": None})
        r["responden"] += 1
    for l in log_lolos:
        r = hasil[kode_dari(users, l["user_id"])]
        r["log"] += 1
        t = l.get("tanggal")
        if t:
            r["pertama"] = t if r["pertama"] is None else min(r["pertama"], t)
            r["terakhir"] = t if r["terakhir"] is None else max(r["terakhir"], t)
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
                    inferensi=()):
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
    for alasan in [ALASAN_DIKECUALIKAN, ALASAN_TANPA_USERS, ALASAN_TANPA_SETUJU, ALASAN_DITARIK]:
        uids = sorted(per_alasan.get(alasan, []))
        baris.append(f"  - {alasan}: {len(uids)} responden, {log_ditolak.get(alasan, 0)} log")
        for u in uids:
            ket = f" ({dikecualikan[u]})" if u in dikecualikan else ""
            baris.append(f"      {u}{ket}")
    rekap = rekap_per_kode(lolos, users, log_lolos)
    baris += ["", "Rekap per kode responden (kelompok): responden, log, tanggal log pertama s.d. terakhir:"]
    urut = sorted((k for k in rekap if k is not None)) + ([None] if None in rekap else [])
    for k in urut:
        r = rekap[k]
        rentang = f"{r['pertama']} s.d. {r['terakhir']}" if r["pertama"] else "belum ada log"
        baris.append(f"  {k or '(tanpa kode)':<16} {r['responden']:>4} responden {r['log']:>6} log   {rentang}")
    if not rekap:
        baris.append("  (belum ada responden)")
    baris += ["", "Sebaran sumber_pencatatan (log masuk dataset):"]
    baris += [f"  {k:<24} {n}" for k, n in hitung(l.get("sumber_pencatatan") for l in log_lolos)] or ["  (tidak ada log)"]
    baris += ["", "Log Tertinggal (status 'tidak' yang tersimpan) per jenis_ibadah/nama_detail:"]
    baris += [f"  {k:<32} {n}" for k, n in log_tertinggal(log_lolos)] or ["  (tidak ada)"]
    baris += ["", "Merek HP (manufaktur) responden lolos:"]
    baris += [f"  {k:<24} {n}" for k, n in hitung(users.get(u, {}).get("manufaktur") for u in lolos)] or ["  (tidak ada)"]
    baris += ["", "Responden lolos (uid, kode responden, jumlah log):"]
    for u in sorted(lolos):
        kode = kode_dari(users, u) or "-"
        baris.append(f"  {u}  {kode}  {log_per_uid.get(u, 0)}")
    kel = kelengkapan_selisih(log_lolos)
    n_null = sum(n for n, _ in kel.values())
    n_all = sum(t for _, t in kel.values())
    baris += ["", "Kelengkapan selisih_menit_dari_adzan (sholat wajib & dzikir pagi/petang yang dikerjakan):",
              f"  total kosong: {n_null} dari {n_all}" + (f" ({100 * n_null / n_all:.0f}%)" if n_all else "")]
    for u in sorted(kel):
        n, t = kel[u]
        baris.append(f"  {u}  kosong {n}/{t}")
    ganda = kode_ganda(lolos, users)
    baris += ["", "Kode responden yang dipakai lebih dari satu ID (wajar untuk kode kelompok):"]
    baris += [f"  {k}: {', '.join(v)}" for k, v in sorted(ganda.items())] or ["  (tidak ada)"]
    baris += ["", "Akun yang dikecualikan (AKUN_DIKECUALIKAN):"]
    baris += [f"  {u}  {k}" for u, k in dikecualikan.items()]
    with open(path, "w", encoding="utf-8") as f:
        f.write("\n".join(baris) + "\n")


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--keluar", help="folder keluaran (bawaan: ekspor/dataset_<waktu>/ di akar proyek)")
    ap.add_argument("--mulai", type=cek_mulai, help="hari pertama penelitian, YYYY-MM-DD, harus Senin")
    ap.add_argument("--minggu", type=int, default=4,
                    help="jumlah minggu penelitian (bawaan 4; dipakai bila --mulai diisi)")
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
    log_lolos = isi_sumber_udzur(saring_minggu(log_lolos, args.mulai, args.minggu))
    dzikir = {u: [{"id": i, **f} for i, f in ambil_koleksi(f"users/{u}/dzikir_habits", token)] for u in lolos}
    inferensi = inferensi_tidak(log_lolos, users, dzikir)
    for l in inferensi:
        l["minggu_ke"] = minggu_ke(l["tanggal"], args.mulai) if args.mulai else None
    for l in log_lolos + inferensi:
        l["kode_responden"] = kode_dari(users, l["user_id"])

    tulis_csv(os.path.join(keluar, "logs.csv"), log_lolos)
    gabungan = sorted(log_lolos + inferensi, key=lambda l: (l.get("user_id", ""), l.get("tanggal", ""), l.get("_id", "")))
    tulis_csv(os.path.join(keluar, "logs_dengan_inferensi.csv"), gabungan, dengan_asal=True)
    tulis_kelengkapan(os.path.join(keluar, "kelengkapan_sholat.csv"),
                      kelengkapan_sholat(log_lolos, per_minggu=args.mulai is not None), users)
    if args.mulai:
        akhir = args.mulai + datetime.timedelta(days=7 * args.minggu - 1)
        print(f"Periode: {args.mulai} s.d. {akhir} ({args.minggu} minggu)")
    tulis_ringkasan(os.path.join(keluar, "ringkasan.txt"), waktu, len(logs), log_lolos, lolos, ditolak,
                    log_ditolak, tanpa_uid, users, AKUN_DIKECUALIKAN, inferensi)
    print(f"{len(log_lolos)} log dari {len(lolos)} responden -> {keluar}")
    print(f"{len(ditolak)} responden ditolak; rincian di ringkasan.txt")


if __name__ == "__main__":
    main()
