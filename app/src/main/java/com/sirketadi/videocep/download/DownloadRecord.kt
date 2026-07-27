package com.sirketadi.videocep.download

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.sirketadi.videocep.browser.MediaKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject

enum class DownloadState {
    QUEUED, PREPARING, VERIFYING, FETCHING_METADATA, DOWNLOADING, MERGING, VERIFYING_OUTPUT, COMPLETED, FAILED, CANCELLED, PAUSED
}

enum class DownloadErrorCode {
    EXPIRED_SESSION, FORBIDDEN, NETWORK, NO_SPACE, SOURCE_CHANGED, INVALID_RANGE,
    UNSUPPORTED_FORMAT, FILE_IO, FINALIZATION_FAILED,
}

data class DownloadRecord(
    val id: String,
    val workId: String,
    val fileName: String,
    val mediaKind: MediaKind,
    val mimeType: String?,
    val wifiOnly: Boolean,
    val createdAt: Long,
    val paused: Boolean = false,
    val outputUri: String? = null,
    val subtitleLabel: String? = null,
    val subtitleLanguage: String? = null,
    val subtitleMimeType: String? = null,
    val subtitleUri: String? = null,
    val subtitleError: String? = null,
    val state: DownloadState = if (paused) DownloadState.PAUSED else DownloadState.QUEUED,
    val generation: Long = 0,
    val etag: String? = null,
    val lastModified: String? = null,
    val expectedBytes: Long? = null,
    val errorCode: DownloadErrorCode? = null,
    val errorMessage: String? = null,
)

@Entity(tableName = "downloads")
internal data class DownloadEntity(
    @androidx.room.PrimaryKey val id: String,
    val workId: String,
    val fileName: String,
    val mediaKind: String,
    val mimeType: String?,
    val wifiOnly: Boolean,
    val createdAt: Long,
    val outputUri: String?,
    val subtitleLabel: String?,
    val subtitleLanguage: String?,
    val subtitleMimeType: String?,
    val subtitleUri: String?,
    val subtitleError: String?,
    val state: String,
    val generation: Long,
    val etag: String?,
    val lastModified: String?,
    val expectedBytes: Long?,
    val errorCode: String?,
    val errorMessage: String?,
)

@Dao
internal interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun getAll(): List<DownloadEntity>

    @Query("SELECT * FROM downloads WHERE id = :id LIMIT 1")
    fun get(id: String): DownloadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun put(entity: DownloadEntity)

    @Query("DELETE FROM downloads WHERE id = :id")
    fun remove(id: String): Int
}

@Database(entities = [DownloadEntity::class], version = 1, exportSchema = false)
internal abstract class DownloadDatabase : RoomDatabase() {
    abstract fun downloads(): DownloadDao

    companion object {
        @Volatile private var instance: DownloadDatabase? = null

        fun get(context: Context): DownloadDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                DownloadDatabase::class.java,
                "videocep-downloads.db",
            ).allowMainThreadQueries()
             .fallbackToDestructiveMigration()
             .build().also { instance = it }
        }
    }
}

class DownloadStore(context: Context) {
    private val appContext = context.applicationContext
    private val dao = DownloadDatabase.get(appContext).downloads()

    init {
        migrateLegacyRecordsOnce(appContext, dao)
    }

    val changes: StateFlow<Long> get() = revisions
    val records: Flow<List<DownloadRecord>> = dao.observeAll().map { rows ->
        rows.map(DownloadEntity::toRecord)
    }

    fun getAll(): List<DownloadRecord> = dao.getAll().map(DownloadEntity::toRecord)
    fun get(id: String): DownloadRecord? = dao.get(id)?.toRecord()

    fun put(record: DownloadRecord) = synchronized(lockFor(record.id)) {
        dao.put(record.toEntity())
        revisions.update { it + 1L }
    }

    fun update(id: String, transform: (DownloadRecord) -> DownloadRecord): Boolean =
        synchronized(lockFor(id)) {
            val current = get(id) ?: return@synchronized false
            dao.put(transform(current).toEntity())
            revisions.update { it + 1L }
            true
        }

    fun updateIfGeneration(
        id: String,
        generation: Long,
        transform: (DownloadRecord) -> DownloadRecord,
    ): Boolean = synchronized(lockFor(id)) {
        val current = get(id)?.takeIf { it.generation == generation } ?: return@synchronized false
        dao.put(transform(current).toEntity())
        revisions.update { it + 1L }
        true
    }

    fun remove(id: String): Boolean = synchronized(lockFor(id)) {
        val removed = dao.remove(id) > 0
        if (removed) revisions.update { it + 1L }
        removed
    }

    private companion object {
        val revisions = MutableStateFlow(0L)
        // Fixed stripes keep all mutations for the same id serialized without
        // retaining one lock object for every download ever created.
        val lockStripes = Array(64) { Any() }
        val migrationLock = Any()
        const val LEGACY_PREFERENCES = "download_records"
        const val LEGACY_KEY = "records"
        const val MIGRATED_KEY = "room_migrated_v1"

        fun lockFor(id: String): Any = lockStripes[(id.hashCode() and Int.MAX_VALUE) % lockStripes.size]

        fun migrateLegacyRecordsOnce(context: Context, dao: DownloadDao) =
            synchronized(migrationLock) {
                val preferences = context.getSharedPreferences(
                    LEGACY_PREFERENCES,
                    Context.MODE_PRIVATE,
                )
                if (preferences.getBoolean(MIGRATED_KEY, false)) return
                val payload = preferences.getString(LEGACY_KEY, "[]") ?: "[]"
                val migrated = runCatching {
                    val array = JSONArray(payload)
                    for (index in 0 until array.length()) {
                        val json = array.getJSONObject(index)
                        val id = json.getString("id")
                        if (dao.get(id) == null) dao.put(json.toLegacyRecord().toEntity())
                    }
                }.isSuccess
                if (migrated) preferences.edit().putBoolean(MIGRATED_KEY, true).apply()
            }

        fun JSONObject.toLegacyRecord() = DownloadRecord(
            id = getString("id"),
            workId = optString("workId"),
            fileName = getString("fileName"),
            mediaKind = runCatching { MediaKind.valueOf(getString("mediaKind")) }
                .getOrDefault(MediaKind.DIRECT),
            mimeType = optString("mimeType").takeIf(String::isNotBlank),
            wifiOnly = optBoolean("wifiOnly"),
            createdAt = optLong("createdAt"),
            paused = optBoolean("paused"),
            outputUri = optString("outputUri").takeIf(String::isNotBlank),
            subtitleLabel = optString("subtitleLabel").takeIf(String::isNotBlank),
            subtitleLanguage = optString("subtitleLanguage").takeIf(String::isNotBlank),
            subtitleMimeType = optString("subtitleMimeType").takeIf(String::isNotBlank),
            subtitleUri = optString("subtitleUri").takeIf(String::isNotBlank),
            subtitleError = optString("subtitleError").takeIf(String::isNotBlank),
            state = when {
                optString("outputUri").isNotBlank() -> DownloadState.COMPLETED
                optBoolean("paused") -> DownloadState.PAUSED
                else -> DownloadState.QUEUED
            },
        )
    }
}

private fun DownloadRecord.toEntity() = DownloadEntity(
    id, workId, fileName, mediaKind.name, mimeType, wifiOnly, createdAt, outputUri,
    subtitleLabel, subtitleLanguage, subtitleMimeType, subtitleUri, subtitleError,
    state.name, generation, etag, lastModified, expectedBytes, errorCode?.name, errorMessage,
)

private fun DownloadEntity.toRecord() = DownloadRecord(
    id = id,
    workId = workId,
    fileName = fileName,
    mediaKind = runCatching { MediaKind.valueOf(mediaKind) }.getOrDefault(MediaKind.DIRECT),
    mimeType = mimeType,
    wifiOnly = wifiOnly,
    createdAt = createdAt,
    paused = state == DownloadState.PAUSED.name,
    outputUri = outputUri,
    subtitleLabel = subtitleLabel,
    subtitleLanguage = subtitleLanguage,
    subtitleMimeType = subtitleMimeType,
    subtitleUri = subtitleUri,
    subtitleError = subtitleError,
    state = runCatching { DownloadState.valueOf(state) }.getOrDefault(DownloadState.FAILED),
    generation = generation,
    etag = etag,
    lastModified = lastModified,
    expectedBytes = expectedBytes,
    errorCode = errorCode?.let { runCatching { DownloadErrorCode.valueOf(it) }.getOrNull() },
    errorMessage = errorMessage,
)
