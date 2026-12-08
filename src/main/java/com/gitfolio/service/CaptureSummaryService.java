package com.gitfolio.service;

import com.gitfolio.exception.ErrorCode;
import com.gitfolio.exception.GitfolioException;
import com.gitfolio.model.CaptureRecord;
import com.gitfolio.model.llm.SummaryResult;
import com.gitfolio.repository.CaptureRecordMapper;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import org.springframework.stereotype.Service;

/** 采集记录总结编排：按仓库查询最新记录，再委托 LLM 总结服务。 */
@Service
public class CaptureSummaryService {

  private final CaptureRecordMapper captureRecordMapper;
  private final LlmSummaryService llmSummaryService;

  public CaptureSummaryService(
      CaptureRecordMapper captureRecordMapper, LlmSummaryService llmSummaryService) {
    this.captureRecordMapper = captureRecordMapper;
    this.llmSummaryService = llmSummaryService;
  }

  /** 总结指定仓库最新一条已采集记录；不会自动采集或修改 Git 仓库。 */
  public SummaryResult summarizeLatest(String repoPath) {
    if (repoPath == null || repoPath.isBlank()) {
      throw new GitfolioException(ErrorCode.INVALID_ARGUMENT, "仓库路径不能为空");
    }
    // 与 GitCaptureService 保持一致，确保相对路径和绝对路径命中同一条采集记录。
    final String normalizedRepo;
    try {
      normalizedRepo = Path.of(repoPath).toAbsolutePath().normalize().toString();
    } catch (InvalidPathException e) {
      throw new GitfolioException(ErrorCode.INVALID_ARGUMENT, "仓库路径非法", e);
    }
    CaptureRecord latest = captureRecordMapper.findLatest(normalizedRepo);
    if (latest == null) {
      throw new GitfolioException(
          ErrorCode.INVALID_ARGUMENT, "仓库没有已采集记录，请先执行: gitfolio capture --repo " + repoPath);
    }
    return llmSummaryService.summarizeCapture(latest);
  }
}
