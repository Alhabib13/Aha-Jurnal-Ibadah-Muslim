# Spesifikasi Pembaruan Aplikasi untuk Pengambilan Data Penelitian

Disusun 19 November 2026 (PM: Claude, chat). Dikerjakan Claude Code. Lanjutan dari SPEK_PERBAIKAN_A1-A4.md.
Acuan nama variabel: D:\Skripsi bahan\Dataset\Kamus_Variabel_Dataset_Aha.xlsx dan Contoh_Dataset_Aha_2_Responden.xlsx.

## Aturan kerja

- Kerjakan di branch baru dari perbaikan/a1-a4, satu commit per paket. Jangan merge, push, deploy, atau rilis.
- Variabel dataset masih akan diperiksa dosen pada 25 November. Bangun semuanya sekarang, tapi buat agar
  satu variabel mudah dihapus belakangan (satu konstanta skema, satu kolom ekspor).
- Prinsip fiqih: APLIKASI MENCATAT FAKTA, HUKUM DITERAPKAN DI SKRIP EKSPOR. Aplikasi tidak memutuskan
  udzur atau qadha untuk kasus yang diperdebatkan; ia mencatat jam dan jawaban pengguna, lalu memberi penanda.
- Madzhab acuan: Syafi'i. Semua aturan fiqih di skrip ekspor dikumpulkan di satu tempat dan bisa diubah.
- Setiap pertanyaan baru ke pengguna harus bisa dijawab dengan satu ketukan, dengan pilihan bawaan.
- Tambah tes untuk setiap paket. Laporkan apa yang belum bisa diuji otomatis.

## Paket 1. Kartu sholat wajib (FE)

1. Penguncian: kartu sholat wajib baru bisa dicentang setelah waktunya masuk (jadwal dari A3).
   Batas akhir: Subuh sampai syuruq; Dzuhur/Jumat sampai Ashar; Ashar sampai Maghrib; Maghrib sampai Isya;
   Isya sampai Subuh berikutnya (konstanta BATAS_ISYA, menunggu jawaban pakar; bisa diganti tengah malam).
   Bila jadwal tidak tersedia: tidak dikunci (sesuai A3.5).
2. Centang setelah batas akhir: tampilkan pertanyaan "Kapan kamu sholat [nama]?" dengan pilihan
   "Tepat waktu, baru sempat mencatat" -> keterangan_waktu = dicatat_terlambat;
   "Setelah waktunya habis (qadha)" -> keterangan_waktu = qadha, lalu pertanyaan alasan.
   Centang di dalam waktu -> keterangan_waktu = tepat_waktu.
3. Alasan: pilihan ketiduran / sibuk_bekerja_kuliah / sakit / perjalanan / lainnya -> alasan_tertinggal.
   Dipakai juga oleh tombol Tertinggal yang sudah ada.
4. Cara sholat saat mencentang: sendiri / berjamaah_rumah / berjamaah_masjid -> cara_sholat.
   Bawaan: pilihan terakhir pengguna (awal: sendiri). Sholat Jumat otomatis berjamaah_masjid.
   Sama untuk laki-laki dan perempuan.
5. Dzikir setelah sholat: setelah sholat wajib dicentang, tampilkan tombol kecil "+ Dzikir setelah sholat"
   di kartu itu. Menulis log jenis dzikir, nama_detail dzikir_bada_sholat, terkait_sholat = waktu sholatnya.
   Tombol terkunci saat waktu sholat berikutnya masuk. Item dzikir_bada_sholat lama di menu dzikir dilebur
   ke sini (migrasi tanpa kehilangan riwayat).

## Paket 2. Mode Cuti per jam (FE + BE)

1. Menyalakan: tanya "Mulai halangan jam berapa?" (bawaan sekarang). Mematikan: "Suci sejak jam berapa?".
2. Simpan periode di koleksi baru (mis. users/{uid}/periode_cuti): mode_cuti_mulai, mode_cuti_selesai.
3. Status per waktu sholat dari jam mulai/suci, bukan per hari:
   - sudah dikerjakan sebelum haid -> tetap dikerjakan;
   - seluruh waktunya di dalam masa haid -> udzur, kartu terkunci (tidak bisa dicentang);
   - waktu habis sebelum haid dan tidak dikerjakan -> biarkan (inferensi ekspor);
   - haid mulai di tengah waktu sholat yang belum dicentang -> tanya "Sudah sempat sholat [nama]?":
     sudah -> tanya jam, tulis dikerjakan; belum -> udzur + kasus_batas_cuti = haid_di_tengah_waktu;
   - suci di tengah waktu sholat -> kartu waktu itu terbuka; bila Mode Cuti dimatikan terlambat, tanya
     "Sejak suci jam [X], sholat apa saja yang sudah dikerjakan?" (centang beserta jam);
     sholat sebelum jam suci yang diperdebatkan (Dzuhur saat suci di waktu Ashar, Maghrib saat suci di
     waktu Isya) -> penanda kasus_batas_cuti = suci_di_tengah_waktu, tanpa memaksa pengguna.
4. Catatan dari pertanyaan ini: sumber_pencatatan = konfirmasi_mode_cuti. Udzur otomatis: otomatis_mode_cuti.
5. Perbaiki bug lama: saat Mode Cuti dimatikan di jam Maghrib, Subuh sampai Ashar hari itu ikut udzur dan
   kartunya masih bisa dicentang.

## Paket 3. Biodata dan keikutsertaan (FE + BE)

1. Umur diisi angka (menggantikan rentang_umur; rentang_umur lama tetap dibaca untuk data lama).
   Di bawah 18: aplikasi tetap bisa dipakai, tetapi tidak ditawari ikut penelitian.
2. Domisili: dari GPS diubah menjadi nama kab/kota, provinsi, negara (reverse geocoding di HP);
   koordinat TIDAK dikirim ke server. Diperbarui otomatis seminggu sekali. Bila izin lokasi ditolak:
   pilih manual provinsi lalu kab/kota (daftar resmi, A3.3, setelah 25 November). Simpan sumber_domisili.
3. Isian kode responden dihapus dari onboarding. Field lama tetap dibaca.
4. Ikut penelitian hanya untuk akun login Google/email. Pengguna anonim yang memilih ikut diminta
   menautkan akun dulu (penautan sudah ada).
5. Simpan izin_lokasi, izin_notifikasi, status_login di profil.
6. Perbarui aturan Firestore untuk semua field baru (deploy menunggu keputusan).

## Paket 4. Skrip ekspor (BE)

1. Syarat dataset: setuju dan belum ditarik, umur >= 18, login bukan anonim, negara Indonesia,
   minggu dengan hari_aktif >= 4. Akun di AKUN_DIKECUALIKAN tetap dibuang.
2. Keluaran mengikuti Contoh_Dataset_Aha_2_Responden.xlsx: Dataset_Mingguan, Ringkasan_Bulanan,
   Biodata, Log_Ibadah, Periode_Cuti (Excel bergaris tabel + CSV). Kolom kode_responden dibuang.
3. Fitur mingguan sesuai Kamus: kelengkapan total dan per waktu (dikerjakan / (hari_aktif - udzur)),
   rata_selisih per waktu hanya dari keterangan_waktu = tepat_waktu, jumlah_qadha, jumlah_tertinggal,
   proporsi_berjamaah, proporsi_masjid, proporsi_dzikir_setelah_sholat, jumlah_sholat_sunnah,
   frekuensi_dzikir, jumlah_ayat_tilawah, jumlah_puasa_sunnah, proporsi_dari_notifikasi,
   jumlah_checklist (tanpa baris udzur), rata_checklist_per_hari.
4. Aturan kasus batas Mode Cuti di satu fungsi, bawaan Syafi'i: haid_di_tengah_waktu -> "tidak" bila
   waktu sejak masuk >= MENIT_MINIMAL (konstanta, menunggu pakar); suci_di_tengah_waktu -> sholat
   pasangannya wajib. Sertakan opsi untuk menonaktifkan aturan ini.
5. Kolom profil dikosongkan untuk diisi pakar (pelabelan menyusul).

## Paket 5. Persetujuan dan kepatuhan (setelah 25 November)

Teks layar persetujuan, kebijakan privasi (docs/privacy-policy.html), dan catatan Data Safety:
umur, domisili tingkat kab/kota, jumlah pembatalan centang, cara sholat, alasan tertinggal.
Jangan publikasikan perubahan docs/ sebelum diputuskan.

## Urutan

Paket 1 -> Paket 2 -> Paket 3 -> Paket 4. Paket 5 setelah 25 November.
Setelah semuanya selesai: pilot 3 hari dengan 3 sampai 5 orang, lalu deploy aturan, lalu rilis.
