package com.gitfolio;

import static org.junit.jupiter.api.Assertions.*;

import com.gitfolio.controller.CaptureCommandRunner;
import com.gitfolio.model.CaptureRecord;
import com.gitfolio.repository.CaptureRecordMapper;
import com.gitfolio.service.CaptureGovernanceService;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.CleanupMode;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** 验证 capture 治理命令经真实 Spring 容器与 SQLite 持久化，不依赖 LLM 与 Git 仓库。 */
@SpringBootTest
class CaptureCommandIntegrationTest {

  @TempDir(cleanup = CleanupMode.NEVER)
  static Path tempDir;

  @DynamicPropertySource
  static void databaseProperties(DynamicPropertyRegistry registry) {
    registry.add(
        "spring.datasource.url",
        () ->
            "jdbc:sqlite:"
                + tempDir.resolve("capture-manage/gitfolio.db").toString().replace('\\', '/'));
    registry.add("gitfolio.knowledge-dir", () -> tempDir.resolve("knowledge").toString());
  }

  @Autowired private CaptureCommandRunner runner;
  @Autowired private CaptureGovernanceService service;
  @Autowired private CaptureRecordMapper mapper;

  /** 测试共享同一上下文与 SQLite 库，每个用例前清空，避免计数断言互相污染。 */
  @BeforeEach
  void reset() {
    mapper.delete(null);
  }

  @Test
  void captureManageCommandsPersistStatusIntoRealSqlite() {
    Long id = insert("feat: 误提交");

    assertDoesNotThrow(() -> runner.run("capture", "--exclude", id.toString()));
    CaptureRecord stored = mapper.selectById(id);
    assertEquals(CaptureGovernanceService.STATUS_EXCLUDED, stored.getStatus());
    assertNotNull(stored.getUpdatedAt(), "状态变更应写入 updated_at 供审计");

    // 排除后不再进入周报的 active 查询，但记录仍在库中可恢复。
    assertTrue(
        mapper.findSinceActive("legacy-repo", "2000-01-01T00:00:00", "active").stream()
            .noneMatch(record -> id.equals(record.getId())));
    assertNotNull(mapper.selectById(id), "排除不等于删除");

    assertDoesNotThrow(() -> runner.run("capture", "--restore", id.toString()));
    assertEquals(CaptureGovernanceService.STATUS_ACTIVE, mapper.selectById(id).getStatus());
  }

  @Test
  void captureListShowsAllStatuses() {
    Long activeId = insert("feat: 正常提交");
    Long excludedId = insert("feat: 排除提交");
    CaptureRecord excluded = mapper.selectById(excludedId);
    excluded.setStatus(CaptureGovernanceService.STATUS_EXCLUDED);
    mapper.updateById(excluded);

    assertEquals(2, service.list("all").size());
    assertTrue(
        service.list("excluded").stream().anyMatch(record -> excludedId.equals(record.getId())));
    assertTrue(service.list("active").stream().anyMatch(record -> activeId.equals(record.getId())));
  }

  private Long insert(String message) {
    CaptureRecord record = new CaptureRecord();
    record.setRepoPath("legacy-repo");
    record.setCommitHash("hash-" + System.nanoTime());
    record.setAuthor("tester");
    record.setMessage(message);
    record.setFilesChanged(1);
    record.setInsertions(1);
    record.setDeletions(0);
    record.setCapturedAt(LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
    record.setStatus(CaptureGovernanceService.STATUS_ACTIVE);
    mapper.insert(record);
    return record.getId();
  }
}
