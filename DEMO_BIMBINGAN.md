# Demo bimbingan (Selasa, 24 November 2026)

Build debug terbaru sudah terpasang di Mi 10T Pro dan berhenti di layar sambutan. Sebelum demo, masuk
dengan akun uji yang **tidak** ikut penelitian (Profil › Masuk). Jadwal perkiraan tampil bila layanan lokasi
mati; nyalakan lokasi bila ingin jadwal tepat.

1. **Onboarding pendek.** Mulai › lewati pengenalan › pilih profil ibadah (Perempuan, supaya Mode Cuti bisa
   ditunjukkan) › centang Dhuha, Tahajud, dan Dzikir petang › izinkan lokasi › "Lanjut ke Aha".
   Tunjukkan: profil terkunci setelah disimpan; halaman baterai muncul sekali.
2. **Ikut penelitian.** Kartu "Bantu penelitian" › umur dan kesibukan › domisili ("Domisilimu: …, ….
   Sudah benar?" › Benar, atau Ubah › pilih provinsi lalu kab/kota) › layar persetujuan ringkas
   (+ "Baca penjelasan lengkap"). Akun anonim akan diminta menautkan akun dulu.
3. **Kartu terkunci sesuai waktu.** Tab Sholat › Fardhu: sholat yang belum masuk waktunya berikon kunci,
   bertuliskan "Terbuka pukul HH.MM"; ketuk kartu = pesan singkat, tidak tercentang. Tab Sunnah: Tahajud
   terbuka setelah Isya, Dhuha 15 menit setelah terbit. Tab Dzikir: dzikir petang terbuka setelah Ashar.
   Centang Subuh setelah terbit: muncul "Kapan kamu sholat Subuh?" (tepat waktu / qadha) lalu alasan.
4. **Mode Cuti.** Sakelar Mode Cuti › "Mulai halangan jam berapa?" (Sekarang). Sholat dan puasa menjadi
   "Cuti", Tilawah tersembunyi, banner "Dzikir tetap bisa dicatat". Matikan › "Suci sejak jam berapa?".
   Kasus batas (haid/suci di tengah waktu sholat) dicatat sebagai fakta; hukumnya diterapkan skrip ekspor.
5. **Halaman baterai.** Profil › Pengaturan › "Agar pengingat tidak terlewat": langkah sesuai merek HP;
   di ROM ini hanya langkah baterai (teks umum karena tidak ada Security Center).
6. **(Opsional) Jadwal tanpa lokasi.** Matikan lokasi lalu buka ulang: banner "Jadwal perkiraan…" dan tawaran
   "Pilih kota untuk jadwal sholat"; kunci kartu tetap berlaku.
7. **(Opsional) Ekspor.** `python tools/ekspor_dataset.py --mulai 2026-12-07 --minggu 4` (hanya membaca
   Firestore): lembar Dataset_Mingguan, Ringkasan_Bulanan, Biodata, Log_Ibadah, Periode_Cuti.
