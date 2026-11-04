package com.fde.aiagent.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.fde.aiagent.data.db.entity.MessageEntity

/** 消息表 DAO。 */
@Dao
interface MessageDao {

    @Insert
    suspend fun insert(message: MessageEntity): Long

    /** 按序号升序返回某会话的全部消息（旧 → 新）。 */
    @Query("SELECT * FROM message WHERE conversationId = :conversationId ORDER BY seq ASC")
    suspend fun listByConversation(conversationId: Long): List<MessageEntity>

    /** 返回某会话最新的 [limit] 条消息（旧 → 新）。 */
    @Query("SELECT * FROM message WHERE conversationId = :conversationId ORDER BY seq DESC LIMIT :limit")
    suspend fun listLast(conversationId: Long, limit: Int): List<MessageEntity>

    @Query("SELECT COUNT(*) FROM message WHERE conversationId = :conversationId")
    suspend fun count(conversationId: Long): Int

    @Query("SELECT COALESCE(MAX(seq), 0) FROM message WHERE conversationId = :conversationId")
    suspend fun maxSeq(conversationId: Long): Int

    /** 删除序号 < [keepFrom] 的消息（用于裁剪超出上限的旧消息）。 */
    @Query("DELETE FROM message WHERE conversationId = :conversationId AND seq < :keepFrom")
    suspend fun deleteBefore(conversationId: Long, keepFrom: Int)

    @Query("DELETE FROM message WHERE conversationId = :conversationId")
    suspend fun clear(conversationId: Long)
}
