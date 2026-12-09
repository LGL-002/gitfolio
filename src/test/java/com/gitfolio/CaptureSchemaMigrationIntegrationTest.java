package com.gitfolio;

import static org.junit.jupiter.api.Assertions.*;

import com.gitfolio.model.CaptureRecord;
import com.gitfolio.repository.CaptureRecordMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * 采集表旧库迁移集成测试（ADR-0014 D5）：用"启动时已存在、只有旧 10 列"的 capture_record 表启动 Spring， 验证
 * CaptureSchemaMigrationRunner 幂等补列、保留旧数据、建状态索引。
 *
 * <p>为什么单独建类：其他集成测试的库由 schema.sql 从零建（含新列），覆盖不到旧表路径。 若把 idx_capture_status_captured 放进
 * schema.sql，旧库启动会因缺列直接失败，本类固化该回归。
 */
@SpringBootTest
class CaptureSchemaMigrationIntegrationTest {

  private static Path tempDir;
  private static String dbUrl;

  static {
    // @TempDir 注入晚于静态初始化，故自建系统临时目录。
    try {
      tempDir = Files.createTempDirectory("gitfolio-capture-migrate-" + UUID.randomUUID());
    } catch (java.io.IOException e) {
      throw new IllegalStateException("创建临时目录失败", e);
    }
    Path db = tempDir.resolve("legacy/gitfolio.db");
    db.getParent().toFile().mkdirs();
    dbUrl = "jdbc:sqlite:" + db.toString().replace('\\', '/');
    try (Connection connection = DriverManager.getConnection(dbUrl);
        Statement statement = connection.createStatement()) {
      // 旧结构：ADR-0014 之前的 10 列，无 status / updated_at、无状态索引。
      statement.execute(
          "CREATE TABLE capture_record ("
              + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
              + "repo_path TEXT NOT NULL, commit_hash TEXT NOT NULL, parent_hash TEXT, "
              + "author TEXT, message TEXT, files_changed INTEGER NOT NULL DEFAULT 0, "
              + "insertions INTEGER NOT NULL DEFAULT 0, deletions INTEGER NOT NULL DEFAULT 0, "
              + "captured_at TEXT NOT NULL, UNIQUE (repo_path, commit_hash))");
      statement.execute(
          "INSERT INTO capture_record (repo_path, commit_hash, author, message, captured_at) "
              + "VALUES ('legacy-repo', 'abcdef1234567890', '旧作者', 'feat: 旧库提交', '2026-12-01T10:00:00')");
    } catch (SQLException e) {
      throw new IllegalStateException("构造旧库失败", e);
    }
  }

  @DynamicPropertySource
  static void datasourceProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", () -> dbUrl);
    registry.add("gitfolio.knowledge-dir", () -> tempDir.resolve("kb").toString());
  }

  @Autowired private CaptureRecordMapper captureRecordMapper;

  @Test
  void legacyDatabaseIsMigratedAndDataPreserved() throws SQLException {
    Set<String> columns = new HashSet<>();
    try (Connection connection = DriverManager.getConnection(dbUrl);
        Statement statement = connection.createStatement();
        ResultSet rs = statement.executeQuery("PRAGMA table_info(capture_record)")) {
      while (rs.next()) {
        columns.add(rs.getString("name"));
      }
    }
    assertTrue(columns.contains("status"), "应补 status 列");
    assertTrue(columns.contains("updated_at"), "应补 updated_at 列");

    CaptureRecord legacy = captureRecordMapper.selectById(1L);
    assertNotNull(legacy, "旧数据不得丢失");
    assertEquals("feat: 旧库提交", legacy.getMessage());
    assertEquals("active", legacy.getStatus(), "旧记录默认 active");

    // 新查询（带 status 条件）能在迁移后的旧库上正常执行。
    assertTrue(
        captureRecordMapper.findSinceActive("legacy-repo", "2026-12-01T00:00:00", "active").stream()
            .anyMatch(record -> "abcdef1234567890".equals(record.getCommitHash())));

    try (Connection connection = DriverManager.getConnection(dbUrl);
        Statement statement = connection.createStatement();
        ResultSet rs = statement.executeQuery("PRAGMA index_list(capture_record)")) {
      boolean indexExists = false;
      while (rs.next()) {
        if ("idx_capture_status_captured".equals(rs.getString("name"))) {
          indexExists = true;
        }
      }
      assertTrue(indexExists, "复合索引应建好");
    }
  }
}
