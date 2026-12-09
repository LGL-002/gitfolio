package com.gitfolio;

import static org.junit.jupiter.api.Assertions.*;

import com.gitfolio.model.CaptureRecord;
import com.gitfolio.model.ManualNote;
import com.gitfolio.repository.CaptureRecordMapper;
import com.gitfolio.repository.ManualNoteMapper;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.CleanupMode;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * 集成测试：用临时 SQLite 文件真正启动 Spring 上下文，验证 1. DataSourceConfig 能建父目录并连上 SQLite； 2. schema.sql 在启动时成功建表；
 * 3. Mapper 的参数化查询（#{...}）在真实 SQLite 上可执行。
 *
 * <p>为什么单独做集成测试：单元测试 mock 了 Mapper，覆盖不到建表脚本与 SQL 方言兼容性 ——而 MyBatis-Plus 分页在 SQLite 上的 count
 * 问题（AGENTS.md 第 3 节）只有真库才能验证。
 */
@SpringBootTest
class SchemaIntegrationTest {

  // cleanup=NEVER：Windows 下 SQLite 连接关闭后文件句柄可能仍被短暂占用，
  // JUnit 自动删除临时目录会报 "另一个程序正在使用此文件"。残留目录在系统 temp，不影响项目。
  // @DynamicPropertySource 是静态回调，只能用静态字段。
  @TempDir(cleanup = CleanupMode.NEVER)
  static Path tempDir;

  @DynamicPropertySource
  static void datasourceProperties(DynamicPropertyRegistry registry) {
    String dbUrl =
        "jdbc:sqlite:" + tempDir.resolve("nested/gitfolio-test.db").toString().replace('\\', '/');
    registry.add("spring.datasource.url", () -> dbUrl);
    registry.add("gitfolio.knowledge-dir", () -> tempDir.resolve("kb").toString());
  }

  @Autowired private CaptureRecordMapper captureRecordMapper;

  @Autowired private ManualNoteMapper manualNoteMapper;

  @Test
  void schemaIsCreatedAndParameterizedQueriesWork() {
    // schema.sql 已由 spring.sql.init 在启动时执行；能插入说明表存在。
    CaptureRecord record = new CaptureRecord();
    record.setRepoPath("/fake/repo");
    record.setCommitHash("abc123");
    record.setAuthor("tester");
    record.setMessage("test");
    record.setFilesChanged(1);
    record.setInsertions(2);
    record.setDeletions(0);
    record.setCapturedAt("2026-12-01T00:00:00");
    assertEquals(1, captureRecordMapper.insert(record), "应能写入 capture_record 表");

    // 参数化查询 #{repoPath}：验证 Mapper 自定义 SQL 在真实 SQLite 上可执行。
    List<String> hashes = captureRecordMapper.findCapturedHashes("/fake/repo");
    assertTrue(hashes.contains("abc123"));

    // 查询一个不存在的仓库，应返回空列表（参数化不拼错 SQL）。
    assertTrue(captureRecordMapper.findCapturedHashes("/no/such/repo").isEmpty());

    // manual_note 表同样由 schema.sql 创建。
    ManualNote note = new ManualNote();
    note.setContent("hello");
    note.setSource("test");
    note.setCreatedAt("2026-12-01T00:00:00");
    assertEquals(1, manualNoteMapper.insert(note), "应能写入 manual_note 表");

    // ADR-0012：新库直接带 status/updated_at 列，默认值 active；周报查询只返回 active。
    ManualNote stored = manualNoteMapper.selectById(note.getId());
    assertEquals("active", stored.getStatus(), "新建笔记默认 active");
    assertNull(stored.getUpdatedAt());
    assertTrue(
        manualNoteMapper.findActiveSince("2026-12-01T00:00:00", "active").stream()
            .anyMatch(n -> "hello".equals(n.getContent())));
    assertTrue(
        manualNoteMapper.findActiveSince("2026-12-01T00:00:00", "archived").isEmpty(),
        "active-only 查询应过滤掉其他状态");
  }
}
