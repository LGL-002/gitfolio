package com.gitfolio.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.gitfolio.exception.ErrorCode;
import com.gitfolio.exception.GitfolioException;
import com.gitfolio.model.CaptureRecord;
import com.gitfolio.model.llm.SummaryResult;
import com.gitfolio.repository.CaptureRecordMapper;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CaptureSummaryServiceTest {

  @Mock private CaptureRecordMapper captureRecordMapper;
  @Mock private LlmSummaryService llmSummaryService;
  @InjectMocks private CaptureSummaryService service;

  @Test
  void summarizeLatest_whenRecordExists_normalizesPathAndDelegates() {
    String normalized = Path.of("repo").toAbsolutePath().normalize().toString();
    CaptureRecord record = new CaptureRecord();
    SummaryResult expected = new SummaryResult("提交总结", "内容", true);
    when(captureRecordMapper.findLatest(normalized)).thenReturn(record);
    when(llmSummaryService.summarizeCapture(record)).thenReturn(expected);

    assertSame(expected, service.summarizeLatest("repo"));
    verify(llmSummaryService).summarizeCapture(record);
  }

  @Test
  void summarizeLatest_whenNoRecord_throwsInvalidArgumentWithoutCallingLlm() {
    String normalized = Path.of("repo").toAbsolutePath().normalize().toString();
    when(captureRecordMapper.findLatest(normalized)).thenReturn(null);

    GitfolioException ex =
        assertThrows(GitfolioException.class, () -> service.summarizeLatest("repo"));

    assertEquals(ErrorCode.INVALID_ARGUMENT, ex.getErrorCode());
    assertTrue(ex.getMessage().contains("capture --repo"), ex.getMessage());
    verifyNoInteractions(llmSummaryService);
  }

  @Test
  void summarizeLatest_whenPathBlank_throwsBeforeQuery() {
    assertThrows(GitfolioException.class, () -> service.summarizeLatest(" "));
    verifyNoInteractions(captureRecordMapper, llmSummaryService);
  }

  @Test
  void summarizeLatest_whenPathInvalid_throwsBeforeQuery() {
    GitfolioException ex =
        assertThrows(GitfolioException.class, () -> service.summarizeLatest("\u0000"));
    assertEquals(ErrorCode.INVALID_ARGUMENT, ex.getErrorCode());
    verifyNoInteractions(captureRecordMapper, llmSummaryService);
  }
}
