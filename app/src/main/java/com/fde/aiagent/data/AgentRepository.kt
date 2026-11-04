package com.fde.aiagent.data

import com.fde.aiagent.data.db.AgentDatabase
import com.fde.aiagent.data.db.entity.AgentEventEntity
import com.fde.aiagent.data.db.entity.AgentRunEntity
import com.fde.aiagent.data.db.entity.ArtifactEntity
import com.fde.aiagent.data.db.entity.ConversationEntity
import com.fde.aiagent.data.db.entity.MessageEntity

/**
 * 会话仓储 —— 在 Room DAO 之上封装会话管理的业务约束：
 *
 *  - 当前会话（未清空）一直保留：应用冷启动时若保存的会话还在则直接恢复，否则建一个新的；
 *  - 每次会话最多保留 [MAX_MESSAGES] 条消息（聊天记录），超出自动裁剪最旧的；
 *  - 单会话执行事件 / 结果文件也设了更大的上限（[MAX_EVENTS] / [MAX_ARTIFACTS]），防止无限膨胀。
 *
 * 所有方法均为 suspend，供 IO 调度器或记录器的单线程写入调度器调用。
 */
class AgentRepository(private val db: AgentDatabase) {

    private val conversationDao = db.conversationDao()
    private val messageDao = db.messageDao()
    private val runDao = db.agentRunDao()
    private val eventDao = db.agentEventDao()
    private val artifactDao = db.artifactDao()

    companion object {
        // ---------------- 上限约束 ----------------

        /** 每次会话最多保留的聊天消息条数（用户 + AI + 工具消息）。 */
        const val MAX_MESSAGES: Int = 100

        /** 每次会话最多保留的执行事件条数（事件粒度很细，给一个更大的兜底）。 */
        const val MAX_EVENTS: Int = 2000

        /** 每次会话最多保留的结果文件条数。 */
        const val MAX_ARTIFACTS: Int = 200

        // ---------------- 角色 / 状态常量 ----------------

        const val ROLE_USER = "user"
        const val ROLE_ASSISTANT = "assistant"
        const val ROLE_TOOL = "tool"
        const val ROLE_SYSTEM = "system"

        const val RUN_RUNNING = "RUNNING"
        const val RUN_SUCCESS = "SUCCESS"
        const val RUN_FAILED = "FAILED"
        const val RUN_ANSWERED = "ANSWERED"

        const val KIND_IMAGE = "IMAGE"
        const val KIND_FILE = "FILE"
        const val KIND_RESULT = "RESULT"

        /** 会话标题默认文案占位（空标题展示时替换为本地化「新会话」）。 */
        const val TITLE_EMPTY = ""
    }

    // ---------------- 会话 ----------------

    /** 会话存在则直接返回，不存在（或已删除）则新建一个并返回；用于冷启动恢复当前会话。 */
    suspend fun restoreOrCreate(savedId: Long): Long {
        if (savedId > 0) {
            conversationDao.getById(savedId)?.let { return it.id }
        }
        return createConversation()
    }

    /** 新建一个会话并返回 id。 */
    suspend fun createConversation(): Long {
        val now = System.currentTimeMillis()
        return conversationDao.insert(
            ConversationEntity(title = TITLE_EMPTY, createdAt = now, updatedAt = now),
        )
    }

    suspend fun getConversation(id: Long): ConversationEntity? = conversationDao.getById(id)

    /** 历史会话列表（最新在前）。 */
    suspend fun listConversations(): List<ConversationEntity> = conversationDao.getAll()

    /** 删除会话（级联删除其消息 / 执行 / 事件 / 结果文件）。 */
    suspend fun deleteConversation(id: Long) {
        conversationDao.deleteById(id)
    }

    // ---------------- 消息 ----------------

    /** 追加一条用户消息并自动命名未命名会话，随后裁剪到 [MAX_MESSAGES]。 */
    suspend fun addUserMessage(conversationId: Long, text: String, attachmentsJson: String?): Boolean {
        val convo = ensureConversation(conversationId) ?: return false
        val now = System.currentTimeMillis()
        val title = convo.title.ifBlank {
            text.trim().replace(Regex("\\s+"), " ").take(24).ifEmpty { "…" }
        }
        messageDao.insert(
            MessageEntity(
                conversationId = conversationId,
                seq = messageDao.maxSeq(conversationId) + 1,
                role = ROLE_USER,
                content = text,
                contentType = "text",
                attachmentsJson = attachmentsJson,
                createdAt = now,
            ),
        )
        conversationDao.update(convo.copy(title = title, updatedAt = now))
        trimMessages(conversationId)
        return true
    }

    /** 追加一条 AI（assistant）消息，随后裁剪到 [MAX_MESSAGES]。 */
    suspend fun addAssistantMessage(
        conversationId: Long,
        text: String,
        failed: Boolean = false,
    ): Boolean {
        val convo = ensureConversation(conversationId) ?: return false
        val now = System.currentTimeMillis()
        messageDao.insert(
            MessageEntity(
                conversationId = conversationId,
                seq = messageDao.maxSeq(conversationId) + 1,
                role = ROLE_ASSISTANT,
                content = text,
                contentType = "text",
                failed = failed,
                createdAt = now,
            ),
        )
        conversationDao.update(convo.copy(updatedAt = now))
        trimMessages(conversationId)
        return true
    }

    /** 追加一条工具（tool）摘要消息，随后裁剪到 [MAX_MESSAGES]。 */
    suspend fun addToolMessage(conversationId: Long, text: String, runId: Long? = null): Boolean {
        val convo = ensureConversation(conversationId) ?: return false
        val now = System.currentTimeMillis()
        messageDao.insert(
            MessageEntity(
                conversationId = conversationId,
                seq = messageDao.maxSeq(conversationId) + 1,
                role = ROLE_TOOL,
                content = text,
                contentType = "tool",
                createdAt = now,
            ),
        )
        conversationDao.update(convo.copy(updatedAt = now))
        trimMessages(conversationId)
        return true
    }

    suspend fun listMessages(conversationId: Long): List<MessageEntity> =
        messageDao.listByConversation(conversationId)

    /** 某会话的消息条数（历史下拉里展示用）。 */
    suspend fun countMessages(conversationId: Long): Int = messageDao.count(conversationId)

    /** 裁剪消息：只保留最新 [MAX_MESSAGES] 条。 */
    private suspend fun trimMessages(conversationId: Long) {
        val max = messageDao.maxSeq(conversationId)
        if (max > MAX_MESSAGES) {
            messageDao.deleteBefore(conversationId, max - MAX_MESSAGES + 1)
        }
    }

    // ---------------- Agent Run（任务执行） ----------------

    /** 开始一次执行：写入 RUNNING 状态的 run 记录，返回 runId。 */
    suspend fun startRun(
        conversationId: Long,
        prompt: String,
        provider: String?,
        skills: String? = null,
        planLabel: String? = null,
    ): Long {
        val now = System.currentTimeMillis()
        return runDao.insert(
            AgentRunEntity(
                conversationId = conversationId,
                prompt = prompt,
                provider = provider,
                startTime = now,
                status = RUN_RUNNING,
                skills = skills,
                planLabel = planLabel,
            ),
        )
    }

    /** 更新某次执行的附加信息（执行的 skill / 规划文案）。 */
    suspend fun updateRunInfo(runId: Long, skills: String? = null, planLabel: String? = null) {
        val run = runDao.getById(runId) ?: return
        runDao.update(
            run.copy(
                skills = skills?.takeIf { it.isNotBlank() } ?: run.skills,
                planLabel = planLabel?.takeIf { it.isNotBlank() } ?: run.planLabel,
            ),
        )
    }

    /** 结束一次执行：写终态、汇总、结束时间，并顺手触摸会话。 */
    suspend fun finishRun(runId: Long, status: String, summary: String?) {
        val run = runDao.getById(runId) ?: return
        val now = System.currentTimeMillis()
        runDao.update(run.copy(endTime = now, status = status, summary = summary))
        conversationDao.getById(run.conversationId)?.let { c ->
            conversationDao.update(c.copy(updatedAt = now))
        }
    }

    suspend fun listRuns(conversationId: Long) = runDao.listByConversation(conversationId)

    // ---------------- 执行事件 ----------------

    /** 追加一条执行事件；seq 在单线程写入器上自动递增，保证会话内有序而且跨进程不冲突。 */
    suspend fun addEvent(event: AgentEventEntity): Boolean {
        if (event.conversationId <= 0) return false
        eventDao.insert(event.copy(seq = eventDao.maxSeq(event.conversationId) + 1))
        trimEvents(event.conversationId)
        return true
    }

    suspend fun listEvents(conversationId: Long, limit: Int = Int.MAX_VALUE): List<AgentEventEntity> =
        if (limit >= Int.MAX_VALUE) eventDao.listByConversation(conversationId)
        else eventDao.listLast(conversationId, limit)

    suspend fun listEventsByRun(runId: Long) = eventDao.listByRun(runId)

    /** 裁剪事件：只保留最新 [MAX_EVENTS] 条。 */
    private suspend fun trimEvents(conversationId: Long) {
        val max = eventDao.maxSeq(conversationId)
        if (max > MAX_EVENTS) {
            eventDao.deleteBefore(conversationId, max - MAX_EVENTS + 1)
        }
    }

    // ---------------- 结果文件（artifact） ----------------

    /** 追加一条结果文件记录（同一会话同一路径只保留最新一条，避免重复）。 */
    suspend fun addArtifact(artifact: ArtifactEntity): Boolean {
        if (artifact.conversationId <= 0) return false
        if (artifact.path != null && artifactDao.findIdByPath(artifact.conversationId, artifact.path) != null) {
            return false
        }
        artifactDao.insert(artifact)
        artifactDao.trim(artifact.conversationId, MAX_ARTIFACTS)
        return true
    }

    suspend fun listArtifacts(conversationId: Long) =
        artifactDao.listByConversation(conversationId)

    // ---------------- 内部辅助 ----------------

    /** 会话必须存在才继续记录；会话被删除过则直接放弃本次写入。 */
    private suspend fun ensureConversation(id: Long): ConversationEntity? =
        if (id > 0) conversationDao.getById(id) else null
}
