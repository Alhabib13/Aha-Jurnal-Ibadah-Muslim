# Desain FCM Tahap 2: pengirim notifikasi Forward Chaining

Status: **rancangan saja, belum dikerjakan** (23 Nov 2026). Tahap 1 (sudah ada) hanya menyiapkan data:
token FCM di `users/{uid}/meta/notifikasi` dan jadwal pengingat 7 hari di `users/{uid}/jadwal_pengingat`.
Pengingat yang berbunyi sekarang 100% alarm lokal. Belum ada kode pengirim di repo, dan Cloud Functions
belum aktif di proyek produksi.

## 1. Tujuan

Mengirim notifikasi **pintar** yang dipilih oleh aturan Forward Chaining (FC) dari fakta riwayat ibadah,
misalnya "Dzuhur sering tercatat lewat 2 jam setelah adzan dalam 7 hari terakhir". Ini sesuai judul
"Hybrid AI untuk Profiling Pengguna dan Notifikasi Pintar". Random Forest tetap mengklasifikasi profil
dari riwayat ibadah. Label RF **tidak** diambil dari respons notifikasi.

Pengingat jadwal biasa (waktu sholat) tetap dari alarm lokal. Server **tidak** mengirim ulang pengingat
jadwal.

## 2. Dipicu dari mana

| Pemicu | Untuk | Catatan |
|---|---|---|
| Cloud Scheduler, tiap 15 menit, Cloud Function (Node.js, `firebase-functions` v2) | Memilih entri `jadwal_pengingat` dengan `waktu_kirim` dalam 15 menit ke depan, lalu menjalankan FC untuk pemiliknya | Butuh paket Blaze. Satu query `collectionGroup("jadwal_pengingat")` berindeks `waktu_kirim`. |
| Harian 02.00 WIB | Menghitung ulang fakta FC per pengguna (agregat 7/28 hari dari `logs`) ke `users/{uid}/fakta_fc/{tanggal}` | Fakta dihitung sekali sehari, bukan setiap kirim, supaya pembacaan `logs` hemat. |

Alternatif tanpa server (bila Blaze ditolak): FC dijalankan di HP oleh WorkManager. Konsekuensinya,
aplikasi yang dihentikan merek HP tertentu tidak menerima apa pun. Itu justru alasan FCM dipakai.

## 3. Data yang dibaca

- `users/{uid}`: hanya peserta aktif (`disetujui_pada` ada, `ditarik_pada` tidak ada, `jenis_build` bukan
  `debug`). Selain itu jenis kelamin (aturan Mode Cuti) dan umur.
- `users/{uid}/fakta_fc/{tanggal}`: fakta hasil langkah harian (rasio tepat waktu per sholat, rata selisih
  menit, jumlah Tertinggal per alasan, hari aktif).
- `users/{uid}/jadwal_pengingat`: kapan pengingat lokal berbunyi (untuk mencegah dobel, bagian 4).
- `users/{uid}/periode_cuti`: Mode Cuti aktif = tidak ada notifikasi sholat/puasa
  (sama dengan `ModeCutiPolicy`; tilawah ikut `TILAWAH_SAAT_CUTI`).
- `users/{uid}/meta/notifikasi`: token. Token dengan `fcm_token_diperbarui` lebih dari 30 hari dianggap
  basi dan tidak dikirimi.

Aturan FC disimpan di **satu file konfigurasi** di server (JSON/TS), bernomor (`id_aturan`) supaya bisa
dirujuk di log dan di BAB IV.

## 4. Mencegah notifikasi ganda dengan alarm lokal

1. **Server tidak mengirim pengingat jadwal.** Server hanya mengirim pesan FC (kategori lain), jadi tidak
   ada dua notifikasi untuk peristiwa yang sama.
2. Bila pesan FC menempel pada satu waktu sholat ("Dzuhur sebentar lagi, biasanya kamu lewat 2 jam"):
   - Server mengirim **data message** (bukan notification message) dengan `id_pengingat` dan `waktu_kirim`
     yang sama dengan entri `jadwal_pengingat`.
   - Di HP, `AhaMessagingService.onMessageReceived` mencari alarm lokal `id_pengingat` + tanggal itu.
     Bila alarm lokal sudah/akan berbunyi dalam ±10 menit, isi pesan FC **menggantikan** teks notifikasi
     lokal (satu `notificationId` = `id_pengingat` + tanggal), bukan menambah notifikasi baru.
   - Bila alarm lokal tidak ada (HP mematikan aplikasi), pesan FC tampil sendiri sebagai pengingat.
3. **Kunci idempoten di server:** `users/{uid}/notifikasi_terkirim/{id_pengingat}_{yyyyMMdd}` ditulis
   secara transaksional sebelum mengirim. Bila dokumen sudah ada, tidak dikirim lagi, sehingga Scheduler
   yang tumpang tindih tidak menghasilkan dobel.
4. Batas harian per pengguna (misalnya maksimal 3 pesan FC per hari) dan jam tenang 22.00–04.00 kecuali
   tahajud/sahur.

## 5. Membedakan sumber notifikasi di log

| Sumber | `sumber_pencatatan` di `logs` (sudah ada / usulan) | Tambahan |
|---|---|---|
| Alarm lokal, tombol "Sudah" | `dari_notifikasi` | - |
| Alarm lokal, notifikasi diketuk lalu dicentang | `dari_notifikasi_dibuka` | - |
| Pesan FC server, tombol / dibuka | **usulan:** `dari_notifikasi_server`, `dari_notifikasi_server_dibuka` | `id_aturan` (aturan FC yang memicu) dan `id_kirim` (ID dokumen `notifikasi_terkirim`) |
| Buka aplikasi sendiri | `buka_aplikasi` | - |

Nilai baru harus ditambahkan ke `ResearchSchema`, `firestore.rules` (daftar sumber yang sah), tes rules,
Kamus Variabel, dan skrip ekspor dalam satu perubahan. Server juga menulis `notifikasi_terkirim`
(`waktu_kirim`, `id_aturan`, `jenis_ibadah`, `nama_detail`, `status_fcm`), supaya bab evaluasi bisa
menghitung "terkirim lalu dicatat dalam X menit" tanpa memakai respons notifikasi sebagai label RF.

## 6. Keamanan dan biaya

- Function memakai Admin SDK (melewati rules). Akses dibatasi oleh kode, bukan rules. Klien tidak boleh
  menulis `notifikasi_terkirim` dan `fakta_fc` (rules: `allow write: if false`).
- Perkiraan baca per pengguna aktif per hari: 1 query jadwal (bagian dari collection group) + 1 fakta +
  1 token + ≤3 dokumen idempoten. Tulis: ≤3 `notifikasi_terkirim` + 1 `fakta_fc`.
- Tahap 1 sudah diperbaiki (P4, 23 Nov):
  - Jadwal diperpanjang oleh worker harian walau aplikasi tidak dibuka. Sebelumnya 28 dari 47 pengguna
    jadwalnya habis.
  - Hanya entri yang berubah yang ditulis. Tanpa perubahan jam: dari 343 menjadi 133 tulisan per minggu
    untuk 7 pengingat.

## 7. Urutan pengerjaan (setelah disetujui)

1. Aktifkan Blaze dan Cloud Scheduler; deploy aturan Firestore terbaru dulu.
2. Langkah fakta harian + tes unit aturan FC (Node, dengan emulator).
3. Pengirim + kunci idempoten + batas harian, uji di proyek debug (`debug-5a98a711`).
4. `onMessageReceived` + penggantian notifikasi lokal (bagian 4.2), sumber baru di log.
5. Pilot di jalur Internal testing.
