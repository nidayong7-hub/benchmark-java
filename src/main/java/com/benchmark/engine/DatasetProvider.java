package com.benchmark.engine;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.knuddels.jtokkit.Encodings;
import com.knuddels.jtokkit.api.Encoding;
import com.knuddels.jtokkit.api.EncodingRegistry;
import com.knuddels.jtokkit.api.EncodingType;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 负责从 ShareGPT 数据集中采样。
 * 使用 jtokkit (o200k_base) 进行 Token 估算，替代之前的字符比例估算。
 */
public class DatasetProvider {
    private final List<PromptEntry> prompts = new ArrayList<>();
    private final Random random;
    private final Encoding encoding;

    public static class PromptEntry {
        private final String prompt;
        private final int inputLen;
        private final int outputLen;

        public PromptEntry(String prompt, int inputLen, int outputLen) {
            this.prompt = prompt;
            this.inputLen = inputLen;
            this.outputLen = outputLen;
        }

        public String getPrompt() { return prompt; }
        public int getInputLen() { return inputLen; }
        public int getOutputLen() { return outputLen; }
    }

    public DatasetProvider(String path, int seed) throws Exception {
        this.random = new Random(seed);
        
        // 初始化 jtokkit
        EncodingRegistry registry = Encodings.newDefaultEncodingRegistry();
        // 使用 o200k_base (GPT-4o) 作为通用近似编码，也可换成 cl100k_base
        this.encoding = registry.getEncoding(EncodingType.O200K_BASE);
        
        ObjectMapper mapper = new ObjectMapper();
        JsonNode root = mapper.readTree(new File(path));

        if (root.isArray()) {
            for (int i = 0; i < root.size(); i++) {
                JsonNode entry = root.get(i);
                JsonNode conversation = entry.get("conversations");
                if (conversation == null || !conversation.isArray() || conversation.size() == 0) {
                    continue;
                }

                String userPrompt = "";
                String gptResponse = "";

                for (int j = 0; j < conversation.size(); j++) {
                    JsonNode msg = conversation.get(j);
                    String from = msg.get("from").asText();
                    if ("human".equals(from) && userPrompt.isEmpty()) {
                        userPrompt = msg.get("value").asText();
                    } else if ("gpt".equals(from) && gptResponse.isEmpty()) {
                        gptResponse = msg.get("value").asText();
                    }
                }

                if (userPrompt.isEmpty()) continue;

                int inputTokens = Math.max(1, countTokens(userPrompt));
                int outputTokens;

                if (!gptResponse.isEmpty()) {
                    // 使用 jtokkit 计算 GPT 回复的 token 数作为 max_tokens
                    outputTokens = Math.max(1, countTokens(gptResponse));
                } else {
                    outputTokens = 128; // 默认值
                }

                prompts.add(new PromptEntry(userPrompt, inputTokens, outputTokens));
            }
        }
        
    }

    /**
     * 使用 jtokkit 计算 token 数量。
     */
    private int countTokens(String text) {
        if (text == null || text.isEmpty()) return 0;
        return encoding.countTokens(text);
    }

    public List<PromptEntry> sample(int n) {
        List<PromptEntry> result = new ArrayList<>();
        if (prompts.isEmpty()) return result;
        for (int i = 0; i < n; i++) {
            result.add(prompts.get(random.nextInt(prompts.size())));
        }
        return result;
    }
}
