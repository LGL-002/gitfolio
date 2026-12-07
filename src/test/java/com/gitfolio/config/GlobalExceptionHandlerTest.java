package com.gitfolio.config;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.gitfolio.exception.ErrorCode;
import com.gitfolio.exception.GitfolioException;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.event.ApplicationFailedEvent;

/**
 * GlobalExceptionHandler 单元测试（ADR-0007）。
 *
 * <p>重点验证 cause 链解析：Spring Boot 会把 Runner 异常包一层再发布 ApplicationFailedEvent， 若只看顶层异常，错误码会错误地退化为
 * UNKNOWN，hook 就无法据此判断失败类型。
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
    assertTimeoutPreemptively(
        java.time.Duration.ofSeconds(1),
        () -> {
          assertEquals(1, handler.getExitCode(a));
        });
  }

  @Test
  void onApplicationEvent_whenUnknownException_printsWithoutExiting() {
    ApplicationFailedEvent event = mock(ApplicationFailedEvent.class);
    when(event.getException()).thenReturn(new RuntimeException("意外"));

    PrintStream originalErr = System.err;
    ByteArrayOutputStream output = new ByteArrayOutputStream();
    try {
      System.setErr(new PrintStream(output, true, StandardCharsets.UTF_8));
      assertDoesNotThrow(() -> handler.onApplicationEvent(event));
    } finally {
      System.setErr(originalErr);
    }

    String text = output.toString(StandardCharsets.UTF_8);
    assertTrue(text.contains("错误码 1 [UNKNOWN]"), text);
    assertTrue(text.contains("意外"), text);
  }

  @Test
  void printBusinessException_whenWrapped_printsOnlyReadableMessage() {
    GitfolioException business =
        new GitfolioException(ErrorCode.LLM_CONFIG_INVALID, "请设置 GITFOLIO_LLM_BASE_URL");
    RuntimeException wrapper = new RuntimeException("Application run failed", business);

    PrintStream originalErr = System.err;
    ByteArrayOutputStream output = new ByteArrayOutputStream();
    try {
      System.setErr(new PrintStream(output, true, StandardCharsets.UTF_8));
      handler.printBusinessException(wrapper);
    } finally {
      System.setErr(originalErr);
    }

    String text = output.toString(StandardCharsets.UTF_8);
    assertTrue(text.contains("错误码 2 [LLM_CONFIG_INVALID]"), text);
    assertTrue(text.contains("GITFOLIO_LLM_BASE_URL"), text);
    assertFalse(text.contains("Application run failed"), text);
    assertFalse(text.contains("at "), "预期业务异常不应打印堆栈");
  }
}
