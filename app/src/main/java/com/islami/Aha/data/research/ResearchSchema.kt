package com.islami.Aha.data.research

/**
 * Skema data penelitian (koleksi Firestore `users/{uid}` dan `logs/{logId}`).
 *
 * Nilai di sini HARUS sama persis dengan validasi di `firestore.rules`.
 * Mengubah salah satu tanpa yang lain membuat penulisan log ditolak server.
 */
object ResearchSchema {
    const val COLLECTION_USERS = "users"
    const val COLLECTION_LOGS = "logs"

    object Profil {
        const val JENIS_KELAMIN = "jenis_kelamin"
        /**
         * Data lama (sebelum Paket 3). Versi baru hanya mengirimnya bila [UMUR] belum diisi (pengguna
         * lama yang belum menjawab umur); tetap dibaca untuk data lama.
         */
        const val RENTANG_UMUR = "rentang_umur"

        // ---- Paket 3: biodata. Semua opsional di rules (versi lama tidak mengirimnya). ----
        /** Umur dalam tahun (angka). Peserta penelitian minimal [UMUR_MIN_PENELITIAN]. */
        const val UMUR = "umur"
        /** Domisili tingkat kab/kota (GPS -> reverse geocoding di HP, atau pilih manual). Tanpa koordinat. */
        const val DOMISILI_KABKOTA = "domisili_kabkota"
        const val PROVINSI = "provinsi"
        const val NEGARA = "negara"
        /** [SUMBER_GPS] / [SUMBER_MANUAL] / [SUMBER_JARINGAN] (hanya negara, dari SIM/jaringan HP). */
        const val SUMBER_DOMISILI = "sumber_domisili"
        /** Izin lokasi / notifikasi diberikan saat profil terakhir dikirim (boolean). */
        const val IZIN_LOKASI = "izin_lokasi"
        const val IZIN_NOTIFIKASI = "izin_notifikasi"
        /** Jenis akun: [STATUS_LOGIN_VALUES]. */
        const val STATUS_LOGIN = "status_login"

        const val SUMBER_GPS = "gps"
        const val SUMBER_MANUAL = "manual"
        /** Izin lokasi ditolak: hanya negara, dari negara SIM / jaringan seluler HP (tanpa bertanya). */
        const val SUMBER_JARINGAN = "jaringan"
        const val LOGIN_GOOGLE = "google"
        const val LOGIN_EMAIL = "email"
        const val LOGIN_ANONIM = "anonim"
        val SUMBER_DOMISILI_VALUES = listOf(SUMBER_GPS, SUMBER_MANUAL, SUMBER_JARINGAN)
        val STATUS_LOGIN_VALUES = listOf(LOGIN_GOOGLE, LOGIN_EMAIL, LOGIN_ANONIM)

        /** Di bawah umur ini aplikasi tetap bisa dipakai, tetapi tidak ditawari ikut penelitian. */
        const val UMUR_MIN_PENELITIAN = 18
        /** Rentang isian umur yang diterima (sama dengan firestore.rules untuk peserta: 18..UMUR_MAKS). */
        const val UMUR_MIN = 5
        const val UMUR_MAKS = 120
        /** Panjang maksimal nama kab/kota / provinsi / negara (sama dengan firestore.rules). */
        const val NAMA_WILAYAH_MAKS = 100

        /** Umur yang diketik pengguna; null bila kosong / bukan angka / di luar [UMUR_MIN]..[UMUR_MAKS]. */
        fun parseUmur(teks: String?): Int? =
            teks?.trim()?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) && it.length <= 3 }
                ?.toInt()?.takeIf { it in UMUR_MIN..UMUR_MAKS }

        /**
         * Boleh ditawari ikut penelitian? Umur diketahui: minimal [UMUR_MIN_PENELITIAN]. Pengguna lama
         * yang baru punya rentang: "<15" tidak; rentang lain boleh ditawari, lalu umurnya ditanyakan
         * (kartu "Lengkapi profil") sebelum profilnya dikirim.
         */
        fun bolehIkutPenelitian(umur: Int?, rentangUmur: String?): Boolean =
            if (umur != null) umur >= UMUR_MIN_PENELITIAN else rentangUmur != "<15"

        /** Jenis akun dari penyedia Firebase Auth (providerId) dan status anonim. */
        fun statusLogin(anonim: Boolean, penyedia: Collection<String>): String? = when {
            "google.com" in penyedia -> LOGIN_GOOGLE
            "password" in penyedia -> LOGIN_EMAIL
            anonim -> LOGIN_ANONIM
            else -> null
        }
        const val STATUS_AKTIVITAS = "status_aktivitas"
        const val TANGGAL_MULAI = "tanggal_mulai"
        /**
         * Ibadah yang dicentang pengguna di onboarding ("biasa dilakukan"), sebagai snapshot
         * yang tidak ikut berubah saat habit ditambah/dihapus. null = tidak menjawab (dilewati
         * atau pengguna lama), [] = menjawab "belum ada yang rutin". Fakta awal, BUKAN label.
         */
        const val PILIHAN_AWAL = "pilihan_awal"
        /**
         * [BUILD_DEBUG] / [BUILD_RILIS] dari BuildConfig.DEBUG. Build debug memakai Firebase produksi saat
         * diuji; skrip ekspor membuang profil debug. Opsional (versi lama tidak mengirimnya).
         */
        const val JENIS_BUILD = "jenis_build"
        const val BUILD_DEBUG = "debug"
        const val BUILD_RILIS = "rilis"
        val JENIS_BUILD_VALUES = listOf(BUILD_DEBUG, BUILD_RILIS)
        fun jenisBuild(debug: Boolean): String = if (debug) BUILD_DEBUG else BUILD_RILIS

        /** Build.MANUFACTURER; untuk mengukur keandalan notifikasi per merek HP. Opsional. */
        const val MANUFAKTUR = "manufaktur"
        /**
         * Kode dari peneliti untuk responden yang direkrut langsung (opsional). Memisahkan
         * responden dari pengguna umum Play Store saat menarik data.
         */
        const val KODE_RESPONDEN = "kode_responden"
        /** Waktu server saat profil pertama dikirim setelah pengguna menyetujui penelitian. */
        const val DISETUJUI_PADA = "disetujui_pada"
        /**
         * Waktu server saat pengguna berhenti ikut penelitian (sakelar dimatikan / menolak).
         * Dihapus lagi bila ia kembali setuju. Data lama tidak dihapus; ekspor dataset
         * mengeluarkan dokumen yang memiliki field ini.
         */
        const val DITARIK_PADA = "ditarik_pada"
        /**
         * A2: berapa kali centang sholat wajib "dikerjakan" dibatalkan di HP ini. Indikator kualitas
         * data, BUKAN fitur model. Dihitung di HP, dikirim bersama profil (rules: int 0..100000).
         */
        const val JUMLAH_DIBATALKAN = "jumlah_dibatalkan"
        const val JUMLAH_DIBATALKAN_MAKS = 100_000
        /** 4-20 huruf/angka/tanda hubung; sama dengan firestore.rules. */
        val KODE_RESPONDEN_POLA = Regex("^[A-Za-z0-9-]{4,20}$")

        /**
         * Nilai [PILIHAN_AWAL] yang dikirim. null ("Lewati" = tidak menjawab) TETAP null dan []
         * ("Belum ada yang rutin") tetap []. Kode yang tidak dikenal dibuang; bila semuanya tidak
         * dikenal hasilnya null, bukan [] — jangan sampai jawaban berubah jadi "belum ada yang rutin".
         */
        fun normalisasiPilihanAwal(pilihan: Set<String>?): List<String>? {
            if (pilihan == null) return null
            if (pilihan.isEmpty()) return emptyList()
            return pilihan.filter { it in PILIHAN_AWAL_VALUES }.sorted().ifEmpty { null }
        }

        /**
         * Kode yang diketik pengguna. Kode dibagikan per kelompok (mis. PE-01-UNP), jadi semua
         * spasi dibuang dan huruf dibesarkan agar "pe-01-unp " dan "PE-01-UNP" tercatat sama.
         * Kosong = null; tidak cocok format = null. Sengaja TIDAK ada daftar kode yang diizinkan:
         * kelompok baru harus bisa ditambah tanpa rilis ulang.
         */
        fun normalisasiKodeResponden(teks: String?): String? =
            teks?.filterNot { it.isWhitespace() }?.uppercase(java.util.Locale.ROOT)
                ?.takeIf { it.isNotEmpty() && KODE_RESPONDEN_POLA.matches(it) }

        const val LAKI_LAKI = "laki_laki"
        const val PEREMPUAN = "perempuan"

        val RENTANG_UMUR_VALUES = listOf("<15", "15-18", "19-25", "26-35", ">35")
        val STATUS_AKTIVITAS_VALUES = listOf("pelajar", "mahasiswa", "pekerja", "lainnya")
        /** Nilai sah [PILIHAN_AWAL] (= nama_detail, unik lintas jenis; "iqro" untuk Iqro). */
        val PILIHAN_AWAL_VALUES = listOf(
            "dhuha", "tahajud", "witir", "rawatib",
            "senin_kamis", "ayyamul_bidh", "daud",
            "dzikir_bada_sholat", "dzikir_pagi", "dzikir_petang", "dzikir_sebelum_tidur",
            "istighfar", "sholawat", "tahlil", "asmaul_husna",
            "bacaan_harian", "hafalan", "iqro"
        )
    }

    object Log {
        const val USER_ID = "user_id"
        const val TANGGAL = "tanggal"
        const val JENIS_IBADAH = "jenis_ibadah"
        const val NAMA_DETAIL = "nama_detail"
        const val NAMA_DETAIL_ASLI = "nama_detail_asli"
        const val STATUS = "status"
        const val JUMLAH = "jumlah"
        const val JILID = "jilid"
        const val JAM_PENCATATAN = "jam_pencatatan"
        const val SUMBER_PENCATATAN = "sumber_pencatatan"
        /** Tilawah: jumlah ayat dalam rentang — ukuran halus untuk model. */
        const val JUMLAH_AYAT = "jumlah_ayat"
        /** Tilawah: juz tempat sesi dimulai. */
        const val JUZ = "juz"
        /** Zona waktu HP saat mencatat, mis. "+07:00"; per log karena pengguna bisa bepergian. */
        const val OFFSET_WAKTU = "offset_waktu"
        /** Menit jam_pencatatan dari adzan, dihitung di HP (sholat_wajib & dzikir). */
        const val SELISIH_MENIT_DARI_ADZAN = "selisih_menit_dari_adzan"
        /** Dzikir: "layar" (membaca di aplikasi, ada penghitung) | "centang" (di luar aplikasi). */
        const val MODE_PENCATATAN = "mode_pencatatan"
        /** Dzikir: bada_sholat | pagi | petang | sebelum_tidur | bebas. */
        const val WAKTU_DZIKIR = "waktu_dzikir"
        /** Dzikir: target hitungan yang dipilih pengguna; null bila tidak ada. */
        const val TARGET_HITUNGAN = "target_hitungan"
        /** Dzikir mode layar: lama membaca di layar (detik); null pada mode centang. */
        const val DURASI_DETIK = "durasi_detik"
        /**
         * A3: true bila selisih_menit_dari_adzan tidak bisa dihitung karena tidak ada jadwal sama
         * sekali (tanpa jadwal tersimpan dan tanpa lokasi untuk dihitung di HP). Opsional: field ini
         * hanya ada bila true (rules: boleh ada, tidak wajib).
         */
        const val JADWAL_TIDAK_TERSEDIA = "jadwal_tidak_tersedia"

        // ---- Paket 1 (opsional; hanya dikirim bila terisi, versi lama tidak mengirimnya) ----
        /** Sholat wajib dikerjakan: tepat_waktu / dicatat_terlambat / qadha. Lihat [KeteranganWaktu]. */
        const val KETERANGAN_WAKTU = "keterangan_waktu"
        /** Sholat wajib "tidak" (Tertinggal) atau dikerjakan secara qadha. Lihat [AlasanTertinggal]. */
        const val ALASAN_TERTINGGAL = "alasan_tertinggal"
        /** Sholat wajib dikerjakan: sendiri / berjamaah_rumah / berjamaah_masjid. Lihat [CaraSholat]. */
        const val CARA_SHOLAT = "cara_sholat"
        /** Dzikir dzikir_bada_sholat dari kartu sholat: waktu sholat yang diikutinya. */
        const val TERKAIT_SHOLAT = "terkait_sholat"
        /**
         * Paket 2 (opsional): penanda kasus batas Mode Cuti, aturannya diterapkan di skrip ekspor.
         * haid_di_tengah_waktu / suci_di_tengah_waktu; lihat ModeCutiPerJam.
         */
        const val KASUS_BATAS_CUTI = "kasus_batas_cuti"
        /** Opsional: jam masuk waktu (adzan) sholat yang udzur karena Mode Cuti (timestamp). */
        const val JAM_ADZAN = "jam_adzan"
    }

    /** Paket 2: `users/{uid}/periode_cuti/{id}`, id = "cuti-{mulaiMs}". */
    object PeriodeCuti {
        const val SUBCOLLECTION = "periode_cuti"
        const val MULAI = "mode_cuti_mulai"
        /** null selama masih berlangsung. */
        const val SELESAI = "mode_cuti_selesai"
        /** Zona waktu HP saat periode terakhir diubah, mis. "+07:00". */
        const val OFFSET_WAKTU = "offset_waktu"
        /** Opsional, hanya true: jam mulai / suci dibandingkan dengan jam bawaan aplikasi (A3). */
        const val JADWAL_TIDAK_TERSEDIA = "jadwal_tidak_tersedia"
    }

    object KeteranganWaktu {
        /** Dicentang di dalam waktunya. */
        const val TEPAT_WAKTU = "tepat_waktu"
        /** Dicentang setelah waktunya habis; pengguna: "tepat waktu, baru sempat mencatat". */
        const val DICATAT_TERLAMBAT = "dicatat_terlambat"
        /** Dicentang setelah waktunya habis; pengguna: "setelah waktunya habis (qadha)". */
        const val QADHA = "qadha"
    }

    object AlasanTertinggal {
        const val KETIDURAN = "ketiduran"
        const val SIBUK_BEKERJA_KULIAH = "sibuk_bekerja_kuliah"
        const val SAKIT = "sakit"
        const val PERJALANAN = "perjalanan"
        const val LAINNYA = "lainnya"
    }

    object CaraSholat {
        const val SENDIRI = "sendiri"
        const val BERJAMAAH_RUMAH = "berjamaah_rumah"
        const val BERJAMAAH_MASJID = "berjamaah_masjid"
    }

    val KETERANGAN_WAKTU = listOf(KeteranganWaktu.TEPAT_WAKTU, KeteranganWaktu.DICATAT_TERLAMBAT, KeteranganWaktu.QADHA)
    val ALASAN_TERTINGGAL = listOf(
        AlasanTertinggal.KETIDURAN, AlasanTertinggal.SIBUK_BEKERJA_KULIAH, AlasanTertinggal.SAKIT,
        AlasanTertinggal.PERJALANAN, AlasanTertinggal.LAINNYA
    )
    val CARA_SHOLAT = listOf(CaraSholat.SENDIRI, CaraSholat.BERJAMAAH_RUMAH, CaraSholat.BERJAMAAH_MASJID)
    /** Nilai terkait_sholat (Kamus): lima waktu; Sholat Jumat dicatat "dzuhur". */
    val TERKAIT_SHOLAT = listOf(Detail.SUBUH, Detail.DZUHUR, Detail.ASHAR, Detail.MAGHRIB, Detail.ISYA)

    object Jenis {
        const val SHOLAT_WAJIB = "sholat_wajib"
        const val SHOLAT_SUNNAH = "sholat_sunnah"
        /** Bukan sunnah dan bukan slot harian wajib; di UI boleh tetap dikelompokkan di sunnah. */
        const val QADHA_SHOLAT = "qadha_sholat"
        const val PUASA = "puasa"
        const val DZIKIR = "dzikir"
        const val TILAWAH = "tilawah"
        const val IQRO = "iqro"
    }

    object Detail {
        const val SUBUH = "subuh"
        const val DZUHUR = "dzuhur"
        /** Sholat Jumat (laki-laki, hari Jumat) mengisi slot tengah hari menggantikan Dzuhur. */
        const val JUMAT = "jumat"
        const val ASHAR = "ashar"
        const val MAGHRIB = "maghrib"
        const val ISYA = "isya"

        const val TAHAJUD = "tahajud"
        const val DHUHA = "dhuha"
        const val RAWATIB = "rawatib"
        const val WITIR = "witir"
        const val TARAWIH = "tarawih"
        const val TAUBAT = "taubat"
        const val ISTIKHARAH = "istikharah"

        const val SENIN_KAMIS = "senin_kamis"
        const val AYYAMUL_BIDH = "ayyamul_bidh"
        const val DAUD = "daud"
        const val SYAWAL = "syawal"
        const val RAMADAN = "ramadan"
        const val NAZAR = "nazar"

        /** Hanya untuk puasa (pengganti Ramadan). Qadha sholat memakai Jenis.QADHA_SHOLAT. */
        const val QADHA = "qadha"
        const val SUNNAH_LAINNYA = "sunnah_lainnya"

        /** Katalog dzikir (assets/dzikir_katalog.json). Slug = nama_detail di logs. */
        const val DZIKIR_BADA_SHOLAT = "dzikir_bada_sholat"
        const val DZIKIR_PAGI = "dzikir_pagi"
        const val DZIKIR_PETANG = "dzikir_petang"
        const val DZIKIR_SEBELUM_TIDUR = "dzikir_sebelum_tidur"
        const val ISTIGHFAR = "istighfar"
        const val SHOLAWAT = "sholawat"
        const val TAHLIL = "tahlil"
        const val ASMAUL_HUSNA = "asmaul_husna"
        /** Satu-satunya slug dzikir yang memakai nama_detail_asli (nama buatan pengguna). */
        const val DZIKIR_LAINNYA = "dzikir_lainnya"

        /** Jenis sesi tilawah. Penanda maju otomatis HANYA untuk bacaan_harian. */
        const val BACAAN_HARIAN = "bacaan_harian"
        const val HAFALAN = "hafalan"
        const val MURAJAAH = "murajaah"
    }

    object ModePencatatan {
        const val LAYAR = "layar"
        /**
         * Dzikir di luar aplikasi. Kolom `jumlah` & `durasi_detik` WAJIB null: kita tidak tahu
         * berapa kali dibaca, dan mengisinya dengan target = data palsu (tidak tahu != nol).
         */
        const val CENTANG = "centang"
    }

    object WaktuDzikir {
        const val BADA_SHOLAT = "bada_sholat"
        const val PAGI = "pagi"
        const val PETANG = "petang"
        const val SEBELUM_TIDUR = "sebelum_tidur"
        const val BEBAS = "bebas"
    }

    val MODE_PENCATATAN = setOf(ModePencatatan.LAYAR, ModePencatatan.CENTANG)
    val WAKTU_DZIKIR = setOf(
        WaktuDzikir.BADA_SHOLAT, WaktuDzikir.PAGI, WaktuDzikir.PETANG,
        WaktuDzikir.SEBELUM_TIDUR, WaktuDzikir.BEBAS
    )

    object Status {
        const val DIKERJAKAN = "dikerjakan"
        const val TIDAK = "tidak"
        const val UDZUR = "udzur"
    }

    object Sumber {
        /** Tombol "Sudah"/"Tertinggal" langsung di notifikasi pengingat. */
        const val DARI_NOTIFIKASI = "dari_notifikasi"
        /**
         * Pengguna mengetuk BADAN notifikasi pengingat, aplikasi terbuka, lalu ibadah yang
         * diingatkan itu dicatat (pencatatan pertama dalam sesi itu, maks. 30 menit).
         * Lihat util/NotifikasiSesi.
         */
        const val DARI_NOTIFIKASI_DIBUKA = "dari_notifikasi_dibuka"
        /** Pengguna membuka aplikasi sendiri lalu mencatat (Beranda, Statistik, dzikir/tilawah/Iqro). */
        const val BUKA_APLIKASI = "buka_aplikasi"
        /**
         * Hanya dari versi sebelum v1.2.0 (sebelum notifikasi bisa dibedakan). Tidak lagi
         * ditulis aplikasi; tetap sah di rules untuk baris lama. Pipeline membuang nilai ini.
         */
        const val TIDAK_DIKETAHUI = "tidak_diketahui"
        /**
         * Baris udzur yang ditulis otomatis dari Mode Cuti (bukan tindakan pengguna per ibadah).
         * Sebelum perbaikan A1-A4 baris udzur bersumber null; skrip ekspor mengisinya dengan nilai ini.
         */
        const val OTOMATIS_MODE_CUTI = "otomatis_mode_cuti"
        /**
         * Paket 2: jawaban pengguna atas pertanyaan Mode Cuti ("Sudah sempat sholat ...?" saat haid
         * mulai di tengah waktu, atau "sholat apa saja yang sudah dikerjakan" sejak suci). Sholat wajib.
         */
        const val KONFIRMASI_MODE_CUTI = "konfirmasi_mode_cuti"
    }

    /** nama_detail yang sah per jenis_ibadah; iqro & qadha_sholat tidak punya detail. */
    val DETAIL_PER_JENIS: Map<String, Set<String>> = mapOf(
        Jenis.SHOLAT_WAJIB to setOf(Detail.SUBUH, Detail.DZUHUR, Detail.JUMAT, Detail.ASHAR, Detail.MAGHRIB, Detail.ISYA),
        Jenis.SHOLAT_SUNNAH to setOf(
            Detail.TAHAJUD, Detail.DHUHA, Detail.RAWATIB, Detail.WITIR, Detail.TARAWIH,
            Detail.TAUBAT, Detail.ISTIKHARAH, Detail.SUNNAH_LAINNYA
        ),
        Jenis.PUASA to setOf(
            Detail.SENIN_KAMIS, Detail.AYYAMUL_BIDH, Detail.DAUD, Detail.SYAWAL, Detail.RAMADAN,
            Detail.QADHA, Detail.NAZAR, Detail.SUNNAH_LAINNYA
        ),
        Jenis.DZIKIR to setOf(
            Detail.DZIKIR_BADA_SHOLAT, Detail.DZIKIR_PAGI, Detail.DZIKIR_PETANG,
            Detail.DZIKIR_SEBELUM_TIDUR, Detail.ISTIGHFAR, Detail.SHOLAWAT, Detail.TAHLIL,
            Detail.ASMAUL_HUSNA, Detail.DZIKIR_LAINNYA
        ),
        Jenis.TILAWAH to setOf(Detail.BACAAN_HARIAN, Detail.HAFALAN, Detail.MURAJAAH)
    )

    /** Jenis yang mencatat selisih_menit_dari_adzan (selain itu wajib null). */
    val JENIS_DENGAN_SELISIH = setOf(Jenis.SHOLAT_WAJIB, Jenis.DZIKIR)

    /** Slot harian tetap: satu-satunya jenis yang boleh punya baris status "tidak". */
    val JENIS_BOLEH_TIDAK = setOf(Jenis.SHOLAT_WAJIB, Jenis.DZIKIR)

    /**
     * Jenis yang punya tombol "Tertinggal" (pengakuan pengguna, jam + sumber wajib): sholat wajib,
     * dan sejak v1.2.0 juga puasa serta habit sunnah buatan pengguna. Untuk jenis selain
     * [JENIS_BOLEH_TIDAK], "tidak" HANYA ada sebagai pengakuan, tidak pernah hasil penyimpulan.
     */
    val JENIS_BOLEH_TERTINGGAL = setOf(Jenis.SHOLAT_WAJIB, Jenis.SHOLAT_SUNNAH, Jenis.QADHA_SHOLAT, Jenis.PUASA)

    /**
     * Ibadah yang gugur saat Mode Cuti: satu-satunya jenis yang boleh berstatus "udzur".
     *
     * MENUNGGU VALIDASI PAKAR: cakupan ini keputusan fiqih, bukan teknis. Tilawah saat
     * haid masih khilafiyah; posisi netral sementara = tilawah (juga dzikir & sunnah)
     * tidak dibuatkan baris apa pun selama Mode Cuti. Ubah bersama `validStatus` di
     * firestore.rules setelah divalidasi.
     */
    val JENIS_BOLEH_UDZUR = setOf(Jenis.SHOLAT_WAJIB, Jenis.PUASA)

    /**
     * Jenis yang boleh punya beberapa baris per hari (satu per sesi/habit), sehingga
     * jam_pencatatan tiap sesi tetap utuh. Total harian dihitung di pipeline analisis.
     */
    val JENIS_MULTI_BARIS = setOf(Jenis.TILAWAH, Jenis.QADHA_SHOLAT)

    /** Batas nilai yang diterima rules. UI hanya boleh menawarkan nilai di rentang ini. */
    val TILAWAH_HALAMAN = 1..604
    val TILAWAH_AYAT = 1..6236
    val JUZ = 1..30
    val SELISIH_MENIT = -1440..1440
    /** Dzikir: batas target hitungan, jumlah hitungan (mode layar), dan durasi layar (detik). */
    val TARGET_HITUNGAN = 1..100_000
    val DZIKIR_HITUNGAN = 1..100_000
    val DURASI_DETIK = 1..86_400
    /** Target harian bacaan_harian (halaman). Rules menerima 1..604; UI menawarkan pilihan kecil. */
    val TARGET_HALAMAN = 1..604
    /** Mencakup Iqro, Qiroati, Tilawati, UMMI, An-Nahdliyah. */
    val IQRO_JILID = 1..10
    val IQRO_HALAMAN = 1..100

    private val ID_LOKAL_REGEX = Regex("[A-Za-z0-9-]{1,64}")
    private val ID_HABIT_REGEX = Regex("[A-Za-z0-9-]{1,64}")
    /** Dzikir: `{idHabit}_{sesiMs}`; sesiMs = epoch milidetik (13 digit) saat sesi dibuat. */
    private val ID_SESI_DZIKIR_REGEX = Regex("[A-Za-z0-9-]{1,64}_[0-9]{13}")

    /**
     * Jendela anti-dobel-ketuk: pencatatan dzikir slug + habit yang sama dalam rentang ini
     * dianggap SATU sesi (ID sama), supaya ketukan ganda tidak menjadi dua baris palsu.
     */
    const val DZIKIR_JENDELA_SESI_MS = 60_000L

    /** id lokal sesi dzikir: deterministik per sesi, bukan per hari. */
    fun dzikirLocalId(idHabit: String, sesiMs: Long): String {
        require(ID_HABIT_REGEX.matches(idHabit)) { "idHabit tidak sah: $idHabit" }
        require(sesiMs in 1_000_000_000_000L..9_999_999_999_999L) { "sesiMs harus 13 digit: $sesiMs" }
        return "${idHabit}_$sesiMs"
    }

    /**
     * ID dokumen log deterministik; bentuknya diwajibkan rules per jenis:
     * - slot tetap:      `{uid}_{tanggal}_{jenis}_{detail}`
     * - iqro:            `{uid}_{tanggal}_iqro`
     * - sunnah_lainnya:  `{uid}_{tanggal}_{jenis}_sunnah_lainnya_{localId}`
     * - dzikir (semua):  `{uid}_{tanggal}_dzikir_{slug}_{idHabit}_{sesiMs}` (satu baris per sesi)
     * - tilawah:         `{uid}_{tanggal}_tilawah_{jenisSesi}_{localId}` (localId = id sesi baca)
     * - qadha_sholat:    `{uid}_{tanggal}_qadha_sholat_{localId}` (localId = id habit)
     * Sync ulang dari antrean offline menimpa dokumen yang sama, bukan menggandakan.
     */
    fun logId(uid: String, tanggal: String, jenis: String, detail: String?, localId: String? = null): String =
        logId(uid, slotKey(tanggal, jenis, detail, localId))

    /** ID dokumen Firestore dari slotKey lokal; uid baru diketahui saat upload. */
    fun logId(uid: String, slotKey: String): String = "${uid}_$slotKey"

    /** Apakah slot ini butuh id lokal (multi-baris per hari atau sunnah buatan pengguna). */
    fun butuhIdLokal(jenis: String, detail: String?): Boolean =
        jenis in JENIS_MULTI_BARIS || jenis == Jenis.DZIKIR || detail == Detail.SUNNAH_LAINNYA

    /**
     * Bagian ID log tanpa uid: `{tanggal}_{jenis}[_{detail}][_{localId}]`.
     * Dipakai sebagai primary key tabel lokal `research_logs`.
     */
    fun slotKey(tanggal: String, jenis: String, detail: String?, localId: String? = null): String {
        if (jenis == Jenis.DZIKIR) {
            require(localId != null && ID_SESI_DZIKIR_REGEX.matches(localId)) {
                "Dzikir butuh localId {idHabit}_{sesiMs 13 digit}: $localId"
            }
        } else if (butuhIdLokal(jenis, detail)) {
            require(localId != null && ID_LOKAL_REGEX.matches(localId)) {
                "localId wajib (huruf, angka, '-', maks 64) untuk $jenis/$detail"
            }
        } else {
            require(localId == null) { "Slot $jenis/$detail hanya satu baris per hari" }
        }
        return listOfNotNull(tanggal, jenis, detail, localId).joinToString("_")
    }
}

/** Hasil pemetaan habit aplikasi ke kolom jenis_ibadah / nama_detail. */
data class IbadahSlot(
    val jenisIbadah: String,
    val namaDetail: String?,
    val namaDetailAsli: String?
)

object ResearchMapping {
    private val FARDHU_BY_NAME = mapOf(
        "sholat subuh" to ResearchSchema.Detail.SUBUH,
        "sholat dzuhur" to ResearchSchema.Detail.DZUHUR,
        // Pengganti Dzuhur di hari Jumat (laki-laki): slot tengah hari yang sama, detail sendiri.
        "sholat jumat" to ResearchSchema.Detail.JUMAT,
        "sholat ashar" to ResearchSchema.Detail.ASHAR,
        "sholat maghrib" to ResearchSchema.Detail.MAGHRIB,
        "sholat isya" to ResearchSchema.Detail.ISYA
    )

    // Kunci = nama preset di AddHabitViewModel (tanpa awalan "sholat"/"puasa").
    private val SHOLAT_SUNNAH_BY_NAME = mapOf(
        "tahajud" to ResearchSchema.Detail.TAHAJUD,
        "dhuha" to ResearchSchema.Detail.DHUHA,
        "rawatib" to ResearchSchema.Detail.RAWATIB,
        "witir" to ResearchSchema.Detail.WITIR,
        "tarawih" to ResearchSchema.Detail.TARAWIH,
        "taubat" to ResearchSchema.Detail.TAUBAT,
        "istikharah" to ResearchSchema.Detail.ISTIKHARAH
    )

    private val PUASA_BY_NAME = mapOf(
        "senin kamis" to ResearchSchema.Detail.SENIN_KAMIS,
        "ayyamul bidh" to ResearchSchema.Detail.AYYAMUL_BIDH,
        "daud" to ResearchSchema.Detail.DAUD,
        "syawal" to ResearchSchema.Detail.SYAWAL,
        "ramadan" to ResearchSchema.Detail.RAMADAN,
        "pengganti ramadan" to ResearchSchema.Detail.QADHA,
        "nazar" to ResearchSchema.Detail.NAZAR
    )

    /**
     * Habit bawaan (tabel `habits`): kategori "Sholat Fardhu", "Sholat Tarawih", "Puasa Wajib".
     * Dipetakan lewat nama, bukan lewat `default_{id}` karena id autoincrement berbeda per HP.
     */
    fun fromDefaultHabit(name: String, category: String): IbadahSlot? {
        val key = normalize(name)
        return when (category) {
            "Sholat Fardhu" -> FARDHU_BY_NAME[key]?.let {
                IbadahSlot(ResearchSchema.Jenis.SHOLAT_WAJIB, it, name)
            }
            "Sholat Tarawih" -> IbadahSlot(ResearchSchema.Jenis.SHOLAT_SUNNAH, ResearchSchema.Detail.TARAWIH, name)
            "Puasa Wajib" -> IbadahSlot(ResearchSchema.Jenis.PUASA, ResearchSchema.Detail.RAMADAN, name)
            else -> null
        }
    }

    /**
     * Habit sunnah (tabel `user_habits`): kategori enum "SHOLAT" / "PUASA".
     * Nama yang tidak dikenali (buatan pengguna) jatuh ke `sunnah_lainnya`.
     */
    fun fromSunnahHabit(name: String, category: String): IbadahSlot? {
        val key = normalize(name)
        return when {
            // Preset "Qadha" ada di kategori sunnah UI, tapi datanya jenis tersendiri.
            category == "SHOLAT" && key.removePrefix("sholat ") == "qadha" ->
                IbadahSlot(ResearchSchema.Jenis.QADHA_SHOLAT, null, name)
            category == "SHOLAT" -> IbadahSlot(
                ResearchSchema.Jenis.SHOLAT_SUNNAH,
                SHOLAT_SUNNAH_BY_NAME[key.removePrefix("sholat ")] ?: ResearchSchema.Detail.SUNNAH_LAINNYA,
                name
            )
            category == "PUASA" -> IbadahSlot(
                ResearchSchema.Jenis.PUASA,
                PUASA_BY_NAME[key.removePrefix("puasa ")] ?: ResearchSchema.Detail.SUNNAH_LAINNYA,
                name
            )
            else -> null
        }
    }

    private fun normalize(name: String): String =
        name.trim().lowercase().replace(Regex("[\\s_-]+"), " ")
}
