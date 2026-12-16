package com.fde.aiagent.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 会话表（conversation）。
 *
 * 一条记录代表一个独立的聊天会话。用户每发起一个新的「新会话」或从历史里点选一个会话，
 * 都会对应这里的唯一一行；后续的用户消息 / AI 回复 / 工具消息 / 执行事件 / 执行结果
 * 都以 [ConversationEntity.id] 作为归属。未显式删除的会话会一直保留。
 *
 * @property title 会话标题：取第一条用户消息的前若干字符；未命名前为空字符串（展示时用默认文案）。
 * @property createdAt 会话创建时间（epoch 毫秒）。
 * @property updatedAt 会话最后活跃时间（epoch 毫秒），历史会话列表按它倒序排列。
 */
@Entity(
    tableName = "conversation",
    indices = [Index("updatedAt")],
)
data class ConversationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
)
