package com.fde.aiagent.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.fde.aiagent.data.db.entity.ConversationEntity

/** 会话表 DAO：历史会话列表的增删改查。 */
@Dao
interface ConversationDao {

    @Insert
    suspend fun insert(conversation: ConversationEntity): Long

    @Update
    suspend fun update(conversation: ConversationEntity)

    @Query("SELECT * FROM conversation WHERE id = :id")
    suspend fun getById(id: Long): ConversationEntity?

    /** 全部会话，按最后活跃时间倒序（最新的在前）。 */
    @Query("SELECT * FROM conversation ORDER BY updatedAt DESC, id DESC")
    suspend fun getAll(): List<ConversationEntity>

    @Query("DELETE FROM conversation WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT COUNT(*) FROM conversation")
    suspend fun count(): Int
}
