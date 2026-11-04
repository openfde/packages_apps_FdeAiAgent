package com.fde.aiagent.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.fde.aiagent.data.db.entity.ArtifactEntity

/** 结果文件表 DAO。 */
@Dao
interface ArtifactDao {

    @Insert
    suspend fun insert(artifact: ArtifactEntity): Long

    /** 某会话下的结果文件，按时间倒序（最新在前）。 */
    @Query("SELECT * FROM artifact WHERE conversationId = :conversationId ORDER BY createdAt DESC LIMIT :limit")
    suspend fun listByConversation(conversationId: Long, limit: Int = 200): List<ArtifactEntity>

    /** 某会话下是否已有同一路径的结果记录（用于去重）。 */
    @Query("SELECT id FROM artifact WHERE conversationId = :conversationId AND path = :path LIMIT 1")
    suspend fun findIdByPath(conversationId: Long, path: String): Long?

    /** 某次执行的结果文件。 */
    @Query("SELECT * FROM artifact WHERE runId = :runId ORDER BY createdAt DESC")
    suspend fun listByRun(runId: Long): List<ArtifactEntity>

    /** 删除某会话下最旧的记录，只保留最新的 [keepCount] 条。 */
    @Query(
        "DELETE FROM artifact WHERE id IN (" +
            "SELECT id FROM artifact WHERE conversationId = :conversationId " +
            "ORDER BY createdAt DESC LIMIT -1 OFFSET :keepCount)",
    )
    suspend fun trim(conversationId: Long, keepCount: Int): Int

    @Query("DELETE FROM artifact WHERE conversationId = :conversationId")
    suspend fun clear(conversationId: Long)
}
