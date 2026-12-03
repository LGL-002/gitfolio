package com.gitfolio.service;

/** LLM 文本补全边界，便于替换具体供应商实现（ADR-0009）。 */
public interface LlmClient {

  /** 使用系统提示词与用户输入调用模型，返回非空文本。 */
  String complete(String systemPrompt, String userPrompt);
}
