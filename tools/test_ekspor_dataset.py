"""Tes penyaringan ekspor dataset (tanpa server). Jalankan: python -m unittest tools/test_ekspor_dataset.py"""
import csv
import datetime
import os
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import ekspor_dataset as e  # noqa: E402

SETUJU = {"disetujui_pada": "2026-11-01T00:00:00Z", "jenis_kelamin": "laki_laki"}


def log(uid, tanggal="2026-11-02", **f):
    return {"_id": f"{uid}_{tanggal}_x", "user_id": uid, "tanggal": tanggal, "jenis_ibadah": "sholat_wajib",
            "status": "dikerjakan", **f}


class SaringTest(unittest.TestCase):
    def setUp(self):
        self.users = {
            "ok": dict(SETUJU),
            "tanpaSetuju": {"jenis_kelamin": "perempuan"},
            "setujuNull": dict(SETUJU, disetujui_pada=None),
            "ditarik": dict(SETUJU, ditarik_pada="2026-11-05T00:00:00Z"),
            "uji": dict(SETUJU),
            "okTanpaLog": dict(SETUJU),
            "debug": dict(SETUJU, jenis_build="debug"),
            "rilis": dict(SETUJU, jenis_build="rilis"),
        }
        self.logs = [log("ok"), log("ok", "2026-11-03"), log("tanpaSetuju"), log("setujuNull"),
                     log("ditarik"), log("ditarik", "2026-11-04"), log("uji"), log("yatim"), log("debug"),
                     {"_id": "rusak", "tanggal": "2026-11-02"}]
        self.hasil = e.saring(self.logs, self.users, dikecualikan={"uji": "akun uji"})

    def test_hanya_yang_setuju_dan_tidak_ditarik_yang_lolos(self):
        log_lolos, lolos, *_ = self.hasil
        self.assertEqual({"ok", "okTanpaLog", "rilis"}, lolos)
        self.assertEqual(2, len(log_lolos))
        self.assertTrue(all(l["user_id"] == "ok" for l in log_lolos))

    def test_alasan_penolakan(self):
        _, _, ditolak, log_ditolak, tanpa_uid = self.hasil
        self.assertEqual({
            "tanpaSetuju": e.ALASAN_TANPA_SETUJU,
            "setujuNull": e.ALASAN_TANPA_SETUJU,
            "ditarik": e.ALASAN_DITARIK,
            "uji": e.ALASAN_DIKECUALIKAN,
            "yatim": e.ALASAN_TANPA_USERS,
            "debug": e.ALASAN_DEBUG,
        }, ditolak)
        self.assertEqual(1, log_ditolak[e.ALASAN_DEBUG])
        self.assertEqual(2, log_ditolak[e.ALASAN_DITARIK])
        self.assertEqual(2, log_ditolak[e.ALASAN_TANPA_SETUJU])
        self.assertEqual(1, tanpa_uid)

    def test_status_login_dari_profil_atau_auth(self):
        lama = dict(SETUJU, rentang_umur="19-25", negara="Indonesia")
        self.assertEqual(("google", "profil"), e.status_login_efektif(dict(lama, status_login="google")))
        self.assertEqual(("email", "auth"), e.status_login_efektif(lama, {"status": "email", "ditemukan": True}))
        # Anonim dari Auth / tidak ditemukan: tidak memenuhi.
        self.assertIn("akun anonim", e.alasan_tidak_memenuhi(lama, {"status": "anonim", "ditemukan": True}))
        self.assertIn("akun tidak ada di Auth", e.alasan_tidak_memenuhi(lama, {"status": None, "ditemukan": False}))
        self.assertEqual([], e.alasan_tidak_memenuhi(lama, {"status": "google", "ditemukan": True}))
        b = e.baris_biodata("x", lama, {"status": "google", "ditemukan": True})
        self.assertEqual(("google", "auth", "ya", None), (b["status_login"], b["status_login_sumber"], b["memenuhi_syarat"], b["umur"]))
        self.assertEqual("google", e.status_auth_dari_providers(["password", "google.com"]))
        self.assertEqual("anonim", e.status_auth_dari_providers([]))

    def test_status_syarat_belum_lengkap(self):
        p = dict(SETUJU, negara="Indonesia", status_login="google", umur=22)
        cek = lambda q, auth=None: e.baris_biodata("x", q, auth)["status_syarat"]
        self.assertEqual("memenuhi", cek(p))
        self.assertEqual("belum_lengkap", cek(dict(p, negara=None)))  # domisili kosong
        self.assertEqual("belum_lengkap", cek(dict(p, status_login="anonim")))
        self.assertEqual("belum_lengkap", cek(dict(p, negara=None, status_login="anonim", umur=None)))  # umur kosong tanpa rentang
        lama = dict(SETUJU, rentang_umur="19-25")  # profil lama: negara & status_login kosong
        self.assertEqual("belum_lengkap", cek(lama, {"status": "anonim", "ditemukan": True}))
        self.assertEqual("belum_lengkap", cek(lama, None))  # jenis akun tidak diketahui
        self.assertEqual("tidak_memenuhi", cek(dict(p, umur=16)))
        self.assertEqual("tidak_memenuhi", cek(dict(p, umur=None, rentang_umur="15-18")))  # bisa di bawah 18
        self.assertEqual("tidak_memenuhi", cek(dict(p, negara="Malaysia")))
        self.assertEqual("tidak_memenuhi", cek(lama, {"status": None, "ditemukan": False}))  # akun dihapus
        self.assertEqual("tidak", e.baris_biodata("x", dict(p, negara=None))["memenuhi_syarat"])  # syarat ketat tetap

    def test_rentang_umur_lama_hanya_untuk_kriteria(self):
        p = dict(SETUJU, negara="Indonesia", status_login="google")
        self.assertEqual([], e.alasan_tidak_memenuhi(dict(p, rentang_umur="19-25")))
        self.assertIn("umur tidak diketahui", e.alasan_tidak_memenuhi(dict(p, rentang_umur="15-18")))
        self.assertIsNone(e.baris_biodata("x", dict(p, rentang_umur="26-35"))["umur"])

    def test_profil_debug_dibuang_walau_setuju(self):
        self.assertEqual(e.ALASAN_DEBUG, e.alasan_ditolak("x", dict(SETUJU, jenis_build="debug")))
        self.assertIsNone(e.alasan_ditolak("x", dict(SETUJU, jenis_build="rilis")))
        self.assertIsNone(e.alasan_ditolak("x", dict(SETUJU)))  # versi lama tanpa jenis_build

    def test_pengecualian_menang_atas_persetujuan(self):
        self.assertEqual(e.ALASAN_DIKECUALIKAN, e.alasan_ditolak("uji", dict(SETUJU), {"uji": "x"}))

    def test_daftar_bawaan_memuat_akun_peneliti(self):
        self.assertTrue(any(u.startswith("CGaucK") for u in e.AKUN_DIKECUALIKAN))
        self.assertTrue(any(u.startswith("wFx2J0") for u in e.AKUN_DIKECUALIKAN))
        self.assertTrue(any(u.startswith("WNSsz2") for u in e.AKUN_DIKECUALIKAN))  # akun pengembang
        self.assertEqual(e.ALASAN_DIKECUALIKAN, e.alasan_ditolak("CGaucK5NM1W8rfpSUjn4h5Q3YSv1", dict(SETUJU)))

    def test_konversi_nilai_rest(self):
        self.assertEqual(5, e.nilai({"integerValue": "5"}))
        self.assertIsNone(e.nilai({"nullValue": None}))
        self.assertEqual({"a": ["x"]}, e.nilai({"mapValue": {"fields": {"a": {"arrayValue": {"values": [{"stringValue": "x"}]}}}}}))

    def test_csv_dan_ringkasan(self):
        log_lolos, lolos, ditolak, log_ditolak, tanpa_uid = self.hasil
        with tempfile.TemporaryDirectory() as d:
            e.tulis_csv(os.path.join(d, "logs.csv"), log_lolos)
            with open(os.path.join(d, "logs.csv"), encoding="utf-8-sig") as f:
                rows = list(csv.DictReader(f))
            self.assertEqual(["ok", "ok"], [r["user_id"] for r in rows])
            self.assertEqual("", rows[0]["jumlah"])
            e.tulis_ringkasan(os.path.join(d, "r.txt"), "t", len(self.logs), log_lolos, lolos, ditolak,
                              log_ditolak, tanpa_uid, self.users, {"uji": "akun uji"})
            with open(os.path.join(d, "r.txt"), encoding="utf-8") as f:
                teks = f.read()
            self.assertIn("Responden lolos          : 3", teks)
            self.assertIn("Responden ditolak        : 6", teks)
            self.assertIn(e.ALASAN_DEBUG + ": 1 responden, 1 log", teks)
            self.assertNotIn("kode", teks)


def sholat(uid, tanggal, detail, status="dikerjakan", **f):
    return {"_id": f"{uid}_{tanggal}_sholat_wajib_{detail}", "user_id": uid, "tanggal": tanggal,
            "jenis_ibadah": "sholat_wajib", "nama_detail": detail, "status": status, "offset_waktu": "+07:00", **f}


class InferensiTest(unittest.TestCase):
    def detail(self, hasil, uid, tanggal, jenis="sholat_wajib"):
        return sorted(h["nama_detail"] for h in hasil if h["user_id"] == uid and h["tanggal"] == tanggal and h["jenis_ibadah"] == jenis)

    def test_hanya_hari_yang_punya_catatan_dan_slot_kosong(self):
        logs = [sholat("p", "2026-11-03", "subuh"), sholat("p", "2026-11-03", "ashar", "tidak")]
        hasil = e.inferensi_tidak(logs, {"p": {"jenis_kelamin": "perempuan"}})
        self.assertEqual(["dzuhur", "isya", "maghrib"], self.detail(hasil, "p", "2026-11-03"))
        self.assertTrue(all(h["status"] == "tidak" and h["asal"] == "inferensi" for h in hasil))
        # Hari tanpa catatan apa pun tidak disimpulkan.
        self.assertEqual([], self.detail(hasil, "p", "2026-11-04"))

    def test_hari_mode_cuti_tidak_disimpulkan(self):
        logs = [sholat("p", "2026-11-03", d, "udzur") for d in ["subuh", "dzuhur", "ashar", "maghrib", "isya"]]
        self.assertEqual([], e.inferensi_tidak(logs, {"p": {"jenis_kelamin": "perempuan"}}))

    def test_tengah_hari_jumat_untuk_laki_laki(self):
        jumat = "2026-11-06"
        hasil = e.inferensi_tidak([sholat("l", jumat, "subuh")], {"l": {"jenis_kelamin": "laki_laki"}})
        self.assertIn("jumat", self.detail(hasil, "l", jumat))
        self.assertNotIn("dzuhur", self.detail(hasil, "l", jumat))
        # Sudah Ganti Dzuhur: tengah hari dianggap terisi.
        hasil = e.inferensi_tidak([sholat("l", jumat, "subuh"), sholat("l", jumat, "dzuhur")], {"l": {"jenis_kelamin": "laki_laki"}})
        self.assertEqual(["ashar", "isya", "maghrib"], self.detail(hasil, "l", jumat))

    def test_dzikir_berjendela_sejak_habit_dibuat(self):
        dibuat = int(datetime.datetime(2026, 11, 3, 12, tzinfo=datetime.timezone(datetime.timedelta(hours=7))).timestamp() * 1000)
        habits = {"p": [{"id": "h1", "slug": "dzikir_pagi", "waktu_dzikir": "pagi", "dibuat_pada": dibuat},
                        {"id": "h2", "slug": "istighfar", "waktu_dzikir": "bebas", "dibuat_pada": dibuat}]}
        logs = [sholat("p", d, "subuh") for d in ["2026-11-02", "2026-11-03", "2026-11-04"]]
        logs.append({"_id": "p_2026-11-04_dzikir_dzikir_pagi_h1_1791600000000", "user_id": "p", "tanggal": "2026-11-04",
                     "jenis_ibadah": "dzikir", "nama_detail": "dzikir_pagi", "status": "dikerjakan"})
        hasil = e.inferensi_tidak(logs, {"p": {}}, habits)
        self.assertEqual([], self.detail(hasil, "p", "2026-11-02", "dzikir"))            # sebelum habit dibuat
        self.assertEqual(["dzikir_pagi"], self.detail(hasil, "p", "2026-11-03", "dzikir"))  # habit ada, tak dicatat
        self.assertEqual([], self.detail(hasil, "p", "2026-11-04", "dzikir"))            # sudah dicatat
        self.assertTrue(all(h["nama_detail"] != "istighfar" for h in hasil))             # waktu bebas


class RingkasanTambahanTest(unittest.TestCase):
    def test_kelengkapan_selisih(self):
        logs = [sholat("a", "2026-11-03", "subuh", selisih_menit_dari_adzan=5),
                sholat("a", "2026-11-03", "dzuhur", selisih_menit_dari_adzan=None),
                sholat("a", "2026-11-03", "ashar", "tidak")]
        self.assertEqual({"a": (1, 2)}, e.kelengkapan_selisih(logs))

    def test_ringkasan_memuat_rekap_sumber_tertinggal_manufaktur(self):
        users = {"a": dict(SETUJU, manufaktur="Xiaomi"), "b": dict(SETUJU, manufaktur="samsung")}
        logs = [sholat("a", "2026-11-03", "subuh", sumber_pencatatan="dari_notifikasi"),
                sholat("a", "2026-11-03", "ashar", "tidak", sumber_pencatatan="buka_aplikasi"),
                sholat("b", "2026-11-04", "isya", sumber_pencatatan="buka_aplikasi")]
        log_lolos, lolos, ditolak, log_ditolak, tanpa_uid = e.saring(logs, users, dikecualikan={})
        with tempfile.TemporaryDirectory() as d:
            p = os.path.join(d, "r.txt")
            e.tulis_ringkasan(p, "t", 3, log_lolos, lolos, ditolak, log_ditolak, tanpa_uid, users, {})
            teks = open(p, encoding="utf-8").read()
        self.assertRegex(teks, r"buka_aplikasi\s+2")
        self.assertRegex(teks, r"sholat_wajib/ashar\s+1")
        self.assertRegex(teks, r"Xiaomi\s+1")


class MingguPenelitianTest(unittest.TestCase):
    MULAI = datetime.date(2026, 11, 23)  # Senin

    def test_mulai_harus_senin(self):
        self.assertEqual(self.MULAI, e.cek_mulai("2026-11-23"))
        with self.assertRaises(ValueError):
            e.cek_mulai("2026-11-22")  # Minggu
        with self.assertRaises(ValueError):
            e.cek_mulai("2026-11-24")  # Selasa

    def test_batas_minggu_malam_vs_senin_pagi(self):
        # Minggu malam 23:59 masih minggu ke-1; Senin pagi 00:00 sudah minggu ke-2. Tanggal di log
        # sudah tanggal lokal HP (offset_waktu), jadi batasnya cukup dari tanggal.
        minggu_malam = sholat("a", "2026-11-29", "isya", jam_pencatatan="2026-11-29T16:59:00Z", offset_waktu="+07:00")
        senin_pagi = sholat("a", "2026-11-30", "subuh", jam_pencatatan="2026-11-29T17:00:00Z", offset_waktu="+07:00")
        self.assertEqual(1, e.minggu_ke(minggu_malam["tanggal"], self.MULAI))
        self.assertEqual(2, e.minggu_ke(senin_pagi["tanggal"], self.MULAI))
        self.assertEqual(1, e.minggu_ke("2026-11-23", self.MULAI))

    def test_log_di_luar_rentang_dibuang(self):
        logs = [sholat("a", t, "subuh") for t in
                ["2026-11-22", "2026-11-23", "2026-12-20", "2026-12-21"]]
        hasil = e.saring_minggu(logs, self.MULAI, 4)
        self.assertEqual(["2026-11-23", "2026-12-20"], [l["tanggal"] for l in hasil])
        self.assertEqual([1, 4], [l["minggu_ke"] for l in hasil])
        # Satu minggu saja: Minggu terakhir masuk, Senin berikutnya tidak.
        hasil = e.saring_minggu([sholat("a", "2026-11-29", "isya"), sholat("a", "2026-11-30", "subuh")], self.MULAI, 1)
        self.assertEqual(["2026-11-29"], [l["tanggal"] for l in hasil])

    def test_tanpa_mulai_semua_dipakai(self):
        hasil = e.saring_minggu([sholat("a", "2020-01-01", "subuh")], None, 4)
        self.assertEqual(1, len(hasil))
        self.assertIsNone(hasil[0]["minggu_ke"])


class KelengkapanTest(unittest.TestCase):
    def test_hari_tanpa_catatan_bukan_tidak_dikerjakan(self):
        # Hari 1: 3 dikerjakan; hari 2: hanya dzikir (tetap hari aktif); hari 3 kosong = tidak aktif.
        logs = [sholat("a", "2026-11-23", d) for d in ["subuh", "dzuhur", "ashar"]]
        logs.append({"_id": "x", "user_id": "a", "tanggal": "2026-11-24", "jenis_ibadah": "dzikir",
                     "nama_detail": "istighfar", "status": "dikerjakan"})
        b = e.kelengkapan_sholat(logs)[0]
        self.assertEqual(2, b["hari_aktif"])
        self.assertEqual(3, b["dikerjakan"])
        self.assertEqual(round(3 / 10, 4), b["kelengkapan_sholat_wajib"])
        self.assertEqual(round(1 / 2, 4), b["kelengkapan_subuh"])
        self.assertEqual(0.0, b["kelengkapan_isya"])

    def test_udzur_mengurangi_penyebut_dan_jumat_masuk_dzuhur(self):
        logs = [sholat("p", "2026-11-23", d, "udzur") for d in ["subuh", "dzuhur", "ashar", "maghrib", "isya"]]
        logs += [sholat("p", "2026-11-27", "subuh"), sholat("p", "2026-11-27", "jumat"),
                 sholat("p", "2026-11-27", "ashar", "tidak")]
        # 23 Nov juga punya satu catatan yang ditekan pengguna, jadi hari aktif.
        logs.append({"_id": "x", "user_id": "p", "tanggal": "2026-11-23", "jenis_ibadah": "dzikir",
                     "nama_detail": "istighfar", "status": "dikerjakan"})
        b = e.kelengkapan_sholat(logs)[0]
        self.assertEqual(2, b["hari_aktif"])
        self.assertEqual(5, b["udzur"])
        self.assertEqual(round(2 / (5 * 2 - 5), 4), b["kelengkapan_sholat_wajib"])
        self.assertEqual(1, b["dikerjakan_dzuhur"])
        self.assertEqual(1.0, b["kelengkapan_dzuhur"])      # 1 / (2 - 1)
        self.assertEqual(0.0, b["kelengkapan_ashar"])        # Tertinggal tidak dihitung dikerjakan

    def test_tahajud_setelah_tengah_malam_ikut_tanggal_malam(self):
        # Q4.4: tahajud pukul 02.00 tanggal 24 tercatat untuk malam 23 (tanggal = 23); hari_aktif & Log_Ibadah ikut 23.
        logs = [{"_id": "t", "user_id": "p", "tanggal": "2026-11-23", "jenis_ibadah": "sholat_sunnah", "nama_detail": "tahajud",
                 "status": "dikerjakan", "offset_waktu": "+07:00", "jam_pencatatan": "2026-11-23T19:00:00.000Z"}]
        b = e.kelengkapan_sholat(logs)[0]
        self.assertEqual(1, b["hari_aktif"])
        baris = e.baris_log_ibadah(dict(logs[0], minggu_ke=1))
        self.assertEqual("2026-11-23", baris["tanggal"])
        self.assertTrue(str(baris["jam_pencatatan"]).startswith("2026-11-24 02:00"))

    def test_hari_hanya_udzur_otomatis_tidak_aktif(self):
        # 3 hari udzur penuh + 2 hari suci: aktif 2, dan udzur hari tak aktif tidak mengurangi penyebut.
        logs = [sholat("p", f"2026-11-{h}", d, "udzur") for h in (23, 24, 25)
                for d in ["subuh", "dzuhur", "ashar", "maghrib", "isya"]]
        logs += [sholat("p", f"2026-11-{h}", d) for h in (26, 27) for d in ["subuh", "dzuhur", "ashar", "maghrib"]]
        b = e.kelengkapan_sholat(logs)[0]
        self.assertEqual(2, b["hari_aktif"])
        self.assertEqual(0, b["udzur"])  # Kamus: udzur pada hari aktif saja
        self.assertEqual(round(8 / 10, 4), b["kelengkapan_sholat_wajib"])
        self.assertEqual(1.0, b["kelengkapan_subuh"])
        self.assertEqual(0.0, b["kelengkapan_isya"])

    def test_jawaban_udzur_dan_baris_aturan_tidak_membuat_hari_aktif(self):
        logs = [sholat("p", "2026-11-23", "ashar", "udzur", sumber_pencatatan="konfirmasi_mode_cuti"),
                sholat("p", "2026-11-24", "ashar", "tidak", status_asli="udzur", aturan_fiqih="uji"),
                sholat("p", "2026-11-25", "ashar", "tidak")]  # Tertinggal: ditekan pengguna.
        self.assertEqual(1, e.kelengkapan_sholat(logs)[0]["hari_aktif"])

    def test_minggu_penuh_udzur_tidak_masuk_dataset(self):
        mulai = datetime.date(2026, 11, 23)
        logs = e.saring_minggu([sholat("p", f"2026-11-{h}", d, "udzur") for h in range(23, 30)
                                for d in ["subuh", "dzuhur", "ashar", "maghrib", "isya"]], mulai, 4)
        m = e.fitur_mingguan(logs, {"p": {"memenuhi_syarat": "ya"}}, mulai)[0]
        self.assertEqual((0, 0, None, "tidak"), (m["hari_aktif"], m["sholat_wajib_udzur"],
                                                  m["kelengkapan_sholat_wajib"], m["masuk_dataset"]))

    def test_inferensi_hanya_di_hari_aktif(self):
        # Hari mulai haid tanpa satu pun catatan pengguna: slot kosong tidak disimpulkan "tidak".
        logs = [sholat("p", "2026-11-23", d, "udzur") for d in ["ashar", "maghrib", "isya"]]
        self.assertEqual([], e.inferensi_tidak(logs, {"p": {"jenis_kelamin": "perempuan"}}))
        logs.append(sholat("p", "2026-11-23", "subuh"))
        self.assertEqual(["dzuhur"], [l["nama_detail"] for l in e.inferensi_tidak(logs, {"p": {"jenis_kelamin": "perempuan"}})])

    def test_seluruhnya_udzur_kosong(self):
        logs = [sholat("p", "2026-11-23", d, "udzur") for d in ["subuh", "dzuhur", "ashar", "maghrib", "isya"]]
        b = e.kelengkapan_sholat(logs)[0]
        self.assertIsNone(b["kelengkapan_sholat_wajib"])
        self.assertIsNone(b["kelengkapan_subuh"])

    def test_per_minggu(self):
        logs = e.saring_minggu([sholat("a", "2026-11-29", "subuh"), sholat("a", "2026-11-30", "subuh"),
                                sholat("a", "2026-11-30", "isya")], datetime.date(2026, 11, 23), 4)
        baris = e.kelengkapan_sholat(logs, per_minggu=True)
        self.assertEqual([(1, 1, 1), (2, 1, 2)], [(b["minggu_ke"], b["hari_aktif"], b["dikerjakan"]) for b in baris])
        self.assertEqual(0.4, baris[1]["kelengkapan_sholat_wajib"])

    def test_udzur_lama_diberi_sumber(self):
        logs = e.isi_sumber_udzur([sholat("p", "2026-11-23", "subuh", "udzur", sumber_pencatatan=None),
                                   sholat("p", "2026-11-23", "isya", sumber_pencatatan="buka_aplikasi")])
        self.assertEqual(["otomatis_mode_cuti", "buka_aplikasi"], [l["sumber_pencatatan"] for l in logs])


# ============================ Paket 4 ============================

DATA_UJI = os.path.join(os.path.dirname(os.path.abspath(__file__)), "data_uji")
ANGKA = {"jumlah", "jilid", "jumlah_ayat", "juz", "selisih_menit_dari_adzan", "target_hitungan", "durasi_detik"}


def baca_contoh(nama):
    with open(os.path.join(DATA_UJI, f"{nama}.csv"), encoding="utf-8-sig") as f:
        return list(csv.DictReader(f))


def log_contoh():
    """Log_Ibadah dari Contoh_Dataset_Aha_2_Responden (data dummy) dalam bentuk dokumen Firestore."""
    logs = []
    for i, r in enumerate(baca_contoh("Log_Ibadah")):
        d = {k: (None if v == "" else v) for k, v in r.items()}
        for k in ANGKA:
            if d.get(k) is not None:
                d[k] = int(float(d[k]))
        for k in ("jam_pencatatan", "jam_adzan"):
            if d.get(k):
                w = datetime.datetime.strptime(d[k], "%Y-%m-%d %H:%M").replace(tzinfo=e._tz(d["offset_waktu"]))
                d[k] = w.astimezone(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%S.123456789Z")
        d["_id"] = f"r{i}"
        logs.append(d)
    return logs


def biodata_contoh():
    hasil = {}
    for r in baca_contoh("Biodata"):
        p = {k: (None if v == "" else v) for k, v in r.items()}
        p["umur"] = int(p["umur"])
        p["pilihan_awal"] = p["pilihan_awal"].split("; ")
        p["izin_lokasi"] = p["izin_lokasi"] == "ya"
        p["izin_notifikasi"] = p["izin_notifikasi"] == "ya"
        p["disetujui_pada"] = "2026-11-30T20:51:00Z"
        p["tanggal_mulai"] = "2026-11-30T20:40:00Z"
        hasil[p["user_id"]] = e.baris_biodata(p["user_id"], p)
    return hasil


MULAI_CONTOH = datetime.date(2026, 12, 1)  # minggu contoh: 1 s.d. 7 Desember


def sama(a, b):
    try:
        return abs(float(a) - float(b)) < 0.0015
    except (TypeError, ValueError):
        return ("" if a is None else str(a)) == b


class ContohDatasetTest(unittest.TestCase):
    """Fitur mingguan dihitung ulang dari Log_Ibadah contoh harus sama dengan rumus Excel di contoh."""

    # Keputusan PM 2 Des 2026 (notifikasi opsi B): kolom ini hanya dari catatan buka_aplikasi, sedangkan
    # Contoh_Dataset dihitung dari semua sumber. Diuji tersendiri di test_kolom_1_3_0_sama_bila_semua_dari_aplikasi.
    KOLOM_DEFINISI_1_3_0 = {f"rata_selisih_{w}" for w in e.WAKTU_KELENGKAPAN} | {"proporsi_masjid"}

    def hitung(self, notif_tanpa_udzur, semua_dari_aplikasi=False):
        lama = e.NOTIFIKASI_TANPA_UDZUR
        e.NOTIFIKASI_TANPA_UDZUR = notif_tanpa_udzur
        try:
            sumber = log_contoh()
            if semua_dari_aplikasi:
                sumber = [dict(l, sumber_pencatatan="buka_aplikasi") if l.get("sumber_pencatatan") in
                          ("dari_notifikasi", "dari_notifikasi_dibuka") else l for l in sumber]
            logs, _ = e.terapkan_aturan_kasus_batas(e.saring_minggu(sumber, MULAI_CONTOH, 1), {}, aktif=False)
            bio = biodata_contoh()
            m = e.fitur_mingguan(logs, bio, MULAI_CONTOH)
            return m, e.ringkasan_bulanan(m, bio)
        finally:
            e.NOTIFIKASI_TANPA_UDZUR = lama

    def beda(self, hasil, contoh, kolom, abaikan=frozenset()):
        c = {r["user_id"]: r for r in contoh}
        kolom = [k for k in kolom if k not in abaikan]
        # Kolom yang belum ada di Contoh_Dataset (ditambahkan 28 Nov 2026) diuji tersendiri.
        return [(b["user_id"], k, b.get(k), c[b["user_id"]][k]) for b in hasil for k in kolom
                if k != "profil" and k in c[b["user_id"]] and not sama(b.get(k), c[b["user_id"]][k])]

    def test_semua_kolom_sama_dengan_contoh(self):
        # Contoh_Dataset (disesuaikan 2026-11-22): hari_aktif & proporsi_dari_notifikasi tanpa udzur.
        m, bulanan = self.hitung(notif_tanpa_udzur=True)
        self.assertEqual([], self.beda(m, baca_contoh("Dataset_Mingguan"), e.KOLOM_MINGGUAN, self.KOLOM_DEFINISI_1_3_0))
        self.assertEqual([], self.beda(bulanan, baca_contoh("Ringkasan_Bulanan"), e.KOLOM_BULANAN))

    def test_kolom_1_3_0_sama_bila_semua_dari_aplikasi(self):
        # Rumusnya tetap rumus contoh; yang berubah hanya catatan mana yang ikut dihitung.
        m, _ = self.hitung(notif_tanpa_udzur=True, semua_dari_aplikasi=True)
        beda = self.beda(m, baca_contoh("Dataset_Mingguan"), sorted(self.KOLOM_DEFINISI_1_3_0))
        self.assertEqual([], beda)

    def test_penyebut_notifikasi_dengan_udzur_hanya_beda_di_kolom_itu(self):
        m, _ = self.hitung(notif_tanpa_udzur=False)
        beda = self.beda(m, baca_contoh("Dataset_Mingguan"), e.KOLOM_MINGGUAN, self.KOLOM_DEFINISI_1_3_0)
        self.assertEqual([("u_dummy_02", "proporsi_dari_notifikasi")], [(u, k) for u, k, *_ in beda])

    def test_biodata_sama_dengan_contoh(self):
        bio = biodata_contoh()
        contoh = {r["user_id"]: r for r in baca_contoh("Biodata")}
        for uid, b in bio.items():
            for k in contoh[uid]:
                if k in ("memenuhi_syarat", "tanggal_mulai", "disetujui_pada"):
                    continue
                self.assertTrue(sama(b.get(k), contoh[uid][k]), (uid, k, b.get(k), contoh[uid][k]))
            self.assertEqual("ya", b["memenuhi_syarat"])
        self.assertEqual("2026-12-01 03:51", bio["u_dummy_01"]["disetujui_pada"])  # WIB


def wajib(uid, tanggal, detail, **f):
    f.setdefault("sumber_pencatatan", "buka_aplikasi")
    return sholat(uid, tanggal, detail, **f)


class FiturMingguanKoreksiTest(unittest.TestCase):
    MULAI = datetime.date(2026, 11, 23)

    def mingguan(self, logs, bio=None):
        logs = e.saring_minggu(logs, self.MULAI, 4)
        bio = bio or {"a": {"memenuhi_syarat": "ya"}}
        return e.fitur_mingguan(logs, bio, self.MULAI)[0]

    def test_berjamaah_pembagi_hanya_cara_sholat_terisi(self):
        logs = [wajib("a", "2026-11-23", "subuh", cara_sholat="berjamaah_masjid"),
                wajib("a", "2026-11-23", "dzuhur", cara_sholat="sendiri"),
                wajib("a", "2026-11-23", "ashar", cara_sholat=None),   # dari notifikasi: tidak ditanya
                wajib("a", "2026-11-23", "maghrib", cara_sholat="berjamaah_rumah")]
        b = self.mingguan(logs)
        self.assertEqual(round(2 / 3, 3), b["proporsi_berjamaah"])
        self.assertEqual(round(1 / 3, 3), b["proporsi_masjid"])
        self.assertIsNone(self.mingguan([wajib("a", "2026-11-23", "subuh")])["proporsi_berjamaah"])

    def test_rata_selisih_hanya_tepat_waktu(self):
        logs = [wajib("a", "2026-11-23", "subuh", selisih_menit_dari_adzan=10, keterangan_waktu="tepat_waktu"),
                wajib("a", "2026-11-24", "subuh", selisih_menit_dari_adzan=200, keterangan_waktu="qadha"),
                wajib("a", "2026-11-25", "subuh", selisih_menit_dari_adzan=90, keterangan_waktu="dicatat_terlambat"),
                wajib("a", "2026-11-26", "subuh", selisih_menit_dari_adzan=50, keterangan_waktu=None),
                wajib("a", "2026-11-27", "jumat", selisih_menit_dari_adzan=20, keterangan_waktu="tepat_waktu")]
        b = self.mingguan(logs)
        self.assertEqual(10, b["rata_selisih_subuh"])
        self.assertEqual(20, b["rata_selisih_dzuhur"])  # Jumat masuk Dzuhur
        self.assertIsNone(b["rata_selisih_isya"])
        self.assertEqual(1, b["jumlah_qadha"])

    def test_rata_selisih_hanya_buka_aplikasi_dan_jumlahnya_dicatat(self):
        logs = [wajib("a", "2026-11-23", "subuh", selisih_menit_dari_adzan=10, keterangan_waktu="tepat_waktu"),
                wajib("a", "2026-11-24", "subuh", selisih_menit_dari_adzan=40, keterangan_waktu="tepat_waktu",
                      sumber_pencatatan="dari_notifikasi"),
                wajib("a", "2026-11-25", "subuh", selisih_menit_dari_adzan=30, keterangan_waktu="tepat_waktu",
                      sumber_pencatatan="dari_notifikasi_dibuka"),
                wajib("a", "2026-11-25", "ashar", selisih_menit_dari_adzan=5, keterangan_waktu="tepat_waktu"),
                wajib("a", "2026-11-26", "isya", selisih_menit_dari_adzan=60, keterangan_waktu="tepat_waktu",
                      sumber_pencatatan="dari_notifikasi")]
        b = self.mingguan(logs)
        self.assertEqual(10, b["rata_selisih_subuh"])
        self.assertEqual(5, b["rata_selisih_ashar"])
        self.assertIsNone(b["rata_selisih_isya"])  # hanya dari notifikasi
        self.assertEqual(2, b["jumlah_catatan_selisih"])
        # Catatan dari notifikasi tetap dihitung untuk kelengkapan dan checklist.
        self.assertEqual(5, b["sholat_wajib_dikerjakan"])
        self.assertEqual(5, b["jumlah_checklist"])
        self.assertEqual(round(3 / 5, 3), b["proporsi_dari_notifikasi"])

    def test_masjid_hanya_dari_aplikasi_berjamaah_dari_semua(self):
        logs = [wajib("a", "2026-11-23", "subuh", cara_sholat="berjamaah_masjid"),
                wajib("a", "2026-11-23", "dzuhur", cara_sholat="sendiri"),
                wajib("a", "2026-11-23", "ashar", cara_sholat="berjamaah_masjid", sumber_pencatatan="dari_notifikasi"),
                wajib("a", "2026-11-23", "maghrib", cara_sholat="berjamaah_rumah", sumber_pencatatan="dari_notifikasi")]
        b = self.mingguan(logs)
        self.assertEqual(round(3 / 4, 3), b["proporsi_berjamaah"])
        self.assertEqual(round(1 / 2, 3), b["proporsi_masjid"])
        self.assertIsNone(self.mingguan([wajib("a", "2026-11-23", "subuh", cara_sholat="berjamaah_masjid",
                                               sumber_pencatatan="dari_notifikasi")])["proporsi_masjid"])

    def test_keterangan_menjelaskan_aturan_notifikasi(self):
        teks = " ".join(e.KETERANGAN)
        self.assertIn("dari_notifikasi (versi 1.3.0)", teks)
        self.assertIn("jumlah_catatan_selisih", teks)
        self.assertIn("proporsi_masjid: pembaginya sama tetapi hanya catatan buka_aplikasi", teks)

    def test_masuk_dataset_butuh_4_hari_dan_pengguna_memenuhi(self):
        logs = [wajib("a", f"2026-11-{d}", "subuh") for d in (23, 24, 25)]
        self.assertEqual("tidak", self.mingguan(logs)["masuk_dataset"])
        logs.append(wajib("a", "2026-11-26", "subuh"))
        self.assertEqual("ya", self.mingguan(logs)["masuk_dataset"])
        self.assertEqual("tidak", self.mingguan(logs, {"a": {"memenuhi_syarat": "tidak"}})["masuk_dataset"])
        belum = {"a": {"memenuhi_syarat": "tidak", "status_syarat": "belum_lengkap"}}
        self.assertEqual("ya", self.mingguan(logs, belum)["masuk_dataset"])
        self.assertEqual("tidak", e.fitur_mingguan(logs, belum, self.MULAI, sertakan_belum_lengkap=False)[0]["masuk_dataset"])
        tolak = {"a": {"memenuhi_syarat": "tidak", "status_syarat": "tidak_memenuhi"}}
        self.assertEqual("tidak", self.mingguan(logs, tolak)["masuk_dataset"])
        b = self.mingguan(logs)
        self.assertEqual(("2026-11-23", "2026-11-29"), (b["tanggal_awal"], b["tanggal_akhir"]))

    def test_checklist_tanpa_udzur_dan_tanpa_baris_aturan(self):
        logs = [wajib("a", "2026-11-23", "subuh"),
                wajib("a", "2026-11-23", "dzuhur", status="udzur"),
                wajib("a", "2026-11-23", "ashar", status="tidak"),
                wajib("a", "2026-11-23", "maghrib", status="tidak", status_asli="udzur")]
        b = self.mingguan(logs)
        self.assertEqual(2, b["jumlah_checklist"])
        self.assertEqual(1, b["jumlah_tertinggal"])
        self.assertEqual(1, b["sholat_wajib_udzur"])

    def test_puasa_wajib_bukan_sunnah(self):
        logs = [{"_id": f"p{i}", "user_id": "a", "tanggal": "2026-11-23", "jenis_ibadah": "puasa",
                 "nama_detail": d, "status": "dikerjakan"} for i, d in enumerate(["senin_kamis", "ramadan", "qadha"])]
        self.assertEqual(1, self.mingguan(logs)["jumlah_puasa_sunnah"])


class BiodataTest(unittest.TestCase):
    def test_syarat_pengguna(self):
        dasar = dict(SETUJU, umur=21, negara="Indonesia", status_login="google")
        self.assertEqual([], e.alasan_tidak_memenuhi(dasar))
        self.assertEqual(["umur < 18"], e.alasan_tidak_memenuhi(dict(dasar, umur=17)))
        self.assertEqual(["negara bukan Indonesia"], e.alasan_tidak_memenuhi(dict(dasar, negara="Malaysia")))
        self.assertEqual(["domisili kosong"], e.alasan_tidak_memenuhi(dict(dasar, negara=None)))
        self.assertEqual(["akun anonim"], e.alasan_tidak_memenuhi(dict(dasar, status_login="anonim")))
        # Data lama: rentang dewasa dianggap >= 18; tanpa umur & rentang tidak.
        lama = dict(dasar, umur=None, rentang_umur="19-25", status_login=None)
        self.assertEqual([], e.alasan_tidak_memenuhi(lama, {"status": "google", "ditemukan": True}))  # Q3: login dari Auth
        self.assertEqual(["jenis akun tidak diketahui"], e.alasan_tidak_memenuhi(lama))
        self.assertEqual(["umur tidak diketahui"], e.alasan_tidak_memenuhi(dict(lama, rentang_umur="15-18"), {"status": "google", "ditemukan": True}))

    def test_kelompok_umur(self):
        # Depkes RI 2009 (dipadatkan): muda 18-25, dewasa 26-45, lansia >= 46.
        self.assertEqual("muda", e.kelompok_umur(18))
        self.assertEqual("muda", e.kelompok_umur(25))
        self.assertEqual("dewasa", e.kelompok_umur(26))
        self.assertEqual("dewasa", e.kelompok_umur(45))
        self.assertEqual("lansia", e.kelompok_umur(46))
        self.assertIsNone(e.kelompok_umur(17))
        self.assertEqual("muda", e.kelompok_umur(None, "19-25"))
        self.assertEqual("dewasa", e.kelompok_umur(None, "26-35"))
        self.assertIsNone(e.kelompok_umur(None, ">35"))  # bisa dewasa atau lansia

    def test_ringkas_sumber_pencatatan(self):
        self.assertEqual("dari_notifikasi", e.ringkas_sumber("dari_notifikasi_dibuka"))
        self.assertEqual("dari_notifikasi", e.ringkas_sumber("dari_notifikasi"))
        self.assertEqual("otomatis_mode_cuti", e.ringkas_sumber("konfirmasi_mode_cuti"))
        self.assertEqual("otomatis_mode_cuti", e.ringkas_sumber("otomatis_mode_cuti"))
        self.assertEqual("buka_aplikasi", e.ringkas_sumber("buka_aplikasi"))
        self.assertIsNone(e.ringkas_sumber("tidak_diketahui"))
        self.assertEqual("dari_notifikasi", e.baris_log_ibadah({"sumber_pencatatan": "dari_notifikasi_dibuka"})["sumber_pencatatan"])

    def test_konsistensi_dan_perubahan_checklist(self):
        def log(uid, tgl, d="subuh"):
            return {"_id": f"{uid}{tgl}{d}", "user_id": uid, "tanggal": tgl, "jenis_ibadah": "sholat_wajib",
                    "nama_detail": d, "status": "dikerjakan", "offset_waktu": "+07:00"}
        mulai = datetime.date(2026, 12, 7)
        logs = [log("p", "2026-12-07"), log("p", "2026-12-08"),                                  # minggu 1: 2 checklist, 2 hari
                log("p", "2026-12-14"), log("p", "2026-12-14", "dzuhur"), log("p", "2026-12-15")]  # minggu 2: 3 checklist
        logs = e.saring_minggu(logs, mulai, 4)
        m = {b["minggu_ke"]: b for b in e.fitur_mingguan(logs, {"p": {}}, mulai)}
        self.assertEqual(round(2 / 7, 3), m[1]["konsistensi_mencatat"])
        self.assertIsNone(m[1]["perubahan_checklist"])
        self.assertEqual(0.5, m[2]["perubahan_checklist"])  # (3 - 2) / 2
        bulan = e.ringkasan_bulanan(list(m.values()), {"p": {}})[0]
        self.assertEqual(round(4 / 28, 3), bulan["konsistensi_bulanan"])

    def test_waktu_lokal(self):
        self.assertEqual("2026-12-01 16:00", e.waktu_lokal("2026-12-01T09:00:00.5Z", "+07:00"))
        self.assertEqual("2026-12-01 17:00", e.waktu_lokal("2026-12-01T09:00:00Z", "+08:00"))
        self.assertIsNone(e.waktu_lokal(None, "+07:00"))


def haid(uid, tanggal, detail, **f):
    return wajib(uid, tanggal, detail, status="udzur", kasus_batas_cuti="haid_di_tengah_waktu",
                 sumber_pencatatan="konfirmasi_mode_cuti", **f)


class AturanFiqihTest(unittest.TestCase):
    # Ashar 2 Des: adzan 15:00 WIB (dari catatan 1 Des: 15:10 dengan selisih 10).
    ASHAR_1DES = wajib("p", "2026-12-01", "ashar", jam_pencatatan="2026-12-01T08:10:00Z", selisih_menit_dari_adzan=10)

    def periode(self, mulai_utc):
        return {"p": [{"_id": "cuti-1", "mode_cuti_mulai": mulai_utc, "mode_cuti_selesai": None, "offset_waktu": "+07:00"}]}

    def test_haid_lama_setelah_masuk_jadi_wajib(self):
        logs = [self.ASHAR_1DES, haid("p", "2026-12-02", "ashar")]
        hasil, lap = e.terapkan_aturan_kasus_batas(logs, self.periode("2026-12-02T09:00:00Z"), aktif=True)  # 16:00
        ashar = hasil[1]
        self.assertEqual(("tidak", "udzur", 60), (ashar["status"], ashar["status_asli"], ashar["menit_sejak_masuk"]))
        self.assertEqual(1, lap["haid_jadi_wajib"])
        self.assertEqual("udzur", logs[1]["status"])  # masukan tidak diubah

    def test_haid_sesaat_setelah_masuk_tetap_udzur(self):
        logs = [self.ASHAR_1DES, haid("p", "2026-12-02", "ashar")]
        menit = e.MENIT_MINIMAL - 1
        mulai = (datetime.datetime(2026, 12, 2, 8, 0, tzinfo=datetime.timezone.utc)
                 + datetime.timedelta(minutes=menit)).strftime("%Y-%m-%dT%H:%M:%SZ")
        hasil, lap = e.terapkan_aturan_kasus_batas(logs, self.periode(mulai), aktif=True)
        self.assertEqual("udzur", hasil[1]["status"])
        self.assertEqual(1, lap["haid_tetap_udzur"])

    def test_jam_adzan_tersimpan_dipakai_langsung(self):
        # 14:50 WIB adzan tersimpan; haid 15:05 -> 15 menit (perkiraan dari catatan lain tidak dipakai).
        logs = [self.ASHAR_1DES, haid("p", "2026-12-02", "ashar", jam_adzan="2026-12-02T07:50:00Z")]
        hasil, lap = e.terapkan_aturan_kasus_batas(logs, self.periode("2026-12-02T08:05:00Z"), aktif=True)
        self.assertEqual(15, hasil[1]["menit_sejak_masuk"])
        self.assertEqual("tidak", hasil[1]["status"])
        self.assertEqual("2026-12-02 14:50", e.baris_log_ibadah(hasil[1])["jam_adzan"])

    def test_tanpa_bahan_jam_adzan_tidak_dinilai(self):
        hasil, lap = e.terapkan_aturan_kasus_batas([haid("p", "2026-12-02", "ashar")],
                                                   self.periode("2026-12-02T09:00:00Z"), aktif=True)
        self.assertEqual("udzur", hasil[0]["status"])
        self.assertEqual(1, lap["haid_tidak_bisa_dinilai"])

    def test_suci_di_tengah_waktu_pasangannya_wajib(self):
        logs = [wajib("p", "2026-12-09", "dzuhur", status="udzur", kasus_batas_cuti="suci_di_tengah_waktu")]
        hasil, lap = e.terapkan_aturan_kasus_batas(logs, {}, aktif=True)
        self.assertEqual(("tidak", "udzur"), (hasil[0]["status"], hasil[0]["status_asli"]))
        self.assertEqual(1, lap["suci_jadi_wajib"])

    def test_bisa_dinonaktifkan(self):
        logs = [self.ASHAR_1DES, haid("p", "2026-12-02", "ashar"),
                wajib("p", "2026-12-09", "dzuhur", status="udzur", kasus_batas_cuti="suci_di_tengah_waktu")]
        hasil, lap = e.terapkan_aturan_kasus_batas(logs, self.periode("2026-12-02T09:00:00Z"), aktif=False)
        self.assertEqual(["dikerjakan", "udzur", "udzur"], [l["status"] for l in hasil])
        self.assertTrue(all(l.get("status_asli") is None for l in hasil))
        self.assertFalse(lap["aktif"])


class PeriodeCutiTest(unittest.TestCase):
    def test_kasus_batas_diturunkan_dari_log(self):
        periode = {"u": [{"_id": "cuti-1", "mode_cuti_mulai": "2026-12-03T09:00:00Z",       # 16:00 WIB
                          "mode_cuti_selesai": "2026-12-09T08:30:00Z", "offset_waktu": "+07:00",
                          "jadwal_tidak_tersedia": True},
                         {"_id": "cuti-2", "mode_cuti_mulai": "2026-12-20T03:00:00Z", "mode_cuti_selesai": None,
                          "offset_waktu": "+07:00"}]}
        logs = [haid("u", "2026-12-03", "ashar"),
                wajib("u", "2026-12-09", "dzuhur", status="udzur", kasus_batas_cuti="suci_di_tengah_waktu")]
        b = e.baris_periode_cuti(periode, logs)
        self.assertEqual({"user_id": "u", "mode_cuti_mulai": "2026-12-03 16:00", "mode_cuti_selesai": "2026-12-09 15:30",
                          "kasus_batas_mulai": "haid_di_tengah_waktu", "kasus_batas_selesai": "suci_di_tengah_waktu",
                          "jadwal_tidak_tersedia": "ya", "offset_waktu": "+07:00", "id_periode": "cuti-1"}, b[0])
        self.assertEqual((None, None, None), (b[1]["mode_cuti_selesai"], b[1]["kasus_batas_mulai"], b[1]["kasus_batas_selesai"]))

    def test_isya_lewat_tengah_malam(self):
        periode = {"u": [{"_id": "c", "mode_cuti_mulai": "2026-12-03T18:00:00Z", "offset_waktu": "+07:00"}]}  # 01:00 tgl 4
        b = e.baris_periode_cuti(periode, [haid("u", "2026-12-03", "isya")])
        self.assertEqual("haid_di_tengah_waktu", b[0]["kasus_batas_mulai"])


class RingkasanPaket4Test(unittest.TestCase):
    def test_kekosongan_dan_jadwal_tidak_tersedia(self):
        logs = [wajib("a", "2026-11-23", "subuh", cara_sholat="sendiri", keterangan_waktu="tepat_waktu"),
                wajib("a", "2026-11-23", "dzuhur"),
                wajib("a", "2026-11-23", "ashar", jadwal_tidak_tersedia=True),
                wajib("a", "2026-11-23", "isya", status="udzur", jadwal_tidak_tersedia=True)]
        k = e.kekosongan(logs)
        self.assertEqual((3, 2, 2, 2, 1), (k["sholat_wajib_dikerjakan"], k["cara_sholat_kosong"],
                                           k["keterangan_waktu_kosong"], k["jadwal_tidak_tersedia"],
                                           k["jadwal_tidak_tersedia_udzur"]))
        bio = {"a": {"memenuhi_syarat": "tidak", "alasan_tidak_memenuhi": "umur < 18; akun anonim"}}
        _, lap = e.terapkan_aturan_kasus_batas(logs, {})
        teks = "\n".join(e.baris_ringkasan_paket4(bio, [], k, lap, [{"jadwal_tidak_tersedia": "ya"}]))
        self.assertIn("cara_sholat kosong     : 2 dari 3", teks)
        self.assertIn("keterangan_waktu kosong: 2 dari 3", teks)
        self.assertIn("jadwal_tidak_tersedia (batas waktu dari jam bawaan aplikasi): 2 log (udzur: 1), 1 periode", teks)
        self.assertIn("umur < 18: 1", teks)
        self.assertIn("MENIT_MINIMAL", teks)


class XlsxTest(unittest.TestCase):
    def test_tabel_bergaris_dan_csv(self):
        import zipfile
        import xml.etree.ElementTree as ET
        import xlsx_sederhana as x
        self.assertEqual(["A", "Z", "AA", "AK"], [x.huruf_kolom(i) for i in (0, 25, 26, 36)])
        with tempfile.TemporaryDirectory() as d:
            p = os.path.join(d, "a.xlsx")
            x.tulis_xlsx(p, [("Dataset_Mingguan", ["user_id", "umur", "rasio"], [["u<1>", 21, 0.5], ["u2", None, None]]),
                             ("Periode_Cuti", ["user_id"], []),
                             ("Keterangan", None, ["judul", "isi & catatan"])])
            with zipfile.ZipFile(p) as z:
                self.assertIsNone(z.testzip())
                nama = z.namelist()
                self.assertIn("xl/tables/table1.xml", nama)
                self.assertIn("xl/tables/table2.xml", nama)
                ns = {"m": "http://schemas.openxmlformats.org/spreadsheetml/2006/main"}
                t1 = ET.fromstring(z.read("xl/tables/table1.xml"))
                self.assertEqual("A1:C3", t1.get("ref"))
                self.assertEqual("TableStyleLight1", t1.find("m:tableStyleInfo", ns).get("name"))
                self.assertEqual("A1:A2", ET.fromstring(z.read("xl/tables/table2.xml")).get("ref"))  # tabel kosong
                s1 = ET.fromstring(z.read("xl/worksheets/sheet1.xml"))
                sel = {c.get("r"): c for c in s1.iter("{%s}c" % ns["m"])}
                self.assertEqual("21", sel["B2"].find("m:v", ns).text)
                self.assertEqual("u<1>", "".join(sel["A2"].itertext()))
                self.assertEqual("2", sel["C3"].get("s"))     # sel kosong tetap bergaris
                gaya = ET.fromstring(z.read("xl/styles.xml"))
                self.assertEqual(2, len(gaya.find("m:borders", ns)))
                ET.fromstring(z.read("xl/worksheets/sheet3.xml"))
            p2 = os.path.join(d, "b.csv")
            e.tulis_tabel_csv(p2, ["a", "b"], [{"a": 1, "b": None}])
            with open(p2, encoding="utf-8-sig") as f:
                self.assertEqual([{"a": "1", "b": ""}], list(csv.DictReader(f)))


if __name__ == "__main__":
    unittest.main()
