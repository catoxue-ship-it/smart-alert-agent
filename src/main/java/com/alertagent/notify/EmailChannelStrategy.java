package com.alertagent.notify;

import com.alertagent.model.AlertRouteDecision;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
public class EmailChannelStrategy implements NotificationChannelStrategy {

    private static final Logger log = LoggerFactory.getLogger(EmailChannelStrategy.class);

    @Override
    public String channelCode() {
        return "email";
    }

    @Override
    public DispatchRecord send(String ticketId, AlertRouteDecision decision) {
        log.info("[Notify-Email] 工单={} | 级别={} | 服务={} | 摘要={}",
                ticketId, decision.severity(), decision.serviceName(), decision.summary());
        return new DispatchRecord(channelCode(), true, "已发送低优巡检告警邮件", Instant.now());
    }
}
