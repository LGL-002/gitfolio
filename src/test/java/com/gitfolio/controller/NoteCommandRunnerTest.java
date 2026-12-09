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
import java.util.List;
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

  @Test
  void run_listDefaultsToActiveAndAcceptsStatus() {
    when(service.list(any())).thenReturn(List.of());
    assertDoesNotThrow(() -> runner.run("note", "--list"));
    verify(service).list(null);

    assertDoesNotThrow(() -> runner.run("note", "--list", "--status", "archived"));
    verify(service).list("archived");
  }

  @Test
  void run_editForwardsIdContentAndSource() {
    assertDoesNotThrow(
        () -> runner.run("note", "--edit", "5", "--content", "新内容", "--source", "study"));
    verify(service).edit(5L, "新内容", "study");
  }

  @Test
  void run_changeStatusCommandsForwardConstant() {
    assertDoesNotThrow(() -> runner.run("note", "--archive", "6"));
    verify(service).changeStatus(6L, ManualNoteService.STATUS_ARCHIVED);
    assertDoesNotThrow(() -> runner.run("note", "--exclude", "7"));
    verify(service).changeStatus(7L, ManualNoteService.STATUS_EXCLUDED);
    assertDoesNotThrow(() -> runner.run("note", "--restore", "8"));
    verify(service).changeStatus(8L, ManualNoteService.STATUS_ACTIVE);
  }

  @Test
  void run_deleteForwardsId() {
    assertDoesNotThrow(() -> runner.run("note", "--delete", "9"));
    verify(service).delete(9L);
  }

  @Test
  void run_rejectsInvalidManageArguments() {
    assertThrows(GitfolioException.class, () -> runner.run("note", "--archive"));
    assertThrows(GitfolioException.class, () -> runner.run("note", "--archive", "abc"));
    assertThrows(GitfolioException.class, () -> runner.run("note", "--edit", "1"));
    assertThrows(GitfolioException.class, () -> runner.run("note", "--list", "--status"));
    verifyNoInteractions(service);
  }
}
