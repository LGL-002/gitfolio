package com.gitfolio.config;

import com.gitfolio.exception.ErrorCode;
import com.gitfolio.exception.GitfolioException;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashSet;
import java.util.Set;
import javax.sql.DataSource;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * 旧库轻量迁移（ADR-0014 D5）：给已存在的 capture_record 表补 status / updated_at 列与状态索引。
 *
 * <p>与 NoteSchemaMigrationRunner 同构：schema.sql 的 CREATE TABLE IF NOT EXISTS 只建新表、不改旧表；SQLite 的 ADD
 * COLUMN 不支持 IF NOT EXISTS。启动时用 PRAGMA table_info 检测缺列再补，重复启动幂等。新库由 schema.sql 建好完整结构，本类检测后跳过。
 *
 * <p>索引必须在补列之后建（本类最后一步）：若把 CREATE INDEX ... (status, captured_at) 放进 schema.sql，spring.sql.init
 * 在旧库上会因缺 status 列直接启动失败，本 runner 根本没机会执行（ADR-0012 已踩过此坑）。
 *
 * <p>@Order(0) 保证早于所有命令 runner（capture=1 / summarize=2 / weekly=3 / note=4），避免命令读到缺列的旧表。 不引入
 * Flyway/Liquibase：迁移只有一次加列，不值得新增依赖（AGENTS.md 第 5 节）。
 */
@Component
@Order(0)
public class CaptureSchemaMigrationRunner implements ApplicationRunner {

  private static final String TABLE = "capture_record";
  private static final String INDEX = "idx_capture_status_captured";
  private final DataSource dataSource;

  public CaptureSchemaMigrationRunner(DataSource dataSource) {
    this.dataSource = dataSource;
  }

  @Override
  public void run(ApplicationArguments args) {
    try (Connection connection = dataSource.getConnection()) {
      Set<String> columns = existingColumns(connection);
      if (!columns.contains("status")) {
        execute(
            connection,
            "ALTER TABLE capture_record ADD COLUMN status TEXT NOT NULL DEFAULT 'active'");
      }
      if (!columns.contains("updated_at")) {
        execute(connection, "ALTER TABLE capture_record ADD COLUMN updated_at TEXT");
      }
      execute(
          connection,
          "CREATE INDEX IF NOT EXISTS " + INDEX + " ON capture_record (status, captured_at)");
    } catch (SQLException e) {
      throw new GitfolioException(ErrorCode.DATASOURCE_CONFIG_FAILED, "采集表迁移失败", e);
    }
  }

  /** 读取现有列名；表名和索引名是代码内常量，不拼接任何用户输入，无 SQL 注入风险。 */
  private Set<String> existingColumns(Connection connection) throws SQLException {
    Set<String> columns = new HashSet<>();
    try (Statement statement = connection.createStatement();
        ResultSet rs = statement.executeQuery("PRAGMA table_info(" + TABLE + ")")) {
      while (rs.next()) {
        columns.add(rs.getString("name"));
      }
    }
    return columns;
  }

  private void execute(Connection connection, String sql) throws SQLException {
    try (Statement statement = connection.createStatement()) {
      statement.execute(sql);
    }
  }
}
