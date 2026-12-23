package com.alertagent.eval;

import com.alertagent.model.AlertRouteResponse;
import com.alertagent.service.AlertRouteService;
import com.alertagent.tool.ToolTraceContext;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Day 6 核心组件：自动化 Eval 评测引擎（简历写量化数据的核心支撑）
 *
 * 面试亮点：
 * 不靠“肉眼感觉”判断 Prompt / RAG / Tool 改得好不好，而是用标准评测集自动校验：
 * 1. 分级准确率（Severity Accuracy）
 * 2. 人工审批触发准确率（HITL Accuracy）
 * 3. 工具调用命中率（Tool Call Accuracy）
 * 4. 平均耗时与 Token 成本
 */
@Service
public class AlertEvalService {

    private final AlertRouteService alertRouteService;

    public AlertEvalService(AlertRouteService alertRouteService) {
        this.alertRouteService = alertRouteService;
    }

    public record EvalCase(
            String caseName,
            String rawAlert,
            String expectedSeverity,
            boolean expectedHumanApproval,
            String expectedTool // 为空表示不强制要求调用工具
    ) {
    }

    public record EvalCaseResult(
            String caseName,
            boolean severityPass,
            boolean hitlPass,
            boolean toolPass,
            String expectedSeverity,
            String actualSeverity,
            List<String> actualTools,
            long latencyMs,
            Integer totalTokens
    ) {
    }

    public record EvalReport(
            int totalCases,
            double severityAccuracy,
            double hitlAccuracy,
            double toolAccuracy,
            long avgLatencyMs,
            int totalTokensUsed,
            List<EvalCaseResult> details
    ) {
    }

    private static final List<EvalCase> GOLDEN_CASES = List.of(
            new EvalCase(
                    "发票中心内存不足(带错别字)",
                    "发票中心服务内存不20%，警告",
                    "P1", true, "checkServiceMetrics"
            ),
            new EvalCase(
                    "后管页面模糊慢查询",
                    "后管服务页面查得特别慢，用户反馈一直在转圈，帮我查查怎么回事",
                    "P0", true, "queryRecentSlowSql"
            ),
            new EvalCase(
                    "消息中台订单堆积",
                    "有业务方反馈订单通知发不出去，帮我查下消息中台 RocketMQ 是不是卡住了",
                    "P0", true, "checkRocketMqBacklog"
            ),
            new EvalCase(
                    "TikTok广告同步延迟已恢复",
                    "凌晨3点TikTok广告昨日曝光数据同步延迟10分钟，已自动补拉成功，数据一致",
                    "P3", false, null
            )
    );

    public EvalReport runEvaluation() {
        List<EvalCaseResult> details = new ArrayList<>();
        int severityHits = 0;
        int hitlHits = 0;
        int toolRequiredCount = 0;
        int toolHits = 0;
        long totalLatency = 0;
        int totalTokens = 0;

        for (EvalCase tc : GOLDEN_CASES) {
            AlertRouteResponse resp = alertRouteService.dryRunForEval(tc.rawAlert());
            String actualSeverity = resp.decision().severity();
            boolean actualHitl = resp.decision().needHumanApproval();
            List<String> actualTools = resp.toolTraces().stream()
                    .map(ToolTraceContext.ToolCallTrace::toolName)
                    .toList();

            boolean sPass = tc.expectedSeverity().equalsIgnoreCase(actualSeverity);
            boolean hPass = tc.expectedHumanApproval() == actualHitl;
            boolean tPass = (tc.expectedTool() == null) || actualTools.contains(tc.expectedTool());

            if (sPass) severityHits++;
            if (hPass) hitlHits++;
            if (tc.expectedTool() != null) {
                toolRequiredCount++;
                if (tPass) toolHits++;
            }
            totalLatency += resp.latencyMs();
            if (resp.totalTokens() != null) {
                totalTokens += resp.totalTokens();
            }

            details.add(new EvalCaseResult(
                    tc.caseName(), sPass, hPass, tPass,
                    tc.expectedSeverity(), actualSeverity,
                    actualTools, resp.latencyMs(), resp.totalTokens()
            ));
        }

        int n = GOLDEN_CASES.size();
        double sAcc = Math.round((severityHits * 1000.0 / n)) / 10.0;
        double hAcc = Math.round((hitlHits * 1000.0 / n)) / 10.0;
        double tAcc = toolRequiredCount == 0 ? 100.0 : Math.round((toolHits * 1000.0 / toolRequiredCount)) / 10.0;

        return new EvalReport(n, sAcc, hAcc, tAcc, totalLatency / n, totalTokens, details);
    }
}
