package com.benchmark.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/**
 * 对应 OpenAI Chat Completion API 的响应实体（流式）。
 * (已改为 Java 1.8 Bean 格式)
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class ChatResponse {
    private String id;
    private List<Choice> choices;

    public ChatResponse() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public List<Choice> getChoices() { return choices; }
    public void setChoices(List<Choice> choices) { this.choices = choices; }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Choice {
        private Delta delta;
        public Choice() {}
        public Delta getDelta() { return delta; }
        public void setDelta(Delta delta) { this.delta = delta; }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Delta {
        private String content;
        public Delta() {}
        public String getContent() { return content; }
        public void setContent(String content) { this.content = content; }
    }
}
