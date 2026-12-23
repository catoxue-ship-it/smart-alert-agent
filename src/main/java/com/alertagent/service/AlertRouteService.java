package com.alertagent.service;

import com.alertagent.model.AlertRouteDecision;
import com.alertagent.model.AlertRouteResponse;
import com.alertagent.rag.SopChunk;
import com.alertagent.rag.SopKnowledgeBase;
import com.alertagent.tool.OpsDiagnosticTools;
import com.alertagent.tool.ToolTraceContext;
import com.alertagent.workflow.AlertTicket;
import com.alertagent.workflow.AlertTicketService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ResponseEntity;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.stream.Collectors;

@Service
public class AlertRouteService {

    private static final Logger log = LoggerFactory.getLogger(AlertRouteService.class);

    private final ChatClient alertRouterChatClient;
    private final ChatClient generalChatClient;
    private final SopKnowledgeBase sopKnowledgeBase;
    private final OpsDiagnosticTools opsDiagnosticTools;
    private final AlertTicketService alertTicketService;

    public AlertRouteService(
            @Qualifier("alertRouterChatClient") ChatClient alertRouterChatClient,
            @Qualifier("generalChatClient") ChatClient generalChatClient,
            SopKnowledgeBase sopKnowledgeBase,
            OpsDiagnosticTools opsDiagnosticTools,
            AlertTicketService alertTicketService) {
        this.alertRouterChatClient = alertRouterChatClient;
        this.generalChatClient = generalChatClient;
        this.sopKnowledgeBase = sopKnowledgeBase;
        this.opsDiagnosticTools = opsDiagnosticTools;
        this.alertTicketService = alertTicketService;
    }

    /**
     * 完整闭环：RAG -> @Tool -> Structured Output -> HITL 工单与策略分发
     */
    public AlertRouteResponse routeAlert(String rawAlert) {
        return executePipeline(rawAlert, true);
    }

    /**
     * 仅供 Eval 自动化评测使用：只跑 AI 分析链路，不生成真实工单也不发送通知
     */
    public AlertRouteResponse dryRunForEval(String rawAlert) {
        return executePipeline(rawAlert, false);
    }

    private AlertRouteResponse executePipeline(String rawAlert, boolean createTicket) {
        long start = System.currentTimeMillis();
        ToolTraceContext.start();

        try {
            List<SopChunk> retrievedChunks = sopKnowledgeBase.search(rawAlert, 2);
            String augmentedPrompt = buildAugmentedPrompt(rawAlert, retrievedChunks);

            ResponseEntity<ChatResponse, AlertRouteDecision> result = alertRouterChatClient
                    .prompt()
                    .user(augmentedPrompt)
                    .tools(opsDiagnosticTools)
                    .call()
                    .responseEntity(AlertRouteDecision.class);

            long latencyMs = System.currentTimeMillis() - start;
            AlertRouteDecision decision = result.entity();
            Usage usage = result.response() != null ? result.response().getMetadata().getUsage() : null;

            Integer promptTokens = usage != null ? usage.getPromptTokens() : null;
            Integer completionTokens = usage != null ? usage.getCompletionTokens() : null;
            Integer totalTokens = usage != null ? usage.getTotalTokens() : null;

            List<AlertRouteResponse.SopReference> references = retrievedChunks.stream()
                    .map(c -> new AlertRouteResponse.SopReference(c.id(), c.sourceFile(), c.sectionTitle(), c.score()))
                    .toList();
            List<ToolTraceContext.ToolCallTrace> toolTraces = ToolTraceContext.getTraces();

            if (!createTicket) {
                return new AlertRouteResponse(
                        "EVAL-DRY-RUN", null, decision, List.of(),
                        references, toolTraces, latencyMs, promptTokens, completionTokens, totalTokens
                );
            }

            AlertTicket ticket = alertTicketService.createAndExecute(rawAlert, decision);
            log.info("[AlertAgent] ticket={}, status={}, severity={}, toolsCalled={}, latency={}ms",
                    ticket.ticketId(), ticket.status(), decision.severity(), toolTraces.size(), latencyMs);

            return new AlertRouteResponse(
                    ticket.ticketId(),
                    ticket.status(),
                    decision,
                    ticket.dispatchRecords(),
                    references,
                    toolTraces,
                    latencyMs,
                    promptTokens,
                    completionTokens,
                    totalTokens
            );
        } finally {
            ToolTraceContext.clear();
        }
    }

    private String buildAugmentedPrompt(String rawAlert, List<SopChunk> chunks) {
        String toolGuidance = """
                你可以使用提供的运维诊断工具（查实时指标、查 RocketMQ 堆积、查慢 SQL）。
                当告警涉及具体服务、内存、页面超时、数据库慢或消息堆积时，请**先调用相关工具核实实时数据**，再结合公司排障手册给出精准定级和具体到根因的处置动作。
                """;

        if (chunks.isEmpty()) {
            return toolGuidance + "\n未检索到匹配的公司内部 SOP，请结合工具查询结果和通用规则分析以下告警：\n" + rawAlert;
        }

        String sopContext = chunks.stream()
                .map(c -> String.format("[%s | 来源: %s - %s]\n%s",
                        c.id(), c.sourceFile(), c.sectionTitle(), c.content()))
                .collect(Collectors.joining("\n\n---\n\n"));

        return """
                %s
                以下是检索到的公司内部排障手册（SOP），如果与当前告警匹配，你必须**严格遵循手册中的定级、通知渠道、是否人工介入及标准处置动作**，并在 reason 中注明参考的 SOP 编号及工具核实到的实时数据：

                <SOP_CONTEXT>
                %s
                </SOP_CONTEXT>

                当前待分析的告警原文：
                %s
                """.formatted(toolGuidance, sopContext, rawAlert);
    }

    /**
     * Day 6 升级：带多轮会话记忆（ChatMemory）+ 工具调用的 SSE 流式排障对话
     */
    public Flux<String> streamAnalyze(String sessionId, String question) {
        String convId = (sessionId == null || sessionId.isBlank()) ? "default" : sessionId;
        return generalChatClient
                .prompt()
                .user(question)
                .tools(opsDiagnosticTools)
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, convId))
                .stream()
                .content();
    }
}
