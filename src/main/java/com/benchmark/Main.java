package com.benchmark;

import com.benchmark.engine.BenchmarkEngine;
import com.benchmark.engine.DatasetProvider;
import com.benchmark.metrics.MetricsCollector;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;

/**
 * vLLM Benchmark Java 版本主入口类。
 * 兼容 Java 1.8 + Picocli 3.x
 */
@Command(name = "vllm-benchmark", mixinStandardHelpOptions = true, version = "1.0",
        description = "基于 Java 1.8 实现的 vLLM 兼容性能测试工具。")
public class Main implements Callable<Integer> {

    private static final Logger logger = LoggerFactory.getLogger(Main.class);

    @Option(names = {"-u", "--url"}, description = "API 基础地址", defaultValue = "http://localhost:8000/v1")
    private String url;

    @Option(names = {"-m", "--model"}, description = "模型名称", required = true)
    private String model;

    @Option(names = {"-d", "--dataset"}, description = "数据集路径", required = true)
    private String datasetPath;

    @Option(names = {"-n", "--num-prompts"}, description = "测试 Prompt 数量", defaultValue = "100")
    private int numPrompts;

    @Option(names = {"-r", "--request-rate"}, description = "请求速率 (qps)", defaultValue = "inf")
    private String requestRateStr;

    @Option(names = {"--seed"}, description = "随机种子", defaultValue = "42")
    private int seed;

    @Option(names = {"--api-key"}, description = "API 密钥 (如果需要)", defaultValue = "")
    private String apiKey;

    @Override
    public Integer call() throws Exception {
        System.out.println("开始连接至: " + url);
        System.out.println("测试模型: " + model);
        System.out.println("数据源: " + datasetPath);
        
        double requestRate = requestRateStr.equalsIgnoreCase("inf") ? Double.POSITIVE_INFINITY : Double.parseDouble(requestRateStr);

        MetricsCollector collector = new MetricsCollector();
        BenchmarkEngine engine = new BenchmarkEngine(url, model, collector, apiKey);
        DatasetProvider datasetProvider = new DatasetProvider(datasetPath, seed);

        List<DatasetProvider.PromptEntry> samples = datasetProvider.sample(numPrompts);
        if (samples.isEmpty()) {
            logger.error("错误: 数据集为空或无法解析。");
            return 1;
        }
        System.out.println("已加载 " + samples.size() + " 条测试数据。");

        collector.start();
        List<CompletableFuture<Void>> futures = new ArrayList<>();

        for (int i = 0; i < samples.size(); i++) {
            DatasetProvider.PromptEntry entry = samples.get(i);
            futures.add(engine.sendRequest(entry.getPrompt(), entry.getOutputLen(), entry.getInputLen()));

            if (Double.isFinite(requestRate) && requestRate > 0) {
                long waitMillis = (long) (-Math.log(Math.random()) / requestRate * 1000);
                if (waitMillis > 0) {
                    Thread.sleep(waitMillis);
                }
            }
        }

        System.out.println("所有请求已发出，等待响应...");
        CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
        collector.stop();

        collector.printReport();
        engine.shutdown();
        return 0;
    }

    public static void main(String[] args) {
        // Picocli 3.x 使用 CommandLine.call 或 CommandLine.run
        CommandLine.call(new Main(), args);
    }
}
