package com.alertagent.rag;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Day 3 核心组件：企业排障 SOP 知识库（切片 + 混合检索）
 *
 * 面试重点架构说明：
 * 1. 切片策略（Chunking）：按 Markdown 二级标题 (##) 做语义切分，避免按固定字数硬切导致 SOP 步骤被截断。
 * 2. 混合检索（Hybrid Search）：
 *    - 路 1：字符 Bi-gram 向量余弦相似度（抗错别字/口语化，如“内存不20%”仍可命中“内存不足 20%”）
 *    - 路 2：关键词/术语精确匹配（保证“发票中心”“RocketMQ”“TikTok”“502”等专有名词高召回）
 *    - 融合：RRF（Reciprocal Rank Fusion 倒数排名融合）+ 最低相关性阈值过滤（防噪音导致幻觉）
 * 3. 生产演进：本地零依赖跑通闭环后，只需把向量计算替换为阿里云百炼/BGE-M3 Embedding + PgVectorStore，上层业务代码零改动。
 */
@Component
public class SopKnowledgeBase {

    private static final Logger log = LoggerFactory.getLogger(SopKnowledgeBase.class);
    private static final Pattern TERM_PATTERN = Pattern.compile("[a-zA-Z0-9_-]+|[\\u4e00-\\u9fa5]{2,}");

    private final List<IndexedChunk> index = new ArrayList<>();

    private record IndexedChunk(
            String id,
            String sourceFile,
            String sectionTitle,
            String content,
            Map<String, Double> bigramVector,
            double vectorNorm,
            Set<String> terms
    ) {
    }

    @PostConstruct
    public void loadKnowledgeBase() throws IOException {
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        Resource[] resources = resolver.getResources("classpath:knowledge/*.md");

        int chunkSeq = 1;
        for (Resource resource : resources) {
            String filename = Objects.requireNonNullElse(resource.getFilename(), "unknown.md");
            String markdown = resource.getContentAsString(StandardCharsets.UTF_8);

            // 按 Markdown 二级标题 (## ) 语义切分（(?m) 开启多行模式匹配每一行开头的 ##）
            String[] sections = markdown.split("(?m)(?=^##\\s+)", -1);
            String docTitle = "";
            for (String rawSection : sections) {
                String section = rawSection.trim();
                if (section.isEmpty()) {
                    continue;
                }
                if (section.startsWith("# ") && !section.startsWith("## ")) {
                    docTitle = section.lines().findFirst().orElse("").replaceFirst("^#\\s+", "").trim();
                    continue;
                }

                String sectionTitle = section.lines().findFirst().orElse("未命名章节")
                        .replaceFirst("^##\\s+", "").trim();
                String fullText = (docTitle.isEmpty() ? "" : "【文档：" + docTitle + "】\n") + section;

                Map<String, Double> vec = buildBigramVector(fullText);
                double norm = computeNorm(vec);
                Set<String> terms = extractTerms(fullText);

                index.add(new IndexedChunk(
                        "SOP-" + (chunkSeq++),
                        filename,
                        sectionTitle,
                        fullText,
                        vec,
                        norm,
                        terms
                ));
            }
        }
        log.info("[RAG] 排障知识库加载完成，共切分 {} 个语义片段", index.size());
    }

    /**
     * 混合检索：向量相似度 + 关键词匹配 -> RRF 融合排序
     */
    public List<SopChunk> search(String query, int topK) {
        if (query == null || query.isBlank() || index.isEmpty()) {
            return List.of();
        }

        Map<String, Double> queryVec = buildBigramVector(query);
        double queryNorm = computeNorm(queryVec);
        Set<String> queryTerms = extractTerms(query);

        // 1. 计算两路得分
        Map<String, Double> vecScores = new HashMap<>();
        Map<String, Double> kwScores = new HashMap<>();
        for (IndexedChunk chunk : index) {
            double vScore = cosineSimilarity(queryVec, queryNorm, chunk.bigramVector(), chunk.vectorNorm());
            double kScore = keywordOverlapScore(query, queryTerms, chunk);
            vecScores.put(chunk.id(), vScore);
            kwScores.put(chunk.id(), kScore);
        }

        // 2. 分别按两路得分降序排名
        List<IndexedChunk> byVec = index.stream()
                .sorted(Comparator.comparingDouble((IndexedChunk c) -> vecScores.get(c.id())).reversed())
                .toList();
        List<IndexedChunk> byKw = index.stream()
                .sorted(Comparator.comparingDouble((IndexedChunk c) -> kwScores.get(c.id())).reversed())
                .toList();

        // 3. RRF 倒数排名融合：score = 1/(k + rank_vec) + 1/(k + rank_kw)
        final double rrfK = 10.0;
        Map<String, Double> rrfScores = new HashMap<>();
        for (int i = 0; i < byVec.size(); i++) {
            String id = byVec.get(i).id();
            if (vecScores.get(id) > 0.05) {
                rrfScores.merge(id, 1.0 / (rrfK + i + 1), Double::sum);
            }
        }
        for (int i = 0; i < byKw.size(); i++) {
            String id = byKw.get(i).id();
            if (kwScores.get(id) > 0.0) {
                rrfScores.merge(id, 1.0 / (rrfK + i + 1), Double::sum);
            }
        }

        // 4. 过滤掉完全无关的片段，取 Top-K
        return index.stream()
                .filter(c -> rrfScores.getOrDefault(c.id(), 0.0) > 0.0)
                .filter(c -> vecScores.get(c.id()) >= 0.08 || kwScores.get(c.id()) >= 1.0)
                .sorted(Comparator.comparingDouble((IndexedChunk c) -> rrfScores.get(c.id())).reversed())
                .limit(topK)
                .map(c -> new SopChunk(
                        c.id(),
                        c.sourceFile(),
                        c.sectionTitle(),
                        c.content(),
                        Math.round(vecScores.get(c.id()) * 1000.0) / 1000.0
                ))
                .toList();
    }

    private Map<String, Double> buildBigramVector(String text) {
        String normalized = text.toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Punct}，。！？、：【】（）《》]+", "");
        Map<String, Double> freq = new HashMap<>();
        for (int i = 0; i < normalized.length() - 1; i++) {
            String bigram = normalized.substring(i, i + 2);
            freq.merge(bigram, 1.0, Double::sum);
        }
        return freq;
    }

    private double computeNorm(Map<String, Double> vec) {
        double sum = 0.0;
        for (double v : vec.values()) {
            sum += v * v;
        }
        return Math.sqrt(sum);
    }

    private double cosineSimilarity(Map<String, Double> a, double normA, Map<String, Double> b, double normB) {
        if (normA == 0.0 || normB == 0.0) {
            return 0.0;
        }
        double dot = 0.0;
        for (Map.Entry<String, Double> entry : a.entrySet()) {
            Double bv = b.get(entry.getKey());
            if (bv != null) {
                dot += entry.getValue() * bv;
            }
        }
        return dot / (normA * normB);
    }

    private Set<String> extractTerms(String text) {
        Set<String> result = new HashSet<>();
        Matcher matcher = TERM_PATTERN.matcher(text.toLowerCase(Locale.ROOT));
        while (matcher.find()) {
            result.add(matcher.group());
        }
        return result;
    }

    private double keywordOverlapScore(String rawQuery, Set<String> queryTerms, IndexedChunk chunk) {
        String lowerContent = chunk.content().toLowerCase(Locale.ROOT);
        String lowerTitle = chunk.sectionTitle().toLowerCase(Locale.ROOT);
        double score = 0.0;
        for (String term : queryTerms) {
            if (term.length() < 2) {
                continue;
            }
            // 对中文短语做 2~4 字子串滑动，提升“发票中心服务”命中“发票中心”的召回率
            if (lowerTitle.contains(term)) {
                score += 3.0;
            } else if (lowerContent.contains(term)) {
                score += 1.5;
            } else if (term.length() >= 4) {
                for (int i = 0; i <= term.length() - 2; i += 2) {
                    String sub = term.substring(i, Math.min(i + 2, term.length()));
                    if (sub.length() == 2 && lowerContent.contains(sub)) {
                        score += 0.5;
                    }
                }
            }
        }
        if (rawQuery.toLowerCase(Locale.ROOT).contains("502") && lowerContent.contains("502")) {
            score += 2.0;
        }
        return score;
    }
}
