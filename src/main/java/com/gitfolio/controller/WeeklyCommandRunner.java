package com.gitfolio.controller;

import com.gitfolio.exception.ErrorCode;
import com.gitfolio.exception.GitfolioException;
import com.gitfolio.model.llm.SummaryResult;
import com.gitfolio.service.WeeklyReviewService;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** CLI 命令入口：解析 `weekly --repo <path> [--days N]`，业务逻辑委托给 Service。 */
@Component
@Order(3)
public class WeeklyCommandRunner implements CommandLineRunner {

  private static final String USAGE = "gitfolio weekly --repo <仓库根目录> [--days 1..365]";
  private static final int DEFAULT_DAYS = 7;

  private final WeeklyReviewService weeklyReviewService;

  public WeeklyCommandRunner(WeeklyReviewService weeklyReviewService) {
    this.weeklyReviewService = weeklyReviewService;
  }

  @Override
  public void run(String... args) {
    if (args.length == 0 || !"weekly".equals(args[0])) {
      return;
    }

    String repoPath = null;
    int days = DEFAULT_DAYS;
    boolean daysSpecified = false;
    for (int i = 1; i < args.length; i++) {
      String option = args[i];
      if (!"--repo".equals(option) && !"--days".equals(option)) {
        throw invalidArgument("不支持的参数: " + option + "；用法: " + USAGE);
      }
      if (i == args.length - 1 || args[i + 1].isBlank() || args[i + 1].startsWith("--")) {
        throw invalidArgument("参数 " + option + " 缺少有效值；用法: " + USAGE);
      }
      String value = args[++i];
      if ("--repo".equals(option)) {
        if (repoPath != null) {
          throw invalidArgument("参数 --repo 不能重复；用法: " + USAGE);
        }
        repoPath = value;
      } else {
        if (daysSpecified) {
          throw invalidArgument("参数 --days 不能重复；用法: " + USAGE);
        }
        daysSpecified = true;
        try {
          days = Integer.parseInt(value);
        } catch (NumberFormatException e) {
          throw invalidArgument("--days 必须是 1 到 365 之间的整数；用法: " + USAGE);
        }
      }
    }
    if (repoPath == null) {
      throw invalidArgument("缺少必填参数 --repo；用法: " + USAGE);
    }
    if (days < 1 || days > 365) {
      throw invalidArgument("--days 必须在 1 到 365 之间；用法: " + USAGE);
    }

    SummaryResult result = weeklyReviewService.generate(repoPath, days);
    System.out.printf("[gitfolio] 周报主题：%s（最近 %d 天）%n", result.title(), days);
    System.out.println(result.content());
    System.out.println(result.saved() ? "[gitfolio] 周报已写入知识库。" : "[gitfolio] 内容指纹重复，已跳过写入。");
  }

  private GitfolioException invalidArgument(String message) {
    return new GitfolioException(ErrorCode.INVALID_ARGUMENT, message);
  }
}
