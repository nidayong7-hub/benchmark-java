package com.benchmark.engine;

import com.benchmark.metrics.MetricsCollector;
import com.benchmark.model.ChatRequest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import okhttp3.*;
import okio.BufferedSource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.Collections;
import java.util.concurrent.*;

/**
 * 基准测试引擎实现 (Java 1.8 + OkHttp)
 * 与 vllm bench 的 TTFT/TPOT/ITL 定义对齐。
 */
public class BenchmarkEngine {
    private static final Logger logger = LoggerFactory.getLogger(BenchmarkEngine.class);
    private final String baseUrl;
    private final String model;
    private final String apiKey;
    private final MetricsCollector collector;
    private final OkHttpClient client;
    private final ObjectMapper mapper = new ObjectMapper();

    public BenchmarkEngine(String baseUrl, String model, MetricsCollector collector, String apiKey) {
        this.baseUrl = baseUrl;
        this.model = model;
        this.collector = collector;
        this.apiKey = apiKey;

        // 增大连接池和并发限制，避免请求在 OkHttp 内部排队
        ConnectionPool pool = new ConnectionPool(100, 5, TimeUnit.MINUTES);
        Dispatcher dispatcher = new Dispatcher();
        dispatcher.setMaxRequests(200);
        dispatcher.setMaxRequestsPerHost(200);

        this.client = new OkHttpClient.Builder()
                .connectionPool(pool)
                .dispatcher(dispatcher)
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(120, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .build();
    }

    /**
     * 发送一个流式请求并记录性能指标。
     * TTFT 定义：从请求发出到收到第一个 token 的时间（与 vllm bench 一致）。
     *
     * @param prompt 用户提示词
     * @param maxTokens 最大输出 token 数，-1 表示不限制
     */
    public CompletableFuture<Void> sendRequest(String prompt, int maxTokens, int expectedInputTokens) {
        CompletableFuture<Void> future = new CompletableFuture<>();

        // maxTokens = -1 表示不限制，传 null（不序列化该字段）
        Integer maxTokensParam = maxTokens > 0 ? maxTokens : null;

        ChatRequest chatRequest = new ChatRequest(
                model,
                Collections.singletonList(new ChatRequest.Message("user", prompt)),
                true,           // 流式模式
                maxTokensParam,
                null            // temperature 不设置，使用服务端默认值
        );

        try {
            String bodyJson = mapper.writeValueAsString(chatRequest);
            Request.Builder requestBuilder = new Request.Builder()
                    .url(baseUrl + "/chat/completions")
                    .post(RequestBody.create(MediaType.get("application/json"), bodyJson));
            
            if (apiKey != null && !apiKey.isEmpty()) {
                requestBuilder.addHeader("Authorization", "Bearer " + apiKey);
            }
            
            Request request = requestBuilder.build();

            // TTFT 起始时间：请求发出前记录
            // 配合 maxRequestsPerHost=200，不会出现 OkHttp 内部排队延迟
            // 这与 vllm bench 的 TTFT 定义一致：从请求发出到首个 token 到达
            final long startNano = System.nanoTime();

            client.newCall(request).enqueue(new Callback() {
                @Override
                public void onFailure(Call call, IOException e) {
                    logger.error("HTTP 请求失败 ({}): {}", call.request().url(), e.getMessage());
                    collector.recordFailure();
                    future.complete(null);
                }

                @Override
                public void onResponse(Call call, Response response) throws IOException {
                    if (!response.isSuccessful()) {
                        logger.error("API 返回错误状态码: {} {}", response.code(), response.message());
                        if (response.body() != null) {
                            try {
                                logger.error("错误详情: {}", response.body().string());
                            } catch (Exception ignored) {}
                        }
                        collector.recordFailure();
                        future.complete(null);
                        return;
                    }

                    try (ResponseBody body = response.body()) {
                        if (body == null) {
                            logger.error("响应体为空");
                            collector.recordFailure();
                            future.complete(null);
                            return;
                        }

                        BufferedSource source = body.source();
                        long ttftNano = 0;
                        long lastChunkNano = 0;
                        int chunkTokenCount = 0;

                        // 从服务端 usage 字段获取的精确 token 数
                        int serverOutputTokens = -1;
                        int serverInputTokens = -1;

                        while (!source.exhausted()) {
                            String line = source.readUtf8Line();
                            if (line == null) continue;
                            line = line.trim();
                            if (line.isEmpty() || line.startsWith(":")) continue;

                            if (line.startsWith("data: ")) {
                                String data = line.substring(6).trim();
                                if (data.equals("[DONE]")) break;

                                long currentNano = System.nanoTime();

                                try {
                                    JsonNode node = mapper.readTree(data);
                                    JsonNode choices = node.get("choices");

                                    // 解析 usage 字段（stream_options.include_usage=true 时返回）
                                    JsonNode usageNode = node.get("usage");
                                    if (usageNode != null) {
                                        if (usageNode.has("completion_tokens") && !usageNode.get("completion_tokens").isNull()) {
                                            serverOutputTokens = usageNode.get("completion_tokens").asInt();
                                        }
                                        if (usageNode.has("prompt_tokens") && !usageNode.get("prompt_tokens").isNull()) {
                                            serverInputTokens = usageNode.get("prompt_tokens").asInt();
                                        }
                                    }

                                    if (choices != null && choices.isArray() && choices.size() > 0) {
                                        JsonNode choice0 = choices.get(0);
                                        boolean hasContent = false;

                                        // Chat API: choices[0].delta.content
                                        JsonNode delta = choice0.get("delta");
                                        if (delta != null) {
                                            if (delta.has("content") && !delta.get("content").isNull()) {
                                                String content = delta.get("content").asText();
                                                if (!content.isEmpty()) hasContent = true;
                                            }
                                            if (delta.has("reasoning_content") && !delta.get("reasoning_content").isNull()) {
                                                String reasoning = delta.get("reasoning_content").asText();
                                                if (!reasoning.isEmpty()) hasContent = true;
                                            }
                                        }
                                        // Completions API: choices[0].text
                                        else if (choice0.has("text") && !choice0.get("text").isNull()) {
                                            String text = choice0.get("text").asText();
                                            if (!text.isEmpty()) hasContent = true;
                                        }

                                        if (hasContent) {
                                            chunkTokenCount++;

                                            if (ttftNano == 0) {
                                                // TTFT = 从请求发出(startNano) 到首个 token 到达
                                                ttftNano = currentNano - startNano;
                                                lastChunkNano = currentNano;
                                            } else {
                                                // 记录 Inter-Token Latency (ITL)
                                                long itlMs = (currentNano - lastChunkNano) / 1_000_000;
                                                collector.recordITL(itlMs);
                                                lastChunkNano = currentNano;
                                            }
                                        }
                                    }
                                } catch (Exception e) {
                                    chunkTokenCount++;
                                    if (ttftNano == 0) {
                                        ttftNano = currentNano - startNano;
                                        lastChunkNano = currentNano;
                                    } else {
                                        long itlMs = (currentNano - lastChunkNano) / 1_000_000;
                                        collector.recordITL(itlMs);
                                        lastChunkNano = currentNano;
                                    }
                                }
                            }
                        }

                        // 确定最终的 token 数量，优先使用服务端 usage
                        int finalOutputTokens = serverOutputTokens >= 0 ? serverOutputTokens : chunkTokenCount;
                        int finalInputTokens = serverInputTokens >= 0 ? serverInputTokens : expectedInputTokens;

                        if (serverOutputTokens < 0 && chunkTokenCount > 0) {
                            logger.debug("未从 usage 获取 token 数，使用 chunk 计数: {}", chunkTokenCount);
                        }

                        long endNano = System.nanoTime() - startNano;
                        long ttftMs = ttftNano / 1_000_000;
                        long e2eMs = endNano / 1_000_000;

                        collector.recordRequest(ttftMs, e2eMs, finalInputTokens, finalOutputTokens);

                    } catch (Exception e) {
                        logger.error("处理流式响应时出错: {}", e.getMessage(), e);
                        collector.recordFailure();
                    } finally {
                        future.complete(null);
                    }
                }
            });

        } catch (Exception e) {
            logger.error("请求任务提交失败: {}", e.getMessage(), e);
            collector.recordFailure();
            future.complete(null);
        }

        return future;
    }

    public void shutdown() {
        client.dispatcher().executorService().shutdown();
        client.connectionPool().evictAll();
    }
}
