package com.gitfolio.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.gitfolio.exception.ErrorCode;
import com.gitfolio.exception.GitfolioException;
import com.gitfolio.model.ManualNote;
import com.gitfolio.repository.ManualNoteMapper;
import org.junit.jupiter.api.Test;

/** ManualNoteService 单元测试。 */
class ManualNoteServiceTest {

  @Test
  void add_setsFieldsAndInserts() {
    ManualNoteMapper mapper = mock(ManualNoteMapper.class);
    doAnswer(
            inv -> {
              ManualNote note = inv.getArgument(0);
              assertEquals("学了空间索引", note.getContent());
              assertEquals("cli", note.getSource());
              assertNotNull(note.getCreatedAt());
              return 1;
            })
        .when(mapper)
        .insert(any(ManualNote.class));

    ManualNoteService service = new ManualNoteService(mapper);
    assertDoesNotThrow(() -> service.add("学了空间索引", "cli"));
    verify(mapper).insert(any(ManualNote.class));
  }

  @Test
  void add_trimsContentAndDefaultsBlankSource() {
    ManualNoteMapper mapper = mock(ManualNoteMapper.class);
    doAnswer(
            inv -> {
              ManualNote note = inv.getArgument(0);
              assertEquals("规范化内容", note.getContent());
              assertEquals("cli", note.getSource());
              return 1;
            })
        .when(mapper)
        .insert(any(ManualNote.class));

    new ManualNoteService(mapper).add("  规范化内容  ", "  ");
    verify(mapper).insert(any(ManualNote.class));
  }

  @Test
  void add_rejectsBlankContentWithoutWriting() {
    ManualNoteMapper mapper = mock(ManualNoteMapper.class);
    GitfolioException error =
        assertThrows(GitfolioException.class, () -> new ManualNoteService(mapper).add("  ", "cli"));
    assertEquals(ErrorCode.INVALID_ARGUMENT, error.getErrorCode());
    verifyNoInteractions(mapper);
  }

  @Test
  void add_rejectsOversizedContentWithoutWriting() {
    ManualNoteMapper mapper = mock(ManualNoteMapper.class);
    assertThrows(
        GitfolioException.class, () -> new ManualNoteService(mapper).add("x".repeat(12001), "cli"));
    verifyNoInteractions(mapper);
  }

  @Test
  void add_rejectsOversizedSourceWithoutWriting() {
    ManualNoteMapper mapper = mock(ManualNoteMapper.class);
    assertThrows(
        GitfolioException.class, () -> new ManualNoteService(mapper).add("valid", "x".repeat(101)));
    verifyNoInteractions(mapper);
  }

  @Test
  void add_setsActiveStatus() {
    ManualNoteMapper mapper = mock(ManualNoteMapper.class);
    doAnswer(
            inv -> {
              ManualNote note = inv.getArgument(0);
              assertEquals(ManualNoteService.STATUS_ACTIVE, note.getStatus());
              assertNull(note.getUpdatedAt());
              return 1;
            })
        .when(mapper)
        .insert(any(ManualNote.class));

    new ManualNoteService(mapper).add("正常笔记", "cli");
    verify(mapper).insert(any(ManualNote.class));
  }

  @Test
  void add_rejectsSensitivePatternsWithoutWritingOrEchoingSecret() {
    // ADR-0012 D4：R1~R4 命中即拒绝；错误信息只报类别，不得回显命中原文（防二次泄漏）。
    String[] secrets = {
      "-----BEGIN RSA PRIVATE KEY-----",
      "sk-" + "a".repeat(24),
      "Authorization: Bearer " + "b".repeat(24),
      "api_key: " + "c".repeat(12)
    };
    for (String secret : secrets) {
      ManualNoteMapper mapper = mock(ManualNoteMapper.class);
      GitfolioException error =
          assertThrows(
              GitfolioException.class, () -> new ManualNoteService(mapper).add(secret, "cli"));
      assertEquals(ErrorCode.INVALID_ARGUMENT, error.getErrorCode());
      assertTrue(error.getMessage().contains("敏感信息"), error.getMessage());
      assertFalse(error.getMessage().contains(secret), "错误信息不得回显敏感原文");
      verifyNoInteractions(mapper);
    }
  }

  @Test
  void add_doesNotRejectPhoneOrIdCardBecauseR5R6Disabled() {
    // 用户确认：R5 手机号 / R6 身份证不启用（误报风险高），这类内容应正常录入。
    ManualNoteMapper mapper = mock(ManualNoteMapper.class);
    assertDoesNotThrow(
        () -> new ManualNoteService(mapper).add("联系 13812345678，编号 110101199003072316", "cli"));
    verify(mapper).insert(any(ManualNote.class));
  }

  @Test
  void edit_reusesSensitiveGateWithoutWriting() {
    ManualNoteMapper mapper = mock(ManualNoteMapper.class);
    ManualNote existing = new ManualNote();
    existing.setId(1L);
    existing.setContent("旧内容");
    existing.setStatus(ManualNoteService.STATUS_ACTIVE);
    when(mapper.selectById(1L)).thenReturn(existing);

    GitfolioException error =
        assertThrows(
            GitfolioException.class,
            () -> new ManualNoteService(mapper).edit(1L, "sk-" + "a".repeat(24), "cli"));
    assertEquals(ErrorCode.INVALID_ARGUMENT, error.getErrorCode());
    verify(mapper, never()).updateById(any(ManualNote.class));
  }

  @Test
  void edit_updatesContentAndTimestamp() {
    ManualNoteMapper mapper = mock(ManualNoteMapper.class);
    ManualNote existing = new ManualNote();
    existing.setId(2L);
    existing.setContent("旧内容");
    existing.setStatus(ManualNoteService.STATUS_ACTIVE);
    when(mapper.selectById(2L)).thenReturn(existing);

    new ManualNoteService(mapper).edit(2L, "  新内容  ", "study");
    assertEquals("新内容", existing.getContent());
    assertEquals("study", existing.getSource());
    assertNotNull(existing.getUpdatedAt());
    verify(mapper).updateById(existing);
  }

  @Test
  void changeStatus_setsStatusAndTimestamp() {
    ManualNoteMapper mapper = mock(ManualNoteMapper.class);
    ManualNote existing = new ManualNote();
    existing.setId(3L);
    existing.setStatus(ManualNoteService.STATUS_ACTIVE);
    when(mapper.selectById(3L)).thenReturn(existing);

    new ManualNoteService(mapper).changeStatus(3L, ManualNoteService.STATUS_ARCHIVED);
    assertEquals(ManualNoteService.STATUS_ARCHIVED, existing.getStatus());
    assertNotNull(existing.getUpdatedAt());
    verify(mapper).updateById(existing);
  }

  @Test
  void changeStatus_rejectsUnknownStatus() {
    ManualNoteMapper mapper = mock(ManualNoteMapper.class);
    GitfolioException error =
        assertThrows(
            GitfolioException.class,
            () -> new ManualNoteService(mapper).changeStatus(1L, "dropped"));
    assertEquals(ErrorCode.INVALID_ARGUMENT, error.getErrorCode());
    verifyNoInteractions(mapper);
  }

  @Test
  void delete_removesExistingNote() {
    ManualNoteMapper mapper = mock(ManualNoteMapper.class);
    ManualNote existing = new ManualNote();
    existing.setId(4L);
    when(mapper.selectById(4L)).thenReturn(existing);

    new ManualNoteService(mapper).delete(4L);
    verify(mapper).deleteById(4L);
  }

  @Test
  void mutatingMissingNoteThrowsWithoutWrite() {
    ManualNoteMapper mapper = mock(ManualNoteMapper.class);
    assertThrows(GitfolioException.class, () -> new ManualNoteService(mapper).delete(999L));
    verify(mapper, never()).deleteById(anyLong());
  }
}
