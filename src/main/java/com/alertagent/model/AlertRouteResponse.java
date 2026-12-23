package com.alertagent.model;

import com.alertagent.notify.DispatchRecord;
import com.alertagent.tool.ToolTraceContext;
import com.alertagent.workflow.TicketStatus;

import java.util.List;

/**
 * 对外返回结果：工单状态机 + 业务决策 + 多渠道发送回执 + RAG 溯源 + Tool 轨迹 + 可观测性指标
 */
public record AlertRouteResponse(
        String ticketId,
        TicketStatus workflowStatus,
        AlertRouteDecision decision,
        List<DispatchRecord> dispatchRecords,
        List<SopReference> references,
        List<ToolTraceContext.ToolCallTrace> toolTraces,
        long latencyMs,
        Integer promptTokens,
        Integer completionTokens,
        Integer totalTokens
) {
    public record SopReference(
            String id,
            String sourceFile,
            String sectionTitle,
            double score
    ) {
    }
}
