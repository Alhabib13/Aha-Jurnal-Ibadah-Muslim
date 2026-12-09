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
const A = require("./ajakan");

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

/**
 * Jenis akun dari Firebase Auth untuk profil lama tanpa status_login; null bila gagal/tidak ada.
 * Akun layanan fungsi perlu peran Firebase Authentication Viewer (roles/firebaseauth.viewer); tanpa itu
 * setiap lookup gagal (PERMISSION_DENIED) dan "login akun" tidak pernah disebut di pesan Lengkapi data.
 */
async function loginDariAuth(admin, uid, galat) {
  try {
    const u = await admin.auth().getUser(uid);
    return A.loginDariPenyedia((u.providerData || []).map((x) => x.providerId));
  } catch (e) {
    const kode = e.code || (e.errorInfo && e.errorInfo.code) || "unknown";
    galat[kode] = (galat[kode] || 0) + 1;
    return null;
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

/**
 * 1.3.1+: ajakan harian 20:00 WIB untuk peserta yang belum mencatat apa pun hari ini. Aturannya di
 * ajakan.js. Hanya peserta (users/{uid} yang lolos pesertaAktif); semua keputusan dicatat di
 * ajakan_harian/{uid}_{tanggal} (dibuat dengan create(): run ganda tidak mengirim dua kali).
 * Peserta yang data penelitiannya masih bisa dilengkapi (umur, domisili, login akun) menerima pesan
 * "Lengkapi data" sebagai ganti ajakan, paling banyak 2 kali berjeda 3 hari (field jenis + data_kurang).
 */
exports.ajakanHarian = onSchedule(
  {
    schedule: "0 20 * * *",
    timeZone: "Asia/Jakarta",
    region: "asia-southeast2",
    memory: "256MiB",
    timeoutSeconds: 300,
    retryCount: 0,
    maxInstances: 1,
  },
  async () => {
    const { admin, db, Timestamp } = firebase();
    const sekarang = Date.now();
    const hariIni = A.tanggalWib(sekarang);
    const tanggalCek = [0, 1, 2, 3].map((i) => A.tanggalWib(sekarang, i));

    // Tanggal berlog per peserta (hari ini + BATAS_ABAI hari sebelumnya), hanya field yang perlu.
    const berlog = new Map();
    const logSnap = await db.collection("logs").where("tanggal", "in", tanggalCek).select("user_id", "tanggal").get();
    for (const d of logSnap.docs) {
      const { user_id: uid, tanggal } = d.data();
      if (!uid) continue;
      if (!berlog.has(uid)) berlog.set(uid, new Set());
      berlog.get(uid).add(tanggal);
    }

    // Riwayat ajakan BATAS_ABAI hari terakhir.
    const riwayat = new Map();
    const lampau = tanggalCek.slice(1);
    const ajakSnap = await db.collection("ajakan_harian").where("tanggal", "in", lampau).select("user_id", "tanggal", "status", "jenis").get();
    for (const d of ajakSnap.docs) {
      const { user_id: uid, tanggal, status, jenis } = d.data();
      if (jenis === A.JENIS_LENGKAPI) continue; // pesan Lengkapi data bukan bagian rantai "diabaikan"
      if (!riwayat.has(uid)) riwayat.set(uid, {});
      riwayat.get(uid)[tanggal] = status;
    }

    // Tanggal kiriman Lengkapi data yang sudah sampai (maks LENGKAPI_MAKS, jeda LENGKAPI_JEDA_HARI).
    const lengkapiTerkirim = new Map();
    const lengkapiSnap = await db.collection("ajakan_harian").where("jenis", "==", A.JENIS_LENGKAPI).select("user_id", "tanggal", "status").get();
    for (const d of lengkapiSnap.docs) {
      const { user_id: uid, tanggal, status } = d.data();
      if (status !== A.S.TERKIRIM) continue;
      if (!lengkapiTerkirim.has(uid)) lengkapiTerkirim.set(uid, []);
      lengkapiTerkirim.get(uid).push(tanggal);
    }

    const hasil = { peserta: 0, sudahMencatat: 0, cuti: 0, sudahDiproses: 0, terkirim: 0, berhenti: 0, satuPerangkat: 0, tanpaToken: 0, tokenMati: 0, tokenDihapus: 0, gagal: 0, izinMati: 0, lengkapi: 0 };
    const tokenTerpakai = new Set();
    const galatAuth = {};
    const users = await db.collection("users").get();

    for (const u of users.docs) {
      const uid = u.id;
      const profil = u.data();
      if (!A.pesertaAktif(uid, profil)) continue;
      hasil.peserta++;
      const tglLog = berlog.get(uid);

      // Lengkapi data: menggantikan ajakan malam ini, walau sudah mencatat atau sedang cuti.
      let kurang = [];
      if (A.giliranLengkapi(lengkapiTerkirim.get(uid), sekarang)) {
        kurang = A.dataKurang(profil, profil.status_login || (await loginDariAuth(admin, uid, galatAuth)));
      }
      const lengkapi = kurang.length > 0;

      if (!lengkapi) {
        if (tglLog && tglLog.has(hariIni)) { hasil.sudahMencatat++; continue; }
        const cuti = await db.collection(`users/${uid}/periode_cuti`).get();
        if (A.sedangCuti(cuti.docs.map((x) => x.data()), sekarang)) { hasil.cuti++; continue; }
      }

      const catatan = db.collection("ajakan_harian").doc(A.idCatatan(uid, hariIni));
      const izin = profil.izin_notifikasi === false ? false : profil.izin_notifikasi === true ? true : null;
      const dasar = {
        user_id: uid, tanggal: hariIni, dibuat: Timestamp.fromMillis(sekarang), izin_notifikasi: izin,
        jenis: lengkapi ? A.JENIS_LENGKAPI : A.JENIS_AJAKAN,
        ...(lengkapi ? { data_kurang: kurang } : {}),
      };

      let status;
      let token = null;
      if (!lengkapi && A.sudahDiabaikan(riwayat.get(uid), tglLog, sekarang)) {
        status = A.S.BERHENTI;
      } else {
        const meta = await db.doc(`users/${uid}/meta/notifikasi`).get();
        token = meta.exists ? P.tokenDari(meta.data()) : null;
        if (!token) status = A.S.TANPA_TOKEN;
        else if (tokenTerpakai.has(token)) status = A.S.SATU_PERANGKAT;
      }

      try {
        await catatan.create({ ...dasar, status: status || "mengirim" });
      } catch (e) {
        if (e.code === 6) { hasil.sudahDiproses++; continue; } // ALREADY_EXISTS
        throw e;
      }
      if (izin === false) hasil.izinMati++;
      if (status === A.S.BERHENTI) { hasil.berhenti++; continue; }
      if (status === A.S.TANPA_TOKEN) { hasil.tanpaToken++; continue; }
      if (status === A.S.SATU_PERANGKAT) { hasil.satuPerangkat++; continue; }

      tokenTerpakai.add(token);
      try {
        await admin.messaging().send(lengkapi ? A.bangunPesanLengkapi(token, hariIni, kurang) : A.bangunPesan(token, hariIni));
        hasil.terkirim++;
        if (lengkapi) hasil.lengkapi++;
        await catatan.update({ status: A.S.TERKIRIM });
      } catch (e) {
        const kode = e.code || (e.errorInfo && e.errorInfo.code) || "unknown";
        if (P.tokenMati(kode)) {
          hasil.tokenMati++;
          if (await hapusTokenMati(db, uid, token)) hasil.tokenDihapus++;
          await catatan.update({ status: A.S.TOKEN_MATI }).catch(() => {});
        } else {
          hasil.gagal++;
          await catatan.update({ status: A.S.GAGAL, kode: String(kode) }).catch(() => {});
        }
      }
    }
    if (Object.keys(galatAuth).length) logger.warn("ajakanHarian: lookup Auth gagal", galatAuth);
    logger.info("ajakanHarian", { tanggal: hariIni, ...hasil });
  }
);
