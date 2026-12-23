package com.alertagent.workflow;

import com.alertagent.model.AlertRouteDecision;
import com.alertagent.notify.DispatchRecord;
import com.alertagent.notify.NotificationDispatcher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Day 5 核心组件：Human-in-the-loop（人工审批状态机）+ 策略分发编排
 *
 * 面试亮点：
 * 解决“AI Agent 幻觉导致高危操作误触发（如误打 P0 电话轰炸或误重启）”的生产安全问题。
 * - needHumanApproval == false -> 自动放行（AUTO_DISPATCHED）
 * - needHumanApproval == true  -> 挂起审批（PENDING_APPROVAL），待值班人确认后再调用策略分发
 */
@Service
public class AlertTicketService {

    private static final Logger log = LoggerFactory.getLogger(AlertTicketService.class);

    private final NotificationDispatcher notificationDispatcher;
    private final Map<String, AlertTicket> ticketStore = new ConcurrentHashMap<>();

    public AlertTicketService(NotificationDispatcher notificationDispatcher) {
        this.notificationDispatcher = notificationDispatcher;
    }

    public AlertTicket createAndExecute(String rawAlert, AlertRouteDecision decision) {
        String ticketId = "ALT-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        Instant now = Instant.now();

        if (!decision.needHumanApproval()) {
            List<DispatchRecord> records = notificationDispatcher.dispatch(ticketId, decision, decision.channels());
            AlertTicket ticket = new AlertTicket(
                    ticketId, rawAlert, decision, TicketStatus.AUTO_DISPATCHED,
                    records, "AUTO", "低风险告警，Agent 自动放行", now, now
            );
            ticketStore.put(ticketId, ticket);
            log.info("[Workflow] 工单 {} 自动放行并分发完成，渠道={}", ticketId, decision.channels());
            return ticket;
        }

        // 高风险：挂起等待人工审批，暂不发电话/短信
        AlertTicket pending = new AlertTicket(
                ticketId, rawAlert, decision, TicketStatus.PENDING_APPROVAL,
                List.of(), null, null, now, now
        );
        ticketStore.put(ticketId, pending);
        log.warn("[Workflow] 工单 {} 属于高风险({})，已挂起等待人工审批！待发渠道={}",
                ticketId, decision.severity(), decision.channels());
        return pending;
    }

    public synchronized AlertTicket approve(String ticketId, ApprovalRequest req) {
        AlertTicket current = getPendingTicketOrThrow(ticketId);
        String approver = (req != null && req.approver() != null && !req.approver().isBlank())
                ? req.approver() : "oncall-engineer";
        String comment = (req != null && req.comment() != null) ? req.comment() : "审批通过，立即发送告警";
        List<String> channels = (req != null && req.overrideChannels() != null && !req.overrideChannels().isEmpty())
                ? req.overrideChannels() : current.decision().channels();

        List<DispatchRecord> records = notificationDispatcher.dispatch(ticketId, current.decision(), channels);
        AlertTicket updated = new AlertTicket(
                current.ticketId(), current.rawAlert(), current.decision(),
                TicketStatus.APPROVED_AND_DISPATCHED, records,
                approver, comment, current.createdAt(), Instant.now()
        );
        ticketStore.put(ticketId, updated);
        log.info("[Workflow] 工单 {} 已被 {} 审批通过并完成分发，渠道={}", ticketId, approver, channels);
        return updated;
    }

    public synchronized AlertTicket reject(String ticketId, ApprovalRequest req) {
        AlertTicket current = getPendingTicketOrThrow(ticketId);
        String approver = (req != null && req.approver() != null && !req.approver().isBlank())
                ? req.approver() : "oncall-engineer";
        String comment = (req != null && req.comment() != null) ? req.comment() : "人工确认误报，取消发送";

        AlertTicket updated = new AlertTicket(
                current.ticketId(), current.rawAlert(), current.decision(),
                TicketStatus.REJECTED, List.of(),
                approver, comment, current.createdAt(), Instant.now()
        );
        ticketStore.put(ticketId, updated);
        log.info("[Workflow] 工单 {} 已被 {} 驳回，原因={}", ticketId, approver, comment);
        return updated;
    }

    public List<AlertTicket> listTickets() {
        return ticketStore.values().stream()
                .sorted(Comparator.comparing(AlertTicket::createdAt).reversed())
                .toList();
    }

    public AlertTicket getTicket(String ticketId) {
        AlertTicket ticket = ticketStore.get(ticketId);
        if (ticket == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "工单不存在: " + ticketId);
        }
        return ticket;
    }

    private AlertTicket getPendingTicketOrThrow(String ticketId) {
        AlertTicket current = getTicket(ticketId);
        if (current.status() != TicketStatus.PENDING_APPROVAL) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "工单当前状态为 " + current.status() + "，不可重复审批"
            );
        }
        return current;
    }
}
