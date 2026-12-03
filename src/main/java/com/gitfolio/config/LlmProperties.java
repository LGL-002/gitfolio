package com.gitfolio.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** LLM 配置属性。所有值均可由环境变量覆盖，凭证不写入仓库（ADR-0009）。 */
@Component
@ConfigurationProperties(prefix = "gitfolio.llm")
public class LlmProperties {

  private String baseUrl = "";
  private String apiKey = "";
  private String model = "";
  private Duration connectTimeout = Duration.ofSeconds(10);
  private Duration requestTimeout = Duration.ofSeconds(60);
  private int maxInputChars = 12000;

  public String getBaseUrl() {
    return baseUrl;
  }

  public void setBaseUrl(String baseUrl) {
    this.baseUrl = baseUrl;
  }

  public String getApiKey() {
    return apiKey;
  }

  public void setApiKey(String apiKey) {
    this.apiKey = apiKey;
  }

  public String getModel() {
    return model;
  }

  public void setModel(String model) {
    this.model = model;
  }

  public Duration getConnectTimeout() {
    return connectTimeout;
  }

  public void setConnectTimeout(Duration connectTimeout) {
    this.connectTimeout = connectTimeout;
  }

  public Duration getRequestTimeout() {
    return requestTimeout;
  }

  public void setRequestTimeout(Duration requestTimeout) {
    this.requestTimeout = requestTimeout;
  }

  public int getMaxInputChars() {
    return maxInputChars;
  }

  public void setMaxInputChars(int maxInputChars) {
    this.maxInputChars = maxInputChars;
  }
}
