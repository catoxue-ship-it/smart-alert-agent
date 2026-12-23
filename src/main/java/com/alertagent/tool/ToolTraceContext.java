package com.alertagent.tool;

import java.util.ArrayList;
import java.util.List;

/**
 * 基于 ThreadLocal 的单次请求工具调用轨迹记录器
 * 用于在返回给前端/日志中完整还原 Agent 的“思考 -> 调工具 -> 观察结果”链路（可观测性）。
 */
public final class ToolTraceContext {

    public record ToolCallTrace(
            String toolName,
            String arguments,
            String result,
            long durationMs
    ) {
    }

    private static final ThreadLocal<List<ToolCallTrace>> HOLDER = ThreadLocal.withInitial(ArrayList::new);

    private ToolTraceContext() {
    }

    public static void start() {
        HOLDER.set(new ArrayList<>());
    }

    public static void record(String toolName, String arguments, String result, long durationMs) {
        List<ToolCallTrace> traces = HOLDER.get();
        if (traces != null) {
            traces.add(new ToolCallTrace(toolName, arguments, result, durationMs));
        }
    }

    public static List<ToolCallTrace> getTraces() {
        List<ToolCallTrace> traces = HOLDER.get();
        return traces == null ? List.of() : List.copyOf(traces);
    }

    public static void clear() {
        HOLDER.remove();
    }
}
