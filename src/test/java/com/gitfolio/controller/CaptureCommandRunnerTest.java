package com.gitfolio.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.gitfolio.exception.ErrorCode;
import com.gitfolio.exception.GitfolioException;
import com.gitfolio.model.CaptureRecord;
import com.gitfolio.service.CaptureGovernanceService;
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
  @Mock private CaptureGovernanceService governanceService;

  private CaptureCommandRunner runner;
  private PrintStream originalOut;
  private ByteArrayOutputStream output;

  @BeforeEach
  void setUp() {
    runner = new CaptureCommandRunner(gitCaptureService, governanceService);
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

  @Test
  void run_whenListDefault_delegatesAndPrintsRecords() {
    CaptureRecord record = record("1234567890abcdef", "feat: 提交", 1, 2, 0);
    record.setId(7L);
    record.setStatus(CaptureGovernanceService.STATUS_ACTIVE);
    when(governanceService.list(null)).thenReturn(List.of(record));

    runner.run("capture", "--list");

    verify(governanceService).list(null);
    verifyNoInteractions(gitCaptureService);
    assertTrue(stdout().contains("#7 [active] 1234567"), stdout());
  }

  @Test
  void run_whenListEmpty_printsEmptyHint() {
    when(governanceService.list("excluded")).thenReturn(List.of());

    runner.run("capture", "--list", "--status", "excluded");

    verify(governanceService).list("excluded");
    assertEquals("[gitfolio] 没有符合条件的提交记录。" + System.lineSeparator(), stdout());
  }

  @Test
  void run_whenExclude_delegatesWithExcludedStatus() {
    runner.run("capture", "--exclude", "3");

    verify(governanceService).changeStatus(3L, CaptureGovernanceService.STATUS_EXCLUDED);
    verifyNoInteractions(gitCaptureService);
    assertTrue(stdout().contains("#3 状态已更新"), stdout());
  }

  @Test
  void run_whenRestore_delegatesWithActiveStatus() {
    runner.run("capture", "--restore", "5");

    verify(governanceService).changeStatus(5L, CaptureGovernanceService.STATUS_ACTIVE);
  }

  @Test
  void run_whenManageWithBadId_throwsInvalidArgument() {
    GitfolioException ex =
        assertThrows(GitfolioException.class, () -> runner.run("capture", "--exclude", "abc"));

    assertEquals(ErrorCode.INVALID_ARGUMENT, ex.getErrorCode());
    verifyNoInteractions(gitCaptureService, governanceService);
  }

  @Test
  void run_whenManageWithDelete_throwsInvalidArgument() {
    // ADR-0014 D2：不提供 --delete，因为删除会被断点续采重新写回。
    GitfolioException ex =
        assertThrows(GitfolioException.class, () -> runner.run("capture", "--delete", "1"));

    assertEquals(ErrorCode.INVALID_ARGUMENT, ex.getErrorCode());
  }

  @Test
  void run_whenListWithShortHash_doesNotThrow() {
    // 旧库/手工导入可能有短于 7 位的哈希；展示层不能因 substring 越界崩溃（实测抓到）。
    CaptureRecord shortHashRecord = record("abc123", "feat: 短哈希", 1, 1, 0);
    shortHashRecord.setId(9L);
    shortHashRecord.setStatus(CaptureGovernanceService.STATUS_ACTIVE);
    when(governanceService.list(null)).thenReturn(List.of(shortHashRecord));

    assertDoesNotThrow(() -> runner.run("capture", "--list"));
    assertTrue(stdout().contains("[active] abc123"), stdout());
  }

  @Test
  void run_whenListWithDuplicateStatus_throwsInvalidArgument() {
    GitfolioException ex =
        assertThrows(
            GitfolioException.class,
            () -> runner.run("capture", "--list", "--status", "active", "--status", "all"));

    assertEquals(ErrorCode.INVALID_ARGUMENT, ex.getErrorCode());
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
