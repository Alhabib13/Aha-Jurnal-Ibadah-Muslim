package com.islami.Aha.data.repository

import android.content.SharedPreferences
import com.islami.Aha.BuildConfig
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.islami.Aha.data.research.ResearchSchema
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Inject
import javax.inject.Singleton

sealed class AuthResult {
    data class Success(val user: FirebaseUser, val isProfileIncomplete: Boolean = false) : AuthResult()
    data class Error(val message: String) : AuthResult()
    /**
     * Tamu (akun anonim) mencoba masuk ke akun yang SUDAH ADA: UID akan berganti dan data tamu
     * hilang dari HP. Belum ada yang diubah; UI harus menampilkan peringatan dan meminta
     * penegasan, lalu memanggil ulang dengan izinkanPindahAkun = true (README, keputusan 2).
     */
    object PerluKonfirmasiPindahAkun : AuthResult()
}

class ReAuthRequiredException : Exception("Re-authentication required")

@Singleton
class AuthRepository @Inject constructor(
    private val firebaseAuth: FirebaseAuth,
    private val sharedPreferences: SharedPreferences
) {

    private val repoScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)

    companion object {
        private const val KEY_IS_LOGGED_IN = "is_logged_in"
        private const val KEY_USER_NAME = "user_name"
        private const val KEY_USER_EMAIL = "user_email"
        private const val KEY_USER_AVATAR_URI = "user_avatar_uri"
        const val KEY_LAST_ACTIVE_USER_UID = "last_active_user_uid"
        const val KEY_LAST_USERNAME_CHANGED = "last_username_changed_at"
        // Firebase menolak user.delete() bila login terakhir > 5 menit. Batas aplikasi harus
        // di bawah itu: kalau tidak, data cloud sudah terhapus dulu baru delete ditolak, lalu
        // harus dipulihkan (users/{uid} tidak bisa dipulihkan dengan tanggal_mulai aslinya).
        private const val RECENT_LOGIN_MAX_AGE_MS = 4 * 60 * 1000L
        const val MAX_AVATAR_BASE64_LENGTH = 900_000
        /** Pernah login dengan akun sungguhan di HP ini (bukan anonim). */
        const val KEY_PERNAH_LOGIN = "pernah_login_akun"
        /** Prefiks kunci yang dulu hanya ditulis untuk akun sungguhan (sebelum Anonymous Auth ada). */
        private val JEJAK_LOGIN_LAMA = listOf("research_logs_restored_", "research_profil_terkirim_")
        private const val BATAS_ANONIM_MS = 15_000L
        /** Akun anonim yang datanya sudah terhapus tetapi akun Firebase-nya ditolak dihapus dari HP. */
        const val KOLEKSI_PERMINTAAN_HAPUS = "permintaan_hapus"
        /** meta/profile awal akun anonim sudah diterima server, per UID. */
        private const val KEY_PROFIL_AWAL_PREFIX = "meta_profile_awal_terkirim_"
    }

    private data class CloudSunnahBackup(
        val id: String,
        val data: Map<String, Any>
    )

    private data class CloudDeleteBackup(
        val sunnahHabits: List<CloudSunnahBackup>,
        val completionRecords: List<CloudSunnahBackup>,
        val profileData: Map<String, Any>?,
        /** Log penelitian; nilai null DISIMPAN karena rules mewajibkan semua kunci ada. */
        val researchLogs: List<Pair<String, Map<String, Any?>>> = emptyList(),
        /** Penanda/target tilawah & habit dzikir: path relatif "penanda/{jenis}", "target/tilawah", "dzikir_habits/{id}". */
        val tilawahState: List<Pair<String, Map<String, Any>>> = emptyList()
    )

    val currentUser: FirebaseUser? get() = firebaseAuth.currentUser

    /** Masuk dengan akun sungguhan (Google/email). Tamu anonim BUKAN "login" untuk UI. */
    val isLoggedIn: Boolean get() = firebaseAuth.currentUser?.let { !it.isAnonymous } ?: false

    /** Sedang memakai akun anonim (tamu yang datanya ikut tercatat dengan UID anonim). */
    val isAnonim: Boolean get() = firebaseAuth.currentUser?.isAnonymous == true

    /**
     * Pernah login akun sungguhan di HP ini. Termasuk instalasi lama (sebelum v1.2.0) yang
     * meninggalkan jejak kunci per akun: mereka tidak boleh dibuatkan akun anonim.
     */
    fun pernahLogin(): Boolean =
        sharedPreferences.getBoolean(KEY_PERNAH_LOGIN, false) ||
            sharedPreferences.getBoolean(KEY_IS_LOGGED_IN, false) ||
            sharedPreferences.all.keys.any { k -> JEJAK_LOGIN_LAMA.any { k.startsWith(it) } }

    /**
     * Saat aplikasi dibuka: tamu yang BELUM PERNAH login di HP ini masuk anonim, supaya
     * catatannya (bila setuju penelitian) bisa terkirim dengan UID tetap. Setelah logout tidak
     * dibuatkan akun anonim baru (README, keputusan 3: satu orang dua UID mencemari dataset).
     * Gagal (offline, penyedia Anonymous belum diaktifkan) = diam, dicoba lagi saat dibuka lagi.
     * @return true bila akun anonim baru dibuat.
     */
    suspend fun masukAnonimBilaPerlu(): Boolean {
        if (firebaseAuth.currentUser != null || pernahLogin()) return false
        return runCatching {
            kotlinx.coroutines.withTimeout(BATAS_ANONIM_MS) { firebaseAuth.signInAnonymously().await() }
        }.onFailure { e ->
            // Penyedia belum diaktifkan = keadaan yang diketahui, bukan crash.
            if ((e as? FirebaseAuthException)?.errorCode != "ERROR_OPERATION_NOT_ALLOWED") {
                com.islami.Aha.util.logCrashlyticsSafe(e)
            }
        }.getOrNull()?.user?.let { user ->
            sharedPreferences.edit().putString(KEY_LAST_ACTIVE_USER_UID, user.uid).apply()
            true
        } ?: false
    }
    private val firestore: FirebaseFirestore? by lazy {
        runCatching { FirebaseFirestore.getInstance() }.getOrNull()
    }

    /**
     * Login email ke akun yang sudah ada. Untuk tamu anonim ini selalu berarti pindah UID, jadi
     * tanpa [izinkanPindahAkun] tidak ada yang dicoba dan hasilnya [AuthResult.PerluKonfirmasiPindahAkun].
     */
    suspend fun login(email: String, password: String, izinkanPindahAkun: Boolean = false): AuthResult {
        if (isAnonim && !izinkanPindahAkun) return AuthResult.PerluKonfirmasiPindahAkun
        return try {
            val result = firebaseAuth.signInWithEmailAndPassword(email, password).await()
            val user = result.user ?: return AuthResult.Error("Login gagal")
            syncToPreferences(user)
            repoScope.launch {
                runCatching { syncProfileFromCloud(user.uid) }
                    .onFailure { com.islami.Aha.util.logCrashlyticsSafe(it) }
            }
            AuthResult.Success(user)
        } catch (e: Exception) {
            AuthResult.Error(mapFirebaseError(e))
        }
    }

    /**
     * Daftar akun email. Tamu anonim: akun anonimnya DITAUTKAN (linkWithCredential), UID dan
     * seluruh riwayatnya tetap (README, keputusan 1).
     */
    suspend fun register(name: String, email: String, password: String): AuthResult {
        return try {
            val anonim = firebaseAuth.currentUser?.takeIf { it.isAnonymous }
            val result = if (anonim != null) {
                anonim.linkWithCredential(EmailAuthProvider.getCredential(email, password)).await()
            } else {
                firebaseAuth.createUserWithEmailAndPassword(email, password).await()
            }
            val user = result.user ?: return AuthResult.Error("Registrasi gagal")

            val profileUpdates = UserProfileChangeRequest.Builder()
                .setDisplayName(name)
                .build()
            user.updateProfile(profileUpdates).await()

            syncToPreferences(user.apply { /* displayName updated */ }, name)
            repoScope.launch {
                runCatching { upsertProfileBasics(user.uid, name, email) }
                    .onFailure { com.islami.Aha.util.logCrashlyticsSafe(it) }
            }
            AuthResult.Success(user)
        } catch (e: Exception) {
            AuthResult.Error(mapFirebaseError(e))
        }
    }

    /**
     * Login/daftar Google. Tamu anonim: akun Google DITAUTKAN ke UID anonim (linkWithCredential),
     * jadi riwayatnya tetap. Bila akun Google itu sudah terdaftar di Aha, penautan mustahil:
     * tanpa [izinkanPindahAkun] hasilnya [AuthResult.PerluKonfirmasiPindahAkun] (belum ada yang
     * berubah); dengan izin, masuk ke akun lama itu.
     */
    suspend fun loginWithGoogleIdToken(idToken: String, izinkanPindahAkun: Boolean = false): AuthResult {
        return try {
            val credential = GoogleAuthProvider.getCredential(idToken, null)
            val anonim = firebaseAuth.currentUser?.takeIf { it.isAnonymous }
            val result = if (anonim != null && !izinkanPindahAkun) {
                try {
                    anonim.linkWithCredential(credential).await()
                } catch (e: com.google.firebase.auth.FirebaseAuthUserCollisionException) {
                    return AuthResult.PerluKonfirmasiPindahAkun
                }
            } else {
                firebaseAuth.signInWithCredential(credential).await()
            }
            val user = result.user ?: return AuthResult.Error("Login gagal")
            // Setelah penautan, nama/foto Google belum tentu terisi di profil akun.
            if (user.displayName.isNullOrBlank()) {
                val google = user.providerData.firstOrNull { it.providerId == GoogleAuthProvider.PROVIDER_ID }
                val nama = google?.displayName
                if (!nama.isNullOrBlank()) {
                    runCatching {
                        user.updateProfile(
                            UserProfileChangeRequest.Builder().setDisplayName(nama).setPhotoUri(google.photoUrl).build()
                        ).await()
                    }
                }
            }
            syncToPreferences(user)
            repoScope.launch {
                runCatching {
                    upsertProfileBasics(
                        uid = user.uid,
                        name = user.displayName ?: user.email?.substringBefore("@") ?: "Pengguna",
                        email = user.email ?: ""
                    )
                    syncProfileFromCloud(user.uid)
                }.onFailure { com.islami.Aha.util.logCrashlyticsSafe(it) }
            }
            AuthResult.Success(user, isProfileIncomplete = false)
        } catch (e: Exception) {
            AuthResult.Error(mapFirebaseError(e))
        }
    }

    suspend fun updateAvatar(base64Image: String): Result<Unit> {
        val user = firebaseAuth.currentUser ?: return Result.failure(
            IllegalStateException("User tidak login")
        )
        if (base64Image.isBlank()) {
            return Result.failure(IllegalStateException("Foto profil tidak valid"))
        }

        return runCatching {
            firestore
                ?.collection("users")
                ?.document(user.uid)
                ?.collection("meta")
                ?.document("profile")
                ?.set(
                    mapOf(
                        "avatarBase64" to base64Image,
                        "updatedAt" to FieldValue.serverTimestamp()
                    ),
                    SetOptions.merge()
                )
                ?.await()

            sharedPreferences.edit().putString(KEY_USER_AVATAR_URI, base64Image).apply()
            Unit
        }.onFailure { error ->
            com.islami.Aha.util.logCrashlyticsSafe(error)
        }
    }

    suspend fun clearAvatar(): Result<Unit> {
        val user = firebaseAuth.currentUser ?: return Result.failure(
            IllegalStateException("User tidak login")
        )

        return runCatching {
            firestore
                ?.collection("users")
                ?.document(user.uid)
                ?.collection("meta")
                ?.document("profile")
                ?.set(
                    mapOf(
                        "avatarBase64" to FieldValue.delete(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    ),
                    SetOptions.merge()
                )
                ?.await()

            sharedPreferences.edit().remove(KEY_USER_AVATAR_URI).apply()
            Unit
        }.onFailure { error ->
            com.islami.Aha.util.logCrashlyticsSafe(error)
        }
    }

    suspend fun updateDisplayName(newName: String): Result<Unit> {
        val user = firebaseAuth.currentUser ?: return Result.failure(
            IllegalStateException("User tidak login")
        )
        val trimmed = newName.trim()
        if (trimmed.isBlank()) return Result.failure(IllegalStateException("Nama tidak boleh kosong"))

        return runCatching {
            val changedAtMs = System.currentTimeMillis()

            // Simpan ke Firestore supaya persistent lintas device/login
            firestore
                ?.collection("users")
                ?.document(user.uid)
                ?.collection("meta")
                ?.document("profile")
                ?.set(
                    mapOf(
                        "name" to trimmed,
                        "lastUsernameChangedAt" to changedAtMs,
                        "updatedAt" to FieldValue.serverTimestamp()
                    ),
                    SetOptions.merge()
                )
                ?.await()

            // Update Firebase Auth displayName supaya konsisten
            val profileUpdates = UserProfileChangeRequest.Builder()
                .setDisplayName(trimmed)
                .build()
            user.updateProfile(profileUpdates).await()

            // Update lokal agar UI langsung berubah tanpa perlu sync
            sharedPreferences.edit()
                .putString(KEY_USER_NAME, trimmed)
                .putLong(KEY_LAST_USERNAME_CHANGED, changedAtMs)
                .apply()
            Unit
        }.onFailure { error ->
            com.islami.Aha.util.logCrashlyticsSafe(error)
        }
    }

    suspend fun syncUserPreferences(gender: String, isHaidhMode: Boolean, haidhDates: List<String>): Result<Unit> {
        val user = firebaseAuth.currentUser ?: return Result.success(Unit)
        return runCatching {
            firestore?.collection("users")?.document(user.uid)
                ?.collection("meta")?.document("profile")
                ?.set(
                    buildMap {
                        // Profil ibadah permanen: "belum diatur" tidak pernah dikirim, supaya tidak
                        // menimpa nilai di server (rules juga menolak perubahan setelah terisi).
                        if (gender != com.islami.Aha.util.GenderProfile.UNSPECIFIED.name) put("genderProfile", gender)
                        put("isHaidhMode", isHaidhMode)
                        put("haidhDates", haidhDates)
                        com.islami.Aha.util.UserPreferencesManager.ageRange.value?.let { age ->
                            put("rentangUsia", age.code)
                            put("izinWali", com.islami.Aha.util.UserPreferencesManager.guardianOk.value)
                        }
                        put("updatedAt", FieldValue.serverTimestamp())
                    },
                    SetOptions.merge()
                )?.await()
            Unit
        }.onFailure { error ->
            com.islami.Aha.util.logCrashlyticsSafe(error)
        }
    }

    /**
     * Akun anonim: kirim `users/{uid}/meta/profile` SEKALI setelah onboarding selesai, tanpa
     * menunggu perubahan Mode Cuti atau jenis kelamin. Begitu `rentangUsia` tersimpan di server,
     * aturan Firestore ikut mengunci jenis kelamin sejak awal. Ditandai per UID hanya bila server
     * menerima; gagal/offline = dicoba lagi saat aplikasi dibuka berikutnya.
     * Akun sungguhan tidak lewat sini (sinkron saat login sudah mendorong profilnya).
     */
    suspend fun kirimProfilAwalBilaPerlu(): Boolean {
        val user = firebaseAuth.currentUser ?: return false
        if (!user.isAnonymous) return false
        if (!com.islami.Aha.util.UserPreferencesManager.hasSeenOnboarding.value) return false
        val kunci = KEY_PROFIL_AWAL_PREFIX + user.uid
        if (sharedPreferences.getBoolean(kunci, false)) return false
        val terkirim = kotlinx.coroutines.withTimeoutOrNull(BATAS_ANONIM_MS) {
            syncUserPreferences(
                gender = com.islami.Aha.util.UserPreferencesManager.gender.value.name,
                isHaidhMode = com.islami.Aha.util.UserPreferencesManager.isHaidhMode.value,
                haidhDates = com.islami.Aha.util.UserPreferencesManager.getHaidhDates().toList()
            ).isSuccess
        } == true
        if (terkirim) {
            sharedPreferences.edit().putBoolean(kunci, true).apply()
            com.islami.Aha.util.UserPreferencesManager.genderTerkirim()
        }
        return terkirim
    }

    /**
     * Pengunduran diri penuh untuk akun ANONIM (syarat persetujuan penelitian: responden berhak
     * mundur sepenuhnya). Menghapus di server, lewat jalur yang sama dengan hapus akun biasa:
     * users/{uid}, semua logs miliknya, meta/profile, meta/notifikasi (token FCM), jadwal_pengingat,
     * sunnah_habits, habit_completions, dzikir_habits, penanda, target; lalu akun Firebase-nya.
     *
     * Tidak ada pemulihan bila gagal di tengah: yang sudah terhapus tetap terhapus (berbeda dengan
     * hapus akun biasa), karena tujuannya mundur, bukan berganti akun. Bila penghapusan data gagal
     * (mis. offline), tidak ada yang dihapus dan hasilnya galat.
     *
     * Firebase dapat menolak menghapus akun yang login terakhirnya sudah lama, dan akun anonim
     * tidak bisa login ulang. Dalam hal itu seluruh data sudah terhapus, permintaan penghapusan
     * akun dicatat di [KOLEKSI_PERMINTAAN_HAPUS]/{uid} untuk diproses peneliti, lalu keluar.
     * Setelahnya HP ini tidak dibuatkan akun anonim baru.
     *
     * @return true bila akun Firebase ikut terhapus; false bila menunggu diproses peneliti.
     */
    suspend fun hapusAkunAnonim(): Result<Boolean> {
        val user = firebaseAuth.currentUser ?: return Result.failure(IllegalStateException("Tidak ada akun di HP ini"))
        if (!user.isAnonymous) return Result.failure(IllegalStateException("Bukan akun anonim"))
        val uid = user.uid
        return runCatching {
            deleteCloudDataWithBackup(uid)
            val akunTerhapus = runCatching { user.delete().await() }.isSuccess
            if (!akunTerhapus) {
                runCatching {
                    firestore?.collection(KOLEKSI_PERMINTAAN_HAPUS)?.document(uid)
                        ?.set(mapOf("diminta_pada" to FieldValue.serverTimestamp()))?.await()
                }.onFailure { com.islami.Aha.util.logCrashlyticsSafe(it) }
                firebaseAuth.signOut()
            }
            runCatching { com.google.firebase.messaging.FirebaseMessaging.getInstance().deleteToken().await() }
            clearSession()
            // Responden yang mundur tidak dibuatkan akun anonim baru di HP ini.
            sharedPreferences.edit().putBoolean(KEY_PERNAH_LOGIN, true).apply()
            akunTerhapus
        }.onFailure { com.islami.Aha.util.logCrashlyticsSafe(it) }
    }

    suspend fun fetchUserPreferences(): Result<Map<String, Any>?> {
        val user = firebaseAuth.currentUser ?: return Result.failure(IllegalStateException("User tidak login"))
        return runCatching {
            val doc = firestore?.collection("users")?.document(user.uid)
                ?.collection("meta")?.document("profile")
                ?.get()?.await()
            doc?.data
        }
    }

    suspend fun sendPasswordReset(email: String): Result<Unit> {
        return runCatching {
            firebaseAuth.sendPasswordResetEmail(email).await()
            Unit
        }.recoverCatching { error ->
            throw IllegalStateException(mapFirebaseError(error as? Exception ?: Exception(error)))
        }.onFailure { error ->
            com.islami.Aha.util.logCrashlyticsSafe(error)
        }
    }

    suspend fun reloadAndGetEmailVerificationStatus(): Result<Boolean> {
        val user = firebaseAuth.currentUser ?: return Result.failure(
            IllegalStateException("User tidak login")
        )
        return runCatching {
            user.reload().await()
            user.isEmailVerified
        }.recoverCatching { error ->
            throw IllegalStateException(mapFirebaseError(error as? Exception ?: Exception(error)))
        }.onFailure { error ->
            com.islami.Aha.util.logCrashlyticsSafe(error)
        }
    }

    suspend fun sendEmailVerificationToCurrentUser(): Result<Unit> {
        val user = firebaseAuth.currentUser ?: return Result.failure(
            IllegalStateException("User tidak login")
        )
        return runCatching {
            user.sendEmailVerification().await()
            Unit
        }.recoverCatching { error ->
            throw IllegalStateException(mapFirebaseError(error as? Exception ?: Exception(error)))
        }.onFailure { error ->
            com.islami.Aha.util.logCrashlyticsSafe(error)
        }
    }

    suspend fun changePassword(
        currentPassword: String,
        newPassword: String,
        sendSecurityEmail: Boolean = true
    ): Result<Unit> {
        val user = firebaseAuth.currentUser ?: return Result.failure(
            IllegalStateException("User tidak login")
        )
        val email = user.email ?: return Result.failure(
            IllegalStateException("Email tidak ditemukan")
        )

        return runCatching {
            val credential = EmailAuthProvider.getCredential(email, currentPassword)
            user.reauthenticate(credential).await()
            user.updatePassword(newPassword).await()

            if (sendSecurityEmail) {
                runCatching {
                    firebaseAuth.sendPasswordResetEmail(email).await()
                }.onFailure { error ->
                    com.islami.Aha.util.logCrashlyticsSafe(error)
                    throw IllegalStateException("Password berhasil diubah, tapi email konfirmasi gagal dikirim")
                }
            }
            Unit
        }.recoverCatching { error ->
            if (error is IllegalStateException && !error.message.isNullOrBlank()) {
                throw error
            }
            throw IllegalStateException(mapFirebaseError(error as? Exception ?: Exception(error)))
        }.onFailure { error ->
            com.islami.Aha.util.logCrashlyticsSafe(error)
        }
    }

    suspend fun deleteAccount(): Result<Unit> {
        val user = firebaseAuth.currentUser ?: return Result.failure(
            IllegalStateException("User tidak login")
        )
        return runCatching {
            // Refresh token terlebih dahulu untuk memastikan token tidak kadaluarsa (expired)
            // Ini mencegah kegagalan hapus data atau crash karena Firebase Auth Token Expired
            user.getIdToken(true).await()
            
            ensureRecentLoginForDelete(user)
            deleteAccountSafely(user)
        }.recoverCatching { error ->
            if (error is FirebaseAuthRecentLoginRequiredException || error is ReAuthRequiredException) {
                throw ReAuthRequiredException()
            }
            throw error
        }.onFailure { error ->
            if (error !is ReAuthRequiredException) {
                com.islami.Aha.util.logCrashlyticsSafe(error)
            }
        }
    }

    /**
     * Akun masuk lewat Google tanpa kata sandi Aha: tidak ada "ubah kata sandi", dan login ulang
     * sebelum hapus akun dilakukan dengan memilih akun Google lagi.
     */
    val isGoogleOnlyUser: Boolean
        get() {
            val providers = firebaseAuth.currentUser?.providerData?.map { it.providerId }.orEmpty()
            return GoogleAuthProvider.PROVIDER_ID in providers && EmailAuthProvider.PROVIDER_ID !in providers
        }

    /** Login ulang dengan token Google yang baru dipilih, lalu hapus akun. */
    suspend fun reAuthenticateWithGoogleAndDelete(idToken: String): Result<Unit> {
        val user = firebaseAuth.currentUser ?: return Result.failure(
            IllegalStateException("User tidak login")
        )
        return runCatching {
            user.reauthenticate(GoogleAuthProvider.getCredential(idToken, null)).await()
            deleteAccountSafely(user)
        }.onFailure { error ->
            com.islami.Aha.util.logCrashlyticsSafe(error)
        }
    }

    suspend fun reAuthenticateAndDelete(password: String): Result<Unit> {
        val user = firebaseAuth.currentUser ?: return Result.failure(
            IllegalStateException("User tidak login")
        )
        val email = user.email ?: return Result.failure(
            IllegalStateException("Email tidak ditemukan")
        )
        return runCatching {
            val credential = EmailAuthProvider.getCredential(email, password)
            user.reauthenticate(credential).await()
            deleteAccountSafely(user)
        }.onFailure { error ->
            com.islami.Aha.util.logCrashlyticsSafe(error)
        }
    }

    private suspend fun ensureRecentLoginForDelete(user: FirebaseUser) {
        user.reload().await()
        val lastSignInAt = user.metadata?.lastSignInTimestamp ?: 0L
        if (lastSignInAt <= 0L) return
        if (System.currentTimeMillis() - lastSignInAt > RECENT_LOGIN_MAX_AGE_MS) {
            throw ReAuthRequiredException()
        }
    }

    private suspend fun deleteAccountSafely(user: FirebaseUser) {
        val backup = deleteCloudDataWithBackup(user.uid)
        runCatching {
            user.delete().await()
        }.onFailure { error ->
            runCatching { restoreCloudData(user.uid, backup) }
                .onFailure { restoreError ->
                    com.islami.Aha.util.logCrashlyticsSafe(restoreError)
                }
            throw error
        }
        clearSession()
    }

    private suspend fun deleteCloudDataWithBackup(uid: String): CloudDeleteBackup {
        val db = firestore ?: return CloudDeleteBackup(
            sunnahHabits = emptyList(),
            completionRecords = emptyList(),
            profileData = null
        )

        val sunnahSnapshot = db.collection("users")
            .document(uid)
            .collection("sunnah_habits")
            .get(Source.SERVER) // jangan pakai cache: backup harus lengkap
            .await()
        val sunnahDocs = sunnahSnapshot.documents
        val sunnahBackup = sunnahDocs.map { doc ->
            CloudSunnahBackup(
                id = doc.id,
                data = doc.data.orEmpty().mapNotNull { (key, value) ->
                    if (value == null) null else key to value
                }.toMap()
            )
        }

        val completionSnapshot = db.collection("users")
            .document(uid)
            .collection("habit_completions")
            .get(Source.SERVER) // jangan pakai cache: backup harus lengkap
            .await()
        val completionDocs = completionSnapshot.documents
        val completionBackup = completionDocs.map { doc ->
            CloudSunnahBackup(
                id = doc.id,
                data = doc.data.orEmpty().mapNotNull { (key, value) ->
                    if (value == null) null else key to value
                }.toMap()
            )
        }

        val profileSnapshot = db.collection("users")
            .document(uid)
            .collection("meta")
            .document("profile")
            .get(Source.SERVER) // jangan pakai cache: backup harus lengkap
            .await()
        val profileBackup = profileSnapshot.data?.mapNotNull { (key, value) ->
            if (value == null) null else key to value
        }?.toMap()

        // Data penelitian milik pengguna ini (koleksi tingkat atas, kepemilikan via user_id).
        val researchLogDocs = db.collection(ResearchSchema.COLLECTION_LOGS)
            .whereEqualTo(ResearchSchema.Log.USER_ID, uid)
            .get(Source.SERVER) // jangan pakai cache: backup harus lengkap
            .await()
            .documents
        val researchLogBackup = researchLogDocs.map { doc -> doc.id to doc.data.orEmpty() }
        val researchProfileRef = db.collection(ResearchSchema.COLLECTION_USERS).document(uid)
        // periode_cuti (jam Mode Cuti, Paket 2) ikut dihapus: sebelumnya tertinggal di server setelah hapus akun.
        val tilawahStateDocs = listOf("penanda", "target", "dzikir_habits", ResearchSchema.PeriodeCuti.SUBCOLLECTION).flatMap { sub ->
            researchProfileRef.collection(sub).get(Source.SERVER).await().documents
        }

        val backup = CloudDeleteBackup(
            sunnahHabits = sunnahBackup,
            completionRecords = completionBackup,
            profileData = profileBackup,
            researchLogs = researchLogBackup,
            tilawahState = tilawahStateDocs.map { doc ->
                "${doc.reference.parent.id}/${doc.id}" to doc.data.orEmpty().filterValues { it != null }.mapValues { it.value!! }
            }
        )

        // Semua penghapusan dalam satu blok: bila satu langkah gagal, pulihkan semuanya
        // (sebelumnya data yang sudah terhapus hilang karena backup belum dikembalikan).
        runCatching {
            (sunnahDocs + completionDocs + researchLogDocs + tilawahStateDocs).chunked(500).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }

            db.collection("users")
                .document(uid)
                .collection("meta")
                .document("profile")
                .delete()
                .await()

            // Data notifikasi server (token FCM + jadwal 7 hari): bisa disusun ulang dari HP,
            // jadi tidak dicadangkan.
            db.collection("users").document(uid).collection("meta")
                .document(com.islami.Aha.data.notifikasi.PenyimpanTokenFcm.DOC_NOTIFIKASI)
                .delete().await()
            com.islami.Aha.data.notifikasi.hapusSemuaJadwal(db, uid)

            // users/{uid} (profil penelitian) belum dibuat sebelum Tahap 3. Dokumen ini tidak
            // bisa dipulihkan dengan tanggal_mulai aslinya (rules: harus waktu server), jadi
            // dihapus paling akhir. TODO Tahap 3: tentukan cara pemulihannya.
            researchProfileRef.delete().await()
        }.onFailure { error ->
            runCatching { restoreCloudData(uid, backup) }
                .onFailure { restoreError -> com.islami.Aha.util.logCrashlyticsSafe(restoreError) }
            throw error
        }

        return backup
    }

    private suspend fun restoreCloudData(uid: String, backup: CloudDeleteBackup) {
        val db = firestore ?: return

        backup.sunnahHabits.chunked(500).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { item ->
                batch.set(
                    db.collection("users")
                        .document(uid)
                        .collection("sunnah_habits")
                        .document(item.id),
                    item.data
                )
            }
            batch.commit().await()
        }

        backup.completionRecords.chunked(500).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { item ->
                batch.set(
                    db.collection("users")
                        .document(uid)
                        .collection("habit_completions")
                        .document(item.id),
                    item.data
                )
            }
            batch.commit().await()
        }

        backup.tilawahState.forEach { (path, data) ->
            db.collection(ResearchSchema.COLLECTION_USERS).document(uid).collection(path.substringBefore("/"))
                .document(path.substringAfter("/")).set(data).await()
        }

        backup.researchLogs.chunked(500).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { (id, data) ->
                batch.set(db.collection(ResearchSchema.COLLECTION_LOGS).document(id), data)
            }
            batch.commit().await()
        }

        val profileData = backup.profileData
        if (!profileData.isNullOrEmpty()) {
            db.collection("users")
                .document(uid)
                .collection("meta")
                .document("profile")
                .set(profileData, SetOptions.merge())
                .await()
        }
    }

    private fun clearSession() {
        sharedPreferences.edit()
            .putBoolean(KEY_IS_LOGGED_IN, false)
            .remove(KEY_USER_NAME)
            .remove(KEY_USER_EMAIL)
            .remove(KEY_USER_AVATAR_URI)
            .remove(KEY_LAST_ACTIVE_USER_UID)
            .remove(KEY_LAST_USERNAME_CHANGED)
            .apply()
    }

    fun logout() {
        val uid = firebaseAuth.currentUser?.uid
        if (uid != null) {
            sharedPreferences.edit().remove("last_completion_sync_$uid").apply()
        }
        firebaseAuth.signOut()
        sharedPreferences.edit()
            .putBoolean(KEY_IS_LOGGED_IN, false)
            .remove(KEY_USER_NAME)
            .remove(KEY_USER_EMAIL)
            .remove(KEY_USER_AVATAR_URI)
            .remove(KEY_LAST_ACTIVE_USER_UID)
            .remove(KEY_LAST_USERNAME_CHANGED)
            .apply()
        com.islami.Aha.util.UserPreferencesManager.clearAll()
    }
    
    suspend fun restoreSessionFromFirebase() {
        val user = firebaseAuth.currentUser
        if (user != null && !user.isAnonymous) {
            syncToPreferences(user)
            repoScope.launch {
                runCatching { syncProfileFromCloud(user.uid) }
                    .onFailure { com.islami.Aha.util.logCrashlyticsSafe(it) }
            }
        }
    }

    private fun syncToPreferences(user: FirebaseUser, displayName: String? = null) {
        // Akun anonim tidak dianggap login (tampilan tetap mode tamu).
        if (user.isAnonymous) return
        val name = displayName ?: user.displayName ?: user.email?.substringBefore("@") ?: "Pengguna"
        val editor = sharedPreferences.edit()
            .putBoolean(KEY_IS_LOGGED_IN, true)
            .putBoolean(KEY_PERNAH_LOGIN, true)
            .putString(KEY_LAST_ACTIVE_USER_UID, user.uid)
            .putString(KEY_USER_NAME, name)
            .putString(KEY_USER_EMAIL, user.email ?: "")
        val photoUrl = user.photoUrl?.toString()
        if (!photoUrl.isNullOrBlank()) {
            val existingAvatar = sharedPreferences.getString(KEY_USER_AVATAR_URI, null)
            // Hanya timpa avatar jika saat ini kosong atau berupa URL Google
            if (existingAvatar == null || existingAvatar.startsWith("http")) {
                editor.putString(KEY_USER_AVATAR_URI, photoUrl)
            }
        }
        editor.apply()
    }

    private suspend fun upsertProfileBasics(uid: String, name: String, email: String) {
        firestore
            ?.collection("users")
            ?.document(uid)
            ?.collection("meta")
            ?.document("profile")
            ?.set(
                mapOf(
                    "name" to name,
                    "email" to email,
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            )
            ?.await()
    }

    private suspend fun syncProfileFromCloud(uid: String) {
        val snapshot = firestore
            ?.collection("users")
            ?.document(uid)
            ?.collection("meta")
            ?.document("profile")
            ?.get()
            ?.await()
            ?: return

        if (!snapshot.exists()) return

        val cloudName = snapshot.getString("name")
        val cloudEmail = snapshot.getString("email")
        val cloudAvatar = snapshot.getString("avatarBase64")
        val cloudLastUsernameChanged = snapshot.getLong("lastUsernameChangedAt") ?: 0L
        val editor = sharedPreferences.edit()
        if (!cloudName.isNullOrBlank()) editor.putString(KEY_USER_NAME, cloudName)
        if (!cloudEmail.isNullOrBlank()) editor.putString(KEY_USER_EMAIL, cloudEmail)
        if (!cloudAvatar.isNullOrBlank()) {
            editor.putString(KEY_USER_AVATAR_URI, cloudAvatar)
        } else {
            editor.remove(KEY_USER_AVATAR_URI)
        }
        if (cloudLastUsernameChanged > 0L) {
            editor.putLong(KEY_LAST_USERNAME_CHANGED, cloudLastUsernameChanged)
        }
        editor.apply()
    }

    private fun mapFirebaseError(e: Exception): String {
        val rawMessage = e.localizedMessage ?: e.message.orEmpty()
        val lowerMessage = rawMessage.lowercase()
        if (
            "app check token is invalid" in lowerMessage ||
            "app attestation failed" in lowerMessage ||
            "appcheck" in lowerMessage && "invalid" in lowerMessage
        ) {
            return appCheckFailureMessage()
        }
        if (
            "supplied auth credential is incorrect" in lowerMessage ||
            "there is no user record corresponding" in lowerMessage ||
            "password is invalid" in lowerMessage
        ) {
            return "Email atau password salah"
        }

        if (e is FirebaseAuthException) {
            return when (e.errorCode) {
                "ERROR_INVALID_EMAIL" -> "Format email tidak valid"
                "ERROR_USER_NOT_FOUND",
                "ERROR_INVALID_CREDENTIAL",
                "ERROR_INVALID_LOGIN_CREDENTIAL",
                "ERROR_WRONG_PASSWORD" -> "Email atau password salah"
                "ERROR_EMAIL_ALREADY_IN_USE" -> "Email sudah terdaftar"
                "ERROR_WEAK_PASSWORD" -> "Password minimal 6 karakter"
                "ERROR_TOO_MANY_REQUESTS" -> "Terlalu banyak percobaan, coba lagi nanti"
                "ERROR_NETWORK_REQUEST_FAILED" -> "Tidak ada koneksi internet"
                "ERROR_USER_DISABLED" -> "Akun ini telah dinonaktifkan"
                "ERROR_OPERATION_NOT_ALLOWED" -> "Metode login ini belum diaktifkan"
                "ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL" -> "Akun sudah terdaftar dengan metode login lain"
                "ERROR_WEB_CONTEXT_CANCELED",
                "ERROR_CANCELED" -> "Login dibatalkan"
                "ERROR_INTERNAL_ERROR" ->
                    if ("app check" in lowerMessage || "attestation" in lowerMessage) {
                        appCheckFailureMessage()
                    } else {
                        "Terjadi gangguan internal Firebase. Coba lagi sebentar."
                    }
                else -> "Terjadi kesalahan: ${e.localizedMessage}"
            }
        }
        val msg = e.message?.lowercase() ?: return "Terjadi kesalahan"
        return when {
            "network" in msg -> "Tidak ada koneksi internet"
            "developer_error" in msg || "unknown calling package name" in msg ->
                "Konfigurasi Google Sign-In tidak valid. Cek SHA-1/SHA-256 dan OAuth client di Firebase."
            else -> "Terjadi kesalahan: ${e.localizedMessage}"
        }
    }

    private fun appCheckFailureMessage(): String {
        return when (BuildConfig.APP_CHECK_MODE.uppercase()) {
            "DEBUG" -> {
                "Validasi keamanan Firebase gagal (App Check DEBUG). Khusus build debug: ambil token dari Logcat tag DebugAppCheckProvider lalu daftarkan di Firebase Console > App Check > Manage debug tokens."
            }
            "PLAY_INTEGRITY" -> {
                "Validasi keamanan Firebase gagal (App Check Play Integrity). Pastikan SHA-256 signing key sudah didaftarkan, Play Integrity API aktif, dan aplikasi dijalankan di device fisik dengan Google Play Services."
            }
            "AUTO" -> {
                if (BuildConfig.DEBUG) {
                    "Validasi keamanan Firebase gagal (App Check AUTO). Di emulator gunakan debug token; di device fisik pastikan Play Integrity + SHA-256 sudah benar."
                } else {
                    "Validasi keamanan Firebase gagal (App Check). Cek konfigurasi App Check di Firebase Console."
                }
            }
            else -> "Validasi keamanan Firebase gagal (App Check). Cek konfigurasi App Check di Firebase Console."
        }
    }
}
