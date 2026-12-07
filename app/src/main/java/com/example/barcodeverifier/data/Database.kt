package com.example.barcodeverifier.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "batches")
data class BatchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
    val codeCount: Int
)

@Entity(tableName = "valid_codes", primaryKeys = ["batchId", "value"], indices = [Index("batchId")])
data class ValidCodeEntity(val batchId: Long, val value: String)

@Entity(tableName = "sessions", indices = [Index("batchId")])
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val batchId: Long,
    val orderId: String? = null,
    val shipperName: String? = null,
    val shipperCompany: String? = null,
    val receivedCount: Int = 0,
    val totalCount: Int = 0,
    val startedAt: Long,
    val endedAt: Long?
)

@Entity(tableName = "scan_events", indices = [Index("sessionId")])
data class ScanEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val value: String,
    val status: String,
    val timestamp: Long
)

@Entity(tableName = "messages", indices = [Index("sessionId")])
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val shipperName: String,
    val shipperCompany: String,
    val messageBody: String,
    val sentAt: Long
)

@Dao
interface BarcodeDao {
    @Query("SELECT * FROM batches ORDER BY createdAt DESC")
    fun batches(): Flow<List<BatchEntity>>

    @Query("SELECT * FROM batches WHERE id = :id")
    suspend fun batch(id: Long): BatchEntity?

    @Query("SELECT COUNT(*) FROM batches")
    suspend fun batchCount(): Int

    @Insert
    suspend fun insertBatch(b: BatchEntity): Long

    @Query("UPDATE batches SET name = :name, codeCount = :codeCount WHERE id = :id")
    suspend fun updateBatch(id: Long, name: String, codeCount: Int)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCodes(codes: List<ValidCodeEntity>)

    @Query("SELECT value FROM valid_codes WHERE batchId = :id")
    suspend fun codes(id: Long): List<String>

    @Query("DELETE FROM batches WHERE id = :id")
    suspend fun deleteBatch(id: Long)

    @Query("DELETE FROM valid_codes WHERE batchId = :id")
    suspend fun deleteCodes(id: Long)

    @Query("DELETE FROM sessions WHERE id = :id")
    suspend fun deleteSessionRecord(id: Long)

    @Query("DELETE FROM scan_events WHERE sessionId = :sessionId")
    suspend fun deleteEventsForSession(sessionId: Long)

    @Query("DELETE FROM messages WHERE sessionId = :sessionId")
    suspend fun deleteMessagesForSession(sessionId: Long)

    @Insert
    suspend fun insertSession(s: SessionEntity): Long

    @Insert
    suspend fun insertEvents(list: List<ScanEventEntity>)

    @Query("SELECT * FROM sessions ORDER BY startedAt DESC")
    fun sessions(): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions WHERE id = :id")
    suspend fun session(id: Long): SessionEntity?

    @Query("SELECT * FROM scan_events WHERE sessionId = :sessionId")
    suspend fun eventsForSession(sessionId: Long): List<ScanEventEntity>

    @Insert
    suspend fun insertMessage(m: MessageEntity): Long

    @Query("SELECT * FROM messages ORDER BY sentAt DESC")
    fun messages(): Flow<List<MessageEntity>>
}

@Database(
    entities = [BatchEntity::class, ValidCodeEntity::class, SessionEntity::class, ScanEventEntity::class, MessageEntity::class],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): BarcodeDao
}
