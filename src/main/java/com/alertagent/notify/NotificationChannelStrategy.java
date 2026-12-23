package com.alertagent.notify;

import com.alertagent.model.AlertRouteDecision;

/**
 * 消息中台核心设计：通知渠道策略接口（Strategy Pattern）
 * 新增钉钉/企微/Webhook 等渠道时，只需新增一个实现类并加 @Component，核心编排代码零改动（开闭原则）。
 */
public interface NotificationChannelStrategy {

    /**
     * 渠道标识：feishu / sms / phone / email
     */
    String channelCode();

    /**
     * 执行该渠道的消息发送
     */
    DispatchRecord send(String ticketId, AlertRouteDecision decision);
}
