# Demo bimbingan (Selasa, 24 November 2026)

Build debug terbaru sudah terpasang di Mi 10T Pro dan berhenti di layar sambutan. Tidak perlu masuk akun:
aplikasi otomatis memakai **akun anonim**. Layanan lokasi HP mati, jadi jadwal yang tampil adalah jadwal
perkiraan (atau jadwal kab/kota yang dipilih).

1. **Onboarding pendek.** Mulai › lewati pengenalan › profil ibadah **Perempuan** (agar Mode Cuti bisa
   ditunjukkan) › centang Dhuha, Tahajud, Dzikir petang › lewati izin › "Lanjut ke Aha".
   Tunjukkan: profil terkunci setelah disimpan; halaman baterai muncul sekali.
2. **Ikut penelitian (sebagai anonim).** Kartu "Bantu penelitian" › umur dan kesibukan › domisili (pilih provinsi
   lalu kab/kota) › layar persetujuan › "Setuju & lanjut".
   - Di build **debug**, akun anonim boleh ikut supaya alur bisa diuji. Profilnya bertanda `jenis_build = debug`
     dan **otomatis dibuang skrip ekspor**; hanya muncul di lembar Cek_Debug bila memakai `--sertakan-debug`.
   - Di build **rilis**, akun anonim diminta menautkan akun Google/email dulu.
3. **Kartu terkunci sesuai waktu.** Fardhu: sholat yang belum masuk waktunya berikon kunci,
   "Terbuka pukul HH.MM"; ketuk = pesan singkat, tidak tercentang. Sunnah: Tahajud/Witir terbuka setelah Isya
   (00.00–Subuh dicatat untuk malam sebelumnya), Dhuha 15 menit setelah terbit. Dzikir petang setelah Ashar.
   Centang Subuh setelah terbit: "Kapan kamu sholat Subuh?" › qadha › alasan.
4. **Pop-up "Lengkapi data penelitian".** Untuk peserta lama yang datanya belum lengkap. Cara menunjukkannya:
   ulangi langkah 2 dengan profil lain, tetapi di langkah domisili tekan **Lewati**. Setelah Setuju, pop-up muncul
   (umur, kesibukan, kab/kota; akun anonim mendapat ajakan "Tautkan akun Google"). "Nanti" = muncul lagi paling
   cepat 3 hari, maksimal 3 kali.
5. **Mode Cuti.** Sakelar Mode Cuti › "Mulai halangan jam berapa?" › Sekarang. Sholat & puasa menjadi "Cuti",
   Tilawah tersembunyi, banner "Dzikir tetap bisa dicatat". Matikan › "Suci sejak jam berapa?".
   Kasus batas (haid/suci di tengah waktu sholat) dicatat sebagai fakta; hukumnya diterapkan skrip ekspor.
6. **Halaman baterai.** Profil › Pengaturan › "Agar pengingat tidak terlewat": langkah sesuai merek HP; di ROM
   ini hanya langkah baterai (teks umum karena tidak ada Security Center).
7. **(Opsional) Ekspor.** `python tools/ekspor_dataset.py --mulai 2026-12-07 --minggu 4` (hanya membaca Firestore).
   Untuk memeriksa data uji: tambahkan `--sertakan-debug` (lembar Cek_Debug, Cek_Debug_Log, Cek_Debug_Periode_Cuti).
