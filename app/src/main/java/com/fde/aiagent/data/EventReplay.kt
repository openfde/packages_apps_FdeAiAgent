package com.fde.aiagent.data

import com.fde.aiagent.data.db.entity.AgentEventEntity
import com.fde.aiagent.execution.AgentEvent
import com.fde.aiagent.execution.FlowNode
import com.fde.aiagent.execution.FlowNodeKind
import com.fde.aiagent.execution.FlowNodeStatus

/**
 * 把持久化的执行事件还原成 [AgentEvent]，用于历史会话回放：
 * 把事件按序号喂给 [com.fde.aiagent.ui.SvgStateRenderer] 就能重建当时的聊天界面与执行流程。
 */
fun AgentEventEntity.toAgentEvent(): AgentEvent? = when (eventType) {
    "FlowStarted" -> AgentEvent.FlowStarted
    "UserMessage" -> AgentEvent.UserMessage(text ?: "")
    "NodeStarted" -> AgentEvent.NodeStarted(node())
    "NodeFinished" -> AgentEvent.NodeFinished(node())
    "NodeSkipped" -> AgentEvent.NodeSkipped(node())
    "NodeFailed" -> AgentEvent.NodeFailed(node(), text ?: "")
    "Logged" -> AgentEvent.Logged(text ?: "")
    "Answered" -> AgentEvent.Answered(text ?: "")
    "FlowFinished" -> AgentEvent.FlowFinished(text ?: "")
    "FlowFailed" -> AgentEvent.FlowFailed(text ?: "")
    else -> null
}

private fun AgentEventEntity.node(): FlowNode = FlowNode(
    id = nodeId ?: "",
    label = nodeLabel ?: nodeId ?: "",
    kind = parseKind(nodeKind),
    status = parseStatus(nodeStatus),
    output = if (eventType == "NodeFinished" && text != null) text.orEmpty() else "",
)

private fun parseKind(value: String?): FlowNodeKind = when (value) {
    "PLAN" -> FlowNodeKind.PLAN
    "CHECK" -> FlowNodeKind.CHECK
    "BUILTIN" -> FlowNodeKind.BUILTIN
    "REPORT" -> FlowNodeKind.REPORT
    else -> FlowNodeKind.FUNCTION
}

private fun parseStatus(value: String?): FlowNodeStatus = when (value) {
    "PENDING" -> FlowNodeStatus.PENDING
    "RUNNING" -> FlowNodeStatus.RUNNING
    "DONE" -> FlowNodeStatus.DONE
    "FAILED" -> FlowNodeStatus.FAILED
    "SKIPPED" -> FlowNodeStatus.SKIPPED
    else -> FlowNodeStatus.PENDING
}
