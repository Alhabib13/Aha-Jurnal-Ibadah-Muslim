"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const A = require("../ajakan");

// 7 Des 2026 20:00 WIB = 13:00 UTC
const T = Date.parse("2026-12-07T20:00:00+07:00");

test("tanggalWib memakai WIB, bukan UTC", () => {
  assert.equal(A.tanggalWib(T), "2026-12-07");
  assert.equal(A.tanggalWib(Date.parse("2026-12-07T00:30:00+07:00")), "2026-12-07"); // 6 Des 17:30 UTC
  assert.equal(A.tanggalWib(T, 1), "2026-12-06");
  assert.equal(A.tanggalWib(Date.parse("2026-12-01T20:00:00+07:00"), 1), "2026-11-30");
  assert.equal(A.awalHariWib(T), Date.parse("2026-12-07T00:00:00+07:00"));
});

test("pesertaAktif = setuju, belum ditarik, bukan debug, bukan akun uji", () => {
  const ok = { disetujui_pada: 1 };
  assert.equal(A.pesertaAktif("u", ok), true);
  assert.equal(A.pesertaAktif("u", null), false);
  assert.equal(A.pesertaAktif("u", {}), false);
  assert.equal(A.pesertaAktif("u", { ...ok, ditarik_pada: 2 }), false);
  assert.equal(A.pesertaAktif("u", { ...ok, jenis_build: "debug" }), false);
  assert.equal(A.pesertaAktif("u", { ...ok, jenis_build: "release" }), true);
  assert.equal(A.pesertaAktif("CGaucK5NM1W8rfpSUjn4h5Q3YSv1", ok), false);
});

test("daftar akun dikecualikan sama dengan tools/ekspor_dataset.py", () => {
  const fs = require("node:fs");
  const py = fs.readFileSync(require("node:path").join(__dirname, "../../tools/ekspor_dataset.py"), "utf8");
  const blok = py.split("AKUN_DIKECUALIKAN = {")[1].split("}")[0];
  const uidPy = [...blok.matchAll(/"([A-Za-z0-9]{20,})"\s*:/g)].map((m) => m[1]).sort();
  assert.deepEqual([...A.AKUN_DIKECUALIKAN].sort(), uidPy);
});

test("sedangCuti: berlangsung atau beririsan dengan hari ini", () => {
  const jam = 3600 * 1000;
  const awal = A.awalHariWib(T);
  assert.equal(A.sedangCuti([], T), false);
  assert.equal(A.sedangCuti(undefined, T), false);
  assert.equal(A.sedangCuti([{ mode_cuti_mulai: T - 50 * jam, mode_cuti_selesai: null }], T), true);
  assert.equal(A.sedangCuti([{ mode_cuti_mulai: T - 50 * jam }], T), true);
  assert.equal(A.sedangCuti([{ mode_cuti_mulai: T - 50 * jam, mode_cuti_selesai: awal + jam }], T), true); // suci pagi ini
  assert.equal(A.sedangCuti([{ mode_cuti_mulai: T - 50 * jam, mode_cuti_selesai: awal - jam }], T), false); // selesai kemarin
  assert.equal(A.sedangCuti([{ mode_cuti_mulai: T + jam, mode_cuti_selesai: null }], T), false); // masa depan
  // Timestamp Firestore
  const ts = (ms) => ({ toMillis: () => ms });
  assert.equal(A.sedangCuti([{ mode_cuti_mulai: ts(T - jam), mode_cuti_selesai: null }], T), true);
});

test("sudahDiabaikan: 3 hari berturut diajak/dihentikan tanpa log", () => {
  const r = (s1, s2, s3) => ({ "2026-12-06": s1, "2026-12-05": s2, "2026-12-04": s3 });
  const K = A.S.TERKIRIM, B = A.S.BERHENTI;
  assert.equal(A.sudahDiabaikan(r(K, K, K), new Set(), T), true);
  assert.equal(A.sudahDiabaikan(r(B, B, K), new Set(), T), true); // jeda bertahan
  assert.equal(A.sudahDiabaikan(r(K, K, K), new Set(["2026-12-05"]), T), false); // sempat mencatat
  assert.equal(A.sudahDiabaikan(r(K, K, undefined), new Set(), T), false);
  assert.equal(A.sudahDiabaikan(r(K, A.S.TANPA_TOKEN, K), new Set(), T), false);
  assert.equal(A.sudahDiabaikan(undefined, undefined, T), false);
});

test("bangunPesan = notification message ber-ikon Aha, semua data string", () => {
  const m = A.bangunPesan("tok", "2026-12-07");
  assert.equal(m.token, "tok");
  assert.ok(m.notification.title && m.notification.body);
  assert.deepEqual(m.data, { jenis: "ajakan_harian", tanggal: "2026-12-07" });
  assert.equal(m.android.notification.channelId, A.KANAL_AJAKAN);
  assert.equal(m.android.notification.icon, "ic_stat_aha");
  assert.equal(m.android.ttl, A.TTL_PESAN_MS);
  for (const v of Object.values(m.data)) assert.equal(typeof v, "string");
});

test("idCatatan", () => {
  assert.equal(A.idCatatan("abc", "2026-12-07"), "abc_2026-12-07");
});

test("loginDariPenyedia sama dengan ekspor_dataset.py", () => {
  assert.equal(A.loginDariPenyedia(["google.com", "password"]), "google");
  assert.equal(A.loginDariPenyedia(["password"]), "email");
  assert.equal(A.loginDariPenyedia([]), "anonim");
  assert.equal(A.loginDariPenyedia(undefined), "anonim");
  assert.equal(A.loginDariPenyedia(["phone"]), "lainnya");
});

test("dataKurang: hanya yang bisa dilengkapi pengguna", () => {
  const lengkap = { umur: 22, negara: "Indonesia" };
  assert.deepEqual(A.dataKurang(lengkap, "google"), []);
  assert.deepEqual(A.dataKurang({ rentang_umur: "19-25", negara: "Indonesia" }, "email"), []); // rentang dewasa cukup
  assert.deepEqual(A.dataKurang({ rentang_umur: "19-25" }, "google"), ["domisili"]);
  assert.deepEqual(A.dataKurang({ rentang_umur: "19-25" }, "anonim"), ["domisili", "login akun"]);
  assert.deepEqual(A.dataKurang({ rentang_umur: "15-18" }, "anonim"), ["umur", "domisili", "login akun"]);
  assert.deepEqual(A.dataKurang({ umur: 16 }, "anonim"), []); // di bawah 18: tidak diajak
  assert.deepEqual(A.dataKurang({ umur: 30, negara: "Malaysia" }, "anonim"), []); // luar Indonesia
  assert.deepEqual(A.dataKurang({ umur: 30, negara: "Indonesia" }, null), []); // jenis akun tak diketahui
});

test("giliranLengkapi: maks 2 kali, jeda 3 hari", () => {
  assert.equal(A.giliranLengkapi(undefined, T), true);
  assert.equal(A.giliranLengkapi(["2026-12-06"], T), false);
  assert.equal(A.giliranLengkapi(["2026-12-05"], T), false);
  assert.equal(A.giliranLengkapi(["2026-12-04"], T), true);
  assert.equal(A.giliranLengkapi(["2026-12-01", "2026-12-04"], T), false);
});

test("bangunPesanLengkapi menyebut yang kurang", () => {
  const m = A.bangunPesanLengkapi("tok", "2026-12-07", ["umur", "domisili", "login akun"]);
  assert.match(m.notification.body, /umur, domisili dan login akun\.$/);
  assert.match(A.bangunPesanLengkapi("t", "x", ["domisili"]).notification.body, /melengkapi domisili\.$/);
  assert.deepEqual(m.data, { jenis: "lengkapi_data", tanggal: "2026-12-07" });
  assert.equal(m.android.notification.icon, "ic_stat_aha");
});
