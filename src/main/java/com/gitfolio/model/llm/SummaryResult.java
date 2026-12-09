package com.gitfolio.model.llm;

/**
 * LLM 总结结果：Service 层返回给 Controller、最终打印到终端的数据载体。 用 record 是因为它创建后不变，且只在一次调用内传递，不需要 MyBatis 映射或
 * setter。
 *
 * @param title 文档标题，如"提交总结 0d33fc8"，同时用于生成 Markdown 文件名
 * @param content 总结出的 Markdown 正文，无论是否写库都会返回，便于终端直接预览
 * @param saved 是否真正写入知识库：true = 新内容已落盘；false = 内容指纹重复被跳过，此时 content 只是本次的生成结果，库里没有新增
 */
public record SummaryResult(String title, String content, boolean saved) {}
