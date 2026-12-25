package cn.wx2020.smsresender.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MessageDao {
    @Insert
    suspend fun insert(message: MessageEntity): Long

    @Update
    suspend fun update(message: MessageEntity)

    @Delete
    suspend fun delete(message: MessageEntity)

    @Query("SELECT * FROM messages ORDER BY receivedAt DESC")
    fun observeAll(): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE id = :id")
    suspend fun getById(id: Long): MessageEntity?

    @Query("SELECT * FROM messages")
    suspend fun getAllOnce(): List<MessageEntity>

    /** 补扫去重首选键：系统 SMS _id */
    @Query("SELECT * FROM messages WHERE systemSmsId = :id LIMIT 1")
    suspend fun getBySystemSmsId(id: Long): MessageEntity?

    /** 回退去重键：正文指纹 + 时间窗（由调用方传 5 分钟），覆盖广播 PDU 时间与收件箱 date 的偏差 */
    @Query(
        "SELECT * FROM messages WHERE fingerprint = :fingerprint " +
            "AND receivedAt BETWEEN :from AND :to ORDER BY receivedAt LIMIT 1",
    )
    suspend fun findByFingerprint(
        fingerprint: String,
        from: Long,
        to: Long,
    ): MessageEntity?

    /**
     * 发出前重复校验（排除自身）：同 systemSmsId 已有成功/在途记录时不再外发。
     * 与 goAsync / WorkManager 两条路径共用，避免并发补扫造成重复 HTTP。
     */
    @Query("SELECT * FROM messages WHERE systemSmsId = :id AND id != :excludeId LIMIT 1")
    suspend fun getBySystemSmsIdExcluding(id: Long, excludeId: Long): MessageEntity?

    /** 发出前重复校验回退键：正文指纹 + 时间窗，同样排除自身 */
    @Query(
        "SELECT * FROM messages WHERE fingerprint = :fingerprint " +
            "AND receivedAt BETWEEN :from AND :to AND id != :excludeId ORDER BY receivedAt LIMIT 1",
    )
    suspend fun findByFingerprintExcluding(
        fingerprint: String,
        from: Long,
        to: Long,
        excludeId: Long,
    ): MessageEntity?

    /** 补偿扫描：仍需转发（未成功）的记录 */
    @Query("SELECT * FROM messages WHERE status IN ('PENDING', 'FAILED')")
    suspend fun getUnforwarded(): List<MessageEntity>

    /**
     * 定向去重：只删 systemSmsId 非空且重复的组，每组保留 MIN(id)。
     * systemSmsId 为 NULL 的历史行一律不动（避免误删）。
     */
    @Query(
        "DELETE FROM messages WHERE systemSmsId IS NOT NULL " +
            "AND id NOT IN (SELECT MIN(id) FROM messages WHERE systemSmsId IS NOT NULL GROUP BY systemSmsId)",
    )
    suspend fun deleteDuplicateBySystemId(): Int

    @Query("DELETE FROM messages")
    suspend fun clearAll()
}

@Dao
interface RuleDao {
    @Insert
    suspend fun insert(rule: RuleEntity): Long

    @Update
    suspend fun update(rule: RuleEntity)

    @Query("DELETE FROM rules WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM rules ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<RuleEntity>>

    @Query("SELECT * FROM rules WHERE enabled = 1")
    suspend fun getEnabled(): List<RuleEntity>
}
