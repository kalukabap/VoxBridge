package com.example.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import com.example.core.model.HelperModelRole
import com.example.core.model.InstalledModelPack
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "installed_packs")
data class InstalledPackEntity(
    @PrimaryKey val packId: String,
    val name: String,
    val languagesCsv: String,
    val localFilePath: String,
    val sizeBytes: Long,
    val version: Int,
    val sha256: String,
    val installedAtMillis: Long,
    val isHelper: Boolean,
    val helperRoleName: String?,
    val isValid: Boolean
) {
    fun toDomain(): InstalledModelPack = InstalledModelPack(
        packId = packId,
        name = name,
        languages = languagesCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() },
        localFilePath = localFilePath,
        sizeBytes = sizeBytes,
        version = version,
        sha256 = sha256,
        installedAtMillis = installedAtMillis,
        isHelper = isHelper,
        helperRole = helperRoleName?.let { r -> HelperModelRole.entries.firstOrNull { it.name == r } },
        isValid = isValid
    )
}

@Entity(tableName = "transcript_history")
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val createdAtMillis: Long,
    val sourceType: String, // "VOICE" or "FILE"
    val inputLanguagesCsv: String,
    val targetLanguageCode: String,
    val originalText: String,
    val translatedText: String
)

@Dao
interface InstalledPackDao {
    @Query("SELECT * FROM installed_packs ORDER BY isHelper DESC, name ASC")
    fun observeAllPacks(): Flow<List<InstalledPackEntity>>

    @Query("SELECT * FROM installed_packs")
    suspend fun getAllPacksOnce(): List<InstalledPackEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPack(pack: InstalledPackEntity)

    @Query("DELETE FROM installed_packs WHERE packId = :packId")
    suspend fun deletePack(packId: String)
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM transcript_history ORDER BY createdAtMillis DESC LIMIT 100")
    fun observeRecent(): Flow<List<HistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: HistoryEntity)

    @Query("DELETE FROM transcript_history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM transcript_history")
    suspend fun clearAll()
}
