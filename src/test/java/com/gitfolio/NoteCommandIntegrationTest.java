package com.gitfolio;

import static org.junit.jupiter.api.Assertions.*;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gitfolio.controller.NoteCommandRunner;
import com.gitfolio.model.ManualNote;
import com.gitfolio.repository.ManualNoteMapper;
import com.gitfolio.service.ManualNoteService;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.CleanupMode;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** 验证 note CLI 经真实 Spring 容器和 SQLite 持久化，不依赖 LLM。 */
@SpringBootTest
class NoteCommandIntegrationTest {

  @TempDir(cleanup = CleanupMode.NEVER)
  static Path tempDir;

  @DynamicPropertySource
  static void databaseProperties(DynamicPropertyRegistry registry) {
    registry.add(
        "spring.datasource.url",
        () -> "jdbc:sqlite:" + tempDir.resolve("note/gitfolio.db").toString().replace('\\', '/'));
    registry.add("gitfolio.knowledge-dir", () -> tempDir.resolve("knowledge").toString());
  }

  @Autowired private NoteCommandRunner runner;
  @Autowired private ManualNoteService service;
  @Autowired private ManualNoteMapper mapper;

  @Test
  void noteCommandPersistsIntoRealSqlite() {
    assertDoesNotThrow(
        () -> runner.run("note", "--content", "  学习了 SQLite 事务  ", "--source", "cli-test"));
    var notes = mapper.selectList(new QueryWrapper<ManualNote>().eq("content", "学习了 SQLite 事务"));
    assertEquals(1, notes.size());
    assertEquals("cli-test", notes.get(0).getSource());
    assertNotNull(notes.get(0).getId());
    assertEquals(2L, service.add("第二条", null));
    var all = mapper.selectList(null);
    assertTrue(all.stream().anyMatch(note -> "cli".equals(note.getSource())));
  }
}
