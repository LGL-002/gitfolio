package com.gitfolio.model.llm;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/** OpenAI 兼容 Chat Completions 响应，只保留需要的字段（ADR-0009）。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ChatCompletionResponse(List<Choice> choices) {

  /** 候选回复。 */
  @JsonIgnoreProperties(ignoreUnknown = true)
  public record Choice(Message message) {}

  /** 模型回复消息。 */
  @JsonIgnoreProperties(ignoreUnknown = true)
  public record Message(String role, String content) {}
}
