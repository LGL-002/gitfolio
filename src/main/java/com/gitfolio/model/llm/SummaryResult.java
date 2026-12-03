package com.gitfolio.model.llm;

/** LLM 总结结果；saved 表示是否实际写入知识库，false 表示内容指纹重复。 */
public record SummaryResult(String title, String content, boolean saved) {}
