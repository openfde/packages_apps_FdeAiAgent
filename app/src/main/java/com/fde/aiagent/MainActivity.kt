package com.fde.aiagent

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ArrayAdapter
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import com.fde.aiagent.ai.AiConfig
import com.fde.aiagent.ai.AiProvider
import com.fde.aiagent.ai.Attachment
import com.fde.aiagent.data.AgentRepository
import com.fde.aiagent.data.db.AgentDatabase
import com.fde.aiagent.data.db.entity.ConversationEntity
import com.fde.aiagent.data.db.entity.MessageEntity
import com.fde.aiagent.data.toAgentEvent
import com.fde.aiagent.execution.AgentCoordinator
import com.fde.aiagent.execution.AgentEvent
import com.fde.aiagent.execution.ExecutionListener
import com.fde.aiagent.ui.SvgStateRenderer
import com.fde.aiagent.voice.SherpaVoiceRecognizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * FDE AI Agent —— 五层架构的界面入口。
 *
 *  - 所选 AI 供应商（[com.fde.aiagent.ai.AiClient]，支持 DeepSeek/千问/智谱/Kimi/Gemini/自定义）：
 *    理解意图 + 规划任务；
 *  - Skill（[com.fde.aiagent.skill.SkillRegistry] / [com.fde.aiagent.skill.SkillEngine]）：
 *    可复用的多步骤流程（assets/skills/&lt;id&gt;/SKILL.md）；
 *  - AppFunctions（[com.fde.aiagent.appfunctions.AppFunctionCatalog] /
 *    [com.fde.aiagent.appfunctions.AppFunctionDispatcher]）：调用应用暴露的真实功能；
 *  - 权限与执行层（[com.fde.aiagent.execution.PermissionGuard] / AgentCoordinator)：
 *    统一的安全把关；
 *  - SVG 状态面板（[SvgStateRenderer]，
 *    res/layout/activity_ai_agent.xml 中的 WebView）：通过统一的执行事件更新
 *    流程节点、运行日志与错误提示。
 *
 * 本 Activity 只负责 UI 与事件订阅，不做任何业务逻辑。
 * 所有用户可见文案均来自 @string/…（中英文 + 深色模式自动适配）。
 */
class MainActivity : Activity(), ExecutionListener {

    private lateinit var renderer: SvgStateRenderer

    private lateinit var chkAutoRun: CheckBox
    private lateinit var btnVoiceInput: Button
    private lateinit var tvVoiceStatus: TextView
    private lateinit var editPrompt: EditText
    private lateinit var tvLog: TextView
    private lateinit var svLog: ScrollView
    private lateinit var tvError: TextView
    private lateinit var tvStatus: TextView
    private lateinit var tvModelInfo: TextView
    private lateinit var svgView: WebView
    private lateinit var prefs: SharedPreferences
    private lateinit var coordinator: AgentCoordinator
    private lateinit var btnSend: ImageButton
    private lateinit var attachStrip: HorizontalScrollView
    private lateinit var attachContainer: LinearLayout
    private lateinit var btnSession: ImageButton

    /** Room 会话仓储：历史会话 / 消息 / 执行 / 事件 / 结果文件都持久化在本地。 */
    private lateinit var repo: AgentRepository

    /** 主线程协程作用域：会话恢复 / 历史加载等 UI 侧数据库操作。 */
    private val uiScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    /** 当前活跃会话 id（未清空时一直保留；切换 / 新建后更新并落 SharedPreferences）。 */
    private var currentConversationId: Long = 0L

    /** 会话是否已从本地库恢复完成（恢复完成前禁用发送，避免未归属会话）。 */
    private var sessionReady: Boolean = false

    /** 会话管理下拉面板（PopupWindow），null 表示未显示。 */
    private var sessionPopup: PopupWindow? = null

    /** 已选择、等待随指令一起发送的附件（图片 / 文件）。 */
    private val attachments = ArrayList<Attachment>()

    /** 聊天窗口是否仍显示占位文案（第一条消息起清除）。 */
    private var chatEmpty = true

    /** 纯离线中文语音识别（sherpa-onnx，模型内置在 assets）。 */
    private var voiceRecognizer: SherpaVoiceRecognizer? = null

    companion object {
        private const val TAG = "FdeAiAgent"
        private const val PREFS = "fde_ai_agent"
        private const val KEY_PROVIDER = "provider"
        private const val KEY_API = "api_key"
        private const val KEY_MODEL = "model"
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_PROMPT = "prompt"
        private const val KEY_VOICE_AUTORUN = "voice_autorun"
        private const val KEY_ACTIVE_CONVERSATION = "active_conversation"
        private const val REQ_RECORD_AUDIO = 1001
        private const val REQ_CONFIG = 1002
        private const val REQ_PICK_IMAGE = 1003
        private const val REQ_PICK_FILE = 1004

        /** 单次最多附带几个附件。 */
        private const val MAX_ATTACHMENTS = 6

        /** 历史会话回放时，最多回放的事件条数（界面渲染与排序都有限度）。 */
        private const val MAX_REPLAY_EVENTS = 1200


        /** 「打开设置页」下拉可选页面：key -> 显示名资源（与 Settings 的 openSettingsPage 保持一致）。 */
        private val SETTINGS_PAGES = listOf(
            "wifi" to R.string.settings_page_name_wifi,
            "display" to R.string.settings_page_name_display,
            "sound" to R.string.settings_page_name_sound,
            "apps" to R.string.settings_page_name_apps,
            "storage" to R.string.settings_page_name_storage,
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_ai_agent)

        actionBar?.hide()
        renderer = SvgStateRenderer(this)
        prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        repo = AgentRepository(AgentDatabase.get(this))
        chkAutoRun = findViewById(R.id.chkAutoRun)
        btnVoiceInput = findViewById(R.id.btnVoiceInput)
        tvVoiceStatus = findViewById(R.id.tvVoiceStatus)
        editPrompt = findViewById(R.id.editAgentPrompt)
        attachStrip = findViewById(R.id.attachStrip)
        attachContainer = findViewById(R.id.attachContainer)
        btnSend = findViewById(R.id.btnRunAgent)
        tvLog = findViewById(R.id.tvAgentLog)
        svLog = findViewById(R.id.svLog)
        tvError = findViewById(R.id.tvError)
        tvStatus = findViewById(R.id.tvStatus)
        tvModelInfo = findViewById(R.id.tvModelInfo)
        svgView = findViewById(R.id.svgStateView)
        btnSession = findViewById(R.id.btnSession)

        // 设置页选择：wifi/display/sound/apps/storage

        // 恢复上次保存的配置
        editPrompt.setText(prefs.getString(KEY_PROMPT, getString(R.string.default_prompt)))

        // 恢复语音输入配置
        chkAutoRun.isChecked = prefs.getBoolean(KEY_VOICE_AUTORUN, true)

        // 自动运行开关变化即保存
        chkAutoRun.setOnCheckedChangeListener { _, _ -> saveSettings() }

        editPrompt.setOnKeyListener { v, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN) {
                // Enter 发送，Shift+Enter 换行（同 DeepSeek 网页端）
                if (event.isShiftPressed) {
                    false // 交给默认行为插入换行
                } else {
                    runAgent()
                    true
                }
            } else {
                false
            }
        }

        // 输入内容变化时刷新发送按钮可用态（有文字或有附件才可发送）
        editPrompt.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) = updateSendState()
        })

        setupWebView()

        coordinator = AgentCoordinator(this)
        coordinator.addListener(this)

        // 会话管理按钮：下拉 = 新会话 + 历史会话（Room 持久化，未清空时当前会话一直保留）
        btnSession.setOnClickListener { showSessionPopup() }

        // 从本地库恢复上次的当前会话（异步：恢复期间禁用发送）
        restoreSession()

        // 纯离线语音识别：后台预加载 sherpa-onnx 中文模型
        voiceRecognizer = SherpaVoiceRecognizer(this).also { it.load(voiceListener) }

        btnSend.setOnClickListener { runAgent() }
        findViewById<ImageButton>(R.id.btnAttachImage).setOnClickListener { pickImage() }
        findViewById<ImageButton>(R.id.btnAttachFile).setOnClickListener { pickFile() }
        attachStrip.visibility = View.GONE
        updateSendState()
        btnVoiceInput.setOnClickListener { toggleVoiceInput() }
        findViewById<ImageButton>(R.id.btnConfig).setOnClickListener {
            startActivityForResult(
                android.content.Intent(this, ConfigActivity::class.java),
                REQ_CONFIG,
            )
        }


        findViewById<ImageButton>(R.id.btnGrantFunctionPermission).setOnClickListener {
            // 功能说明改为在独立的 FeatureDescActivity 页面展示
            startActivity(android.content.Intent(this, FeatureDescActivity::class.java))
        }
        findViewById<ImageButton>(R.id.btnClearLog).setOnClickListener {
            tvLog.setText(getString(R.string.log_waiting))
            chatEmpty = true
            renderer.reset()
            tvError.visibility = View.GONE
            setStatus(getString(R.string.status_ready), R.color.pc_text_secondary)
            renderSvg()
        }

        refreshModelInfo() // 初始渲染右上角 model 信息
    }

    override fun onResume() {
        super.onResume()
        // 从 ConfigActivity 返回后刷新右上角生效的 provider / model 信息
        refreshModelInfo()
    }

    override fun onDestroy() {
        super.onDestroy()
        coordinator.removeListener(this)
        voiceRecognizer?.release()
        voiceRecognizer = null
        dismissSessionPopup()
        uiScope.cancel()
    }

    // ---------------- 语音输入（完全离线 · sherpa-onnx 中文识别） ----------------

    /** 识别回调（所有回调都在主线程，由 [SherpaVoiceRecognizer] 保证）。 */
    private val voiceListener = object : SherpaVoiceRecognizer.Listener {
        override fun onModelLoading() {
            tvVoiceStatus.text = getString(R.string.voice_model_loading)
        }

        override fun onModelReady() {
            tvVoiceStatus.text = getString(R.string.voice_status_default)
        }

        override fun onModelError(message: String) {
            tvVoiceStatus.text = message
            toast(message)
        }

        override fun onPartial(text: String) {
            tvVoiceStatus.text = if (text.isBlank()) {
                getString(R.string.voice_listening)
            } else {
                getString(R.string.voice_recog_partial, text)
            }
        }

        override fun onResult(text: String) {
            handleRecognized(text)
        }

        override fun onError(message: String) {
            btnVoiceInput.text = getString(R.string.btn_voice_input)
            tvVoiceStatus.text = message
            toast(message)
        }
    }

    /** 麦克风按钮：模型就绪后点击开始录音识别；再点一次停止并输出整句结果。 */
    private fun toggleVoiceInput() {
        val recognizer = voiceRecognizer ?: return
        if (recognizer.isRecording()) {
            recognizer.stop()
            btnVoiceInput.text = getString(R.string.btn_voice_input)
            tvVoiceStatus.text = getString(R.string.voice_recognizing)
            return
        }
        if (recognizer.isLoading() || !recognizer.isReady()) {
            val msg = getString(R.string.voice_model_not_ready)
            tvVoiceStatus.text = msg
            toast(msg)
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_RECORD_AUDIO)
            return
        }
        recognizer.start(voiceListener)
        btnVoiceInput.text = getString(R.string.voice_stop_btn)
        tvVoiceStatus.text = getString(R.string.voice_listening)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_RECORD_AUDIO) return
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            val recognizer = voiceRecognizer
            if (recognizer != null && recognizer.isReady()) {
                recognizer.start(voiceListener)
                btnVoiceInput.text = getString(R.string.voice_stop_btn)
                tvVoiceStatus.text = getString(R.string.voice_listening)
            } else {
                val msg = getString(R.string.voice_model_not_ready)
                tvVoiceStatus.text = msg
                toast(msg)
            }
        } else {
            val msg = getString(R.string.voice_no_permission)
            tvVoiceStatus.text = msg
            toast(msg)
        }
    }

    /** 识别出文字：填入指令框，可按需自动运行智能体。 */
    private fun handleRecognized(text: String) {
        if (text.isBlank()) {
            val msg = getString(R.string.voice_no_match)
            tvVoiceStatus.text = msg
            toast(msg)
            return
        }
        editPrompt.setText(text)
        editPrompt.setSelection(text.length)
        tvVoiceStatus.text = getString(R.string.voice_recognized, text)
        if (chkAutoRun.isChecked) {
            // 自动运行：runAgent 里会把问题加入聊天窗口
            runAgent()
        } else {
            appendChatUser(text)
            toast(getString(R.string.voice_recognized_confirm))
        }
    }

    /** 读取共享配置，同步右上角 model 信息（AI 配置在 ConfigActivity 编辑）。 */
    private fun refreshModelInfo() {
        val provider = AiProvider.fromId(prefs.getString(KEY_PROVIDER, AiProvider.DEEPSEEK.id) ?: "")
            ?: AiProvider.DEEPSEEK
//        val model = prefs.getString(KEY_MODEL, "")?.trim().takeIf { it.isNotEmpty() }
//            ?: provider.defaultModel
//        tvModelInfo.text = getString(R.string.model_info_format, provider.id, model)
    }

    private fun collectConfig(): AiConfig = AiConfig(
        providerId = prefs.getString(KEY_PROVIDER, AiProvider.DEEPSEEK.id) ?: AiProvider.DEEPSEEK.id,
        apiKey = prefs.getString(KEY_API, "") ?: "",
        baseUrl = prefs.getString(KEY_BASE_URL, "") ?: "",
        model = prefs.getString(KEY_MODEL, "") ?: "",
    )

    // ---------------- 智能体 ----------------

    private fun runAgent() {
        if (!sessionReady) {
            toast(getString(R.string.session_not_ready_toast))
            return
        }
        val cfg = collectConfig()
        val prompt = editPrompt.text.toString().trim()
        saveSettings()

        if (cfg.apiKey.isEmpty()) {
            toast(getString(R.string.toast_select_provider))
            return
        }
//        if (cfg.provider() == AiProvider.CUSTOM && cfg.resolvedBaseUrl().isEmpty()) {
//            toast(getString(R.string.toast_fill_custom_base_url))
//            return
//        }
        if (prompt.isEmpty() && attachments.isEmpty()) {
            toast(getString(R.string.toast_enter_prompt))
            return
        }
        // 取出附件并清空输入区（消息已进入聊天气泡，图片以缩图形式展示）
        val atts = ArrayList(attachments)
        attachments.clear()
        editPrompt.setText("")
        refreshAttachStrip()
        coordinator.runAgent(cfg, prompt, atts)
    }

    // ---------------- 附件：图片 / 文件选择与预览 ----------------

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != Activity.RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            REQ_PICK_IMAGE -> addAttachment(uri, isImage = true)
            REQ_PICK_FILE -> addAttachment(uri, isImage = false)
        }
    }

    /** 打开系统文件选择器挑一张图片（隐藏号码格式来源，兼容各种 ROM）。 */
    private fun pickImage() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
        }
        runCatching { startActivityForResult(intent, REQ_PICK_IMAGE) }.onFailure {
            toast(getString(R.string.toast_no_picker))
        }
    }

    /** 打开系统文件选择器挑一个任意文件。 */
    private fun pickFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        runCatching { startActivityForResult(intent, REQ_PICK_FILE) }.onFailure {
            toast(getString(R.string.toast_no_picker))
        }
    }

    private fun addAttachment(uri: Uri, isImage: Boolean) {
        if (attachments.size >= MAX_ATTACHMENTS) {
            toast(getString(R.string.toast_attach_limit, MAX_ATTACHMENTS))
            return
        }
        // 持久化读取权限（OPEN_DOCUMENT 授予的是临时的，不持久化下次就失效）
        runCatching {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val mime = runCatching { contentResolver.getType(uri) }.getOrNull()
        val name = queryDisplayName(uri) ?: uri.lastPathSegment ?: getString(R.string.attachment_unnamed)
        val size = querySize(uri)
        attachments.add(Attachment(name, mime.orEmpty(), uri, isImage, size))
        refreshAttachStrip()
    }

    private fun queryDisplayName(uri: Uri): String? =
        runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()

    private fun querySize(uri: Uri): Long =
        runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else 0L
            }
        }.getOrNull() ?: 0L

    /** 重建附件预览条：图片显示缩略图，文件显示图标 + 名称/大小，均可单独移除。 */
    private fun refreshAttachStrip() {
        attachContainer.removeAllViews()
        val inflater = LayoutInflater.from(this)
        for (i in attachments.indices) {
            val att = attachments[i]
            val chip = inflater.inflate(R.layout.item_attachment, attachContainer, false)
            val thumb = chip.findViewById<ImageView>(R.id.itemThumb)
            val name = chip.findViewById<TextView>(R.id.itemName)
            val meta = chip.findViewById<TextView>(R.id.itemMeta)
            val remove = chip.findViewById<ImageButton>(R.id.itemRemove)

            if (att.isImage) {
                runCatching { thumb.setImageURI(att.uri) }
                thumb.setPadding(0, 0, 0, 0)
            } else {
                thumb.setImageResource(R.drawable.ic_file)
            }
            name.text = att.name
            meta.text = getString(R.string.attachment_meta_format, att.kindLabel, formatSize(att.size))
            remove.setOnClickListener { v ->
                val idx = attachContainer.indexOfChild(chip)
                attachments.removeAt(if (idx >= 0) idx else attachments.size - 1)
                refreshAttachStrip()
            }
            attachContainer.addView(chip)
        }
        attachStrip.visibility = if (attachments.isEmpty()) View.GONE else View.VISIBLE
        updateSendState()
    }

    /** DeepSeek 风格：有文字或附件时发送按钮可用，否则置灰。 */
    private fun updateSendState() {
        val hasContent = editPrompt.text.toString().isNotBlank() || attachments.isNotEmpty()
        btnSend.isEnabled = sessionReady && hasContent
    }

    private fun formatSize(bytes: Long): String {
        if (bytes <= 0) return getString(R.string.file_size_unknown)
        val kb = bytes / 1024.0
        return when {
            kb >= 1024 -> String.format("%.1f MB", kb / 1024)
            kb >= 1 -> String.format("%.1f KB", kb)
            else -> getString(R.string.file_size_b, bytes)
        }
    }

    // ---------------- 执行事件订阅（统一入口） ----------------

    override fun onEvent(event: AgentEvent) {
        runOnUiThread { handleEvent(event) }
    }

    private fun handleEvent(event: AgentEvent) {
        when (event) {
            is AgentEvent.FlowStarted -> {
                // 保留之前的结果：交由 renderer 提交上一轮面板并开启新的一轮
                renderer.onEvent(event)
                tvError.visibility = View.GONE
                setStatus(getString(R.string.status_executing), R.color.pc_warning)
                renderSvg()
            }

            is AgentEvent.UserMessage -> {
                // 聊天窗口：显示用户问题，再展示后续的 AI 回复
                renderer.onEvent(event)
                appendChatUser(event.text)
                renderSvg()
            }

            is AgentEvent.Logged -> {
                // 原始运行日志不再进聊天窗口，仅汇入状态面板的日志尾部
                renderer.onEvent(event)
            }

            is AgentEvent.NodeStarted,
            is AgentEvent.NodeFinished,
            is AgentEvent.NodeSkipped,
            is AgentEvent.NodeFailed
            -> {
                renderer.onEvent(event)
                val node = when (event) {
                    is AgentEvent.NodeStarted -> event.node
                    is AgentEvent.NodeFinished -> event.node
                    is AgentEvent.NodeSkipped -> event.node
                    is AgentEvent.NodeFailed -> event.node
                    else -> null
                }
                node?.let { setStatus(getString(R.string.status_executing), R.color.pc_warning) }
                if (event is AgentEvent.NodeFailed) showError(event.error)
                renderSvg()
            }

            is AgentEvent.Answered -> {
                renderer.onEvent(event)
                appendChatAi(event.text)
                setStatus(getString(R.string.status_done), R.color.pc_success)
                renderSvg()
            }

            is AgentEvent.FlowFinished -> {
                renderer.onEvent(event)
                appendChatAi(event.summary)
                setStatus(getString(R.string.status_done), R.color.pc_success)
                renderSvg()
            }

            is AgentEvent.FlowFailed -> {
                renderer.onEvent(event)
                appendChatAi(event.error, failed = true)
                showError(event.error)
                setStatus(getString(R.string.status_failed), R.color.pc_danger)
                renderSvg()
            }
        }
    }

    private fun showError(message: String) {
        tvError.text = message
        tvError.visibility = View.VISIBLE
    }

    private fun setStatus(text: String, colorRes: Int) {
        tvStatus.text = text
        tvStatus.setTextColor(getColor(colorRes))
    }

    private fun renderSvg() {
        // SVG 面板宽度跟随 WebView 视口（CSS px ≈ dp），窗口越宽面板越宽
        val density = resources.displayMetrics.density
        val cssWidth = (svgView.width.toFloat() / density).toInt().coerceAtLeast(320)
        renderer.flowWidth = cssWidth
        val bg = renderer.canvasColor
        val html =
            "<!DOCTYPE html><html><head><meta charset=\"utf-8\">" +
                "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">" +
                "<style>html,body{margin:0;padding:0;background:$bg;}</style></head>" +
                "<body>${renderer.render()}</body></html>"
        svgView.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
    }

    private fun setupWebView() {
        svgView.settings.apply {
            // 内容全部为本地生成的 HTML（baseURL 为 null，无外部加载），
            // 开启 JS 以便渲染完成后精确滚动到底部。
            javaScriptEnabled = true
            defaultTextEncodingName = "utf-8"
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
            @Suppress("DEPRECATION")
            layoutAlgorithm = WebSettings.LayoutAlgorithm.SINGLE_COLUMN
        }
        // SVG 面板内「展开/收起」胶囊 → 主线程切换折叠状态并整体重绘（内容自然向下展开/收起）
        svgView.addJavascriptInterface(
            object : Any() {
                @android.webkit.JavascriptInterface
                fun onFlowToggle(panelId: String, blockKey: String) {
                    runOnUiThread {
                        renderer.toggleBlock(panelId, blockKey)
                        renderSvg()
                    }
                }
            },
            "FdeBridge",
        )
        // 每次渲染完成后可靠地滑到最底部，保证最新的一问一答可见；
        // 再延迟一次是覆盖页面加载后 / 布局重排导致的高度变化。
        svgView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String?) {
                scrollSvgToBottom(view)
                view.postDelayed({ scrollSvgToBottom(view) }, 150)
            }
        }
        renderSvg()
    }

    /** 按 HTML 实际渲染高度把 svgStateView 滚到最底部。 */
    private fun scrollSvgToBottom(view: WebView) {
        view.evaluateJavascript("window.scrollTo(0, document.body.scrollHeight);", null)
    }

    // ---------------- 配置持久化 / UI 工具 ----------------

    /** 仅持久化首页这边的配置；AI 连接配置（供应商 / API Key / 模型 / Base URL）由 ConfigActivity 维护。 */
    private fun saveSettings() {
        prefs.edit()
            .putString(KEY_PROMPT, editPrompt.text.toString().trim())
            .putBoolean(KEY_VOICE_AUTORUN, chkAutoRun.isChecked)
            .apply()
    }

    private fun defaultTitle(path: String): String {
        val name = path.substringAfterLast('/').ifEmpty { path }
        return name.substringBeforeLast('.').ifEmpty { name }
    }

    /** 聊天窗口：追加一个「一问一答」的消息块（用户问题 / AI 回复），最新在最底下。 */
    private fun appendChat(who: String, text: String, failed: Boolean = false) {
        if (chatEmpty) {
            tvLog.setText("")
            chatEmpty = false
        }
        val label = if (failed) "$who${getString(R.string.chat_failed_suffix)}" else who
        val block = "── $label ──\n$text"
        val prev = tvLog.text.toString()
        tvLog.setText((if (prev.isEmpty()) "" else prev + "\n\n") + block)
        svLog.post { svLog.fullScroll(View.FOCUS_DOWN) }
    }

    private fun appendChatUser(text: String) =
        appendChat(getString(R.string.chat_user_label), text)

    private fun appendChatAi(text: String, failed: Boolean = false) =
        appendChat(getString(R.string.chat_ai_label), text, failed)

    // ================= 会话管理（Room 持久化历史会话） =================

    /** 冷启动 / 重建时恢复上次的当前会话：存在则回放，否则新建；未清空时当前会话一直保留。 */
    private fun restoreSession() {
        uiScope.launch {
            val savedId = prefs.getLong(KEY_ACTIVE_CONVERSATION, 0L)
            val cid = withContext(Dispatchers.IO) { repo.restoreOrCreate(savedId) }
            prefs.edit().putLong(KEY_ACTIVE_CONVERSATION, cid).apply()
            currentConversationId = cid
            coordinator.setActiveConversation(cid)
            presentConversation(cid, toastTitle = null)
            sessionReady = true
            updateSendState()
        }
    }

    /**
     * 把某个会话呈现在界面上（回放执行事件重建聊天 SVG + 按 message 表重建运行日志）。
     * 会复位 renderer 与日志，因此需在主线程调用。
     */
    private suspend fun presentConversation(cid: Long, toastTitle: String?) {
        val msgs = withContext(Dispatchers.IO) { repo.listMessages(cid) }
        val events = withContext(Dispatchers.IO) { repo.listEvents(cid, MAX_REPLAY_EVENTS) }
        renderer.reset()
        events.forEach { event -> runCatching { event.toAgentEvent()?.let { renderer.onEvent(it) } } }
        rebuildConsole(msgs)
        tvError.visibility = View.GONE
        setStatus(getString(R.string.status_ready), R.color.pc_text_secondary)
        renderSvg()
        if (!toastTitle.isNullOrBlank()) toast(getString(R.string.session_switch_toast, toastTitle))
    }

    /** 依据 message 表重建运行日志控制台（与实时 appendChat 的排版一致）。 */
    private fun rebuildConsole(msgs: List<MessageEntity>) {
        if (msgs.isEmpty()) {
            tvLog.setText(getString(R.string.log_waiting))
            chatEmpty = true
            return
        }
        chatEmpty = false
        val sb = StringBuilder()
        for (m in msgs) {
            val label = when (m.role) {
                AgentRepository.ROLE_USER -> getString(R.string.chat_user_label)
                AgentRepository.ROLE_TOOL -> getString(R.string.chat_tool_label)
                else -> if (m.failed) {
                    getString(R.string.chat_ai_label) + getString(R.string.chat_failed_suffix)
                } else {
                    getString(R.string.chat_ai_label)
                }
            }
            if (sb.isNotEmpty()) sb.append("\n\n")
            sb.append("── ").append(label).append(" ──\n").append(m.content)
        }
        tvLog.setText(sb.toString())
        svLog.post { svLog.fullScroll(View.FOCUS_DOWN) }
    }

    /** 新建会话并切换到新会话（旧会话保留在历史里，未清空时会话一直保留）。 */
    private fun createSession() {
        uiScope.launch {
            val cid = withContext(Dispatchers.IO) { repo.createConversation() }
            prefs.edit().putLong(KEY_ACTIVE_CONVERSATION, cid).apply()
            currentConversationId = cid
            coordinator.setActiveConversation(cid)
            tvLog.setText(getString(R.string.log_waiting))
            chatEmpty = true
            renderer.reset()
            tvError.visibility = View.GONE
            setStatus(getString(R.string.status_ready), R.color.pc_text_secondary)
            renderSvg()
        }
    }

    /** 切换到历史会话：回放其事件与消息。 */
    private fun switchConversation(cid: Long) {
        uiScope.launch {
            prefs.edit().putLong(KEY_ACTIVE_CONVERSATION, cid).apply()
            currentConversationId = cid
            coordinator.setActiveConversation(cid)
            val stored = withContext(Dispatchers.IO) { repo.getConversation(cid)?.title }.orEmpty()
            presentConversation(cid, stored.ifBlank { getString(R.string.session_title_default) })
        }
    }

    /** 长按历史会话项：确认后删除（会话及其消息 / 执行 / 事件 / 结果文件一起删除）。 */
    private fun confirmDeleteSession(c: ConversationEntity) {
        AlertDialog.Builder(this)
            .setTitle(R.string.session_delete_title)
            .setMessage(getString(R.string.session_delete_message, sessionTitle(c)))
            .setNegativeButton(R.string.session_cancel, null)
            .setPositiveButton(R.string.session_delete) { _, _ -> deleteSession(c.id) }
            .show()
    }

    private fun deleteSession(cid: Long) {
        uiScope.launch {
            withContext(Dispatchers.IO) { repo.deleteConversation(cid) }
            if (cid == currentConversationId) {
                // 删除的是当前会话：自动新建一个接替，保证始终有一个可用的当前会话
                val newCid = withContext(Dispatchers.IO) { repo.createConversation() }
                prefs.edit().putLong(KEY_ACTIVE_CONVERSATION, newCid).apply()
                currentConversationId = newCid
                coordinator.setActiveConversation(newCid)
                tvLog.setText(getString(R.string.log_waiting))
                chatEmpty = true
                renderer.reset()
                tvError.visibility = View.GONE
                setStatus(getString(R.string.status_ready), R.color.pc_text_secondary)
                renderSvg()
            }
        }
    }

    /** 弹出会话管理面板（下拉 = 新会话 + 历史会话）。 */
    private fun showSessionPopup() {
        dismissSessionPopup()
        val content = LayoutInflater.from(this).inflate(R.layout.popup_session_manager, null)
        content.findViewById<TextView>(R.id.btnNewSession).setOnClickListener {
            dismissSessionPopup()
            createSession()
        }
        val popup = PopupWindow(
            content,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            isFocusable = true
            isOutsideTouchable = true
            elevation = 8f
            setOnDismissListener { sessionPopup = null }
        }
        sessionPopup = popup
        // 对齐右侧（避免窄屏下面板伸出屏幕外）
        content.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        val rightAlign = -maxOf(0, content.measuredWidth - btnSession.width)
        popup.showAsDropDown(btnSession, rightAlign, 4)
        refreshSessionPopup(popup)
    }

    private fun dismissSessionPopup() {
        sessionPopup?.dismiss()
        sessionPopup = null
    }

    /** 加载历史会话列表并绑定到面板；面板若已被关闭则放弃刷新。 */
    private fun refreshSessionPopup(popup: PopupWindow) {
        val content = popup.contentView
        val listView = content.findViewById<ListView>(R.id.lvHistory)
        uiScope.launch {
            val convos = withContext(Dispatchers.IO) { repo.listConversations() }
            val counts = withContext(Dispatchers.IO) {
                convos.associate { it.id to repo.countMessages(it.id) }
            }
            if (sessionPopup !== popup) return@launch
            content.findViewById<TextView>(R.id.tvSessionEmpty).visibility =
                if (convos.isEmpty()) View.VISIBLE else View.GONE
            val adapter = SessionAdapter(convos, counts)
            listView.adapter = adapter
            listView.setOnItemClickListener { _, _, position, _ ->
                dismissSessionPopup()
                switchConversation(convos[position].id)
            }
            listView.setOnItemLongClickListener { _, _, position, _ ->
                confirmDeleteSession(convos[position])
                true
            }
        }
    }

    /** 历史会话列表适配器。 */
    private inner class SessionAdapter(
        private val items: List<ConversationEntity>,
        private val counts: Map<Long, Int>,
    ) : BaseAdapter() {
        override fun getCount(): Int = items.size
        override fun getItem(position: Int): ConversationEntity = items[position]
        override fun getItemId(position: Int): Long = items[position].id

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val view = convertView ?: LayoutInflater.from(this@MainActivity)
                .inflate(R.layout.item_session, parent, false)
            val c = items[position]
            view.findViewById<TextView>(R.id.itemTitle).text = sessionTitle(c)
            view.findViewById<TextView>(R.id.itemMeta).text =
                getString(
                    R.string.attachment_meta_format,
                    relativeTime(c.updatedAt),
                    getString(R.string.session_messages_format, counts[c.id] ?: 0),
                )
            return view
        }
    }

    /** 会话标题（未命名时用默认文案）。 */
    private fun sessionTitle(c: ConversationEntity): String =
        c.title.ifBlank { getString(R.string.session_title_default) }

    /** 简化的相对时间：当天显示 HH:mm，其余显示 MM-dd。 */
    private fun relativeTime(ts: Long): String {
        val now = System.currentTimeMillis()
        val format = if (now - ts < 24 * 60 * 60 * 1000L) {
            "HH:mm"
        } else {
            "MM-dd"
        }
        return SimpleDateFormat(format, Locale.getDefault()).format(Date(ts))
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
