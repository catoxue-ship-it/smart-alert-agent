package com.alertagent.notify;

import com.alertagent.model.AlertRouteDecision;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
public class PhoneChannelStrategy implements NotificationChannelStrategy {

    private static final Logger log = LoggerFactory.getLogger(PhoneChannelStrategy.class);

    @Override
    public String channelCode() {
        return "phone";
    }

    @Override
    public DispatchRecord send(String ticketId, AlertRouteDecision decision) {
        log.warn("[Notify-Phone] 紧急语音外呼！工单={} | 级别={} | 服务={} | 摘要={}",
                ticketId, decision.severity(), decision.serviceName(), decision.summary());
        return new DispatchRecord(channelCode(), true, "已触发 P0 紧急语音外呼值班经理", Instant.now());
    }
}
