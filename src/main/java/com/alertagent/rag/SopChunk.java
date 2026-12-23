package com.alertagent.rag;

/**
 * 知识库切片（Chunk）数据模型
 * 包含文本内容 + 来源元数据（用于引用溯源，防止模型胡编乱造）+ 检索相关度得分。
 */
public record SopChunk(
        String id,
        String sourceFile,
        String sectionTitle,
        String content,
        double score
) {
}
