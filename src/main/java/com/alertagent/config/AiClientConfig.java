package com.alertagent.config;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 统一装配 ChatClient 与滑动窗口多轮记忆（ChatMemory）
 * 面试说明：当前使用内存滑动窗口（保留最近 10 条防上下文 Token 爆炸）；
 * 生产集群部署时，只需实现 ChatMemoryRepository 持久化到 Redis 并设置 TTL 即可。
 */
@Configuration
public class AiClientConfig {

    private static final String ROUTER_SYSTEM_PROMPT = """
            你是一个企业级消息中台的智能告警路由专家。
            你的职责是根据输入的告警原文，准确评估故障级别、涉及服务、通知渠道以及是否需要人工介入。
            分级与渠道规则：
            - P0（核心业务中断/资金交易受损）：channels 必须包含 ["phone", "sms", "feishu"]，needHumanApproval 为 true
            - P1（严重故障/部分功能不可用）：channels 包含 ["sms", "feishu"]，needHumanApproval 视影响面决定
            - P2（一般异常/可控告警）：channels 包含 ["feishu"]，needHumanApproval 为 false
            - P3（低优提醒/已自动恢复）：channels 仅包含 ["email"]，needHumanApproval 为 false
            请严格按要求的 JSON 结构返回，summary 控制在 50 字以内。
            """;

    @Bean
    public ChatMemory chatMemory() {
        return MessageWindowChatMemory.builder()
                .maxMessages(10)
                .build();
    }

    @Bean
    public ChatClient alertRouterChatClient(ChatClient.Builder builder) {
        return builder
                .defaultSystem(ROUTER_SYSTEM_PROMPT)
                .build();
    }

    @Bean
    public ChatClient generalChatClient(ChatClient.Builder builder, ChatMemory chatMemory) {
        return builder
                .defaultSystem("你是一名资深后端与运维架构师，擅长消息中台、微服务高可用与故障排查。你可以调用诊断工具查询实时指标、RocketMQ堆积和慢SQL，结合上下文简洁回答用户追问。")
                .defaultAdvisors(MessageChatMemoryAdvisor.builder(chatMemory).build())
                .build();
    }
}
