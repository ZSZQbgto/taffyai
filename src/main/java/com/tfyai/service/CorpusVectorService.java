package com.tfyai.service;

import com.tfyai.config.CorpusProvider;
import com.tfyai.domain.ChatMessage;
import com.tfyai.domain.Conversation;
import com.tfyai.mapper.ChatMessageMapper;
import com.tfyai.mapper.ConversationMapper;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 语料库向量引导服务。
 * <p><b>双引擎检索（Embedding + TF-IDF 降级）</b>：
 * <ul>
 *   <li>首选 {@code EmbeddingModel}（DashScope text-embedding）语义向量检索，精度更高；</li>
 *   <li>模型不可用（未配 API Key / 网络异常 / 显式关闭）时自动降级为进程内
 *       {@link CorpusVectorIndex}（TF-IDF 字符 n-gram + 余弦相似度），零外部依赖仍可运行。</li>
 * </ul>
 *
 * <p>语料来源 = 官方静态语料（{@link CorpusProvider}） + 动态对话语料（{@link DynamicCorpusService}，
 * 即所有雏草姬的脱敏对话内容）。这样 taffy 能自由调用对话内容丰富表达，且不会泄露个人信息。</p>
 *
 * <p>索引时机：应用就绪后自动构建一次，把库里已有会话也纳入；新增消息/删除会话时自动重建。
 * TF-IDF 索引同步重建（纯内存、毫秒级）；Embedding 索引异步重建，期间沿用旧快照或降级，
 * 不阻塞对话主流程。</p>
 */
@Service
public class CorpusVectorService {

    private static final Logger log = LoggerFactory.getLogger(CorpusVectorService.class);

    private final CorpusProvider corpusProvider;
    private final DynamicCorpusService dynamicCorpusService;
    private final ChatMessageMapper chatMessageMapper;
    private final ConversationMapper conversationMapper;
    /** Embedding 模型（可选依赖：未配置 DashScope Key 时为空的 ObjectProvider）。 */
    private final ObjectProvider<EmbeddingModel> embeddingModelProvider;
    /** 是否启用 Embedding 语义检索（关闭则恒走 TF-IDF）。 */
    private final boolean embeddingEnabled;
    /** Embedding 批量大小（单次请求携带的语料条数）。 */
    private final int embeddingBatchSize;

    /** TF-IDF 索引（降级路径，始终可用）。 */
    private final AtomicReference<CorpusVectorIndex> indexRef = new AtomicReference<>(new CorpusVectorIndex());
    /** Embedding 索引（主路径；构建失败/未启用时为 null）。 */
    private final AtomicReference<CorpusEmbeddingIndex> embeddingRef = new AtomicReference<>();

    /** Embedding 重建串行执行器：避免并发重建，失败不影响主流程。 */
    private final ExecutorService embeddingExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "corpus-embedding");
        t.setDaemon(true);
        return t;
    });

    public CorpusVectorService(CorpusProvider corpusProvider, DynamicCorpusService dynamicCorpusService,
                               ChatMessageMapper chatMessageMapper, ConversationMapper conversationMapper,
                               ObjectProvider<EmbeddingModel> embeddingModelProvider,
                               @Value("${app.vector.embedding.enabled:true}") boolean embeddingEnabled,
                               @Value("${app.vector.embedding.batch-size:10}") int embeddingBatchSize) {
        this.corpusProvider = corpusProvider;
        this.dynamicCorpusService = dynamicCorpusService;
        this.chatMessageMapper = chatMessageMapper;
        this.conversationMapper = conversationMapper;
        this.embeddingModelProvider = embeddingModelProvider;
        this.embeddingEnabled = embeddingEnabled;
        this.embeddingBatchSize = Math.max(1, embeddingBatchSize);
    }

    /** 应用就绪后：先装载库里已有会话进入动态语料池，再重建索引。 */
    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        preloadExistingConversations();
        int n = reindexInPlace();
        log.info("[vector] 语料向量索引就绪：静态 + 动态，共 {} 条语料（引擎：{}）。", n, engine());
    }

    /** 启动时把 MySQL 中已有的 USER/ASSISTANT 对话内容装载进动态语料池（脱敏）。 */
    public synchronized int preloadExistingConversations() {
        int count = 0;
        for (Conversation c : conversationMapper.selectList()) {
            if (c.getId() == null) {
                continue;
            }
            for (ChatMessage m : chatMessageMapper.findByConversationId(c.getId())) {
                String t = m.getMessageType() == null ? "" : m.getMessageType();
                if ("USER".equalsIgnoreCase(t) || "ASSISTANT".equalsIgnoreCase(t)) {
                    dynamicCorpusService.addMessage(c.getId(), m.getContent());
                    count++;
                }
            }
        }
        log.info("[vector] 已装载已有会话 {} 条消息到动态语料。", count);
        return count;
    }

    /**
     * 重建语料向量索引：静态语料 + 动态对话语料合并。返回索引条数。
     * <p>TF-IDF 同步重建；Embedding 异步重建（期间检索沿用旧快照或降级）。</p>
     */
    public synchronized int reindexInPlace() {
        List<String> corpus = new ArrayList<>(corpusProvider.getAll());
        corpus.addAll(dynamicCorpusService.snapshot());
        CorpusVectorIndex fresh = new CorpusVectorIndex().rebuild(corpus);
        indexRef.set(fresh);
        submitEmbeddingRebuild(corpus);
        return fresh.size();
    }

    /** 是否启用（总是可用，除非语料为空）。 */
    public boolean enabled() {
        return indexRef.get().size() > 0;
    }

    /** 当前生效的检索引擎：{@code embedding}（语义）或 {@code tfidf}（降级）。 */
    public String engine() {
        CorpusEmbeddingIndex emb = embeddingRef.get();
        return emb != null && emb.size() > 0 ? "embedding" : "tfidf";
    }

    /**
     * 按查询做相似度召回：优先 Embedding 语义检索，失败/未就绪时自动降级为 TF-IDF。
     *
     * @param query 用户输入
     * @param topK  召回数量（默认 3）
     * @return 相关语料片段（相似度排序）
     */
    public List<String> retrieve(String query, int topK) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        CorpusEmbeddingIndex emb = embeddingRef.get();
        if (emb != null && emb.size() > 0) {
            EmbeddingModel model = embeddingModelProvider.getIfAvailable();
            if (model != null) {
                try {
                    float[] qv = CorpusEmbeddingIndex.normalize(model.embed(query));
                    return emb.retrieve(qv, topK);
                } catch (Exception e) {
                    log.warn("[vector] Embedding 查询失败，本次降级为 TF-IDF：{}", e.toString());
                }
            }
        }
        return indexRef.get().retrieve(query, topK);
    }

    /** 提交一次异步 Embedding 索引重建（串行执行器内排队，重复触发安全）。 */
    private void submitEmbeddingRebuild(List<String> corpus) {
        EmbeddingModel model = embeddingModelProvider.getIfAvailable();
        if (!embeddingEnabled || model == null) {
            return;
        }
        List<String> snapshot = List.copyOf(corpus);
        embeddingExecutor.execute(() -> rebuildEmbedding(model, snapshot));
    }

    /** 分批向量化全部语料并原子替换 Embedding 索引；任一批失败则放弃本轮（继续用旧索引/降级）。 */
    private void rebuildEmbedding(EmbeddingModel model, List<String> corpus) {
        if (corpus.isEmpty()) {
            embeddingRef.set(null);
            return;
        }
        try {
            List<float[]> all = new ArrayList<>(corpus.size());
            for (int i = 0; i < corpus.size(); i += embeddingBatchSize) {
                List<String> batch = corpus.subList(i, Math.min(i + embeddingBatchSize, corpus.size()));
                EmbeddingResponse resp = model.call(new EmbeddingRequest(batch, null));
                float[][] arr = new float[batch.size()][];
                for (Embedding e : resp.getResults()) {
                    if (e.getIndex() >= 0 && e.getIndex() < batch.size()) {
                        arr[e.getIndex()] = e.getOutput();
                    }
                }
                for (int j = 0; j < batch.size(); j++) {
                    if (arr[j] == null) {
                        throw new IllegalStateException("Embedding 返回缺失第 " + j + " 条结果");
                    }
                    all.add(CorpusEmbeddingIndex.normalize(arr[j]));
                }
            }
            embeddingRef.set(new CorpusEmbeddingIndex(corpus, all.toArray(new float[0][])));
            log.info("[vector] Embedding 语义索引就绪（{} 条语料），检索精度升级。", corpus.size());
        } catch (Exception e) {
            log.warn("[vector] Embedding 索引构建失败，继续使用 {} 检索：{}", engine(), e.toString());
        }
    }

    @PreDestroy
    public void shutdown() {
        embeddingExecutor.shutdownNow();
        try {
            if (!embeddingExecutor.awaitTermination(2, TimeUnit.SECONDS)) {
                return;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
