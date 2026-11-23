# Daftar langkah rilis Aha

Urutan aman dari branch pembaruan sampai produksi. Setiap langkah dijalankan pemilik proyek sendiri.
Centang setelah selesai. Bila satu langkah gagal, berhenti dan jangan lanjut ke langkah berikutnya.

Branch pembaruan berurutan dalam satu garis:
`pembaruan/paket-1` → `paket-2` → `paket-3` → `paket-4` → `onboarding-pendek` → `perbaikan-layar` →
`domisili-penelitian`. Branch terakhir sudah memuat semua branch sebelumnya.

## 0. Sebelum mulai

- [ ] Keputusan yang masih terbuka sudah diambil, terutama persetujuan dosen atas variabel penelitian
      dan isi persetujuan penelitian.
- [ ] Kebijakan privasi diperbarui untuk data baru: umur, domisili kab/kota, `status_login`, `jenis_build`,
      jumlah pembatalan centang, jam Mode Cuti, dan data tanpa login dengan ID acak. Perbarui kedua
      salinannya: `docs/privacy-policy.html` dan teks di aplikasi.
- [ ] Formulir Data Safety di Play Console disesuaikan (lihat `PLAY_DATA_SAFETY_v1.2.0.md`).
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
- [ ] `git merge --no-ff pembaruan/domisili-penelitian`. Selesaikan konflik bila ada, lalu ulangi langkah 1.
- [ ] `git push origin main`

## 3. Naikkan versi

- [ ] Di `app/build.gradle.kts`, naikkan `versionCode` minimal 1 dari versi terakhir yang **pernah diunggah ke
      Play Console**, di jalur mana pun. Ubah juga `versionName`, misalnya `1.3.0`.
      Play menolak `versionCode` yang sudah pernah dipakai.
- [ ] Commit di main: `Rilis <versionName> (versionCode <n>)`.
- [ ] Buat tag: `git tag v<versionName> && git push origin v<versionName>`.

## 4. Deploy aturan Firestore (sebelum AAB diunggah)

Build baru mengirim field yang ditolak aturan produksi lama: `umur`, `domisili_*`, `status_login`,
`jenis_build`, `jumlah_dibatalkan`, `jam_adzan`, dan lainnya. Tanpa deploy, profil dan log dari versi baru
gagal tersimpan. Aturan baru tetap menerima data dari versi lama karena semua field baru opsional.

- [ ] Pastikan proyeknya produksi:
      `firebase deploy --only firestore:rules --project aha-jurnal-ibadah-muslim`.
      **Selalu sertakan `--project`.** Default CLI pernah menunjuk proyek debug.
- [ ] Cek di Firebase Console › Firestore › Rules: waktu publikasi baru dan isinya sama dengan `firestore.rules`.
- [ ] Buka aplikasi versi lama (Play) di satu HP, centang satu ibadah, dan pastikan tersimpan tanpa error.

## 5. Build AAB rilis

- [ ] `./gradlew clean bundleRelease`
- [ ] Hasil: `app/build/outputs/bundle/release/app-release.aab`. Pastikan file itu baru, cek waktunya.
- [ ] Opsional: pasang dari AAB lewat `bundletool` di HP uji dan buka sekali.
      Pastikan build rilis tidak crash: R8/minify aktif.

## 6. Internal testing (pilot)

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

## Jangan lupa

- Rules di-deploy **sebelum** AAB baru dipakai orang, tidak sesudahnya.
- Akun pengembang dan akun uji ada di `AKUN_DIKECUALIKAN` (`tools/ekspor_dataset.py`).
  Profil `jenis_build = debug` dibuang otomatis oleh skrip ekspor.
- App Check enforcement ditunda sampai versi ini stabil di Play. Daftarkan token debug dulu.
