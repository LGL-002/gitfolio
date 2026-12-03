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
import com.gitfolio.service.LlmSummaryService;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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

/**
 * LLM 总结端到端集成测试：真实 HTTP 客户端 + OpenAI 兼容模拟端点 + Spring 上下文 + SQLite + Markdown。
 *
 * <p>不访问外网，不使用真实凭证；验证单元测试 mock 掉的协议、持久化与文件 IO 链路。
 */
@SpringBootTest
class LlmSummaryIntegrationTest {

  private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
  private static final AtomicReference<String> LAST_REQUEST_BODY = new AtomicReference<>();
  private static final AtomicReference<String> LAST_AUTHORIZATION = new AtomicReference<>();
  private static final AtomicReference<String> LAST_REQUEST_PATH = new AtomicReference<>();
  private static final AtomicInteger REQUEST_COUNT = new AtomicInteger();
  private static volatile String responseContent;
  private static volatile int responseStatus;
  private static HttpServer server;

  @TempDir(cleanup = CleanupMode.NEVER)
  static Path tempDir;

  private static Path knowledgeDir;

  @DynamicPropertySource
  static void integrationProperties(DynamicPropertyRegistry registry) throws IOException {
    startServer();
    String dbUrl =
        "jdbc:sqlite:"
            + tempDir.resolve("nested/gitfolio-llm-test.db").toString().replace('\\', '/');
    knowledgeDir = tempDir.resolve("knowledge");
    registry.add("spring.datasource.url", () -> dbUrl);
    registry.add("gitfolio.knowledge-dir", () -> knowledgeDir.toString());
    registry.add(
        "gitfolio.llm.base-url", () -> "http://127.0.0.1:" + server.getAddress().getPort() + "/v1");
    registry.add("gitfolio.llm.api-key", () -> "integration-test-key");
    registry.add("gitfolio.llm.model", () -> "integration-model");
    registry.add("gitfolio.llm.connect-timeout", () -> "3s");
    registry.add("gitfolio.llm.request-timeout", () -> "5s");
  }

  @Autowired private LlmSummaryService summaryService;
  @Autowired private KnowledgeDocMapper knowledgeDocMapper;
  @Autowired private CaptureRecordMapper captureRecordMapper;
  @Autowired private ManualNoteMapper manualNoteMapper;

  @BeforeEach
  void resetState() throws IOException {
    knowledgeDocMapper.delete(null);
    captureRecordMapper.delete(null);
    manualNoteMapper.delete(null);
    clearMarkdownFiles();
    responseContent = "## 摘要\n完成集成验证。\n\n## 关键要点\n- 链路真实可用。\n\n## 后续建议\n- 补充更多场景。";
    responseStatus = 200;
    REQUEST_COUNT.set(0);
    LAST_REQUEST_BODY.set(null);
    LAST_AUTHORIZATION.set(null);
    LAST_REQUEST_PATH.set(null);
  }

  @AfterAll
  static void stopServer() {
    if (server != null) {
      server.stop(0);
    }
  }

  @Test
  void summarizeCapture_writesRealDatabaseAndMarkdown() throws Exception {
    CaptureRecord record = insertCapture();

    SummaryResult result = summaryService.summarizeCapture(record);

    assertTrue(result.saved());
    assertEquals(responseContent, result.content());
    List<KnowledgeDoc> docs = knowledgeDocMapper.selectList(null);
    assertEquals(1, docs.size());
    KnowledgeDoc doc = docs.get(0);
    assertEquals("提交总结 abcdef1", doc.getTitle());
    assertEquals("capture", doc.getSourceType());
    assertEquals(record.getId(), doc.getSourceId());
    assertEquals(responseContent, doc.getContent());
    assertNotNull(doc.getContentMd5());
    assertEquals(doc.getId(), knowledgeDocMapper.findIdByMd5(doc.getContentMd5()));

    Path markdown = Path.of(doc.getFilePath());
    assertTrue(Files.isRegularFile(markdown));
    assertTrue(markdown.startsWith(knowledgeDir));
    assertEquals(responseContent, Files.readString(markdown, StandardCharsets.UTF_8));

    assertEquals(1, REQUEST_COUNT.get());
    assertEquals("/v1/chat/completions", LAST_REQUEST_PATH.get());
    assertEquals("Bearer integration-test-key", LAST_AUTHORIZATION.get());
    JsonNode request = OBJECT_MAPPER.readTree(LAST_REQUEST_BODY.get());
    assertEquals("integration-model", request.path("model").asText());
    assertFalse(request.path("stream").asBoolean());
    String userPrompt = request.path("messages").get(1).path("content").asText();
    assertTrue(userPrompt.contains("feat: integrate LLM"));
    assertTrue(userPrompt.contains("变更文件数：2"));
    assertFalse(userPrompt.contains(record.getRepoPath()), "仓库路径不应发送给 LLM");
  }

  @Test
  void summarizeManualNote_writesRealDatabaseAndMarkdown() throws Exception {
    ManualNote note = new ManualNote();
    note.setContent("今天学习了 SQLite 集成测试");
    note.setSource("test");
    note.setCreatedAt("2026-12-03T17:00:00");
    manualNoteMapper.insert(note);

    SummaryResult result = summaryService.summarizeManualNote(note);

    assertTrue(result.saved());
    List<KnowledgeDoc> docs = knowledgeDocMapper.selectList(null);
    assertEquals(1, docs.size());
    KnowledgeDoc doc = docs.get(0);
    assertEquals("学习笔记总结", doc.getTitle());
    assertEquals("manual", doc.getSourceType());
    assertEquals(note.getId(), doc.getSourceId());
    assertTrue(Files.isRegularFile(Path.of(doc.getFilePath())));
    assertTrue(
        OBJECT_MAPPER
            .readTree(LAST_REQUEST_BODY.get())
            .path("messages")
            .get(1)
            .path("content")
            .asText()
            .contains("今天学习了 SQLite 集成测试"));
  }

  @Test
  void summarizeCapture_whenContentRepeated_deduplicatesDatabaseAndFile() throws IOException {
    CaptureRecord record = insertCapture();

    SummaryResult first = summaryService.summarizeCapture(record);
    long fileCountAfterFirst = markdownFileCount();
    SummaryResult second = summaryService.summarizeCapture(record);

    assertTrue(first.saved());
    assertFalse(second.saved());
    assertEquals(first.content(), second.content());
    assertEquals(1, knowledgeDocMapper.selectList(null).size());
    assertEquals(fileCountAfterFirst, markdownFileCount());
    assertEquals(2, REQUEST_COUNT.get(), "去重发生在落库阶段，第二次仍会请求 LLM");
  }

  @Test
  void summarizeCapture_whenLlmReturnsError_writesNothing() throws IOException {
    CaptureRecord record = insertCapture();
    responseStatus = 500;

    GitfolioException ex =
        assertThrows(GitfolioException.class, () -> summaryService.summarizeCapture(record));

    assertEquals(ErrorCode.LLM_REQUEST_FAILED, ex.getErrorCode());
    assertTrue(knowledgeDocMapper.selectList(null).isEmpty());
    assertEquals(0, markdownFileCount());
    assertEquals(1, REQUEST_COUNT.get());
  }

  private CaptureRecord insertCapture() {
    CaptureRecord record = new CaptureRecord();
    record.setRepoPath("private/repo/location");
    record.setCommitHash("abcdef1234567890");
    record.setAuthor("tester");
    record.setMessage("feat: integrate LLM");
    record.setFilesChanged(2);
    record.setInsertions(20);
    record.setDeletions(3);
    record.setCapturedAt("2026-12-03T17:00:00");
    captureRecordMapper.insert(record);
    assertNotNull(record.getId());
    return record;
  }

  private long markdownFileCount() throws IOException {
    if (!Files.isDirectory(knowledgeDir)) {
      return 0;
    }
    try (var files = Files.list(knowledgeDir)) {
      return files.filter(path -> path.getFileName().toString().endsWith(".md")).count();
    }
  }

  private void clearMarkdownFiles() throws IOException {
    if (!Files.isDirectory(knowledgeDir)) {
      return;
    }
    try (var files = Files.list(knowledgeDir)) {
      for (Path file :
          files.filter(path -> path.getFileName().toString().endsWith(".md")).toList()) {
        Files.delete(file);
      }
    }
  }

  private static synchronized void startServer() throws IOException {
    if (server != null) {
      return;
    }
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/v1/chat/completions",
        exchange -> {
          try {
            REQUEST_COUNT.incrementAndGet();
            LAST_REQUEST_PATH.set(exchange.getRequestURI().getPath());
            LAST_AUTHORIZATION.set(exchange.getRequestHeaders().getFirst("Authorization"));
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
            exchange.sendResponseHeaders(responseStatus, body.length);
            exchange.getResponseBody().write(body);
          } finally {
            exchange.close();
          }
        });
    server.start();
  }
}
