package com.gitfolio.controller;

import com.gitfolio.exception.ErrorCode;
import com.gitfolio.exception.GitfolioException;
import com.gitfolio.model.CaptureRecord;
import com.gitfolio.service.CaptureGovernanceService;
import com.gitfolio.service.GitCaptureService;
import java.util.List;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * CLI 命令入口：解析 capture 子命令并委托给 service。
 *
 * <p>两种模式（ADR-0014 D4）：采集 `capture --repo <path>` 保持原行为；治理 `capture --list/--exclude/--restore` 由
 * CaptureGovernanceService 处理。第二个参数是治理动作时走治理分支，否则走原采集解析，向后兼容。
 *
 * <p>为什么放 controller 层：AGENTS.md 第 2 节把"参数接收 + 响应组装"归到表现层，业务逻辑（JGit diff、写库、状态变更）全部在 service 层，本类不碰
 * SQL、不碰 JGit。
 *
 * <p>与 hook 的契约：hooks/post-commit 调用 `java -jar gitfolio.jar capture --repo <仓库根>`，该调用不受治理分支影响。
 */
@Component
@Order(1)
public class CaptureCommandRunner implements CommandLineRunner {

  private static final String COMMAND = "capture";
  private static final String REPO_OPTION = "--repo";
  private static final String USAGE =
      "gitfolio capture --repo <仓库根目录>\n"
          + "gitfolio capture --list [--status active|excluded|all]\n"
          + "gitfolio capture --exclude <ID> | --restore <ID>";

  private final GitCaptureService gitCaptureService;
  private final CaptureGovernanceService governanceService;

  public CaptureCommandRunner(
      GitCaptureService gitCaptureService, CaptureGovernanceService governanceService) {
    this.gitCaptureService = gitCaptureService;
    this.governanceService = governanceService;
  }

  @Override
  public void run(String... args) {
    // 非 capture 命令（含测试上下文启动时 args 为空）直接放行，交给其他 Runner 或正常退出。
    if (args.length == 0 || !COMMAND.equals(args[0])) {
      return;
    }
    // ADR-0014 D4：第二个参数是治理动作时走治理分支，否则保持原有采集解析（向后兼容）。
    if (args.length > 1 && isManageAction(args[1])) {
      runManage(args);
      return;
    }
    runCapture(args);
  }

  private boolean isManageAction(String arg) {
    return "--list".equals(arg) || "--exclude".equals(arg) || "--restore".equals(arg);
  }

  /** 采集分支：与 ADR-0004 完全一致的 --repo 解析与输出，保证 hook 与现有回归不破。 */
  private void runCapture(String... args) {
    String repoPath = parseOption(args, REPO_OPTION);
    if (repoPath == null || repoPath.isBlank()) {
      // 不在此打印错误、不 catch：统一抛给全局异常出口格式化并映射退出码（ADR-0007）。
      throw new GitfolioException(
          ErrorCode.INVALID_ARGUMENT, "缺少必填参数 " + REPO_OPTION + "；用法: " + USAGE);
    }

    List<CaptureRecord> captured = gitCaptureService.capture(repoPath);
    if (captured.isEmpty()) {
      System.out.println("[gitfolio] 无新增提交，跳过。");
      return;
    }

    int insertions = captured.stream().mapToInt(CaptureRecord::getInsertions).sum();
    int deletions = captured.stream().mapToInt(CaptureRecord::getDeletions).sum();
    System.out.printf(
        "[gitfolio] 采集完成：%d 个提交，+%d / -%d 行%n", captured.size(), insertions, deletions);
    for (CaptureRecord record : captured) {
      System.out.printf(
          "  %s  %s  (%d 文件, +%d/-%d)%n",
          shortHash(record.getCommitHash()),
          firstLine(record.getMessage()),
          record.getFilesChanged(),
          record.getInsertions(),
          record.getDeletions());
    }
  }

  /** 治理分支：--list / --exclude / --restore（不提供 --delete，理由见 ADR-0014 D2）。 */
  private void runManage(String... args) {
    String action = args[1];
    switch (action) {
      case "--list" -> runList(args);
      case "--exclude", "--restore" -> runChangeStatus(args);
      default -> throw invalidArgument("不支持的操作: " + action + "；用法: " + USAGE);
    }
  }

  private void runList(String... args) {
    String status = null;
    for (int i = 2; i < args.length; i++) {
      if (!"--status".equals(args[i])) {
        throw invalidArgument("不支持的参数: " + args[i] + "；用法: " + USAGE);
      }
      if (i == args.length - 1 || args[i + 1].isBlank() || args[i + 1].startsWith("--")) {
        throw invalidArgument("参数 --status 缺少有效值；用法: " + USAGE);
      }
      if (status != null) {
        throw invalidArgument("参数 --status 不能重复；用法: " + USAGE);
      }
      status = args[++i];
    }
    List<CaptureRecord> records = governanceService.list(status);
    if (records.isEmpty()) {
      System.out.println("[gitfolio] 没有符合条件的提交记录。");
      return;
    }
    for (CaptureRecord record : records) {
      System.out.printf(
          "[gitfolio] #%d [%s] %s  %s%n",
          record.getId(),
          record.getStatus(),
          shortHash(record.getCommitHash()),
          preview(record.getMessage()));
    }
  }

  private void runChangeStatus(String... args) {
    if (args.length < 3) {
      throw invalidArgument("缺少提交记录 ID；用法: " + USAGE);
    }
    Long id = parseId(args[2]);
    if (args.length > 3) {
      throw invalidArgument("不支持的额外参数: " + args[3] + "；用法: " + USAGE);
    }
    String target =
        "--exclude".equals(args[1])
            ? CaptureGovernanceService.STATUS_EXCLUDED
            : CaptureGovernanceService.STATUS_ACTIVE;
    governanceService.changeStatus(id, target);
    System.out.printf("[gitfolio] 提交记录 #%d 状态已更新。%n", id);
  }

  private Long parseId(String value) {
    try {
      long id = Long.parseLong(value);
      if (id <= 0) {
        throw invalidArgument("提交记录 ID 必须为正整数: " + value);
      }
      return id;
    } catch (NumberFormatException e) {
      throw invalidArgument("提交记录 ID 必须是整数: " + value);
    }
  }

  /** 读取 `--name value` 形式的参数值，缺失时返回 null。 */
  private String parseOption(String[] args, String option) {
    for (int i = 0; i < args.length - 1; i++) {
      if (option.equals(args[i])) {
        return args[i + 1];
      }
    }
    return null;
  }

  /**
   * 哈希只展示前 7 位；短于 7 位的异常/历史数据原样返回，避免 substring 越界。 真实 Git 哈希为 40 位，但旧库或手工导入可能含短哈希，展示层不能因此崩掉（实测抓到）。
   */
  private String shortHash(String hash) {
    if (hash == null) {
      return "";
    }
    return hash.length() <= 7 ? hash : hash.substring(0, 7);
  }

  /** 提交信息只取首行展示，避免多行 body 打乱 CLI 输出。 */
  private String firstLine(String message) {
    int newline = message.indexOf('\n');
    return newline < 0 ? message : message.substring(0, newline);
  }

  private String preview(String message) {
    if (message == null) {
      return "";
    }
    String oneLine = firstLine(message);
    return oneLine.length() <= 60 ? oneLine : oneLine.substring(0, 60) + "…";
  }

  private GitfolioException invalidArgument(String message) {
    return new GitfolioException(ErrorCode.INVALID_ARGUMENT, message);
  }
}
