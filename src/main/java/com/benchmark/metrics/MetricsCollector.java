package com.benchmark.metrics;

import org.HdrHistogram.Histogram;
import org.HdrHistogram.SynchronizedHistogram;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 指标收集器，负责记录所有请求的性能数据。
 * 与 vllm bench 的指标定义对齐。
 */
public class MetricsCollector {
    // 最高 1 小时，3位精度
    private final Histogram ttftHistogram = new SynchronizedHistogram(3600000000L, 3);
    private final Histogram endToEndHistogram = new SynchronizedHistogram(3600000000L, 3);
    private final Histogram tpotHistogram = new SynchronizedHistogram(3600000000L, 3);
    // 新增：Inter-Token Latency（逐 token 间隔延迟），对齐 vllm bench 的 ITL 指标
    private final Histogram itlHistogram = new SynchronizedHistogram(3600000000L, 3);

    private final AtomicInteger completedRequests = new AtomicInteger(0);
    private final AtomicInteger failedRequests = new AtomicInteger(0);
    private final AtomicLong totalOutputTokens = new AtomicLong(0);
    private final AtomicLong totalInputTokens = new AtomicLong(0);
    
    private long startTime;
    private long endTime;

    public void start() {
        this.startTime = System.currentTimeMillis();
    }

    public void stop() {
        this.endTime = System.currentTimeMillis();
    }

    /**
     * 记录一个完成的请求。
     * @param ttftMs 首个 token 到达的延迟（毫秒）
     * @param e2eMs 端到端延迟（毫秒）
     * @param inputTokens 输入 token 数量
     * @param outputTokens 输出 token 数量
     */
    public void recordRequest(long ttftMs, long e2eMs, int inputTokens, int outputTokens) {
        if (ttftMs > 0) ttftHistogram.recordValue(ttftMs);
        if (e2eMs > 0) endToEndHistogram.recordValue(e2eMs);
        
        // TPOT = (端到端延迟 - 首字延迟) / (输出 token 数 - 1)
        if (outputTokens > 1 && e2eMs > ttftMs) {
            long tpot = (e2eMs - ttftMs) / (outputTokens - 1);
            if (tpot > 0) tpotHistogram.recordValue(tpot);
        }

        totalInputTokens.addAndGet(inputTokens);
        totalOutputTokens.addAndGet(outputTokens);
        completedRequests.incrementAndGet();
    }

    /**
     * 记录 Inter-Token Latency（逐 token 间隔延迟）。
     * @param itlMs 两个连续 token 之间的时间间隔（毫秒）
     */
    public void recordITL(long itlMs) {
        if (itlMs > 0) itlHistogram.recordValue(itlMs);
    }

    public void recordFailure() {
        failedRequests.incrementAndGet();
    }

    public void printReport() {
        long durationMs = endTime - startTime;
        double durationSec = durationMs / 1000.0;

        System.out.println("\n========== 性能测试报告 ==========");
        System.out.printf("总耗时: %.2f 秒\n", durationSec);
        System.out.printf("成功请求数: %d\n", completedRequests.get());
        System.out.printf("失败请求数: %d\n", failedRequests.get());
        System.out.printf("请求吞吐量 (req/s): %.2f\n", completedRequests.get() / durationSec);
        System.out.printf("总输入 Tokens: %d\n", totalInputTokens.get());
        System.out.printf("总生成 Tokens: %d\n", totalOutputTokens.get());
        System.out.printf("输出 Token 吞吐量 (tok/s): %.2f\n", totalOutputTokens.get() / durationSec);
        System.out.printf("总 Token 吞吐量 (tok/s): %.2f\n", (totalInputTokens.get() + totalOutputTokens.get()) / durationSec);
        
        printHistogramSection("首字延迟 (TTFT)", ttftHistogram);
        printHistogramSection("逐输出Token延迟 (TPOT, 不含首Token)", tpotHistogram);
        printHistogramSection("Token间隔延迟 (ITL)", itlHistogram);
        printHistogramSection("端到端延迟 (E2E)", endToEndHistogram);
        System.out.println("==================================");
    }

    private void printHistogramSection(String name, Histogram histogram) {
        if (histogram.getTotalCount() == 0) return;
        System.out.printf("-------------- %s --------------\n", name);
        System.out.printf("  Mean: %.2fms\n", histogram.getMean());
        System.out.printf("  Median (P50): %dms\n", histogram.getValueAtPercentile(50));
        System.out.printf("  P90: %dms\n", histogram.getValueAtPercentile(90));
        System.out.printf("  P99: %dms\n", histogram.getValueAtPercentile(99));
    }
}
