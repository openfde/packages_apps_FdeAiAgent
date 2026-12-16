package com.fde.aiagent.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 结果文件表（artifact）。
 *
 * Agent 的结果不应该只存在聊天消息里：执行过程中产生 / 引用的文件（图片编辑结果、新建文件、
 * 找到的匹配文件、目标路径等）会以独立的行持久化，便于按会话 / 按执行追溯「这次运行产出了
 * 哪些结果文件」，也便于将来做结果侧边栏、文件跳转等能力。
 *
 * @property kind 结果类别：IMAGE（图片）/ FILE（文件）/ RESULT（其它结果摘要）等。
 * @property path 结果文件的绝对路径（文件类的核心字段）。
 * @property description 来源说明（如「编辑图片输出」）。
 */
@Entity(
    tableName = "artifact",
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
data class ArtifactEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val conversationId: Long,
    val runId: Long? = null,
    val kind: String,
    val name: String,
    val path: String? = null,
    val mimeType: String? = null,
    val size: Long? = null,
    val description: String? = null,
    val createdAt: Long,
)
