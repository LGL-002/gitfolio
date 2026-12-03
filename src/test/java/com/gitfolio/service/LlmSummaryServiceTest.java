package com.gitfolio.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.gitfolio.config.LlmProperties;
import com.gitfolio.exception.ErrorCode;
import com.gitfolio.exception.GitfolioException;
import com.gitfolio.model.CaptureRecord;
import com.gitfolio.model.ManualNote;
import com.gitfolio.model.llm.SummaryResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class LlmSummaryServiceTest {

  private LlmClient llmClient;
  private KnowledgeService knowledgeService;
  private LlmProperties properties;
  private LlmSummaryService service;

  @BeforeEach
  void setUp() {
    llmClient = mock(LlmClient.class);
    knowledgeService = mock(KnowledgeService.class);
    properties = new LlmProperties();
    service = new LlmSummaryService(llmClient, knowledgeService, properties);
  }

  @Test
  void summarizeCapture_buildsPromptWithoutAbsolutePath_andSaves() {
    CaptureRecord record = new CaptureRecord();
    record.setId(10L);
    record.setRepoPath("private/absolute/repo/path");
    record.setCommitHash("abcdef1234567890");
    record.setAuthor("Alice");
    record.setMessage("feat: add capture");
    record.setFilesChanged(2);
    record.setInsertions(20);
    record.setDeletions(3);
    when(llmClient.complete(anyString(), anyString())).thenReturn("总结内容");
    when(knowledgeService.save("提交总结 abcdef1", "总结内容", "capture", 10L)).thenReturn(true);

    SummaryResult result = service.summarizeCapture(record);

    assertTrue(result.saved());
    assertEquals("总结内容", result.content());
    ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
    verify(llmClient).complete(anyString(), promptCaptor.capture());
    String prompt = promptCaptor.getValue();
    assertTrue(prompt.contains("abcdef1234567890"));
    assertTrue(prompt.contains("Alice"));
    assertTrue(prompt.contains("feat: add capture"));
    assertTrue(prompt.contains("变更文件数：2"));
    assertFalse(prompt.contains("private/absolute/repo/path"));
    verify(knowledgeService).save("提交总结 abcdef1", "总结内容", "capture", 10L);
  }

  @Test
  void summarizeManualNote_buildsPrompt_andSaves() {
    ManualNote note = new ManualNote();
    note.setId(20L);
    note.setSource("cli");
    note.setContent("今天学习了 JGit diff");
    when(llmClient.complete(anyString(), anyString())).thenReturn("笔记总结");
    when(knowledgeService.save("学习笔记总结", "笔记总结", "manual", 20L)).thenReturn(true);

    SummaryResult result = service.summarizeManualNote(note);

    assertTrue(result.saved());
    ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
    verify(llmClient).complete(anyString(), promptCaptor.capture());
    assertTrue(promptCaptor.getValue().contains("今天学习了 JGit diff"));
    verify(knowledgeService).save("学习笔记总结", "笔记总结", "manual", 20L);
  }

  @Test
  void summarizeCapture_whenKnowledgeDuplicate_returnsNotSaved() {
    CaptureRecord record = new CaptureRecord();
    record.setCommitHash("abc1234");
    record.setMessage("docs: update");
    when(llmClient.complete(anyString(), anyString())).thenReturn("重复总结");
    when(knowledgeService.save(anyString(), anyString(), eq("capture"), eq(null)))
        .thenReturn(false);

    SummaryResult result = service.summarizeCapture(record);

    assertFalse(result.saved());
  }

  @Test
  void summarizeManualNote_whenContentBlank_rejectsBeforeCallingLlm() {
    ManualNote note = new ManualNote();
    note.setContent(" ");

    GitfolioException exception =
        assertThrows(GitfolioException.class, () -> service.summarizeManualNote(note));

    assertEquals(ErrorCode.INVALID_ARGUMENT, exception.getErrorCode());
    verifyNoInteractions(llmClient, knowledgeService);
  }

  @Test
  void summarizeManualNote_whenInputTooLong_rejectsBeforeCallingLlm() {
    properties.setMaxInputChars(10);
    ManualNote note = new ManualNote();
    note.setContent("这段内容超过了配置的输入长度上限");

    GitfolioException exception =
        assertThrows(GitfolioException.class, () -> service.summarizeManualNote(note));

    assertEquals(ErrorCode.INVALID_ARGUMENT, exception.getErrorCode());
    verifyNoInteractions(llmClient, knowledgeService);
  }

  @Test
  void summarizeCapture_whenLlmFails_doesNotWriteKnowledge() {
    CaptureRecord record = new CaptureRecord();
    record.setCommitHash("abc1234");
    record.setMessage("feat: test");
    when(llmClient.complete(anyString(), anyString()))
        .thenThrow(new GitfolioException(ErrorCode.LLM_REQUEST_FAILED, "network error"));

    assertThrows(GitfolioException.class, () -> service.summarizeCapture(record));

    verify(knowledgeService, never()).save(anyString(), anyString(), anyString(), any());
  }
}
