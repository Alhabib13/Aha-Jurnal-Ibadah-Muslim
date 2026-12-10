"use strict";
/**
 * Logika murni ajakan harian (tanpa Firebase), diuji di test/ajakan.test.js.
 *
 * Tiap hari 20:00 WIB: peserta penelitian yang belum punya satu log pun untuk tanggal hari ini
 * (status apa saja: dikerjakan, tidak, udzur) diajak mencatat lewat satu notifikasi FCM.
 *  - Mode Cuti: dilewati. Periode cuti yang masih berlangsung (mode_cuti_selesai null) atau yang
 *    menyentuh hari ini; baris udzur otomatis juga sudah terhitung sebagai log.
 *  - Berhenti mengajak setelah BATAS_ABAI hari berturut-turut diajak tanpa mencatat; mulai lagi begitu
 *    peserta mencatat lagi (ada log pada salah satu tanggal itu).
 *  - Satu perangkat (token FCM) hanya menerima satu ajakan walau dipakai beberapa akun.
 *  - Setiap keputusan dicatat di ajakan_harian/{uid}_{tanggal} untuk analisis (klien tidak bisa
 *    membaca/menulis: firestore.rules tidak punya aturan untuk koleksi itu = ditolak).
 *
 * Pesan berjenis NOTIFICATION (bukan data) supaya aplikasi 1.3.0/1.3.1 yang sudah terpasang
 * menampilkannya tanpa pembaruan: saat aplikasi di latar, Android menampilkannya sendiri. Kanal
 * KANAL_AJAKAN belum ada di versi itu, jadi FCM memakai kanal cadangannya ("Lain-lain"); versi yang
 * nanti membuat kanal itu otomatis memakainya.
 */

const HARI_MS = 24 * 60 * 60 * 1000;
const OFFSET_WIB_MS = 7 * 60 * 60 * 1000;
const BATAS_ABAI = 3;
const TTL_PESAN_MS = 3 * 60 * 60 * 1000; // HP mati sampai 23:00: pesan dibuang, besok tidak relevan

const JENIS_AJAKAN = "ajakan_harian";
/** Pesan "Lengkapi data penelitian" yang menggantikan ajakan pada malam itu. */
const JENIS_LENGKAPI = "lengkapi_data";
const LENGKAPI_MAKS = 2;
const LENGKAPI_JEDA_HARI = 3;

// Sama dengan tools/ekspor_dataset.py (UMUR_MIN, NEGARA_SYARAT).
const UMUR_MIN = 18;
const NEGARA_SYARAT = "Indonesia";
const KANAL_AJAKAN = "aha_ajakan_harian";

// Status di ajakan_harian/{uid}_{tanggal}.
const S = {
  TERKIRIM: "terkirim",
  BERHENTI: "berhenti_diabaikan", // sudah BATAS_ABAI hari diajak tanpa mencatat
  SATU_PERANGKAT: "token_dipakai_akun_lain",
  TANPA_TOKEN: "tanpa_token",
  TOKEN_MATI: "token_mati",
  GAGAL: "gagal",
};

/** Sama dengan AKUN_DIKECUALIKAN di tools/ekspor_dataset.py (akun uji/pengembang). */
const AKUN_DIKECUALIKAN = new Set([
  "CGaucK5NM1W8rfpSUjn4h5Q3YSv1",
  "wFx2J0kZoIfNjWwbJF0pZx2I5qw2",
  "XeBUPqWyjEWS40m6BHLstKZYBxV2",
  "WNSsz2TYaUZ7SjQIBxTovUiBokI2",
  "K9y5u9KFWzYc51nL2xZjsgvkVn62",
  "ktOpsvakxZWfHcOMHbu7By43EuH3",
  "wCG8HvRMM4S7zQHgj0CmDi2EocP2",
  "sq9yXFgiQmcFMLdqrH7b60oxn7c2",
  "qMuvOooV8bglXBBa45xJt0HOS4u2",
  "VLbWQYwA0vfV2VSjfsb5zY5Th0n2",
  "dyZ4Py4F1lQIAEu1PMo0snKWlIH2",
]);

/** "YYYY-MM-DD" WIB untuk [ms] dikurangi [mundur] hari. */
function tanggalWib(ms, mundur = 0) {
  return new Date(ms + OFFSET_WIB_MS - mundur * HARI_MS).toISOString().slice(0, 10);
}

/** Awal hari ini (00:00 WIB) dalam ms. */
function awalHariWib(ms) {
  return Date.parse(tanggalWib(ms) + "T00:00:00+07:00");
}

/** Peserta yang boleh diajak: sama dengan penyaringan ekspor (setuju, belum ditarik, bukan debug/uji). */
function pesertaAktif(uid, profil) {
  if (!profil || AKUN_DIKECUALIKAN.has(uid)) return false;
  if (profil.jenis_build === "debug") return false;
  if (profil.disetujui_pada == null) return false;
  if (profil.ditarik_pada != null) return false;
  return true;
}

function keMs(v) {
  if (v == null) return null;
  if (typeof v === "number") return v;
  if (typeof v.toMillis === "function") return v.toMillis();
  if (v instanceof Date) return v.getTime();
  return null;
}

/** true bila salah satu periode cuti masih berlangsung atau beririsan dengan hari ini (WIB). */
function sedangCuti(periode, sekarangMs) {
  const awal = awalHariWib(sekarangMs);
  return (periode || []).some((p) => {
    const mulai = keMs(p.mode_cuti_mulai);
    if (mulai == null || mulai > sekarangMs) return false;
    const selesai = keMs(p.mode_cuti_selesai);
    return selesai == null || selesai >= awal;
  });
}

/**
 * true bila peserta diajak (atau sudah dihentikan) pada BATAS_ABAI hari terakhir tanpa satu log pun
 * pada tanggal-tanggal itu. [riwayat] = { tanggal: status }, [tanggalBerlog] = Set tanggal yang ada log.
 */
function sudahDiabaikan(riwayat, tanggalBerlog, sekarangMs) {
  for (let i = 1; i <= BATAS_ABAI; i++) {
    const t = tanggalWib(sekarangMs, i);
    const s = riwayat && riwayat[t];
    if (s !== S.TERKIRIM && s !== S.BERHENTI) return false;
    if (tanggalBerlog && tanggalBerlog.has(t)) return false;
  }
  return true;
}

/** Jenis akun dari providerId Firebase Auth (sama dengan status_auth_dari_providers di ekspor_dataset.py). */
function loginDariPenyedia(daftar) {
  const p = new Set(daftar || []);
  if (p.has("google.com")) return "google";
  if (p.has("password")) return "email";
  return p.size === 0 ? "anonim" : "lainnya";
}

/**
 * Data penelitian yang masih bisa dilengkapi pengguna: [] = lengkap, atau tidak ada yang bisa diperbaiki
 * (umur angka di bawah 18 / negara bukan Indonesia: tidak diajak). Domisili dan jenis akun sama dengan
 * alasan_tidak_memenuhi di ekspor_dataset.py; umur diminta dalam angka. [login] = status_login profil atau
 * dari Auth (null = tidak diketahui: login akun tidak disebut).
 */
function dataKurang(profil, login) {
  const p = profil || {};
  if (Number.isInteger(p.umur) && p.umur < UMUR_MIN) return [];
  if (p.negara && p.negara !== NEGARA_SYARAT) return [];
  const kurang = [];
  // Umur angka: profil lama hanya punya rentang. Rentang dewasa sudah cukup untuk syarat >= 18, tetapi
  // kolom umur dataset tetap kosong, dan pop-up aplikasi memang menanyakan umur angka.
  if (!Number.isInteger(p.umur)) kurang.push("umur");
  if (!p.negara) kurang.push("domisili");
  if (login === "anonim") kurang.push("login akun");
  return kurang;
}

/** true bila malam ini giliran pesan Lengkapi data: [tanggalTerkirim] = tanggal kiriman lengkapi sebelumnya. */
function giliranLengkapi(tanggalTerkirim, sekarangMs) {
  const t = [...(tanggalTerkirim || [])].sort();
  if (t.length >= LENGKAPI_MAKS) return false;
  if (t.length === 0) return true;
  return t[t.length - 1] <= tanggalWib(sekarangMs, LENGKAPI_JEDA_HARI);
}

function gabungDaftar(x) {
  return x.length <= 1 ? x.join("") : x.slice(0, -1).join(", ") + " dan " + x[x.length - 1];
}

/** Pesan Lengkapi data. [kurang] = hasil dataKurang (tidak kosong). */
function bangunPesanLengkapi(token, tanggal, kurang) {
  return {
    token,
    notification: {
      title: "Data penelitianmu belum lengkap",
      body: `Perbarui Aha di Play Store, lalu buka aplikasinya untuk melengkapi ${gabungDaftar(kurang)}.`,
    },
    data: { jenis: JENIS_LENGKAPI, tanggal: String(tanggal) },
    android: {
      priority: "normal",
      ttl: TTL_PESAN_MS,
      collapseKey: JENIS_LENGKAPI,
      notification: { channelId: KANAL_AJAKAN, icon: "ic_stat_aha", tag: JENIS_LENGKAPI },
    },
  };
}

/** ID dokumen catatan ajakan: satu peserta satu ajakan per tanggal. */
function idCatatan(uid, tanggal) {
  return `${uid}_${tanggal}`;
}

/** Pesan FCM HTTP v1 berjenis notification (lihat catatan di atas). */
function bangunPesan(token, tanggal) {
  return {
    token,
    notification: {
      title: "Sudah mencatat ibadah hari ini?",
      body: "Luangkan sebentar untuk mencatat ibadahmu hari ini di Aha.",
    },
    data: { jenis: JENIS_AJAKAN, tanggal: String(tanggal) },
    android: {
      priority: "normal",
      ttl: TTL_PESAN_MS,
      collapseKey: JENIS_AJAKAN,
      notification: { channelId: KANAL_AJAKAN, icon: "ic_stat_aha", tag: JENIS_AJAKAN },
    },
  };
}

module.exports = {
  JENIS_LENGKAPI, LENGKAPI_MAKS, LENGKAPI_JEDA_HARI, loginDariPenyedia, dataKurang, giliranLengkapi,
  bangunPesanLengkapi,
  HARI_MS, BATAS_ABAI, TTL_PESAN_MS, JENIS_AJAKAN, KANAL_AJAKAN, S, AKUN_DIKECUALIKAN,
  tanggalWib, awalHariWib, pesertaAktif, sedangCuti, sudahDiabaikan, idCatatan, bangunPesan,
};
