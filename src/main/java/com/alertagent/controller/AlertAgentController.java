package com.alertagent.controller;

import com.alertagent.eval.AlertEvalService;
import com.alertagent.model.AlertRequest;
import com.alertagent.model.AlertRouteResponse;
import com.alertagent.rag.SopChunk;
import com.alertagent.rag.SopKnowledgeBase;
import com.alertagent.service.AlertRouteService;
import com.alertagent.workflow.AlertTicket;
import com.alertagent.workflow.AlertTicketService;
import com.alertagent.workflow.ApprovalRequest;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class AlertAgentController {

    private final AlertRouteService alertRouteService;
    private final SopKnowledgeBase sopKnowledgeBase;
    private final AlertTicketService alertTicketService;
    private final AlertEvalService alertEvalService;

    public AlertAgentController(
            AlertRouteService alertRouteService,
            SopKnowledgeBase sopKnowledgeBase,
            AlertTicketService alertTicketService,
            AlertEvalService alertEvalService) {
        this.alertRouteService = alertRouteService;
        this.sopKnowledgeBase = sopKnowledgeBase;
        this.alertTicketService = alertTicketService;
        this.alertEvalService = alertEvalService;
    }

    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "UP", "service", "smart-alert-agent");
    }

    /**
     * 核心 Agent 入口：RAG + @Tool + Structured Output + HITL 工作流
     */
    @PostMapping("/alert/route")
    public AlertRouteResponse routeAlert(@Valid @RequestBody AlertRequest request) {
        return alertRouteService.routeAlert(request.rawAlert());
    }

    @GetMapping("/alert/tickets")
    public List<AlertTicket> listTickets() {
        return alertTicketService.listTickets();
    }

    @PostMapping("/alert/tickets/{ticketId}/approve")
    public AlertTicket approveTicket(
            @PathVariable String ticketId,
            @RequestBody(required = false) ApprovalRequest request) {
        return alertTicketService.approve(ticketId, request);
    }

    @PostMapping("/alert/tickets/{ticketId}/reject")
    public AlertTicket rejectTicket(
            @PathVariable String ticketId,
            @RequestBody(required = false) ApprovalRequest request) {
        return alertTicketService.reject(ticketId, request);
    }

    @GetMapping("/rag/search")
    public List<SopChunk> searchSop(
            @RequestParam("q") String query,
            @RequestParam(value = "topK", defaultValue = "2") int topK) {
        return sopKnowledgeBase.search(query, topK);
    }

    /**
     * SSE 流式多轮排障对话（支持 sessionId 记忆隔离）
     */
    @GetMapping(value = "/alert/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<String> streamAnalyze(
            @RequestParam(value = "sessionId", defaultValue = "default") String sessionId,
            @RequestParam("q") String question) {
        return alertRouteService.streamAnalyze(sessionId, question);
    }

    /**
     * Day 6：一键运行自动化 Eval 评测集，输出准确率与性能报告
     */
    @PostMapping("/eval/run")
    public AlertEvalService.EvalReport runEval() {
        return alertEvalService.runEvaluation();
    }
}
