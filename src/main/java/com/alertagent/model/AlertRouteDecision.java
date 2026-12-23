package com.alertagent.model;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import java.util.List;

/**
 * 强类型告警路由决策 DTO（Java 17 Record）
 * Spring AI 的 BeanOutputConverter 会自动把该 Record 转为 JSON Schema 注入 Prompt，
 * 并将大模型返回的 JSON 反序列化为强类型 Java 对象。
 */
public record AlertRouteDecision(
        @JsonPropertyDescription("告警级别，只能是 P0、P1、P2、P3 之一")
        String severity,

        @JsonPropertyDescription("涉及的服务或系统名称")
        String serviceName,

        @JsonPropertyDescription("建议通知渠道列表，元素只能从 phone、sms、feishu、email 中选择")
        List<String> channels,

        @JsonPropertyDescription("50字以内的核心故障摘要")
        String summary,

        @JsonPropertyDescription("是否需要人工审批/介入")
        boolean needHumanApproval,

        @JsonPropertyDescription("分级与路由判断依据")
        String reason,

       @JsonPropertyDescription("建议处置动作")
        String suggestedAction
) {
}
