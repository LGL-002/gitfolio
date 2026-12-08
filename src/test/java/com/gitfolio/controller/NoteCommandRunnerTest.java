package com.gitfolio.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

import com.gitfolio.exception.ErrorCode;
import com.gitfolio.exception.GitfolioException;
import com.gitfolio.service.ManualNoteService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class NoteCommandRunnerTest {

  private final ManualNoteService service = mock(ManualNoteService.class);
  private final NoteCommandRunner runner = new NoteCommandRunner(service);

  @TempDir Path tempDir;

  @Test
  void run_ignoresOtherCommands() {
    runner.run("capture", "--repo", ".");
    verifyNoInteractions(service);
  }

  @Test
  void run_acceptsContentWithDefaultSource() {
    when(service.add("学习 PostGIS", "cli")).thenReturn(7L);
    assertDoesNotThrow(() -> runner.run("note", "--content", "学习 PostGIS"));
    verify(service).add("学习 PostGIS", "cli");
  }

  @Test
  void run_readsUtf8File() throws IOException {
    Path file = tempDir.resolve("笔记.md");
    Files.writeString(file, "# 空间索引\nR-tree", StandardCharsets.UTF_8);
    when(service.add(anyString(), anyString())).thenReturn(8L);
    runner.run("note", "--file", file.toString(), "--source", "study");
    verify(service).add("# 空间索引\nR-tree", "study");
  }

  @Test
  void run_rejectsMissingInput() {
    GitfolioException error = assertThrows(GitfolioException.class, () -> runner.run("note"));
    assertEquals(ErrorCode.INVALID_ARGUMENT, error.getErrorCode());
    verifyNoInteractions(service);
  }

  @Test
  void run_rejectsMutuallyExclusiveInputs() {
    assertThrows(
        GitfolioException.class, () -> runner.run("note", "--content", "a", "--file", "b"));
    verifyNoInteractions(service);
  }

  @Test
  void run_rejectsMissingValueAndUnknownOption() {
    assertThrows(GitfolioException.class, () -> runner.run("note", "--content"));
    assertThrows(GitfolioException.class, () -> runner.run("note", "--content", "a", "--bad", "b"));
    verifyNoInteractions(service);
  }

  @Test
  void run_rejectsDuplicateSource() {
    assertThrows(
        GitfolioException.class,
        () -> runner.run("note", "--content", "a", "--source", "x", "--source", "y"));
    verifyNoInteractions(service);
  }

  @Test
  void run_wrapsUnreadableFileAndPropagatesServiceErrors() {
    GitfolioException readError =
        assertThrows(
            GitfolioException.class,
            () -> runner.run("note", "--file", tempDir.resolve("missing.md").toString()));
    assertEquals(ErrorCode.INVALID_ARGUMENT, readError.getErrorCode());

    GitfolioException serviceError = new GitfolioException(ErrorCode.INVALID_ARGUMENT, "内容超长");
    when(service.add(anyString(), anyString())).thenThrow(serviceError);
    assertSame(
        serviceError,
        assertThrows(GitfolioException.class, () -> runner.run("note", "--content", "a")));
  }
}
