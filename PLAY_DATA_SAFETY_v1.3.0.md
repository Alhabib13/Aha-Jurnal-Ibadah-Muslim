# Data Safety (Play Console) — Aha v1.3.0 (versionCode 5)

Disusun 28 November 2026 dari kode branch `rilis/1.3.0`, dengan format sama seperti `PLAY_DATA_SAFETY_v1.2.0.md`.
Baris bertanda **[BARU]** belum ada di v1.2.0; **[UBAH]** berubah isinya; tanpa tanda = sama seperti v1.2.0.
Dicek terhadap: `ResearchLogRepository` (`logs`, `users/{uid}`, `users/{uid}/periode_cuti`, domisili),
`ResearchSchema.Profil`, `AuthRepository` (akun tanpa login, `meta/profile`, penghapusan), `CompletionSyncRepository`,
`UserHabitRepository`, `SinkronJadwalPengingat` + `NotifikasiServerModule`, `PrayerTimeApiService` (Aladhan),
`AhaApplication` (Crashlytics), dan `firestore.rules`.

## Pertanyaan umum

| Pertanyaan | Jawaban | Dasar |
|---|---|---|
| Apakah aplikasi mengumpulkan/membagikan data pengguna? | **Ya** | lihat tabel di bawah |
| Semua data dienkripsi saat transit? | **Ya** | Firebase dan Aladhan (`https://api.aladhan.com`) memakai HTTPS |
| Pengguna bisa meminta penghapusan data? | **Ya** | Akun email/Google: **Pengaturan › Akun & Keamanan › Hapus akun permanen**; tanpa login: **Pengaturan › Privasi & Data › Hapus semua data dan akun**; data penelitian saja: **Hapus data penelitianku**. Juga lewat email (paling lambat 30 hari). **[UBAH]** periode Mode Cuti kini ikut terhapus saat hapus akun (perbaikan 1.3.0). |
| URL penghapusan akun (wajib) | `https://aha-jurnal-ibadah-muslim.web.app/hapus-akun.html` | `docs/hapus-akun.html` |
| Metode pembuatan akun | Email + kata sandi, Google Sign-In, dan akun tanpa login (Firebase Anonymous Auth, dibuat otomatis) | `AuthRepository.masukAnonimBilaPerlu` |

## Tipe data

| Kategori Play | Tipe data | Dikumpulkan | Dibagikan | Wajib/opsional | Tujuan | Catatan |
|---|---|---|---|---|---|---|
| Info pribadi | Nama | Ya | Tidak | Opsional (hanya jika punya akun) | Fungsi aplikasi, Pengelolaan akun | `meta/profile.name` |
| Info pribadi | Alamat email | Ya | Tidak | Opsional (hanya jika punya akun) | Pengelolaan akun | Firebase Auth + `meta/profile.email` |
| Info pribadi | ID pengguna | Ya | Tidak | **Wajib** | Fungsi aplikasi, Analitik, Pengelolaan akun | Firebase UID, termasuk ID acak akun tanpa login. **[UBAH]** kode responden tidak lagi diminta di 1.3.0 (lihat "Perlu diputuskan" nomor 1). |
| Info pribadi | Keyakinan agama atau politik | Ya | Tidak | **Wajib** | Fungsi aplikasi, Analitik | Catatan ibadah mengungkap praktik keagamaan. |
| Info pribadi | Info pribadi lainnya | Ya | Tidak | Opsional | Fungsi aplikasi, Analitik | **[UBAH]** Jenis kelamin, **umur (angka tahun)** menggantikan rentang usia, kesibukan utama, ibadah kebiasaan awal; untuk peserta penelitian juga **jenis akun** (`status_login`), **jenis build** (`jenis_build`), izin lokasi/notifikasi (ya/tidak), merek HP, dan **jumlah pembatalan centang** (`jumlah_dibatalkan`). |
| Kesehatan & kebugaran | Info kesehatan | Ya | Tidak | Opsional | Fungsi aplikasi, Analitik | **[UBAH]** Mode Cuti: `haidhDates`, `isHaidhMode` (`meta/profile`), dan **[BARU] jam mulai halangan & jam suci** (`users/{uid}/periode_cuti`: `mode_cuti_mulai`, `mode_cuti_selesai`, hanya peserta penelitian). Status `udzur` dan penanda kasus batas di `logs`. |
| Foto & video | Foto | Ya | Tidak | Opsional | Pengelolaan akun | Foto profil (`avatarBase64`) bila diunggah |
| Lokasi | Lokasi persis | Ya (dikirim keluar perangkat) | **Ya**, ke Aladhan API | Opsional | Fungsi aplikasi | Koordinat ke Aladhan hanya untuk jadwal sholat; tidak disimpan di server kami. Centang **"diproses sementara"**. |
| Lokasi | **[BARU] Lokasi perkiraan** | **Ya** (disimpan di server) | Tidak | Opsional (hanya peserta penelitian) | Analitik | Nama **kabupaten/kota, provinsi, negara** (`domisili_kabkota`, `provinsi`, `negara`, `sumber_domisili`) dari reverse geocoding di HP (diperbarui ≤ seminggu sekali) atau dipilih manual; tanpa izin lokasi hanya negara dari jaringan. **Koordinat tidak dikirim.** |
| Aktivitas aplikasi | Interaksi aplikasi | Ya | Tidak | Opsional | Analitik | Jam pencatatan, **sumber pencatatan** (`dari_notifikasi` / `dari_notifikasi_dibuka` / `buka_aplikasi` / Mode Cuti), selisih menit dari adzan, zona waktu. Hanya di `logs`, hanya bila pengguna menyetujui penelitian. |
| Aktivitas aplikasi | Tindakan lain dalam aplikasi (catatan ibadah) | Ya | Tidak | **Wajib**\* | Fungsi aplikasi, Analitik | **[UBAH]** Selain status, tilawah, iqro, dzikir: **keterangan waktu** sholat wajib (tepat waktu / dicatat terlambat / qadha), **alasan tertinggal**, **cara sholat** (sendiri / berjamaah rumah / masjid), dzikir setelah sholat (`terkait_sholat`). |
| Aktivitas aplikasi | Konten buatan pengguna lainnya | Ya | Tidak | **Wajib**\* | Fungsi aplikasi | Daftar habit sunnah, habit dzikir, penanda & target tilawah. |
| Info & performa aplikasi | Log error | Ya | Tidak | Wajib | Analitik | Crashlytics (build rilis) |
| Info & performa aplikasi | Diagnostik | Ya | Tidak | Wajib | Analitik | Crashlytics |
| ID perangkat atau lainnya | ID perangkat atau lainnya | Ya | Tidak | Wajib | Fungsi aplikasi, Analitik | Token FCM (`meta/notifikasi`), Firebase Installation ID. |

\* "Wajib" = pencadangan berjalan selama aplikasi dipakai. Keikutsertaan penelitian tetap opsional: tanpa
persetujuan (dan, di 1.3.0, tanpa akun Google/email serta umur ≥ 18), `logs`, `users/{uid}`, dan `periode_cuti`
tidak dikirim.

Juga di server tetapi bukan data pribadi baru: jadwal pengingat 7 hari (`jadwal_pengingat`), kini **[UBAH]**
diperpanjang harian oleh pekerjaan latar belakang walau aplikasi tidak dibuka.

### Siapa "pihak ketiga"
- **Firebase (Google)** memproses data atas nama kami, jadi **bukan** "dibagikan".
- **Aladhan** menerima koordinat, jadi lokasi persis ditandai **dibagikan**.
- **[BARU]** Reverse geocoding memakai layanan Android/Google di perangkat (bukan SDK pihak ketiga yang kami pasang);
  hasilnya (nama wilayah) yang dideklarasikan sebagai **lokasi perkiraan, dikumpulkan**.

### Tentang tujuan "penelitian"
Play Console tidak punya pilihan "Riset". Pilih **Analitik** dan jelaskan di kebijakan privasi bagian 3.
Jangan centang "Iklan atau pemasaran" atau "Personalisasi".

## Ringkasan perubahan dari v1.2.0

| Bagian | Perubahan |
|---|---|
| Lokasi | **[BARU]** baris *Lokasi perkiraan* (kab/kota, provinsi, negara disimpan di server; peserta penelitian saja). |
| Info pribadi lainnya | **[UBAH]** umur angka (bukan rentang), jenis akun, jenis build, izin lokasi/notifikasi, jumlah pembatalan centang. |
| Info kesehatan | **[UBAH]** jam mulai & selesai Mode Cuti (`periode_cuti`). |
| Catatan ibadah | **[UBAH]** keterangan waktu, alasan tertinggal, cara sholat, dzikir setelah sholat. |
| ID pengguna | **[UBAH]** kode responden tidak lagi diminta. |
| Penghapusan | **[UBAH]** `periode_cuti` ikut terhapus saat hapus akun. |

## Yang TIDAK dikumpulkan (jawab "Tidak")
Info keuangan, pesan, kontak, kalender, audio, file/dokumen, histori web, aplikasi terpasang, ras/etnis,
orientasi seksual, alamat (jalan/rumah), nomor telepon.

## Perlu diputuskan pemilik aplikasi
1. **Data lama (diputuskan 28 Nov 2026):** 1.3.0 tidak lagi mengirim `kode_responden` dan `rentang_umur`.
   `kode_responden` dihapus dari `users/{uid}` saat aplikasi dibuka; `rentang_umur` dihapus setelah umur diisi.
   Tersisa: `rentangUsia` di `meta/profile` (pengguna lama) tetap ada karena menjadi kunci jenis kelamin di aturan.
2. **Target usia:** onboarding tidak lagi menanyakan usia; penelitian hanya ≥ 18. Pastikan target audiens di Play
   Console konsisten (bukan untuk anak).
