package com.tfyai.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 进程内 TF-IDF 字符 n-gram 向量检索（降级路径）单元测试。
 */
class CorpusVectorIndexTest {

    private static final List<String> CORPUS = List.of(
            "永雏塔菲最喜欢吃糖果了喵",
            "今天天气很好适合出门散步",
            "塔菲是一名可爱的虚拟主播"
    );

    @Test
    void retrieveReturnsMostRelevantDoc() {
        CorpusVectorIndex index = new CorpusVectorIndex().rebuild(CORPUS);
        List<String> hits = index.retrieve("塔菲喜欢吃什么", 1);
        assertEquals(1, hits.size());
        assertEquals("永雏塔菲最喜欢吃糖果了喵", hits.get(0));
    }

    @Test
    void retrieveHonorsTopK() {
        CorpusVectorIndex index = new CorpusVectorIndex().rebuild(CORPUS);
        assertEquals(2, index.retrieve("塔菲", 2).size());
        // topK 超出语料规模时不越界
        assertEquals(3, index.retrieve("塔菲", 100).size());
        assertEquals(1, index.retrieve("塔菲", 0).size());
    }

    @Test
    void retrieveWithUnrelatedQueryStillReturnsK() {
        CorpusVectorIndex index = new CorpusVectorIndex().rebuild(CORPUS);
        // 完全无关的查询也返回 topK 条（相似度可能为 0，由上层决定是否采用）
        List<String> hits = index.retrieve("量子力学", 2);
        assertEquals(2, hits.size());
    }

    @Test
    void emptyInputsReturnEmpty() {
        CorpusVectorIndex empty = new CorpusVectorIndex();
        assertTrue(empty.retrieve("你好", 3).isEmpty());
        assertEquals(0, empty.size());

        CorpusVectorIndex index = new CorpusVectorIndex().rebuild(CORPUS);
        assertTrue(index.retrieve(null, 3).isEmpty());
        assertTrue(index.retrieve("   ", 3).isEmpty());
    }

    @Test
    void rebuildReplacesSnapshotAtomically() {
        CorpusVectorIndex index = new CorpusVectorIndex().rebuild(CORPUS);
        assertEquals(3, index.size());
        CorpusVectorIndex rebuilt = index.rebuild(List.of("全新的唯一语料"));
        assertEquals(1, rebuilt.size());
        // 旧索引不受影响（不可变快照）
        assertEquals(3, index.size());
    }
}
