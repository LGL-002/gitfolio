package com.gitfolio.exception;

import org.springframework.boot.ExitCodeGenerator;

/**
 * gitfolio 业务异常基类（ADR-0007）。
 *
 * 为什么实现 ExitCodeGenerator：Spring Boot 在 CommandLineRunner 抛出未捕获异常时，
 * 会优先从异常本身取退出码；这是不依赖 Web 层、也不依赖容器事件监听顺序的可靠路径。
 *
 * 为什么统一用这一个类型：service 层不再抛裸 IllegalStateException / IllegalArgumentException，
 * 全局异常出口才能稳定识别错误码并输出结构化信息。
 */
public class GitfolioException extends RuntimeException implements ExitCodeGenerator {

    private final ErrorCode errorCode;

    public GitfolioException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public GitfolioException(ErrorCode errorCode, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }

    @Override
    public int getExitCode() {
        return errorCode.getExitCode();
    }
}
