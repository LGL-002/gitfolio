package com.gitfolio.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gitfolio.config.LlmProperties;
import com.gitfolio.exception.ErrorCode;
import com.gitfolio.exception.GitfolioException;
import com.gitfolio.model.llm.ChatCompletionRequest;
import com.gitfolio.model.llm.ChatCompletionResponse;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** OpenAI 兼容 Chat Completions 客户端（ADR-0009）。 */
@Component
public class OpenAiCompatibleLlmClient implements LlmClient {

  private static final int MAX_ERROR_BODY_CHARS = 500;

  private final ObjectMapper objectMapper;
  private final LlmProperties properties;
  private volatile HttpClient httpClient;

  @Autowired
  public OpenAiCompatibleLlmClient(ObjectMapper objectMapper, LlmProperties properties) {
    this(objectMapper, null, properties);
  }

  OpenAiCompatibleLlmClient(
      ObjectMapper objectMapper, HttpClient httpClient, LlmProperties properties) {
    this.objectMapper = objectMapper;
    this.httpClient = httpClient;
    this.properties = properties;
  }

  @Override
  public String complete(String systemPrompt, String userPrompt) {
    validateConfiguration();
    URI endpoint = endpoint();
    ChatCompletionRequest payload =
        new ChatCompletionRequest(
            properties.getModel().trim(),
            List.of(
                new ChatCompletionRequest.Message("system", systemPrompt),
                new ChatCompletionRequest.Message("user", userPrompt)),
            0.2,
            false);

    final String requestBody;
    try {
      requestBody = objectMapper.writeValueAsString(payload);
    } catch (JsonProcessingException e) {
      throw new GitfolioException(ErrorCode.LLM_REQUEST_FAILED, "序列化 LLM 请求失败", e);
    }

    HttpRequest request =
        HttpRequest.newBuilder(endpoint)
            .timeout(properties.getRequestTimeout())
            .header("Authorization", "Bearer " + properties.getApiKey().trim())
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(requestBody, StandardCharsets.UTF_8))
            .build();

    final HttpResponse<String> response;
    try {
      response =
          httpClient().send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new GitfolioException(ErrorCode.LLM_REQUEST_FAILED, "调用 LLM 时被中断", e);
    } catch (IOException e) {
      throw new GitfolioException(
          ErrorCode.LLM_REQUEST_FAILED, "调用 LLM 失败: " + redact(safeMessage(e)), e);
    }

    if (response.statusCode() < 200 || response.statusCode() >= 300) {
      throw new GitfolioException(
          ErrorCode.LLM_REQUEST_FAILED,
          "LLM 服务返回 HTTP " + response.statusCode() + ": " + errorBody(response.body()));
    }
    return extractContent(response.body());
  }

  /** 延迟创建客户端：未配置 LLM 的 capture 命令不会因 HTTP 客户端初始化失败。 */
  private HttpClient httpClient() {
    HttpClient current = httpClient;
    if (current == null) {
      synchronized (this) {
        current = httpClient;
        if (current == null) {
          current =
              HttpClient.newBuilder()
                  .connectTimeout(properties.getConnectTimeout())
                  .followRedirects(HttpClient.Redirect.NEVER)
                  .build();
          httpClient = current;
        }
      }
    }
    return current;
  }

  private void validateConfiguration() {
    if (properties.getBaseUrl() == null || properties.getBaseUrl().isBlank()) {
      throw missingConfiguration("GITFOLIO_LLM_BASE_URL", "gitfolio.llm.base-url");
    }
    if (properties.getApiKey() == null || properties.getApiKey().isBlank()) {
      throw missingConfiguration("GITFOLIO_LLM_API_KEY", "gitfolio.llm.api-key");
    }
    if (properties.getModel() == null || properties.getModel().isBlank()) {
      throw missingConfiguration("GITFOLIO_LLM_MODEL", "gitfolio.llm.model");
    }
    if (properties.getConnectTimeout() == null
        || properties.getConnectTimeout().isZero()
        || properties.getConnectTimeout().isNegative()) {
      throw new GitfolioException(
          ErrorCode.LLM_CONFIG_INVALID, "gitfolio.llm.connect-timeout 必须大于 0");
    }
    if (properties.getRequestTimeout() == null
        || properties.getRequestTimeout().isZero()
        || properties.getRequestTimeout().isNegative()) {
      throw new GitfolioException(
          ErrorCode.LLM_CONFIG_INVALID, "gitfolio.llm.request-timeout 必须大于 0");
    }
  }

  private GitfolioException missingConfiguration(String environmentVariable, String property) {
    return new GitfolioException(
        ErrorCode.LLM_CONFIG_INVALID,
        "未配置 " + property + "；请设置环境变量 " + environmentVariable + " 后重试");
  }

  private URI endpoint() {
    String configured = properties.getBaseUrl().trim();
    final URI parsed;
    try {
      parsed = URI.create(configured);
    } catch (IllegalArgumentException e) {
      throw new GitfolioException(
          ErrorCode.LLM_CONFIG_INVALID, "gitfolio.llm.base-url 不是合法 URI", e);
    }
    if (!("http".equalsIgnoreCase(parsed.getScheme())
            || "https".equalsIgnoreCase(parsed.getScheme()))
        || parsed.getHost() == null
        || parsed.getRawUserInfo() != null
        || parsed.getRawQuery() != null
        || parsed.getRawFragment() != null) {
      throw new GitfolioException(
          ErrorCode.LLM_CONFIG_INVALID,
          "gitfolio.llm.base-url 必须是无用户信息、查询参数和 fragment 的 HTTP(S) 地址");
    }

    String base = configured.replaceAll("/+$", "");
    String endpoint = base.endsWith("/chat/completions") ? base : base + "/chat/completions";
    return URI.create(endpoint);
  }

  private String extractContent(String responseBody) {
    if (responseBody == null || responseBody.isBlank()) {
      throw new GitfolioException(ErrorCode.LLM_REQUEST_FAILED, "LLM 返回了空响应");
    }
    final ChatCompletionResponse response;
    try {
      response = objectMapper.readValue(responseBody, ChatCompletionResponse.class);
    } catch (JsonProcessingException e) {
      throw new GitfolioException(ErrorCode.LLM_REQUEST_FAILED, "LLM 响应不是合法 JSON", e);
    }
    if (response == null || response.choices() == null || response.choices().isEmpty()) {
      throw new GitfolioException(ErrorCode.LLM_REQUEST_FAILED, "LLM 响应缺少 choices");
    }
    ChatCompletionResponse.Choice choice = response.choices().get(0);
    if (choice == null || choice.message() == null || choice.message().content() == null) {
      throw new GitfolioException(ErrorCode.LLM_REQUEST_FAILED, "LLM 响应缺少 message.content");
    }
    String content = choice.message().content().trim();
    if (content.isEmpty()) {
      throw new GitfolioException(ErrorCode.LLM_REQUEST_FAILED, "LLM 返回的总结内容为空");
    }
    return content;
  }

  private String errorBody(String body) {
    if (body == null || body.isBlank()) {
      return "<empty>";
    }
    String redacted = redact(body);
    return redacted.length() <= MAX_ERROR_BODY_CHARS
        ? redacted
        : redacted.substring(0, MAX_ERROR_BODY_CHARS) + "...";
  }

  /** 把 API Key 替换成掩码：异常消息与错误体都可能回显凭证，统一在这里脱敏后再展示。 */
  private String redact(String text) {
    if (text == null || text.isBlank()) {
      return text;
    }
    String key = properties.getApiKey();
    if (key == null || key.isBlank()) {
      return text;
    }
    return text.replace(key.trim(), "***");
  }

  private String safeMessage(Exception exception) {
    String message = exception.getMessage();
    return message == null || message.isBlank() ? exception.getClass().getSimpleName() : message;
  }
}
