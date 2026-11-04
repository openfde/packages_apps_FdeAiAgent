package com.fde.aiagent.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.fde.aiagent.data.db.entity.AgentEventEntity

/** 执行事件表 DAO。 */
@Dao
interface AgentEventDao {

    @Insert
    suspend fun insert(event: AgentEventEntity): Long

    /** 某会话下的全部事件，按序号升序（旧 → 新），用于回放 / 复盘。 */
    @Query("SELECT * FROM agent_event WHERE conversationId = :conversationId ORDER BY seq ASC")
    suspend fun listByConversation(conversationId: Long): List<AgentEventEntity>

    /** 某会话下最新的 [limit] 条事件（旧 → 新）。 */
    @Query(
        "SELECT * FROM agent_event WHERE conversationId = :conversationId " +
            "ORDER BY seq DESC LIMIT :limit",
    )
    suspend fun listLast(conversationId: Long, limit: Int): List<AgentEventEntity>

    /** 某一次执行（runId）下的全部事件。 */
    @Query("SELECT * FROM agent_event WHERE runId = :runId ORDER BY seq ASC")
    suspend fun listByRun(runId: Long): List<AgentEventEntity>

    @Query("SELECT COALESCE(MAX(seq), 0) FROM agent_event WHERE conversationId = :conversationId")
    suspend fun maxSeq(conversationId: Long): Int

    /** 删除序号 < [keepFrom] 的事件（防止单会话事件无限膨胀）。 */
    @Query("DELETE FROM agent_event WHERE conversationId = :conversationId AND seq < :keepFrom")
    suspend fun deleteBefore(conversationId: Long, keepFrom: Int)

    @Query("DELETE FROM agent_event WHERE conversationId = :conversationId")
    suspend fun clear(conversationId: Long)
}
