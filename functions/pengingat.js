"use strict";
/**
 * Logika murni cadangan pengingat jadwal (tanpa Firebase), diuji di test/pengingat.test.js.
 *
 * Alarm lokal di HP tetap sumber utama. Server hanya mengirim DATA message untuk entri
 * users/{uid}/jadwal_pengingat yang waktunya baru lewat; aplikasi (AhaMessagingService) menampilkannya
 * hanya bila alarm lokal belum tampil hari itu. Aplikasi versi lama mengabaikan data message.
 */

const MENIT = 60 * 1000;

/** Entri dikirim bila waktu_kirim di [sekarang - 12 menit, sekarang - 2 menit]. */
const TUNDA_MS = 2 * MENIT; // beri alarm lokal kesempatan berbunyi lebih dulu
const JENDELA_MS = 10 * MENIT; // jadwal tiap 5 menit, jendela 10 menit: tidak ada yang terlewat
const TTL_PESAN_MS = 20 * MENIT; // HP offline lebih lama: pesan dibuang FCM
const SIMPAN_KUNCI_MS = 2 * 24 * 60 * MENIT; // kunci idempoten dihapus setelah 2 hari

// Harus sama dengan AhaMessagingService (aplikasi).
const JENIS_PENGINGAT_JADWAL = "pengingat_jadwal";

function jendela(sekarangMs) {
  return { dariMs: sekarangMs - TUNDA_MS - JENDELA_MS, sampaiMs: sekarangMs - TUNDA_MS };
}

/** "users/{uid}/jadwal_pengingat/{docId}" -> { uid, docId }; selain itu null. */
function uraiPath(path) {
  const b = String(path || "").split("/");
  if (b.length !== 4 || b[0] !== "users" || b[2] !== "jadwal_pengingat" || !b[1] || !b[3]) return null;
  return { uid: b[1], docId: b[3] };
}

/** ID dokumen kunci idempoten: satu entri jadwal = satu kiriman, walau fungsi tumpang tindih. */
function idKunci(uid, docId) {
  return `${uid}_${docId}`;
}

/** Token dari users/{uid}/meta/notifikasi; null bila tidak ada. */
function tokenDari(meta) {
  const t = meta && meta.fcm_token;
  return typeof t === "string" && t.length > 20 ? t : null;
}

/** Pesan FCM HTTP v1 (data message, prioritas tinggi supaya HP bangun dari Doze). */
function bangunPesan(token, entri) {
  return {
    token,
    data: {
      jenis: JENIS_PENGINGAT_JADWAL,
      id_pengingat: String(entri.idPengingat),
      waktu_kirim: String(entri.waktuKirimMs),
    },
    android: { priority: "high", ttl: TTL_PESAN_MS },
  };
}

/** Kode galat FCM yang berarti token tidak berlaku lagi (aplikasi dihapus / token diganti). */
function tokenMati(kode) {
  return kode === "messaging/registration-token-not-registered" || kode === "messaging/invalid-registration-token";
}

/**
 * Token mati boleh dihapus dari users/{uid}/meta/notifikasi hanya bila dokumen itu MASIH berisi token
 * yang sama: bila HP sudah mengunggah token baru di antara kirim dan hapus, token baru jangan ikut hilang.
 */
function bolehHapusToken(metaSekarang, tokenMatiIni) {
  return tokenDari(metaSekarang) === tokenMatiIni;
}

module.exports = {
  MENIT, TUNDA_MS, JENDELA_MS, TTL_PESAN_MS, SIMPAN_KUNCI_MS, JENIS_PENGINGAT_JADWAL,
  jendela, uraiPath, idKunci, tokenDari, bangunPesan, tokenMati, bolehHapusToken,
};
