package com.gitfolio;

import static org.junit.jupiter.api.Assertions.*;

import com.gitfolio.model.ManualNote;
import com.gitfolio.repository.ManualNoteMapper;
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
 * 旧库迁移集成测试（ADR-0012 D6）：用一个"启动时就存在、只有 4 列"的 manual_note 表启动 Spring， 验证 NoteSchemaMigrationRunner
 * 幂等补列、保留旧数据、建索引。
 *
 * <p>为什么必须单独建类：其他集成测试的库由 schema.sql 从零建（新库结构），覆盖不到"旧表已存在"这条路径。 曾因 schema.sql 在旧库建 status
 * 索引导致启动失败，正是本类要固化的回归。
 */
@SpringBootTest
class NoteSchemaMigrationIntegrationTest {

  private static Path tempDir;
  private static String dbUrl;

  static {
    // 不能在静态块里用 @TempDir（JUnit 注入晚于静态初始化），自己建系统临时目录。
    // @DynamicPropertySource 之前先造旧库：4 列、无 status/updated_at、无索引。
    try {
      tempDir = Files.createTempDirectory("gitfolio-migrate-" + UUID.randomUUID());
    } catch (java.io.IOException e) {
      throw new IllegalStateException("创建临时目录失败", e);
    }
    Path db = tempDir.resolve("legacy/gitfolio.db");
    db.getParent().toFile().mkdirs();
    dbUrl = "jdbc:sqlite:" + db.toString().replace('\\', '/');
    try (Connection connection = DriverManager.getConnection(dbUrl);
        Statement statement = connection.createStatement()) {
      statement.execute(
          "CREATE TABLE manual_note (id INTEGER PRIMARY KEY AUTOINCREMENT, "
              + "content TEXT NOT NULL, source TEXT, created_at TEXT NOT NULL)");
      statement.execute(
          "INSERT INTO manual_note (content, source, created_at) "
              + "VALUES ('旧库历史笔记', 'legacy', '2026-12-01T10:00:00')");
    } catch (SQLException e) {
      throw new IllegalStateException("构造旧库失败", e);
    }
  }

  @DynamicPropertySource
  static void datasourceProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", () -> dbUrl);
    registry.add("gitfolio.knowledge-dir", () -> tempDir.resolve("kb").toString());
  }

  @Autowired private ManualNoteMapper manualNoteMapper;

  @Test
  void legacyDatabaseIsMigratedAndDataPreserved() throws SQLException {
    Set<String> columns = new HashSet<>();
    try (Connection connection = DriverManager.getConnection(dbUrl);
        Statement statement = connection.createStatement();
        ResultSet rs = statement.executeQuery("PRAGMA table_info(manual_note)")) {
      while (rs.next()) {
        columns.add(rs.getString("name"));
      }
    }
    assertTrue(columns.contains("status"), "应补 status 列");
    assertTrue(columns.contains("updated_at"), "应补 updated_at 列");

    ManualNote legacy = manualNoteMapper.selectById(1L);
    assertNotNull(legacy, "旧数据不得丢失");
    assertEquals("旧库历史笔记", legacy.getContent());
    assertEquals("active", legacy.getStatus(), "旧记录默认 active");

    assertTrue(
        manualNoteMapper.findActiveSince("2026-12-01T00:00:00", "active").stream()
            .anyMatch(note -> "旧库历史笔记".equals(note.getContent())));

    try (Connection connection = DriverManager.getConnection(dbUrl);
        Statement statement = connection.createStatement();
        ResultSet rs = statement.executeQuery("PRAGMA index_list(manual_note)")) {
      boolean indexExists = false;
      while (rs.next()) {
        if ("idx_manual_note_status_created".equals(rs.getString("name"))) {
          indexExists = true;
        }
      }
      assertTrue(indexExists, "复合索引应建好");
    }
  }
}
