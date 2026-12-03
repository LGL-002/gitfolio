package com.gitfolio.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.gitfolio.exception.ErrorCode;
import com.gitfolio.exception.GitfolioException;
import com.gitfolio.model.CaptureRecord;
import com.gitfolio.service.GitCaptureService;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** CLI 入口测试：只验证参数解析、Service 委托与输出，不依赖真实 Git 仓库或 SQLite。 */
@ExtendWith(MockitoExtension.class)
class CaptureCommandRunnerTest {

  @Mock private GitCaptureService gitCaptureService;

  private CaptureCommandRunner runner;
  private PrintStream originalOut;
  private ByteArrayOutputStream output;

  @BeforeEach
  void setUp() {
    runner = new CaptureCommandRunner(gitCaptureService);
    originalOut = System.out;
    output = new ByteArrayOutputStream();
    System.setOut(new PrintStream(output, true, StandardCharsets.UTF_8));
  }

  @AfterEach
  void tearDown() {
    System.setOut(originalOut);
  }

  @Test
  void run_whenNoArgs_doesNothing() {
    runner.run();

    verifyNoInteractions(gitCaptureService);
    assertEquals("", stdout());
  }

  @Test
  void run_whenOtherCommand_doesNothing() {
    runner.run("unknown", "--repo", "somewhere");

    verifyNoInteractions(gitCaptureService);
    assertEquals("", stdout());
  }

  @Test
  void run_whenRepoOptionMissing_throwsInvalidArgument() {
    GitfolioException ex = assertThrows(GitfolioException.class, () -> runner.run("capture"));

    assertEquals(ErrorCode.INVALID_ARGUMENT, ex.getErrorCode());
    assertEquals(2, ex.getExitCode());
    assertTrue(ex.getMessage().contains("--repo"));
    verifyNoInteractions(gitCaptureService);
    assertEquals("", stdout(), "错误应交给全局异常出口，Runner 不自行打印");
  }

  @Test
  void run_whenRepoValueMissing_throwsInvalidArgument() {
    GitfolioException ex =
        assertThrows(GitfolioException.class, () -> runner.run("capture", "--repo"));

    assertEquals(ErrorCode.INVALID_ARGUMENT, ex.getErrorCode());
    verifyNoInteractions(gitCaptureService);
  }

  @Test
  void run_whenRepoValueBlank_throwsInvalidArgument() {
    GitfolioException ex =
        assertThrows(GitfolioException.class, () -> runner.run("capture", "--repo", "  "));

    assertEquals(ErrorCode.INVALID_ARGUMENT, ex.getErrorCode());
    verifyNoInteractions(gitCaptureService);
  }

  @Test
  void run_whenRecordsCaptured_delegatesAndPrintsSummary() {
    CaptureRecord first = record("1234567890abcdef", "feat: 第一行\n\n正文", 2, 10, 3);
    CaptureRecord second = record("abcdef1234567890", "fix: 第二行", 1, 4, 1);
    when(gitCaptureService.capture("repo-path")).thenReturn(List.of(first, second));

    runner.run("capture", "--repo", "repo-path");

    verify(gitCaptureService).capture("repo-path");
    String text = stdout();
    assertTrue(text.contains("采集完成：2 个提交，+14 / -4 行"), text);
    assertTrue(text.contains("1234567  feat: 第一行  (2 文件, +10/-3)"), text);
    assertTrue(text.contains("abcdef1  fix: 第二行  (1 文件, +4/-1)"), text);
    assertFalse(text.contains("正文"), "提交信息只展示首行");
  }

  @Test
  void run_whenNoNewCommits_printsSkipMessage() {
    when(gitCaptureService.capture("repo-path")).thenReturn(List.of());

    runner.run("capture", "--repo", "repo-path");

    assertEquals("[gitfolio] 无新增提交，跳过。" + System.lineSeparator(), stdout());
  }

  @Test
  void run_whenCaptureFails_propagatesMappedException() {
    GitfolioException failure = new GitfolioException(ErrorCode.GIT_CAPTURE_FAILED, "不是 Git 仓库");
    when(gitCaptureService.capture("plain-dir")).thenThrow(failure);

    GitfolioException ex =
        assertThrows(GitfolioException.class, () -> runner.run("capture", "--repo", "plain-dir"));

    assertSame(failure, ex, "Runner 不应改写或吞掉 Service 异常");
    assertEquals(3, ex.getExitCode());
    assertEquals("", stdout());
  }

  private static CaptureRecord record(
      String hash, String message, int filesChanged, int insertions, int deletions) {
    CaptureRecord record = new CaptureRecord();
    record.setCommitHash(hash);
    record.setMessage(message);
    record.setFilesChanged(filesChanged);
    record.setInsertions(insertions);
    record.setDeletions(deletions);
    return record;
  }

  private String stdout() {
    return output.toString(StandardCharsets.UTF_8);
  }
}
