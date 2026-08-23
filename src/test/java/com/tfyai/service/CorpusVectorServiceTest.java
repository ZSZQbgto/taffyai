package com.tfyai.service;

import com.tfyai.config.CorpusProvider;
import com.tfyai.domain.ChatMessage;
import com.tfyai.domain.Conversation;
import com.tfyai.mapper.ChatMessageMapper;
import com.tfyai.mapper.ConversationMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.beans.factory.ObjectProvider;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 语料向量服务（双引擎：Embedding 主路径 + TF-IDF 降级）单元测试。
 */
class CorpusVectorServiceTest {

    private CorpusProvider corpusProvider;
    private DynamicCorpusService dynamicCorpusService;
    private ChatMessageMapper chatMessageMapper;
    private ConversationMapper conversationMapper;
    @SuppressWarnings("unchecked")
    private final ObjectProvider<EmbeddingModel> embeddingProvider = mock(ObjectProvider.class);

    private CorpusVectorService service;

    @BeforeEach
    void setUp() {
        corpusProvider = mock(CorpusProvider.class);
        dynamicCorpusService = mock(DynamicCorpusService.class);
        chatMessageMapper = mock(ChatMessageMapper.class);
        conversationMapper = mock(ConversationMapper.class);
        when(conversationMapper.selectList()).thenReturn(List.of());
        when(dynamicCorpusService.snapshot()).thenReturn(List.of());
    }

    @AfterEach
    void tearDown() {
        if (service != null) {
            service.shutdown();
        }
    }

    private CorpusVectorService newService(boolean embeddingEnabled) {
        return new CorpusVectorService(corpusProvider, dynamicCorpusService,
                chatMessageMapper, conversationMapper, embeddingProvider, embeddingEnabled, 10);
    }

    @Test
    void reindexBuildsTfidfIndexWhenNoEmbeddingModel() {
        when(embeddingProvider.getIfAvailable()).thenReturn(null);
        when(corpusProvider.getAll()).thenReturn(List.of("塔菲最喜欢唱歌啦", "雏草姬们都在群里聊天"));
        service = newService(true);

        assertEquals(2, service.reindexInPlace());
        assertTrue(service.enabled());
        assertEquals("tfidf", service.engine(), "无 Embedding 模型时应降级为 TF-IDF");
        assertFalse(service.retrieve("塔菲唱歌", 3).isEmpty(), "TF-IDF 应能召回相关语料");
    }

    @Test
    void retrieveRejectsBlankQuery() {
        when(embeddingProvider.getIfAvailable()).thenReturn(null);
        when(corpusProvider.getAll()).thenReturn(List.of("塔菲最喜欢唱歌啦"));
        service = newService(true);
        service.reindexInPlace();

        assertTrue(service.retrieve(null, 3).isEmpty());
        assertTrue(service.retrieve("   ", 3).isEmpty());
    }

    @Test
    void reindexMergesStaticAndDynamicCorpus() {
        when(embeddingProvider.getIfAvailable()).thenReturn(null);
        when(corpusProvider.getAll()).thenReturn(List.of("静态语料一条"));
        when(dynamicCorpusService.snapshot()).thenReturn(List.of("动态语料一条", "动态语料两条"));
        service = newService(true);

        assertEquals(3, service.reindexInPlace(), "索引条数 = 静态 + 动态语料");
    }

    @Test
    void preloadExistingConversationsOnlyLoadsUserAndAssistant() {
        Conversation conv = new Conversation(7L, "闲聊", "taffy", 2L, 0L, 0L);
        when(conversationMapper.selectList()).thenReturn(List.of(conv));
        when(chatMessageMapper.findByConversationId(7L)).thenReturn(List.of(
                new ChatMessage(7L, "USER", "用户说的话", 1L),
                new ChatMessage(7L, "ASSISTANT", "塔菲回的话", 2L),
                new ChatMessage(7L, "SYSTEM", "系统消息不装载", 3L)
        ));
        service = newService(false);

        assertEquals(2, service.preloadExistingConversations());
        verify(dynamicCorpusService).addMessage(7L, "用户说的话");
        verify(dynamicCorpusService).addMessage(7L, "塔菲回的话");
        verify(dynamicCorpusService, never()).addMessage(7L, "系统消息不装载");
    }

    @Test
    void embeddingEngineActivatedAsynchronouslyAfterReindex() throws Exception {
        EmbeddingModel model = stubEmbeddingModel();
        when(embeddingProvider.getIfAvailable()).thenReturn(model);
        when(corpusProvider.getAll()).thenReturn(List.of("塔菲最喜欢唱歌啦", "今天天气真不错"));
        service = newService(true);

        assertEquals(2, service.reindexInPlace());
        waitForEngine("embedding", 5000);
        assertEquals("embedding", service.engine(), "Embedding 索引异步构建完成后应切到语义引擎");

        // 语义检索：与「唱歌」向量对齐的语料排第一
        when(model.embed(anyString())).thenReturn(new float[]{1f, 0f});
        List<String> hits = service.retrieve("唱歌", 1);
        assertEquals(1, hits.size());
        assertEquals("塔菲最喜欢唱歌啦", hits.get(0));
    }

    @Test
    void retrieveFallsBackToTfidfWhenEmbedQueryFails() throws Exception {
        EmbeddingModel model = stubEmbeddingModel();
        when(embeddingProvider.getIfAvailable()).thenReturn(model);
        when(corpusProvider.getAll()).thenReturn(List.of("塔菲最喜欢唱歌啦", "今天天气真不错"));
        service = newService(true);
        service.reindexInPlace();
        waitForEngine("embedding", 5000);

        when(model.embed(anyString())).thenThrow(new RuntimeException("网络异常"));
        List<String> hits = service.retrieve("唱歌", 3);
        assertFalse(hits.isEmpty(), "Embedding 查询失败应自动降级 TF-IDF 并仍有召回");
    }

    @Test
    void embeddingDisabledKeepsTfidfForever() {
        EmbeddingModel model = mock(EmbeddingModel.class);
        when(embeddingProvider.getIfAvailable()).thenReturn(model);
        when(corpusProvider.getAll()).thenReturn(List.of("塔菲最喜欢唱歌啦"));
        service = newService(false);   // 配置显式关闭

        service.reindexInPlace();
        assertEquals("tfidf", service.engine());
        verify(model, never()).call(any(EmbeddingRequest.class));
    }

    /** 构造一个把「含唱歌」的语料映射到 [1,0]、其余映射到 [0,1] 的假 Embedding 模型。 */
    private EmbeddingModel stubEmbeddingModel() {
        EmbeddingModel model = mock(EmbeddingModel.class);
        when(model.call(any(EmbeddingRequest.class))).thenAnswer(inv -> {
            EmbeddingRequest req = inv.getArgument(0);
            List<String> texts = req.getInstructions();
            List<Embedding> results = new ArrayList<>();
            for (int i = 0; i < texts.size(); i++) {
                Embedding emb = mock(Embedding.class);
                when(emb.getIndex()).thenReturn(i);
                when(emb.getOutput()).thenReturn(
                        texts.get(i).contains("唱歌") ? new float[]{1f, 0f} : new float[]{0f, 1f});
                results.add(emb);
            }
            EmbeddingResponse resp = mock(EmbeddingResponse.class);
            when(resp.getResults()).thenReturn(results);
            return resp;
        });
        return model;
    }

    /** Embedding 索引是异步重建的：轮询等待引擎切换（超时视为失败）。 */
    private void waitForEngine(String expected, long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (expected.equals(service.engine())) {
                return;
            }
            Thread.sleep(50);
        }
    }
}
