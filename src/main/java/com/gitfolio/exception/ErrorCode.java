package com.gitfolio.exception;

/**
 * 错误码与进程退出码的唯一来源（ADR-0007）。
 *
 * <p>为什么把退出码放进枚举：CLI 的调用方（post-commit hook、脚本）只能靠 exit code 判断结果， 若各处硬编码数字，脚本与实现会悄悄失配。集中定义后，退出码即契约。
 */
public enum ErrorCode {
  INVALID_ARGUMENT(2, "参数错误"),
  LLM_CONFIG_INVALID(2, "LLM 配置错误"),
  GIT_CAPTURE_FAILED(3, "Git 采集失败"),
  KNOWLEDGE_WRITE_FAILED(4, "知识库写入失败"),
  DATASOURCE_CONFIG_FAILED(5, "数据源配置失败"),
  LLM_REQUEST_FAILED(6, "LLM 总结失败"),
  UNKNOWN(1, "未知错误");

  private final int exitCode;
  private final String description;

  ErrorCode(int exitCode, String description) {
    this.exitCode = exitCode;
    this.description = description;
  }

  public int getExitCode() {
    return exitCode;
  }

  public String getDescription() {
    return description;
  }
}
