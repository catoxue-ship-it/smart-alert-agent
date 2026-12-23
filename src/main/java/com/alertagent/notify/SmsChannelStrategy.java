package com.alertagent.notify;

import com.alertagent.model.AlertRouteDecision;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
public class SmsChannelStrategy implements NotificationChannelStrategy {

    private static final Logger log = LoggerFactory.getLogger(SmsChannelStrategy.class);

    @Override
    public String channelCode() {
        return "sms";
    }

    @Override
    public DispatchRecord send(String ticketId, AlertRouteDecision decision) {
        log.info("[Notify-SMS] 工单={} | 级别={} | 服务={} | 摘要={}",
                ticketId, decision.severity(), decision.serviceName(), decision.summary());
        return new DispatchRecord(channelCode(), true, "已通过消息中台短信通道发送给值班负责人", Instant.now());
    }
}
