package com.gitfolio.controller;

import com.gitfolio.exception.ErrorCode;
import com.gitfolio.exception.GitfolioException;
import com.gitfolio.model.ManualNote;
import com.gitfolio.service.ManualNoteService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * CLI 命令入口：解析 note 子命令，业务逻辑委托给 Service（ADR-0011 / ADR-0012）。
 *
 * <p>支持：录入（--content/--file [--source]）与治理（--list/--edit/--archive/--exclude/--restore/--delete）。
 * Controller 只做参数解析、UTF-8 读取和输出组装，状态校验与敏感闸门都在 Service。
 */
@Component
@Order(4)
public class NoteCommandRunner implements CommandLineRunner {

  private static final String COMMAND = "note";
  private static final String USAGE =
      "gitfolio note (--content <文本> | --file <UTF-8文件>) [--source <来源>]\n"
          + "gitfolio note --list [--status active|archived|excluded|all]\n"
          + "gitfolio note --edit <ID> --content <文本> [--source <来源>]\n"
          + "gitfolio note --archive <ID> | --exclude <ID> | --restore <ID> | --delete <ID>";

  private final ManualNoteService manualNoteService;

  public NoteCommandRunner(ManualNoteService manualNoteService) {
    this.manualNoteService = manualNoteService;
  }

  @Override
  public void run(String... args) {
    if (args.length == 0 || !COMMAND.equals(args[0])) {
      return;
    }
    // ADR-0012 D5：第二个参数是子命令时走治理分支，否则保持原有录入解析（向后兼容）。
    if (args.length > 1 && isManageAction(args[1])) {
      runManage(args);
      return;
    }
    runAdd(args);
  }

  private boolean isManageAction(String arg) {
    return "--list".equals(arg)
        || "--edit".equals(arg)
        || "--archive".equals(arg)
        || "--exclude".equals(arg)
        || "--restore".equals(arg)
        || "--delete".equals(arg);
  }

  /** 录入分支：与 ADR-0011 完全一致的互斥/缺失/重复校验，保证现有回归不破。 */
  private void runAdd(String... args) {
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

  /** 治理分支：--list / --edit / --archive / --exclude / --restore / --delete。 */
  private void runManage(String... args) {
    String action = args[1];
    switch (action) {
      case "--list" -> runList(args);
      case "--edit" -> runEdit(args);
      case "--archive", "--exclude", "--restore" -> runChangeStatus(args);
      case "--delete" -> runDelete(args);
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
    List<ManualNote> notes = manualNoteService.list(status);
    if (notes.isEmpty()) {
      System.out.println("[gitfolio] 没有符合条件的笔记。");
      return;
    }
    for (ManualNote note : notes) {
      System.out.printf(
          "[gitfolio] #%d [%s] %s | %s%n",
          note.getId(), note.getStatus(), note.getCreatedAt(), preview(note.getContent()));
    }
  }

  private void runEdit(String... args) {
    if (args.length < 4) {
      throw invalidArgument("--edit 需要 <ID> 与 --content；用法: " + USAGE);
    }
    Long id = parseId(args[2]);
    String content = null;
    String source = null;
    for (int i = 3; i < args.length; i++) {
      String option = args[i];
      if (!"--content".equals(option) && !"--source".equals(option)) {
        throw invalidArgument("不支持的参数: " + option + "；用法: " + USAGE);
      }
      if (i == args.length - 1 || args[i + 1].isBlank() || args[i + 1].startsWith("--")) {
        throw invalidArgument("参数 " + option + " 缺少有效值；用法: " + USAGE);
      }
      String value = args[++i];
      if ("--content".equals(option)) {
        if (content != null) {
          throw invalidArgument("参数 --content 不能重复；用法: " + USAGE);
        }
        content = value;
      } else {
        if (source != null) {
          throw invalidArgument("参数 --source 不能重复；用法: " + USAGE);
        }
        source = value;
      }
    }
    if (content == null) {
      throw invalidArgument("--edit 必须提供 --content；用法: " + USAGE);
    }
    manualNoteService.edit(id, content, source);
    System.out.printf("[gitfolio] 笔记 #%d 已更新。%n", id);
  }

  private void runChangeStatus(String... args) {
    if (args.length < 3) {
      throw invalidArgument("缺少笔记 ID；用法: " + USAGE);
    }
    Long id = parseId(args[2]);
    if (args.length > 3) {
      throw invalidArgument("不支持的额外参数: " + args[3] + "；用法: " + USAGE);
    }
    String target = args[1].substring(2);
    target =
        switch (target) {
          case "archive" -> ManualNoteService.STATUS_ARCHIVED;
          case "exclude" -> ManualNoteService.STATUS_EXCLUDED;
          case "restore" -> ManualNoteService.STATUS_ACTIVE;
          default -> throw invalidArgument("不支持的操作: " + args[1] + "；用法: " + USAGE);
        };
    manualNoteService.changeStatus(id, target);
    System.out.printf("[gitfolio] 笔记 #%d 状态已更新。%n", id);
  }

  private void runDelete(String... args) {
    if (args.length < 3) {
      throw invalidArgument("--delete 需要 <ID>；用法: " + USAGE);
    }
    Long id = parseId(args[2]);
    if (args.length > 3) {
      throw invalidArgument("不支持的额外参数: " + args[3] + "；用法: " + USAGE);
    }
    manualNoteService.delete(id);
    System.out.printf("[gitfolio] 笔记 #%d 已删除。%n", id);
  }

  private Long parseId(String value) {
    try {
      long id = Long.parseLong(value);
      if (id <= 0) {
        throw invalidArgument("笔记 ID 必须为正整数: " + value);
      }
      return id;
    } catch (NumberFormatException e) {
      throw invalidArgument("笔记 ID 必须是整数: " + value);
    }
  }

  private String preview(String content) {
    if (content == null) {
      return "";
    }
    String oneLine = content.replace('\n', ' ').replace('\r', ' ');
    return oneLine.length() <= 60 ? oneLine : oneLine.substring(0, 60) + "…";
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
