package com.benchmark.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * 对应 OpenAI Chat Completion API 的请求实体。
 * (已改为 Java 1.8 Bean 格式)
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ChatRequest {
    private String model;
    private List<Message> messages;
    private boolean stream;

    // 使用 Integer 类型，null 时不序列化（不限制输出长度）
    @JsonProperty("max_tokens")
    private Integer maxTokens;

    // 使用 Double 类型，null 时不序列化（让服务端使用默认值）
    private Double temperature;

    // 在流式模式下请求返回 usage 信息，用于获取准确的 token 数量
    @JsonProperty("stream_options")
    private StreamOptions streamOptions;

    public ChatRequest() {}

    public ChatRequest(String model, List<Message> messages, boolean stream, Integer maxTokens, Double temperature) {
        this.model = model;
        this.messages = messages;
        this.stream = stream;
        this.maxTokens = maxTokens;
        this.temperature = temperature;
        // 流式模式下请求包含 usage 信息
        if (stream) {
            this.streamOptions = new StreamOptions(true);
        }
    }

    public String getModel() { return model; }
    public void setModel(String model) { this.model = model; }
    public List<Message> getMessages() { return messages; }
    public void setMessages(List<Message> messages) { this.messages = messages; }
    public boolean isStream() { return stream; }
    public void setStream(boolean stream) { this.stream = stream; }
    public Integer getMaxTokens() { return maxTokens; }
    public void setMaxTokens(Integer maxTokens) { this.maxTokens = maxTokens; }
    public Double getTemperature() { return temperature; }
    public void setTemperature(Double temperature) { this.temperature = temperature; }
    public StreamOptions getStreamOptions() { return streamOptions; }
    public void setStreamOptions(StreamOptions streamOptions) { this.streamOptions = streamOptions; }

    public static class Message {
        private String role;
        private String content;
        public Message() {}
        public Message(String role, String content) {
            this.role = role;
            this.content = content;
        }
        public String getRole() { return role; }
        public void setRole(String role) { this.role = role; }
        public String getContent() { return content; }
        public void setContent(String content) { this.content = content; }
    }

    /**
     * 流式选项，用于请求在流式响应的最后一个 chunk 中包含 usage 数据。
     */
    public static class StreamOptions {
        @JsonProperty("include_usage")
        private boolean includeUsage;

        public StreamOptions() {}
        public StreamOptions(boolean includeUsage) {
            this.includeUsage = includeUsage;
        }
        public boolean isIncludeUsage() { return includeUsage; }
        public void setIncludeUsage(boolean includeUsage) { this.includeUsage = includeUsage; }
    }
}
