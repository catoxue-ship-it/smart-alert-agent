# SmartAlert Agent — 企业级智能告警分析与消息路由 Agent 平台

基于 **Java 17 + Spring Boot 3.4.5 + Spring AI 1.0.9** 构建的生产级 AI Agent 工程实践项目。

针对企业监控告警“文本杂乱、错别字/口语化多、人工排障慢、误报轰炸”等痛点，将 **RAG 排障知识库、自主工具调用（`@Tool` / Function Calling）、结构化输出（Structured Output）、Human-in-the-loop 人工审批状态机、多渠道策略分发、多轮记忆（ChatMemory）与自动化评测（Eval）** 整合为一条完整可观测的后端业务闭环。

---

## 核心架构

```mermaid
flowchart TD
    A["原始告警文本 / 模糊故障反馈"] --> B["RAG 混合检索 (SopKnowledgeBase)<br/>Markdown 语义切片 + 向量/关键词 + RRF 融合"]
    B --> C["Spring AI ChatClient (ReAct Agent)"]
    C <--> D["@Tool 运维诊断工具集<br/>实时指标 / RocketMQ 堆积 / 慢 SQL"]
    C --> E["Structured Output (AlertRouteDecision)<br/>强类型 Java Record + Token/耗时可观测性"]
    E --> F{"Human-in-the-loop<br/>高风险需人工介入?"}
    F -- "否 (P2/P3 低风险)" --> G["AUTO_DISPATCHED<br/>策略模式自动多渠道分发"]
    F -- "是 (P0/P1 高风险)" --> H["PENDING_APPROVAL<br/>工单挂起等待值班审批"]
    H -- "人工 Approve" --> I["APPROVED_AND_DISPATCHED<br/>策略模式多渠道分发"]
    H -- "人工 Reject" --> J["REJECTED<br/>误报拦截，取消发送"]
```

---

## 核心特性与工程亮点

1. **生产级 RAG 排障知识库（带引用溯源）**
   - **语义切片**：按 Markdown 二级标题（`##`）切分企业排障 SOP，避免固定字数硬切截断处置步骤。
   - **混合检索 + RRF 融合**：结合字符 Bi-gram 向量相似度（抗错别字，如将“内存不20%”召回至“内存不足 20%”）与专有名词关键词匹配，通过 RRF 融合排序并设置相关性阈值防噪音。
   - **引用溯源**：接口响应返回命中的 SOP 编号、来源文件名与相关度得分，降低幻觉风险。

2. **自主工具调用（`@Tool` ReAct 循环）+ 全链路轨迹追踪**
   - 内置 3 个运维诊断工具：`checkServiceMetrics`（JVM 内存/GC/连接池）、`checkRocketMqBacklog`（消费堆积/死信队列）、`queryRecentSlowSql`（慢 SQL 与索引分析）。
   - 基于 `ThreadLocal` 实现 `ToolTraceContext`，在响应体中完整记录每次请求 Agent 调用的工具名、入参、返回值与耗时，彻底打破 AI 调用黑盒。

3. **强类型结构化输出 + 生产稳定性兜底**
   - 利用 Spring AI `responseEntity(AlertRouteDecision.class)` 将非结构化自然语言直接映射为强类型 Java 17 `record`，无缝对接下游 `if/else` 与策略路由。
   - 路由场景固定 `temperature: 0.0` 保证确定性；配置 Spring AI 指数退避重试（`max-attempts: 3`）扛住 API 超时与 429 限流；每次调用记录 `latencyMs` 与 `promptTokens / completionTokens`。

4. **Human-in-the-loop 审批状态机 + 消息中台策略模式分发**
   - **防 AI 误操作保险丝**：低风险告警自动放行（`AUTO_DISPATCHED`），高风险（P0/P1）挂起生成待审批工单（`PENDING_APPROVAL`），支持人工审批（含动态改写渠道）或驳回，并具备状态防重校验。
   - **策略模式多渠道路由**：定义统一 `NotificationChannelStrategy` 接口，Spring 自动装配 `feishu / sms / phone / email` 策略 Map，新增渠道零侵入（开闭原则）。

5. **多轮对话记忆（`ChatMemory`）+ SSE 流式排障**
   - 接入 `MessageWindowChatMemory`（滑动窗口保留最近 10 条，按 `sessionId` 隔离）防止上下文 Token 无限膨胀；通过 `Flux<String>` + `text/event-stream` 实现 SSE 逐字流式推送，降低首字延迟（TTFT）。

6. **内置自动化 Eval 评测引擎 + 可视化控制台**
   - 内置黄金回归测试集（`POST /api/eval/run`），一键量化评估分级准确率、人工审批触发准确率、工具调用命中率、平均延迟与 Token 消耗。
   - 自带零构建静态演示控制台（`http://localhost:8080/`），直观展示告警分析、工具调用轨迹、审批交互、SSE 多轮追问与 Eval 评测表。

---

## Eval 实测基准（基于 `deepseek-chat`）

| 评测指标 | 实测结果 |
| :--- | :--- |
| 分级准确率（Severity Accuracy） | **100.0%**（4/4） |
| 人工审批触发准确率（HITL Accuracy） | **100.0%**（4/4） |
| 工具调用命中率（Tool Call Accuracy） | **100.0%**（3/3） |
| 平均端到端耗时 | ~2.7s（含多轮工具调用） |

---

## 技术栈

- **核心框架**：Java 17、Spring Boot 3.4.5、Spring AI 1.0.9
- **大模型接入**：OpenAI 兼容协议（默认对接 DeepSeek `deepseek-chat`，改配置即可切换通义千问 / OpenAI / 本地 Ollama）
- **流式通信**：Reactor `Flux` + Server-Sent Events (SSE)
- **前端演示**：原生 HTML/JS（零 Node/npm 依赖，随 Spring Boot 一键启动）

---

## 快速启动

### 1. 环境要求
- JDK 17+
- Maven 3.8+
- DeepSeek API Key（或任意 OpenAI 协议兼容模型的 API Key）

### 2. 配置环境变量
复制示例文件并填入你的 API Key（`.env` 已加入 `.gitignore`，不会被提交）：
```bash
cp .env.example .env
```
编辑 `.env`：
```properties
DEEPSEEK_API_KEY=your-api-key-here
DEEPSEEK_BASE_URL=https://api.deepseek.com
DEEPSEEK_MODEL=deepseek-chat
```

### 3. 启动服务
```bash
mvn spring-boot:run
```
> 若本机存在多个 JDK 版本，请指定 JDK 17 启动，例如：
> `JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-17.jdk/Contents/Home mvn spring-boot:run`

### 4. 打开可视化演示台
浏览器访问：**`http://localhost:8080/`**

---

## 核心 API 速查

| 方法与路径 | 说明 |
| :--- | :--- |
| `POST /api/alert/route` | 核心 Agent 入口：RAG + `@Tool` + 结构化路由 + HITL 工单状态机 |
| `GET /api/alert/tickets` | 查询所有告警工单（含待人工审批列表） |
| `POST /api/alert/tickets/{ticketId}/approve` | 人工审批通过并触发多渠道策略分发（支持 `overrideChannels`） |
| `POST /api/alert/tickets/{ticketId}/reject` | 人工驳回（误报取消发送） |
| `GET /api/rag/search?q=...` | RAG 混合检索调试接口（查看召回的 SOP 切片与分数） |
| `GET /api/alert/stream?sessionId=xxx&q=...` | SSE 流式多轮排障对话（支持 `ChatMemory` 记忆与工具调用） |
| `POST /api/eval/run` | 运行自动化 Eval 评测集，输出准确率与性能报告 |

示例请求：
```bash
curl -X POST http://localhost:8080/api/alert/route \
  -H "Content-Type: application/json" \
  -d '{"rawAlert":"后管服务页面查得特别慢，用户反馈一直在转圈，帮我查查怎么回事"}'
```

---

## 目录结构

```text
src/main/
├── resources/
│   ├── application.yml               # Spring AI 模型、温度、重试配置
│   ├── knowledge/*.md                # 企业排障 SOP 知识库（支持热扩展）
│   └── static/index.html             # 零依赖可视化演示控制台
└── java/com/alertagent/
    ├── config/AiClientConfig.java    # ChatClient 与滑动窗口 ChatMemory 装配
    ├── rag/SopKnowledgeBase.java     # Markdown 语义切片 + 混合检索 + RRF
    ├── tool/OpsDiagnosticTools.java  # @Tool 运维诊断工具集 + ThreadLocal 轨迹追踪
    ├── notify/                       # 多渠道通知策略模式（Feishu/SMS/Phone/Email）
    ├── workflow/                     # Human-in-the-loop 审批工单状态机
    ├── eval/AlertEvalService.java    # 自动化 Eval 回归评测引擎
    ├── service/AlertRouteService.java
    └── controller/AlertAgentController.java
```

---

## 生产演进规划（Architecture Roadmap）

当前版本以“零外部中间件、1 分钟本地一键跑通”为目标，生产环境可直接平滑替换以下组件（上层编排代码零侵入）：
- **向量存储与 Embedding**：将本地混合检索向量层替换为 `PgVectorStore` + `BGE-M3` / 阿里云百炼 `text-embedding-v3`，并引入 Cross-Encoder Rerank。
- **会话记忆与工单持久化**：`ChatMemory` 切换至 Redis（带 TTL）支持集群共享；`AlertTicket` 落库 MySQL / PolarDB，审批接口加 Redis 分布式锁保证幂等。
- **诊断工具与协议**：将模拟监控工具对接真实 Prometheus、RocketMQ Admin、慢 SQL 平台，并演进为标准 **MCP（Model Context Protocol）Server** 供多 Agent 复用。
- **可观测与评估**：接入 Micrometer / OpenTelemetry + Langfuse 追踪全链路 Trace 与 Token 成本，扩展 LLM-as-a-Judge 评测开放式回复质量。
