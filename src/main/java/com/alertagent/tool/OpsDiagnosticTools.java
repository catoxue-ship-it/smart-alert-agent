package com.alertagent.tool;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * Day 4 核心组件：Agent 的“手脚” —— 运维诊断工具集（Spring AI @Tool / Function Calling）
 *
 * 原理说明：
 * Spring AI 会把 @Tool 和 @ToolParam 的描述转为 JSON Schema 发给 DeepSeek；
 * 当大模型判断“光看告警文字信息不够，需要查实时监控”时，会自主决定调用哪个工具、传什么参数，
 * Spring AI 自动执行下面的 Java 方法，把返回值再喂回给大模型继续推理（ReAct 循环）。
 *
 * 注：当前返回模拟监控数据以便本地离线演示；生产中直接替换成 Prometheus / RocketMQ Admin / PolarDB 慢查询接口即可。
 */
@Component
public class OpsDiagnosticTools {

    private static final Logger log = LoggerFactory.getLogger(OpsDiagnosticTools.class);

    @Tool(description = "查询指定微服务的实时运行指标，包括 JVM 内存使用率、剩余内存百分比、老年代占用、FullGC 次数和数据库连接池状态")
    public String checkServiceMetrics(
            @ToolParam(description = "服务名称，例如 invoice-center（发票中心）、admin-center（后管服务）、message-hub（消息中台）")
            String serviceName) {
        long start = System.currentTimeMillis();
        String key = serviceName == null ? "" : serviceName.toLowerCase(Locale.ROOT);
        String result;

        if (key.contains("invoice") || key.contains("发票")) {
            result = "服务[invoice-center]实时监控：堆内存已用 86%（剩余可用仅 14%），老年代占用 88%，近 5 分钟 FullGC 4 次，疑似 PDF 渲染缓存持续上涨。";
        } else if (key.contains("admin") || key.contains("后管")) {
            result = "服务[admin-center]实时监控：CPU 45%，堆内存已用 58%（正常），但数据库连接池活跃连接 48/50（接近打满），平均请求 RT 3.4s。";
        } else if (key.contains("message") || key.contains("消息") || key.contains("order") || key.contains("订单")) {
            result = "服务[message-hub]实时监控：CPU 78%，消费线程池活跃 64/64（已满），下游短信网关平均 RT 从 120ms 飙升至 2800ms。";
        } else {
            result = "服务[" + serviceName + "]实时监控：CPU 30%，内存已用 52%，实例状态 UP，暂未发现异常指标。";
        }

        long cost = System.currentTimeMillis() - start;
        log.info("[ToolCall] checkServiceMetrics(serviceName={}) -> {}", serviceName, result);
        ToolTraceContext.record("checkServiceMetrics", "serviceName=" + serviceName, result, cost);
        return result;
    }

    @Tool(description = "查询消息中台 RocketMQ 指定消费组的实时消息堆积量、消费 TPS 和死信队列数量")
    public String checkRocketMqBacklog(
            @ToolParam(description = "业务关键词或消费组名称，例如 order-consumer（订单消费组）、sms-consumer（短信消费组）")
            String consumerGroup) {
        long start = System.currentTimeMillis();
        String key = consumerGroup == null ? "" : consumerGroup.toLowerCase(Locale.ROOT);
        String result;

        if (key.contains("order") || key.contains("订单") || key.contains("pay") || key.contains("支付")) {
            result = "RocketMQ 消费组[order-notify-group]：当前堆积 68,400 条（持续上升），消费 TPS 降至 120/s，死信队列 %DLQ% 新增 340 条，存在 2 个消费者节点心跳超时。";
        } else if (key.contains("sms") || key.contains("短信") || key.contains("message") || key.contains("消息")) {
            result = "RocketMQ 消费组[sms-dispatch-group]：当前堆积 18,500 条，主短信通道返回大量 429 限流错误，死信队列 0 条。";
        } else {
            result = "RocketMQ 消费组[" + consumerGroup + "]：当前堆积 120 条（正常水位），消费 TPS 850/s，死信队列 0 条。";
        }

        long cost = System.currentTimeMillis() - start;
        log.info("[ToolCall] checkRocketMqBacklog(consumerGroup={}) -> {}", consumerGroup, result);
        ToolTraceContext.record("checkRocketMqBacklog", "consumerGroup=" + consumerGroup, result, cost);
        return result;
    }

    @Tool(description = "查询指定服务近 10 分钟内的数据库慢 SQL 记录，包含执行耗时、扫描行数和索引命中情况")
    public String queryRecentSlowSql(
            @ToolParam(description = "服务名称，例如 admin-center（后管服务）、message-hub（消息中台）")
            String serviceName) {
        long start = System.currentTimeMillis();
        String key = serviceName == null ? "" : serviceName.toLowerCase(Locale.ROOT);
        String result;

        if (key.contains("admin") || key.contains("后管") || key.contains("message") || key.contains("消息")) {
            result = "慢 SQL 记录[admin-center]：SELECT * FROM msg_send_record WHERE status=1 ORDER BY create_time DESC LIMIT 50000,20；平均耗时 4.8s，全表扫描 48 万行，未命中联合索引（idx_status_create_time 缺失）。";
        } else {
            result = "慢 SQL 记录[" + serviceName + "]：近 10 分钟无超过 1 秒的慢 SQL。";
        }

        long cost = System.currentTimeMillis() - start;
        log.info("[ToolCall] queryRecentSlowSql(serviceName={}) -> {}", serviceName, result);
        ToolTraceContext.record("queryRecentSlowSql", "serviceName=" + serviceName, result, cost);
        return result;
    }
}
