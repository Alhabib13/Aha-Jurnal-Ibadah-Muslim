"use strict";
/**
 * Uji integrasi ajakanHarian dengan emulator Firestore (bukan bagian `npm test`). Dari akar proyek:
 *   firebase emulators:exec --only firestore --project demo-aha "node functions/test/ajakan.emulator.js"
 * FCM ditiru: admin.messaging().send diganti pencatat.
 */
const assert = require("node:assert/strict");
process.env.GCLOUD_PROJECT = process.env.GCLOUD_PROJECT || "demo-aha";
const admin = require("../node_modules/firebase-admin");
const terkirim = [];
const fcm = require("../node_modules/firebase-admin/lib/messaging/messaging.js");
fcm.Messaging.prototype.send = async function (m) {
  if (m.token.endsWith("mati")) { const e = new Error("unreg"); e.code = "messaging/registration-token-not-registered"; throw e; }
  terkirim.push(m); return "ok";
};
admin.initializeApp();
const fungsi = require("../index.js");
const A = require("../ajakan");
const db = admin.firestore();
const { Timestamp } = admin.firestore;

(async () => {
  const now = Date.now();
  const H = A.tanggalWib(now), H1 = A.tanggalWib(now, 1), H2 = A.tanggalWib(now, 2), H3 = A.tanggalWib(now, 3);
  const tulis = (p, d) => db.doc(p).set(d);
  const tok = (c) => c.repeat(40);
  const setuju = { disetujui_pada: Timestamp.fromMillis(now - 864e5 * 10) };
  // a: belum mencatat -> terkirim
  await tulis("users/a", { ...setuju, izin_notifikasi: true }); await tulis("users/a/meta/notifikasi", { fcm_token: tok("A") });
  // b: sudah mencatat hari ini (udzur juga log) -> tidak
  await tulis("users/b", setuju); await tulis("users/b/meta/notifikasi", { fcm_token: tok("B") });
  await tulis("logs/b1", { user_id: "b", tanggal: H, status: "udzur" });
  // c: Mode Cuti berlangsung -> tidak
  await tulis("users/c", setuju); await tulis("users/c/meta/notifikasi", { fcm_token: tok("C") });
  await tulis("users/c/periode_cuti/cuti-1", { mode_cuti_mulai: Timestamp.fromMillis(now - 864e5), mode_cuti_selesai: null });
  // d: diajak 3 hari tanpa log -> berhenti
  await tulis("users/d", setuju); await tulis("users/d/meta/notifikasi", { fcm_token: tok("D") });
  for (const t of [H1, H2, H3]) await tulis(`ajakan_harian/d_${t}`, { user_id: "d", tanggal: t, status: "terkirim" });
  // e: sama seperti d tapi sempat mencatat kemarin -> terkirim
  await tulis("users/e", setuju); await tulis("users/e/meta/notifikasi", { fcm_token: tok("E") });
  for (const t of [H1, H2, H3]) await tulis(`ajakan_harian/e_${t}`, { user_id: "e", tanggal: t, status: "terkirim" });
  await tulis("logs/e1", { user_id: "e", tanggal: H1, status: "dikerjakan" });
  // f: token sama dengan a -> satu perangkat
  await tulis("users/f", setuju); await tulis("users/f/meta/notifikasi", { fcm_token: tok("A") });
  // g: tanpa token; h: token mati; i: belum setuju; CGauc..: akun uji; j: debug
  await tulis("users/g", { ...setuju, izin_notifikasi: false });
  await tulis("users/h", setuju); await tulis("users/h/meta/notifikasi", { fcm_token: "H".repeat(30) + "mati" });
  await tulis("users/i", {}); await tulis("users/i/meta/notifikasi", { fcm_token: tok("I") });
  await tulis("users/CGaucK5NM1W8rfpSUjn4h5Q3YSv1", setuju); await tulis("users/CGaucK5NM1W8rfpSUjn4h5Q3YSv1/meta/notifikasi", { fcm_token: tok("X") });
  await tulis("users/j", { ...setuju, jenis_build: "debug" }); await tulis("users/j/meta/notifikasi", { fcm_token: tok("J") });

  await fungsi.ajakanHarian.run({});
  const st = async (u) => { const d = await db.doc(`ajakan_harian/${u}_${H}`).get(); return d.exists ? d.data().status : null; };
  // urutan dokumen users menentukan siapa pemilik token bersama: a < f (urut ID)
  assert.deepEqual(terkirim.map((m) => m.token).sort(), [tok("A"), tok("E")].sort());
  assert.equal(await st("a"), "terkirim");
  assert.equal(await st("b"), null);
  assert.equal(await st("c"), null);
  assert.equal(await st("d"), "berhenti_diabaikan");
  assert.equal(await st("e"), "terkirim");
  assert.equal(await st("f"), "token_dipakai_akun_lain");
  assert.equal(await st("g"), "tanpa_token");
  assert.equal((await db.doc(`ajakan_harian/g_${H}`).get()).data().izin_notifikasi, false);
  assert.equal(await st("h"), "token_mati");
  assert.equal((await db.doc("users/h/meta/notifikasi").get()).exists, false, "token mati dihapus");
  assert.equal(await st("i"), null);
  assert.equal(await st("CGaucK5NM1W8rfpSUjn4h5Q3YSv1"), null);
  assert.equal(await st("j"), null);
  assert.equal(terkirim[0].notification.title.length > 0, true);

  await fungsi.ajakanHarian.run({}); // run ganda
  assert.equal(terkirim.length, 2, "tidak dikirim dua kali");
  console.log("AJAKAN OK");
  process.exit(0);
})().catch((e) => { console.error(e); process.exit(1); });
