package com.gitfolio.controller;

import com.gitfolio.exception.ErrorCode;
import com.gitfolio.exception.GitfolioException;
import com.gitfolio.model.CaptureRecord;
import com.gitfolio.service.GitCaptureService;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * CLI 命令入口：解析 `capture --repo <path>` 并委托给 service。
 *
 * 为什么放 controller 层：AGENTS.md 第 2 节把"参数接收 + 响应组装"归到表现层，
 * 业务逻辑（JGit diff、写库、事务）全部在 GitCaptureService，本类不碰 SQL、不碰 JGit。
 * 为什么不用 picocli：白名单无该依赖，参数只有两个，手写解析足够，避免为一个参数引入框架。
 *
 * 与 hook 的契约：hooks/post-commit 调用 `java -jar gitfolio.jar capture --repo <仓库根>`。
 */
@Component
@Order(1)
public class CaptureCommandRunner implements CommandLineRunner {

    private static final String COMMAND = "capture";
    private static final String REPO_OPTION = "--repo";

    private final GitCaptureService gitCaptureService;

    public CaptureCommandRunner(GitCaptureService gitCaptureService) {
        this.gitCaptureService = gitCaptureService;
    }

    @Override
    public void run(String... args) {
        // 非 capture 命令（含测试上下文启动时 args 为空）直接放行，交给其他 Runner 或正常退出。
        if (args.length == 0 || !COMMAND.equals(args[0])) {
            return;
        }

        String repoPath = parseOption(args, REPO_OPTION);
        if (repoPath == null || repoPath.isBlank()) {
            // 不在此打印错误、不 catch：统一抛给全局异常出口格式化并映射退出码（ADR-0007）。
            throw new GitfolioException(ErrorCode.INVALID_ARGUMENT,
                    "缺少必填参数 " + REPO_OPTION + "；用法: gitfolio capture --repo <仓库根目录>");
        }

        List<CaptureRecord> captured = gitCaptureService.capture(repoPath);
        if (captured.isEmpty()) {
            System.out.println("[gitfolio] 无新增提交，跳过。");
            return;
        }

        int insertions = captured.stream().mapToInt(CaptureRecord::getInsertions).sum();
        int deletions = captured.stream().mapToInt(CaptureRecord::getDeletions).sum();
        System.out.printf("[gitfolio] 采集完成：%d 个提交，+%d / -%d 行%n",
                captured.size(), insertions, deletions);
        for (CaptureRecord record : captured) {
            System.out.printf("  %s  %s  (%d 文件, +%d/-%d)%n",
                    record.getCommitHash().substring(0, 7),
                    firstLine(record.getMessage()),
                    record.getFilesChanged(),
                    record.getInsertions(),
                    record.getDeletions());
        }
    }

    /**
     * 读取 `--name value` 形式的参数值，缺失时返回 null。
     */
    private String parseOption(String[] args, String option) {
        for (int i = 0; i < args.length - 1; i++) {
            if (option.equals(args[i])) {
                return args[i + 1];
            }
        }
        return null;
    }

    /**
     * 提交信息只取首行展示，避免多行 body 打乱 CLI 输出。
     */
    private String firstLine(String message) {
        int newline = message.indexOf('\n');
        return newline < 0 ? message : message.substring(0, newline);
    }
}
