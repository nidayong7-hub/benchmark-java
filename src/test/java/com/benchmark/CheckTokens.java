package com.benchmark;

import com.benchmark.engine.DatasetProvider;
import com.knuddels.jtokkit.Encodings;
import com.knuddels.jtokkit.api.Encoding;
import com.knuddels.jtokkit.api.EncodingRegistry;
import com.knuddels.jtokkit.api.EncodingType;

import java.util.List;

public class CheckTokens {
    public static void main(String[] args) throws Exception {
        System.out.println("Checking token count with jtokkit (o200k_base)...");
        
        // 初始化 DatasetProvider
        // 注意：DatasetProvider 内部已经使用了 jtokkit
        DatasetProvider provider = new DatasetProvider("test_dataset.json", 42);
        
        // 统计总 token 数
        List<DatasetProvider.PromptEntry> allData = provider.sample(100); 
        // 实际上 sample 会从全量数据中随机采样，如果要验证全量，最好不要用 sample
        // 但 DatasetProvider 没有暴露全量数据接口
        // 这里为了简单，我们直接重新计算一遍 test_dataset.json 的总 token 数
        
        EncodingRegistry registry = Encodings.newDefaultEncodingRegistry();
        Encoding encoding = registry.getEncoding(EncodingType.O200K_BASE);
        
        int totalTokens = 0;
        int estimated totalEstimated = 0;
        
        // 简单手动读取下文件算一下总和，或者反射 DatasetProvider
        // 这里直接复用 DatasetProvider 逻辑比较麻烦，不如直接重写一遍核心逻辑验证
        
        // 重新读取文件逻辑
        com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        com.fasterxml.jackson.databind.JsonNode root = mapper.readTree(new java.io.File("test_dataset.json"));
        
        if (root.isArray()) {
            for (int i = 0; i < root.size(); i++) {
                com.fasterxml.jackson.databind.JsonNode entry = root.get(i);
                com.fasterxml.jackson.databind.JsonNode conversation = entry.get("conversations");
                if (conversation != null) {
                    String userPrompt = "";
                    for (int j = 0; j < conversation.size(); j++) {
                        if ("human".equals(conversation.get(j).get("from").asText())) {
                            userPrompt = conversation.get(j).get("value").asText();
                            break;
                        }
                    }
                    if (!userPrompt.isEmpty()) {
                        int tokens = encoding.countTokens(userPrompt);
                        totalTokens += tokens;
                        
                        // 对比之前的估算逻辑
                        // int estimated = estimateTokenCount(userPrompt);
                        // totalEstimated += estimated;
                    }
                }
            }
        }
        
        System.out.println("Total Input Tokens (jtokkit): " + totalTokens);
    }
}
