"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const P = require("../pengingat");

test("jendela: 2 sampai 12 menit yang lalu, tumpang tindih dengan jadwal 5 menit", () => {
  const t = 1_800_000_000_000;
  const j = P.jendela(t);
  assert.equal(j.sampaiMs, t - 2 * P.MENIT);
  assert.equal(j.dariMs, t - 12 * P.MENIT);
  // Run berikutnya (t + 5 menit) masih mencakup sampaiMs run ini: tidak ada celah.
  assert.ok(P.jendela(t + 5 * P.MENIT).dariMs <= j.sampaiMs);
});

test("uraiPath hanya menerima users/{uid}/jadwal_pengingat/{docId}", () => {
  assert.deepEqual(P.uraiPath("users/abc/jadwal_pengingat/default_3_20261207"), { uid: "abc", docId: "default_3_20261207" });
  assert.equal(P.uraiPath("x/abc/jadwal_pengingat/d"), null);
  assert.equal(P.uraiPath("users/abc/logs/d"), null);
  assert.equal(P.uraiPath("users//jadwal_pengingat/d"), null);
  assert.equal(P.uraiPath(undefined), null);
});

test("tokenDari menolak kosong / bukan string", () => {
  assert.equal(P.tokenDari(null), null);
  assert.equal(P.tokenDari({}), null);
  assert.equal(P.tokenDari({ fcm_token: 5 }), null);
  assert.equal(P.tokenDari({ fcm_token: "pendek" }), null);
  const t = "x".repeat(150);
  assert.equal(P.tokenDari({ fcm_token: t }), t);
});

test("bangunPesan = data message prioritas tinggi, semua nilai string", () => {
  const m = P.bangunPesan("tok", { idPengingat: "default_3", waktuKirimMs: 123 });
  assert.equal(m.notification, undefined); // bukan notification message: versi lama tidak menampilkan apa pun
  assert.deepEqual(m.data, { jenis: "pengingat_jadwal", id_pengingat: "default_3", waktu_kirim: "123" });
  assert.equal(m.android.priority, "high");
  assert.equal(m.android.ttl, 20 * P.MENIT);
  for (const v of Object.values(m.data)) assert.equal(typeof v, "string");
});

test("idKunci dan tokenMati", () => {
  assert.equal(P.idKunci("u1", "default_3_20261207"), "u1_default_3_20261207");
  assert.ok(P.tokenMati("messaging/registration-token-not-registered"));
  assert.ok(!P.tokenMati("messaging/internal-error"));
});

test("bolehHapusToken hanya bila token di server masih token yang mati", () => {
  const mati = "m".repeat(40);
  assert.ok(P.bolehHapusToken({ fcm_token: mati }, mati));
  assert.ok(!P.bolehHapusToken({ fcm_token: "b".repeat(40) }, mati)); // HP sudah unggah token baru
  assert.ok(!P.bolehHapusToken({}, mati));
  assert.ok(!P.bolehHapusToken(null, mati));
});
