package com.fde.aiagent.data

import android.content.Context
import com.fde.aiagent.ai.PreparedAttachment
import com.fde.aiagent.data.db.AgentDatabase
import com.fde.aiagent.data.db.entity.AgentEventEntity
import com.fde.aiagent.data.db.entity.ArtifactEntity
import com.fde.aiagent.execution.AgentEvent
import com.fde.aiagent.execution.ExecutionListener
import com.fde.aiagent.execution.FlowNodeKind
import com.google.gson.Gson
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 会话持久化记录器 —— 桥接执行流水线与本地数据库。
 *
 * 作为 [ExecutionListener] 挂在 [com.fde.aiagent.execution.ExecutionBus] 上：
 *  - 规格层广播的每一个 [AgentEvent] 都会被写成一条 [AgentEventEntity]（事件记录机制）；
 *  - [AgentEvent.UserMessage] → 写入 user 消息；
 *  - [AgentEvent.Answered] / FlowFinished / FlowFailed → 写入 assistant 消息并结束
 *    [com.fde.aiagent.data.db.entity.AgentRunEntity]；
 *  - 工具执行摘要（协调器调用 [recordToolSummary]）→ 写入 tool 消息；
 *  - 从结果文本里抽取绝对路径 → 写入 [com.fde.aiagent.data.db.entity.ArtifactEntity] 结果文件表。
 *
 * 所有数据库写入都投递到一个**单线程写入调度器**上串行执行，从而保证同一会话内
 * 消息 / 事件的 seq 严格单调、跨进程重启也不冲突。记录失败绝不向外抛出，不影响执行流水线。
 */
class AgentRecorder(context: Context) : ExecutionListener {

    private val repo = AgentRepository(AgentDatabase.get(context))

    /** 所有 DB 写操作串行的单线程调度器（守护线程）。 */
    private val writeDispatcher = Executors.newSingleThreadExecutor { r ->
        Thread(r, "agent-db").apply { isDaemon = true }
    }.asCoroutineDispatcher()

    private val scope = CoroutineScope(writeDispatcher + SupervisorJob())

    /** 当前正在记录的会话 / 执行（同一时刻最多一个 run，由协调器保证）。 */
    @Volatile
    private var activeConversationId: Long = 0L

    @Volatile
    private var activeRunId: Long = 0L

    private val gson = Gson()

    /** 切换当前记录的会话（历史切换 / 冷启动恢复后调用）。 */
    fun setConversation(conversationId: Long) {
        activeConversationId = conversationId
    }

    /**
     * 开始记录一次执行（协调器在发布任何事件**之前**调用）。
     * 写入 RUNNING 状态的 [com.fde.aiagent.data.db.entity.AgentRunEntity] 并返回 runId；
     * 之后所有事件都会挂到这次 run 上。
     */
    suspend fun beginRun(conversationId: Long, prompt: String, provider: String?): Long =
        withContext(writeDispatcher) {
            activeConversationId = conversationId
            val runId = repo.startRun(conversationId, prompt, provider)
            activeRunId = runId
            runId
        }

    /** 记录本次执行实际用到的 skil id（逗号分隔）或直接调用的 AppFunction id。 */
    fun updateRunSkills(skills: String?) {
        val r = activeRunId
        if (r <= 0) return
        scope.launch { runCatching { repo.updateRunInfo(r, skills = skills) } }
    }

    /** 记录一条工具执行摘要（Skill / AppFunction 的结果）到 tool 消息。 */
    fun recordToolSummary(text: String) {
        val c = activeConversationId
        val r = activeRunId
        if (c <= 0 || text.isBlank()) return
        scope.launch {
            runCatching { repo.addToolMessage(c, text, r.takeIf { it > 0 }) }
        }
    }

    override fun onEvent(event: AgentEvent) {
        val c = activeConversationId
        if (c <= 0) return
        when (event) {
            is AgentEvent.FlowStarted -> recordEvent(c, event)

            is AgentEvent.UserMessage -> {
                recordEvent(c, event, text = event.text)
                val attachmentsJson = attachmentsToJson(event.attachments)
                scope.launch {
                    runCatching { repo.addUserMessage(c, event.text, attachmentsJson) }
                }
            }

            is AgentEvent.NodeStarted -> recordEvent(c, event, event.node.id, event.node.label, event.node.kind, event.node.status.name, event.node.output)

            is AgentEvent.NodeFinished -> {
                recordEvent(c, event, event.node.id, event.node.label, event.node.kind, event.node.status.name, event.node.output)
            }

            is AgentEvent.NodeSkipped -> {
                // 被跳过的流程不落库（面板也不展示，见 SvgStateRenderer），避免历史里出现无关流程噪音
                // （历史库中可能还留有旧数据，回放时 renderer 会将其从节点表移除）
            }

            is AgentEvent.NodeFailed -> recordEvent(c, event, event.node.id, event.node.label, event.node.kind, event.node.status.name, event.error)

            is AgentEvent.Logged -> recordEvent(c, event, text = event.text)

            is AgentEvent.Answered -> {
                recordEvent(c, event, text = event.text)
                finishAsAssistant(event.text, failed = false, status = AgentRepository.RUN_ANSWERED)
            }

            is AgentEvent.FlowFinished -> {
                recordEvent(c, event, text = event.summary)
                finishAsAssistant(event.summary, failed = false, status = AgentRepository.RUN_SUCCESS)
            }

            is AgentEvent.FlowFailed -> {
                recordEvent(c, event, text = event.error)
                finishAsAssistant(event.error, failed = true, status = AgentRepository.RUN_FAILED)
            }
        }
    }

    // ---------------- 事件落库 ----------------

    private fun recordEvent(
        conversationId: Long,
        event: AgentEvent,
        nodeId: String? = null,
        nodeLabel: String? = null,
        nodeKind: FlowNodeKind? = null,
        nodeStatus: String? = null,
        text: String? = null,
    ) {
        val r = activeRunId
        val type = event::class.simpleName ?: event.javaClass.simpleName
        scope.launch {
            runCatching {
                repo.addEvent(
                    AgentEventEntity(
                        runId = r.takeIf { it > 0 },
                        conversationId = conversationId,
                        seq = 0, // 由仓库在单线程写入器上自增
                        eventType = type,
                        nodeId = nodeId,
                        nodeLabel = nodeLabel,
                        nodeKind = nodeKind?.name,
                        nodeStatus = nodeStatus,
                        text = text,
                        createdAt = System.currentTimeMillis(),
                    ),
                )
            }
        }
    }

    /** 一条 AI（assistant）消息 + 结束 run + 抽取结果文件 + 复位。 */
    private fun finishAsAssistant(text: String, failed: Boolean, status: String) {
        val c = activeConversationId
        val r = activeRunId
        if (c <= 0) return
        scope.launch {
            runCatching { repo.addAssistantMessage(c, text, failed) }
            if (r > 0) {
                runCatching { repo.finishRun(r, status, text) }
                extractArtifacts(c, r, text)
            }
            activeRunId = 0L
        }
    }

    // ---------------- 附件 / 结果文件 ----------------

    private fun attachmentsToJson(attachments: List<PreparedAttachment>): String? {
        if (attachments.isEmpty()) return null
        val arr = attachments.map { att ->
            mapOf(
                "name" to att.name,
                "mime" to (att.mimeType ?: ""),
                "isImage" to att.isImage,
            )
        }
        return runCatching { gson.toJson(arr) }.getOrNull()
    }

    private val IMAGE_EXTS = setOf(
        "png", "jpg", "jpeg", "gif", "webp", "bmp", "heic", "heif",
    )

    /** 从结果文本中抽取绝对路径作为结果文件记录（图片 / 文件）。 */
    private fun extractArtifacts(conversationId: Long, runId: Long, text: String) {
        for (m in PATH_REGEX.findAll(text)) {
            val path = m.value.trimEnd('.')
            val name = path.substringAfterLast('/')
            if (name.isEmpty()) continue
            val ext = name.substringAfterLast('.', "").lowercase()
            val kind = if (ext in IMAGE_EXTS) AgentRepository.KIND_IMAGE else AgentRepository.KIND_FILE
            scope.launch {
                runCatching {
                    repo.addArtifact(
                        ArtifactEntity(
                            conversationId = conversationId,
                            runId = runId,
                            kind = kind,
                            name = name,
                            path = path,
                            mimeType = guessMime(ext),
                            description = "Agent 执行产生 / 引用的结果文件",
                            createdAt = System.currentTimeMillis(),
                        ),
                    )
                }
            }
        }
    }

    private fun guessMime(ext: String): String? = when (ext) {
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "bmp" -> "image/bmp"
        "txt", "md" -> "text/plain"
        "pdf" -> "application/pdf"
        "json" -> "application/json"
        "csv" -> "text/csv"
        else -> null
    }

    companion object {
        /** 匹配以 /storage、/sdcard、/mnt、/data 开头的绝对路径。 */
        private val PATH_REGEX = Regex("/(?:storage|sdcard|mnt|data)(?:/[^\\s,，;；:：'\"“”‘’()〔〕【】\\[\\]]*)+")
    }
}
