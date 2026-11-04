package com.fde.aiagent.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.fde.aiagent.data.db.entity.AgentRunEntity

/** 任务执行表 DAO。 */
@Dao
interface AgentRunDao {

    @Insert
    suspend fun insert(run: AgentRunEntity): Long

    @Update
    suspend fun update(run: AgentRunEntity)

    @Query("SELECT * FROM agent_run WHERE id = :id")
    suspend fun getById(id: Long): AgentRunEntity?

    /** 某会话下的执行记录，按开始时间倒序（最新在前）。 */
    @Query("SELECT * FROM agent_run WHERE conversationId = :conversationId ORDER BY startTime DESC")
    suspend fun listByConversation(conversationId: Long): List<AgentRunEntity>

    @Query("DELETE FROM agent_run WHERE conversationId = :conversationId")
    suspend fun clear(conversationId: Long)
}
