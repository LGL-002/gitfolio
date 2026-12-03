package com.gitfolio.model.llm;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/** OpenAI 兼容 Chat Completions 请求（ADR-0009）。 */
public record ChatCompletionRequest(
    String model,
    List<Message> messages,
    double temperature,
    @JsonProperty("stream") boolean stream) {

  /** 单条聊天消息。 */
  public record Message(String role, String content) {}
}
