package com.fde.aiagent.ai

import android.net.Uri

/**
 * 用户在输入框附带的文件 / 图片（UI 层模型）。
 *
 * 仅描述「用户选了哪个文件」，用于输入框附件条的预览、移除与计数。
 * 真正「读出来发给模型」的内容（图片 base64、文本文件内容等）由
 * [AgentCoordinator] 在启动任务时通过 [prepare] 转成 [PreparedAttachment]，
 * 避免在 UI 线程做 IO / 位图解码。
 */
data class Attachment(
    /** 显示名（含扩展名）。 */
    val name: String,
    /** MIME 类型（可能为空）。 */
    val mimeType: String,
    /** content:// URI（用于预览；open 文档授予的读取权限已持久化）。 */
    val uri: Uri,
    /** true = 图片（走多模态 image 通道）；false = 普通文件。 */
    val isImage: Boolean,
    /** 文件大小（字节，未知为 0）。 */
    val size: Long = 0,
) {
    val kindLabel: String get() = if (isImage) "image" else "file"
}

/** 已准备好发送给模型的一条附件内容。 */
data class PreparedAttachment(
    val name: String,
    val mimeType: String,
    val isImage: Boolean,
    /** 图片：形如 data:image/jpeg;base64,xxxxx（压缩后的缩图）。 */
    val dataUri: String? = null,
    /** 文本类文件读出的内容（UTF-8，截断到 [MAX_TEXT_READ]）。 */
    val textContent: String? = null,
    /** 二进制 / 无法读取的文件说明（文件名 / 类型 / 大小）。 */
    val note: String = "",
) {
    /** 发送给 OpenAI 兼容协议用的文本片段（文件内容或二进制说明）。 */
    val textPart: String?
        get() = textContent ?: note.takeIf { it.isNotBlank() }
}

/** 附件相关的尺寸 / 读取上限常量。 */
const val MAX_IMAGE_DIM = 1280
const val MAX_TEXT_READ = 256 * 1024
const val BASE64_PREFIX = "data:image/jpeg;base64,"
