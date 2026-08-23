package com.tfyai.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Embedding 向量索引（内存快照 + 余弦相似度）单元测试。
 */
class CorpusEmbeddingIndexTest {

    @Test
    void retrieveRanksByCosineSimilarity() {
        CorpusEmbeddingIndex index = new CorpusEmbeddingIndex(
                List.of("糖果语料", "散步语料"),
                new float[][]{{1f, 0f}, {0f, 1f}});

        assertEquals(List.of("糖果语料"), index.retrieve(new float[]{0.9f, 0.1f}, 1));
        assertEquals(List.of("散步语料"), index.retrieve(new float[]{0.1f, 0.9f}, 1));
        // topK=2 时按相似度降序
        assertEquals(List.of("糖果语料", "散步语料"), index.retrieve(new float[]{1f, 0.5f}, 2));
    }

    @Test
    void normalizeMakesUnitLength() {
        float[] v = CorpusEmbeddingIndex.normalize(new float[]{3f, 4f});
        double len = Math.sqrt(v[0] * v[0] + v[1] * v[1]);
        assertEquals(1.0, len, 1e-5);
        assertEquals(0.6f, v[0], 1e-5);
        assertEquals(0.8f, v[1], 1e-5);
    }

    @Test
    void zeroVectorStaysUntouched() {
        float[] v = CorpusEmbeddingIndex.normalize(new float[]{0f, 0f});
        assertEquals(0f, v[0]);
        assertEquals(0f, v[1]);
    }

    @Test
    void emptyIndexAndNullQueryReturnEmpty() {
        CorpusEmbeddingIndex empty = new CorpusEmbeddingIndex(List.of(), new float[0][]);
        assertTrue(empty.retrieve(new float[]{1f}, 3).isEmpty());
        assertEquals(0, empty.size());

        CorpusEmbeddingIndex index = new CorpusEmbeddingIndex(
                List.of("a"), new float[][]{{1f, 0f}});
        assertTrue(index.retrieve(null, 1).isEmpty());
    }
}
