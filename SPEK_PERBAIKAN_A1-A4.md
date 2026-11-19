# Spesifikasi Perbaikan A1 sampai A4 (sebelum pengambilan data)

Disusun 19 November 2026. Dokumen ini untuk dikerjakan Claude Code CLI.
Jangan mengubah variabel dataset lain di luar dokumen ini; variabel baru (umur, domisili, keterangan_waktu,
alasan_tertinggal, cara_sholat, terkait_sholat, Mode Cuti per jam) menunggu persetujuan dosen 25 November.

## A1. Definisi minggu penelitian

- Minggu penelitian = minggu kalender Senin 00:00 sampai Minggu 23:59 waktu lokal pengguna (offset_waktu).
- Aplikasi tidak perlu berubah. Yang berubah: skrip ekspor (tools/ekspor_dataset.py).
- Tambahkan argumen `--mulai YYYY-MM-DD` (harus hari Senin) dan `--minggu 4`.
  minggu_ke = ((tanggal - mulai).days // 7) + 1; log di luar rentang tidak masuk dataset.
- Tambahkan uji di tools/test_ekspor_dataset.py untuk batas minggu (Minggu malam vs Senin pagi).

## A2. Membatalkan centang

- Pertahankan keputusan C yang sudah ada di ResearchLogRepository.remove(): baris dihapus, bukan diubah jadi "tidak".
  Alasan: status di dataset selalu mencerminkan keadaan akhir, dan baris kosong ditangani aturan inferensi (A4).
- Tambahkan hanya penghitung: field `jumlah_dibatalkan` (angka) di dokumen users/{uid}/meta atau di profil,
  bertambah 1 setiap pembatalan centang sholat wajib. Gunanya: indikator kualitas data, bukan fitur model.
  Bila menambah field ini terlalu berisiko, lewati saja dan beri tahu.

## A3. Jadwal sholat saat offline dan saat domisili manual

Saat ini PrayerTimeApiService hanya mengambil jadwal hari ini dari API. Penguncian kartu (fitur berikutnya)
bergantung pada jadwal, jadi jadwal harus selalu tersedia.

1. Simpan jadwal ke penyimpanan lokal: ambil jadwal 30 hari ke depan sekaligus (endpoint kalender Aladhan)
   setiap kali online, simpan per tanggal beserta koordinat dan metode hitungnya.
2. Urutan sumber jadwal: (a) jadwal tersimpan untuk tanggal itu, (b) API, (c) perhitungan lokal di HP
   (pertimbangkan library adhan-kotlin / batoulapps, metode Kemenag, Ashar Syafi'i) bila keduanya tidak ada.
3. Domisili manual: siapkan tabel koordinat pusat kabupaten/kota (cukup lat/lon per kab/kota) dan pakai titik itu
   untuk jadwal. Jangan menyimpan koordinat GPS asli pengguna ke server.
4. Simpan juga waktu syuruq (terbit matahari), dibutuhkan untuk batas akhir Subuh.
5. Bila semua sumber gagal, kartu TIDAK dikunci (lebih baik tidak terkunci daripada terkunci selamanya),
   dan catat penanda `jadwal_tidak_tersedia` di log.

## A4. Waktu sholat yang tidak dicatat sama sekali

Sudah diterapkan di inferensi_tidak() (keputusan B): baris "tidak" hanya disimpulkan pada hari yang punya
minimal satu catatan. Pertegas dan sesuaikan perhitungan fitur:

- Hari tanpa catatan apa pun = hari tidak aktif (tidak diketahui), BUKAN "tidak dikerjakan".
- kelengkapan_sholat_wajib = dikerjakan / (5 x hari_aktif - jumlah_udzur).
- kelengkapan per waktu = dikerjakan waktu itu / (hari_aktif - udzur waktu itu).
- Tuliskan aturan ini di docstring skrip ekspor dan di README.

## Temuan dari data Firestore saat ini (19 November 2026), mohon diperiksa

Data: 369 log dari 22 akun, 37 profil.

1. Selisih dari adzan banyak yang tidak wajar: median 146 menit setelah adzan, 70 dari 190 catatan > 180 menit.
   Ini tanda pengguna mencentang belakangan, mendukung fitur penguncian kartu dan pertanyaan "kapan sholatnya".
2. Ada 7 catatan dengan selisih NEGATIF, terkecil -1014 menit (sekitar -17 jam), terbesar +1013 menit.
   Periksa ResearchTime.selisihMenitDariAdzan: kemungkinan salah tanggal acuan (misalnya Isya setelah tengah malam,
   atau Subuh yang dicentang malam sebelumnya). Perbaiki bila bug; bila memang dicentang sebelum adzan, penguncian
   kartu akan mencegahnya.
3. 11 catatan sholat wajib dikerjakan tanpa selisih (null), kemungkinan izin lokasi tidak ada. Setelah A3, selisih
   harus tetap terhitung memakai jadwal tersimpan atau titik pusat kab/kota.
4. 40 catatan udzur memiliki sumber_pencatatan null. Isi dengan nilai yang jelas (misalnya otomatis_mode_cuti)
   supaya tidak tertukar dengan data rusak.
5. Tidak ditemukan catatan ganda per slot. Pertahankan.
