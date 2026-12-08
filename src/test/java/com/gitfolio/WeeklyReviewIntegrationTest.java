package com.gitfolio;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gitfolio.exception.ErrorCode;
import com.gitfolio.exception.GitfolioException;
import com.gitfolio.model.CaptureRecord;
import com.gitfolio.model.KnowledgeDoc;
import com.gitfolio.model.ManualNote;
import com.gitfolio.model.llm.SummaryResult;
import com.gitfolio.repository.CaptureRecordMapper;
import com.gitfolio.repository.KnowledgeDocMapper;
import com.gitfolio.repository.ManualNoteMapper;
import com.gitfolio.service.WeeklyReviewService;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.CleanupMode;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** 周报端到端测试：本地模拟 LLM + 真实 SQLite + 真实 Markdown。 */
@SpringBootTest
class WeeklyReviewIntegrationTest {

  private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
  private static final AtomicReference<String> LAST_REQUEST_BODY = new AtomicReference<>();
  private static final AtomicInteger REQUEST_COUNT = new AtomicInteger();
  private static volatile String responseContent;
  private static HttpServer server;

  @TempDir(cleanup = CleanupMode.NEVER)
  static Path tempDir;

  private static Path knowledgeDir;

  @DynamicPropertySource
  static void integrationProperties(DynamicPropertyRegistry registry) throws IOException {
    startServer();
    String dbUrl = "jdbc:sqlite:" + tempDir.resolve("weekly.db").toString().replace('\\', '/');
    knowledgeDir = tempDir.resolve("knowledge");
    registry.add("spring.datasource.url", () -> dbUrl);
    registry.add("gitfolio.knowledge-dir", () -> knowledgeDir.toString());
    registry.add(
        "gitfolio.llm.base-url", () -> "http://127.0.0.1:" + server.getAddress().getPort());
    registry.add("gitfolio.llm.api-key", () -> "integration-test-key");
    registry.add("gitfolio.llm.model", () -> "integration-model");
    registry.add("gitfolio.llm.connect-timeout", () -> "3s");
    registry.add("gitfolio.llm.request-timeout", () -> "5s");
  }

  @Autowired private WeeklyReviewService weeklyReviewService;
  @Autowired private CaptureRecordMapper captureRecordMapper;
  @Autowired private ManualNoteMapper manualNoteMapper;
  @Autowired private KnowledgeDocMapper knowledgeDocMapper;

  @BeforeEach
  void resetState() throws IOException {
    knowledgeDocMapper.delete(null);
    captureRecordMapper.delete(null);
    manualNoteMapper.delete(null);
    try (var files = Files.list(knowledgeDir)) {
      for (Path file : files.toList()) {
        Files.deleteIfExists(file);
      }
    } catch (IOException ignored) {
      // 首次运行时目录尚未创建。
    }
    REQUEST_COUNT.set(0);
    LAST_REQUEST_BODY.set(null);
    responseContent =
        "## 本周摘要\n完成周报集成验证。\n\n## 关键进展\n- 汇总提交与笔记。\n\n## 问题与风险\n- 无。\n\n## 下周计划\n- 继续复盘。";
  }

  @AfterAll
  static void stopServer() {
    if (server != null) {
      server.stop(0);
    }
  }

  @Test
  void generate_combinesSourcesAndWritesDatabaseAndMarkdown() throws Exception {
    CaptureRecord current = insertCapture(LocalDateTime.now().minusDays(1), "feat: 当前提交");
    insertCapture(LocalDateTime.now().minusDays(30), "feat: 过期提交");
    manualNoteMapper.insert(note("本周学习了 SQLite", LocalDateTime.now().minusDays(2)));
    manualNoteMapper.insert(note("过期笔记", LocalDateTime.now().minusDays(30)));

    SummaryResult result = weeklyReviewService.generate(".", 7);

    assertTrue(result.saved());
    List<KnowledgeDoc> docs = knowledgeDocMapper.selectList(null);
    assertEquals(1, docs.size());
    KnowledgeDoc doc = docs.get(0);
    assertEquals("weekly", doc.getSourceType());
    assertNull(doc.getSourceId());
    assertEquals(
        result.content(), Files.readString(Path.of(doc.getFilePath()), StandardCharsets.UTF_8));
    assertEquals(1, REQUEST_COUNT.get());
    JsonNode request = OBJECT_MAPPER.readTree(LAST_REQUEST_BODY.get());
    String userPrompt = request.path("messages").get(1).path("content").asText();
    assertTrue(userPrompt.contains("当前提交"), userPrompt);
    assertTrue(userPrompt.contains("本周学习了 SQLite"), userPrompt);
    assertFalse(userPrompt.contains("过期提交"), userPrompt);
    assertFalse(userPrompt.contains("过期笔记"), userPrompt);
    assertFalse(userPrompt.contains(current.getRepoPath()), "提示词不得包含仓库绝对路径");
  }

  @Test
  void generate_whenNoData_throwsBeforeLlmRequest() {
    GitfolioException ex =
        assertThrows(GitfolioException.class, () -> weeklyReviewService.generate(".", 7));

    assertEquals(ErrorCode.INVALID_ARGUMENT, ex.getErrorCode());
    assertEquals(0, REQUEST_COUNT.get());
    assertTrue(knowledgeDocMapper.selectList(null).isEmpty());
  }

  private CaptureRecord insertCapture(LocalDateTime time, String message) {
    CaptureRecord record = new CaptureRecord();
    record.setRepoPath(Path.of(".").toAbsolutePath().normalize().toString());
    record.setCommitHash("abcdef" + time.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
    record.setAuthor("测试作者");
    record.setMessage(message);
    record.setFilesChanged(1);
    record.setInsertions(10);
    record.setDeletions(2);
    record.setCapturedAt(time.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
    captureRecordMapper.insert(record);
    return record;
  }

  private ManualNote note(String content, LocalDateTime time) {
    ManualNote note = new ManualNote();
    note.setContent(content);
    note.setSource("test");
    note.setCreatedAt(time.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
    return note;
  }

  private static void startServer() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/chat/completions",
        exchange -> {
          try {
            REQUEST_COUNT.incrementAndGet();
            LAST_REQUEST_BODY.set(
                new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] body =
                OBJECT_MAPPER.writeValueAsBytes(
                    Map.of(
                        "choices",
                        List.of(
                            Map.of(
                                "message",
                                Map.of("role", "assistant", "content", responseContent)))));
            exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
          } finally {
            exchange.close();
          }
        });
    server.start();
  }
}
