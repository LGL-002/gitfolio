package com.gitfolio.config;

import com.gitfolio.exception.ErrorCode;
import com.gitfolio.exception.GitfolioException;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.event.ApplicationFailedEvent;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * GlobalExceptionHandler 单元测试（ADR-0007）。
 *
 * 重点验证 cause 链解析：Spring Boot 会把 Runner 异常包一层再发布 ApplicationFailedEvent，
 * 若只看顶层异常，错误码会错误地退化为 UNKNOWN，hook 就无法据此判断失败类型。
 */
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void getExitCode_whenDirectGitfolioException_returnsMappedCode() {
        GitfolioException ex = new GitfolioException(ErrorCode.INVALID_ARGUMENT, "缺少参数");
        assertEquals(2, handler.getExitCode(ex));
    }

    @Test
    void getExitCode_whenWrappedInCauseChain_findsInnerCode() {
        GitfolioException root = new GitfolioException(ErrorCode.GIT_CAPTURE_FAILED, "仓库打不开");
        IllegalStateException wrapper = new IllegalStateException("Application run failed", root);
        assertEquals(3, handler.getExitCode(wrapper), "应穿透包装异常找到内层错误码");
    }

    @Test
    void getExitCode_whenUnknownException_returnsFallbackCode() {
        assertEquals(1, handler.getExitCode(new RuntimeException("意外")));
    }

    @Test
    void getExitCode_whenCauseChainIsCyclic_doesNotHang() {
        // 用 initCause 构造真环 a -> b -> a，验证 16 层深度保护有效，不会死循环。
        RuntimeException a = new RuntimeException("a");
        RuntimeException b = new RuntimeException("b");
        a.initCause(b);
        b.initCause(a);
        assertTimeoutPreemptively(java.time.Duration.ofSeconds(1), () -> {
            assertEquals(1, handler.getExitCode(a));
        });
    }

    @Test
    void onApplicationEvent_doesNotSwallowException() {
        ApplicationFailedEvent event = mock(ApplicationFailedEvent.class);
        when(event.getException()).thenReturn(
                new GitfolioException(ErrorCode.KNOWLEDGE_WRITE_FAILED, "写文件失败"));
        // 监听器只格式化输出，不抛、不吞、不 System.exit。
        assertDoesNotThrow(() -> handler.onApplicationEvent(event));
    }
}
