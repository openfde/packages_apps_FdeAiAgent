package com.fde.aiagent.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 任务执行表（agent_run）—— Agent 应用与普通聊天应用最大的区别。
 *
 * 一次用户请求可以触发一个 Agent Run：请求经过「规划 → Skill/AppFunction 执行 → 汇总」，
 * 期间所有状态迁移（[com.fde.aiagent.data.db.entity.AgentEventEntity]）都归属到一条
 * [AgentRunEntity] 上。这样既能按会话回放历史，也能按某一次执行单独复盘。
 *
 * @property provider 本次执行所选的供应商 / 模型（形如 `deepseek/deepseek-chat`）。
 * @property status 执行终态：RUNNING / SUCCESS / FAILED / ANSWERED（直接回答）等。
 * @property skills 实际执行到的 Skill id（逗号分隔）或直接调用的 AppFunction id。
 * @property planLabel 规划节点的结果文案（如「选择 Skill: gallery」）。
 */
@Entity(
    tableName = "agent_run",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("conversationId")],
)
data class AgentRunEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val conversationId: Long,
    val prompt: String,
    val provider: String?,
    val startTime: Long,
    val endTime: Long? = null,
    val status: String,
    val summary: String? = null,
    val skills: String? = null,
    val planLabel: String? = null,
)
