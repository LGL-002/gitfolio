package com.gitfolio.controller;

import com.gitfolio.exception.ErrorCode;
import com.gitfolio.exception.GitfolioException;
import com.gitfolio.model.llm.SummaryResult;
import com.gitfolio.service.CaptureSummaryService;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** CLI 命令入口：解析 `summarize --repo <path> --latest`，业务逻辑委托给 Service。 */
@Component
@Order(2)
public class SummarizeCommandRunner implements CommandLineRunner {

  private static final String COMMAND = "summarize";
  private static final String USAGE = "gitfolio summarize --repo <仓库根目录> --latest";

  private final CaptureSummaryService captureSummaryService;

  public SummarizeCommandRunner(CaptureSummaryService captureSummaryService) {
    this.captureSummaryService = captureSummaryService;
  }

  @Override
  public void run(String... args) {
    if (args.length == 0 || !COMMAND.equals(args[0])) {
      return;
    }

    String repoPath = parseRepoPath(args);
    if (repoPath == null || repoPath.isBlank()) {
      throw invalidArgument("缺少必填参数 --repo；用法: " + USAGE);
    }
    if (!hasLatestFlag(args)) {
      throw invalidArgument("当前仅支持 --latest；用法: " + USAGE);
    }

    SummaryResult result = captureSummaryService.summarizeLatest(repoPath);
    System.out.printf("[gitfolio] 总结主题：%s%n", result.title());
    System.out.println(result.content());
    if (result.saved()) {
      System.out.println("[gitfolio] 已写入 Markdown 知识库。");
    } else {
      System.out.println("[gitfolio] 内容指纹重复，已跳过知识库写入。");
    }
  }

  private String parseRepoPath(String[] args) {
    for (int i = 0; i < args.length - 1; i++) {
      if ("--repo".equals(args[i])) {
        String value = args[i + 1];
        return value.startsWith("--") ? null : value;
      }
    }
    return null;
  }

  private boolean hasLatestFlag(String[] args) {
    boolean latest = false;
    for (int i = 1; i < args.length; i++) {
      if ("--latest".equals(args[i])) {
        latest = true;
        continue;
      }
      if (!"--repo".equals(args[i])) {
        throw invalidArgument("不支持的参数: " + args[i] + "；用法: " + USAGE);
      }
      if (i == args.length - 1 || args[i + 1].isBlank()) {
        throw invalidArgument("参数 --repo 缺少有效值；用法: " + USAGE);
      }
      i++;
    }
    return latest;
  }

  private GitfolioException invalidArgument(String message) {
    return new GitfolioException(ErrorCode.INVALID_ARGUMENT, message);
  }
}
