package com.alertagent.notify;

import java.time.Instant;

/**
 * 单条通知渠道的发送回执记录
 */
public record DispatchRecord(
        String channel,
        boolean success,
        String detail,
        Instant dispatchedAt
) {
}
