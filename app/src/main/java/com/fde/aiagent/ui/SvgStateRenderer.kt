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

    // 布局常量
    private val W = 500
    private val nodeX = 34
    private val nodeW = W - 68
    private val nodeH = 58
    private val nodeStep = 78
    private val flowTop = 92
    private val maxLogTail = 6

    // ---- 面板模型（保留之前的结果，最新在最底下）----
    private sealed class Panel

    /** 用户消息（本轮的问题）。 */
    private class UserPanel(
        val text: String,
        val attachments: List<PreparedAttachment> = emptyList(),
    ) : Panel()

    /** 一轮 Skill / AppFunction 执行的状态面板快照。 */
    private class FlowPanel(
        val nodes: Map<String, FlowNode>,
        val logTail: List<String>,
        val error: String?,
        val phase: Phase,
        val phaseLabel: String,
    ) : Panel()

    /** 一次直接回答（未调度任何 Skill / AppFunction）的答案。 */
    private class AnswerPanel(val text: String) : Panel()

    /** 已完成并保留的历史面板（旧 → 新）。 */
    private val panels = ArrayList<Panel>()

    // ---- 当前进行中（或刚结束、尚未被下一轮替换）的一轮流程 ----
    private val nodes = LinkedHashMap<String, FlowNode>()
    private val logTail = ArrayList<String>()
    private var error: String? = null
    private var phase = Phase.IDLE
    private var phaseLabel = context.getString(R.string.svg_phase_idle)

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
    }

    fun onEvent(event: AgentEvent) {
        when (event) {
            is AgentEvent.UserMessage -> {
                // 上一轮 AI 回复（当前底部面板）先保留进历史，再记录用户问题
                if (phase != Phase.IDLE) {
                    panels.add(
                        FlowPanel(LinkedHashMap(nodes), ArrayList(logTail), error, phase, phaseLabel),
                    )
                }
                resetCurrent()
                panels.add(UserPanel(event.text, event.attachments))
            }

            is AgentEvent.FlowStarted -> {
                // 兜底：没有 UserMessage 时也让上一轮结束的流程面板保留进历史
                if (phase != Phase.IDLE) {
                    panels.add(
                        FlowPanel(LinkedHashMap(nodes), ArrayList(logTail), error, phase, phaseLabel),
                    )
                }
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
                nodes[event.node.id] = event.node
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
                panels.add(AnswerPanel(event.text))
                resetCurrent()
            }

            is AgentEvent.FlowFinished -> {
                phase = Phase.DONE
                phaseLabel = context.getString(R.string.svg_phase_done)
                logTail.add(replaceNewlines(event.summary))
                while (logTail.size > maxLogTail) logTail.removeAt(0)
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
        sb.append(".ai-block svg{max-width:100%;height:auto;}")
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
                    FlowPanel(LinkedHashMap(nodes), ArrayList(logTail), error, phase, phaseLabel),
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

    /** 生成完整的 SVG 状态面板（带自己的标题 / 阶段胶囊 / 图例 / 节点 / 日志 / 错误）。 */
    private fun flowSvg(panel: FlowPanel): String {
        val p = palette
        val sb = StringBuilder()

        val errorLines = panel.error?.let { wrap(it, 52) } ?: emptyList()
        val hasLogs = panel.logTail.isNotEmpty()

        val errorH = if (errorLines.isEmpty()) 0 else errorLines.size * 16 + 18
        val logH = if (hasLogs) panel.logTail.size * 17 + 30 else 0
        val flowH = panel.nodes.size * nodeStep
        val totalH = flowTop + flowH + 8 + errorH + (if (errorH > 0) 10 else 0) +
            (if (logH > 0) 10 else 0) + logH + 16

        sb.append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"$W\" height=\"$totalH\" viewBox=\"0 0 $W $totalH\">")
        sb.append("  <rect width=\"$W\" height=\"$totalH\" fill=\"${p.svgBg}\"/>")

        drawHeader(sb, p, panel.phase, panel.phaseLabel)
        drawNodes(sb, p, panel.nodes)

        var y = flowTop + flowH + 8
        if (errorH > 0) {
            drawErrorBanner(sb, p, y, errorLines, errorH)
            y += errorH + 10
        }
        if (logH > 0) {
            drawLogBox(sb, p, y, panel.logTail, logH)
        }

        sb.append("</svg>")
        return sb.toString()
    }

    // ---------- SVG 内部绘制 ----------

    private fun drawHeader(sb: StringBuilder, p: Palette, panelPhase: Phase, panelLabel: String) {
        // 标题
        sb.append("  <text x=\"34\" y=\"30\" font-size=\"16\" font-weight=\"bold\" fill=\"${p.textPrimary}\">")
            .append(context.getString(R.string.svg_title))
            .append("</text>")

        // 阶段胶囊（按中/英文字符宽度估算 + 超长截断）
        val pillTextLimit = 14
        val pillText = if (panelLabel.length > pillTextLimit) panelLabel.take(pillTextLimit) + "…" else panelLabel
        val pillW = (textWidth(pillText, 12) + 26).coerceAtLeast(60)
        val pillX = W - pillW - 34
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
            lx += 14 + textWidth(label, 11) + 16
        }
    }

    private fun drawNodes(sb: StringBuilder, p: Palette, nodeMap: Map<String, FlowNode>) {
        if (nodeMap.isEmpty()) {
            sb.append("  <text x=\"34\" y=\"").append(flowTop + 10)
                .append("\" font-size=\"13\" fill=\"${p.textSecondary}\">")
                .append(context.getString(R.string.svg_empty)).append("</text>")
            return
        }

        val order = nodeMap.values.toList()
        order.forEachIndexed { index, node ->
            val top = flowTop + index * nodeStep
            val color = statusColor(node.status)
            val nextTop = flowTop + (index + 1) * nodeStep

            // 卡片
            sb.append("  <rect x=\"$nodeX\" y=\"$top\" width=\"$nodeW\" height=\"$nodeH\" rx=\"10\" fill=\"${p.cardBg}\" stroke=\"${p.cardBorder}\"/>")
            // 左侧状态条
            sb.append("  <rect x=\"$nodeX\" y=\"$top\" width=\"6\" height=\"$nodeH\" rx=\"3\" fill=\"$color\"/>")

            // 标题（编号 + label）
            val title = (index + 1).toString() + ". " + node.label
            sb.append("  <text x=\"${nodeX + 18}\" y=\"${top + 22}\" font-size=\"14\" font-weight=\"bold\" fill=\"${p.textPrimary}\">")
                .append(e(truncate(title, 46))).append("</text>")

            // 次行（kind + status + 首行输出）
            val detail = kindTag(node.kind) + " · " + statusText(node.status) +
                (if (node.output.isNotBlank()) " · " + firstLine(node.output) else "")
            sb.append("  <text x=\"${nodeX + 18}\" y=\"${top + 44}\" font-size=\"11\" fill=\"${p.textRegular}\">")
                .append(e(truncate(detail, 78))).append("</text>")

            // 连接线（含箭头）
            if (index < nodeMap.size - 1) {
                val cx = 250
                val fromY = top + nodeH
                val toY = nextTop
                sb.append("  <line x1=\"$cx\" y1=\"$fromY\" x2=\"$cx\" y2=\"$toY\" stroke=\"${p.lineColor}\" stroke-width=\"1.5\"/>")
                sb.append("  <polygon points=\"${cx - 4},${toY - 6} ${cx + 4},${toY - 6} ${cx},${toY}\" fill=\"${p.lineColor}\"/>")
            }
        }
    }

    private fun drawErrorBanner(sb: StringBuilder, p: Palette, y: Int, lines: List<String>, h: Int) {
        sb.append("  <rect x=\"$nodeX\" y=\"$y\" width=\"$nodeW\" height=\"$h\" rx=\"8\" fill=\"${p.errorBg}\" stroke=\"#F56C6C\"/>")
        sb.append("  <text x=\"${nodeX + 12}\" y=\"${y + 18}\" font-size=\"12\" font-weight=\"bold\" fill=\"${p.errorText}\">")
            .append(context.getString(R.string.svg_error_banner)).append("</text>")
        lines.forEachIndexed { i, line ->
            sb.append("  <text x=\"${nodeX + 12}\" y=\"${y + 36 + i * 16}\" font-size=\"12\" fill=\"${p.errorText}\">")
                .append(e(line)).append("</text>")
        }
    }

    private fun drawLogBox(sb: StringBuilder, p: Palette, y: Int, logLines: List<String>, h: Int) {
//         sb.append("  <rect x=\"$nodeX\" y=\"$y\" width=\"$nodeW\" height=\"$h\" rx=\"8\" fill=\"${p.logBoxBg}\" stroke=\"${p.logBoxBorder}\"/>")
//         sb.append("  <text x=\"${nodeX + 12}\" y=\"${y + 18}\" font-size=\"12\" font-weight=\"bold\" fill=\"${p.textPrimary}\">")
// //            .append(context.getString(R.string.svg_log_box))
//             .append("</text>")
//        logLines.forEachIndexed { i, line ->
//            sb.append("  <text x=\"${nodeX + 12}\" y=\"${y + 36 + i * 17}\" font-family=\"monospace\" font-size=\"11\" fill=\"${p.textRegular}\">")
//                .append(e(truncate(line, 66))).append("</text>")
//        }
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

    private fun firstLine(text: String): String {
        val single = replaceNewlines(text)
        return truncate(single, 64)
    }

    private fun replaceNewlines(text: String): String = text.replace("\n", " ⏎ ")

    private fun truncate(text: String, max: Int): String =
        if (text.length <= max) text else text.take(max) + "…"

    /** 按字符宽度粗略换行（用于错误横幅）。 */
    private fun wrap(text: String, maxChars: Int): List<String> {
        val cleaned = replaceNewlines(text)
        if (cleaned.length <= maxChars) return listOf(cleaned)
        val lines = ArrayList<String>()
        var rest = cleaned
        while (rest.length > maxChars) {
            val cut = rest.indexOf(' ', maxChars).let { if (it in 0..maxChars + 20) it else maxChars }
            lines.add(rest.substring(0, cut.coerceAtLeast(1)).trim())
            rest = rest.substring(cut.coerceAtLeast(1)).trim()
        }
        if (rest.isNotEmpty()) lines.add(rest)
        return lines
    }

    /** 粗略文本宽度（CJK 按全角估算），用于胶囊/图例定位。 */
    private fun textWidth(text: String, fontSize: Int): Int {
        var w = 0
        for (ch in text) {
            w += if (ch.code > 0x7F) fontSize else fontSize * 5 / 9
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
