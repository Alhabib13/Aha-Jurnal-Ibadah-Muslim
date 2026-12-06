"use strict";
/**
 * 1.3.1: cadangan pengingat jadwal lewat FCM. Lihat pengingat.js untuk aturannya.
 *
 * Tiap 5 menit: ambil entri jadwal_pengingat yang waktunya baru lewat (collection group, indeks
 * waktu_kirim di firestore.indexes.json), kunci sekali kirim di pengingat_terkirim/{uid}_{docId},
 * lalu kirim data message ke token pemiliknya. Klien tidak bisa membaca/menulis pengingat_terkirim
 * (aturan tolak-semua di firestore.rules).
 *
 * Token yang ditolak FCM sebagai tidak berlaku (aplikasi dihapus / diinstal ulang) langsung dihapus:
 * seluruh dokumen meta/notifikasi, dalam transaksi dan hanya bila tokennya masih sama. Dokumen
 * dihapus utuh (bukan satu field) karena aturan klien mewajibkan fcm_token + fcm_token_diperbarui
 * selalu berpasangan; unggahan token baru dari HP tetap bisa membuat dokumennya lagi.
 */
const { onSchedule } = require("firebase-functions/v2/scheduler");
const logger = require("firebase-functions/logger");
const P = require("./pengingat");

// Dimuat saat fungsi berjalan, bukan saat file dibaca: memuat Firestore di awal membuat analisis
// deploy melewati batas 10 detik ("User code failed to load").
let admin = null;
function firebase() {
  if (!admin) {
    admin = require("firebase-admin");
    if (!admin.apps.length) admin.initializeApp();
  }
  return { admin, db: admin.firestore(), Timestamp: admin.firestore.Timestamp };
}

/** true = meta/notifikasi dihapus; false = token sudah diganti HP atau gagal (dicoba lagi run berikutnya). */
async function hapusTokenMati(db, uid, tokenMatiIni) {
  const ref = db.doc(`users/${uid}/meta/notifikasi`);
  try {
    return await db.runTransaction(async (tx) => {
      const meta = await tx.get(ref);
      if (!meta.exists || !P.bolehHapusToken(meta.data(), tokenMatiIni)) return false;
      tx.delete(ref);
      return true;
    });
  } catch (e) {
    logger.warn("hapusTokenMati gagal", { kode: e.code || "unknown" });
    return false;
  }
}

exports.cadanganPengingat = onSchedule(
  {
    schedule: "every 5 minutes",
    timeZone: "Asia/Jakarta",
    region: "asia-southeast2",
    memory: "256MiB",
    timeoutSeconds: 120,
    retryCount: 0,
    maxInstances: 1,
  },
  async () => {
    const { admin, db, Timestamp } = firebase();
    const sekarang = Date.now();
    const { dariMs, sampaiMs } = P.jendela(sekarang);
    const snap = await db
      .collectionGroup("jadwal_pengingat")
      .where("waktu_kirim", ">=", Timestamp.fromMillis(dariMs))
      .where("waktu_kirim", "<=", Timestamp.fromMillis(sampaiMs))
      .get();

    const tokenPerUid = new Map();
    const hasil = { entri: snap.size, terkirim: 0, sudah: 0, tanpaToken: 0, tokenMati: 0, tokenDihapus: 0, gagal: 0 };

    for (const doc of snap.docs) {
      const lokasi = P.uraiPath(doc.ref.path);
      const d = doc.data();
      if (!lokasi || !d.id_pengingat || !d.waktu_kirim) continue;

      if (!tokenPerUid.has(lokasi.uid)) {
        const meta = await db.doc(`users/${lokasi.uid}/meta/notifikasi`).get();
        tokenPerUid.set(lokasi.uid, meta.exists ? P.tokenDari(meta.data()) : null);
      }
      const token = tokenPerUid.get(lokasi.uid);
      if (!token) { hasil.tanpaToken++; continue; }

      const kunci = db.collection("pengingat_terkirim").doc(P.idKunci(lokasi.uid, lokasi.docId));
      try {
        await kunci.create({
          waktu_kirim: d.waktu_kirim,
          dibuat: Timestamp.fromMillis(sekarang),
          kedaluwarsa: Timestamp.fromMillis(sekarang + P.SIMPAN_KUNCI_MS),
        });
      } catch (e) {
        if (e.code === 6) { hasil.sudah++; continue; } // ALREADY_EXISTS: sudah dikirim run sebelumnya
        throw e;
      }

      const pesan = P.bangunPesan(token, { idPengingat: d.id_pengingat, waktuKirimMs: d.waktu_kirim.toMillis() });
      try {
        await admin.messaging().send(pesan);
        hasil.terkirim++;
        await kunci.update({ status: "terkirim" });
      } catch (e) {
        const kode = e.code || (e.errorInfo && e.errorInfo.code) || "unknown";
        if (P.tokenMati(kode)) {
          hasil.tokenMati++;
          tokenPerUid.set(lokasi.uid, null);
          if (await hapusTokenMati(db, lokasi.uid, token)) hasil.tokenDihapus++;
        } else hasil.gagal++;
        await kunci.update({ status: String(kode) }).catch(() => {});
      }
    }

    // Bersihkan kunci lama (tanpa data pribadi selain uid di ID; disimpan paling lama 2 hari).
    const lama = await db.collection("pengingat_terkirim")
      .where("kedaluwarsa", "<", Timestamp.fromMillis(sekarang)).limit(400).get();
    if (!lama.empty) {
      const batch = db.batch();
      lama.docs.forEach((x) => batch.delete(x.ref));
      await batch.commit();
    }
    logger.info("cadanganPengingat", { ...hasil, dihapus: lama.size });
  }
);
