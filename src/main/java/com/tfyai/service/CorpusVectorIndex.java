package com.tfyai.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 轻量纯 Java 语料向量检索（TF-IDF 字符 n-gram + 余弦相似度）。
 * <ul>
 *   <li><b>无需外部向量数据库</b>（不用 Milvus / Embedding 服务），进程内即可运行；</li>
 *   <li>中文场景用「字符 2-gram + 3-gram」词组法做文档向量，配合 TF-IDF 加权与余弦距离排序；</li>
 *   <li>对一段查询召回语料中最相关的前 K 条。</li>
 * </ul>
 * 线程安全：索引构建后只读；{@link #rebuild} 用不可变快照原子替换。
 */
public final class CorpusVectorIndex {

    /** 归一后的 TF-IDF 文档向量（角度归一，供余弦相似度直接点积）。 */
    private final List<double[]> docVectors;
    /** 每条向量对应的语料原文。 */
    private final List<String> docs;
    /** IDL 向量：每词 1/sqrt(df)。 */
    private final Map<String, Double> idf;
    /** 字词 -> id 映射。 */
    private final Map<String, Integer> vocab;

    /** 构建一个空索引。 */
    public CorpusVectorIndex() {
        this.docs = List.of();
        this.docVectors = List.of();
        this.idf = Map.of();
        this.vocab = Map.of();
    }

    private CorpusVectorIndex(List<String> docs, List<double[]> docVectors,
                              Map<String, Double> idf, Map<String, Integer> vocab) {
        this.docs = docs;
        this.docVectors = docVectors;
        this.idf = idf;
        this.vocab = vocab;
    }

    /** 语料规模。 */
    public int size() {
        return docs.size();
    }

    /** 由语料重建索引。 */
    public CorpusVectorIndex rebuild(List<String> corpus) {
        List<String> normalized = new ArrayList<>(corpus.size());
        List<List<String>> tokenized = new ArrayList<>(corpus.size());
        Map<String, Integer> df = new HashMap<>();
        for (String text : corpus) {
            String norm = normalize(text);
            normalized.add(norm);
            Set<String> terms = tokenize(norm);
            tokenized.add(new ArrayList<>(terms));
            for (String t : terms) {
                df.merge(t, 1, Integer::sum);
            }
        }

        // 词表 + IDF（平滑：ln((N+1)/(df+1))+1）
        int n = corpus.size() == 0 ? 1 : corpus.size();
        Map<String, Double> idf = new HashMap<>();
        Map<String, Integer> vocab = new HashMap<>();
        int id = 0;
        List<String> sortedTerms = new ArrayList<>(df.keySet());
        Collections.sort(sortedTerms);
        for (String t : sortedTerms) {
            vocab.put(t, id++);
            idf.put(t, Math.log((n + 1.0) / (df.get(t) + 1.0)) + 1.0);
        }

        // 文档向量
        List<double[]> vs = new ArrayList<>(normalized.size());
        for (int i = 0; i < normalized.size(); i++) {
            vs.add(tfidfVector(tokenized.get(i), vocab, idf));
        }
        return new CorpusVectorIndex(normalized, vs, idf, vocab);
    }

    /**
     * 检索：对 query 与每个文档计算余弦相似度，返回最相关的前 topK 条原文。
     */
    public List<String> retrieve(String query, int topK) {
        if (docs.isEmpty() || query == null || query.isBlank()) {
            return List.of();
        }
        Set<String> qTerms = tokenize(normalize(query));
        List<Scored> scored = new ArrayList<>(docs.size());
        for (int i = 0; i < docs.size(); i++) {
            double sim = cosine(queryVector(qTerms), docVectors.get(i));
            scored.add(new Scored(i, sim));
        }
        scored.sort((a, b) -> Double.compare(b.score, a.score));
        int k = Math.min(Math.max(topK, 1), scored.size());
        List<String> out = new ArrayList<>(k);
        for (int i = 0; i < k; i++) {
            out.add(docs.get(scored.get(i).index));
        }
        return out;
    }

    private record Scored(int index, double score) {
    }

    /** 查询向量（词频 × idf，归一）。 */
    private double[] queryVector(Set<String> terms) {
        double[] vec = new double[vocab.size()];
        for (String t : terms) {
            Integer idx = vocab.get(t);
            if (idx == null) {
                continue;
            }
            // 查询侧用纯 idf（词频均为 1）
            vec[idx] = idf.getOrDefault(t, 0.0);
        }
        return normalize(vec);
    }

    /** 文档向量（tf=次数；用 hit 计数加权）。 */
    private double[] tfidfVector(List<String> terms, Map<String, Integer> vocab, Map<String, Double> idf) {
        double[] vec = new double[vocab.size()];
        Map<String, Integer> freq = new HashMap<>();
        for (String t : terms) {
            freq.merge(t, 1, Integer::sum);
        }
        for (Map.Entry<String, Integer> e : freq.entrySet()) {
            Integer idx = vocab.get(e.getKey());
            if (idx == null) {
                continue;
            }
            vec[idx] = e.getValue() * idf.getOrDefault(e.getKey(), 0.0);
        }
        return normalize(vec);
    }

    private static double cosine(double[] a, double[] b) {
        double dot = 0;
        int n = Math.min(a.length, b.length);
        for (int i = 0; i < n; i++) {
            dot += a[i] * b[i];
        }
        return dot; // 二者都归一化，点积即余弦
    }

    private static double[] normalize(double[] v) {
        double sum = 0;
        for (double d : v) {
            sum += d * d;
        }
        if (sum <= 0) {
            return v;
        }
        double len = Math.sqrt(sum);
        double[] out = new double[v.length];
        for (int i = 0; i < v.length; i++) {
            out[i] = v[i] / len;
        }
        return out;
    }

    /** 归一化：去空白/标点（中文文案忽略标点，只留中英文数字）。 */
    private static String normalize(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetterOrDigit(c) || c >= 0x4e00 && c <= 0x9fff) {
                sb.append(Character.toLowerCase(c));
            }
        }
        return sb.toString();
    }

    /** 提取字符 2-gram + 3-gram（去重），中文无需分词。 */
    private static Set<String> tokenize(String norm) {
        if (norm.length() < 2) {
            Set<String> s = new HashSet<>();
            if (norm.length() == 1) {
                s.add(norm);
            }
            return s;
        }
        Set<String> set = new HashSet<>();
        for (int i = 0; i + 2 <= norm.length(); i++) {
            set.add(norm.substring(i, i + 2));
        }
        for (int i = 0; i + 3 <= norm.length(); i++) {
            set.add(norm.substring(i, i + 3));
        }
        return set;
    }
}
