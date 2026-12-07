package com.gitfolio.service;

import com.gitfolio.exception.ErrorCode;
import com.gitfolio.exception.GitfolioException;
import com.gitfolio.model.ManualNote;
import com.gitfolio.repository.ManualNoteMapper;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 手动输入服务：保存用户补充的学习记录。 写操作加 @Transactional（AGENTS.md 第 3 节）。 */
@Service
public class ManualNoteService {

  private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
  // ADR-0011 D2：与 note CLI 的输入约束保持一致，避免超长内容撑爆后续周报提示词。
  private static final int MAX_CONTENT_CHARS = 12000;
  private static final int MAX_SOURCE_CHARS = 100;

  private final ManualNoteMapper manualNoteMapper;

  public ManualNoteService(ManualNoteMapper manualNoteMapper) {
    this.manualNoteMapper = manualNoteMapper;
  }

  @Transactional
  public Long add(String content, String source) {
    // 校验放在 Service 而非 Controller：ADR-0011 D2，任何调用方（CLI / 周报 / 未来 Web）都受同一约束。
    if (content == null || content.isBlank()) {
      throw new GitfolioException(ErrorCode.INVALID_ARGUMENT, "笔记内容不能为空");
    }
    if (content.length() > MAX_CONTENT_CHARS) {
      throw new GitfolioException(
          ErrorCode.INVALID_ARGUMENT, "笔记内容不能超过 " + MAX_CONTENT_CHARS + " 个字符");
    }
    String normalizedSource = source == null || source.isBlank() ? "cli" : source.trim();
    if (normalizedSource.length() > MAX_SOURCE_CHARS) {
      throw new GitfolioException(
          ErrorCode.INVALID_ARGUMENT, "笔记来源不能超过 " + MAX_SOURCE_CHARS + " 个字符");
    }
    ManualNote note = new ManualNote();
    // 去掉首尾空白：内容指纹与精确查询都基于规范化值，否则同一条笔记会产生两种表示。
    note.setContent(content.trim());
    note.setSource(normalizedSource);
    note.setCreatedAt(LocalDateTime.now().format(TIME_FORMAT));
    manualNoteMapper.insert(note);
    return note.getId();
  }
}
