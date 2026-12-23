package com.alertagent.workflow;

import java.util.List;

/**
 * 人工审批请求体（支持人工修正发送渠道）
 */
public record ApprovalRequest(
        String approver,
        String comment,
        List<String> overrideChannels
) {
}
