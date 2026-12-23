package com.alertagent.notify;

import com.alertagent.model.AlertRouteDecision;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 策略路由分发器：Spring 自动收集所有 NotificationChannelStrategy 实现并按 channelCode 注册到 Map
 */
@Service
public class NotificationDispatcher {

    private static final Logger log = LoggerFactory.getLogger(NotificationDispatcher.class);

    private final Map<String, NotificationChannelStrategy> strategyMap;

    public NotificationDispatcher(List<NotificationChannelStrategy> strategies) {
        this.strategyMap = strategies.stream()
                .collect(Collectors.toMap(
                        s -> s.channelCode().toLowerCase(Locale.ROOT),
                        Function.identity()
                ));
        log.info("[Notify] 已注册多渠道通知策略: {}", strategyMap.keySet());
    }

    public List<DispatchRecord> dispatch(String ticketId, AlertRouteDecision decision, List<String> targetChannels) {
        if (targetChannels == null || targetChannels.isEmpty()) {
            return List.of();
        }
        List<DispatchRecord> records = new ArrayList<>();
        for (String rawChannel : targetChannels) {
            String code = rawChannel == null ? "" : rawChannel.trim().toLowerCase(Locale.ROOT);
            NotificationChannelStrategy strategy = strategyMap.get(code);
            if (strategy == null) {
                log.warn("[Notify] 未找到渠道策略: {}, ticketId={}", code, ticketId);
                records.add(new DispatchRecord(code, false, "不支持的通知渠道", Instant.now()));
                continue;
            }
            records.add(strategy.send(ticketId, decision));
        }
        return records;
    }
}
