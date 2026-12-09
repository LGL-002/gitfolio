package com.gitfolio.model.llm;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * OpenAI 兼容 Chat Completions 请求（ADR-0009）。 用 Java record 表达"创建后不变"的数据载体：序列化时按组件顺序生成
 * JSON，字段少、无业务逻辑，比普通类更简洁。
 *
 * @param model 模型名，如 deepseek-chat，来自配置项 gitfolio.llm.model
 * @param messages 对话消息列表，约定第一条 role=system（规则）、第二条 role=user（待总结数据）
 * @param temperature 采样温度，越低输出越稳定；总结场景偏低可减少发挥
 * @param stream 是否流式返回。本项目固定 false —— 要拿到完整 JSON 再解析，所以显式加 @JsonProperty 保证序列化键名正确
 */
public record ChatCompletionRequest(
    String model,
    List<Message> messages,
    double temperature,
    @JsonProperty("stream") boolean stream) {

  /**
   * 单条聊天消息，对应协议里的一个 message 对象。
   *
   * @param role 角色：system = 系统规则，user = 用户输入，assistant = 模型回复
   * @param content 该角色的文本内容
   */
  public record Message(String role, String content) {}
}
