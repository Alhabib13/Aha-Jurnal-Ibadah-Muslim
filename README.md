# Aha : Jurnal Ibadah Muslim

Aplikasi Android (Kotlin, Jetpack Compose, Hilt, Room, Firebase) untuk mencatat ibadah harian,
sekaligus alat pengumpulan data skripsi *Penerapan Hybrid AI untuk Profiling Pengguna dan
Notifikasi Pintar pada Aplikasi Habit Tracker Ibadah*.

Dokumen terkait: `HANDOFF_Konteks_Skripsi_AI_Habit_Tracker.md` (konteks skripsi),
`FITUR_DZIKIR_README.md` (fitur dzikir), `PLAY_DATA_SAFETY_v1.2.0.md` (Data Safety Play Console).

## Keputusan yang dikunci

### Anonymous Auth (diputuskan 2026-10-18, dikerjakan 2026-11-06 untuk v1.2.0)

Semula ditunda sampai v1.2.0 tayang; pemilik proyek memutuskan memasukkannya ke v1.2.0.
Penyedia "Anonymous" di Firebase Console harus diaktifkan sebelum rilis (dikerjakan pemilik
proyek). Selama belum aktif, aplikasi tetap berjalan sebagai tamu tanpa error.

1. **Masuk anonim otomatis HANYA untuk HP yang belum pernah login akun sungguhan**
   (`AuthRepository.masukAnonimBilaPerlu`). Catatan tamu sebelumnya diadopsi UID anonim itu.
2. **Tamu mendaftar akun baru** (email atau Google) → akun anonim ditautkan
   (`linkWithCredential`). UID tetap, semua data ikut.
3. **Tamu login ke akun yang SUDAH ADA** → peringatan SEBELUM login yang menyebutkan habit yang
   akan hilang dari HP (`DialogPindahAkun`), lalu data tamu yang tertunda dikirim dulu. Data
   selama menjadi tamu tetap di dataset dengan UID anonimnya.
4. **Setelah logout** → TIDAK dibuatkan akun anonim baru; data penelitian berhenti terkirim
   sampai login lagi. Satu orang dengan dua UID mencemari dataset dan tidak bisa dibersihkan,
   sedangkan data yang tidak terkirim hanya hilang. Prinsip proyek: **data hilang lebih baik
   daripada data salah.**
5. Tamu anonim BUKAN "login" untuk tampilan (`AuthRepository.isLoggedIn` = akun sungguhan);
   Profil/Pengaturan tetap mode tamu.
6. `users/{uid}` wajib berisi `disetujui_pada` (waktu server) sejak dibuat: persetujuan
   penelitian tercatat di dataset dan ditolak server bila tidak ada.
7. Profil penelitian membawa `jenis_build` (`debug` / `rilis`, dari `BuildConfig.DEBUG`). Build debug
   memakai Firebase produksi saat diuji; skrip ekspor membuang profil `debug`.

Masih harus dikerjakan sebelum rilis: perbarui kebijakan privasi (dua salinan) dan Data Safety
(data kini terkirim tanpa login, dengan ID acak).

### Aturan dataset penelitian: minggu, hari aktif, kelengkapan (perbaikan A1-A4, 2026-11-19)

Diterapkan di `tools/ekspor_dataset.py` (rincian di docstring skrip itu).

1. **Minggu penelitian** = minggu kalender Senin 00:00 s.d. Minggu 23:59 waktu lokal pengguna
   (`offset_waktu`). `minggu_ke = ((tanggal - mulai).days // 7) + 1`, dengan `--mulai` (harus
   Senin) dan `--minggu` (bawaan 4). Log di luar rentang tidak masuk dataset.
2. **Membatalkan centang** (keputusan C): baris dihapus, bukan diubah jadi "tidak"; status di
   dataset selalu keadaan akhir. Pembatalan centang sholat wajib hanya dihitung di
   `users/{uid}.jumlah_dibatalkan` sebagai indikator kualitas data, bukan fitur model.
3. **Hari tanpa catatan apa pun = hari tidak aktif (tidak diketahui), BUKAN "tidak dikerjakan".**
   "Tidak" hanya disimpulkan pada hari aktif (hari dengan minimal satu catatan yang ditekan pengguna;
   hari yang hanya berisi udzur Mode Cuti tidak aktif).
   - `kelengkapan_sholat_wajib = dikerjakan / (5 x hari_aktif - jumlah_udzur pada hari aktif)`
   - `kelengkapan per waktu = dikerjakan waktu itu / (hari_aktif - udzur waktu itu pada hari aktif)`
     (Jumat dihitung sebagai slot Dzuhur). Penyebut 0 = kosong.
4. **Jadwal sholat** (acuan `selisih_menit_dari_adzan`): jadwal tanggal itu dari (a) jadwal
   tersimpan di HP (kalender API 30 hari), (b) API, (c) perhitungan di HP (metode sama dengan
   API: Subuh 20°, Isya 18°, Ashar Syafi'i). Adzan dibaca di zona waktu lokasi jadwal. Koordinat
   hanya disimpan di HP. Tidak ada jadwal sama sekali = selisih null dan log diberi
   `jadwal_tidak_tersedia: true`.
5. **Udzur** dari Mode Cuti bersumber `otomatis_mode_cuti` (baris lama bersumber null diisi nilai
   yang sama saat ekspor).
