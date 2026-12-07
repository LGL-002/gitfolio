package com.gitfolio.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.gitfolio.config.LlmProperties;
import com.gitfolio.exception.ErrorCode;
import com.gitfolio.exception.GitfolioException;
import com.gitfolio.model.CaptureRecord;
import com.gitfolio.model.ManualNote;
import com.gitfolio.model.llm.SummaryResult;
import com.gitfolio.repository.CaptureRecordMapper;
import com.gitfolio.repository.ManualNoteMapper;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class WeeklyReviewServiceTest {

  @Mock private CaptureRecordMapper captureRecordMapper;
  @Mock private ManualNoteMapper manualNoteMapper;
  @Mock private LlmClient llmClient;
  @Mock private KnowledgeService knowledgeService;
  @Mock private LlmProperties properties;

  private WeeklyReviewService service;

  @BeforeEach
  void setUp() {
    service =
        new WeeklyReviewService(
            captureRecordMapper, manualNoteMapper, llmClient, knowledgeService, properties);
    lenient().when(properties.getMaxInputChars()).thenReturn(12000);
  }

  @Test
  void generate_whenMultipleSources_queriesRangeAndCombinesPrompt() {
    String normalized = Path.of("repo").toAbsolutePath().normalize().toString();
    when(captureRecordMapper.findSince(eq(normalized), anyString())).thenReturn(List.of(capture()));
    when(manualNoteMapper.findSince(anyString())).thenReturn(List.of(note()));
    when(llmClient.complete(anyString(), anyString())).thenReturn("## 本周摘要\n完成周报。");
    when(knowledgeService.save(anyString(), anyString(), eq("weekly"), isNull())).thenReturn(true);

    SummaryResult result = service.generate("repo", 7);

    assertTrue(result.saved());
    ArgumentCaptor<String> since = ArgumentCaptor.forClass(String.class);
    verify(captureRecordMapper).findSince(eq(normalized), since.capture());
    verify(manualNoteMapper).findSince(since.getValue());
    ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
    verify(llmClient).complete(anyString(), prompt.capture());
    assertTrue(prompt.getValue().contains("feat: 新增功能"), prompt.getValue());
    assertTrue(prompt.getValue().contains("学习了事务"), prompt.getValue());
    assertTrue(prompt.getValue().contains("<capture_records count=\"1\">"));
    assertFalse(prompt.getValue().contains("repo"), "提示词不得包含仓库绝对路径");
    verify(knowledgeService).save(result.title(), result.content(), "weekly", null);
  }

  @Test
  void generate_whenOnlyNotesExist_stillGenerates() {
    when(captureRecordMapper.findSince(anyString(), anyString())).thenReturn(List.of());
    when(manualNoteMapper.findSince(anyString())).thenReturn(List.of(note()));
    when(llmClient.complete(anyString(), anyString())).thenReturn("周报");
    when(knowledgeService.save(anyString(), anyString(), eq("weekly"), isNull())).thenReturn(false);

    assertFalse(service.generate("repo", 1).saved());
  }

  @Test
  void generate_whenNoData_throwsWithoutCallingLlm() {
    when(captureRecordMapper.findSince(anyString(), anyString())).thenReturn(List.of());
    when(manualNoteMapper.findSince(anyString())).thenReturn(List.of());

    GitfolioException ex = assertThrows(GitfolioException.class, () -> service.generate("repo", 7));

    assertEquals(ErrorCode.INVALID_ARGUMENT, ex.getErrorCode());
    verifyNoInteractions(llmClient, knowledgeService);
  }

  @Test
  void generate_whenDaysInvalid_throwsBeforeQuery() {
    assertThrows(GitfolioException.class, () -> service.generate("repo", 0));
    assertThrows(GitfolioException.class, () -> service.generate("repo", 366));
    verifyNoInteractions(captureRecordMapper, manualNoteMapper, llmClient);
  }

  @Test
  void generate_whenInputTooLong_throwsWithoutCallingLlm() {
    when(captureRecordMapper.findSince(anyString(), anyString())).thenReturn(List.of(capture()));
    when(manualNoteMapper.findSince(anyString())).thenReturn(List.of(note()));
    when(properties.getMaxInputChars()).thenReturn(1);

    GitfolioException ex = assertThrows(GitfolioException.class, () -> service.generate("repo", 7));

    assertEquals(ErrorCode.INVALID_ARGUMENT, ex.getErrorCode());
    verifyNoInteractions(llmClient, knowledgeService);
  }

  @Test
  void generate_whenLlmFails_propagatesWithoutSaving() {
    when(captureRecordMapper.findSince(anyString(), anyString())).thenReturn(List.of(capture()));
    when(manualNoteMapper.findSince(anyString())).thenReturn(List.of());
    GitfolioException failure = new GitfolioException(ErrorCode.LLM_REQUEST_FAILED, "请求失败");
    when(llmClient.complete(anyString(), anyString())).thenThrow(failure);

    assertSame(failure, assertThrows(GitfolioException.class, () -> service.generate("repo", 7)));
    verifyNoInteractions(knowledgeService);
  }

  private CaptureRecord capture() {
    CaptureRecord record = new CaptureRecord();
    record.setCommitHash("abcdef123456");
    record.setAuthor("作者");
    record.setMessage("feat: 新增功能");
    record.setFilesChanged(2);
    record.setInsertions(20);
    record.setDeletions(3);
    return record;
  }

  private ManualNote note() {
    ManualNote note = new ManualNote();
    note.setSource("cli");
    note.setContent("学习了事务");
    return note;
  }
}
