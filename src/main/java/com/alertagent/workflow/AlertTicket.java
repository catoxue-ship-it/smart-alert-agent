package com.alertagent.workflow;

import com.alertagent.model.AlertRouteDecision;
import com.alertagent.notify.DispatchRecord;

import java.time.Instant;
import java.util.List;

/**
 * 告警处置工单（状态机实体）
 * 生产环境落库 PolarDB/MySQL，并用 Redis 分布式锁防重复审批。
 */
public record AlertTicket(
        String ticketId,
        String rawAlert,
        AlertRouteDecision decision,
        TicketStatus status,
        List<DispatchRecord> dispatchRecords,
        String approver,
        String approvalComment,
        Instant createdAt,
        Instant updatedAt
) {
}
