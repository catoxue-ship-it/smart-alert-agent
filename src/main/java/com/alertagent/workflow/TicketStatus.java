package com.alertagent.workflow;

public enum TicketStatus {
    /** 低风险告警：Agent 自动放行并完成多渠道分发 */
    AUTO_DISPATCHED,
    /** 高风险告警：Human-in-the-loop 挂起，等待值班人工审批 */
    PENDING_APPROVAL,
    /** 人工审批通过并完成分发 */
    APPROVED_AND_DISPATCHED,
    /** 人工驳回（误报/无需告警） */
    REJECTED
}
