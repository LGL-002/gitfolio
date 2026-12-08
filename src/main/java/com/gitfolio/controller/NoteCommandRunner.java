package com.gitfolio.controller;

import com.gitfolio.exception.ErrorCode;
import com.gitfolio.exception.GitfolioException;
import com.gitfolio.service.ManualNoteService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** CLI 命令入口：解析 `note --content/--file [--source]`，业务逻辑委托给 Service。 */
@Component
@Order(4)
public class NoteCommandRunner implements CommandLineRunner {

  private static final String COMMAND = "note";
  private static final String USAGE =
      "gitfolio note (--content <文本> | --file <UTF-8文件>) [--source <来源>]";

  private final ManualNoteService manualNoteService;

  public NoteCommandRunner(ManualNoteService manualNoteService) {
    this.manualNoteService = manualNoteService;
  }

  @Override
  public void run(String... args) {
    if (args.length == 0 || !COMMAND.equals(args[0])) {
      return;
    }

    String content = null;
    String file = null;
    String source = "cli";
    for (int i = 1; i < args.length; i++) {
      String option = args[i];
      if (!"--content".equals(option) && !"--file".equals(option) && !"--source".equals(option)) {
        throw invalidArgument("不支持的参数: " + option + "；用法: " + USAGE);
      }
      if (i == args.length - 1 || args[i + 1].isBlank() || args[i + 1].startsWith("--")) {
        throw invalidArgument("参数 " + option + " 缺少有效值；用法: " + USAGE);
      }
      String value = args[++i];
      if ("--source".equals(option)) {
        if (!"cli".equals(source)) {
          throw invalidArgument("参数 --source 不能重复；用法: " + USAGE);
        }
        source = value;
      } else {
        if (content != null || file != null) {
          throw invalidArgument("--content 与 --file 只能选择一个，且不能重复；用法: " + USAGE);
        }
        if ("--content".equals(option)) {
          content = value;
        } else {
          file = value;
        }
      }
    }
    if (content == null && file == null) {
      throw invalidArgument("必须提供 --content 或 --file；用法: " + USAGE);
    }

    String noteContent = content != null ? content : readFile(file);
    Long id = manualNoteService.add(noteContent, source);
    System.out.printf("[gitfolio] 手动笔记已保存，ID=%d，来源=%s。%n", id, source);
  }

  private String readFile(String file) {
    try {
      // UTF-8 是项目内文本文件的统一格式；读取失败不泄露文件内容或异常堆栈。
      return Files.readString(Path.of(file), StandardCharsets.UTF_8);
    } catch (IOException | java.nio.file.InvalidPathException e) {
      throw new GitfolioException(ErrorCode.INVALID_ARGUMENT, "无法读取 UTF-8 笔记文件: " + file, e);
    }
  }

  private GitfolioException invalidArgument(String message) {
    return new GitfolioException(ErrorCode.INVALID_ARGUMENT, message);
  }
}
