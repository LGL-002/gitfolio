package com.gitfolio.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.gitfolio.exception.ErrorCode;
import com.gitfolio.exception.GitfolioException;
import com.gitfolio.model.llm.SummaryResult;
import com.gitfolio.service.WeeklyReviewService;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class WeeklyCommandRunnerTest {

  @Mock private WeeklyReviewService weeklyReviewService;
  private WeeklyCommandRunner runner;
  private PrintStream originalOut;
  private ByteArrayOutputStream output;

  @BeforeEach
  void setUp() {
    runner = new WeeklyCommandRunner(weeklyReviewService);
    originalOut = System.out;
    output = new ByteArrayOutputStream();
    System.setOut(new PrintStream(output, true, StandardCharsets.UTF_8));
  }

  @AfterEach
  void tearDown() {
    System.setOut(originalOut);
  }

  @Test
  void run_whenOtherCommand_doesNothing() {
    runner.run("summarize", "--repo", "repo");
    verifyNoInteractions(weeklyReviewService);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "weekly",
        "weekly --latest",
        "weekly --repo",
        "weekly --repo --days 7",
        "weekly --repo repo --days",
        "weekly --repo repo --days abc",
        "weekly --repo repo --days 0",
        "weekly --repo repo --days 366",
        "weekly --repo repo --repo other",
        "weekly --repo repo --days 7 --days 8"
      })
  void run_whenArgumentsInvalid_throwsInvalidArgument(String commandLine) {
    assertInvalid(commandLine.split(" "));
    verifyNoInteractions(weeklyReviewService);
    assertEquals("", stdout());
  }

  @Test
  void run_whenValid_usesDefaultSevenDaysAndPrintsResult() {
    when(weeklyReviewService.generate("repo", 7))
        .thenReturn(new SummaryResult("weekly-2026-12-03", "## 本周摘要\n完成。", true));

    runner.run("weekly", "--repo", "repo");

    String text = stdout();
    assertTrue(text.contains("最近 7 天"), text);
    assertTrue(text.contains("## 本周摘要"), text);
    assertTrue(text.contains("周报已写入知识库"), text);
  }

  @Test
  void run_whenDuplicate_printsSkipMessage() {
    when(weeklyReviewService.generate("repo", 14))
        .thenReturn(new SummaryResult("weekly-2026-12-03", "重复内容", false));

    runner.run("weekly", "--days", "14", "--repo", "repo");

    assertTrue(stdout().contains("内容指纹重复"), stdout());
  }

  @Test
  void run_whenServiceFails_propagatesMappedException() {
    GitfolioException failure = new GitfolioException(ErrorCode.LLM_REQUEST_FAILED, "请求失败");
    when(weeklyReviewService.generate("repo", 7)).thenThrow(failure);

    assertSame(
        failure,
        assertThrows(GitfolioException.class, () -> runner.run("weekly", "--repo", "repo")));
    assertEquals(6, failure.getExitCode());
    assertEquals("", stdout());
  }

  private void assertInvalid(String... args) {
    GitfolioException ex = assertThrows(GitfolioException.class, () -> runner.run(args));
    assertEquals(ErrorCode.INVALID_ARGUMENT, ex.getErrorCode());
    assertEquals(2, ex.getExitCode());
  }

  private String stdout() {
    return output.toString(StandardCharsets.UTF_8);
  }
}
