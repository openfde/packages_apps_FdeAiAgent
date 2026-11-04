package com.fde.aiagent.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.fde.aiagent.data.db.dao.AgentEventDao
import com.fde.aiagent.data.db.dao.AgentRunDao
import com.fde.aiagent.data.db.dao.ArtifactDao
import com.fde.aiagent.data.db.dao.ConversationDao
import com.fde.aiagent.data.db.dao.MessageDao
import com.fde.aiagent.data.db.entity.AgentEventEntity
import com.fde.aiagent.data.db.entity.AgentRunEntity
import com.fde.aiagent.data.db.entity.ArtifactEntity
import com.fde.aiagent.data.db.entity.ConversationEntity
import com.fde.aiagent.data.db.entity.MessageEntity

/**
 * 应用级 Room 数据库（持久化历史会话）。
 *
 * 五张表：
 *  - [ConversationEntity]：会话表 —— 一条记录就是一个独立聊天会话；
 *  - [MessageEntity]：消息表 —— 用户 / AI / 工具消息；
 *  - [AgentRunEntity]：任务执行表 —— 一次用户请求 = 一次 Agent Run；
 *  - [AgentEventEntity]：执行事件表 —— 事件记录机制（不只保存最终状态，便于回放复盘）；
 *  - [ArtifactEntity]：结果文件表 —— Agent 的产出文件不只在聊天消息里。
 *
 * v1 先以 `fallbackToDestructiveMigration` 兜底（尚无需要迁移的历史数据），
 * 后续版本新增字段时再补 Migration。
 */
@Database(
    entities = [
        ConversationEntity::class,
        MessageEntity::class,
        AgentRunEntity::class,
        AgentEventEntity::class,
        ArtifactEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class AgentDatabase : RoomDatabase() {

    abstract fun conversationDao(): ConversationDao

    abstract fun messageDao(): MessageDao

    abstract fun agentRunDao(): AgentRunDao

    abstract fun agentEventDao(): AgentEventDao

    abstract fun artifactDao(): ArtifactDao

    companion object {
        private const val DB_NAME = "fde_ai_agent.db"

        @Volatile
        private var instance: AgentDatabase? = null

        fun get(context: Context): AgentDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AgentDatabase::class.java,
                    DB_NAME,
                ).fallbackToDestructiveMigration().build().also { instance = it }
            }
    }
}
