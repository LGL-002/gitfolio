package com.gitfolio.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gitfolio.exception.ErrorCode;
import com.gitfolio.exception.GitfolioException;
import com.gitfolio.model.CaptureRecord;
import com.gitfolio.repository.CaptureRecordMapper;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** 提交治理 Service 单测：状态常量、ID 校验、状态更新与 updated_at（ADR-0014）。 */
class CaptureGovernanceServiceTest {

  private final CaptureRecordMapper mapper = mock(CaptureRecordMapper.class);
  private final CaptureGovernanceService service = new CaptureGovernanceService(mapper);

  @Test
  void list_defaultsToActiveAndUsesParameterizedQuery() {
    when(mapper.selectList(any(QueryWrapper.class))).thenReturn(List.of());

    assertTrue(service.list(null).isEmpty());

    @SuppressWarnings("unchecked")
    ArgumentCaptor<QueryWrapper<CaptureRecord>> captor =
        ArgumentCaptor.forClass(QueryWrapper.class);
    verify(mapper).selectList(captor.capture());
    assertTrue(captor.getValue().getSqlSegment().contains("status ="));
  }

  @Test
  void list_allSkipsFilter() {
    when(mapper.selectList(null)).thenReturn(List.of(new CaptureRecord()));

    assertEquals(1, service.list("all").size());
    verify(mapper).selectList(null);
  }

  @Test
  void list_rejectsUnknownStatus() {
    GitfolioException ex = assertThrows(GitfolioException.class, () -> service.list("archived"));
    assertEquals(ErrorCode.INVALID_ARGUMENT, ex.getErrorCode());
    verifyNoInteractions(mapper);
  }

  @Test
  void changeStatus_excludeWritesStatusAndUpdatedAt() {
    CaptureRecord record = new CaptureRecord();
    record.setId(1L);
    record.setStatus(CaptureGovernanceService.STATUS_ACTIVE);
    when(mapper.selectById(1L)).thenReturn(record);

    service.changeStatus(1L, CaptureGovernanceService.STATUS_EXCLUDED);

    assertEquals(CaptureGovernanceService.STATUS_EXCLUDED, record.getStatus());
    assertNotNull(record.getUpdatedAt(), "状态变更应写入 updated_at 供审计");
    verify(mapper).updateById(record);
  }

  @Test
  void changeStatus_restoreToActive() {
    CaptureRecord record = new CaptureRecord();
    record.setId(2L);
    record.setStatus(CaptureGovernanceService.STATUS_EXCLUDED);
    when(mapper.selectById(2L)).thenReturn(record);

    service.changeStatus(2L, CaptureGovernanceService.STATUS_ACTIVE);

    assertEquals(CaptureGovernanceService.STATUS_ACTIVE, record.getStatus());
  }

  @Test
  void changeStatus_rejectsAllAndUnknownTarget() {
    GitfolioException all =
        assertThrows(
            GitfolioException.class,
            () -> service.changeStatus(1L, CaptureGovernanceService.STATUS_ALL));
    assertEquals(ErrorCode.INVALID_ARGUMENT, all.getErrorCode());
    GitfolioException bad =
        assertThrows(GitfolioException.class, () -> service.changeStatus(1L, "archived"));
    assertEquals(ErrorCode.INVALID_ARGUMENT, bad.getErrorCode());
  }

  @Test
  void changeStatus_rejectsMissingRecordAndInvalidId() {
    when(mapper.selectById(99L)).thenReturn(null);
    GitfolioException missing =
        assertThrows(
            GitfolioException.class,
            () -> service.changeStatus(99L, CaptureGovernanceService.STATUS_EXCLUDED));
    assertEquals(ErrorCode.INVALID_ARGUMENT, missing.getErrorCode());
    GitfolioException zero =
        assertThrows(
            GitfolioException.class,
            () -> service.changeStatus(0L, CaptureGovernanceService.STATUS_EXCLUDED));
    assertEquals(ErrorCode.INVALID_ARGUMENT, zero.getErrorCode());
    verify(mapper, never()).updateById(any());
  }
}
