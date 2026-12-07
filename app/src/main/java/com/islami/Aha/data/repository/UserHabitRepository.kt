package com.islami.Aha.data.repository

import androidx.room.withTransaction
import com.islami.Aha.data.local.AppDatabase
import com.islami.Aha.data.local.HabitCompletionDao
import com.islami.Aha.data.local.UserHabitDao
import com.islami.Aha.data.local.DeletedSyncDao
import com.islami.Aha.data.model.DeletedSyncRecord
import com.islami.Aha.data.model.HabitCompletionRecord
import com.islami.Aha.data.model.UserHabitEntity
import com.islami.Aha.domain.model.SunnahHabit
import com.islami.Aha.ui.addhabit.SunnahCategoryType
import com.islami.Aha.util.DateUtils
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UserHabitRepository @Inject constructor(
    private val appDatabase: AppDatabase,
    private val userHabitDao: UserHabitDao,
    private val habitCompletionDao: HabitCompletionDao,
    private val completionSyncRepository: CompletionSyncRepository,
    private val deletedSyncDao: DeletedSyncDao,
    private val researchLogRepository: com.islami.Aha.data.research.ResearchLogRepository
) {
    companion object {
        private const val MIN_SYNC_INTERVAL_MS = 30_000L
        private const val HABIT_SYNC_FAILED_NOTICE =
            "Sinkronisasi ibadah sunnah ke cloud belum berhasil."
    }

    private val firebaseAuth: FirebaseAuth? by lazy {
        runCatching { FirebaseAuth.getInstance() }.getOrNull()
    }
    private val firestore: FirebaseFirestore? by lazy {
        runCatching { FirebaseFirestore.getInstance() }.getOrNull()
    }
    private val syncMutex = Mutex()
    private var lastSyncAtMs: Long = 0L

    fun getAllHabits(): Flow<List<SunnahHabit>> {
        return userHabitDao.getAllHabits().map { entities ->
            entities.map { it.toDomain() }
        }
    }

    fun getHabitCount(): Flow<Int> = userHabitDao.getHabitCount()

    fun getHabitCountByCategory(category: SunnahCategoryType): Flow<Int> {
        return userHabitDao.getHabitCountByCategory(category.name)
    }

    suspend fun insertHabit(habit: SunnahHabit) {
        val now = System.currentTimeMillis()
        val existing = userHabitDao.getHabitById(habit.id)
        val entity = habit.toEntity(existing = existing, nowMs = now)
        userHabitDao.insertHabit(entity)
        syncUpsertToCloud(entity)
    }

    suspend fun updateHabit(habit: SunnahHabit) {
        val now = System.currentTimeMillis()
        val existing = userHabitDao.getHabitById(habit.id)
        val entity = habit.toEntity(existing = existing, nowMs = now)
        userHabitDao.updateHabit(entity)
        syncUpsertToCloud(entity)
    }

    /**
     * Centang / batal habit sunnah. Tanggal ibadahnya = [ResearchLogRepository.tanggalPencatatan] (tahajud &
     * witir antara 00.00 dan Subuh ikut malam sebelumnya). P1: sebelum jendela waktunya terbuka centang DITOLAK
     * (habit dikembalikan tanpa perubahan, [terakhirDitolakKunci] = true); membatalkan selalu boleh.
     */
    suspend fun toggleHabitCompletion(id: String, nowMs: Long = System.currentTimeMillis()): SunnahHabit? {
        val habitKey = "sunnah_$id"
        var updatedEntity: UserHabitEntity? = null
        var tanggal = DateUtils.getTodayKey()
        terakhirDitolakKunci = false
        appDatabase.withTransaction {
            val current = userHabitDao.getHabitById(id) ?: return@withTransaction
            val researchSlot = com.islami.Aha.data.research.ResearchLogRepository
                .slotForSunnahHabit(current.id, current.name, current.category)
            tanggal = researchLogRepository.tanggalPencatatan(researchSlot?.slot, nowMs)
            val sudahDicentang = current.completedDateKey == tanggal
            if (!sudahDicentang && researchLogRepository.kunciWaktu(researchSlot?.slot, tanggal, nowMs).terkunci) {
                terakhirDitolakKunci = true
                return@withTransaction
            }
            updatedEntity = current.copy(
                completedDateKey = if (sudahDicentang) null else tanggal,
                updatedAt = nowMs
            )
            userHabitDao.updateHabit(updatedEntity!!)
            if (sudahDicentang) {
                habitCompletionDao.deleteByHabitAndDate(habitKey, tanggal)
                researchLogRepository.remove(researchSlot, tanggal)
            } else {
                researchLogRepository.recordDikerjakan(
                    researchSlot, tanggal,
                    sumber = com.islami.Aha.util.NotifikasiSesi.sumberUntuk(current.id, tanggal)
                )
                habitCompletionDao.insert(
                    HabitCompletionRecord(
                        habitKey = habitKey,
                        dateKey = tanggal,
                        category = toSunnahCompletionCategory(current.category),
                        source = "SUNNAH"
                    )
                )
            }
        }
        if (terakhirDitolakKunci) return userHabitDao.getHabitById(id)?.toDomain()
        val entity = updatedEntity ?: return null
        researchLogRepository.scheduleUpload()
        syncUpsertToCloud(entity)
        // Sync completion record ke Firestore
        if (entity.completedDateKey == tanggal) {
            completionSyncRepository.syncAdd(
                HabitCompletionRecord(
                    habitKey = "sunnah_${entity.id}",
                    dateKey = tanggal,
                    category = toSunnahCompletionCategory(entity.category),
                    source = "SUNNAH"
                )
            )
        } else {
            completionSyncRepository.syncDelete("sunnah_${entity.id}", tanggal)
        }
        return entity.toDomain()
    }

    /** true bila centang terakhir lewat [toggleHabitCompletion] ditolak karena jendela waktunya belum terbuka. */
    @Volatile
    var terakhirDitolakKunci: Boolean = false
        private set

    /**
     * Tombol "Tertinggal" di kartu habit sunnah/puasa buatan pengguna: baris "tidak" untuk hari
     * ini (sumber buka_aplikasi). Centang belakangan menimpanya. false bila sudah dicentang
     * hari ini atau jenisnya tidak punya Tertinggal.
     */
    suspend fun markTertinggal(id: String, dateKey: String = DateUtils.getTodayKey()): Boolean {
        val todayKey = DateUtils.getTodayKey()
        if (dateKey > todayKey) return false
        val current = userHabitDao.getHabitById(id) ?: return false
        // Hari ini: centang ada di habit itu sendiri. Hari lampau: pemanggil (Statistik) memastikan
        // tanggal itu belum dicentang; baris "dikerjakan" juga ditolak recordTidakDariNotifikasi.
        if (dateKey == todayKey && DateUtils.isToday(current.completedDateKey)) return false
        val slot = com.islami.Aha.data.research.ResearchLogRepository
            .slotForSunnahHabit(current.id, current.name, current.category)
        if (!researchLogRepository.recordTidakDariNotifikasi(
                slot, dateKey, sumber = com.islami.Aha.data.research.ResearchSchema.Sumber.BUKA_APLIKASI
            )
        ) return false
        researchLogRepository.scheduleUpload()
        return true
    }

    /** Tanda "Tertinggal" pada [dateKey] dibatalkan (baris "dikerjakan" tidak disentuh). */
    suspend fun batalkanTertinggal(id: String, dateKey: String = DateUtils.getTodayKey()): Boolean {
        val current = userHabitDao.getHabitById(id) ?: return false
        val slot = com.islami.Aha.data.research.ResearchLogRepository
            .slotForSunnahHabit(current.id, current.name, current.category)
        if (!researchLogRepository.removeTidak(slot, dateKey)) return false
        researchLogRepository.scheduleUpload()
        return true
    }

    suspend fun deleteHabit(id: String) {
        userHabitDao.deleteHabit(id)
        syncDeleteFromCloud(id)
    }

    suspend fun getHabitById(id: String): SunnahHabit? {
        return userHabitDao.getHabitById(id)?.toDomain()
    }

    suspend fun getActiveReminderHabits(): List<SunnahHabit> {
        return userHabitDao.getActiveReminderHabits().map { it.toDomain() }
    }

    suspend fun clearLocalHabitsForGuestMode() {
        userHabitDao.deleteAll()
        lastSyncAtMs = 0L
    }

    fun resetSyncState() {
        lastSyncAtMs = 0L
    }

    suspend fun syncFromCloudIfLoggedIn(): CloudSyncStatus {
        return syncMutex.withLock {
            val now = System.currentTimeMillis()
            if (now - lastSyncAtMs < MIN_SYNC_INTERVAL_MS) return CloudSyncStatus.success()

            val uid = firebaseAuth?.currentUser?.uid ?: return CloudSyncStatus.success()
            val cloud = firestore ?: return CloudSyncStatus.success()
            lastSyncAtMs = now

            val snapshot = runCatching {
                cloud.collection("users")
                    .document(uid)
                    .collection("sunnah_habits")
                    .get()
                    .await()
            }.getOrElse { error ->
                lastSyncAtMs = 0L
                com.islami.Aha.util.logCrashlyticsSafe(error)
                return error.toCloudSyncFailure(HABIT_SYNC_FAILED_NOTICE)
            }

            val entities = snapshot.documents.mapNotNull { doc ->
                runCatching {
                    val createdAt = doc.getLong("createdAt") ?: System.currentTimeMillis()
                    val updatedAt = doc.getLong("updatedAt") ?: createdAt
                    UserHabitEntity(
                        id = doc.id,
                        name = doc.getString("name").orEmpty(),
                        category = doc.getString("category").orEmpty(),
                        frequencyLabel = doc.getString("frequencyLabel").orEmpty(),
                        rakaat = doc.getLong("rakaat")?.toInt(),
                        reminderEnabled = doc.getBoolean("reminderEnabled") ?: false,
                        reminderTime = doc.getString("reminderTime"),
                        completedDateKey = doc.getString("completedDateKey"),
                        createdAt = createdAt,
                        updatedAt = updatedAt,
                        lastSyncedAt = updatedAt
                    )
                }.getOrNull()
            }.filter { it.id.isNotBlank() && it.name.isNotBlank() && it.category.isNotBlank() }

            val localSnapshot = userHabitDao.getAllHabitsSnapshot()
            val localById = localSnapshot.associateBy { it.id }
            val remoteById = entities.associateBy { it.id }

            val remoteToApplyLocally = entities.mapNotNull { remote ->
                val local = localById[remote.id]
                if (local == null || remote.updatedAt >= local.updatedAt) {
                    remote.copy(lastSyncedAt = maxOf(local?.lastSyncedAt ?: 0L, remote.updatedAt))
                } else {
                    null
                }
            }

            if (remoteToApplyLocally.isNotEmpty()) {
                userHabitDao.insertAllHabits(remoteToApplyLocally)
            }

            if (!snapshot.metadata.isFromCache) {
                val idsToDelete = mutableListOf<String>()
                val pendingUpload = linkedMapOf<String, UserHabitEntity>()
                var changedCount = 0

                localSnapshot.forEach { local ->
                    val remote = remoteById[local.id]
                    when {
                        remote == null -> {
                            // Delete local only when the record is already fully synced.
                            if (local.lastSyncedAt > 0L && local.updatedAt <= local.lastSyncedAt) {
                                idsToDelete += local.id
                            } else {
                                pendingUpload[local.id] = local
                            }
                        }
                        local.updatedAt > remote.updatedAt -> {
                            pendingUpload[local.id] = local
                        }
                    }
                }

                if (idsToDelete.isNotEmpty()) {
                    userHabitDao.deleteHabitsByIds(idsToDelete)
                    changedCount += idsToDelete.size
                }

                // Process pending deletes
                val pendingDeletes = deletedSyncDao.getAllDeletedRecords().filter { it.recordType == "SUNNAH_HABIT" }
                pendingDeletes.forEach { record ->
                    val result = runCatching {
                        cloud.collection("users").document(uid).collection("sunnah_habits").document(record.recordId).delete().await()
                        deletedSyncDao.deleteRecordById(record.id)
                        CloudSyncStatus.success(changedCount = 1)
                    }.getOrElse { error ->
                        com.islami.Aha.util.logCrashlyticsSafe(error)
                        error.toCloudSyncFailure(HABIT_SYNC_FAILED_NOTICE)
                    }
                    if (result.hasIssue) {
                        lastSyncAtMs = 0L
                        return result.copy(changedCount = changedCount)
                    }
                    changedCount += 1
                }

                pendingUpload.values.forEach { local ->
                    val syncStatus = syncUpsertToCloud(local)
                    if (syncStatus.hasIssue) {
                        lastSyncAtMs = 0L
                        return syncStatus.copy(changedCount = changedCount)
                    }
                    changedCount += syncStatus.changedCount
                }

                return CloudSyncStatus.success(
                    changedCount = remoteToApplyLocally.size + changedCount
                )
            }

            return CloudSyncStatus.success(changedCount = remoteToApplyLocally.size)
        }
    }

    private suspend fun syncUpsertToCloud(entity: UserHabitEntity): CloudSyncStatus {
        val uid = firebaseAuth?.currentUser?.uid ?: return CloudSyncStatus.success()
        val cloud = firestore ?: return CloudSyncStatus.success()
        return runCatching {
            cloud.collection("users")
                .document(uid)
                .collection("sunnah_habits")
                .document(entity.id)
                .set(
                    mapOf(
                        "name" to entity.name,
                        "category" to entity.category,
                        "frequencyLabel" to entity.frequencyLabel,
                        "rakaat" to entity.rakaat,
                        "reminderEnabled" to entity.reminderEnabled,
                        "reminderTime" to entity.reminderTime,
                        "completedDateKey" to entity.completedDateKey,
                        "createdAt" to entity.createdAt,
                        "updatedAt" to entity.updatedAt
                    )
                )
                .await()
            userHabitDao.markHabitSynced(entity.id, entity.updatedAt)
            CloudSyncStatus.success(changedCount = 1)
        }.getOrElse { error ->
            com.islami.Aha.util.logCrashlyticsSafe(error)
            error.toCloudSyncFailure(HABIT_SYNC_FAILED_NOTICE)
        }
    }

    private suspend fun syncDeleteFromCloud(id: String) {
        val uid = firebaseAuth?.currentUser?.uid ?: return
        val cloud = firestore ?: return
        deletedSyncDao.insert(DeletedSyncRecord(recordId = id, recordType = "SUNNAH_HABIT"))
        runCatching {
            cloud.collection("users")
                .document(uid)
                .collection("sunnah_habits")
                .document(id)
                .delete()
                .await()
            deletedSyncDao.deleteByRecordIdAndType(id, "SUNNAH_HABIT")
        }.onFailure { error ->
            com.islami.Aha.util.logCrashlyticsSafe(error)
        }
    }

    private fun toSunnahCompletionCategory(rawCategory: String): String {
        return when (rawCategory.uppercase()) {
            SunnahCategoryType.SHOLAT.name -> "Sholat Sunnah"
            SunnahCategoryType.PUASA.name -> "Puasa Sunnah"
            else -> "Sunnah"
        }
    }

    private fun Throwable.toCloudSyncFailure(defaultMessage: String): CloudSyncStatus {
        val retryable = isLikelyNetworkIssue()
        return CloudSyncStatus.failure(
            message = if (retryable) CompletionSyncRepository.OFFLINE_SYNC_NOTICE else defaultMessage,
            shouldRetry = retryable
        )
    }

    private fun Throwable.isLikelyNetworkIssue(): Boolean {
        if (this is IOException) return true
        val messageText = message?.lowercase().orEmpty()
        return "network" in messageText ||
            "timeout" in messageText ||
            "timed out" in messageText ||
            "unable to resolve host" in messageText ||
            "failed to connect" in messageText ||
            "unavailable" in messageText
    }
}

private fun UserHabitEntity.toDomain(): SunnahHabit {
    return SunnahHabit(
        id = id,
        name = name,
        category = try {
            SunnahCategoryType.valueOf(category)
        } catch (_: IllegalArgumentException) {
            SunnahCategoryType.SHOLAT
        },
        frequencyLabel = frequencyLabel,
        rakaat = rakaat,
        reminderEnabled = reminderEnabled,
        reminderTime = reminderTime,
        isCompletedToday = DateUtils.isToday(completedDateKey),
        completedDateKey = completedDateKey
    )
}

private fun SunnahHabit.toEntity(
    existing: UserHabitEntity? = null,
    nowMs: Long = System.currentTimeMillis()
): UserHabitEntity {
    return UserHabitEntity(
        id = id,
        name = name,
        category = category.name,
        frequencyLabel = frequencyLabel,
        rakaat = rakaat,
        reminderEnabled = reminderEnabled,
        reminderTime = reminderTime,
        completedDateKey = if (isCompletedToday) DateUtils.getTodayKey() else null,
        createdAt = existing?.createdAt ?: nowMs,
        updatedAt = nowMs,
        lastSyncedAt = existing?.lastSyncedAt ?: 0L
    )
}
