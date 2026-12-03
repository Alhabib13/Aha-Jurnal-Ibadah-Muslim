# Daftar langkah rilis Aha

Urutan aman dari branch pembaruan sampai produksi. Setiap langkah dijalankan pemilik proyek sendiri.
Centang setelah selesai. Bila satu langkah gagal, berhenti dan jangan lanjut ke langkah berikutnya.

**Branch sumber rilis: `rilis/1.3.1`** (nama lama; isinya tetap **versionCode 5, versionName 1.3.0**). Branch ini
melanjutkan `rilis/1.3.0` (sudah di-merge ke `main` di 8535a2d) dengan perbaikan sebelum unggahan pertama:
notifikasi sholat wajib bertahap, ajakan tautkan akun, kartu Tertinggal bisa dicentang, banner lokasi/kota digabung.
**1.3.0 belum pernah diunggah ke Play Console**, jadi versionCode 5 masih bebas dipakai (cek sekali lagi di
Play Console › App bundle explorer sebelum unggah).

## Isi 1.3.0 yang berubah sejak catatan 28 Nov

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

## Keputusan rilis 1.3.0: yang dilewati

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
