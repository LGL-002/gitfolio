package com.gitfolio.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gitfolio.exception.ErrorCode;
import com.gitfolio.exception.GitfolioException;
import com.gitfolio.model.CaptureRecord;
import com.gitfolio.repository.CaptureRecordMapper;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 提交治理服务（ADR-0014）：列出采集记录、把误提交标记为 excluded 或恢复为 active。
 *
 * <p>为什么不提供删除：capture_record 有 UNIQUE(repo_path, commit_hash)，且 GitCaptureService 用
 * findCapturedHashes 做断点续采。 物理删除会让该哈希在下次 capture 时被当成"未采集"重新写回，排除失效且不可审计；状态标记才是稳定的治理手段。
 *
 * <p>写操作加 @Transactional（AGENTS.md 第 3 节）；业务校验在 Service，Controller 只解析参数（AGENTS.md 第 2 节）。
 */
@Service
public class CaptureGovernanceService {

  private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

  public static final String STATUS_ACTIVE = "active";
  public static final String STATUS_EXCLUDED = "excluded";
  public static final String STATUS_ALL = "all";

  private final CaptureRecordMapper captureRecordMapper;

  public CaptureGovernanceService(CaptureRecordMapper captureRecordMapper) {
    this.captureRecordMapper = captureRecordMapper;
  }

  /** 按状态列出采集记录；all 表示不过滤。只读方法不加事务。 */
  public List<CaptureRecord> list(String status) {
    String normalized = status == null || status.isBlank() ? STATUS_ACTIVE : status.trim();
    if (STATUS_ALL.equals(normalized)) {
      return captureRecordMapper.selectList(null);
    }
    if (!isKnownStatus(normalized)) {
      throw new GitfolioException(ErrorCode.INVALID_ARGUMENT, "不支持的提交状态: " + status);
    }
    return captureRecordMapper.selectList(
        new QueryWrapper<CaptureRecord>().eq("status", normalized).orderByAsc("captured_at"));
  }

  /** 变更状态（exclude / restore 共用）；目标状态由调用方传常量，不接收用户原始输入。 */
  @Transactional
  public void changeStatus(Long id, String targetStatus) {
    if (!isKnownStatus(targetStatus)) {
      throw new GitfolioException(ErrorCode.INVALID_ARGUMENT, "不支持的目标状态: " + targetStatus);
    }
    CaptureRecord record = requireRecord(id);
    record.setStatus(targetStatus);
    record.setUpdatedAt(LocalDateTime.now().format(TIME_FORMAT));
    captureRecordMapper.updateById(record);
  }

  private CaptureRecord requireRecord(Long id) {
    if (id == null || id <= 0) {
      throw new GitfolioException(ErrorCode.INVALID_ARGUMENT, "提交记录 ID 必须为正整数");
    }
    CaptureRecord record = captureRecordMapper.selectById(id);
    if (record == null) {
      throw new GitfolioException(ErrorCode.INVALID_ARGUMENT, "提交记录不存在: ID=" + id);
    }
    return record;
  }

  private boolean isKnownStatus(String status) {
    return STATUS_ACTIVE.equals(status) || STATUS_EXCLUDED.equals(status);
  }
}
