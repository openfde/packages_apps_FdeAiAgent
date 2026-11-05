package com.fde.aiagent.ui

import android.content.Context
import android.content.res.Configuration
import com.fde.aiagent.R
import com.fde.aiagent.ai.PreparedAttachment
import com.fde.aiagent.execution.AgentEvent
import com.fde.aiagent.execution.FlowNode
import com.fde.aiagent.execution.FlowNodeKind
import com.fde.aiagent.execution.FlowNodeStatus

/**
 * 聊天窗口式 SVG 状态面板 —— 把统一的执行事件渲染成一问一答的聊天界面。
 *
 * 订阅 [AgentEvent] 驱动内部状态，并**保留之前的结果、最新的在最底下**：
 *  - [AgentEvent.UserMessage] → 右侧用户气泡（本轮的问题）；
 *  - 一轮 Skill / AppFunction 执行 → 左侧 AI 回复块，内含流程状态面板
 *    （节点 / 日志 / 错误），即「调用了 skill 或系统 appfunction 显示状态面板」；
 *  - [AgentEvent.Answered]（模型直接回答，未调用任何 Skill / AppFunction）→
 *    左侧 AI 回答气泡，直接显示回答结果。
 *
 * 每一轮结束后面板保留在历史里，新一轮追加在最底部；[reset] 才会清空全部历史。
 * render() 生成聊天窗口的 HTML 字符串，由 Activity 的 WebView 加载展示。
 *
 * **自适应宽度**：SVG 面板宽度跟随 WebView 视口（[flowWidth] 由 Activity 设置），
 * 所有文本按实际宽度做 CJK 感知的换行，保证文字不超出卡片/方框。
 * **折叠 / 展开**：文字过长时折叠成摘要 + 「展开」胶囊，点击后经 WebView 的
 * FdeBridge 桥回主线程切换折叠状态并整体重新渲染（内容自然向下展开/收起）。
 * 所有文案来自 @string/…（自动适配中英文）；颜色根据系统 uiMode 在浅色/深色调色板间切换。
 */
class SvgStateRenderer(private val context: Context) {

    enum class Phase { IDLE, RUNNING, DONE, FAILED }

    /** 读取时的浅色 / 深色调色板。 */
    private data class Palette(
        val svgBg: String,
        val textPrimary: String,
        val textSecondary: String,
        val textRegular: String,
        val cardBg: String,
        val cardBorder: String,
        val lineColor: String,
        val errorBg: String,
        val errorText: String,
        val logBoxBg: String,
        val logBoxBorder: String,
        val pillIdleBg: String,
        val pillIdleFg: String,
        val pillRunningBg: String,
        val pillRunningFg: String,
        val pillDoneBg: String,
        val pillDoneFg: String,
        val pillFailedBg: String,
        val pillFailedFg: String,
        val chatUserBg: String,
        val chatUserFg: String,
        val chatAiBg: String,
        val chatAiFg: String,
    )

    private val lightPalette = Palette(
        svgBg = "#F9FAFC",
        textPrimary = "#303133",
        textSecondary = "#909399",
        textRegular = "#606266",
        cardBg = "#FFFFFF",
        cardBorder = "#DCDFE6",
        lineColor = "#C0C4CC",
        errorBg = "#FEF0F0",
        errorText = "#E64848",
        logBoxBg = "#F6F8FA",
        logBoxBorder = "#E4E7ED",
        pillIdleBg = "#E7EAEF",
        pillIdleFg = "#909399",
        pillRunningBg = "#FDF6EC",
        pillRunningFg = "#E6A23C",
        pillDoneBg = "#F0F9EB",
        pillDoneFg = "#67C23A",
        pillFailedBg = "#FEF0F0",
        pillFailedFg = "#F56C6C",
        chatUserBg = "#4A7DFF",
        chatUserFg = "#FFFFFF",
        chatAiBg = "#FFFFFF",
        chatAiFg = "#303133",
    )

    private val darkPalette = Palette(
        svgBg = "#15181C",
        textPrimary = "#E5EAF3",
        textSecondary = "#8A9099",
        textRegular = "#C0C4CC",
        cardBg = "#1D2126",
        cardBorder = "#343A41",
        lineColor = "#4D545E",
        errorBg = "#3A2326",
        errorText = "#F87171",
        logBoxBg = "#20252B",
        logBoxBorder = "#343A41",
        pillIdleBg = "#2A2F36",
        pillIdleFg = "#8A9099",
        pillRunningBg = "#3A2E1C",
        pillRunningFg = "#E6A23C",
        pillDoneBg = "#22301E",
        pillDoneFg = "#67C23A",
        pillFailedBg = "#3A2326",
        pillFailedFg = "#F56C6C",
        chatUserBg = "#3B5BC7",
        chatUserFg = "#FFFFFF",
        chatAiBg = "#1D2126",
        chatAiFg = "#E5EAF3",
    )

    /** 当前是否深色模式（每次渲染实时读取系统配置）。 */
    val isNight: Boolean
        get() = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    private val palette: Palette
        get() = if (isNight) darkPalette else lightPalette

    /** HTML body 背景色（与 SVG 画布一致）。 */
    val canvasColor: String
        get() = palette.svgBg

    // ---------------- 动态宽度（由 Activity 按 WebView 视口设置） ----------------

    private val MIN_FLOW_WIDTH = 320
    private val MAX_FLOW_WIDTH = 1200
    private val DEFAULT_FLOW_WIDTH = 500

    /** SVG 面板的坐标宽度（CSS px，跟随 WebView 视口）。 */
    var flowWidth: Int = DEFAULT_FLOW_WIDTH
        set(value) {
            field = value.coerceIn(MIN_FLOW_WIDTH, MAX_FLOW_WIDTH)
        }

    /** 当前进行中一轮面板的固定 id（WebView JS 桥用它切换折叠状态）。 */
    private val LIVE_PANEL_ID = "cur"

    // 布局常量
    private val flowTop = 84
    private val maxLogTail = 8

    // 卡片排版常量
    private val cardX = 16
    private val nodeGap = 16
    private val padTop = 10
    private val padBottom = 10
    private val titleAdvance = 20     // 14px 标题行高
    private val titleDetailGap = 16   // 标题末行与次行基线间距（避免 14px/11px 叠字）
    private val detailAdvance = 16    // 11px 正文行高
    private val errorAdvance = 17     // 12px 错误行高

    // 折叠阈值：标题 / 正文最多直接显示的行数，超过则折叠成「展开」
    private val titleMaxLines = 2
    private val detailMaxLines = 2
    private val errorMaxLines = 3
    private val logMaxLines = 2

    // ---------------- 面板模型（保留之前的结果，最新在最底下） ----------------

    private sealed class Panel {
        abstract val id: String
    }

    /** 用户消息（本轮的问题）。 */
    private class UserPanel(
        override val id: String,
        val text: String,
        val attachments: List<PreparedAttachment> = emptyList(),
    ) : Panel()

    /** 一轮 Skill / AppFunction 执行的状态面板快照。 */
    private class FlowPanel(
        override val id: String,
        val nodes: Map<String, FlowNode>,
        val logTail: List<String>,
        val error: String?,
        val phase: Phase,
        val phaseLabel: String,
        /** 已展开（完整显示）的区块 key 集合：n&lt;index&gt; / err / log。 */
        val expanded: MutableSet<String>,
    ) : Panel()

    /** 一次直接回答（未调度任何 Skill / AppFunction）的答案。 */
    private class AnswerPanel(override val id: String, val text: String) : Panel()

    /** 已完成并保留的历史面板（旧 → 新）。 */
    private val panels = ArrayList<Panel>()

    // ---- 当前进行中（或刚结束、尚未被下一轮替换）的一轮流程 ----
    private val nodes = LinkedHashMap<String, FlowNode>()
    private val logTail = ArrayList<String>()
    private var error: String? = null
    private var phase = Phase.IDLE
    private var phaseLabel = context.getString(R.string.svg_phase_idle)
    private val currentExpanded = HashSet<String>()
    private var panelSeq = 0

    private fun nextPanelId(): String = "p" + (panelSeq++)

    val currentPhase: Phase get() = phase

    /** 清空全部历史与当前状态（「清除」按钮等需要整体重置的场景）。 */
    fun reset() {
        panels.clear()
        resetCurrent()
    }

    private fun resetCurrent() {
        nodes.clear()
        logTail.clear()
        error = null
        phase = Phase.IDLE
        phaseLabel = context.getString(R.string.svg_phase_idle)
        currentExpanded.clear()
    }

    /**
     * 把当前一轮保存进历史并开启新的一轮（含当前折叠状态快照）。
     * 调用前应检查本轮已经有内容（phase != IDLE）。
     */
    private fun snapshotFlow(): FlowPanel {
        val panel = FlowPanel(
            id = nextPanelId(),
            nodes = LinkedHashMap(nodes),
            logTail = ArrayList(logTail),
            error = error,
            phase = phase,
            phaseLabel = phaseLabel,
            expanded = HashSet(currentExpanded),
        )
        currentExpanded.clear()
        return panel
    }

    /**
     * 切换某个面板里文字区块的折叠状态（展开 ↔ 收起）。
     * 由 WebView「展开/收起」胶囊经 FdeBridge 桥调用，需在主线程执行；调用后请重新 [render]。
     */
    fun toggleBlock(panelId: String, blockKey: String) {
        val target: MutableSet<String> = if (panelId == LIVE_PANEL_ID) {
            currentExpanded
        } else {
            panels.filterIsInstance<FlowPanel>().firstOrNull { it.id == panelId }?.expanded ?: return
        }
        if (!target.remove(blockKey)) target.add(blockKey)
    }

    fun onEvent(event: AgentEvent) {
        when (event) {
            is AgentEvent.UserMessage -> {
                // 上一轮 AI 回复（当前底部面板）先保留进历史，再记录用户问题
                if (phase != Phase.IDLE) panels.add(snapshotFlow())
                resetCurrent()
                panels.add(UserPanel(nextPanelId(), event.text, event.attachments))
            }

            is AgentEvent.FlowStarted -> {
                // 兜底：没有 UserMessage 时也让上一轮结束的流程面板保留进历史
                if (phase != Phase.IDLE) panels.add(snapshotFlow())
                resetCurrent()
                phase = Phase.RUNNING
                phaseLabel = context.getString(R.string.svg_phase_executing)
            }

            is AgentEvent.NodeStarted -> {
                nodes[event.node.id] = event.node
                phase = Phase.RUNNING
                phaseLabel = context.getString(R.string.svg_phase_executing_node, event.node.label)
            }

            is AgentEvent.NodeFinished -> {
                nodes[event.node.id] = event.node
            }

            is AgentEvent.NodeSkipped -> {
                // 被跳过的流程不在面板上展示（即使之前已 NodeStarted 也一并移除），避免无关节点挤占视图
                nodes.remove(event.node.id)
            }

            is AgentEvent.NodeFailed -> {
                nodes[event.node.id] = event.node
                error = event.error
            }

            is AgentEvent.Logged -> {
                logTail.add(replaceNewlines(event.text))
                while (logTail.size > maxLogTail) logTail.removeAt(0)
            }

            is AgentEvent.Answered -> {
                // 直接回答：丢弃未完成的流程节点，仅保留回答气泡
                panels.add(AnswerPanel(nextPanelId(), event.text))
                resetCurrent()
            }

            is AgentEvent.FlowFinished -> {
                phase = Phase.DONE
                phaseLabel = context.getString(R.string.svg_phase_done)
                if (event.summary.isNotBlank()) {
                    logTail.add(context.getString(R.string.svg_log_done, replaceNewlines(event.summary)))
                    while (logTail.size > maxLogTail) logTail.removeAt(0)
                }
            }

            is AgentEvent.FlowFailed -> {
                phase = Phase.FAILED
                phaseLabel = context.getString(R.string.svg_phase_failed)
                error = event.error
            }
        }
    }

    /** 生成聊天窗口 HTML：历史面板 + 当前进行中的一轮，按时间顺序从上到下堆叠（最新在最底下）。 */
    fun render(): String {
        val p = palette
        val sb = StringBuilder()

        sb.append("<style>")
        sb.append("html,body{background:").append(p.svgBg).append(";}")
        sb.append(".chat{width:100%;box-sizing:border-box;}")
        sb.append(".row{display:flex;width:100%;margin-bottom:12px;}")
        sb.append(".row.user{justify-content:flex-end;}")
        sb.append(".row.ai{justify-content:flex-start;}")
        sb.append(".bubble{max-width:85%;padding:10px 13px;border-radius:12px;font-size:13px;line-height:1.6;white-space:pre-wrap;word-break:break-word;}")
        sb.append(".bubble.user{background:").append(p.chatUserBg).append(";color:").append(p.chatUserFg).append(";border-top-right-radius:4px;}")
        sb.append(".bubble.ai{background:").append(p.chatAiBg).append(";color:").append(p.chatAiFg).append(";border:1px solid ").append(p.cardBorder).append(";border-top-left-radius:4px;}")
        sb.append(".who{display:block;font-size:11px;opacity:.8;margin-bottom:3px;}")
        sb.append(".ai-block{width:100%;}")
        sb.append(".ai-block svg{max-width:100%;height:auto;display:block;margin:0 auto;}")
        sb.append(".flow-chip{cursor:pointer;opacity:.92;}")
        sb.append(".flow-chip:hover{opacity:1;}")
        sb.append(".attach-img{display:block;max-width:180px;max-height:180px;border-radius:10px;margin-top:6px;box-shadow:0 1px 4px rgba(0,0,0,.15);}")
        sb.append(".attach-file{display:inline-flex;align-items:center;margin-top:6px;padding:5px 10px;border-radius:8px;font-size:11px;background:").append(p.pillIdleBg).append(";color:").append(p.pillIdleFg).append(";max-width:100%;}")
        sb.append(".empty{color:").append(p.textSecondary).append(";font-size:13px;padding:18px 4px;}")
        sb.append("</style>")

        sb.append("<div class=\"chat\">")

        if (panels.isEmpty() && phase == Phase.IDLE) {
            sb.append("<div class=\"empty\">").append(e(context.getString(R.string.svg_empty))).append("</div>")
        } else {
            for (panel in panels) {
                when (panel) {
                    is UserPanel -> renderUserBubble(sb, panel)
                    is AnswerPanel -> renderAnswerBubble(sb, panel)
                    is FlowPanel -> renderFlowBlock(sb, panel)
                }
            }

            // 当前进行中的一轮（尚未被下一轮替换）也展示在最底下
            if (phase != Phase.IDLE) {
                renderFlowBlock(
                    sb,
                    FlowPanel(
                        id = LIVE_PANEL_ID,
                        nodes = LinkedHashMap(nodes),
                        logTail = ArrayList(logTail),
                        error = error,
                        phase = phase,
                        phaseLabel = phaseLabel,
                        expanded = currentExpanded,
                    ),
                )
            }
        }

        sb.append("</div>")
        return sb.toString()
    }

    // ---------- 聊天元素绘制 ----------

    /** 用户问题 → 右侧气泡。 */
    private fun renderUserBubble(sb: StringBuilder, panel: UserPanel) {
        sb.append("<div class=\"row user\"><div class=\"bubble user\">")
        sb.append("<span class=\"who\">").append(e(context.getString(R.string.chat_user_label))).append("</span>")
        sb.append(e(panel.text))
        for (att in panel.attachments) {
            if (att.isImage && !att.dataUri.isNullOrEmpty()) {
                sb.append("<img class=\"attach-img\" src=\"").append(att.dataUri).append("\"/>")
            } else {
                sb.append("<span class=\"attach-file\">")
                    .append(e(context.getString(R.string.chat_attached_file_prefix)))
                    .append(e(att.name))
                    .append("</span>")
            }
        }
        sb.append("</div></div>")
    }

    /** 直接回答 → 左侧回答气泡。 */
    private fun renderAnswerBubble(sb: StringBuilder, panel: AnswerPanel) {
        val text = panel.text.trim().ifEmpty { "…" }
        sb.append("<div class=\"row ai\"><div class=\"bubble ai\">")
        sb.append("<span class=\"who\">").append(e(context.getString(R.string.chat_ai_label))).append("</span>")
        sb.append(e(text))
        sb.append("</div></div>")
    }

    /** 一轮 Skill / AppFunction 执行 → 左侧 AI 回复块，内含 SVG 状态面板。 */
    private fun renderFlowBlock(sb: StringBuilder, panel: FlowPanel) {
        sb.append("<div class=\"row ai\"><div class=\"ai-block\">")
        sb.append(flowSvg(panel))
        sb.append("</div></div>")
    }

    // ---------------- 流程 SVG 面板 ----------------

    /**
     * 生成完整 SVG 状态面板（标题 / 阶段胶囊 / 图例 / 节点 / 错误 / 执行过程）。
     * 所有尺寸都基于 [flowWidth]（跟随窗口宽度）；长文本按宽度换行，超出部分折叠成「展开」。
     */
    private fun flowSvg(panel: FlowPanel): String {
        val p = palette
        val W = flowWidth
        val body = StringBuilder()
        var y = flowTop

        drawHeader(body, p, W, panel.phase, panel.phaseLabel)

        val nodeList = panel.nodes.values.toList()
        nodeList.forEachIndexed { index, node ->
            y = drawNodeCard(body, p, W, panel, nodeList.size, index, node, y) + nodeGap
        }
        if (nodeList.isNotEmpty()) y -= nodeGap
        if (nodeList.isEmpty()) {
            body.append("  <text x=\"34\" y=\"").append(y + 10)
                .append("\" font-size=\"13\" fill=\"${p.textSecondary}\">")
                .append(context.getString(R.string.svg_empty)).append("</text>")
            y += 24
        }

        if (!panel.error.isNullOrBlank()) {
            y = drawErrorBanner(body, p, W, panel, y) + 12
        }
        if (panel.logTail.isNotEmpty()) {
            y = drawLogBox(body, p, W, panel, y) + 8
        }

        // 组装：先算好总高再写 <svg> 头
        val totalH = y.coerceAtLeast(flowTop) + 6
        val head = StringBuilder()
        head.append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"$W\" height=\"$totalH\" viewBox=\"0 0 $W $totalH\">")
        head.append("  <rect width=\"$W\" height=\"$totalH\" fill=\"${p.svgBg}\"/>")
        head.append(body)
        head.append("</svg>")
        return head.toString()
    }

    /** 标题 + 阶段胶囊 + 图例。 */
    private fun drawHeader(sb: StringBuilder, p: Palette, W: Int, panelPhase: Phase, panelLabel: String) {
        // 标题
        sb.append("  <text x=\"34\" y=\"30\" font-size=\"16\" font-weight=\"bold\" fill=\"${p.textPrimary}\">")
            .append(context.getString(R.string.svg_title))
            .append("</text>")

        // 阶段胶囊（按中/英文字符宽度估算 + 超长截断）
        val pillTextLimit = 14
        val pillText = if (panelLabel.length > pillTextLimit) panelLabel.take(pillTextLimit) + "…" else panelLabel
        val pillW = (textWidth(pillText, 12) + 26).coerceAtLeast(60)
        val pillX = (W - pillW - 20).coerceAtLeast(34)
        sb.append("  <rect x=\"$pillX\" y=\"12\" width=\"$pillW\" height=\"24\" rx=\"12\" fill=\"").append(pillBg(p, panelPhase)).append("\"/>")
        sb.append("  <text x=\"").append(pillX + pillW / 2).append("\" y=\"28\" font-size=\"12\" text-anchor=\"middle\" fill=\"").append(pillFg(p, panelPhase)).append("\">")
            .append(e(pillText)).append("</text>")

        // 图例
        val legend = listOf(
            context.getString(R.string.svg_legend_pending) to "#909399",
            context.getString(R.string.svg_legend_running) to "#E6A23C",
            context.getString(R.string.svg_legend_done) to "#67C23A",
            context.getString(R.string.svg_legend_failed) to "#F56C6C",
            context.getString(R.string.svg_legend_skipped) to "#B0B3B8",
        )
        var lx = 34
        val ly = 62
        for ((label, color) in legend) {
            sb.append("  <circle cx=\"").append(lx + 5).append("\" cy=\"").append(ly).append("\" r=\"4\" fill=\"").append(color).append("\"/>")
            sb.append("  <text x=\"").append(lx + 14).append("\" y=\"").append(ly + 4).append("\" font-size=\"11\" fill=\"${p.textSecondary}\">")
                .append(label).append("</text>")
            lx += 14 + textWidth(label, 11) + 14
        }
    }

    /**
     * 绘制一个节点卡片（含左侧状态条 + 标题/正文多行 + 展开/收起），返回下一区块的起点 y（不含间隙）。
     * 文字按节点宽度换行，超长折叠。
     */
    private fun drawNodeCard(
        sb: StringBuilder,
        p: Palette,
        W: Int,
        panel: FlowPanel,
        nodeCount: Int,
        index: Int,
        node: FlowNode,
        top: Int,
    ): Int {
        val cardW = W - cardX * 2
        val textX = cardX + 26
        val contentW = cardW - (textX - cardX) - 16

        val blockKey = "n$index"
        val expanded = blockKey in panel.expanded

        val title = (index + 1).toString() + ". " + node.label
        val detail = kindTag(node.kind) + " · " + statusText(node.status) +
            (if (node.output.isNotBlank()) " · " + firstLine(node.output) else "")

        val titleWrap = wrapText(title, 14, contentW)
        val detailWrap = wrapText(detail, 11, contentW)

        val chipSpace = if (expanded || titleWrap.size > titleMaxLines || detailWrap.size > detailMaxLines) 24 else 0
        val shownTitle = selectLines(titleWrap, titleMaxLines, expanded)
        val shownDetail = selectLines(detailWrap, detailMaxLines, expanded)

        // 文本底线偏移（最后一行基线 + 下行空间），折叠/收起胶囊紧贴在文本之下
        val textBottom = padTop + 13 +
            (shownTitle.size - 1) * titleAdvance +
            (if (shownDetail.isEmpty()) 0 else titleDetailGap + (shownDetail.size - 1) * detailAdvance) +
            padBottom
        val cardH = if (chipSpace > 0) textBottom + 5 + 18 + 2 else textBottom 

        val color = statusColor(node.status)

        // 卡片
        sb.append("  <rect x=\"$cardX\" y=\"$top\" width=\"$cardW\" height=\"$cardH\" rx=\"10\" fill=\"${p.cardBg}\" stroke=\"${p.cardBorder}\"/>")
        // 左侧状态条
        sb.append("  <rect x=\"$cardX\" y=\"$top\" width=\"6\" height=\"$cardH\" rx=\"3\" fill=\"$color\"/>")

        // 标题（编号 + label，多行）
        var by = top + padTop + 13
        val lastTitleBase = by + (shownTitle.size - 1) * titleAdvance
        shownTitle.forEach { line ->
            sb.append("  <text x=\"$textX\" y=\"$by\" font-size=\"14\" font-weight=\"bold\" fill=\"${p.textPrimary}\">")
                .append(e(line)).append("</text>")
            by += titleAdvance
        }

        // 次行（kind + status + 首行输出，多行）：与标题末行基线保持 titleDetailGap 间距，避免叠字
        if (shownDetail.isNotEmpty()) {
            by = lastTitleBase + titleDetailGap
            shownDetail.forEach { line ->
                sb.append("  <text x=\"$textX\" y=\"$by\" font-size=\"11\" fill=\"${p.textRegular}\">")
                    .append(e(line)).append("</text>")
                by += detailAdvance
            }
        }

        // 连接线（含箭头）
        if (index < nodeCount - 1) {
            val cx = W / 2
            val fromY = top + cardH
            val toY = fromY + nodeGap
            sb.append("  <line x1=\"$cx\" y1=\"$fromY\" x2=\"$cx\" y2=\"$toY\" stroke=\"${p.lineColor}\" stroke-width=\"1.5\"/>")
            sb.append("  <polygon points=\"${cx - 4},${toY - 6} ${cx + 4},${toY - 6} ${cx},${toY}\" fill=\"${p.lineColor}\"/>")
        }

        // 展开/收起胶囊（仅有超长内容时才需要，紧贴文本向下展开）
        if (chipSpace > 0) {
            drawToggleChip(sb, p, W, panel.id, blockKey, top + textBottom + 5, expanded)
        }

        return top + cardH
    }

    /** 错误横幅（换行 + 折叠）。 */
    private fun drawErrorBanner(sb: StringBuilder, p: Palette, W: Int, panel: FlowPanel, top: Int): Int {
        val cardW = W - cardX * 2
        val textX = cardX + 14
        val contentW = cardW - 28
        val blockKey = "err"
        val expanded = blockKey in panel.expanded

        val lines = wrapText(panel.error.orEmpty(), 12, contentW)
        val shown = selectLines(lines, errorMaxLines, expanded)
        val hasChip = expanded || lines.size > errorMaxLines
        val h = blockH(shown.size, errorAdvance, hasChip)

        sb.append("  <rect x=\"$cardX\" y=\"$top\" width=\"$cardW\" height=\"$h\" rx=\"8\" fill=\"${p.errorBg}\" stroke=\"#F56C6C\"/>")
        sb.append("  <text x=\"$textX\" y=\"").append(top + padTop + 13).append("\" font-size=\"12\" font-weight=\"bold\" fill=\"${p.errorText}\">")
            .append(context.getString(R.string.svg_error_banner)).append("</text>")
        // 错误行与标题基线保持 titleDetailGap 间距，避免叠字
        var by = top + padTop + 13 + titleDetailGap
        shown.forEach { line ->
            sb.append("  <text x=\"$textX\" y=\"$by\" font-size=\"12\" fill=\"${p.errorText}\">")
                .append(e(line)).append("</text>")
            by += errorAdvance
        }

        if (hasChip) {
            drawToggleChip(sb, p, W, panel.id, blockKey, top + h - 20, expanded)
        }

        return top + h
    }

    /** 执行过程日志框（用户可读的日志 + 折叠）。 */
    private fun drawLogBox(sb: StringBuilder, p: Palette, W: Int, panel: FlowPanel, top: Int): Int {
        val cardW = W - cardX * 2
        val textX = cardX + 14
        val contentW = cardW - 28
        val blockKey = "log"
        val expanded = blockKey in panel.expanded

        val wrapped = ArrayList<String>()
        for (line in panel.logTail) wrapped.addAll(wrapText(line, 11, contentW))
        val shown = selectLines(wrapped, logMaxLines, expanded)
        val hasChip = expanded || wrapped.size > logMaxLines
        val h = blockH(shown.size, detailAdvance, hasChip)

        sb.append("  <rect x=\"$cardX\" y=\"$top\" width=\"$cardW\" height=\"$h\" rx=\"8\" fill=\"${p.logBoxBg}\" stroke=\"${p.logBoxBorder}\"/>")
        sb.append("  <text x=\"$textX\" y=\"").append(top + padTop + 13).append("\" font-size=\"12\" font-weight=\"bold\" fill=\"${p.textPrimary}\">")
            .append(context.getString(R.string.svg_log_box)).append("</text>")
        // 首行正文与标题基线保持 titleDetailGap 间距，避免 12px 标题与 11px 正文叠字
        var by = top + padTop + 13 + titleDetailGap
        shown.forEach { line ->
            sb.append("  <text x=\"$textX\" y=\"$by\" font-size=\"11\" fill=\"${p.textRegular}\">")
                .append(e(line)).append("</text>")
            by += detailAdvance
        }

        if (hasChip) {
            drawToggleChip(sb, p, W, panel.id, blockKey, top + h - 16, expanded)
        }

        return top + h
    }

    /** 展开 / 收起胶囊：整组可点击，回调 WebView 的 FdeBridge 桥到主线程切换后整体重绘。 */
    private fun drawToggleChip(
        sb: StringBuilder,
        p: Palette,
        W: Int,
        panelId: String,
        blockKey: String,
        chipY: Int,
        expanded: Boolean,
    ) {
        val label = if (expanded) getString(R.string.svg_collapse) else getString(R.string.svg_expand)
        val chipW = textWidth(label, 10) + 20
        val chipH = 18
        val chipX = (W - chipW) / 2
        sb.append("  <g class=\"flow-chip\" onclick=\"FdeBridge.onFlowToggle('$panelId','$blockKey')\">")
        sb.append("    <rect x=\"$chipX\" y=\"$chipY\" width=\"$chipW\" height=\"$chipH\" rx=\"9\" fill=\"${p.pillIdleBg}\" stroke=\"${p.pillIdleFg}\" stroke-width=\"0.5\"/>")
        sb.append("    <text x=\"").append(chipX + chipW / 2).append("\" y=\"").append(chipY + 13)
            .append("\" font-size=\"10\" text-anchor=\"middle\" fill=\"${p.pillIdleFg}\">")
            .append(e(label)).append("</text>")
        sb.append("  </g>")
    }

    // ---------- 工具 ----------

    private fun statusColor(status: FlowNodeStatus): String = when (status) {
        FlowNodeStatus.PENDING -> "#909399"
        FlowNodeStatus.RUNNING -> "#E6A23C"
        FlowNodeStatus.DONE -> "#67C23A"
        FlowNodeStatus.FAILED -> "#F56C6C"
        FlowNodeStatus.SKIPPED -> "#B0B3B8"
    }

    private fun statusText(status: FlowNodeStatus): String = when (status) {
        FlowNodeStatus.PENDING -> context.getString(R.string.svg_status_pending)
        FlowNodeStatus.RUNNING -> context.getString(R.string.svg_status_running)
        FlowNodeStatus.DONE -> context.getString(R.string.svg_status_done)
        FlowNodeStatus.FAILED -> context.getString(R.string.svg_status_failed)
        FlowNodeStatus.SKIPPED -> context.getString(R.string.svg_status_skipped)
    }

    private fun kindTag(kind: FlowNodeKind): String = when (kind) {
        FlowNodeKind.PLAN -> context.getString(R.string.svg_kind_plan)
        FlowNodeKind.CHECK -> context.getString(R.string.svg_kind_check)
        FlowNodeKind.FUNCTION -> context.getString(R.string.svg_kind_function)
        FlowNodeKind.BUILTIN -> context.getString(R.string.svg_kind_builtin)
        FlowNodeKind.REPORT -> context.getString(R.string.svg_kind_report)
    }

    private fun pillBg(p: Palette, panelPhase: Phase): String = when (panelPhase) {
        Phase.IDLE -> p.pillIdleBg
        Phase.RUNNING -> p.pillRunningBg
        Phase.DONE -> p.pillDoneBg
        Phase.FAILED -> p.pillFailedBg
    }

    private fun pillFg(p: Palette, panelPhase: Phase): String = when (panelPhase) {
        Phase.IDLE -> p.pillIdleFg
        Phase.RUNNING -> p.pillRunningFg
        Phase.DONE -> p.pillDoneFg
        Phase.FAILED -> p.pillFailedFg
    }

    private fun getString(res: Int): String = context.getString(res)

    private fun firstLine(text: String): String {
        val single = replaceNewlines(text)
        return single.take(120)
    }

    private fun replaceNewlines(text: String): String = text.replace("\n", " ⏎ ")

    /**
     * 按可用宽度换行：宽度由 CJK 感知的 [textWidth] 计算，保证返回的每一行都放得进
     * `maxWidth`，长串（如 URL）会按字符硬折行，因此文字永远不会超出方框。
     */
    private fun wrapText(text: String, fontSize: Int, maxWidth: Int): List<String> {
        val lines = ArrayList<String>()
        val cur = StringBuilder()
        var curW = 0
        for (ch in text) {
            val cw = charWidth(ch, fontSize)
            if (cur.isNotEmpty() && curW + cw > maxWidth) {
                lines.add(cur.toString().trimEnd(' ', '\u00A0'))
                cur.setLength(0)
                curW = 0
            }
            if ((ch == ' ' || ch == '\u00A0') && cur.isEmpty()) continue
            cur.append(ch)
            curW += cw
        }
        if (cur.isNotEmpty()) lines.add(cur.toString().trimEnd(' ', '\u00A0'))
        return lines
    }

    /** 按折叠阈值截取行：未展开且行数超限时只保留前 [maxLines] 行并在末尾补省略号。 */
    private fun selectLines(lines: List<String>, maxLines: Int, expanded: Boolean): List<String> {
        if (expanded || lines.size <= maxLines) return lines
        val taken = ArrayList(lines.subList(0, maxLines))
        val last = taken[taken.size - 1] + "…"
        taken[taken.size - 1] = last
        return taken
    }

    /**
     * 标题（1 行 12px + 间隔）后跟 [count] 行正文（行高 [advance]）的方框高度：
     * 标题基线 padTop+13 起，再隔 [titleDetailGap] 才是正文首行基线（避免叠字）；
     * 最后一行下方留 8px 下行空间；需要「展开/收起」胶囊时再留 6px 间隔 + 18px 胶囊 + 2px 底边。
     */
    private fun blockH(count: Int, advance: Int, withChip: Boolean): Int {
        val contentLastBase = padTop + 13 + titleDetailGap + (count - 1) * advance
        val contentBottom = contentLastBase + 8
        return if (withChip) contentBottom + 6 + 18 + 2 else contentBottom + 8
    }

    private fun charWidth(ch: Char, fontSize: Int): Int =
        if (ch.code > 0x7F) fontSize else fontSize * 5 / 9

    /** 粗略文本宽度（CJK 按全角估算），用于胶囊/图例定位与换行。 */
    private fun textWidth(text: String, fontSize: Int): Int {
        var w = 0
        for (ch in text) {
            w += charWidth(ch, fontSize)
        }
        return w
    }

    /** HTML/SVG 文本转义。 */
    private fun e(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
