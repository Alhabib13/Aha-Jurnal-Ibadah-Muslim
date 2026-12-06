"use strict";
/**
 * Uji integrasi dengan emulator Firestore (bukan bagian `npm test`). Jalankan dari akar proyek:
 *   firebase emulators:exec --only firestore --project demo-aha "node functions/test/integrasi.emulator.js"
 * FCM ditiru: admin.messaging().send diganti pencatat.
 */
const assert = require("node:assert/strict");
process.env.GCLOUD_PROJECT = process.env.GCLOUD_PROJECT || "demo-aha";
const admin = require("../node_modules/firebase-admin");
const terkirim = [];
const fcm = require("../node_modules/firebase-admin/lib/messaging/messaging.js");
fcm.Messaging.prototype.send = async function (m) {
  if (m.token === "T".repeat(30) + "mati") {
    const e = new Error("unreg"); e.code = "messaging/registration-token-not-registered"; throw e;
  }
  terkirim.push(m); return "ok";
};
admin.initializeApp();
const fungsi = require("../index.js");
const db = admin.firestore();
const { Timestamp } = admin.firestore;
const MENIT = 60000;

(async () => {
  const now = Date.now();
  const tulis = (p, d) => db.doc(p).set(d);
  await tulis("users/u1/meta/notifikasi", { fcm_token: "T".repeat(40) });
  await tulis("users/u2/meta/notifikasi", { fcm_token: "T".repeat(30) + "mati" });
  // u1: satu entri dalam jendela, satu terlalu baru, satu terlalu lama
  await tulis("users/u1/jadwal_pengingat/default_2_a", { id_pengingat: "default_2", waktu_kirim: Timestamp.fromMillis(now - 5 * MENIT), jenis_ibadah: "sholat_wajib", nama_detail: "dzuhur" });
  await tulis("users/u1/jadwal_pengingat/default_3_a", { id_pengingat: "default_3", waktu_kirim: Timestamp.fromMillis(now - 1 * MENIT), jenis_ibadah: "sholat_wajib", nama_detail: "ashar" });
  await tulis("users/u1/jadwal_pengingat/default_1_a", { id_pengingat: "default_1", waktu_kirim: Timestamp.fromMillis(now - 30 * MENIT), jenis_ibadah: "sholat_wajib", nama_detail: "subuh" });
  // u2: token mati; u3: tanpa token
  await tulis("users/u2/jadwal_pengingat/default_2_a", { id_pengingat: "default_2", waktu_kirim: Timestamp.fromMillis(now - 4 * MENIT) });
  await tulis("users/u3/jadwal_pengingat/default_2_a", { id_pengingat: "default_2", waktu_kirim: Timestamp.fromMillis(now - 4 * MENIT) });
  // kunci lama yang harus dibersihkan
  await tulis("pengingat_terkirim/lama", { kedaluwarsa: Timestamp.fromMillis(now - MENIT) });

  await fungsi.cadanganPengingat.run({});
  assert.equal(terkirim.length, 1, "hanya entri u1 dalam jendela");
  assert.deepEqual(terkirim[0].data.id_pengingat, "default_2");
  assert.equal(terkirim[0].notification, undefined);
  assert.equal((await db.doc("pengingat_terkirim/u1_default_2_a").get()).data().status, "terkirim");
  assert.equal((await db.doc("pengingat_terkirim/u2_default_2_a").get()).data().status, "messaging/registration-token-not-registered");
  assert.equal((await db.doc("pengingat_terkirim/u3_default_2_a").get()).exists, false, "tanpa token tidak dikunci");
  assert.equal((await db.doc("users/u2/meta/notifikasi").get()).exists, false, "token mati dihapus");
  assert.equal((await db.doc("users/u1/meta/notifikasi").get()).exists, true, "token hidup tetap");
  assert.equal((await db.doc("pengingat_terkirim/lama").get()).exists, false, "kunci lama dihapus");

  await fungsi.cadanganPengingat.run({}); // run tumpang tindih
  assert.equal(terkirim.length, 1, "tidak dikirim dua kali");
  console.log("INTEGRASI OK");
  process.exit(0);
})().catch((e) => { console.error(e); process.exit(1); });
