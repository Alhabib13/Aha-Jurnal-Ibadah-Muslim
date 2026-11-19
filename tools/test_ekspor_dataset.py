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
            "ok": dict(SETUJU, kode_responden="R-01"),
            "tanpaSetuju": {"jenis_kelamin": "perempuan"},
            "setujuNull": dict(SETUJU, disetujui_pada=None),
            "ditarik": dict(SETUJU, ditarik_pada="2026-11-05T00:00:00Z"),
            "uji": dict(SETUJU),
            "okTanpaLog": dict(SETUJU),
        }
        self.logs = [log("ok"), log("ok", "2026-11-03"), log("tanpaSetuju"), log("setujuNull"),
                     log("ditarik"), log("ditarik", "2026-11-04"), log("uji"), log("yatim"),
                     {"_id": "rusak", "tanggal": "2026-11-02"}]
        self.hasil = e.saring(self.logs, self.users, dikecualikan={"uji": "akun uji"})

    def test_hanya_yang_setuju_dan_tidak_ditarik_yang_lolos(self):
        log_lolos, lolos, *_ = self.hasil
        self.assertEqual({"ok", "okTanpaLog"}, lolos)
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
        }, ditolak)
        self.assertEqual(2, log_ditolak[e.ALASAN_DITARIK])
        self.assertEqual(2, log_ditolak[e.ALASAN_TANPA_SETUJU])
        self.assertEqual(1, tanpa_uid)

    def test_pengecualian_menang_atas_persetujuan(self):
        self.assertEqual(e.ALASAN_DIKECUALIKAN, e.alasan_ditolak("uji", dict(SETUJU), {"uji": "x"}))

    def test_daftar_bawaan_memuat_kedua_akun_peneliti(self):
        self.assertTrue(any(u.startswith("CGaucK") for u in e.AKUN_DIKECUALIKAN))
        self.assertTrue(any(u.startswith("wFx2J0") for u in e.AKUN_DIKECUALIKAN))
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
            self.assertIn("Responden lolos          : 2", teks)
            self.assertIn("Responden ditolak        : 5", teks)
            self.assertIn("R-01", teks)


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

    def test_normalisasi_kode_sama_dengan_aplikasi(self):
        for k in ["PE-01-UNP", "pe-01-unp", "Pe-01-Unp", "PE-01-UNP ", "  pe-01-unp	", "PE -01- UNP"]:
            self.assertEqual("PE-01-UNP", e.normalisasi_kode(k), k)
        self.assertEqual("LUAR-04", e.normalisasi_kode("luar-04"))
        self.assertIsNone(e.normalisasi_kode("   "))
        self.assertIsNone(e.normalisasi_kode(None))
        self.assertIsNone(e.normalisasi_kode(1234))

    def test_rekap_per_kode_mengelompokkan_data_lama_dan_tanpa_kode(self):
        users = {"a": {"kode_responden": "PE-01-UNP"}, "b": {"kode_responden": "pe-01-unp "},
                 "c": {"kode_responden": "LUAR-04"}, "d": {}, "e": {"kode_responden": "Ti-03-Unp"}}
        logs = [sholat("a", "2026-11-05", "subuh"), sholat("b", "2026-11-03", "subuh"),
                sholat("b", "2026-11-09", "isya"), sholat("d", "2026-11-04", "subuh")]
        r = e.rekap_per_kode({"a", "b", "c", "d", "e"}, users, logs)
        self.assertEqual({"responden": 2, "log": 3, "pertama": "2026-11-03", "terakhir": "2026-11-09"}, r["PE-01-UNP"])
        self.assertEqual({"responden": 1, "log": 0, "pertama": None, "terakhir": None}, r["LUAR-04"])
        self.assertEqual(1, r["TI-03-UNP"]["responden"])
        self.assertEqual({"responden": 1, "log": 1, "pertama": "2026-11-04", "terakhir": "2026-11-04"}, r[None])

    def test_ringkasan_memuat_rekap_sumber_tertinggal_manufaktur(self):
        users = {"a": dict(SETUJU, kode_responden="pe-01-unp", manufaktur="Xiaomi"), "b": dict(SETUJU, manufaktur="samsung")}
        logs = [sholat("a", "2026-11-03", "subuh", sumber_pencatatan="dari_notifikasi"),
                sholat("a", "2026-11-03", "ashar", "tidak", sumber_pencatatan="buka_aplikasi"),
                sholat("b", "2026-11-04", "isya", sumber_pencatatan="buka_aplikasi")]
        log_lolos, lolos, ditolak, log_ditolak, tanpa_uid = e.saring(logs, users, dikecualikan={})
        with tempfile.TemporaryDirectory() as d:
            p = os.path.join(d, "r.txt")
            e.tulis_ringkasan(p, "t", 3, log_lolos, lolos, ditolak, log_ditolak, tanpa_uid, users, {})
            teks = open(p, encoding="utf-8").read()
        self.assertRegex(teks, r"PE-01-UNP\s+1 responden\s+2 log\s+2026-11-03 s.d. 2026-11-03")
        self.assertRegex(teks, r"\(tanpa kode\)\s+1 responden\s+1 log")
        self.assertRegex(teks, r"buka_aplikasi\s+2")
        self.assertRegex(teks, r"sholat_wajib/ashar\s+1")
        self.assertRegex(teks, r"Xiaomi\s+1")
        self.assertNotIn("pe-01-unp", teks)

    def test_kode_ganda(self):
        users = {"a": {"kode_responden": "R-01"}, "b": {"kode_responden": "r-01"}, "c": {"kode_responden": "R-02"}}
        self.assertEqual({"R-01": ["a", "b"]}, e.kode_ganda({"a", "b", "c"}, users))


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
        b = e.kelengkapan_sholat(logs)[0]
        self.assertEqual(2, b["hari_aktif"])
        self.assertEqual(5, b["udzur"])
        self.assertEqual(round(2 / (5 * 2 - 5), 4), b["kelengkapan_sholat_wajib"])
        self.assertEqual(1, b["dikerjakan_dzuhur"])
        self.assertEqual(1.0, b["kelengkapan_dzuhur"])      # 1 / (2 - 1)
        self.assertEqual(0.0, b["kelengkapan_ashar"])        # Tertinggal tidak dihitung dikerjakan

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
        with tempfile.TemporaryDirectory() as d:
            p = os.path.join(d, "k.csv")
            e.tulis_kelengkapan(p, baris, {"a": {"kode_responden": "ti-03-unp"}})
            with open(p, encoding="utf-8-sig") as f:
                rows = list(csv.DictReader(f))
        self.assertEqual(["TI-03-UNP", "TI-03-UNP"], [r["kode_responden"] for r in rows])
        self.assertEqual("0.4", rows[1]["kelengkapan_sholat_wajib"])

    def test_udzur_lama_diberi_sumber(self):
        logs = e.isi_sumber_udzur([sholat("p", "2026-11-23", "subuh", "udzur", sumber_pencatatan=None),
                                   sholat("p", "2026-11-23", "isya", sumber_pencatatan="buka_aplikasi")])
        self.assertEqual(["otomatis_mode_cuti", "buka_aplikasi"], [l["sumber_pencatatan"] for l in logs])


if __name__ == "__main__":
    unittest.main()
