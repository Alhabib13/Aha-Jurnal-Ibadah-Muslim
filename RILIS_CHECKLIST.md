# Daftar langkah rilis Aha

Urutan aman dari branch rilis sampai produksi. Langkah bertanda **(PM)** dijalankan pemilik proyek sendiri
(push, deploy, unggah ke Play). Centang setelah selesai. Bila satu langkah gagal, berhenti dan jangan lanjut.

## Rilis 1.3.2 (versionCode 9) — status 10 Des 2026

**Branch sumber: `rilis/1.3.2`** (dari `rilis/1.3.1`). Harus live sebelum pembekuan **Senin 14 Des**.

### Isi 1.3.2

- Akun anonim (tanpa login) yang sudah menyetujui penelitian ikut penelitian: profil dan catatannya langsung
  terkirim (`ResearchLogRepository.ANONIM_BOLEH_IKUT`). Catatan anonim yang tertahan di HP sejak 1.3.0-1.3.1
  ikut terkirim setelah aplikasi diperbarui. Banner/dialog "Catatanmu belum terkirim, tautkan akun" tidak muncul
  lagi untuk akun anonim; pop-up data penelitian tetap menawarkan tautkan akun agar catatan tidak hilang.
- Teks persetujuan dan kebijakan privasi (aset aplikasi + `docs/privacy-policy.html`): syarat cukup usia 18+,
  boleh tanpa login.
- Rentang umur 15-18 tetap tidak mengunggah (umurBolehIkutPenelitian tidak berubah).
- (vc 9) Beranda, tanpa notifikasi (`ui/home/PengingatCatat.kt`), tetap satu banner (BannerBeranda):
  - Kartu "Kemarin belum tercatat" (pernah mencatat sebelumnya, kemarin kosong, bukan Mode Cuti, bisa ditutup);
    "Catat kemarin" membuka Catat susulan di Statistik untuk tanggal kemarin.
  - Notifikasi mati: banner kini juga mendeteksi notifikasi yang dimatikan di Setelan HP (semua versi Android);
    tombol "Aktifkan Notifikasi" membuka setelan notifikasi aplikasi bila izinnya sudah ada; tombol
    "Pasang widget" (requestPinAppWidget) selama widget belum terpasang.
  - Pop-up "Lengkapi data penelitian": yang sudah 3 kali menolak mendapat satu kesempatan lagi (sekali).
  - Ringkasan mingguan tidak ditambah: kartu "Minggu ini" sudah ada sejak 1.3.0.

### Sudah dikerjakan (10 Des)

- [x] Tes unit aplikasi lulus (369); tes `functions/` dan `tools/test_ekspor_dataset.py` lulus.
- [x] Uji pembaruan di emulator (build rilis): 1.3.1 sebagai tamu anonim, setuju penelitian, centang Subuh
      -> tidak ada profil/log di server. Pasang 1.3.2 di atasnya -> profil (status_login anonim, jenis_build rilis)
      dan log Subuh terkirim; centang Dzuhur di 1.3.2 langsung terkirim; banner "belum terkirim" hilang.
      Akun uji `dyZ4Py4F1l...` ditambahkan ke AKUN_DIKECUALIKAN (Python + functions/ajakan.js).
- [x] (vc 9) Tes unit 372 lulus. Uji tampilan di emulator (build debug, tanpa ikut penelitian): susulan 8 Des ->
      kartu "Kemarin belum tercatat" muncul -> "Catat kemarin" membuka Catat susulan 9 Des -> setelah dicatat
      kartu hilang; notifikasi dimatikan di Setelan -> banner "Notifikasi Aha mati" + "Pasang widget" -> dialog
      pasang widget -> widget terpasang, tombol hilang; "Aktifkan Notifikasi" membuka setelan; notifikasi
      dinyalakan -> banner hilang.
- [x] AAB rilis: `app/build/outputs/bundle/release/app-release.aab` (versionCode 9; AAB vc 8 tidak dipakai).

### Yang tersisa (PM)

- [ ] **(PM)** `git push origin rilis/1.3.2` (lewat `! git push -u origin rilis/1.3.2`).
- [ ] **(PM)** Play Console › Production › Buat rilis › unggah `app-release.aab` (versionCode 9), 100%.
- [ ] **(PM)** Data safety: tidak ada jenis data baru (ID pengguna acak sudah dideklarasikan); cek saja.
- [ ] **(PM)** Deploy fungsi (daftar akun dikecualikan bertambah satu):
      `firebase deploy --only functions --project aha-jurnal-ibadah-muslim`.
- [ ] **(PM)** Kebijakan privasi (`docs/` = Firebase Hosting): `firebase deploy --only hosting --project aha-jurnal-ibadah-muslim`.
- [ ] Setelah live: cek peserta anonim mulai mengunggah (profil status_login anonim, jenis_build rilis).

## Rilis 1.3.1 (versionCode 7) — status 7 Des 2026

**Branch sumber: `rilis/1.3.1`** (berbasis tag `v1.3.0`; `main` sengaja tidak diubah, lihat keputusan rilis 1.3.0).
1.3.0 (versionCode 5) sudah live di Play sejak 3 Des. **Target: Production 100% paling lambat Kamis 10 Des.**
**Pembekuan: mulai Senin 14 Des selama 4 minggu (s.d. Minggu 10 Jan) tidak ada rilis**, kecuali bug parah
(crash, data hilang/dobel, pengingat tidak muncul sama sekali). Perbaikan bug parah tetap lewat langkah 1, 5, 7.

### Isi 1.3.1

- (7 Des, versionCode 6 -> 7) Statistik › Catat susulan: tombol "Tandai tertinggal" untuk tanggal lampau
  (sholat wajib, sholat sunnah, puasa), sama dengan Beranda; sholat wajib lanjut ke pertanyaan alasan.
  Diuji di emulator 7 Des: tandai, alasan, batal, centang sesudah ditandai (jadi dikerjakan, alasan terhapus),
  ringkasan "ditandai tertinggal" ikut berubah. AAB vc 6 tanggal 6 Des tidak dipakai.
- Tur Beranda (coach mark) menggantikan tutorial; bisa diputar lagi dari Profil › Bantuan.
- Ajakan ulasan In-App Review sekali setelah 5 hari aktif, netral (tidak menyaring bintang); baris Beri ulasan
  dan Kirim masukan (email) di Profil › Bantuan.
- Beranda paling banyak satu banner; sheet ajakan penelitian baru muncul setelah 5 hari aktif (kartu tetap).
- Hari berturut memaafkan satu hari bolong per 7 hari (Profil/Statistik/Jejak).
- UI tidak terpotong di layar sempit/huruf besar (Redmi Note 13 Pro 5G, font 1,3).
- Nama: **Islamic Tracker** untuk nama sistem (launcher, panduan baterai/AutoStart, nama widget di pemilih
  widget, email masukan); **Aha** untuk teks di dalam aplikasi; Splash tetap seperti semula.
- **Cadangan pengingat dari server**: Cloud Function `cadanganPengingat` (asia-southeast2, tiap 5 menit) mengirim
  FCM data message untuk entri `jadwal_pengingat` yang baru lewat; aplikasi menampilkannya hanya bila alarm
  lokal belum tampil hari itu (kunci `PengingatTampil`). Versi lama mengabaikan pesan ini.
  Token yang ditolak FCM dihapus otomatis (commit 8cfc46e).

### Sudah dikerjakan (6 Des)

- [x] Tes unit aplikasi lulus (369), lint tanpa error, tes fungsi `functions/` (6) + uji integrasi emulator
      Firestore lulus.
- [x] Uji ujung ke ujung cadangan server di emulator (6 Des, akun tamu uji, bukan peserta):
      1) alarm lokal belum berbunyi → pesan server menampilkan "Waktunya Dzuhur" sekali;
      2) pesan yang sama dikirim lagi → diam;
      3) alarm lokal Tahajud 10.55 tampil → fungsi mengirim cadangan 10.59 (`terkirim: 1`), pesan sampai ke
         HP → diam, tetap satu notifikasi.
- [x] Fungsi `cadanganPengingat` live sejak 5 Des 20.13 WIB; indeks `jadwal_pengingat.waktu_kirim` terdeploy;
      akun layanan compute diberi 4 peran (Cloud Build Service Account, Cloud Datastore User, Firebase Cloud
      Messaging API Admin, Logs Writer).
- [x] AAB rilis dibangun: `app/build/outputs/bundle/release/app-release.aab` (lihat langkah 5).

### Yang tersisa (PM)

- [ ] **(PM)** Deploy fungsi versi hapus-token-mati:
      `firebase deploy --only functions --project aha-jurnal-ibadah-muslim`. Cek log: field `tokenDihapus` muncul.
- [ ] **(PM)** `git push origin rilis/1.3.1` (lewat `! git push`).
- [ ] **(PM)** Play Console › Production › Buat rilis › unggah `app-release.aab` (versionCode 7), catatan rilis
      bahasa Indonesia, peluncuran bertahap lalu 100% paling lambat Kamis 10 Des.
- [ ] **(PM)** Data safety tidak berubah dari 1.3.0 (tidak ada data baru yang dikumpulkan; token FCM sudah ada
      sejak 1.3.0). Deklarasi izin lokasi tetap tenggat 28 Jan 2027.
- [ ] Setelah live: cek Crashlytics versi 1.3.1 dan log fungsi (`terkirim`, `gagal`) setiap hari s.d. 13 Des.
- [ ] Opsional sebelum unggah: pasang AAB lewat `bundletool` di HP uji (Mi 10T Pro) dan buka sekali.

### Catatan dari uji 6 Des

- Akun tamu uji `67ZBOFXW…` (dibuat 6 Des 08.05) hilang dari Firebase Auth sebelum 10.41 tanpa jejak di log;
  aplikasi lalu keluar sendiri dan (sesuai aturan satu orang satu UID) tidak membuat akun tamu baru. Data
  Firestore-nya (meta/notifikasi, jadwal_pengingat) masih ada. Akun uji kedua: `r68ELdEQ…`. Keduanya bukan
  peserta; masukkan ke `AKUN_DIKECUALIKAN` bila suatu saat ikut penelitian.
- Pesan cadangan bisa diturunkan prioritasnya oleh Android karena sering tidak menghasilkan notifikasi (alarm
  lokal biasanya sudah tampil). Akibatnya hanya cadangan yang telat lalu dibuang (batas 30 menit), tidak berbahaya.

---

Langkah umum di bawah ini berlaku untuk setiap rilis (ditulis saat 1.3.0; ganti nomor versi seperlunya).

## Arsip 1.3.0: isi yang berubah sejak catatan 28 Nov

- Notifikasi sholat wajib: adzan tanpa tombol "Sudah" → 25 menit kemudian "Sudah sholat X?" tanpa suara
  [Sendiri][Berjamaah][Belum] → hanya bila "Belum": pengingat terakhir 30 menit sebelum habis
  [Sendiri][Berjamaah][Tidak sempat]. Notifikasi hilang saat waktunya habis. Lihat `util/TahapSholat.kt`.
- Akibat untuk data: `sumber_pencatatan = dari_notifikasi` pada 1.3.0 berarti "dijawab sesudah sholat", bukan
  "ditekan saat adzan" seperti 1.2.0. Tulis di metodologi; jangan gabungkan proporsi notifikasi 1.2.0 dan 1.3.0.
- Alarm pertanyaan dipulihkan setelah HP restart; intent "Tidak sempat" hanya diterima dari notifikasi Aha (token).
- Skrip ekspor (keputusan PM 2 Des): `rata_selisih_*` dan `proporsi_masjid` hanya dari catatan `buka_aplikasi`;
  kolom baru `jumlah_catatan_selisih`; aturan dan definisi `dari_notifikasi` tertulis di lembar Keterangan.
- Teks persetujuan penelitian disamakan dengan kebijakan privasi 1.3.0 (notifikasi "Sudah sholat?", tombol
  Berjamaah, efek berhenti ikut, data build uji, foto/kontak).
- Kartu "Minggu ini" di Beranda (jumlah sholat fardhu dikerjakan vs hari yang sama minggu lalu) **tetap tampil**
  sejak awal periode utama (keputusan 3 Des). Tulis di metodologi sebagai bagian kondisi aplikasi (umpan balik
  mingguan non-judgmental); jangan diubah atau disembunyikan selama 14 Des–10 Jan.
- Kebijakan privasi `docs/privacy-policy.html` (3 Des) disamakan dengan teks persetujuan: notifikasi "Sudah
  sholat?" dan tombol Berjamaah. Deploy hosting sebelum peserta memasang:
  `firebase deploy --only hosting --project aha-jurnal-ibadah-muslim`.
- Target: AAB final paling lambat Kamis 3 Des malam, dibangun dari `main`, tag lokal `v1.3.0`. Push dan unggah
  hanya setelah persetujuan PM.

## Arsip 1.3.0: yang dilewati

Yang **dilewati** (risikonya diterima pemilik proyek):

| Dilewati | Pengganti / risiko |
|---|---|
| Akun uji dummy uji1–uji3 (A.3) | Uji memakai akun Google pemilik proyek (sudah di `AKUN_DIKECUALIKAN`). |
| Internal testing / pilot (langkah 6) | Langsung produksi bertahap; pemantauan harian 5–11 Des (bagian 8). |
| R4 offline (centang + Mode Cuti tanpa jaringan) | Hanya dicakup tes instrumentasi; dobel/hilang dipantau lewat ekspor harian. |
| R2.2 tautkan akun anonim ke email baru / akun yang sudah ada | Belum diuji di HP; pantau Crashlytics untuk layar Tautkan akun. |
| Notifikasi saat Doze (bagian R3) | Notifikasi bertahap diuji di HP (Dzuhur/Ashar); Doze belum. Pantau keluhan pengingat telat. |

## 0. Sebelum mulai

- [ ] Keputusan yang masih terbuka sudah diambil, terutama persetujuan dosen atas variabel penelitian
      dan isi persetujuan penelitian.
- [x] (28 Nov 2026, hosting terdeploy) Kebijakan privasi diperbarui dari draf `PRIVACY_POLICY_DRAFT_1.3.0.html` ke kedua
      salinannya: `docs/privacy-policy.html` dan `app/src/main/assets/privacy-policy.html`.
- [ ] Teks persetujuan penelitian di aplikasi sudah sama dengan kebijakan privasi (lihat laporan C.2).
- [ ] `keystore.properties` dan file keystore rilis ada di komputer. Keduanya tidak di-commit.
- [ ] `app/google-services.json` menunjuk ke proyek produksi `aha-jurnal-ibadah-muslim`.

## 1. Uji terakhir di branch pembaruan

- [ ] `./gradlew testDebugUnitTest`: semua lulus.
- [ ] `./gradlew connectedDebugAndroidTest` di HP uji: semua lulus. Layar HP harus menyala dan tidak terkunci.
- [ ] `cd firestore-rules-test && npm test`: semua lulus. Butuh Java 21 (JBR Android Studio).
- [ ] `python -m unittest discover -s tools -p "test_*.py"`: semua lulus.
- [ ] Cek manual singkat di HP: onboarding, centang sholat, Mode Cuti, dan Ikut penelitian.

## 2. Merge ke main

- [ ] `git checkout main && git pull`
- [ ] `git merge --no-ff rilis/1.3.0`. Selesaikan konflik bila ada, lalu ulangi langkah 1.
- [ ] `git push origin main`

## 3. Naikkan versi

- [x] Sudah di `rilis/1.3.0`: `versionCode = 5`, `versionName = "1.3.0"`. Pastikan 5 belum pernah diunggah ke
      Play Console di jalur mana pun (Play menolak `versionCode` yang sudah dipakai).
- [ ] Commit di main: `Rilis <versionName> (versionCode <n>)`.
- [ ] Buat tag: `git tag v<versionName> && git push origin v<versionName>`.

## 4. Aturan Firestore (SUDAH terdeploy 23 Nov 2026 — tinggal dicek)

Aturan yang menerima klien lama (v1.2.0) dan baru (1.3.0) sudah terpasang di produksi sejak 23 Nov 2026 15.01 WIB
(237 tes rules, termasuk bentuk dokumen produksi). Deploy ulang hanya bila `firestore.rules` berubah sesudahnya.

- [ ] Cek `firestore.rules` tidak berubah sejak deploy: `git log --oneline -- firestore.rules` (commit terakhir yang mengubahnya:
      `098602c`, sebelum deploy) atau bandingkan dengan Firebase Console › Firestore › Rules.
- [ ] Bila berubah: `firebase deploy --only firestore:rules --project aha-jurnal-ibadah-muslim`
      (**selalu** dengan `--project`).
- [ ] Buka aplikasi versi lama (Play) di satu HP, centang satu ibadah, dan pastikan tersimpan tanpa error.

## 4b. Data Safety di Play Console (sebelum unggah AAB)

- [ ] Play Console › Aplikasi › Konten aplikasi › Keamanan data: isi sesuai `PLAY_DATA_SAFETY_v1.3.0.md`
      (baris bertanda **[BARU]** / **[UBAH]** dibanding v1.2.0).
- [ ] URL kebijakan privasi di Play menunjuk ke versi yang sudah diperbarui.
- [ ] Simpan dan kirim; tunggu status "Disetujui" sebelum rilis ke produksi.

## 5. Build AAB rilis

- [ ] `./gradlew clean bundleRelease`
- [ ] Hasil: `app/build/outputs/bundle/release/app-release.aab`. Pastikan file itu baru, cek waktunya.
- [ ] Opsional: pasang dari AAB lewat `bundletool` di HP uji dan buka sekali.
      Pastikan build rilis tidak crash: R8/minify aktif.

## 6. Internal testing (pilot) — DILEWATI untuk 1.3.0

- [ ] Play Console › Testing › Internal testing › Buat rilis baru › unggah AAB.
- [ ] Catatan rilis singkat dalam bahasa Indonesia.
- [ ] Tambahkan peserta pilot ke daftar penguji, lalu bagikan tautan ikut uji.
- [ ] Pantau 2–3 hari:
  - Crashlytics: tidak ada crash baru.
  - Firestore: profil baru berisi `jenis_build = "rilis"` dan log masuk.
  - Skrip ekspor `tools/ekspor_dataset.py` berjalan dan ringkasannya masuk akal.
- [ ] Bila ada bug: perbaiki di branch baru, naikkan `versionCode`, lalu ulangi langkah 1–6.

## 7. Produksi

- [ ] Play Console › Production › Buat rilis › pilih AAB yang sama dari Internal testing (promosikan).
- [ ] Mulai dengan peluncuran bertahap, misalnya 20%, lalu naikkan bila Crashlytics bersih.
- [ ] Setelah 100%: perbarui catatan di README dan tutup branch pembaruan yang sudah di-merge.

## 8. Minggu pemanasan: pemantauan harian 5–11 Des 2026 (rilis paling lambat 4 Des)

Setiap hari (sekitar 10 menit), catat hasilnya di log pribadi:

- [ ] **Crashlytics** (versi 1.3.0): crash baru? Perhatikan layar Ikut penelitian, Tautkan akun, kartu sholat, widget.
- [ ] **Play Console › Android vitals**: ANR dan crash rate tidak naik dibanding 1.2.0.
- [ ] **Ekspor**: `python tools/ekspor_dataset.py --sertakan-debug` lalu cek `ringkasan.txt`:
  - jumlah responden baru (`jenis_build = rilis`, `disetujui_pada` terisi) dan yang menarik diri;
  - log tanpa profil, log dobel per (user, tanggal, ibadah), `cara_sholat`/`keterangan_waktu` kosong;
  - `sumber_pencatatan = dari_notifikasi` ada (pengingat jalan);
  - akun di `AKUN_DIKECUALIKAN` dan profil debug tidak ikut dataset.
- [ ] **Firestore › Usage**: tidak ada lonjakan baca/tulis atau penolakan aturan (permission-denied) yang tidak wajar.
- [ ] **Ulasan Play dan pesan pengguna**: keluhan pengingat telat, jadwal salah, atau data hilang.
- [ ] Bila ada bug: perbaiki di branch baru dari `main`, naikkan `versionCode`, ulangi langkah 1, 5, 7.
- [ ] **Periode utama (keputusan PM 2 Des)**: `python tools/ekspor_dataset.py --mulai 2026-12-14 --minggu 4`
      (Senin 14 Des s.d. Minggu 10 Jan), berlaku bila 1.3.0 rilis paling lambat 4 Des. Bila rilis mundur,
      geser `--mulai` ke Senin setelah 7 hari pemantauan.

## Jangan lupa

- Rules di-deploy **sebelum** AAB baru dipakai orang, tidak sesudahnya.
- Akun pengembang dan akun uji ada di `AKUN_DIKECUALIKAN` (`tools/ekspor_dataset.py`).
  Profil `jenis_build = debug` dibuang otomatis oleh skrip ekspor.
- App Check enforcement ditunda sampai versi ini stabil di Play. Daftarkan token debug dulu.
