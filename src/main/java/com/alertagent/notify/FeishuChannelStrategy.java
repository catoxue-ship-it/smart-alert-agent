package com.alertagent.notify;

import com.alertagent.model.AlertRouteDecision;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
public class FeishuChannelStrategy implements NotificationChannelStrategy {

    private static final Logger log = LoggerFactory.getLogger(FeishuChannelStrategy.class);

    @Override
    public String channelCode() {
        return "feishu";
    }

    @Override
    public DispatchRecord send(String ticketId, AlertRouteDecision decision) {
        String msg = String.format("[飞书卡片] 工单=%s | 级别=%s | 服务=%s | 摘要=%s | 建议=%s",
                ticketId, decision.severity(), decision.serviceName(),
                decision.summary(), decision.suggestedAction());
        log.info("[Notify-Feishu] {}", msg);
        return new DispatchRecord(channelCode(), true, "已推送飞书告警群卡片", Instant.now());
    }
}
