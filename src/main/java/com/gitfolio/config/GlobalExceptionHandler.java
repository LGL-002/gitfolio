package com.gitfolio.config;

import com.gitfolio.exception.ErrorCode;
import com.gitfolio.exception.GitfolioException;
import org.springframework.boot.ExitCodeExceptionMapper;
import org.springframework.boot.context.event.ApplicationFailedEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.stereotype.Component;

/**
 * CLI 全局异常出口（ADR-0007）：统一错误码映射与错误输出。
 *
 * 为什么不是 @RestControllerAdvice：本项目无 Web 层（ADR-0002 刻意不引 web-starter），
 * 没有 HTTP 请求/响应上下文，@RestControllerAdvice 无从生效。CLI 的等价职责是：
 * 1) 异常 -> 进程退出码（ExitCodeExceptionMapper，脚本/hook 靠它判定成败）；
 * 2) 异常 -> 统一格式的可读输出（ApplicationFailedEvent 监听）。
 *
 * 为什么同时遍历 cause 链：Spring Boot 会把 Runner 抛出的异常包一层再发布事件，
 * 只检查顶层异常会漏掉真正的 GitfolioException，导致错误码退化为 UNKNOWN。
 *
 * 本类不 catch、不吞异常：异常仍由 Spring Boot 继续处理并完成上下文清理。
 */
@Component
public class GlobalExceptionHandler implements ExitCodeExceptionMapper,
        ApplicationListener<ApplicationFailedEvent> {

    @Override
    public int getExitCode(Throwable exception) {
        return resolve(exception).getExitCode();
    }

    @Override
    public void onApplicationEvent(ApplicationFailedEvent event) {
        Throwable exception = event.getException();
        ErrorCode code = resolve(exception);
        System.err.printf("[gitfolio] 错误码 %d [%s] %s%n",
                code.getExitCode(), code.name(), code.getDescription());
        System.err.printf("[gitfolio] 详情: %s%n", rootMessage(exception));
        // 保留 cause 摘要，方便定位但不刷屏；不重新抛出，也不吞掉。
        Throwable cause = exception.getCause();
        if (cause != null && cause != exception) {
            System.err.printf("[gitfolio] 原因: %s%n", cause.toString());
        }
    }

    /**
     * 沿 cause 链查找 GitfolioException；找不到则按未知错误兜底。
     */
    private ErrorCode resolve(Throwable exception) {
        Throwable current = exception;
        int depth = 0;
        while (current != null && depth < 16) { // 防止异常链成环导致死循环
            if (current instanceof GitfolioException gitfolioException) {
                return gitfolioException.getErrorCode();
            }
            current = current.getCause();
            depth++;
        }
        return ErrorCode.UNKNOWN;
    }

    /**
     * 取最内层 cause 的消息作为详情（外层常是 "Application run failed" 之类的包装）。
     */
    private String rootMessage(Throwable exception) {
        Throwable current = exception;
        int depth = 0;
        while (current.getCause() != null && depth < 16) {
            current = current.getCause();
            depth++;
        }
        return current.getMessage() == null ? current.toString() : current.getMessage();
    }
}
