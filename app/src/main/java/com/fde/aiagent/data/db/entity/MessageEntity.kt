package com.fde.aiagent.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 消息表（message）。
 *
 * 保存用户消息（user）、AI 消息（assistant）和工具消息（tool）：
 *  - `user` —— 用户发给智能体的一句话 / 多模态指令；
 *  - `assistant` —— 模型的最终回复（直接回答 / 流程汇总 / 失败原因）；
 *  - `tool` —— 工具执行轨迹（Skill 执行结果、AppFunction 调用结果等）的摘要。
 *
 * 每次会话最多保留 [com.fde.aiagent.data.AgentRepository.MAX_MESSAGES] 条消息，
 * 超出后自动裁剪最旧的消息（见 `trimMessages`）。
 *
 * @property seq 会话内的消息序号（从 1 递增），用于有序排列与裁剪。
 * @property attachmentsJson 附件摘要（JSON 数组：文件名 / mime / 大小等），仅 user 消息会有。
 * @property failed 该条是否对应一次失败的流程（AI 回复时的错误提示）。
 */
@Entity(
    tableName = "message",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("conversationId"), Index(value = ["conversationId", "seq"])],
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val conversationId: Long,
    val seq: Int,
    val role: String,
    val content: String,
    val contentType: String? = null,
    val attachmentsJson: String? = null,
    val failed: Boolean = false,
    val createdAt: Long,
)
