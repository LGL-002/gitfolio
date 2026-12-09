package com.gitfolio.model.llm;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/**
 * OpenAI 兼容 Chat Completions 响应，只保留需要的字段（ADR-0009）。 服务端会额外返回 id、usage、created
 * 等字段，本项目用不上； @JsonIgnoreProperties(ignoreUnknown = true) 让 Jackson 忽略它们，避免接口多加字段就反序列化失败。
 *
 * @param choices 候选回复列表；非流式请求通常只有一项，客户端取 choices[0]
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ChatCompletionResponse(List<Choice> choices) {

  /**
   * 一个候选回复。
   *
   * @param message 该候选对应的消息对象
   */
  @JsonIgnoreProperties(ignoreUnknown = true)
  public record Choice(Message message) {}

  /**
   * 模型回复消息，结构复用聊天协议但方向是 assistant。
   *
   * @param role 角色，模型回复通常是 assistant
   * @param content 模型输出的正文，这里就是总结出的 Markdown；为空会被客户端当作失败
   */
  @JsonIgnoreProperties(ignoreUnknown = true)
  public record Message(String role, String content) {}
}
