package com.gitfolio.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.gitfolio.exception.ErrorCode;
import com.gitfolio.exception.GitfolioException;
import com.gitfolio.model.llm.SummaryResult;
import com.gitfolio.service.CaptureSummaryService;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SummarizeCommandRunnerTest {

  @Mock private CaptureSummaryService captureSummaryService;

  private SummarizeCommandRunner runner;
  private PrintStream originalOut;
  private ByteArrayOutputStream output;

  @BeforeEach
  void setUp() {
    runner = new SummarizeCommandRunner(captureSummaryService);
    originalOut = System.out;
    output = new ByteArrayOutputStream();
    System.setOut(new PrintStream(output, true, StandardCharsets.UTF_8));
  }

  @AfterEach
  void tearDown() {
    System.setOut(originalOut);
  }

  @Test
  void run_whenNoArgsOrOtherCommand_doesNothing() {
    runner.run();
    runner.run("capture", "--repo", "repo");

    verifyNoInteractions(captureSummaryService);
    assertEquals("", stdout());
  }

  @Test
  void run_whenRepoMissing_throwsInvalidArgument() {
    assertInvalid("summarize", "--latest", "--repo");
    verifyNoInteractions(captureSummaryService);
    assertEquals("", stdout());
  }

  @Test
  void run_whenRepoBlank_throwsInvalidArgument() {
    assertInvalid("summarize", "--repo", " ", "--latest");
    verifyNoInteractions(captureSummaryService);
  }

  @Test
  void run_whenRepoValueIsAnotherOption_throwsInvalidArgument() {
    assertInvalid("summarize", "--repo", "--latest");
    verifyNoInteractions(captureSummaryService);
  }

  @Test
  void run_whenLatestMissing_throwsInvalidArgument() {
    assertInvalid("summarize", "--repo", "repo");
    verifyNoInteractions(captureSummaryService);
  }

  @Test
  void run_whenUnsupportedOption_throwsInvalidArgument() {
    assertInvalid("summarize", "--repo", "repo", "--latest", "--all");
    verifyNoInteractions(captureSummaryService);
  }

  @Test
  void run_whenSummarySaved_delegatesAndPrintsContent() {
    when(captureSummaryService.summarizeLatest("repo"))
        .thenReturn(new SummaryResult("提交总结 abcdef1", "## 摘要\n完成总结。", true));

    runner.run("summarize", "--repo", "repo", "--latest");

    verify(captureSummaryService).summarizeLatest("repo");
    String text = stdout();
    assertTrue(text.contains("总结主题：提交总结 abcdef1"), text);
    assertTrue(text.contains("## 摘要"), text);
    assertTrue(text.contains("已写入 Markdown 知识库"), text);
  }

  @Test
  void run_whenDuplicate_printsSkipMessage() {
    when(captureSummaryService.summarizeLatest("repo"))
        .thenReturn(new SummaryResult("提交总结 abcdef1", "重复内容", false));

    runner.run("summarize", "--latest", "--repo", "repo");

    assertTrue(stdout().contains("内容指纹重复"), stdout());
  }

  @Test
  void run_whenServiceFails_propagatesMappedException() {
    GitfolioException failure = new GitfolioException(ErrorCode.LLM_REQUEST_FAILED, "请求失败");
    when(captureSummaryService.summarizeLatest("repo")).thenThrow(failure);

    GitfolioException ex =
        assertThrows(
            GitfolioException.class, () -> runner.run("summarize", "--repo", "repo", "--latest"));

    assertSame(failure, ex);
    assertEquals(6, ex.getExitCode());
    assertEquals("", stdout());
  }

  private void assertInvalid(String... args) {
    GitfolioException ex = assertThrows(GitfolioException.class, () -> runner.run(args));
    assertEquals(ErrorCode.INVALID_ARGUMENT, ex.getErrorCode());
    assertEquals(2, ex.getExitCode());
    assertTrue(ex.getMessage().contains("summarize --repo"), ex.getMessage());
  }

  private String stdout() {
    return output.toString(StandardCharsets.UTF_8);
  }
}
