package com.gitfolio.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gitfolio.exception.ErrorCode;
import com.gitfolio.exception.GitfolioException;
import com.gitfolio.model.ManualNote;
import com.gitfolio.repository.ManualNoteMapper;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 手动输入服务：保存用户补充的学习记录，并治理敏感数据与生命周期（ADR-0011 / ADR-0012）。 写操作加 @Transactional（AGENTS.md 第 3 节）。 */
@Service
public class ManualNoteService {

  private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
  // ADR-0011 D2：与 note CLI 的输入约束保持一致，避免超长内容撑爆后续周报提示词。
  private static final int MAX_CONTENT_CHARS = 12000;
  private static final int MAX_SOURCE_CHARS = 100;

  // ADR-0012 D3：状态常量集中定义，避免各处散落字符串；weekly 只传 ACTIVE。
  public static final String STATUS_ACTIVE = "active";
  public static final String STATUS_ARCHIVED = "archived";
  public static final String STATUS_EXCLUDED = "excluded";
  public static final String STATUS_ALL = "all";

  // ADR-0012 D4：只启用 R1~R4 高置信度模式。用户已确认 R5 手机号 / R6 身份证不启用（误报风险高）。
  // 每条配一个类别名：命中时错误信息只报类别，不回显命中原文，避免把敏感信息打印到终端/日志。
  private static final SensitiveRule[] SENSITIVE_RULES = {
    new SensitiveRule(Pattern.compile("-----BEGIN [A-Z ]*PRIVATE KEY-----"), "私钥块"),
    new SensitiveRule(
        Pattern.compile(
            "\\b(?:sk-[A-Za-z0-9_-]{16,}|ghp_[A-Za-z0-9]{16,}|github_pat_[A-Za-z0-9_]{16,})"),
        "API 密钥"),
    new SensitiveRule(Pattern.compile("\\bBearer\\s+[A-Za-z0-9._~+/=-]{20,}"), "Bearer 令牌"),
    new SensitiveRule(
        Pattern.compile("(?i)\\b(?:api[_-]?key|token|secret|password|passwd)\\s*[:=]\\s*\\S{8,}"),
        "凭证赋值")
  };

  private final ManualNoteMapper manualNoteMapper;

  public ManualNoteService(ManualNoteMapper manualNoteMapper) {
    this.manualNoteMapper = manualNoteMapper;
  }

  /** 录入一条 active 笔记。校验统一走 validateAndNormalize，与 edit 共用同一套闸门。 */
  @Transactional
  public Long add(String content, String source) {
    NormalizedNote normalized = validateAndNormalize(content, source);
    ManualNote note = new ManualNote();
    note.setContent(normalized.content());
    note.setSource(normalized.source());
    note.setStatus(STATUS_ACTIVE);
    // updated_at 新建时留空：区分"从未改动"与"改动过"，便于审计（ADR-0012 D3）。
    note.setCreatedAt(LocalDateTime.now().format(TIME_FORMAT));
    manualNoteMapper.insert(note);
    return note.getId();
  }

  /** 按状态列出笔记；all 表示不过滤。只读方法，不加事务。 */
  public List<ManualNote> list(String status) {
    String normalized = status == null || status.isBlank() ? STATUS_ACTIVE : status.trim();
    if (!isKnownStatus(normalized) && !STATUS_ALL.equals(normalized)) {
      throw new GitfolioException(ErrorCode.INVALID_ARGUMENT, "不支持的笔记状态: " + status);
    }
    if (STATUS_ALL.equals(normalized)) {
      return manualNoteMapper.selectList(null);
    }
    return manualNoteMapper.selectList(
        new QueryWrapper<ManualNote>().eq("status", normalized).orderByAsc("created_at"));
  }

  /** 编辑笔记内容，重新过敏感闸门；updated_at 写入当前时刻。业务校验在 Service，Controller 只传参。 */
  @Transactional
  public void edit(Long id, String content, String source) {
    ManualNote note = requireNote(id);
    NormalizedNote normalized = validateAndNormalize(content, source);
    note.setContent(normalized.content());
    note.setSource(normalized.source());
    note.setUpdatedAt(LocalDateTime.now().format(TIME_FORMAT));
    manualNoteMapper.updateById(note);
  }

  /** 变更状态（archive / exclude / restore 共用）。目标状态由调用方传常量，不接收用户原始输入。 */
  @Transactional
  public void changeStatus(Long id, String targetStatus) {
    if (!isKnownStatus(targetStatus)) {
      throw new GitfolioException(ErrorCode.INVALID_ARGUMENT, "不支持的目标状态: " + targetStatus);
    }
    ManualNote note = requireNote(id);
    note.setStatus(targetStatus);
    note.setUpdatedAt(LocalDateTime.now().format(TIME_FORMAT));
    manualNoteMapper.updateById(note);
  }

  /** 硬删除：物理移除，不可恢复。软治理优先用 changeStatus(..., ARCHIVED)。 */
  @Transactional
  public void delete(Long id) {
    requireNote(id);
    manualNoteMapper.deleteById(id);
  }

  private ManualNote requireNote(Long id) {
    if (id == null || id <= 0) {
      throw new GitfolioException(ErrorCode.INVALID_ARGUMENT, "笔记 ID 必须为正整数");
    }
    ManualNote note = manualNoteMapper.selectById(id);
    if (note == null) {
      throw new GitfolioException(ErrorCode.INVALID_ARGUMENT, "笔记不存在: ID=" + id);
    }
    return note;
  }

  private boolean isKnownStatus(String status) {
    return STATUS_ACTIVE.equals(status)
        || STATUS_ARCHIVED.equals(status)
        || STATUS_EXCLUDED.equals(status);
  }

  /**
   * 统一闸门：格式校验（ADR-0011 D2）+ 敏感信息拦截（ADR-0012 D4），add 与 edit 共用，防止两条路径校验漂移。
   * 命中敏感规则时只抛类别名，不回显原文——避免把密钥再打印到终端或日志（呼应 #4 的脱敏修复）。
   */
  private NormalizedNote validateAndNormalize(String content, String source) {
    if (content == null || content.isBlank()) {
      throw new GitfolioException(ErrorCode.INVALID_ARGUMENT, "笔记内容不能为空");
    }
    if (content.length() > MAX_CONTENT_CHARS) {
      throw new GitfolioException(
          ErrorCode.INVALID_ARGUMENT, "笔记内容不能超过 " + MAX_CONTENT_CHARS + " 个字符");
    }
    String normalizedContent = content.trim();
    for (SensitiveRule rule : SENSITIVE_RULES) {
      if (rule.pattern().matcher(normalizedContent).find()) {
        throw new GitfolioException(
            ErrorCode.INVALID_ARGUMENT, "笔记内容疑似包含敏感信息（" + rule.label() + "），已拒绝写入");
      }
    }
    String normalizedSource = source == null || source.isBlank() ? "cli" : source.trim();
    if (normalizedSource.length() > MAX_SOURCE_CHARS) {
      throw new GitfolioException(
          ErrorCode.INVALID_ARGUMENT, "笔记来源不能超过 " + MAX_SOURCE_CHARS + " 个字符");
    }
    return new NormalizedNote(normalizedContent, normalizedSource);
  }

  private record NormalizedNote(String content, String source) {}

  private record SensitiveRule(Pattern pattern, String label) {}
}
