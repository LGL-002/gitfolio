package com.gitfolio.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.gitfolio.config.LlmProperties;
import com.gitfolio.exception.ErrorCode;
import com.gitfolio.exception.GitfolioException;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Flow;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class OpenAiCompatibleLlmClientTest {

  private LlmProperties properties;
  private HttpClient httpClient;
  private OpenAiCompatibleLlmClient client;

  @BeforeEach
  void setUp() {
    properties = new LlmProperties();
    properties.setBaseUrl("https://example.com/v1");
    properties.setApiKey("test-secret");
    properties.setModel("test-model");
    properties.setConnectTimeout(Duration.ofSeconds(2));
    properties.setRequestTimeout(Duration.ofSeconds(3));
    httpClient = mock(HttpClient.class);
    client = new OpenAiCompatibleLlmClient(new ObjectMapper(), httpClient, properties);
  }

  @Test
  void complete_whenSuccessful_sendsChatRequestAndReturnsContent() throws Exception {
    stubResponse(
        200, "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\" ## 总结 \"}}]}");

    String content = client.complete("系统提示", "用户输入");

    assertEquals("## 总结", content);
    ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
    verify(httpClient).send(captor.capture(), anyStringBodyHandler());
    HttpRequest request = captor.getValue();
    assertEquals(URI.create("https://example.com/v1/chat/completions"), request.uri());
    assertEquals("POST", request.method());
    assertEquals("Bearer test-secret", request.headers().firstValue("Authorization").orElseThrow());
    assertEquals("application/json", request.headers().firstValue("Content-Type").orElseThrow());
    assertEquals(Duration.ofSeconds(3), request.timeout().orElseThrow());

    CompletableFuture<String> bodyFuture = new CompletableFuture<>();
    StringBuilder bodyBuilder = new StringBuilder();
    request
        .bodyPublisher()
        .orElseThrow()
        .subscribe(
            new Flow.Subscriber<ByteBuffer>() {
              @Override
              public void onSubscribe(Flow.Subscription subscription) {
                subscription.request(Long.MAX_VALUE);
              }

              @Override
              public void onNext(ByteBuffer item) {
                bodyBuilder.append(StandardCharsets.UTF_8.decode(item));
              }

              @Override
              public void onError(Throwable throwable) {
                bodyFuture.completeExceptionally(throwable);
              }

              @Override
              public void onComplete() {
                bodyFuture.complete(bodyBuilder.toString());
              }
            });
    String requestBody = bodyFuture.get();
    assertTrue(requestBody.contains("\"model\":\"test-model\""));
    assertTrue(requestBody.contains("\"role\":\"system\""));
    assertTrue(requestBody.contains("\"role\":\"user\""));
    assertTrue(requestBody.contains("\"stream\":false"));
  }

  @Test
  void complete_withLocalHttpServer_sendsRealRequestAndParsesResponse() throws Exception {
    AtomicReference<String> requestBody = new AtomicReference<>();
    AtomicReference<String> authorization = new AtomicReference<>();
    HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/v1/chat/completions",
        exchange -> {
          requestBody.set(
              new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
          authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
          byte[] response =
              "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"本地总结\"}}]}"
                  .getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().set("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, response.length);
          exchange.getResponseBody().write(response);
          exchange.close();
        });
    server.start();
    try {
      properties.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/v1");
      OpenAiCompatibleLlmClient realClient =
          new OpenAiCompatibleLlmClient(new ObjectMapper(), properties);

      String content = realClient.complete("系统提示", "用户输入");

      assertEquals("本地总结", content);
      assertEquals("Bearer test-secret", authorization.get());
      assertTrue(requestBody.get().contains("\"model\":\"test-model\""));
      assertTrue(requestBody.get().contains("用户输入"));
    } finally {
      server.stop(0);
    }
  }

  @Test
  void complete_whenBaseUrlAlreadyIncludesEndpoint_doesNotAppendAgain() throws Exception {
    properties.setBaseUrl("https://example.com/v1/chat/completions");
    stubResponse(200, "{\"choices\":[{\"message\":{\"content\":\"ok\"}}]}");

    client.complete("system", "user");

    ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
    verify(httpClient).send(captor.capture(), anyStringBodyHandler());
    assertEquals(URI.create("https://example.com/v1/chat/completions"), captor.getValue().uri());
  }

  @Test
  void complete_whenHttpError_mapsToRequestFailedAndRedactsKey() {
    stubResponse(401, "invalid key: test-secret");

    GitfolioException exception =
        assertThrows(GitfolioException.class, () -> client.complete("system", "user"));

    assertEquals(ErrorCode.LLM_REQUEST_FAILED, exception.getErrorCode());
    assertEquals(6, exception.getExitCode());
    assertTrue(exception.getMessage().contains("HTTP 401"));
    assertTrue(exception.getMessage().contains("***"));
    assertFalse(exception.getMessage().contains("test-secret"));
  }

  @Test
  void complete_whenJsonInvalid_mapsToRequestFailed() {
    stubResponse(200, "not-json");

    GitfolioException exception =
        assertThrows(GitfolioException.class, () -> client.complete("system", "user"));

    assertEquals(ErrorCode.LLM_REQUEST_FAILED, exception.getErrorCode());
  }

  @Test
  void complete_whenContentMissing_mapsToRequestFailed() {
    stubResponse(200, "{\"choices\":[{\"message\":{\"content\":\"  \"}}]}");

    GitfolioException exception =
        assertThrows(GitfolioException.class, () -> client.complete("system", "user"));

    assertEquals(ErrorCode.LLM_REQUEST_FAILED, exception.getErrorCode());
  }

  @Test
  void complete_whenConnectTimeout_mapsToRequestFailedAndHidesKey() throws Exception {
    // 连接超时是 IOException 的子类，构造时故意把 Key 放进消息，验证不会泄漏到用户可见异常。
    when(httpClient.send(any(HttpRequest.class), anyStringBodyHandler()))
        .thenThrow(new HttpConnectTimeoutException("connect to test-secret failed"));

    GitfolioException exception =
        assertThrows(GitfolioException.class, () -> client.complete("system", "user"));

    assertEquals(ErrorCode.LLM_REQUEST_FAILED, exception.getErrorCode());
    assertEquals(6, exception.getExitCode());
    assertFalse(exception.getMessage().contains("test-secret"), exception.getMessage());
  }

  @Test
  void complete_whenRequestTimeout_mapsToRequestFailed() throws Exception {
    when(httpClient.send(any(HttpRequest.class), anyStringBodyHandler()))
        .thenThrow(new HttpTimeoutException("request timed out"));

    GitfolioException exception =
        assertThrows(GitfolioException.class, () -> client.complete("system", "user"));

    assertEquals(ErrorCode.LLM_REQUEST_FAILED, exception.getErrorCode());
    assertEquals(6, exception.getExitCode());
  }

  @Test
  void complete_whenIoFailure_mapsToRequestFailed() throws Exception {
    when(httpClient.send(any(HttpRequest.class), anyStringBodyHandler()))
        .thenThrow(new IOException("connection reset"));

    GitfolioException exception =
        assertThrows(GitfolioException.class, () -> client.complete("system", "user"));

    assertEquals(ErrorCode.LLM_REQUEST_FAILED, exception.getErrorCode());
    assertEquals(6, exception.getExitCode());
  }

  @Test
  void complete_whenConfigurationMissing_mapsToConfigInvalid() {
    properties.setApiKey(" ");

    GitfolioException exception =
        assertThrows(GitfolioException.class, () -> client.complete("system", "user"));

    assertEquals(ErrorCode.LLM_CONFIG_INVALID, exception.getErrorCode());
    assertEquals(2, exception.getExitCode());
  }

  @Test
  void complete_whenBaseUrlHasQuery_mapsToConfigInvalid() {
    properties.setBaseUrl("https://example.com/v1?token=secret");

    GitfolioException exception =
        assertThrows(GitfolioException.class, () -> client.complete("system", "user"));

    assertEquals(ErrorCode.LLM_CONFIG_INVALID, exception.getErrorCode());
  }

  private HttpResponse.BodyHandler<String> anyStringBodyHandler() {
    return any();
  }

  private void stubResponse(int statusCode, String body) {
    @SuppressWarnings("unchecked")
    HttpResponse<String> response = mock(HttpResponse.class);
    when(response.statusCode()).thenReturn(statusCode);
    when(response.body()).thenReturn(body);
    try {
      when(httpClient.send(any(HttpRequest.class), anyStringBodyHandler())).thenReturn(response);
    } catch (IOException | InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }
}
