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
 * 旧库轻量迁移（ADR-0012 D6）：给已存在的 manual_note 表补 status / updated_at 列与索引。
 *
 * <p>为什么需要它：schema.sql 用 CREATE TABLE IF NOT EXISTS，只建表、不改已存在的表；SQLite 的 ADD COLUMN 又不支持 IF NOT
 * EXISTS。因此启动时用 PRAGMA table_info 检测缺列再补，重复启动幂等。新库由 schema.sql 直接建好完整结构，本类检测后跳过。
 *
 * <p>为什么放在 config 层：它属于基础设施的启动准备，不是业务逻辑（AGENTS.md 第 2 节）。用 @Order(0) 保证早于所有命令 runner（capture=1 /
 * summarize=2 / weekly=3 / note=4），避免命令读到缺列的旧表。
 *
 * <p>不引入 Flyway/Liquibase：本项目的迁移只有一次加列，不值得新增依赖（AGENTS.md 第 5 节）。
 */
@Component
@Order(0)
public class NoteSchemaMigrationRunner implements ApplicationRunner {

  private static final String TABLE = "manual_note";
  private static final String INDEX = "idx_manual_note_status_created";
  private final DataSource dataSource;

  public NoteSchemaMigrationRunner(DataSource dataSource) {
    this.dataSource = dataSource;
  }

  @Override
  public void run(ApplicationArguments args) {
    try (Connection connection = dataSource.getConnection()) {
      Set<String> columns = existingColumns(connection);
      if (!columns.contains("status")) {
        execute(
            connection, "ALTER TABLE manual_note ADD COLUMN status TEXT NOT NULL DEFAULT 'active'");
      }
      if (!columns.contains("updated_at")) {
        execute(connection, "ALTER TABLE manual_note ADD COLUMN updated_at TEXT");
      }
      execute(
          connection,
          "CREATE INDEX IF NOT EXISTS " + INDEX + " ON manual_note (status, created_at)");
    } catch (SQLException e) {
      throw new GitfolioException(ErrorCode.DATASOURCE_CONFIG_FAILED, "笔记表迁移失败", e);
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
