package com.example.ambiguity.agent.model;

import com.example.ambiguity.ai.ChatCompletions;
import com.example.ambiguity.ai.ModelCallException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.*;

/**
 * OpenAI 兼容接口实现（默认 DeepSeek deepseek-v4.1-flash）：带 tools 调用，
 * 返回 assistant 消息（含 tool_calls）与 token 用量。
 * API Key 只从后端配置读取，不进入前端、响应或日志。
 */
@Component
public class QwenAgentModelClient implements AgentModelClient {
  private final String apiKey;
  private final String model;
  private final String url;
  private final boolean thinking;
  private final int defaultTimeoutMs;
  private final int maxTokens;

  public QwenAgentModelClient(
      @Value("${app.qwen-api-key:}") String apiKey,
      @Value("${app.qwen-model:deepseek-v4.1-flash}") String model,
      @Value("${app.qwen-url:https://maas.qianwenaiapi.com/compatible-mode/v1/chat/completions}") String url,
      @Value("${app.ai-thinking:false}") boolean thinking,
      @Value("${app.agent.model-timeout-ms:30000}") int timeoutMs,
      @Value("${app.model-max-tokens:16384}") int maxTokens) {
    this.apiKey = apiKey;
    this.model = model;
    this.url = url;
    this.thinking = thinking;
    this.defaultTimeoutMs = timeoutMs;
    this.maxTokens = maxTokens;
  }

  @Override
  public ChatResult complete(List<Map<String, Object>> messages, List<Map<String, Object>> tools) {
    return complete(messages, tools, defaultTimeoutMs);
  }

  @Override
  public String modelId() {
    return model;
  }

  /**
   * 单次等待时间由调用方按“本步骤超时”与“总预算剩余”取较小值传入，
   * Harness 的总时限因此不再只靠循环边界判断。
   */
  @Override
  public ChatResult complete(List<Map<String, Object>> messages, List<Map<String, Object>> tools, int timeoutMs) {
    if (apiKey == null || apiKey.isBlank()) {
      throw new IllegalStateException("Agent 需要配置模型 API Key（AI_MODE=qwen + AI_API_KEY/DASHSCOPE_API_KEY）");
    }
    int readTimeout = Math.max(1000, timeoutMs);
    SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
    factory.setConnectTimeout(Math.min(10000, readTimeout));
    factory.setReadTimeout(readTimeout);
    RestClient client = RestClient.builder().requestFactory(factory).build();

    Map<String, Object> payload = ChatCompletions.payload(model, 0.1, maxTokens, messages, thinking);
    if (tools != null && !tools.isEmpty()) {
      payload.put("tools", tools);
      payload.put("tool_choice", "auto");
      payload.put("parallel_tool_calls", false);
    }
    try {
      Map<?, ?> response = client.post().uri(url)
          .header("Authorization", "Bearer " + apiKey)
          .contentType(MediaType.APPLICATION_JSON)
          .body(payload)
          .retrieve()
          .body(Map.class);
      Map<String, Object> normalized = ChatCompletions.message(response);
      Map<?, ?> usage = ChatCompletions.usage(response);
      return new ChatResult(normalized, ChatCompletions.asInt(usage.get("prompt_tokens")),
          ChatCompletions.asInt(usage.get("completion_tokens")));
    } catch (ModelCallException e) {
      throw e;
    } catch (Exception e) {
      throw new ModelCallException("模型调用失败：" + brief(e.getMessage()));
    }
  }

  private String brief(String message) {
    String flat = message == null ? "" : message.replaceAll("\\s+", " ").trim();
    return flat.length() <= 200 ? flat : flat.substring(0, 200) + "…";
  }
}
