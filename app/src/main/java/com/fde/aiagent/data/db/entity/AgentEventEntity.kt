package com.fde.aiagent.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 执行事件表（agent_event）。
 *
 * 采用事件记录机制，而不是只保存最终执行状态：规格层（[com.fde.aiagent.execution.AgentEvent]）
 * 上广播的每一个事件都会原样落到这一行（FlowStarted / UserMessage / NodeStarted /
 * NodeFinished / NodeSkipped / NodeFailed / Logged / Answered / FlowFinished / FlowFailed），
 * 从而支持：
 *  - 按 runId 复盘某一次执行的完整经过；
 *  - 按会话回放历史聊天（把事件重新喂给 SVG 渲染器即可重建界面）。
 *
 * 事件行 v1 只记录文本快照（节点 id / 名称 / 类型 / 状态 / 输出 / 错误 / 日志），后续版本
 * 需要结构化载荷时再扩展。单会话事件行数设更大上限（[com.fde.aiagent.data.AgentRepository.MAX_EVENTS]），
 * 防止无限膨胀。
 *
 * @property runId 所属的 agent_run id（可为空：历史回放 / 尚未归属 run 的事件）。
 * @property seq 会话内事件序号（从 1 递增），回放时按它升序还原。
 * @property eventType 事件类型（[com.fde.aiagent.execution.AgentEvent] 的子类名）。
 */
@Entity(
    tableName = "agent_event",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = AgentRunEntity::class,
            parentColumns = ["id"],
            childColumns = ["runId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("conversationId"), Index("runId")],
)
data class AgentEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val runId: Long?,
    val conversationId: Long,
    val seq: Int,
    val eventType: String,
    val nodeId: String? = null,
    val nodeLabel: String? = null,
    val nodeKind: String? = null,
    val nodeStatus: String? = null,
    val text: String? = null,
    val createdAt: Long,
)
