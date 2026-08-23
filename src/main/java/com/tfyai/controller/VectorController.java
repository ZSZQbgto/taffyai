package com.tfyai.controller;

import com.tfyai.service.CorpusVectorService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 向量语料引导接口。
 * <ul>
 *   <li>POST /api/vector/reindex   重建语料向量索引（返回索引条数）</li>
 *   <li>POST /api/vector/retrieve  按查询召回相关语料（{@code {query, topK}}）</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/vector")
public class VectorController {

    private final CorpusVectorService vectorService;

    public VectorController(CorpusVectorService vectorService) {
        this.vectorService = vectorService;
    }

    /** 重建语料向量索引（手动触发，进程内即时重建）。 */
    @PostMapping("/reindex")
    public ResponseEntity<Map<String, Object>> reindex() {
        int n = vectorService.reindexInPlace();
        return ResponseEntity.ok(Map.of("status", "ok", "indexed", n,
                "enabled", vectorService.enabled(), "engine", vectorService.engine()));
    }

    /** 按查询召回相关语料。 */
    @PostMapping("/retrieve")
    public ResponseEntity<Map<String, Object>> retrieve(@RequestBody(required = false) Map<String, Object> body) {
        String query = body == null ? "" : String.valueOf(body.getOrDefault("query", ""));
        int topK = 3;
        if (body != null && body.get("topK") != null) {
            try {
                topK = Integer.parseInt(String.valueOf(body.get("topK")));
            } catch (NumberFormatException ignored) {
                topK = 3;
            }
        }
        List<String> hits = vectorService.retrieve(query, topK);
        return ResponseEntity.ok(Map.of("status", "ok", "hits", hits,
                "enabled", vectorService.enabled(), "engine", vectorService.engine()));
    }
}
