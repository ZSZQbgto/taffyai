package com.tfyai.service;

import java.util.ArrayList;
import java.util.List;

/**
 * 语料 Embedding 向量索引（内存只读快照）。
 * <p>文档向量由外部 {@code EmbeddingModel}（如 DashScope text-embedding）预先计算，
 * 本类只做「归一化 + 余弦相似度排序」，与 {@link CorpusVectorIndex}（TF-IDF）互为
 * 主/降级两套检索：语义向量精度更高，但依赖模型服务；模型不可用时由上层自动切回 TF-IDF。</p>
 * <p>线程安全：构建后字段全部只读，上层用不可变快照原子替换。</p>
 */
public final class CorpusEmbeddingIndex {

    /** 每条向量对应的语料原文。 */
    private final List<String> docs;
    /** 归一化后的文档向量（角度归一，点积即余弦相似度）。 */
    private final float[][] vectors;

    public CorpusEmbeddingIndex(List<String> docs, float[][] vectors) {
        this.docs = List.copyOf(docs);
        this.vectors = vectors;
    }

    /** 语料规模。 */
    public int size() {
        return docs.size();
    }

    /**
     * 检索：对查询向量与每个文档向量计算余弦相似度，返回最相关的前 topK 条原文。
     */
    public List<String> retrieve(float[] queryVector, int topK) {
        if (docs.isEmpty() || queryVector == null) {
            return List.of();
        }
        float[] q = normalize(queryVector);
        List<Scored> scored = new ArrayList<>(docs.size());
        for (int i = 0; i < docs.size(); i++) {
            scored.add(new Scored(i, cosine(q, vectors[i])));
        }
        scored.sort((a, b) -> Float.compare(b.score, a.score));
        int k = Math.min(Math.max(topK, 1), scored.size());
        List<String> out = new ArrayList<>(k);
        for (int i = 0; i < k; i++) {
            out.add(docs.get(scored.get(i).index));
        }
        return out;
    }

    private record Scored(int index, float score) {
    }

    private static float cosine(float[] a, float[] b) {
        float dot = 0f;
        int n = Math.min(a.length, b.length);
        for (int i = 0; i < n; i++) {
            dot += a[i] * b[i];
        }
        return dot; // 二者都归一化，点积即余弦
    }

    /** 向量角度归一（零向量原样返回）。 */
    public static float[] normalize(float[] v) {
        double sum = 0;
        for (float d : v) {
            sum += (double) d * d;
        }
        if (sum <= 0) {
            return v;
        }
        float len = (float) Math.sqrt(sum);
        float[] out = new float[v.length];
        for (int i = 0; i < v.length; i++) {
            out[i] = v[i] / len;
        }
        return out;
    }
}
